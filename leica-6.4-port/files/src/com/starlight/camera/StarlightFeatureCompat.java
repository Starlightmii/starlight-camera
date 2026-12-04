package com.starlight.camera;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.util.Range;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * ColorOS 17 / Android 17 Compatibility & Feature Restoration Layer for Redmi Note 10 Pro / Pro Max
 * (sweet / sweetin) running Xiaomi Leica Camera v6.4 HyperOS.
 *
 * Resolves the exact root causes identified in the r7 ColorOS 17 logcat diagnosis:
 *  1. Resolves mounted /system/etc/device_features/{OP595DL1,ossi,sweetin,sweet}.xml even when
 *     ColorOS reports ro.product.device=OP595DL1 or ossi.
 *  2. Supplies real CameraManager.getCameraIdList() count when persist.vendor.cameraid.totalnum
 *     is empty or SELinux-denied (vendor_default_prop).
 *  3. Maps ColorOS sweetin public camera IDs (0=wide s5khm2, 1=front imx471, 2=depth gc02m1,
 *     3=macro ov5675, 4/5=UW imx355/logical) cleanly for aux lens switching (0.6x / 1x / 2x / Macro).
 *  4. Provides safe fallbacks for missing MIUI V14 vendor tags (VTNF) and SmartFOV zoom params
 *     so optional tags never drop base shooting modes or hide the lens switcher.
 *
 * Credits: Starlight.
 */
public final class StarlightFeatureCompat {
    private static final String[] DEVICE_FEATURE_PATHS = {
            "/system/etc/device_features/OP595DL1.xml",
            "/system/etc/device_features/ossi.xml",
            "/system/etc/device_features/sweetin.xml",
            "/system/etc/device_features/sweet.xml",
            "/product/etc/device_features/sweet.xml",
            "/vendor/etc/device_features/sweet.xml",
            "/data/local/tmp/starlight_device_features/sweetin.xml"
    };

    private static volatile Context sAppCtx;
    private static volatile String[] sCachedCameraIds = new String[]{"0", "1", "2", "3", "4"};
    private static volatile int sCameraCount = 5;
    private static volatile boolean sHasUltraWide = true;
    private static volatile boolean sHasMacro = true;
    private static volatile String sUltraWideId = "4";
    private static volatile String sMacroId = "3";
    private static volatile String sDetectedSummary = "0:wide, 1:front, 2:depth, 3:macro, 4:uw";
    private static volatile boolean sInitialized = false;

    private StarlightFeatureCompat() {
    }

    public static void init(Context context) {
        if (context == null) return;
        sAppCtx = context.getApplicationContext();
        if (sInitialized) return;
        sInitialized = true;
        probeCameras(sAppCtx);
    }

    private static void probeCameras(Context ctx) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            String[] ids = cm.getCameraIdList();
            if (ids == null || ids.length == 0) return;

            sCachedCameraIds = ids;
            sCameraCount = Math.max(ids.length, 2);

            List<String> desc = new ArrayList<>();
            boolean foundUw = false;
            boolean foundMacro = false;
            float wideFocal = 4.7f;

            for (String id : ids) {
                try {
                    CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                    Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                    float[] focals = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                    float fl = (focals != null && focals.length > 0) ? focals[0] : -1f;
                    if ("0".equals(id) && fl > 0f) {
                        wideFocal = fl;
                    }
                    String role;
                    if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                        role = "front";
                    } else if ("0".equals(id)) {
                        role = "wide";
                    } else if ("3".equals(id)) {
                        role = "macro";
                        foundMacro = true;
                        sMacroId = id;
                    } else if ("2".equals(id)) {
                        role = "depth";
                    } else if (fl > 0f && fl < (wideFocal * 0.72f)) {
                        role = "uw";
                        if (!foundUw) {
                            foundUw = true;
                            sUltraWideId = id;
                        }
                    } else if ("4".equals(id) || "5".equals(id)) {
                        role = "uw/aux";
                        if (!foundUw) {
                            foundUw = true;
                            sUltraWideId = id;
                        }
                    } else {
                        role = "aux";
                    }
                    desc.add(id + ":" + role);
                } catch (Throwable ignored) {
                    desc.add(id);
                }
            }
            sHasUltraWide = foundUw || ids.length >= 4;
            sHasMacro = foundMacro || ids.length >= 4;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < desc.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(desc.get(i));
            }
            sDetectedSummary = sb.toString();
            StarlightLogger.i("COMPAT", "Probed ColorOS cameras count=" + sCameraCount
                    + " ids=" + Arrays.toString(ids) + " summary=[" + sDetectedSummary
                    + "] uwId=" + sUltraWideId + " macroId=" + sMacroId
                    + " featuresXml=" + getDeviceFeaturesStatus());
        } catch (Throwable t) {
            StarlightLogger.w("COMPAT", "probeCameras failed: " + t.getMessage());
        }
    }

    public static int getCameraTotalNum() {
        return Math.max(2, sCameraCount);
    }

    public static String getDetectedCameraSummary() {
        return sDetectedSummary;
    }

    public static String getDeviceFeaturesStatus() {
        for (String p : DEVICE_FEATURE_PATHS) {
            try {
                File f = new File(p);
                if (f.isFile() && f.canRead() && f.length() > 100L) {
                    return f.getName() + " (" + f.length() + "B)";
                }
            } catch (Throwable ignored) {
            }
        }
        return "not mounted (using Java fallback)";
    }

    /**
     * Resolves device_features XML path when ColorOS reports OP595DL1 / ossi / CPH2573.
     */
    public static String resolveDeviceFeaturesPath(String origPath) {
        if (origPath != null && !origPath.isEmpty()) {
            try {
                File orig = new File(origPath);
                if (orig.isFile() && orig.canRead() && orig.length() > 100L) {
                    return origPath;
                }
            } catch (Throwable ignored) {
            }
        }
        for (String p : DEVICE_FEATURE_PATHS) {
            try {
                File f = new File(p);
                if (f.isFile() && f.canRead() && f.length() > 100L) {
                    return p;
                }
            } catch (Throwable ignored) {
            }
        }
        return origPath;
    }

    /**
     * Returns the Xiaomi hardware codename ("sweetin" or "sweet") for Xiaomi's internal
     * FeatureLoader / device-role lookup without altering global ColorOS system properties.
     */
    public static String getXiaomiDeviceName() {
        String odm = readSystemPropRaw("ro.product.odm.device", "");
        if ("sweetin".equalsIgnoreCase(odm)) return "sweetin";
        String vendor = readSystemPropRaw("ro.product.vendor.device", "");
        if ("sweetin".equalsIgnoreCase(vendor)) return "sweetin";
        if ("sweet".equalsIgnoreCase(vendor)) return "sweet";
        Context ctx = sAppCtx;
        if (ctx != null) {
            String pref = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
            if ("sweet".equalsIgnoreCase(pref)) return "sweet";
            if ("sweetin".equalsIgnoreCase(pref)) return "sweetin";
        }
        return "sweetin";
    }

    /**
     * Scoped SystemProperties.get replacement used ONLY inside Xiaomi's w7.b feature factory
     * so ro.product.device / ro.product.mod_device resolve to sweetin/sweet on ColorOS 17.
     */
    public static String getW7SystemProp(String key) {
        return getW7SystemProp(key, "");
    }

    public static String getW7SystemProp(String key, String defVal) {
        if ("ro.product.device".equals(key)
                || "ro.product.mod_device".equals(key)
                || "ro.product.system.device".equals(key)
                || "ro.build.product".equals(key)) {
            return getXiaomiDeviceName();
        }
        return getSystemPropString(key, defVal);
    }

    public static String getSystemPropString(String key) {
        return getSystemPropString(key, "");
    }

    public static String getSystemPropString(String key, String defVal) {
        String raw = readSystemPropRaw(key, defVal);
        return interceptSystemPropString(key, raw);
    }

    public static int getSystemPropInt(String key, int defVal) {
        int raw = defVal;
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object res = sp.getMethod("getInt", String.class, int.class).invoke(null, key, defVal);
            if (res instanceof Integer) raw = (Integer) res;
        } catch (Throwable ignored) {
        }
        return interceptSystemPropInt(key, raw);
    }

    private static String readSystemPropRaw(String key, String defVal) {
        if (key == null) return defVal;
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object res = sp.getMethod("get", String.class, String.class).invoke(null, key, defVal);
            if (res instanceof String) return (String) res;
        } catch (Throwable ignored) {
        }
        return defVal;
    }

    /**
     * Safe fallback for MIUI SystemProperties.get(key) / getInt(key, def) reads that fail on ColorOS 17.
     */
    public static String interceptSystemPropString(String key, String origVal) {
        if (key == null) return origVal;
        if ("persist.vendor.cameraid.totalnum".equals(key)) {
            if (origVal == null || origVal.trim().isEmpty() || "0".equals(origVal.trim())) {
                return String.valueOf(getCameraTotalNum());
            }
        }
        if ("ro.miui.notch".equals(key) && (origVal == null || origVal.trim().isEmpty())) {
            return "1";
        }
        return origVal;
    }

    public static int interceptSystemPropInt(String key, int origVal) {
        if ("persist.vendor.cameraid.totalnum".equals(key) && origVal <= 0) {
            return getCameraTotalNum();
        }
        return origVal;
    }

    /**
     * Safe fallback for missing Xiaomi vendor metadata tags (VTNF) on MIUI V14 vendor HAL.
     * Never overrides a real value returned by the vendor HAL.
     */
    public static Object fallbackVendorTagValue(CameraCharacteristics cc, String tagName, Object origValue) {
        if (origValue != null || tagName == null) {
            return origValue;
        }
        if ("com.xiaomi.lens.info.availableApertures".equals(tagName)) {
            if (cc != null) {
                try {
                    float[] std = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
                    if (std != null && std.length > 0) return std;
                } catch (Throwable ignored) {
                }
            }
            return new float[]{1.9f};
        }
        if ("com.xiaomi.lens.info.availableApertureModes".equals(tagName)) {
            return new int[]{0};
        }
        if ("com.xiaomi.objectTrackingConfig.zoom".equals(tagName)) {
            return deriveZoomBounds(cc);
        }
        if ("com.xiaomi.customquality.enable".equals(tagName)) {
            return Byte.valueOf((byte) 1);
        }
        if ("com.xiaomi.streetshoot.enabled".equals(tagName)
                || "com.xiaomi.liveshot.enabled".equals(tagName)
                || "com.xiaomi.satFastzoom.isZoomSpeedUp".equals(tagName)) {
            return Byte.valueOf((byte) 0);
        }
        if ("com.xiaomi.ext.control.liteGallery.status".equals(tagName)) {
            return Integer.valueOf(0);
        }
        return null;
    }

    /**
     * 1-arg smali-hook overload for getOptimizedZoomRatioParamsForSmartFOV()[F.
     */
    public static float[] fallbackSmartFovZoomParams(float[] orig) {
        return fallbackSmartFovZoomParams(null, orig);
    }

    /**
     * Provides a valid >=7-element SmartFOV zoom parameter array when the MIUI V14 vendor HAL
     * does not publish Xiaomi's 6.4 SmartFOV vendor tag, preventing lens switcher disappearance.
     */
    public static float[] fallbackSmartFovZoomParams(CameraCharacteristics cc, float[] orig) {
        if (orig != null && orig.length >= 7) {
            return orig;
        }
        float[] bounds = deriveZoomBounds(cc);
        float minZoom = sHasUltraWide ? Math.min(0.6f, bounds[0]) : bounds[0];
        float maxZoom = Math.max(10.0f, bounds[1]);
        // Standard 7-slot Xiaomi SmartFOV ratio anchor table: [minUW, 1x, 2x, 5x, maxZoom, wideBase, cropStep]
        return new float[]{minZoom, 1.0f, 2.0f, 5.0f, maxZoom, 1.0f, 0.6f};
    }

    private static float[] deriveZoomBounds(CameraCharacteristics cc) {
        float minZ = sHasUltraWide ? 0.6f : 1.0f;
        float maxZ = 10.0f;
        if (cc != null) {
            try {
                Range<Float> range = cc.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE);
                if (range != null) {
                    if (range.getLower() != null && range.getLower() > 0f) {
                        minZ = Math.min(minZ, range.getLower());
                    }
                    if (range.getUpper() != null && range.getUpper() >= 2.0f) {
                        maxZ = range.getUpper();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return new float[]{minZ, maxZ};
    }

    /**
     * Maps Xiaomi logical/role camera IDs to actual ColorOS sweetin public camera IDs
     * (0=wide, 1=front, 2=depth, 3=macro, 4/5=UW) when the requested ID is not exposed directly.
     */
    public static String mapCameraIdForColorOs(String requestedId) {
        if (requestedId == null || requestedId.isEmpty()) return "0";
        String[] avail = sCachedCameraIds;
        if (avail != null) {
            for (String id : avail) {
                if (requestedId.equals(id)) {
                    return requestedId;
                }
            }
        }
        try {
            int num = Integer.parseInt(requestedId);
            // Common Xiaomi role IDs: 20=wide, 21=UW, 22=macro/aux, 23=tele, 24=macro, 60/61/62/63=logical SAT
            if (num == 21 || num == 61) return sUltraWideId;
            if (num == 22 || num == 24) return sMacroId;
            if (num == 20 || num == 60 || num == 62 || num == 63) return "0";
            if (num == 1 || num == 40) return "1";
        } catch (Throwable ignored) {
        }
        StarlightLogger.w("COMPAT", String.format(Locale.US,
                "Remapped unsupported MIUI cameraId '%s' -> '0' (available=%s)",
                requestedId, Arrays.toString(avail)));
        return "0";
    }

    // ======================== w7.b Mode Gate & MIVI Runtime Router ========================

    private static volatile Boolean sMiviLibsPresent;

    /**
     * Checks whether the MIUI MIVI native image-processing libraries are present on disk.
     * On stock ColorOS 17 MIUI V14 vendor HAL these are absent, so MIVI-only modes stay guarded.
     */
    public static boolean hasMiviVendorLibs() {
        Boolean cached = sMiviLibsPresent;
        if (cached != null) return cached.booleanValue();
        boolean found = new File("/vendor/lib64/libmialgoengine.so").isFile()
                || new File("/system/vendor/lib64/libmialgoengine.so").isFile()
                || new File("/odm/lib64/libmialgoengine.so").isFile();
        sMiviLibsPresent = Boolean.valueOf(found);
        return found;
    }

    /**
     * Gate helper for hardware-backed sweet/sweetin shooting modes & capabilities.
     * Consults miui.util.FeatureParser (backed by mounted device_features XML) and enforces
     * hard safety invariants (SAT zoom 0x9002 is ALWAYS blocked on sweet/sweetin).
     */
    public static boolean isSweetModeEnabled(String modeKey) {
        if (modeKey == null) return false;
        String k = modeKey.toLowerCase(Locale.US);
        if (k.contains("sat") && !k.contains("saturation")) {
            return false;
        }
        // Check XML-backed FeatureParser override if matching key exists
        if (miui.util.FeatureParser.hasFeature(modeKey, miui.util.FeatureParser.TYPE_BOOLEAN)) {
            return miui.util.FeatureParser.getBoolean(modeKey, true);
        }
        switch (k) {
            case "night":
            case "super_night":
                return miui.util.FeatureParser.getBoolean("support_camera_night", true);
            case "pro_video":
            case "pro_video_log":
            case "pro_rec":
                return miui.util.FeatureParser.getBoolean("support_camera_pro_video", true);
            case "slow_motion":
                return miui.util.FeatureParser.getBoolean("support_camera_slow_motion", true);
            case "fast_motion":
                return miui.util.FeatureParser.getBoolean("support_camera_hfr", true);
            case "document":
                return miui.util.FeatureParser.getBoolean("support_camera_document_mode", true);
            case "panorama":
                return miui.util.FeatureParser.getBoolean("support_camera_panorama", true);
            case "long_exposure":
            case "slow_shutter":
                return miui.util.FeatureParser.getBoolean("support_camera_long_exposure", true);
            case "ultra_wide":
                return miui.util.FeatureParser.getBoolean("support_camera_ultra_wide", true);
            case "macro":
                return miui.util.FeatureParser.getBoolean("support_camera_macro_mode", true);
            case "high_res":
            case "ultra_pixel":
                return miui.util.FeatureParser.getBoolean("support_ultra_pixel_photography", true);
            case "beauty":
                return miui.util.FeatureParser.getBoolean("support_camera_skin_beauty", true);
            case "optical_zoom":
                return miui.util.FeatureParser.getBoolean("is_support_optical_zoom", true);
            case "dual_video":
                return miui.util.FeatureParser.getBoolean("support_camera_dual_video", true);
            case "more_mode":
            case "wide_selfie":
            case "ai_watermark":
            case "polaroid":
            case "fun":
                return true;
            default:
                return true;
        }
    }

    /**
     * Direct bridge for concrete *ModuleEntry.support()Z hooks across Leica v6.4's 47-entry loader.
     * Routes hardware-backed sweet/sweetin modes to isSweetModeEnabled() (stock main bar + More drawer)
     * and MIVI-dependent entries to isMiviModeEnabled() so V14 HAL never crashes.
     */
    public static boolean isModuleEntrySupported(String entryName) {
        if (entryName == null || entryName.isEmpty()) return false;
        String lower = entryName.toLowerCase(Locale.US);

        // MIVI / newer-HAL dependent entries -> runtime guarded
        if (lower.contains("supermoon") || lower.contains("moonmodule")) {
            return isMiviModeEnabled("moon");
        }
        if (lower.contains("clone")) {
            return isMiviModeEnabled("clone");
        }
        if (lower.contains("dollyzoom")) {
            return isMiviModeEnabled("dolly_zoom");
        }
        if (lower.contains("cinemaster")) {
            return isMiviModeEnabled("cinemaster");
        }
        if (lower.contains("cinematic") || lower.contains("film") || lower.contains("movie")) {
            return isMiviModeEnabled("cinematic");
        }
        if (lower.contains("street")) {
            return isMiviModeEnabled("street");
        }
        if (lower.contains("ambilight")) {
            return isMiviModeEnabled("ambilight");
        }
        if (lower.contains("vlog") || lower.contains("subvv")) {
            return isMiviModeEnabled("vlog");
        }
        if (lower.contains("dream")) {
            return isMiviModeEnabled("dream");
        }
        if (lower.contains("timefreeze") || lower.contains("timebackflow")) {
            return isMiviModeEnabled("time_freeze");
        }

        // Hardware-backed sweet/sweetin modes & stock More drawer
        if (lower.contains("night")) return isSweetModeEnabled("night");
        if (lower.contains("provideo") || lower.contains("prorec")) return isSweetModeEnabled("pro_video");
        if (lower.contains("slowmotion")) return isSweetModeEnabled("slow_motion");
        if (lower.contains("fastmotion") || lower.contains("timelapse")) return isSweetModeEnabled("fast_motion");
        if (lower.contains("pano")) return isSweetModeEnabled("panorama");
        if (lower.contains("doc")) return isSweetModeEnabled("document");
        if (lower.contains("longexposure") || lower.contains("slowshutter")) return isSweetModeEnabled("long_exposure");
        if (lower.contains("ultrapixel") || lower.contains("pixel") || lower.contains("highres")) {
            return isSweetModeEnabled("ultra_pixel");
        }
        if (lower.contains("more") || lower.contains("edit")) return isSweetModeEnabled("more_mode");
        if (lower.contains("fun") || lower.contains("shortvideo") || lower.contains("milive")) {
            return isSweetModeEnabled("fun");
        }
        if (lower.contains("wideselfie")) return isSweetModeEnabled("wide_selfie");
        if (lower.contains("polaroid")) return isSweetModeEnabled("polaroid");
        if (lower.contains("watermark")) return isSweetModeEnabled("ai_watermark");
        if (lower.contains("dualvideo") || lower.contains("dualcam")) return isSweetModeEnabled("dual_video");
        return true;
    }

    /**
     * Gate helper for MIVI / newer-HAL dependent modes (Moon, Clone, Dolly Zoom, Cinematic,
     * Cinemaster, Street, Ambilight, Vlog, Dream, Time Freeze).
     * Disabled by default on V14 vendor HAL to prevent crashes; unlocks automatically if MIVI
     * vendor libs are installed or if the user enables Experimental MIVI Modes in Settings.
     */
    public static boolean isMiviModeEnabled(String modeKey) {
        if (hasMiviVendorLibs()) {
            return true;
        }
        Context ctx = sAppCtx;
        if (ctx != null) {
            try {
                return StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_EXPERIMENTAL_MIVI_MODES, false);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Integer gate helper for w7.b...e integer feature accessors (e.g. e.n1() == 0 enables Fun mode).
     */
    public static int getSweetIntGate(String gateKey, int defaultValue) {
        if ("fun_mode_flag".equals(gateKey)) {
            // FunModuleEntry checks w7.b.b.a.e.n1() == 0
            return 0;
        }
        if ("aux_count".equals(gateKey)) {
            return getCameraTotalNum();
        }
        return miui.util.FeatureParser.getInteger(gateKey, defaultValue);
    }

    /**
     * Generic annotation-key bridge for w7.b...e and facade annotated feature getters.
     */
    public static boolean isFeatureAnnotationEnabled(String annotationKey, boolean defaultValue) {
        if (annotationKey == null || annotationKey.isEmpty()) return defaultValue;
        String lower = annotationKey.toLowerCase(Locale.US);
        // Hard block SAT zoom & LiveShot on V14 HAL
        if (lower.contains("supportsat") || lower.contains("satzoom")
                || lower.contains("sat_zoom") || lower.contains("liveshot")) {
            return false;
        }
        // MIVI-only modes guarded by runtime vendor-lib check
        if (lower.contains("supermoon") || lower.contains("clonemode")
                || lower.contains("dollyzoom") || lower.contains("cinemaster")
                || lower.contains("ambilight") || lower.contains("timefreeze")
                || lower.contains("film") || lower.contains("vlog")
                || lower.contains("street") || lower.contains("dream")) {
            return isMiviModeEnabled(annotationKey);
        }
        // Hardware-backed sweet/sweetin capabilities & aux lenses
        if (lower.contains("supernight") || lower.contains("night")) {
            return isSweetModeEnabled("night");
        }
        if (lower.contains("ultrawide") || lower.contains("uwcamera")) {
            return isSweetModeEnabled("ultra_wide");
        }
        if (lower.contains("macro")) {
            return isSweetModeEnabled("macro");
        }
        if (lower.contains("opticalzoom")) {
            return isSweetModeEnabled("optical_zoom");
        }
        if (lower.contains("panorama") || lower.contains("pano")) {
            return isSweetModeEnabled("panorama");
        }
        if (lower.contains("document")) {
            return isSweetModeEnabled("document");
        }
        if (lower.contains("slowmotion")) {
            return isSweetModeEnabled("slow_motion");
        }
        if (lower.contains("fastmotion")) {
            return isSweetModeEnabled("fast_motion");
        }
        if (lower.contains("provideo")) {
            return isSweetModeEnabled("pro_video");
        }
        if (lower.contains("longexposure") || lower.contains("slowshutter")) {
            return isSweetModeEnabled("long_exposure");
        }
        if (lower.contains("ultrapixel") || lower.contains("highres")
                || lower.contains("pixel64") || lower.contains("pixel108")
                || lower.contains("superresolution")) {
            return isSweetModeEnabled("ultra_pixel");
        }
        if (lower.contains("moremode")) {
            return isSweetModeEnabled("more_mode");
        }
        if (lower.contains("beauty")) {
            return isSweetModeEnabled("beauty");
        }
        return miui.util.FeatureParser.getBoolean(annotationKey, defaultValue);
    }
}
