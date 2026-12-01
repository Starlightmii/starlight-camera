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
 * Starlight Offline Smart AI Object Auto-Naming Engine for MIUI Camera 6.1 (Compat21).
 *
 * Appends detected subject/object tags to the end of captured photo and video filenames
 * (e.g., IMG_20261202_003019_Person.jpg, VID_20261202_003502_Dog.mp4) with zero cloud calls:
 *  1. Hooks MIUI Camera's built-in AI Scene Detector (z6/b.smali -> b(IZ)V & e(I)V) to capture
 *     the live hardware-detected subject (Person, Dog, Cat, Food, Flower, Plant, Sky, Sunset,
 *     Night, Document, Building, Beach, Snow, Moon, Car, etc.).
 *  2. Verifies faces offline using Android's built-in FaceDetector (fast downscaled RGB_565
 *     pass on photos and video thumbnails via MediaMetadataRetriever).
 *  3. Lightweight visual scene fallback (Sunset / Sky / Nature / Document / Night / Food / Indoor)
 *     when ASD is inactive or unspecified.
 *  4. Deduplicates strictly by MediaStore _ID with IS_PENDING=0 so no file is ever renamed twice.
 *
 * Enabled by default; toggleable in Camera Settings -> Starlight Suite.
 * Credits: Starlight.
 */
public final class StarlightObjectTagger {
    private static final int RES_AI_SCENE_NAMES = 0x7f030003;
    private static final long ASD_FRESH_WINDOW_MS = 10_000L;
    private static final ExecutorService TAG_EXEC = Executors.newSingleThreadExecutor();
    private static final Set<Long> NAMED_PHOTO_IDS = new HashSet<>();
    private static final Set<Long> NAMED_VIDEO_IDS = new HashSet<>();

    private static volatile Context sAppCtx;
    private static volatile int sLastSceneId = 0;
    private static volatile String sLastSceneLabel = null;
    private static volatile long sLastSceneTimeMs = 0L;

    // Standard MIUI Camera 6.x AI Scene Detector (ASD) table (1..38)
    private static final String[] MIUI_ASD_LABELS = {
            null,          // 0: None / Default
            "Doc",         // 1: Document
            "Flower",      // 2: Flower
            "Food",        // 3: Food
            "Sky",         // 4: Blue Sky
            "Sunrise",     // 5: Sunrise / Sunset
            "Cat",         // 6: Cat
            "Dog",         // 7: Dog
            "Green",       // 8: Green Plant
            "Night",       // 9: Night
            "Backlight",   // 10: Backlight
            "Silhouette",  // 11: Silhouette
            "Portrait",    // 12: Portrait
            "Beach",       // 13: Beach
            "Snow",        // 14: Snow
            "Plant",       // 15: Succulent / Plant
            "Autumn",      // 16: Autumn Leaves
            "Building",    // 17: Architecture
            "City",        // 18: City
            "Cloud",       // 19: Overcast / Clouds
            "Car",         // 20: Car
            "Waterfall",   // 21: Waterfall
            "Cow",         // 22: Cow / Animal
            "Curry",       // 23: Food / Curry
            "Candle",      // 24: Candlelight
            "Person",      // 25: Human / Person
            "Macro",       // 26: Macro
            "Stage",       // 27: Stage
            "Fireworks",   // 28: Fireworks
            "Street",      // 29: Street
            "Temple",      // 30: Temple
            "Mountain",    // 31: Mountain
            "Tree",        // 32: Tree
            "Grass",       // 33: Grass
            "Moon",        // 34: Moon
            "Baby",        // 35: Baby
            "Text",        // 36: Text / Whiteboard
            "Indoor",      // 37: Indoor
            "Pet"          // 38: Pet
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

    /**
     * Hooked directly from z6/b.smali (AiSceneManager) -> b(IZ)V and e(I)V.
     */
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

    /**
     * Resolves MIUI ASD scene ID using MIUI 6.1's own ai_scene_names typed array (0x7f030003)
     * first, falling back to our curated English scene table.
     */
    private static String resolveSceneLabel(Context ctx, int sceneId) {
        if (ctx != null) {
            TypedArray arr = null;
            try {
                arr = ctx.getResources().obtainTypedArray(RES_AI_SCENE_NAMES);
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

    /**
     * Async entry point invoked when MediaStore reports a newly finalized photo (IS_PENDING=0).
     */
    public static void tagLatestPhotoAsync(final Context context) {
        if (context == null || !isEnabled(context)) {
            return;
        }
        final Context app = context.getApplicationContext();
        TAG_EXEC.execute(() -> {
            try {
                MediaEntry entry = queryLatestFinalized(app, false);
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
                if (alreadyHasObjectSuffix(entry.name)) {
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

    /**
     * Async entry point invoked when MediaStore reports a newly finalized video (IS_PENDING=0).
     */
    public static void tagLatestVideoAsync(final Context context) {
        if (context == null || !isEnabled(context)) {
            return;
        }
        final Context app = context.getApplicationContext();
        TAG_EXEC.execute(() -> {
            try {
                MediaEntry entry = queryLatestFinalized(app, true);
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

    /**
     * Synchronous classifier also reusable by StarlightUpscale so upscaled filenames keep the subject tag.
     */
    public static String classifyBitmap(Bitmap bmp) {
        String asd = getCurrentSceneLabel();
        int faces = countFaces(bmp);
        if (faces >= 3) {
            return "Group";
        }
        if (faces >= 1) {
            // If MIUI ASD specifically said Baby or Portrait, keep it; otherwise "Person"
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
            int w = Math.max(32, ((int) (src.getWidth() * scale)) & ~1); // FaceDetector requires even width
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

    /**
     * Ultra-fast 48x48 offline HSV/luma/edge visual scene fallback when ASD is inactive and no face is detected.
     */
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
            int blueTop = 0;
            int warmOrange = 0;
            int greenFoliage = 0;
            int darkPx = 0;
            int brightNeutral = 0;
            int warmCenter = 0;
            int edgeCount = 0;
            double lumaSum = 0.0;

            for (int y = 0; y < H; y++) {
                for (int x = 0; x < W; x++) {
                    int c = px[y * W + x];
                    int r = Color.red(c);
                    int g = Color.green(c);
                    int b = Color.blue(c);
                    double luma = 0.299 * r + 0.587 * g + 0.114 * b;
                    lumaSum += luma;
                    if (luma < 45.0) darkPx++;

                    Color.RGBToHSV(r, g, b, hsv);
                    float hue = hsv[0];
                    float sat = hsv[1];
                    float val = hsv[2];

                    if (y < H / 2 && hue >= 190f && hue <= 245f && sat >= 0.22f && val >= 0.38f) {
                        blueTop++;
                    }
                    if ((hue <= 42f || hue >= 340f) && sat >= 0.42f && val >= 0.40f) {
                        warmOrange++;
                        if (x >= W / 4 && x < (3 * W) / 4 && y >= H / 4 && y < (3 * H) / 4) {
                            warmCenter++;
                        }
                    }
                    if (hue >= 68f && hue <= 160f && sat >= 0.25f && val >= 0.22f) {
                        greenFoliage++;
                    }
                    if (sat < 0.12f && val > 0.72f) {
                        brightNeutral++;
                    }
                    if (x > 0 && y > 0) {
                        int prev = px[y * W + (x - 1)];
                        int diff = Math.abs(r - Color.red(prev)) + Math.abs(g - Color.green(prev)) + Math.abs(b - Color.blue(prev));
                        if (diff > 110) {
                            edgeCount++;
                        }
                    }
                }
            }

            int total = W * H;
            double avgLuma = lumaSum / total;
            if (avgLuma < 56.0 && darkPx > total * 0.58) {
                return "Night";
            }
            if (brightNeutral > total * 0.56 && edgeCount > total * 0.08) {
                return "Document";
            }
            if (warmOrange > total * 0.24 && avgLuma >= 65.0 && blueTop < total * 0.12) {
                return warmCenter > (total / 4) * 0.42 ? "Food" : "Sunset";
            }
            if (blueTop > (total / 2) * 0.36) {
                return greenFoliage > total * 0.20 ? "Nature" : "Sky";
            }
            if (greenFoliage > total * 0.28) {
                return "Nature";
            }
            if (avgLuma < 120.0) {
                return "Indoor";
            }
            return "Scene";
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (tiny != null && tiny != src) {
                tiny.recycle();
            }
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
            while (big / (sample * 2) >= maxDim) {
                sample *= 2;
            }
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
            if (cursor == null) {
                return null;
            }
            long nowSec = System.currentTimeMillis() / 1000L;
            int checked = 0;
            while (cursor.moveToNext() && checked < 6) {
                checked++;
                long id = cursor.getLong(0);
                String name = cursor.getString(1);
                String path = cursor.getString(2);
                long size = cursor.getLong(3);
                long addedSec = cursor.getLong(4);
                if (name == null || size < 12_000L) {
                    continue;
                }
                // Only rename freshly captured media (within last 45s) so old gallery files are never touched
                if (addedSec > 0 && Math.abs(nowSec - addedSec) > 45L) {
                    continue;
                }
                if (name.startsWith("Upscaled_") || name.contains("_Starlight")) {
                    continue;
                }
                Uri uri = ContentUris.withAppendedId(baseUri, id);
                return new MediaEntry(id, name, uri, path);
            }
        } catch (Throwable t) {
            StarlightLogger.w("TAGGER", "queryLatestFinalized: " + t.getMessage());
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    private static String renameMediaStoreEntry(Context ctx, Uri uri, String origName, String tag) {
        if (origName == null || tag == null || tag.isEmpty()) {
            return null;
        }
        String newName = appendTagToFilename(origName, tag);
        if (newName.equals(origName)) {
            return null;
        }
        try {
            ContentResolver cr = ctx.getContentResolver();
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, newName);
            int updated = cr.update(uri, cv, null, null);
            if (updated > 0) {
                return newName;
            }
        } catch (Throwable t) {
            StarlightLogger.w("TAGGER", "renameMediaStoreEntry(" + origName + " -> " + newName + "): " + t.getMessage());
        }
        return null;
    }

    public static String appendTagToFilename(String origName, String tag) {
        if (origName == null || tag == null || tag.isEmpty()) {
            return origName;
        }
        String cleanTag = sanitizeSceneToken(tag);
        if (cleanTag == null) {
            return origName;
        }
        int dot = origName.lastIndexOf('.');
        String stem = dot > 0 ? origName.substring(0, dot) : origName;
        String ext = dot > 0 ? origName.substring(dot) : "";
        if (stem.endsWith("_" + cleanTag)) {
            return origName;
        }
        return stem + "_" + cleanTag + ext;
    }

    private static boolean alreadyHasObjectSuffix(String name) {
        if (name == null) return true;
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        int lastUnderscore = stem.lastIndexOf('_');
        if (lastUnderscore <= 0 || lastUnderscore >= stem.length() - 1) {
            return false;
        }
        String tail = stem.substring(lastUnderscore + 1);
        // Standard MIUI filenames end with digits (e.g. IMG_20261202_003019); alphabetic tail means already tagged
        for (int i = 0; i < tail.length(); i++) {
            if (!Character.isLetter(tail.charAt(i))) {
                return false;
            }
        }
        return tail.length() >= 3;
    }

    private static String sanitizeSceneToken(String raw) {
        if (raw == null) {
            return null;
        }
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
                if (sb.length() > 0) {
                    break; // Keep concise single-word subject token (e.g., "Sunrise", "Person", "Dog")
                }
                capNext = true;
            }
        }
        String token = sb.toString();
        if (token.length() < 2) {
            return null;
        }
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
