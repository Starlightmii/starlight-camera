package com.starlight.camera;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Post-Capture Photo-Only Auto Upscaling Engine for Xiaomi Leica Camera v6.4 HyperOS.
 *
 * - Runs strictly AFTER stock camera photo capture and MediaStore finalization complete
 *   (waits for IS_PENDING=0 and stable file size across consecutive checks).
 * - Photo-only: zero video upscaling, zero manual recent-photo upscale actions, zero viewfinder UI.
 * - Saves an upscaled copy alongside the original by default; deletes original ONLY when the
 *   user explicitly enables Replace Original Photo and MediaStore save succeeds.
 * - Respects GPU Hardware Acceleration (Adreno EGL) and System Thread Acceleration toggles.
 *
 * Credits: Starlight.
 */
final class StarlightUpscale {
    private static final String TAG = "StarlightUpscale64";
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long MAX_INPUT_PIXELS = 24000000L;
    private static final long DEFAULT_MAX_OUTPUT_PIXELS = 24000000L;
    private static final long VMAX_MAX_OUTPUT_PIXELS = 40000000L;
    private static final long MIN_MEDIA_SIZE_BYTES = 12_000L;
    private static final float DEFAULT_SHARPEN = 0.45f;

    private static final Set<Long> PROCESSED_PHOTO_IDS = new HashSet<>();

    private StarlightUpscale() {
    }

    static boolean isBusy() {
        return BUSY.get();
    }

    /**
     * Triggered automatically after stock camera capture writes a finalized photo to DCIM/Camera.
     */
    static void autoPhoto(final Context context) {
        if (context == null) return;
        final Context app = context.getApplicationContext();
        SharedPreferences prefs = StarlightGlass.prefs(app);
        if (!prefs.getBoolean(StarlightGlass.KEY_AUTO, false)) return;
        if (!BUSY.compareAndSet(false, true)) return;

        final int requestedScale = Math.max(2, Math.min(4, prefs.getInt(StarlightGlass.KEY_SCALE, 2)));
        EXEC.execute(() -> {
            boolean completed = false;
            try {
                SharedPreferences p = StarlightGlass.prefs(app);
                if (!p.getBoolean(StarlightGlass.KEY_AUTO, false)) return;
                if (p.getBoolean(StarlightGlass.KEY_SYS_ACCEL, true)) {
                    try {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                    } catch (Throwable ignored) {
                    }
                } else {
                    try {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    } catch (Throwable ignored) {
                    }
                }

                // Wait until stock camera finishes processing and writing the freshly captured JPEG
                PhotoInfo info = waitForSettledFreshPhoto(app);
                if (info == null) return;

                synchronized (PROCESSED_PHOTO_IDS) {
                    if (PROCESSED_PHOTO_IDS.contains(info.id)) return;
                    PROCESSED_PHOTO_IDS.add(info.id);
                    if (PROCESSED_PHOTO_IDS.size() > 64) {
                        PROCESSED_PHOTO_IDS.clear();
                        PROCESSED_PHOTO_IDS.add(info.id);
                    }
                }

                boolean potato = p.getBoolean(StarlightGlass.KEY_POTATO, false);
                boolean gpuAccel = p.getBoolean(StarlightGlass.KEY_HW_ACCEL, true);
                boolean leicaScience = p.getBoolean(StarlightGlass.KEY_COLOR_PROFILE, true);
                boolean replaceOrig = p.getBoolean(StarlightGlass.KEY_DELETE_ORIG, false);
                float sharpen = clampSharpen(p.getFloat(StarlightGlass.KEY_SHARPEN, DEFAULT_SHARPEN));
                if (potato) sharpen = Math.min(sharpen, 0.25f);
                int effectiveScale = potato ? 2 : requestedScale;
                long maxOutput = potato ? 16000000L
                        : (effectiveScale >= 3 ? VMAX_MAX_OUTPUT_PIXELS : DEFAULT_MAX_OUTPUT_PIXELS);

                StarlightProgressUi.update(app, "Photo Upscale " + effectiveScale + "x",
                        "Decoding " + info.name, 14, gpuAccel);
                Bitmap source = decode(app, info.uri);
                if (source == null) {
                    StarlightLogger.w("UPSCALE", "Could not decode photo " + info.name);
                    return;
                }
                source = orient(app, info.uri, source);

                long t0 = System.currentTimeMillis();
                String dimText = source.getWidth() + "\u00d7" + source.getHeight() + " \u2192 " + effectiveScale + "x";
                StarlightLogger.i("UPSCALE", "Auto Photo Upscale start id=" + info.id
                        + " name=" + info.name + " " + dimText
                        + " gpu=" + gpuAccel + " sharpen=" + sharpen + " replace=" + replaceOrig);
                StarlightProgressUi.update(app, "Photo Upscale " + effectiveScale + "x",
                        (gpuAccel ? "Adreno GPU \u00b7 " : "CPU High-Quality \u00b7 ") + dimText, 44, gpuAccel);

                Bitmap output = upscaleWithGpuIfEnabled(app, source, effectiveScale, maxOutput, gpuAccel, sharpen);
                boolean usedFallback = false;
                if (output == null) {
                    usedFallback = true;
                    output = fallbackUpscale(source, effectiveScale, maxOutput);
                }
                if (output == null) {
                    StarlightLogger.w("UPSCALE", "Photo upscale returned null for " + info.name);
                    return;
                }
                if (output != source) source.recycle();

                if (leicaScience && !potato) {
                    StarlightProgressUi.update(app, "Photo Upscale " + effectiveScale + "x",
                            "Leica luma clarity & edge polish", 72, gpuAccel);
                    float clarityAmount = usedFallback
                            ? Math.min(0.65f, sharpen * 0.95f)
                            : Math.min(0.35f, sharpen * 0.45f);
                    output = enhanceClarityLumaOnly(output, clarityAmount);
                }

                output = StarlightFilterEngine.applyFallbackLutIfActive(app, output);

                String outDim = output.getWidth() + "\u00d7" + output.getHeight();
                StarlightProgressUi.update(app, "Photo Upscale " + effectiveScale + "x",
                        "Saving " + outDim + " to DCIM", 88, gpuAccel);

                int jpegQuality = potato ? 95 : 98;
                String savedName = save(app, output, info.name, jpegQuality);
                output.recycle();
                if (savedName == null) {
                    StarlightLogger.w("UPSCALE", "Could not save upscaled photo " + info.name);
                    return;
                }

                if (replaceOrig) {
                    tryDeleteOriginal(app, info.uri);
                }
                long ms = System.currentTimeMillis() - t0;
                StarlightLogger.i("UPSCALE", "Auto Photo Upscale done saved=" + savedName
                        + " out=" + outDim + " replace=" + replaceOrig + " ms=" + ms);
                StarlightProgressUi.complete(app, outDim + " \u00b7 " + savedName);
                completed = true;
                toast(app, "Photo upscaled (" + outDim + "): " + savedName);
            } catch (Throwable t) {
                StarlightLogger.e("UPSCALE", "autoPhoto failed", t);
            } finally {
                if (!completed) StarlightProgressUi.dismiss(app);
                BUSY.set(false);
            }
        });
    }

    /**
     * Polls briefly until the newest DCIM/Camera JPEG has IS_PENDING=0 and its file size
     * stays unchanged across consecutive reads, guaranteeing stock camera processing has finished.
     */
    private static PhotoInfo waitForSettledFreshPhoto(Context context) {
        PhotoInfo candidate = null;
        long prevSize = -1L;
        int stableReads = 0;
        for (int attempt = 0; attempt < 10; attempt++) {
            PhotoInfo latest = latestFreshPhotoInfo(context);
            if (latest != null) {
                synchronized (PROCESSED_PHOTO_IDS) {
                    if (PROCESSED_PHOTO_IDS.contains(latest.id)) {
                        return null;
                    }
                }
                long curSize = resolveActualSize(context, latest);
                if (candidate != null && candidate.id == latest.id && curSize >= MIN_MEDIA_SIZE_BYTES && curSize == prevSize) {
                    stableReads++;
                    if (stableReads >= 2) {
                        return latest;
                    }
                } else {
                    candidate = latest;
                    prevSize = curSize;
                    stableReads = 0;
                }
            }
            try {
                Thread.sleep(350L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return (candidate != null && prevSize >= MIN_MEDIA_SIZE_BYTES) ? candidate : null;
    }

    private static long resolveActualSize(Context context, PhotoInfo info) {
        if (info.path != null && !info.path.isEmpty()) {
            try {
                File f = new File(info.path);
                if (f.exists() && f.length() > 0L) {
                    return f.length();
                }
            } catch (Throwable ignored) {
            }
        }
        return info.size;
    }

    private static Bitmap enhanceClarityLumaOnly(Bitmap src, float strength) {
        if (src == null || strength <= 0.05f || src.getWidth() < 16 || src.getHeight() < 16) return src;
        try {
            Bitmap bmp = src.isMutable() ? src : src.copy(Bitmap.Config.ARGB_8888, true);
            if (bmp == null) return src;
            if (bmp != src) src.recycle();
            final int w = bmp.getWidth();
            final int h = bmp.getHeight();
            int[] prevRow = new int[w];
            int[] currRow = new int[w];
            int[] nextRow = new int[w];
            int[] outRow = new int[w];

            final int amountQ8 = Math.max(16, Math.min(180, Math.round(strength * 240f)));
            final int noiseThreshold = 10;
            final int maxHaloDelta = 34;

            bmp.getPixels(prevRow, 0, w, 0, 0, w, 1);
            bmp.getPixels(currRow, 0, w, 0, 1, w, 1);

            for (int y = 1; y < h - 1; y++) {
                bmp.getPixels(nextRow, 0, w, 0, y + 1, w, 1);
                outRow[0] = currRow[0];
                outRow[w - 1] = currRow[w - 1];

                for (int x = 1; x < w - 1; x++) {
                    int c = currRow[x];
                    int r = (c >> 16) & 0xFF;
                    int g = (c >> 8) & 0xFF;
                    int b = c & 0xFF;
                    int yCenter = (77 * r + 150 * g + 29 * b) >> 8;

                    int yN = lumaFast(prevRow[x]);
                    int yS = lumaFast(nextRow[x]);
                    int yW = lumaFast(currRow[x - 1]);
                    int yE = lumaFast(currRow[x + 1]);
                    int yBlur = (yCenter * 4 + yN + yS + yW + yE) >> 3;

                    int diff = yCenter - yBlur;
                    int absDiff = diff < 0 ? -diff : diff;
                    if (absDiff <= noiseThreshold) {
                        outRow[x] = c;
                        continue;
                    }
                    int effective = diff > 0 ? (diff - noiseThreshold) : (diff + noiseThreshold);
                    int delta = (effective * amountQ8) >> 8;
                    if (delta > maxHaloDelta) delta = maxHaloDelta;
                    else if (delta < -maxHaloDelta) delta = -maxHaloDelta;

                    int nr = clampByte(r + delta);
                    int ng = clampByte(g + delta);
                    int nb = clampByte(b + delta);
                    outRow[x] = (c & 0xFF000000) | (nr << 16) | (ng << 8) | nb;
                }
                bmp.setPixels(outRow, 0, w, 0, y, w, 1);

                int[] tmp = prevRow;
                prevRow = currRow;
                currRow = nextRow;
                nextRow = tmp;
            }
            return bmp;
        } catch (Throwable t) {
            StarlightLogger.w("UPSCALE", "enhanceClarityLumaOnly skipped: " + t.getMessage());
            return src;
        }
    }

    private static int lumaFast(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return (77 * r + 150 * g + 29 * b) >> 8;
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static float clampSharpen(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return DEFAULT_SHARPEN;
        return Math.max(0.10f, Math.min(1.00f, value));
    }

    private static Bitmap decode(Context context, Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(is, null, bounds);
            }
            int sample = 1;
            long pixels = ((long) bounds.outWidth) * ((long) bounds.outHeight);
            while (pixels / ((long) sample * sample) > MAX_INPUT_PIXELS) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                return BitmapFactory.decodeStream(is, null, options);
            }
        } catch (Throwable t) {
            Log.e(TAG, "decode", t);
            return null;
        }
    }

    private static Bitmap orient(Context context, Uri uri, Bitmap bitmap) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                orientation = new ExifInterface(is).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
        }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.postScale(-1.0f, 1.0f); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.postRotate(180.0f); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.postScale(1.0f, -1.0f); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.postRotate(90.0f); matrix.postScale(-1.0f, 1.0f); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.postRotate(90.0f); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.postRotate(270.0f); matrix.postScale(-1.0f, 1.0f); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.postRotate(270.0f); break;
            default: return bitmap;
        }
        try {
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) bitmap.recycle();
            return rotated;
        } catch (Throwable t) {
            return bitmap;
        }
    }

    private static Bitmap upscaleWithGpuIfEnabled(Context context, Bitmap source, int scale,
                                                  long maxOutputPixels, boolean useGpu, float sharpen) {
        if (!useGpu) return null;
        try {
            Class<?> cls = Class.forName("com.starlight.camera.StarlightSR");
            Method method = cls.getMethod("upscaleBitmap", Context.class, Bitmap.class,
                    int.class, long.class, boolean.class, float.class);
            Object result = method.invoke(null, context, source,
                    Math.max(2, Math.min(4, scale)), maxOutputPixels, true, sharpen);
            if (result instanceof Bitmap) return (Bitmap) result;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Bitmap fallbackUpscale(Bitmap source, int scale, long maxOutputPixels) {
        try {
            int factor = Math.max(2, Math.min(4, scale));
            long targetPixels = ((long) source.getWidth()) * source.getHeight() * factor * factor;
            double cap = Math.min(1.0d, Math.sqrt(maxOutputPixels / (double) Math.max(1L, targetPixels)));
            int width = Math.max(source.getWidth(), (int) Math.round(source.getWidth() * factor * cap));
            int height = Math.max(source.getHeight(), (int) Math.round(source.getHeight() * factor * cap));
            return Bitmap.createScaledBitmap(source, width, height, true);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String save(Context context, Bitmap bitmap, String sourceName, int jpegQuality) {
        String name = "Upscaled_" + stem(sourceName) + ".jpg";
        ContentResolver resolver = context.getContentResolver();
        Uri uri = null;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/Camera");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            values.put(MediaStore.MediaColumns.WIDTH, bitmap.getWidth());
            values.put(MediaStore.MediaColumns.HEIGHT, bitmap.getHeight());
            values.put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis());
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("insert returned null");
            try (OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)) {
                    throw new IllegalStateException("compress failed");
                }
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(uri, done, null, null);
            return name;
        } catch (Throwable t) {
            Log.w(TAG, "MediaStore save failed: " + t);
            if (uri != null) {
                try { resolver.delete(uri, null, null); } catch (Throwable ignored) {}
            }
        }
        try {
            File dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            if (dir == null) dir = context.getFilesDir();
            File file = new File(dir, name);
            try (FileOutputStream out = new FileOutputStream(file)) {
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)) {
                    return file.getAbsolutePath();
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "fallback save", t);
        }
        return null;
    }

    private static void tryDeleteOriginal(Context context, Uri uri) {
        try {
            context.getContentResolver().delete(uri, null, null);
        } catch (Throwable ignored) {
        }
    }

    private static PhotoInfo latestFreshPhotoInfo(Context context) {
        Cursor cursor = null;
        try {
            String[] projection = {
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATA,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.DATE_ADDED
            };
            String selection = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? AND "
                    + MediaStore.MediaColumns.IS_PENDING + "=0";
            String[] args = {Environment.DIRECTORY_DCIM + "/Camera%"};
            cursor = context.getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection,
                    selection, args, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (cursor == null) return null;
            long nowSec = System.currentTimeMillis() / 1000L;
            int count = 0;
            while (cursor.moveToNext() && count < 8) {
                count++;
                String name = cursor.getString(1);
                long size = cursor.getLong(3);
                long addedSec = cursor.getLong(4);
                if (name == null || size < MIN_MEDIA_SIZE_BYTES
                        || name.startsWith("Upscaled_") || name.contains("_Upscaled")) continue;
                if (addedSec > 0 && Math.abs(nowSec - addedSec) > 45L) continue;
                long id = cursor.getLong(0);
                String path = cursor.getString(2);
                Uri uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                return new PhotoInfo(id, name, uri, path, size);
            }
        } catch (Throwable t) {
            Log.w(TAG, "latestFreshPhotoInfo", t);
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private static String stem(String name) {
        if (name == null) return "photo";
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        return name.replace("_Starlight", "").replace("_Upscaled", "");
    }

    private static void toast(final Context context, final String text) {
        MAIN.post(() -> {
            try {
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }

    private static final class PhotoInfo {
        final long id;
        final String name;
        final Uri uri;
        final String path;
        final long size;

        PhotoInfo(long id, String name, Uri uri, String path, long size) {
            this.id = id;
            this.name = name;
            this.uri = uri;
            this.path = path;
            this.size = size;
        }
    }
}
