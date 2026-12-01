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
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Deterministic GPU-accelerated StarUpscale photo & video bridge for MIUI Camera 6.1 (ColorOS 17 sweet/sweetin).
 * Features:
 * - EGL/GLES GPU tiled upscaling via StarlightSR/StarlightGL with Lanczos3 fallback
 * - System thread acceleration (Process.THREAD_PRIORITY_DISPLAY)
 * - Live Android progress notification + ColorOS 17 Liquid Glass on-screen processing ring
 * - Calibrated 0.45f sharpen default, DNG TIFF orientation fallback, safe delete-original after verified save
 * Credits: Starlight.
 */
final class StarlightUpscale {
    private static final String TAG = "StarlightUpscale";
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final AtomicBoolean BUSY = new AtomicBoolean(false);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long MAX_INPUT_PIXELS = 24000000L;
    private static final long DEFAULT_MAX_OUTPUT_PIXELS = 24000000L;
    private static final long VMAX_MAX_OUTPUT_PIXELS = 40000000L;
    private static final float DEFAULT_SHARPEN = 0.45f;
    private static long sLastAutoPhotoId = -1L;
    private static long sLastAutoVideoId = -1L;

    private StarlightUpscale() {
    }

    static boolean isBusy() {
        return BUSY.get();
    }

    static void latestPhoto(final Context context, final int scale) {
        latestPhoto(context, scale, false);
    }

    private static void latestPhoto(final Context context, final int scale, final boolean auto) {
        if (context == null) {
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
            if (!auto) {
                toast(context, "StarUpscale is already processing");
            }
            return;
        }
        final Context app = context.getApplicationContext();
        EXEC.execute(() -> {
            boolean completed = false;
            try {
                SharedPreferences p = StarlightGlass.prefs(app);
                if (p.getBoolean(StarlightGlass.KEY_SYS_ACCEL, true)) {
                    try {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                    } catch (Throwable ignored) {
                    }
                }
                PhotoInfo info = latestPhotoInfo(app);
                if (info == null) {
                    if (!auto) {
                        toast(app, "No recent photo found");
                    }
                    return;
                }
                if (auto) {
                    synchronized (StarlightUpscale.class) {
                        if (info.id == sLastAutoPhotoId) {
                            return;
                        }
                        sLastAutoPhotoId = info.id;
                    }
                }
                boolean potato = p.getBoolean(StarlightGlass.KEY_POTATO, false);
                boolean gpuAccel = p.getBoolean(StarlightGlass.KEY_HW_ACCEL, true);
                float sharpen = clampSharpen(p.getFloat(StarlightGlass.KEY_SHARPEN, DEFAULT_SHARPEN));
                if (potato) {
                    sharpen = Math.min(sharpen, 0.25f);
                }
                int effectiveScale = potato ? 2 : Math.max(2, Math.min(4, scale));
                long maxOutput = potato ? 16000000L
                        : (effectiveScale >= 3 ? VMAX_MAX_OUTPUT_PIXELS : DEFAULT_MAX_OUTPUT_PIXELS);

                StarlightProgressUi.update(app, "StarUpscale " + effectiveScale + "x",
                        "Decoding " + info.name, 14, gpuAccel);
                StarlightGlass.progress(true, 14);
                Bitmap source = decode(app, info.uri);
                if (source == null) {
                    toast(app, "Could not decode photo");
                    return;
                }
                source = orient(app, info.uri, info.path, source);

                long t0 = System.currentTimeMillis();
                String dimText = source.getWidth() + "\u00d7" + source.getHeight() + " \u2192 " + effectiveScale + "x";
                StarlightLogger.i("UPSCALE", "Photo SR start name=" + info.name + " " + dimText
                        + " gpu=" + gpuAccel + " sharpen=" + sharpen + " potato=" + potato);
                StarlightProgressUi.update(app, "StarUpscale " + effectiveScale + "x",
                        (gpuAccel ? "Adreno EGL SR \u00b7 " : "Lanczos3 SR \u00b7 ") + dimText, 44, gpuAccel);
                StarlightGlass.progress(true, 44);

                Bitmap output = upscaleWithStarlight(app, source, effectiveScale, maxOutput, gpuAccel, sharpen);
                boolean usedFallback = false;
                if (output == null) {
                    usedFallback = true;
                    output = fallbackUpscale(source, effectiveScale, maxOutput);
                }
                if (output == null) {
                    StarlightLogger.w("UPSCALE", "Photo SR returned null for " + info.name);
                    toast(app, "StarUpscale failed");
                    return;
                }
                if (output != source) {
                    source.recycle();
                }

                String outDim = output.getWidth() + "\u00d7" + output.getHeight();
                StarlightProgressUi.update(app, "StarUpscale " + effectiveScale + "x",
                        "Saving " + outDim + " to DCIM", 86, gpuAccel);
                StarlightGlass.progress(true, 86);

                int jpegQuality = potato ? 95 : 98;
                String savedName = save(app, output, info.name, jpegQuality);
                output.recycle();
                if (savedName == null) {
                    StarlightLogger.w("UPSCALE", "Could not save upscaled photo " + info.name);
                    toast(app, "Could not save upscaled photo");
                } else {
                    if (auto && p.getBoolean(StarlightGlass.KEY_DELETE_ORIG, false)) {
                        tryDeleteOriginal(app, info.uri);
                    }
                    long ms = System.currentTimeMillis() - t0;
                    StarlightLogger.i("UPSCALE", "Photo SR done saved=" + savedName + " out=" + outDim
                            + " fallback=" + usedFallback + " ms=" + ms);
                    StarlightGlass.progress(true, 100);
                    StarlightProgressUi.complete(app, outDim + " \u00b7 " + savedName);
                    completed = true;
                    toast(app, "StarUpscale saved: " + savedName);
                }
            } catch (Throwable t) {
                StarlightLogger.e("UPSCALE", "latestPhoto failed", t);
                toast(app, "StarUpscale error: " + t.getMessage());
                StarlightGlass.status("StarUpscale error");
            } finally {
                StarlightGlass.progress(false, 0);
                if (!completed) {
                    StarlightProgressUi.dismiss(app);
                }
                BUSY.set(false);
            }
        });
    }

    static void autoPhoto(Context context) {
        if (context == null || !StarlightGlass.prefs(context).getBoolean(StarlightGlass.KEY_AUTO, false)) {
            return;
        }
        int scale = StarlightGlass.prefs(context).getInt(StarlightGlass.KEY_SCALE, 2);
        latestPhoto(context, Math.max(2, Math.min(4, scale)), true);
    }

    static void autoVideo(Context context) {
        if (context == null) {
            return;
        }
        SharedPreferences p = StarlightGlass.prefs(context);
        if (p.getBoolean(StarlightGlass.KEY_POTATO, false)
                || !p.getBoolean(StarlightGlass.KEY_AUTO_VIDEO, false)) {
            return;
        }
        latestVideo(context, true);
    }

    static void latestVideo(final Context context) {
        latestVideo(context, false);
    }

    private static void latestVideo(final Context context, final boolean auto) {
        if (context == null) {
            return;
        }
        if (!BUSY.compareAndSet(false, true)) {
            if (!auto) {
                toast(context, "StarUpscale is already processing");
            }
            return;
        }
        final Context app = context.getApplicationContext();
        EXEC.execute(() -> {
            boolean completed = false;
            try {
                SharedPreferences p = StarlightGlass.prefs(app);
                boolean gpuAccel = p.getBoolean(StarlightGlass.KEY_HW_ACCEL, true);
                if (p.getBoolean(StarlightGlass.KEY_SYS_ACCEL, true)) {
                    try {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
                    } catch (Throwable ignored) {
                    }
                }
                VideoInfo info = latestVideoInfo(app);
                if (info == null) {
                    if (!auto) {
                        toast(app, "No recent video found");
                    }
                    return;
                }
                if (auto) {
                    synchronized (StarlightUpscale.class) {
                        if (info.id == sLastAutoVideoId) {
                            return;
                        }
                        sLastAutoVideoId = info.id;
                    }
                }
                StarlightProgressUi.update(app, "Video SR", "Preparing " + info.name, 16, gpuAccel);
                StarlightGlass.progress(true, 16);

                File input = info.file;
                boolean copiedToCache = false;
                if (input == null || !input.exists() || !input.canRead()) {
                    input = copyToCache(app, info.uri, info.name);
                    copiedToCache = true;
                }
                if (input == null) {
                    toast(app, "Could not read video");
                    return;
                }
                File parent = input.getParentFile();
                long started = System.currentTimeMillis();
                int scale = Math.max(2, Math.min(4, p.getInt(StarlightGlass.KEY_SCALE, 2)));
                StarlightLogger.i("UPSCALE", "Video SR start file=" + info.name + " scale=" + scale + "x gpu=" + gpuAccel);
                StarlightProgressUi.update(app, "Video SR " + scale + "x",
                        "GPU MediaCodec GL transcode", 52, gpuAccel);
                StarlightGlass.progress(true, 52);

                boolean ok = processVideo(app, input, scale);
                if (!ok) {
                    StarlightLogger.w("UPSCALE", "Video SR transcode returned false for " + info.name);
                    toast(app, "Video enhancement failed");
                    StarlightGlass.status("Video SR failed");
                    return;
                }
                StarlightProgressUi.update(app, "Video SR " + scale + "x",
                        "Importing enhanced clip", 88, gpuAccel);
                StarlightGlass.progress(true, 88);

                File output = newestVideo(parent, started, input);
                if (output != null && output.getParentFile() != null
                        && output.getParentFile().getAbsolutePath().equals(app.getCacheDir().getAbsolutePath())) {
                    String imported = importVideo(app, output);
                    output.delete();
                    if (copiedToCache) {
                        input.delete();
                    }
                    if (imported != null) {
                        StarlightLogger.i("UPSCALE", "Video SR imported=" + imported
                                + " ms=" + (System.currentTimeMillis() - started));
                        StarlightGlass.progress(true, 100);
                        StarlightProgressUi.complete(app, "Saved " + imported);
                        completed = true;
                        toast(app, "Video SR saved: " + imported);
                        return;
                    }
                }
                if (copiedToCache) {
                    input.delete();
                }
                StarlightLogger.i("UPSCALE", "Video SR completed ms=" + (System.currentTimeMillis() - started));
                StarlightGlass.progress(true, 100);
                StarlightProgressUi.complete(app, "Video enhanced");
                completed = true;
                toast(app, "Video enhanced");
            } catch (Throwable t) {
                StarlightLogger.e("UPSCALE", "latestVideo failed", t);
                toast(app, "Video enhancement error: " + t.getMessage());
                StarlightGlass.status("Video SR error");
            } finally {
                StarlightGlass.progress(false, 0);
                if (!completed) {
                    StarlightProgressUi.dismiss(app);
                }
                BUSY.set(false);
            }
        });
    }

    private static float clampSharpen(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return DEFAULT_SHARPEN;
        }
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
            while (pixels / ((long) sample * sample) > MAX_INPUT_PIXELS) {
                sample *= 2;
            }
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

    private static Bitmap orient(Context context, Uri uri, String path, Bitmap bitmap) {
        int orientation = ExifInterface.ORIENTATION_NORMAL;
        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is != null) {
                orientation = new ExifInterface(is).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            }
        } catch (Throwable ignored) {
        }
        if (orientation == ExifInterface.ORIENTATION_NORMAL && path != null && !path.isEmpty()) {
            try {
                Class<?> tiffCls = Class.forName("com.starlight.camera.StarlightTiff");
                Method readOri = tiffCls.getDeclaredMethod("readOrientation", File.class);
                readOri.setAccessible(true);
                Object res = readOri.invoke(null, new File(path));
                if (res instanceof Integer && ((Integer) res) > 0) {
                    orientation = (Integer) res;
                }
            } catch (Throwable ignored) {
            }
        }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                matrix.postScale(-1.0f, 1.0f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_180:
                matrix.postRotate(180.0f);
                break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL:
                matrix.postScale(1.0f, -1.0f);
                break;
            case ExifInterface.ORIENTATION_TRANSPOSE:
                matrix.postRotate(90.0f);
                matrix.postScale(-1.0f, 1.0f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_90:
                matrix.postRotate(90.0f);
                break;
            case ExifInterface.ORIENTATION_TRANSVERSE:
                matrix.postRotate(270.0f);
                matrix.postScale(-1.0f, 1.0f);
                break;
            case ExifInterface.ORIENTATION_ROTATE_270:
                matrix.postRotate(270.0f);
                break;
            default:
                return bitmap;
        }
        try {
            Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            if (rotated != bitmap) {
                bitmap.recycle();
            }
            return rotated;
        } catch (Throwable t) {
            return bitmap;
        }
    }

    private static Bitmap upscaleWithStarlight(Context context, Bitmap source, int scale,
                                               long maxOutputPixels, boolean useGpu, float sharpen) {
        try {
            Class<?> cls = Class.forName("com.starlight.camera.StarlightSR");
            Method method = cls.getMethod("upscaleBitmap", Context.class, Bitmap.class,
                    int.class, long.class, boolean.class, float.class);
            Object result = method.invoke(null, context, source,
                    Math.max(2, Math.min(4, scale)), maxOutputPixels, useGpu, sharpen);
            if (result instanceof Bitmap) {
                return (Bitmap) result;
            }
        } catch (Throwable t) {
            Log.w(TAG, "StarlightSR unavailable: " + t);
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
        String name = "Upscaled_" + stem(sourceName) + "_" + System.currentTimeMillis() + ".jpg";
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
            if (uri == null) {
                throw new IllegalStateException("insert returned null");
            }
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
                try {
                    resolver.delete(uri, null, null);
                } catch (Throwable ignored) {
                }
            }
        }
        try {
            File dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            if (dir == null) {
                dir = context.getFilesDir();
            }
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
        } catch (Throwable t) {
            Log.w(TAG, "deleteOriginal skipped: " + t);
        }
    }

    private static PhotoInfo latestPhotoInfo(Context context) {
        Cursor cursor = null;
        try {
            String[] projection = {
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATA
            };
            String selection = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            String[] args = {Environment.DIRECTORY_DCIM + "/Camera%"};
            cursor = context.getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection,
                    selection, args, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (cursor == null) {
                cursor = context.getContentResolver().query(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection,
                        null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            }
            if (cursor == null) {
                return null;
            }
            int count = 0;
            while (cursor.moveToNext() && count < 12) {
                count++;
                String name = cursor.getString(1);
                if (name == null || name.startsWith("Upscaled_") || name.contains("_Upscaled")) {
                    continue;
                }
                long id = cursor.getLong(0);
                String path = cursor.getString(2);
                Uri uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                return new PhotoInfo(id, name, uri, path);
            }
        } catch (Throwable t) {
            Log.w(TAG, "latestPhotoInfo", t);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private static VideoInfo latestVideoInfo(Context context) {
        Cursor cursor = null;
        try {
            String[] projection = {
                    MediaStore.MediaColumns._ID,
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.DATA
            };
            String selection = MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?";
            String[] args = {Environment.DIRECTORY_DCIM + "/Camera%"};
            cursor = context.getContentResolver().query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection,
                    selection, args, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (cursor == null) {
                cursor = context.getContentResolver().query(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, projection,
                        null, null, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            }
            if (cursor == null) {
                return null;
            }
            int count = 0;
            while (cursor.moveToNext() && count < 12) {
                count++;
                String name = cursor.getString(1);
                if (name == null || name.contains("_Starlight") || name.contains("_Upscaled")) {
                    continue;
                }
                long id = cursor.getLong(0);
                String path = cursor.getString(2);
                Uri uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id);
                return new VideoInfo(id, name, uri, path == null ? null : new File(path));
            }
        } catch (Throwable t) {
            Log.w(TAG, "latestVideoInfo", t);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private static File copyToCache(Context context, Uri uri, String name) {
        try {
            File file = new File(context.getCacheDir(), "starlight_sr_" + Math.abs(name.hashCode()) + ".mp4");
            try (InputStream in = context.getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(file)) {
                if (in == null) {
                    return null;
                }
                byte[] buffer = new byte[1024 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
            }
            return file;
        } catch (Throwable t) {
            Log.e(TAG, "copyToCache", t);
            return null;
        }
    }

    private static boolean processVideo(Context context, File input, int scale) {
        try {
            Class<?> cls = Class.forName("com.starlight.camera.StarlightVideoTranscoder");
            Method method = cls.getDeclaredMethod("process", Context.class, File.class,
                    int.class, int.class, int.class);
            method.setAccessible(true);
            Object result = method.invoke(null, context, input, scale, 24, 0);
            return result instanceof Boolean && (Boolean) result;
        } catch (Throwable t) {
            Log.e(TAG, "processVideo", t);
            return false;
        }
    }

    private static File newestVideo(File dir, long started, File input) {
        if (dir == null) {
            return null;
        }
        File[] files = dir.listFiles();
        if (files == null) {
            return null;
        }
        File newest = null;
        long newestTime = started - 2000L;
        for (File file : files) {
            if (file == null || !file.isFile() || file.equals(input)) {
                continue;
            }
            String lower = file.getName().toLowerCase(Locale.US);
            if (!lower.endsWith(".mp4") && !lower.endsWith(".mkv")) {
                continue;
            }
            if (file.lastModified() >= newestTime) {
                newest = file;
                newestTime = file.lastModified();
            }
        }
        return newest;
    }

    private static String importVideo(Context context, File file) {
        Uri uri = null;
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
            values.put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/Camera");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            uri = context.getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                return null;
            }
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                if (out == null) {
                    return null;
                }
                byte[] buffer = new byte[1024 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            context.getContentResolver().update(uri, done, null, null);
            return file.getName();
        } catch (Throwable t) {
            Log.e(TAG, "importVideo", t);
            if (uri != null) {
                try {
                    context.getContentResolver().delete(uri, null, null);
                } catch (Throwable ignored) {
                }
            }
            return null;
        }
    }

    private static String stem(String name) {
        if (name == null) {
            return "photo";
        }
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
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

        PhotoInfo(long id, String name, Uri uri, String path) {
            this.id = id;
            this.name = name;
            this.uri = uri;
            this.path = path;
        }
    }

    private static final class VideoInfo {
        final long id;
        final String name;
        final Uri uri;
        final File file;

        VideoInfo(long id, String name, Uri uri, File file) {
            this.id = id;
            this.name = name;
            this.uri = uri;
            this.file = file;
        }
    }
}
