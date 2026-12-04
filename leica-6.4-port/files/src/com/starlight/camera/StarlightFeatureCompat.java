package com.starlight.camera;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.util.Range;
import android.util.Size;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ColorOS 17 / Android 17 Compatibility, Multi-Lens Sensor Bridge & Feature Restoration Layer
 * for Redmi Note 10 Pro / Pro Max (sweet / sweetin) running Xiaomi Leica Camera v6.4 HyperOS.
 *
 * Bridges:
 *  1. Mounted /system/etc/device_features/{OP595DL1,ossi,sweetin,sweet}.xml + miui.util.FeatureParser.
 *  2. Dynamic multi-lens probing & Camera2DataContainer ID bridge (0=wide, 1=front, 3=macro, 4/5=UW)
 *     so the 0.6x / 1x / 2x / Macro sensor switcher appears and works in Photo, Video, Night, and Pro.
 *  3. Video 4K30/60, 1080p30/60/120, 720p30/60/120/240 & v6.1 video extra capability gates.
 *  4. Photo AI Scene (ASD), Photo/Portrait/Video Beauty & Filter capability gates.
 *  5. Built-in Documents mode (bypasses com.miui.mediaeditor "Install Gallery Editor" prompt).
 *  6. Non-MIVI Night & Ultra HD (64/108MP) capability routing (prevents V14 HAL freeze/hang).
 *  7. Clean Short Video mutual-exclusion pairing (1 working mode instead of 3 broken duplicates)
 *     and offline Vlog / dynamic-feature bypass (eliminates China CDN "Network error" prompt).
 *
 * Credits: Starlight.
 */
public final class StarlightFeatureCompat {
    private static final String[] DEVICE_FEATURE_PATHS = {
            "/system/etc/device_features/OP595DL1.xml",
            "/system/etc/device_features/ossi.xml",
            "/system/etc/device_features/sweetin.xml",
            "/system/etc/device_features/sweet.xml",
            "/product/etc/device_features/OP595DL1.xml",
            "/product/etc/device_features/ossi.xml",
            "/product/etc/device_features/sweetin.xml",
            "/product/etc/device_features/sweet.xml",
            "/vendor/etc/device_features/sweet.xml",
            "/data/local/tmp/starlight_device_features/sweetin.xml"
    };

    private static volatile Context sAppCtx;
    private static volatile String[] sCachedCameraIds = new String[]{"0", "1", "2", "3", "7", "8"};
    private static volatile int sCameraCount = 6;
    private static volatile boolean sHasUltraWide = true;
    private static volatile boolean sHasMacro = true;
    private static volatile String sUltraWideId = "7";
    private static volatile String sMacroId = "3";
    private static volatile int sMaxWidePhotoWidth = 9248;
    private static volatile int sMaxWidePhotoHeight = 6936;
    private static volatile String sDetectedSummary = "0:wide, 1:front, 2:depth, 3:macro, 7:uw, 8:logical_bokeh";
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
                    if ("0".equals(id)) {
                        if (fl > 0f) wideFocal = fl;
                        probeMaxWideResolution(cc);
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
                    } else if ("8".equals(id)) {
                        role = "logical_bokeh";
                    } else if (fl > 0f && fl < (wideFocal * 0.72f)) {
                        role = "uw";
                        if (!foundUw) {
                            foundUw = true;
                            sUltraWideId = id;
                        }
                    } else if ("7".equals(id) || "4".equals(id) || "5".equals(id)) {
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
                    + " maxWide=" + sMaxWidePhotoWidth + "x" + sMaxWidePhotoHeight
                    + " featuresXml=" + getDeviceFeaturesStatus());
        } catch (Throwable t) {
            StarlightLogger.w("COMPAT", "probeCameras failed: " + t.getMessage());
        }
    }

    private static void probeMaxWideResolution(CameraCharacteristics cc) {
        try {
            StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map == null) return;
            Size[] sizes = map.getOutputSizes(ImageFormat.JPEG);
            if (sizes == null) return;
            long bestArea = 0L;
            for (Size sz : sizes) {
                if (sz == null) continue;
                long area = (long) sz.getWidth() * sz.getHeight();
                if (area > bestArea) {
                    bestArea = area;
                    sMaxWidePhotoWidth = sz.getWidth();
                    sMaxWidePhotoHeight = sz.getHeight();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static int getCameraTotalNum() {
        return Math.max(2, sCameraCount);
    }

    public static String getDetectedCameraSummary() {
        return sDetectedSummary;
    }

    public static boolean hasUltraWideLens() {
        return sHasUltraWide;
    }

    public static boolean hasMacroLens() {
        return sHasMacro;
    }

    public static int getMainBackCameraIdInt() {
        return 0;
    }

    public static int getFrontCameraIdInt() {
        return 1;
    }

    /**
     * Bridges Leica v6.4 Camera2DataContainer.getUltraWideCameraId() to the real probed
     * ColorOS 17 sweet/sweetin Ultra-Wide sensor ID (public ID 7 on ColorOS 17, fallback 4/5).
     */
    public static int getUltraWideCameraIdInt() {
        if (!sHasUltraWide) return -1;
        return parseCameraIdOrDefault(sUltraWideId, 7);
    }

    /**
     * Bridges Leica v6.4 Camera2DataContainer.getStandaloneMacroCameraId() to the real probed
     * ColorOS 17 sweet/sweetin Macro sensor ID (typically 3 instead of Xiaomi's 22/24).
     */
    public static int getStandaloneMacroCameraIdInt() {
        if (!sHasMacro) return -1;
        return parseCameraIdOrDefault(sMacroId, 3);
    }

    public static int getAuxCameraIdInt() {
        return getUltraWideCameraIdInt();
    }

    /**
     * Resolves an already-returned Camera2DataContainer lens ID: preserves valid non-negative
     * IDs from stock Xiaomi logic, and supplies our probed ColorOS ID whenever stock returns -1.
     */
    public static int resolveUltraWideCameraId(int origId) {
        if (origId >= 0 && isCameraIdAvailable(String.valueOf(origId))) {
            return origId;
        }
        return getUltraWideCameraIdInt();
    }

    public static int resolveStandaloneMacroCameraId(int origId) {
        if (origId >= 0 && isCameraIdAvailable(String.valueOf(origId))) {
            return origId;
        }
        return getStandaloneMacroCameraIdInt();
    }

    public static int resolveMainBackCameraId(int origId) {
        return origId >= 0 ? origId : 0;
    }

    private static boolean isCameraIdAvailable(String candidate) {
        String[] avail = sCachedCameraIds;
        if (avail == null || candidate == null) return false;
        for (String id : avail) {
            if (candidate.equals(id)) return true;
        }
        return false;
    }

    private static int parseCameraIdOrDefault(String id, int defVal) {
        try {
            return Integer.parseInt(id);
        } catch (Throwable ignored) {
            return defVal;
        }
    }

    public static int getMaxWidePhotoWidth() {
        return sMaxWidePhotoWidth;
    }

    public static int getMaxWidePhotoHeight() {
        return sMaxWidePhotoHeight;
    }

    public static String getRearUltraPixelConfig() {
        String dev = getXiaomiDeviceName();
        if ("sweet".equalsIgnoreCase(dev)) {
            return "108MP:12000x9000";
        }
        return "64MP:" + sMaxWidePhotoWidth + "x" + sMaxWidePhotoHeight;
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

    private static final Object UNKNOWN_TYPE_SENTINEL = new Object();
    private static final ConcurrentHashMap<Object, Object> sKeyTypeCache = new ConcurrentHashMap<>();
    private static final int[] DEFAULT_ASD_SCENE_MODES = {
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 25, 30, 35
    };

    /**
     * Legacy 3-arg entrypoint kept fail-closed: without a proven expected runtime type,
     * never synthesize an untyped object that could trigger a ClassCastException in caller bytecode.
     */
    public static Object fallbackVendorTagValue(CameraCharacteristics cc, String tagName, Object origValue) {
        return origValue;
    }

    /**
     * Type-safe, fail-closed fallback for missing Xiaomi vendor metadata tags (VTNF) on MIUI V14 HAL.
     * NEVER returns any object unless `expectedType` is positively known (not null / not Object.class)
     * and `expectedType.isInstance(result)` holds true.
     */
    public static Object fallbackVendorTagValue(
            CameraCharacteristics cc,
            String tagName,
            Object origValue,
            Class<?> expectedType) {
        Class<?> targetType = normalizeExpectedType(expectedType);
        if (origValue != null) {
            if (targetType == null || targetType.isInstance(origValue)) {
                return origValue;
            }
            Object coercedReal = coerceToExpectedType(origValue, targetType);
            if (coercedReal != null && targetType.isInstance(coercedReal)) {
                sVendorTagTypeCoercions.incrementAndGet();
                return coercedReal;
            }
            return null;
        }
        if (tagName == null || targetType == null) {
            return null;
        }
        Object semantic = computeSemanticFallback(cc, tagName, targetType);
        if (semantic == null) {
            return null;
        }
        Object coerced = coerceToExpectedType(semantic, targetType);
        if (coerced != null && targetType.isInstance(coerced)) {
            return coerced;
        }
        return null;
    }

    private static Object computeSemanticFallback(
            CameraCharacteristics cc, String tagName, Class<?> targetType) {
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
        if ("com.xiaomi.ai.asd.availableSceneMode".equals(tagName)
                || "xiaomi.ai.asd.availableSceneMode".equals(tagName)) {
            // Standard MIUI ASD scene IDs — coerced to byte[] or int[] depending on Key<T> / check-cast!
            return DEFAULT_ASD_SCENE_MODES;
        }
        if ("com.xiaomi.streetshoot.enabled".equals(tagName)
                || "com.xiaomi.liveshot.enabled".equals(tagName)
                || "com.xiaomi.satFastzoom.isZoomSpeedUp".equals(tagName)) {
            return Integer.valueOf(0);
        }
        if ("com.xiaomi.ext.control.liteGallery.status".equals(tagName)) {
            return Integer.valueOf(0);
        }
        if ("com.xiaomi.customquality.enable".equals(tagName)
                || "xiaomi.ai.asd.enabled".equals(tagName)
                || "com.xiaomi.ai.asd.enabled".equals(tagName)
                || "xiaomi.ai.asd.available".equals(tagName)
                || "com.xiaomi.ai.asd.available".equals(tagName)
                || "com.xiaomi.camera.supportedfeatures.beauty".equals(tagName)
                || "com.xiaomi.camera.supportedfeatures.videoBeauty".equals(tagName)
                || "com.xiaomi.camera.supportedfeatures.superNight".equals(tagName)
                || "com.xiaomi.camera.supportedfeatures.ultraWide".equals(tagName)
                || "com.xiaomi.camera.ultraWide.supported".equals(tagName)
                || "com.xiaomi.camera.supportedfeatures.macro".equals(tagName)
                || "com.xiaomi.camera.macro.supported".equals(tagName)
                || "com.xiaomi.camera.supportedfeatures.AIEnhancedVideo".equals(tagName)) {
            return Integer.valueOf(1);
        }
        // Scoped scalar-only capability fallback (never enables SAT/streetshoot/liveshot/mivi,
        // and never synthesizes arrays for unknown tag layouts).
        if (targetType == Byte.class || targetType == Integer.class || targetType == Boolean.class) {
            String lower = tagName.toLowerCase(Locale.US);
            if ((lower.startsWith("com.xiaomi.") || lower.startsWith("xiaomi."))
                    && !lower.contains("sat")
                    && !lower.contains("streetshoot")
                    && !lower.contains("liveshot")
                    && !lower.contains("mivi")) {
                if ((lower.contains("ai.asd") || lower.contains("ultrawide") || lower.contains("macro")
                        || lower.contains("beauty") || lower.contains("supernight"))
                        && (lower.contains("available") || lower.contains("supported") || lower.contains("enable"))) {
                    return Integer.valueOf(1);
                }
            }
        }
        return null;
    }

    private static Class<?> normalizeExpectedType(Class<?> cls) {
        if (cls == null || cls == Object.class) return null;
        if (cls == byte.class) return Byte.class;
        if (cls == int.class) return Integer.class;
        if (cls == boolean.class) return Boolean.class;
        if (cls == float.class) return Float.class;
        if (cls == long.class) return Long.class;
        if (cls == double.class) return Double.class;
        if (cls == short.class) return Short.class;
        return cls;
    }

    static Object coerceToExpectedType(Object raw, Class<?> expectedType) {
        if (raw == null || expectedType == null) return null;
        Class<?> target = normalizeExpectedType(expectedType);
        if (target == null) return null;
        if (target.isInstance(raw)) return raw;

        if (target == byte[].class) {
            if (raw instanceof int[]) {
                int[] src = (int[]) raw;
                byte[] dst = new byte[src.length];
                for (int i = 0; i < src.length; i++) dst[i] = (byte) src[i];
                return dst;
            }
            if (raw instanceof Number) {
                return new byte[]{((Number) raw).byteValue()};
            }
            if (raw instanceof Boolean) {
                return new byte[]{(byte) (((Boolean) raw).booleanValue() ? 1 : 0)};
            }
            return null;
        }
        if (target == int[].class) {
            if (raw instanceof byte[]) {
                byte[] src = (byte[]) raw;
                int[] dst = new int[src.length];
                for (int i = 0; i < src.length; i++) dst[i] = src[i];
                return dst;
            }
            if (raw instanceof Number) {
                return new int[]{((Number) raw).intValue()};
            }
            if (raw instanceof Boolean) {
                return new int[]{((Boolean) raw).booleanValue() ? 1 : 0};
            }
            return null;
        }
        if (target == float[].class) {
            if (raw instanceof Number) {
                return new float[]{((Number) raw).floatValue()};
            }
            if (raw instanceof int[]) {
                int[] src = (int[]) raw;
                float[] dst = new float[src.length];
                for (int i = 0; i < src.length; i++) dst[i] = (float) src[i];
                return dst;
            }
            if (raw instanceof byte[]) {
                byte[] src = (byte[]) raw;
                float[] dst = new float[src.length];
                for (int i = 0; i < src.length; i++) dst[i] = (float) src[i];
                return dst;
            }
            return null;
        }
        if (target == Byte.class) {
            if (raw instanceof Number) return Byte.valueOf(((Number) raw).byteValue());
            if (raw instanceof Boolean) return Byte.valueOf((byte) (((Boolean) raw).booleanValue() ? 1 : 0));
            if (raw instanceof byte[] && ((byte[]) raw).length > 0) return Byte.valueOf(((byte[]) raw)[0]);
            if (raw instanceof int[] && ((int[]) raw).length > 0) return Byte.valueOf((byte) ((int[]) raw)[0]);
            return null;
        }
        if (target == Integer.class) {
            if (raw instanceof Number) return Integer.valueOf(((Number) raw).intValue());
            if (raw instanceof Boolean) return Integer.valueOf(((Boolean) raw).booleanValue() ? 1 : 0);
            if (raw instanceof int[] && ((int[]) raw).length > 0) return Integer.valueOf(((int[]) raw)[0]);
            if (raw instanceof byte[] && ((byte[]) raw).length > 0) return Integer.valueOf(((byte[]) raw)[0]);
            return null;
        }
        if (target == Boolean.class) {
            if (raw instanceof Number) return Boolean.valueOf(((Number) raw).intValue() != 0);
            if (raw instanceof byte[] && ((byte[]) raw).length > 0) return Boolean.valueOf(((byte[]) raw)[0] != 0);
            if (raw instanceof int[] && ((int[]) raw).length > 0) return Boolean.valueOf(((int[]) raw)[0] != 0);
            return null;
        }
        if (target == Float.class) {
            if (raw instanceof Number) return Float.valueOf(((Number) raw).floatValue());
            if (raw instanceof float[] && ((float[]) raw).length > 0) return Float.valueOf(((float[]) raw)[0]);
            return null;
        }
        return null;
    }

    /**
     * Extracts the runtime expected value class (Class&lt;T&gt;) from a CameraCharacteristics.Key&lt;T&gt;,
     * CameraMetadataNative.Key&lt;T&gt;, or Xiaomi VendorTag wrapper, cached per key instance.
     * Returns null (fail-closed) whenever reflection is unavailable or blocked.
     */
    public static Class<?> resolveExpectedKeyType(Object keyObj) {
        if (keyObj == null) return null;
        try {
            Object cached = sKeyTypeCache.get(keyObj);
            if (cached != null) {
                return cached == UNKNOWN_TYPE_SENTINEL ? null : (Class<?>) cached;
            }
        } catch (Throwable ignored) {
        }
        Class<?> resolved = normalizeExpectedType(introspectKeyType(keyObj, 0));
        try {
            if (sKeyTypeCache.size() < 2048) {
                sKeyTypeCache.put(keyObj, resolved != null ? resolved : UNKNOWN_TYPE_SENTINEL);
            }
        } catch (Throwable ignored) {
        }
        return resolved;
    }

    private static Class<?> introspectKeyType(Object obj, int depth) {
        if (obj == null || depth > 3) return null;
        Class<?> cls = obj.getClass();

        // 1. Direct getType() method (CameraMetadataNative.Key or Xiaomi VendorTag)
        try {
            Method m = cls.getMethod("getType");
            Object res = m.invoke(obj);
            if (res instanceof Class) {
                Class<?> norm = normalizeExpectedType((Class<?>) res);
                if (norm != null) return norm;
            }
        } catch (Throwable ignored) {
        }

        // 2. CameraCharacteristics.Key.getNativeKey() -> CameraMetadataNative.Key.getType()
        try {
            Method getNative = cls.getDeclaredMethod("getNativeKey");
            getNative.setAccessible(true);
            Object nativeKey = getNative.invoke(obj);
            if (nativeKey != null && nativeKey != obj) {
                Class<?> nested = introspectKeyType(nativeKey, depth + 1);
                if (nested != null) return nested;
            }
        } catch (Throwable ignored) {
        }

        // 3. CameraMetadataNative.Key.getTypeReference().getRawType()
        try {
            Method getRef = cls.getDeclaredMethod("getTypeReference");
            getRef.setAccessible(true);
            Object typeRef = getRef.invoke(obj);
            if (typeRef != null) {
                Method getRaw = typeRef.getClass().getMethod("getRawType");
                Object raw = getRaw.invoke(typeRef);
                if (raw instanceof Class) {
                    Class<?> norm = normalizeExpectedType((Class<?>) raw);
                    if (norm != null) return norm;
                }
            }
        } catch (Throwable ignored) {
        }

        // 4. Xiaomi VendorTag.getKey() wrapper
        try {
            Method getKey = cls.getMethod("getKey");
            Object innerKey = getKey.invoke(obj);
            if (innerKey != null && innerKey != obj) {
                Class<?> nested = introspectKeyType(innerKey, depth + 1);
                if (nested != null) return nested;
            }
        } catch (Throwable ignored) {
        }

        // 5. Direct field inspection (mType, mKey, mTypeReference, or Class<?> field on app-owned VendorTag)
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            Field[] fields;
            try {
                fields = cur.getDeclaredFields();
            } catch (Throwable ignored) {
                continue;
            }
            for (Field f : fields) {
                String fname = f.getName();
                Class<?> ftype = f.getType();
                if (ftype == Class.class || "mType".equals(fname) || "type".equals(fname)) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(obj);
                        if (v instanceof Class) {
                            Class<?> norm = normalizeExpectedType((Class<?>) v);
                            if (norm != null) return norm;
                        }
                    } catch (Throwable ignored) {
                    }
                } else if ("mKey".equals(fname) || CameraCharacteristics.Key.class.isAssignableFrom(ftype)) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(obj);
                        if (v != null && v != obj) {
                            Class<?> nested = introspectKeyType(v, depth + 1);
                            if (nested != null) return nested;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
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

    // ======================== Documents, Offline Dynamic-Feature & VendorTag Bridges ========================

    private static final AtomicInteger sVendorTagFallbackHits = new AtomicInteger(0);
    private static final AtomicInteger sVendorTagTypeCoercions = new AtomicInteger(0);
    private static final AtomicInteger sDocsBypassHits = new AtomicInteger(0);
    private static final AtomicInteger sVlogBypassHits = new AtomicInteger(0);

    /**
     * Bypasses Xiaomi's com.miui.mediaeditor ("Install Gallery Editor") dependency check in
     * Documents mode so built-in on-device document scanning & perspective crop work directly.
     */
    public static boolean isMediaEditorAvailable() {
        sDocsBypassHits.incrementAndGet();
        return true;
    }

    /**
     * Returns a high synthetic versionCode for com.miui.mediaeditor so Leica v6.4 version-gated
     * Gallery Editor capability checks pass without prompting "Install Gallery Editor" on ColorOS.
     */
    public static int getMediaEditorVersionCode() {
        sDocsBypassHits.incrementAndGet();
        return 2000000000;
    }

    public static long getMediaEditorLongVersionCode() {
        sDocsBypassHits.incrementAndGet();
        return 2000000000L;
    }

    /**
     * Bypasses Xiaomi's blocked China CDN SplitInstall / MultiFeatureManager online download
     * check for Vlog, Short Video, Documents, and camera plugins so they open offline cleanly
     * without "Download failed / Network error" dialogs.
     */
    public static boolean isDynamicFeatureInstalled(String featureName) {
        sVlogBypassHits.incrementAndGet();
        if (featureName == null || featureName.isEmpty()) {
            return true;
        }
        StarlightLogger.i("COMPAT", "Offline dynamic-feature bypass: marking '" + featureName + "' ready");
        return true;
    }

    public static boolean shouldSkipDynamicFeatureDownload() {
        sVlogBypassHits.incrementAndGet();
        return true;
    }

    // --- Layer 1: Zero-register-overhead typed smali bridge entrypoints (exact 2-arg descriptor) ---

    public static Object getVendorTagAsByteArray(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, byte[].class);
    }

    public static Object getVendorTagAsIntArray(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, int[].class);
    }

    public static Object getVendorTagAsFloatArray(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, float[].class);
    }

    public static Object getVendorTagAsByte(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, Byte.class);
    }

    public static Object getVendorTagAsInteger(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, Integer.class);
    }

    public static Object getVendorTagAsBoolean(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, Boolean.class);
    }

    public static Object getVendorTagAsFloat(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, Float.class);
    }

    public static Object getVendorTagAsString(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, String.class);
    }

    /**
     * Generic hook target for CameraCharacteristics.get(Key) inside VendorTagHelper when no
     * immediate Dalvik check-cast exists at the call site. Uses Layer 2 runtime Key type
     * introspection and Layer 3 fail-closed coercion — returns null whenever type is unproven.
     */
    public static Object getVendorTagSafe(CameraCharacteristics cc, CameraCharacteristics.Key<?> key) {
        return getVendorTagSafe(cc, key, null);
    }

    /**
     * Core three-layer fail-closed vendor-tag reader:
     *  1. Reads real HAL value first and validates/coerces against `expectedType` if known
     *     (prevents ClassCastException even when MIUI V14 HAL wire type differs from Leica 6.4).
     *  2. If HAL returns null, resolves expected type (explicit -> Layer 2 Key introspection).
     *  3. Synthesizes & coerces fallback ONLY when `expectedType` is proven and `isInstance` holds.
     */
    public static Object getVendorTagSafe(
            CameraCharacteristics cc,
            CameraCharacteristics.Key<?> key,
            Class<?> explicitExpectedType) {
        Class<?> targetType = normalizeExpectedType(explicitExpectedType);
        if (targetType == null && key != null) {
            targetType = resolveExpectedKeyType(key);
        }

        Object val = null;
        if (cc != null && key != null) {
            try {
                val = cc.get(key);
            } catch (Throwable ignored) {
            }
        }
        if (val != null) {
            if (targetType == null || targetType.isInstance(val)) {
                return val;
            }
            Object coercedReal = coerceToExpectedType(val, targetType);
            sVendorTagTypeCoercions.incrementAndGet();
            if (coercedReal != null && targetType.isInstance(coercedReal)) {
                return coercedReal;
            }
            StarlightLogger.w("COMPAT", "VendorTag type mismatch guarded: tag="
                    + (key != null ? key.getName() : "null")
                    + " halType=" + val.getClass().getName()
                    + " expected=" + targetType.getName() + " -> returning null");
            return null;
        }
        if (key == null || targetType == null) {
            return null;
        }
        String tagName = key.getName();
        Object fb = fallbackVendorTagValue(cc, tagName, null, targetType);
        if (fb != null) {
            sVendorTagFallbackHits.incrementAndGet();
        }
        return fb;
    }

    /**
     * Post-call fallback bridge for VendorTagHelper.getValueSafely/getValueQuietly where keyObj
     * may be a CameraCharacteristics.Key, String, or Xiaomi VendorTag wrapper.
     */
    public static Object getVendorTagFallback(CameraCharacteristics cc, Object keyObj, Object rawValue) {
        Class<?> targetType = resolveExpectedKeyType(keyObj);
        if (rawValue != null) {
            if (targetType == null || targetType.isInstance(rawValue)) {
                return rawValue;
            }
            Object coerced = coerceToExpectedType(rawValue, targetType);
            sVendorTagTypeCoercions.incrementAndGet();
            return (coerced != null && targetType.isInstance(coerced)) ? coerced : null;
        }
        String tagName = extractVendorTagName(keyObj);
        if (tagName == null || tagName.isEmpty() || targetType == null) {
            return null;
        }
        Object fb = fallbackVendorTagValue(cc, tagName, null, targetType);
        if (fb != null) {
            sVendorTagFallbackHits.incrementAndGet();
        }
        return fb;
    }

    private static String extractVendorTagName(Object keyObj) {
        if (keyObj == null) return null;
        if (keyObj instanceof String) return (String) keyObj;
        if (keyObj instanceof CameraCharacteristics.Key) {
            return ((CameraCharacteristics.Key<?>) keyObj).getName();
        }
        try {
            Object name = keyObj.getClass().getMethod("getName").invoke(keyObj);
            if (name instanceof String) return (String) name;
        } catch (Throwable ignored) {
        }
        return keyObj.toString();
    }

    public static int getVendorTagFallbackHits() {
        return sVendorTagFallbackHits.get();
    }

    public static int getVendorTagTypeCoercions() {
        return sVendorTagTypeCoercions.get();
    }

    public static int getDocsBypassHits() {
        return sDocsBypassHits.get();
    }

    public static int getVlogBypassHits() {
        return sVlogBypassHits.get();
    }

    public static String getBypassTelemetrySummary() {
        return "vendorTagFallbacks=" + sVendorTagFallbackHits.get()
                + " vendorTagCoercions=" + sVendorTagTypeCoercions.get()
                + " docsBypass=" + sDocsBypassHits.get()
                + " vlogBypass=" + sVlogBypassHits.get();
    }

    // ======================== w7.b Mode Gate & MIVI Runtime Router ========================

    private static volatile Boolean sMiviLibsPresent;

    /**
     * Checks whether the MIUI MIVI native image-processing libraries are present on disk.
     * On stock ColorOS 17 MIUI V14 vendor HAL these are absent, so Night/Ultra HD route to
     * non-MIVI Camera2 paths instead of freezing while waiting for missing libmialgoengine.so.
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
     * Enforces hard safety invariants (SAT zoom 0x9002 is ALWAYS blocked on sweet/sweetin).
     */
    public static boolean isSweetModeEnabled(String modeKey) {
        if (modeKey == null) return false;
        String k = modeKey.toLowerCase(Locale.US);
        if (k.contains("sat") && !k.contains("saturation")) {
            return false;
        }
        if ("mivi2".equals(k) || "super_night_mivi".equals(k)) {
            return hasMiviVendorLibs();
        }
        if ("document_mode2".equals(k) || "dynamic_feature".equals(k)
                || "mi_live".equals(k) || "milive".equals(k) || "live".equals(k)
                || "live_module".equals(k) || "videoshort".equals(k)) {
            return false;
        }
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
            case "video_4k60":
                return StarlightGlass.is4k60Unlocked();
            case "video_60fps":
                return miui.util.FeatureParser.getBoolean("support_camera_video_60fps", true);
            case "video_120fps":
                return StarlightGlass.getTarget1080pMaxFps(sAppCtx) >= 120
                        || miui.util.FeatureParser.getBoolean("support_camera_video_120fps", true);
            case "video_240fps":
                return StarlightGlass.getTarget720pMaxFps(sAppCtx) >= 120
                        || miui.util.FeatureParser.getBoolean("support_camera_video_240fps", true);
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
            case "ultra_wide_video":
                return sHasUltraWide && miui.util.FeatureParser.getBoolean("support_camera_ultra_wide", true);
            case "macro":
            case "macro_video":
                return sHasMacro && miui.util.FeatureParser.getBoolean("support_camera_macro_mode", true);
            case "high_res":
            case "ultra_pixel":
                return miui.util.FeatureParser.getBoolean("support_ultra_pixel_photography", true);
            case "beauty":
            case "portrait_beauty":
            case "portrait_lighting":
            case "portrait_filter":
            case "video_beauty":
            case "video_filter":
            case "video_bokeh":
                return StarlightFilterEngine.isBeautyUnlockEnabled()
                        && miui.util.FeatureParser.getBoolean("support_camera_skin_beauty", true);
            case "ai_scene":
            case "ai_video":
                return miui.util.FeatureParser.getBoolean("support_camera_ai_scene", true);
            case "optical_zoom":
                return (sHasUltraWide || sHasMacro)
                        && miui.util.FeatureParser.getBoolean("is_support_optical_zoom", true);
            case "dual_video":
                return miui.util.FeatureParser.getBoolean("support_camera_dual_video", true);
            case "vlog":
                return miui.util.FeatureParser.getBoolean("support_camera_vlog", true);
            case "short_video":
            case "fun":
                return miui.util.FeatureParser.getBoolean("support_camera_short_video", true);
            case "movie_solid":
            case "audio_focus":
            case "video_tag":
            case "subtitle":
            case "more_mode":
            case "wide_selfie":
            case "ai_watermark":
            case "polaroid":
                return true;
            default:
                return true;
        }
    }

    /**
     * Direct bridge for concrete *ModuleEntry.support()Z hooks across Leica v6.4's 47-entry loader.
     *
     * Key Short Video pairing fix:
     * Leica v6.4 ships 3 mutually-exclusive Short Video module entries (FunModuleEntry,
     * MiLiveModuleEntry, LiveModuleEntry/VideoShortModuleEntry) selected by e.n1(). Enabling all 3
     * creates 3 identical colliding "Short video" icons where MiLive/Live fail on missing TikTok/CN
     * SDKs. We strictly pair FunModuleEntry (matching e.n1() == 0) so exactly ONE clean, working
     * Short Video mode appears, and keep Vlog enabled with offline dynamic-feature bypass.
     */
    public static boolean isModuleEntrySupported(String entryName) {
        if (entryName == null || entryName.isEmpty()) return false;
        String lower = entryName.toLowerCase(Locale.US);

        // Short Video 3-way mutual exclusion: keep FunModuleEntry (e.n1()==0), block colliding MiLive/Live clones
        if (lower.contains("milive") || lower.equals("livemoduleentry")
                || lower.contains("videoshort") || lower.contains("shortvideo")) {
            return false;
        }
        if (lower.equals("funmoduleentry") || (lower.contains("fun") && !lower.contains("function"))) {
            return isSweetModeEnabled("short_video");
        }

        // Vlog (paired with offline dynamic-feature bypass so no network download error appears)
        if (lower.contains("vlog") || lower.contains("subvv") || lower.equals("vvmoduleentry")) {
            return isSweetModeEnabled("vlog");
        }

        // MIVI-dependent entries (automatically unlocked if MIVI libs exist or Experimental MIVI toggle ON)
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
        if (lower.contains("wideselfie")) return isSweetModeEnabled("wide_selfie");
        if (lower.contains("polaroid")) return isSweetModeEnabled("polaroid");
        if (lower.contains("watermark")) return isSweetModeEnabled("ai_watermark");
        if (lower.contains("dualvideo") || lower.contains("dualcam")) return isSweetModeEnabled("dual_video");
        return true;
    }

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
     * Integer gate helper for w7.b...e integer feature accessors (e.g. e.n1() == 0 selects Fun Short Video).
     */
    public static int getSweetIntGate(String gateKey, int defaultValue) {
        if ("fun_mode_flag".equals(gateKey)) {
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

        // Hard safety blocks on V14 HAL (never SAT 0x9002, never MIVI2 hang, never Doc2 mediaeditor gate, never cloud split download)
        if (lower.contains("supportsat") || lower.contains("satzoom")
                || lower.contains("sat_zoom") || lower.contains("liveshot")) {
            return false;
        }
        if (lower.contains("mivi2") || lower.contains("mivinight") || lower.contains("supernightmivi")) {
            return hasMiviVendorLibs();
        }
        if (lower.contains("documentmode2") || lower.contains("docmode2") || lower.contains("mediaeditor")) {
            return false;
        }
        if (lower.contains("dynamicfeature") || lower.contains("needdownload") || lower.contains("splitinstall")) {
            return false;
        }

        // Video FPS & v6.1 video extras
        if (lower.contains("4k60") || lower.contains("4k_60") || lower.contains("uhd60")) {
            return isSweetModeEnabled("video_4k60");
        }
        if (lower.contains("video60") || lower.contains("fps60") || lower.contains("60fps")) {
            return isSweetModeEnabled("video_60fps");
        }
        if (lower.contains("video120") || lower.contains("fps120") || lower.contains("120fps") || lower.contains("hfr")) {
            return isSweetModeEnabled("video_120fps");
        }
        if (lower.contains("video240") || lower.contains("fps240") || lower.contains("240fps")) {
            return isSweetModeEnabled("video_240fps");
        }
        if (lower.contains("moviesolid") || lower.contains("eis") || lower.contains("stabiliz")) {
            return isSweetModeEnabled("movie_solid");
        }
        if (lower.contains("audiofocus") || lower.contains("videotag") || lower.contains("subtitle")) {
            return true;
        }
        if (lower.contains("videobeauty")) {
            return isSweetModeEnabled("video_beauty");
        }
        if (lower.contains("videofilter") || lower.contains("videomasterfilter")) {
            return isSweetModeEnabled("video_filter");
        }
        if (lower.contains("videobokeh")) {
            return isSweetModeEnabled("video_bokeh");
        }
        if (lower.contains("macroinvideo") || lower.contains("videomacro")) {
            return isSweetModeEnabled("macro_video");
        }
        if (lower.contains("ultrawideinvideo") || lower.contains("videoultrawide")) {
            return isSweetModeEnabled("ultra_wide_video");
        }

        // Photo AI Scene (ASD) & Portrait/Photo Beauty + Filters
        if (lower.contains("aiscene") || lower.contains("ai_scene") || lower.contains("supportedasd")
                || lower.contains("aienhanced") || lower.contains("aicamera")) {
            return isSweetModeEnabled("ai_scene");
        }
        if (lower.contains("portraitbeauty") || lower.contains("portraitlighting")
                || lower.contains("portraitfilter") || lower.contains("skinbeauty")
                || lower.contains("beauty") || lower.contains("makeup")
                || lower.contains("shadereffect") || lower.contains("bokeh")) {
            return isSweetModeEnabled("beauty");
        }

        // Vlog & Short Video (kept working & paired offline)
        if (lower.contains("vlog") || lower.contains("subvv")) {
            return isSweetModeEnabled("vlog");
        }
        if (lower.contains("milive")) {
            return false;
        }
        if (lower.contains("shortvideo") || lower.contains("funmode")) {
            return isSweetModeEnabled("short_video");
        }

        // MIVI-only modes guarded by runtime vendor-lib check
        if (lower.contains("supermoon") || lower.contains("clonemode")
                || lower.contains("dollyzoom") || lower.contains("cinemaster")
                || lower.contains("ambilight") || lower.contains("timefreeze")
                || lower.contains("film") || lower.contains("street") || lower.contains("dream")) {
            return isMiviModeEnabled(annotationKey);
        }

        // Hardware-backed sweet/sweetin capabilities & multi-lens switcher
        if (lower.contains("supernight") || lower.contains("night")) {
            return isSweetModeEnabled("night");
        }
        if (lower.contains("ultrawide") || lower.contains("uwcamera")) {
            return isSweetModeEnabled("ultra_wide");
        }
        if (lower.contains("macro")) {
            return isSweetModeEnabled("macro");
        }
        if (lower.contains("opticalzoom") || lower.contains("multicamera") || lower.contains("auxsensor")
                || lower.contains("backdual")) {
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
        return miui.util.FeatureParser.getBoolean(annotationKey, defaultValue);
    }
}
