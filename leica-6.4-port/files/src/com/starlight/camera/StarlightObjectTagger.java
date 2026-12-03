package com.starlight.camera;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.TypedArray;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.media.FaceDetector;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Starlight Offline Smart AI Object Auto-Naming Engine for Xiaomi Leica Camera v6.4 (ColorOS 17).
 *
 * - 100% Dynamic resource lookup for `ai_scene_names` (zero hardcoded 6.1 hex IDs!).
 * - Combines Leica v6.4's hardware AI Scene Detector (ASD), Android FaceDetector, and fast
 *   48x48 HSV/luma/edge visual scene classification with zero cloud calls.
 * - Retries gracefully if Android 17 MediaStore still has IS_PENDING=1 when the shutter fires.
 * - Also triggers AR sticker/prop photo compositing before renaming when active.
 *
 * Credits: Starlight.
 */
public final class StarlightObjectTagger {
    private static final long ASD_FRESH_WINDOW_MS = 12_000L;
    private static final ExecutorService TAG_EXEC = Executors.newSingleThreadExecutor();
    private static final Set<Long> NAMED_PHOTO_IDS = new HashSet<>();
    private static final Set<Long> NAMED_VIDEO_IDS = new HashSet<>();

    private static volatile Context sAppCtx;
    private static volatile int sCachedAiSceneNamesResId = -1;
    private static volatile int sLastSceneId = 0;
    private static volatile String sLastSceneLabel = null;
    private static volatile long sLastSceneTimeMs = 0L;

    private static final String[] MIUI_ASD_LABELS = {
            null, "Doc", "Flower", "Food", "Sky", "Sunrise", "Cat", "Dog", "Green", "Night",
            "Backlight", "Silhouette", "Portrait", "Beach", "Snow", "Plant", "Autumn", "Building",
            "City", "Cloud", "Car", "Waterfall", "Cow", "Curry", "Candle", "Person", "Macro",
            "Stage", "Fireworks", "Street", "Temple", "Mountain", "Tree", "Grass", "Moon", "Baby",
            "Text", "Indoor", "Pet"
    };

    private StarlightObjectTagger() {
    }

    public static void init(Context context) {
        if (context != null) {
            sAppCtx = context.getApplicationContext();
        }
    }

    public static boolean isEnabled(Context context) {
        Context ctx = context != null ? context : sAppCtx;
        return ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_SMART_NAMING, true);
    }

    public static void onMiuiAiScene(int sceneId) {
        sLastSceneId = sceneId;
        if (sceneId <= 0) {
            return;
        }
        String label = resolveSceneLabel(sAppCtx, sceneId);
        if (label != null && !label.isEmpty()) {
            sLastSceneLabel = label;
            sLastSceneTimeMs = System.currentTimeMillis();
            StarlightLogger.i("ASD", "AI Scene detected id=" + sceneId + " -> " + label);
        }
    }

    public static String getCurrentSceneLabel() {
        if (sLastSceneLabel != null && (System.currentTimeMillis() - sLastSceneTimeMs) <= ASD_FRESH_WINDOW_MS) {
            return sLastSceneLabel;
        }
        return null;
    }

    private static int getAiSceneNamesResId(Context ctx) {
        if (sCachedAiSceneNamesResId >= 0) {
            return sCachedAiSceneNamesResId;
        }
        int id = 0;
        if (ctx != null) {
            try {
                id = ctx.getResources().getIdentifier("ai_scene_names", "array", ctx.getPackageName());
            } catch (Throwable ignored) {
            }
        }
        sCachedAiSceneNamesResId = id;
        return id;
    }

    private static String resolveSceneLabel(Context ctx, int sceneId) {
        int resId = getAiSceneNamesResId(ctx);
        if (ctx != null && resId != 0) {
            TypedArray arr = null;
            try {
                arr = ctx.getResources().obtainTypedArray(resId);
                if (sceneId > 0 && sceneId < arr.length()) {
                    String raw = arr.getString(sceneId);
                    String clean = sanitizeSceneToken(raw);
                    if (clean != null) {
                        return clean;
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (arr != null) {
                    try {
                        arr.recycle();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        if (sceneId > 0 && sceneId < MIUI_ASD_LABELS.length) {
            return MIUI_ASD_LABELS[sceneId];
        }
        return null;
    }

    public static void tagLatestPhotoAsync(final Context context) {
        if (context == null) {
            return;
        }
        final Context app = context.getApplicationContext();
        final boolean smartNaming = isEnabled(app);
        final boolean arActive = StarlightArOverlay.hasActiveElements();
        if (!smartNaming && !arActive) {
            return;
        }
        TAG_EXEC.execute(() -> {
            try {
                MediaEntry entry = queryLatestWithRetry(app, false);
                if (entry == null) {
                    return;
                }
                synchronized (NAMED_PHOTO_IDS) {
                    if (NAMED_PHOTO_IDS.contains(entry.id)) {
                        return;
                    }
                    NAMED_PHOTO_IDS.add(entry.id);
                    if (NAMED_PHOTO_IDS.size() > 64) {
                        NAMED_PHOTO_IDS.clear();
                        NAMED_PHOTO_IDS.add(entry.id);
                    }
                }
                if (arActive) {
                    StarlightArOverlay.compositeOntoPhotoUri(app, entry.uri);
                }
                if (!smartNaming || alreadyHasObjectSuffix(entry.name)) {
                    return;
                }
                String tag = classifyPhoto(app, entry.uri);
                if (tag != null) {
                    String renamed = renameMediaStoreEntry(app, entry.uri, entry.name, tag);
                    if (renamed != null) {
                        StarlightLogger.i("TAGGER", "Auto-named photo -> " + renamed + " (subject=" + tag + ")");
                        StarlightGlass.status("Saved: " + renamed);
                    }
                }
            } catch (Throwable t) {
                StarlightLogger.w("TAGGER", "tagLatestPhotoAsync: " + t.getMessage());
            }
        });
    }

    public static void tagLatestVideoAsync(final Context context) {
        if (context == null || !isEnabled(context)) {
            return;
        }
        final Context app = context.getApplicationContext();
        TAG_EXEC.execute(() -> {
            try {
                MediaEntry entry = queryLatestWithRetry(app, true);
                if (entry == null) {
                    return;
                }
                synchronized (NAMED_VIDEO_IDS) {
                    if (NAMED_VIDEO_IDS.contains(entry.id)) {
                        return;
                    }
                    NAMED_VIDEO_IDS.add(entry.id);
                    if (NAMED_VIDEO_IDS.size() > 64) {
                        NAMED_VIDEO_IDS.clear();
                        NAMED_VIDEO_IDS.add(entry.id);
                    }
                }
                if (alreadyHasObjectSuffix(entry.name)) {
                    return;
                }
                String tag = classifyVideo(app, entry.uri, entry.path);
                if (tag != null) {
                    String renamed = renameMediaStoreEntry(app, entry.uri, entry.name, tag);
                    if (renamed != null) {
                        StarlightLogger.i("TAGGER", "Auto-named video -> " + renamed + " (subject=" + tag + ")");
                        StarlightGlass.status("Saved: " + renamed);
                    }
                }
            } catch (Throwable t) {
                StarlightLogger.w("TAGGER", "tagLatestVideoAsync: " + t.getMessage());
            }
        });
    }

    private static MediaEntry queryLatestWithRetry(Context ctx, boolean video) {
        for (int attempt = 0; attempt < 3; attempt++) {
            MediaEntry entry = queryLatestFinalized(ctx, video);
            if (entry != null) {
                return entry;
            }
            try {
                Thread.sleep(750L);
            } catch (InterruptedException ignored) {
                break;
            }
        }
        return null;
    }

    public static String classifyBitmap(Bitmap bmp) {
        String asd = getCurrentSceneLabel();
        int faces = countFaces(bmp);
        if (faces >= 3) {
            return "Group";
        }
        if (faces >= 1) {
            if ("Baby".equals(asd) || "Portrait".equals(asd)) {
                return asd;
            }
            return "Person";
        }
        if (asd != null && !asd.isEmpty()) {
            return asd;
        }
        return heuristicClassify(bmp);
    }

    private static String classifyPhoto(Context ctx, Uri uri) {
        Bitmap thumb = decodeSmallBitmap(ctx, uri, 320);
        try {
            return classifyBitmap(thumb);
        } finally {
            if (thumb != null) {
                thumb.recycle();
            }
        }
    }

    private static String classifyVideo(Context ctx, Uri uri, String path) {
        String asd = getCurrentSceneLabel();
        Bitmap frame = extractVideoFrame(ctx, uri, path);
        try {
            if (frame != null) {
                int faces = countFaces(frame);
                if (faces >= 3) return "Group";
                if (faces >= 1) return "Person";
                if (asd != null) return asd;
                return heuristicClassify(frame);
            }
            return asd != null ? asd : "Video";
        } finally {
            if (frame != null) {
                frame.recycle();
            }
        }
    }

    private static int countFaces(Bitmap src) {
        if (src == null || src.getWidth() < 32 || src.getHeight() < 32) {
            return 0;
        }
        Bitmap rgb565 = null;
        try {
            int maxDim = 256;
            float scale = Math.min(1.0f, maxDim / (float) Math.max(src.getWidth(), src.getHeight()));
            int w = Math.max(32, ((int) (src.getWidth() * scale)) & ~1);
            int h = Math.max(32, (int) (src.getHeight() * scale));
            rgb565 = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
            Canvas c = new Canvas(rgb565);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(src, null, new android.graphics.Rect(0, 0, w, h), p);

            FaceDetector detector = new FaceDetector(w, h, 4);
            FaceDetector.Face[] faces = new FaceDetector.Face[4];
            int found = detector.findFaces(rgb565, faces);
            int confident = 0;
            for (int i = 0; i < found; i++) {
                if (faces[i] != null && faces[i].confidence() >= 0.42f) {
                    confident++;
                }
            }
            return confident;
        } catch (Throwable ignored) {
            return 0;
        } finally {
            if (rgb565 != null) {
                rgb565.recycle();
            }
        }
    }

    private static String heuristicClassify(Bitmap src) {
        if (src == null || src.getWidth() < 16 || src.getHeight() < 16) {
            return null;
        }
        Bitmap tiny = null;
        try {
            final int W = 48;
            final int H = 48;
            tiny = Bitmap.createScaledBitmap(src, W, H, true);
            int[] px = new int[W * H];
            tiny.getPixels(px, 0, W, 0, 0, W, H);

            float[] hsv = new float[3];
            int blueTop = 0, warmOrange = 0, greenFoliage = 0, darkPx = 0, brightNeutral = 0, warmCenter = 0, edgeCount = 0;
            double lumaSum = 0.0;

            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int c = px[y * W + x];
                    int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                    double luma = 0.299 * r + 0.587 * g + 0.114 * b;
                    lumaSum += luma;
                    if (luma < 45.0) darkPx++;
                    Color.RGBToHSV(r, g, b, hsv);
                    float hue = hsv[0], sat = hsv[1], val = hsv[2];
                    if (y < H / 2 && hue >= 190f && hue <= 245f && sat >= 0.22f && val >= 0.38f) blueTop++;
                    if ((hue <= 42f || hue >= 340f) && sat >= 0.42f && val >= 0.40f) {
                        warmOrange++;
                        if (x >= W / 4 && x < (3 * W) / 4 && y >= H / 4 && y < (3 * H) / 4) warmCenter++;
                    }
                    if (hue >= 68f && hue <= 160f && sat >= 0.25f && val >= 0.22f) greenFoliage++;
                    if (sat < 0.12f && val > 0.72f) brightNeutral++;
                    if (x > 0 && y > 0) {
                        int prev = px[y * W + (x - 1)];
                        int diff = Math.abs(r - Color.red(prev)) + Math.abs(g - Color.green(prev)) + Math.abs(b - Color.blue(prev));
                        if (diff > 110) edgeCount++;
                    }
                }
            }
            int total = W * H;
            double avgLuma = lumaSum / total;
            if (avgLuma < 56.0 && darkPx > total * 0.58) return "Night";
            if (brightNeutral > total * 0.56 && edgeCount > total * 0.08) return "Document";
            if (warmOrange > total * 0.24 && avgLuma >= 65.0 && blueTop < total * 0.12) {
                return warmCenter > (total / 4) * 0.42 ? "Food" : "Sunset";
            }
            if (blueTop > (total / 2) * 0.36) return greenFoliage > total * 0.20 ? "Nature" : "Sky";
            if (greenFoliage > total * 0.28) return "Nature";
            if (avgLuma < 120.0) return "Indoor";
            return "Scene";
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (tiny != null && tiny != src) tiny.recycle();
        }
    }

    private static Bitmap decodeSmallBitmap(Context ctx, Uri uri, int maxDim) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            int sample = 1;
            int big = Math.max(bounds.outWidth, bounds.outHeight);
            while (big / (sample * 2) >= maxDim) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                return BitmapFactory.decodeStream(is, null, opts);
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap extractVideoFrame(Context ctx, Uri uri, String path) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            if (path != null && new File(path).canRead()) {
                mmr.setDataSource(path);
            } else {
                mmr.setDataSource(ctx, uri);
            }
            String durStr = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durMs = durStr == null ? 0L : Long.parseLong(durStr);
            long sampleUs = durMs > 800L ? (durMs * 250L) : 0L;
            return mmr.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (Throwable ignored) {
            return null;
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static MediaEntry queryLatestFinalized(Context ctx, boolean video) {
        Cursor cursor = null;
        try {
            Uri baseUri = video
                    ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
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
            cursor = ctx.getContentResolver().query(
                    baseUri, projection, selection, args, MediaStore.MediaColumns.DATE_ADDED + " DESC");
            if (cursor == null) return null;
            long nowSec = System.currentTimeMillis() / 1000L;
            int checked = 0;
            while (cursor.moveToNext() && checked < 6) {
                checked++;
                long id = cursor.getLong(0);
                String name = cursor.getString(1);
                String path = cursor.getString(2);
                long size = cursor.getLong(3);
                long addedSec = cursor.getLong(4);
                if (name == null || size < 12_000L) continue;
                if (addedSec > 0 && Math.abs(nowSec - addedSec) > 55L) continue;
                if (name.startsWith("Upscaled_") || name.contains("_Starlight")) continue;
                Uri uri = ContentUris.withAppendedId(baseUri, id);
                return new MediaEntry(id, name, uri, path);
            }
        } catch (Throwable t) {
            StarlightLogger.w("TAGGER", "queryLatestFinalized: " + t.getMessage());
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private static String renameMediaStoreEntry(Context ctx, Uri uri, String origName, String tag) {
        if (origName == null || tag == null || tag.isEmpty()) return null;
        String newName = appendTagToFilename(origName, tag);
        if (newName.equals(origName)) return null;
        try {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, newName);
            int updated = cr.update(uri, cv, null, null);
            if (updated > 0) return newName;
        } catch (Throwable t) {
            StarlightLogger.w("TAGGER", "renameMediaStoreEntry: " + t.getMessage());
        }
        return null;
    }

    public static String appendTagToFilename(String origName, String tag) {
        if (origName == null || tag == null || tag.isEmpty()) return origName;
        String cleanTag = sanitizeSceneToken(tag);
        if (cleanTag == null) return origName;
        int dot = origName.lastIndexOf('.');
        String stem = dot > 0 ? origName.substring(0, dot) : origName;
        String ext = dot > 0 ? origName.substring(dot) : "";
        if (stem.endsWith("_" + cleanTag)) return origName;
        return stem + "_" + cleanTag + ext;
    }

    private static boolean alreadyHasObjectSuffix(String name) {
        if (name == null) return true;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        int lastUnderscore = stem.lastIndexOf('_');
        if (lastUnderscore <= 0 || lastUnderscore >= stem.length() - 1) return false;
        String tail = stem.substring(lastUnderscore + 1);
        for (int i = 0; i < tail.length(); i++) {
            if (!Character.isLetter(tail.charAt(i))) return false;
        }
        return tail.length() >= 3;
    }

    private static String sanitizeSceneToken(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "unspecified".equalsIgnoreCase(trimmed)
                || "none".equalsIgnoreCase(trimmed) || "default".equalsIgnoreCase(trimmed)
                || "negative".equalsIgnoreCase(trimmed) || "0".equals(trimmed)) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        boolean capNext = true;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isLetter(c)) {
                sb.append(capNext ? Character.toUpperCase(c) : Character.toLowerCase(c));
                capNext = false;
            } else if (c == ' ' || c == '_' || c == '-' || c == '/') {
                if (sb.length() > 0) break;
                capNext = true;
            }
        }
        String token = sb.toString();
        if (token.length() < 2) return null;
        if ("Human".equalsIgnoreCase(token) || "Face".equalsIgnoreCase(token)) return "Person";
        if ("Blue".equalsIgnoreCase(token)) return "Sky";
        if ("Succulent".equalsIgnoreCase(token)) return "Plant";
        if ("Architecture".equalsIgnoreCase(token)) return "Building";
        return token;
    }

    private static final class MediaEntry {
        final long id;
        final String name;
        final Uri uri;
        final String path;

        MediaEntry(long id, String name, Uri uri, String path) {
            this.id = id;
            this.name = name;
            this.uri = uri;
            this.path = path;
        }
    }
}
