package com.starlight.camera;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import java.util.Locale;

/**
 * Starlight Android 17 Filter SDK Crash Guard, LUT Bitmap Sanitizer & GPU/3D-LUT Fallback Engine
 * for Xiaomi Leica Camera v6.4 HyperOS (ColorOS 17 · sweet/sweetin).
 *
 * Prevents native SIGSEGV SEGV_ACCERR in libMiFilterSDK.so!CandySDK.setLutBitmap on Android 17:
 *  1. Pre-JNI ARGB_8888 software bitmap sanitizer (eliminates HARDWARE/RGB_565 stride faults).
 *  2. Synchronous pre-JNI crash sentinel latch that auto-engages in-process 3D-LUT fallback on crash.
 *  3. Beauty pipeline capability unlock gate.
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

    public static Bitmap prepareNativeLut(Bitmap raw) {
        return prepareNativeLut(raw, 0);
    }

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

        cacheActiveLut(safe);

        if (isGpuFallbackActive(ctx)) {
            if (!sNotifiedFallbackThisSession) {
                sNotifiedFallbackThisSession = true;
                StarlightLogger.i("FILTER", "Bypassing native libMiFilterSDK (Starlight GPU LUT fallback active)");
                StarlightGlass.status("Filters: Starlight GPU LUT Engine active");
            }
            return null;
        }

        int expectedMinPixels = lutSize > 1 ? (lutSize * lutSize * lutSize) : (w * h);
        long actualPixels = (long) safe.getWidth() * safe.getHeight();
        if (actualPixels < expectedMinPixels && lutSize > 1 && lutSize <= 64) {
            StarlightLogger.w("FILTER", "LUT pixel count mismatch (" + safe.getWidth() + "x" + safe.getHeight()
                    + " < " + lutSize + "^3); engaging safe GPU LUT fallback");
            return null;
        }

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
        Bitmap prev = sLastLutCopy;
        sLastLutCopy = null;
        sLastLutCubeDim = 0;
        if (prev != null && !prev.isRecycled()) {
            try {
                prev.recycle();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void cacheActiveLut(Bitmap safeArgb) {
        try {
            int w = safeArgb.getWidth();
            int h = safeArgb.getHeight();
            int dim = inferLutCubeDim(w, h);
            if (dim > 0) {
                Bitmap next = safeArgb.copy(Bitmap.Config.ARGB_8888, false);
                if (next != null) {
                    Bitmap prev = sLastLutCopy;
                    sLastLutCopy = next;
                    sLastLutCubeDim = dim;
                    if (prev != null && prev != next && !prev.isRecycled()) {
                        try {
                            prev.recycle();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Infers the 3D-LUT cube dimension N for all canonical tiled & strip layouts where
     * {@code (w / N) * (h / N) == N}:
     *   - 512x512  -> 64 (8x8 grid of 64x64)
     *   - 64x64    -> 16 (4x4 grid of 16x16)
     *   - 256x128 / 128x256 -> 32 (8x4 or 4x8 grid of 32x32)
     *   - 256x16 / 16x256   -> 16 (strip)
     *   - 1024x32 / 32x1024 -> 32 (strip)
     *   - 4096x64 / 64x4096 -> 64 (strip)
     */
    public static int inferLutCubeDim(int w, int h) {
        if (w <= 0 || h <= 0) return 0;
        if (w == 512 && h == 512) return 64;
        if (w == 64 && h == 64) return 16;
        if ((w == 256 && h == 128) || (w == 128 && h == 256)) return 32;
        if (w == h * h && (h == 16 || h == 32 || h == 64)) return h;
        if (h == w * w && (w == 16 || w == 32 || w == 64)) return w;
        return 0;
    }

    private static Bitmap toContiguousSoftwareArgb8888(Bitmap src) {
        try {
            int w = src.getWidth();
            int h = src.getHeight();
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            Paint paint = new Paint();
            paint.setFilterBitmap(false);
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

    public static boolean hasActiveLut() {
        Bitmap lut = sLastLutCopy;
        return lut != null && !lut.isRecycled() && sLastLutCubeDim > 0;
    }

    /**
     * Exact 8-corner trilinear 3D-LUT lookup supporting any tiled or strip layout satisfying
     * {@code (lw / dim) * (lh / dim) == dim}. Eliminates color banding from nearest-neighbor lookup.
     */
    public static int sampleLutTrilinear(int[] lutPixels, int lw, int lh, int dim, int r, int g, int b) {
        if (lutPixels == null || dim < 2 || lw < dim || lh < dim) {
            return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        }
        int cols = lw / dim;
        int rows = lh / dim;
        if (cols <= 0 || rows <= 0 || cols * rows < dim) {
            return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
        }

        double scale = (dim - 1) / 255.0d;
        double rf = Math.max(0.0d, Math.min(dim - 1, r * scale));
        double gf = Math.max(0.0d, Math.min(dim - 1, g * scale));
        double bf = Math.max(0.0d, Math.min(dim - 1, b * scale));

        int r0 = (int) Math.floor(rf);
        int g0 = (int) Math.floor(gf);
        int b0 = (int) Math.floor(bf);
        int r1 = Math.min(dim - 1, r0 + 1);
        int g1 = Math.min(dim - 1, g0 + 1);
        int b1 = Math.min(dim - 1, b0 + 1);

        double dr = rf - r0;
        double dg = gf - g0;
        double db = bf - b0;

        int c000 = fetchLutTexel(lutPixels, lw, dim, cols, r0, g0, b0);
        int c100 = fetchLutTexel(lutPixels, lw, dim, cols, r1, g0, b0);
        int c010 = fetchLutTexel(lutPixels, lw, dim, cols, r0, g1, b0);
        int c110 = fetchLutTexel(lutPixels, lw, dim, cols, r1, g1, b0);
        int c001 = fetchLutTexel(lutPixels, lw, dim, cols, r0, g0, b1);
        int c101 = fetchLutTexel(lutPixels, lw, dim, cols, r1, g0, b1);
        int c011 = fetchLutTexel(lutPixels, lw, dim, cols, r0, g1, b1);
        int c111 = fetchLutTexel(lutPixels, lw, dim, cols, r1, g1, b1);

        int outR = trilinearChannel(
                (c000 >> 16) & 0xFF, (c100 >> 16) & 0xFF, (c010 >> 16) & 0xFF, (c110 >> 16) & 0xFF,
                (c001 >> 16) & 0xFF, (c101 >> 16) & 0xFF, (c011 >> 16) & 0xFF, (c111 >> 16) & 0xFF,
                dr, dg, db);
        int outG = trilinearChannel(
                (c000 >> 8) & 0xFF, (c100 >> 8) & 0xFF, (c010 >> 8) & 0xFF, (c110 >> 8) & 0xFF,
                (c001 >> 8) & 0xFF, (c101 >> 8) & 0xFF, (c011 >> 8) & 0xFF, (c111 >> 8) & 0xFF,
                dr, dg, db);
        int outB = trilinearChannel(
                c000 & 0xFF, c100 & 0xFF, c010 & 0xFF, c110 & 0xFF,
                c001 & 0xFF, c101 & 0xFF, c011 & 0xFF, c111 & 0xFF,
                dr, dg, db);

        return 0xFF000000 | (outR << 16) | (outG << 8) | outB;
    }

    private static int fetchLutTexel(int[] lutPixels, int lw, int dim, int cols, int ri, int gi, int bi) {
        int tileX = bi % cols;
        int tileY = bi / cols;
        int lx = tileX * dim + ri;
        int ly = tileY * dim + gi;
        int idx = ly * lw + lx;
        if (idx < 0 || idx >= lutPixels.length) return 0xFF000000;
        return lutPixels[idx];
    }

    private static int trilinearChannel(int c000, int c100, int c010, int c110,
                                        int c001, int c101, int c011, int c111,
                                        double dr, double dg, double db) {
        double c00 = c000 + (c100 - c000) * dr;
        double c10 = c010 + (c110 - c010) * dr;
        double c01 = c001 + (c101 - c001) * dr;
        double c11 = c011 + (c111 - c011) * dr;
        double c0 = c00 + (c10 - c00) * dg;
        double c1 = c01 + (c11 - c01) * dg;
        int v = (int) Math.round(c0 + (c1 - c0) * db);
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    /**
     * Applies the cached 3D-LUT using trilinear interpolation when fallback is active.
     * Returns {@code null} if no LUT was applied (so standalone callers never write ungraded duplicates).
     */
    public static Bitmap applyFallbackLutOrNull(Context ctx, Bitmap photo) {
        if (photo == null || photo.isRecycled() || !isGpuFallbackActive(ctx)) {
            return null;
        }
        Bitmap lut = sLastLutCopy;
        int dim = sLastLutCubeDim;
        if (lut == null || lut.isRecycled() || dim < 2) {
            return null;
        }
        try {
            int lw = lut.getWidth();
            int lh = lut.getHeight();
            int cols = lw / dim;
            int rows = lh / dim;
            if (cols <= 0 || rows <= 0 || cols * rows != dim) {
                return null;
            }
            int[] lutPixels = new int[lw * lh];
            lut.getPixels(lutPixels, 0, lw, 0, 0, lw, lh);

            Bitmap target = photo.isMutable() && photo.getConfig() == Bitmap.Config.ARGB_8888
                    ? photo
                    : photo.copy(Bitmap.Config.ARGB_8888, true);
            if (target == null) {
                return null;
            }
            int pw = target.getWidth();
            int ph = target.getHeight();
            int[] row = new int[pw];
            for (int y = 0; y < ph; y++) {
                target.getPixels(row, 0, pw, 0, y, pw, 1);
                for (int x = 0; x < pw; x++) {
                    int c = row[x];
                    int a = c & 0xFF000000;
                    int r = (c >> 16) & 0xFF;
                    int g = (c >> 8) & 0xFF;
                    int b = c & 0xFF;
                    int mapped = sampleLutTrilinear(lutPixels, lw, lh, dim, r, g, b);
                    row[x] = a | (mapped & 0x00FFFFFF);
                }
                target.setPixels(row, 0, pw, 0, y, pw, 1);
            }
            if (target != photo) {
                photo.recycle();
            }
            StarlightLogger.i("FILTER", String.format(Locale.US,
                    "Applied Starlight trilinear 3D-LUT (%dx%d cube=%d) to %dx%d photo",
                    lw, lh, dim, pw, ph));
            return target;
        } catch (Throwable t) {
            StarlightLogger.w("FILTER", "applyFallbackLutOrNull failed: " + t.getMessage());
            return null;
        }
    }

    public static Bitmap applyFallbackLutIfActive(Context ctx, Bitmap photo) {
        Bitmap graded = applyFallbackLutOrNull(ctx, photo);
        return graded != null ? graded : photo;
    }

    /**
     * Zero-argument verifier-safe fallback for missing obfu_res/ filter & beauty thumbnail assets
     * when R8 reuses parameter registers before AssetManager.open().
     */
    public static android.graphics.drawable.Drawable safeFallbackDrawable() {
        return safeFallbackDrawableForAsset(null);
    }

    /**
     * String-path verifier-safe fallback for missing obfu_res/ assets (called directly from
     * AssetManager.open(String) catch handlers without relying on dead p0/p1 parameter registers).
     */
    public static android.graphics.drawable.Drawable safeFallbackDrawableForAsset(String assetPath) {
        StarlightLogger.w("FILTER", "Recovered missing obfu_res asset: "
                + (assetPath != null ? assetPath : "<unknown>"));
        return new android.graphics.drawable.ColorDrawable(0x00000000);
    }

    /**
     * Safe fallback for missing obfu_res/ filter & beauty thumbnail assets on Android 17
     * (prevents fatal FileNotFoundException when opening the Filters/Beauty pencil drawer).
     */
    public static android.graphics.drawable.Drawable safeFallbackDrawable(
            android.content.res.Resources res, int resId, android.content.res.Resources.Theme theme) {
        if (res != null && resId != 0) {
            try {
                android.graphics.drawable.Drawable d = res.getDrawable(resId, theme);
                if (d != null) return d;
            } catch (Throwable ignored) {
            }
        }
        StarlightLogger.w("FILTER", "Recovered missing obfu_res drawable 0x" + Integer.toHexString(resId));
        return new android.graphics.drawable.ColorDrawable(0x00000000);
    }
}
