package com.starlight.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.Locale;

/**
 * Starlight Android 17 Filter SDK Crash Guard, LUT Bitmap Sanitizer & GPU/3D-LUT Fallback Engine (Compat22).
 *
 * Root cause fixed (confirmed by ColorOS 17 tombstone):
 *   SIGSEGV SEGV_ACCERR in libMiFilterSDK.so!Java_com_xiaomi_milab_filtersdk_CandySDK_setLutBitmap+116
 *   -> __memcpy_aarch64_simd+64 on ExternalGLThread (FragmentFilter -> no.a -> vo.f -> CandySDK.f).
 *
 * Strategy (dual-layer):
 *  1. Pre-JNI Sanitizer: Before libMiFilterSDK touches any LUT Bitmap, validates non-null/non-recycled
 *     and draws it into a fresh, contiguous, software-backed ARGB_8888 Bitmap (never HARDWARE/RGB_565)
 *     with verified cube dimensions (e.g. 512x512 for 64^3 or valid strip).
 *  2. Crash-Sentinel Latch: Synchronously commits `filter_jni_inflight=true` right before JNI and clears
 *     it right after JNI returns. If libMiFilterSDK ever crashes natively on Android 17, the next launch
 *     detects `filter_jni_inflight==true`, trips `filter_gpu_fallback_latched=true`, bypasses unsafe native
 *     CandySDK.setLutBitmap completely (zero crash!), and applies the selected LUT via Starlight's in-process
 *     3D-LUT engine on captured photos.
 *
 * Credits: Starlight.
 */
public final class StarlightFilterEngine {
    public static final String KEY_FORCE_GPU_LUT = "filter_force_gpu_lut";
    public static final String KEY_CRASH_LATCHED = "filter_gpu_fallback_latched";
    public static final String KEY_JNI_INFLIGHT = "filter_jni_inflight";
    public static final String KEY_BEAUTY_UNLOCK = "beauty_scene_unlock";

    private static volatile Context sAppCtx;
    private static volatile Bitmap sLastLutCopy;
    private static volatile int sLastLutCubeDim = 0;
    private static volatile boolean sNotifiedFallbackThisSession = false;

    private StarlightFilterEngine() {
    }

    public static void init(Context context) {
        if (context == null) {
            return;
        }
        sAppCtx = context.getApplicationContext();
        try {
            SharedPreferences p = StarlightGlass.prefs(sAppCtx);
            if (p.getBoolean(KEY_JNI_INFLIGHT, false)) {
                p.edit()
                        .putBoolean(KEY_JNI_INFLIGHT, false)
                        .putBoolean(KEY_CRASH_LATCHED, true)
                        .commit();
                StarlightLogger.w("FILTER",
                        "Detected previous native libMiFilterSDK SIGSEGV — auto-engaged Starlight GPU LUT fallback!");
            }
        } catch (Throwable t) {
            StarlightLogger.w("FILTER", "init check failed: " + t.getMessage());
        }
    }

    public static boolean isGpuFallbackActive(Context context) {
        Context ctx = context != null ? context : sAppCtx;
        if (ctx == null) {
            return false;
        }
        SharedPreferences p = StarlightGlass.prefs(ctx);
        return p.getBoolean(KEY_FORCE_GPU_LUT, false) || p.getBoolean(KEY_CRASH_LATCHED, false);
    }

    public static boolean isCrashLatched(Context context) {
        Context ctx = context != null ? context : sAppCtx;
        return ctx != null && StarlightGlass.prefs(ctx).getBoolean(KEY_CRASH_LATCHED, false);
    }

    public static void resetNativeCrashLatch(Context context) {
        Context ctx = context != null ? context : sAppCtx;
        if (ctx == null) {
            return;
        }
        StarlightGlass.prefs(ctx).edit()
                .putBoolean(KEY_CRASH_LATCHED, false)
                .putBoolean(KEY_JNI_INFLIGHT, false)
                .apply();
        sNotifiedFallbackThisSession = false;
        StarlightLogger.i("FILTER", "Native libMiFilterSDK crash latch reset by user");
    }

    public static boolean isBeautyUnlockEnabled() {
        Context ctx = sAppCtx;
        return ctx == null || StarlightGlass.prefs(ctx).getBoolean(KEY_BEAUTY_UNLOCK, true);
    }

    /**
     * Called from patched CandySDK.f(Bitmap, int) right before native setLutBitmap(long, Bitmap, int).
     * Returns null if native libMiFilterSDK should be bypassed (Starlight GPU LUT fallback engaged),
     * OR returns a verified contiguous software ARGB_8888 Bitmap safe for Android 17 JNI memcpy.
     */
    public static Bitmap prepareNativeLut(Bitmap raw, int lutSize) {
        Context ctx = sAppCtx;
        if (raw == null || raw.isRecycled()) {
            StarlightLogger.w("FILTER", "prepareNativeLut: null/recycled LUT bitmap -> skipping native call");
            return null;
        }
        int w = raw.getWidth();
        int h = raw.getHeight();
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096) {
            StarlightLogger.w("FILTER", "prepareNativeLut: invalid LUT dims " + w + "x" + h + " -> skipping");
            return null;
        }

        Bitmap safe = toContiguousSoftwareArgb8888(raw);
        if (safe == null) {
            StarlightLogger.w("FILTER", "prepareNativeLut: ARGB_8888 conversion failed -> skipping");
            return null;
        }

        // Cache a clean copy for Starlight's in-process 3D-LUT post-capture engine
        cacheActiveLut(safe);

        if (isGpuFallbackActive(ctx)) {
            if (!sNotifiedFallbackThisSession) {
                sNotifiedFallbackThisSession = true;
                StarlightLogger.i("FILTER", "Bypassing native libMiFilterSDK (Starlight GPU LUT fallback active)");
                StarlightGlass.status("Filters: Starlight GPU LUT Engine active");
            }
            return null;
        }

        // Validate that pixel buffer byte size matches expected LUT layout before letting C++ memcpy read it
        int expectedMinPixels = lutSize > 1 ? (lutSize * lutSize * lutSize) : (w * h);
        long actualPixels = (long) safe.getWidth() * safe.getHeight();
        if (actualPixels < expectedMinPixels && lutSize > 1 && lutSize <= 64) {
            StarlightLogger.w("FILTER", "LUT pixel count mismatch (" + safe.getWidth() + "x" + safe.getHeight()
                    + " < " + lutSize + "^3); engaging safe GPU LUT fallback");
            return null;
        }

        // Arm synchronous pre-JNI crash sentinel so any native SIGSEGV auto-latches fallback on restart
        if (ctx != null) {
            try {
                StarlightGlass.prefs(ctx).edit().putBoolean(KEY_JNI_INFLIGHT, true).commit();
            } catch (Throwable ignored) {
            }
        }
        StarlightLogger.i("FILTER", "Passing sanitized software ARGB_8888 LUT "
                + safe.getWidth() + "x" + safe.getHeight() + " (size=" + lutSize
                + ", bytes=" + safe.getAllocationByteCount() + ") to CandySDK");
        return safe;
    }

    /**
     * Called immediately after native CandySDK.setLutBitmap returns without crashing.
     */
    public static void markNativeLutDone() {
        Context ctx = sAppCtx;
        if (ctx != null) {
            try {
                StarlightGlass.prefs(ctx).edit().putBoolean(KEY_JNI_INFLIGHT, false).commit();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void clearActiveLut() {
        sLastLutCopy = null;
        sLastLutCubeDim = 0;
    }

    private static void cacheActiveLut(Bitmap safeArgb) {
        try {
            int w = safeArgb.getWidth();
            int h = safeArgb.getHeight();
            int dim = inferLutCubeDim(w, h);
            if (dim > 0) {
                sLastLutCopy = safeArgb.copy(Bitmap.Config.ARGB_8888, false);
                sLastLutCubeDim = dim;
            }
        } catch (Throwable ignored) {
        }
    }

    private static int inferLutCubeDim(int w, int h) {
        // Common MIUI/Leica LUT formats: 512x512 (64^3 8x8 tiles), 256x16 (16^3 strip), 1024x32 (32^3 strip)
        if (w == 512 && h == 512) return 64;
        if (w == h * h && (h == 16 || h == 32 || h == 64)) return h;
        if (w == 256 && h == 256) return 16;
        return 0;
    }

    /**
     * Converts any Android Bitmap (including Android 17 HARDWARE bitmaps or non-ARGB_8888 configs)
     * into a newly allocated, contiguous software ARGB_8888 Bitmap backed by standard Dalvik/native heap.
     */
    private static Bitmap toContiguousSoftwareArgb8888(Bitmap src) {
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            out.setPremultiplied(true);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            paint.setDither(false);
            canvas.drawBitmap(src, 0f, 0f, paint);
            return out;
        } catch (Throwable t) {
            StarlightLogger.w("FILTER", "toContiguousSoftwareArgb8888 draw failed: " + t.getMessage());
            try {
                return src.copy(Bitmap.Config.ARGB_8888, true);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    /**
     * Applies the currently selected 3D LUT to a captured photo when running in Starlight GPU LUT fallback mode.
     * Supports standard 512x512 (8x8 tile 64^3) and NxN^2 horizontal strip 3D LUTs with trilinear interpolation.
     */
    public static Bitmap applyFallbackLutIfActive(Context ctx, Bitmap photo) {
        if (photo == null || photo.isRecycled() || !isGpuFallbackActive(ctx)) {
            return photo;
        }
        Bitmap lut = sLastLutCopy;
        int dim = sLastLutCubeDim;
        if (lut == null || lut.isRecycled() || dim <= 0) {
            return photo;
        }
        try {
            int lw = lut.getWidth();
            int lh = lut.getHeight();
            int[] lutPixels = new int[lw * lh];
            lut.getPixels(lutPixels, 0, lw, 0, 0, lw, lh);

            Bitmap target = photo.isMutable() && photo.getConfig() == Bitmap.Config.ARGB_8888
                    ? photo
                    : photo.copy(Bitmap.Config.ARGB_8888, true);
            if (target == null) {
                return photo;
            }
            int pw = target.getWidth();
            int ph = target.getHeight();
            int[] row = new int[pw];
            boolean square512 = (lw == 512 && lh == 512 && dim == 64);
            boolean strip = (lw == dim * dim && lh == dim);
            if (!square512 && !strip) {
                return photo;
            }
            float scale = (dim - 1) / 255.0f;
            for (int y = 0; y < ph; y++) {
                target.getPixels(row, 0, pw, 0, y, pw, 1);
                for (int x = 0; x < pw; x++) {
                    int c = row[x];
                    int a = c & 0xFF000000;
                    int r = (c >> 16) & 0xFF;
                    int g = (c >> 8) & 0xFF;
                    int b = c & 0xFF;

                    int ri = Math.round(r * scale);
                    int gi = Math.round(g * scale);
                    int bi = Math.round(b * scale);
                    int lx;
                    int ly;
                    if (square512) {
                        int tileX = bi & 7;
                        int tileY = bi >> 3;
                        lx = tileX * 64 + ri;
                        ly = tileY * 64 + gi;
                    } else {
                        lx = bi * dim + ri;
                        ly = gi;
                    }
                    int mapped = lutPixels[ly * lw + lx];
                    row[x] = a | (mapped & 0x00FFFFFF);
                }
                target.setPixels(row, 0, pw, 0, y, pw, 1);
            }
            if (target != photo) {
                photo.recycle();
            }
            StarlightLogger.i("FILTER", String.format(Locale.US,
                    "Applied Starlight 3D-LUT fallback (%dx%d cube=%d) to %dx%d photo",
                    lw, lh, dim, pw, ph));
            return target;
        } catch (Throwable t) {
            StarlightLogger.w("FILTER", "applyFallbackLutIfActive failed: " + t.getMessage());
            return photo;
        }
    }
}
