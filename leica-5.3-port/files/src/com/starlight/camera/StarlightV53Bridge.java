package com.starlight.camera;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.util.SparseIntArray;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Starlight Leica Camera v5.3 AOSP Compatibility & Device-Spoof Bridge for ColorOS 17 (sweetin).
 *
 * Bridges v5.3-specific AOSP requirements on ColorOS 17:
 *  1. App-scoped OP595DL1 -> sweetin/sweet identity spoofing (solves @AMRGAMAL1's Portrait /
 *     64-108MP / Macro spoofing crash warning without altering global ColorOS system properties).
 *  2. Early bootstrap of FeatureParser (3-tier /system -> /product -> APK assets cascade),
 *     StarlightAlgoLoader (in-APK libmialgoengine.so), and StarlightFeatureCompat.
 *  3. Leica theme/watermark/Pro Color property bridge (ro.theme_leica=true, ro.theme_customize=LCC).
 *  4. AudioParaManger & FragmentBeauty non-MIUI crash guards (confirmed in ColorOS 17 logs).
 *  5. Safe Parallel Processing router: enabled automatically when in-APK libmialgoengine.so is
 *     loaded cleanly, falling back to direct Camera2 JPEG save if engine load failed.
 *  6. Gallery review chooser bridge: strips hardcoded com.miui.gallery / Google Photos package
 *     locks on REVIEW intents so ColorOS presents the Android chooser (OnePlus Gallery / Photos).
 *
 * Credits: Starlight.
 */
public final class StarlightV53Bridge {
    private static final AtomicInteger sSpoofHits = new AtomicInteger(0);
    private static final AtomicInteger sAlgoGuardHits = new AtomicInteger(0);
    private static final AtomicInteger sGalleryChooserHits = new AtomicInteger(0);
    private static volatile boolean sBootstrapped = false;

    private StarlightV53Bridge() {
    }

    /**
     * Invoked at Application.attachBaseContext / Application.onCreate before any Xiaomi
     * FeatureLoader, DataItemFeature, or MiCameraAlgo static initializer runs.
     */
    public static void bootstrap(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (sBootstrapped) return;
        synchronized (StarlightV53Bridge.class) {
            if (sBootstrapped) return;
            sBootstrapped = true;
            try {
                StarlightLogger.init(app);
                miui.util.FeatureParser.init(app);
                StarlightAlgoLoader.init(app);
                StarlightFeatureCompat.init(app);
                StarlightFilterEngine.init(app);
                StarlightHalGuard.init(app);
                StarlightLogger.i("V53_BOOT", "Starlight Leica v5.3 AOSP bootstrap complete: "
                        + "device=" + getXiaomiDeviceName()
                        + " features=" + miui.util.FeatureParser.getLoadedSource()
                        + " algo=" + StarlightAlgoLoader.getDiagnosticsSummary()
                        + " cams=" + StarlightFeatureCompat.getCameraTotalNum());
            } catch (Throwable t) {
                StarlightLogger.w("V53_BOOT", "bootstrap warning: " + t.getMessage());
            }
        }
    }

    /**
     * Activity-level install wrapper that ensures v5.3 bootstrap ran before StarlightGlass.install().
     */
    public static void onCameraCreate(Activity activity) {
        if (activity != null) {
            bootstrap(activity);
            StarlightGlass.install(activity);
        }
    }

    public static void onCameraResume(Activity activity) {
        if (activity != null) {
            bootstrap(activity);
            StarlightGlass.onResume(activity);
        }
    }

    /**
     * Returns the Xiaomi hardware codename ("sweetin" or "sweet") for internal MiuiCamera v5.3
     * device checks so ColorOS's OP595DL1 / CPH2573 / ossi props never break Portrait/Macro/108MP.
     */
    public static String getXiaomiDeviceName() {
        sSpoofHits.incrementAndGet();
        String dev = StarlightFeatureCompat.getXiaomiDeviceName();
        return (dev == null || dev.isEmpty()) ? "sweetin" : dev;
    }

    public static String spoofBuildDevice(String orig) {
        if (isNonXiaomiDeviceTag(orig)) {
            return getXiaomiDeviceName();
        }
        return orig == null ? getXiaomiDeviceName() : orig;
    }

    public static String spoofBuildProduct(String orig) {
        if (isNonXiaomiDeviceTag(orig)) {
            return getXiaomiDeviceName();
        }
        return orig == null ? getXiaomiDeviceName() : orig;
    }

    public static String spoofBuildModel(String orig) {
        if (orig == null || orig.isEmpty() || orig.startsWith("CPH") || orig.startsWith("OP")
                || orig.toLowerCase(Locale.US).contains("oneplus")
                || orig.toLowerCase(Locale.US).contains("oppo")
                || orig.toLowerCase(Locale.US).contains("pixel")) {
            sSpoofHits.incrementAndGet();
            return "sweet".equalsIgnoreCase(getXiaomiDeviceName()) ? "M2101K6G" : "M2101K6I";
        }
        return orig;
    }

    public static String spoofBuildBrand(String orig) {
        if (orig == null || orig.isEmpty()
                || !orig.toLowerCase(Locale.US).contains("xiaomi")
                && !orig.toLowerCase(Locale.US).contains("redmi")
                && !orig.toLowerCase(Locale.US).contains("poco")) {
            sSpoofHits.incrementAndGet();
            return "Redmi";
        }
        return orig;
    }

    public static String spoofBuildManufacturer(String orig) {
        if (orig == null || orig.isEmpty() || !orig.toLowerCase(Locale.US).contains("xiaomi")) {
            sSpoofHits.incrementAndGet();
            return "Xiaomi";
        }
        return orig;
    }

    private static boolean isNonXiaomiDeviceTag(String val) {
        if (val == null || val.isEmpty()) return true;
        String lower = val.toLowerCase(Locale.US);
        if (lower.startsWith("sweet")) return false;
        return lower.startsWith("op")
                || lower.startsWith("cph")
                || lower.equals("ossi")
                || lower.equals("qssi")
                || lower.contains("oplus")
                || lower.contains("oneplus")
                || lower.contains("pixel")
                || lower.equals("generic");
    }

    /**
     * Scoped SystemProperties.get(String) / get(String, String) replacement for MiuiCamera v5.3
     * device/theme/aux queries on ColorOS 17.
     */
    public static String getSystemProp(String key) {
        return getSystemProp(key, "");
    }

    public static String getSystemProp(String key, String defVal) {
        if (key == null) return defVal;
        if ("ro.product.device".equals(key)
                || "ro.product.mod_device".equals(key)
                || "ro.product.system.device".equals(key)
                || "ro.product.vendor.device".equals(key)
                || "ro.product.odm.device".equals(key)
                || "ro.product.name".equals(key)
                || "ro.build.product".equals(key)) {
            return getXiaomiDeviceName();
        }
        if ("ro.product.brand".equals(key) || "ro.product.system.brand".equals(key)) {
            sSpoofHits.incrementAndGet();
            return "Redmi";
        }
        if ("ro.product.manufacturer".equals(key) || "ro.product.system.manufacturer".equals(key)) {
            sSpoofHits.incrementAndGet();
            return "Xiaomi";
        }
        if ("ro.product.model".equals(key) || "ro.product.system.model".equals(key)) {
            return spoofBuildModel("CPH2573");
        }
        if ("ro.theme_leica".equals(key) || "ro.miui.camera.leica".equals(key)) {
            return "true";
        }
        if ("ro.theme_customize".equals(key)) {
            return "LCC";
        }
        if ("persist.vendor.camera.expose.aux".equals(key)) {
            return "1";
        }
        if ("vendor.camera.aux.packagelist".equals(key)
                || "persist.vendor.camera.privapp.list".equals(key)) {
            return "com.android.camera,com.oplus.camera";
        }
        return StarlightFeatureCompat.getW7SystemProp(key, defVal);
    }

    public static boolean getSystemPropBoolean(String key, boolean defVal) {
        if ("ro.theme_leica".equals(key) || "ro.miui.camera.leica".equals(key)) {
            return true;
        }
        if ("persist.vendor.camera.expose.aux".equals(key)) {
            return true;
        }
        String str = getSystemProp(key, defVal ? "true" : "false");
        if ("1".equals(str) || "true".equalsIgnoreCase(str)) return true;
        if ("0".equals(str) || "false".equalsIgnoreCase(str)) return false;
        return defVal;
    }

    /**
     * Returns true when both libmialgoengine.so AND its JNI bridge (libcamera_algoup_jni.xiaomi.so)
     * loaded cleanly. If StarlightAlgoLoader already ran and proved the JNI bridge cannot link in
     * the current linker namespace, returns false so direct Camera2 JPEG save is used safely.
     */
    public static boolean isAlgoEngineAvailable() {
        if (StarlightAlgoLoader.isAlgoEngineReady()) {
            return true;
        }
        if (StarlightAlgoLoader.isInitialized()) {
            return false;
        }
        return StarlightFeatureCompat.hasMiviVendorLibs();
    }

    /**
     * Parallel processing is allowed ONLY when libmialgoengine.so is loaded; otherwise safely
     * disabled to prevent the sweet black-screen/hang crash seen on unpatched AOSP Leica ports.
     */
    public static boolean isParallelProcessingAllowed() {
        boolean ok = isAlgoEngineAvailable();
        if (!ok) {
            sAlgoGuardHits.incrementAndGet();
        }
        return ok;
    }

    /**
     * Always false on ColorOS 17 (prevents NoClassDefFoundError: android.media.AudioParaManger).
     */
    public static boolean isAudioParaMangerSupported() {
        return false;
    }

    /**
     * Keeps Leica Authentic/Vibrant, Watermarks, and Pro Color unlocked on sweetin.
     */
    public static boolean isLeicaSupported() {
        return true;
    }

    /**
     * Resolves ColorOS 17 sweetin Bokeh logical camera ID (public ID 8 if exposed, else 0).
     */
    public static int resolveBokehCameraId(int origId) {
        if (origId >= 0 && StarlightFeatureCompat.isCameraIdAvailable(String.valueOf(origId))) {
            return origId;
        }
        return StarlightFeatureCompat.getBokehCameraIdInt();
    }

    /**
     * Seeds {@code Camera2CompatAdapterRole.mCameraRoleIdMap} on ColorOS 17 where Xiaomi's
     * {@code com.xiaomi.cameraid.role.cameraIds} vendor tag is absent (causing stock init to store
     * only {@code -1 -> lastId} and break every role/reverse-role lookup).
     *
     * Maps real ColorOS 17 sweet/sweetin cameras cleanly:
     *   role 0  -> Main Wide (0)
     *   role 1  -> Front (1)
     *   role 21 -> Ultra-Wide (7 or shortest-focal back lens)
     *   role 22 -> Standalone Macro (3)
     *   role 25 -> Bokeh Depth (2)
     *   role 61 -> Logical Bokeh (8)
     * Strictly NEVER populates SAT role 60 or Video SAT role 62 (0x9002 invariant).
     */
    public static void populateColorOsRoleMap(
            SparseIntArray roleMap, CameraManager cameraManager, String[] cameraIds) {
        if (roleMap == null || cameraIds == null || cameraIds.length == 0) {
            return;
        }
        try {
            // Remove bogus -1 sentinel entries left when ColorOS HAL lacks Xiaomi role vendor tags
            roleMap.delete(-1);
            // Enforce SAT invariant even if any vendor tag somehow populated role 60 or 62
            roleMap.delete(60);
            roleMap.delete(62);

            boolean hasId0 = false;
            boolean hasId1 = false;
            boolean hasId2 = false;
            boolean hasId3 = false;
            boolean hasId7 = false;
            boolean hasId8 = false;
            int detectedMain = -1;
            int detectedFront = -1;
            int detectedUw = -1;
            float wideFocal = 4.7f;

            for (String idStr : cameraIds) {
                int id;
                try {
                    id = Integer.parseInt(idStr);
                } catch (Throwable ignored) {
                    continue;
                }
                if (id == 0) hasId0 = true;
                else if (id == 1) hasId1 = true;
                else if (id == 2) hasId2 = true;
                else if (id == 3) hasId3 = true;
                else if (id == 7) hasId7 = true;
                else if (id == 8) hasId8 = true;

                if (cameraManager != null) {
                    try {
                        CameraCharacteristics cc = cameraManager.getCameraCharacteristics(idStr);
                        Integer facing = cc != null ? cc.get(CameraCharacteristics.LENS_FACING) : null;
                        float[] focals = cc != null ? cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) : null;
                        float fl = (focals != null && focals.length > 0) ? focals[0] : -1f;
                        if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                            if (detectedFront < 0) detectedFront = id;
                        } else if (id == 0) {
                            detectedMain = 0;
                            if (fl > 0f) wideFocal = fl;
                        } else if (id != 2 && id != 3 && id != 8 && fl > 0f && fl < (wideFocal * 0.72f)) {
                            if (detectedUw < 0) detectedUw = id;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }

            if (roleMap.get(0, -1) < 0) {
                int mainId = detectedMain >= 0 ? detectedMain : (hasId0 ? 0 : -1);
                if (mainId >= 0) roleMap.put(0, mainId);
            }
            if (roleMap.get(1, -1) < 0) {
                int frontId = detectedFront >= 0 ? detectedFront : (hasId1 ? 1 : -1);
                if (frontId >= 0) roleMap.put(1, frontId);
            }
            if (roleMap.get(21, -1) < 0) {
                int uwId = detectedUw >= 0 ? detectedUw : (hasId7 ? 7 : -1);
                if (uwId >= 0) roleMap.put(21, uwId);
            }
            if (roleMap.get(22, -1) < 0 && hasId3) {
                roleMap.put(22, 3);
            }
            if (roleMap.get(25, -1) < 0 && hasId2) {
                roleMap.put(25, 2);
            }
            if (roleMap.get(61, -1) < 0 && hasId8) {
                roleMap.put(61, 8);
            }
            StarlightLogger.i("V53_BOOT", "ColorOS 17 Camera2 role map seeded: "
                    + "main=" + roleMap.get(0, -1)
                    + " front=" + roleMap.get(1, -1)
                    + " uw=" + roleMap.get(21, -1)
                    + " macro=" + roleMap.get(22, -1)
                    + " depth=" + roleMap.get(25, -1)
                    + " bokeh=" + roleMap.get(61, -1)
                    + " sat=-1(blocked)");
        } catch (Throwable t) {
            StarlightLogger.w("V53_BOOT", "populateColorOsRoleMap warning: " + t.getMessage());
        }
    }

    /**
     * Strips hardcoded gallery package locks (com.miui.gallery, com.google.android.apps.photos)
     * from photo-preview REVIEW intents and normalizes MIUI-only review actions to
     * {@link Intent#ACTION_VIEW} with {@link Intent#FLAG_GRANT_READ_URI_PERMISSION} so ColorOS 17
     * presents the standard Android chooser (OnePlus/ColorOS Gallery or Google Photos).
     * Non-gallery packages (e.g. service bindings) are passed through unchanged.
     */
    public static Intent applyGalleryReviewPackage(Intent intent, String pkg) {
        if (intent == null) return null;
        if (pkg == null || pkg.isEmpty()) {
            return intent;
        }
        String lower = pkg.toLowerCase(Locale.US);
        if ("com.miui.gallery".equals(lower)
                || "com.google.android.apps.photos".equals(lower)
                || "com.google.android.apps.photosgo".equals(lower)
                || "com.miui.mediaviewer".equals(lower)) {
            sGalleryChooserHits.incrementAndGet();
            String act = intent.getAction();
            if (Intent.ACTION_MAIN.equals(act)) {
                intent.addCategory(Intent.CATEGORY_APP_GALLERY);
            } else if ("com.android.camera.action.REVIEW".equals(act)
                    || "com.android.camera.action.SPILIT_SCREEN_REVIEW".equals(act)) {
                intent.setAction(Intent.ACTION_VIEW);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            return intent;
        }
        return intent.setPackage(pkg);
    }

    /**
     * Injects the full Starlight v5.3 nested submenu hub into General Settings, updating the
     * category title to "Starlight · Leica v5.3" and appending live Algo Engine status.
     */
    public static void injectGeneralSettings(Object preferenceFragment, Object screen) {
        if (preferenceFragment == null || screen == null) return;
        try {
            Context ctx = null;
            try {
                ctx = (Context) screen.getClass().getMethod("getContext").invoke(screen);
            } catch (Throwable ignored) {
            }
            if (ctx != null) {
                bootstrap(ctx);
            }
            StarlightSettings.inject(preferenceFragment, screen);
            Object hub = screen.getClass().getMethod("findPreference", CharSequence.class)
                    .invoke(screen, "starlight_category_hub");
            if (hub != null) {
                hub.getClass().getMethod("setTitle", CharSequence.class)
                        .invoke(hub, "Starlight \u00b7 Leica v5.3 AOSP");
            }
            Object perfPref = screen.getClass().getMethod("findPreference", CharSequence.class)
                    .invoke(screen, "sl_submenu_perf");
            if (perfPref != null) {
                perfPref.getClass().getMethod("setSummary", CharSequence.class)
                        .invoke(perfPref, "Algo Engine: " + StarlightAlgoLoader.getDiagnosticsSummary()
                                + " \u00b7 Features: " + miui.util.FeatureParser.getLoadedSource());
            }
        } catch (Throwable t) {
            StarlightLogger.w("V53_SETTINGS", "injectGeneralSettings: " + t.getMessage());
        }
    }

    public static void injectVideoSettings(Object preferenceFragment, Object screen) {
        StarlightSettings.injectVideoSettings(preferenceFragment, screen);
    }

    public static int getSpoofHits() {
        return sSpoofHits.get();
    }

    public static int getAlgoGuardHits() {
        return sAlgoGuardHits.get();
    }

    public static int getGalleryChooserHits() {
        return sGalleryChooserHits.get();
    }

    public static String getV53DiagnosticsSummary() {
        return "v5.3-AOSP device=" + getXiaomiDeviceName()
                + " spoofHits=" + sSpoofHits.get()
                + " algo=" + StarlightAlgoLoader.getDiagnosticsSummary()
                + " features=" + miui.util.FeatureParser.getLoadedSource()
                + " algoGuardHits=" + sAlgoGuardHits.get()
                + " galleryChooserHits=" + sGalleryChooserHits.get()
                + " a16Hits=" + StarlightA16Compat.getCompatHits()
                + " a16Fallbacks=" + StarlightA16Compat.getFallbackHits();
    }

    static void resetForTest() {
        sBootstrapped = false;
        sSpoofHits.set(0);
        sAlgoGuardHits.set(0);
        sGalleryChooserHits.set(0);
    }
}
