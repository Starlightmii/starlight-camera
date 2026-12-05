package miui.util;

import android.content.Context;
import com.starlight.camera.StarlightLogger;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * 3-Tier MIUI FeatureParser Compatibility Shim for Starlight Leica Camera v5.3 AOSP on ColorOS 17.
 *
 * Resolution cascade (guarantees full shooting modes even on Boot #1 before overlay arming):
 *   1. Mounted /system/etc/device_features/{OP595DL1,ossi,sweetin,sweet}.xml
 *   2. Mounted /product/etc/device_features/{OP595DL1,ossi,sweetin,sweet}.xml
 *   3. Bundled APK assets/device_features/{OP595DL1,ossi,sweetin,sweet}.xml (zero-mount fallback!)
 *   4. Hardware-safe built-in sweet/sweetin defaults (SAT zoom 0x9002 ALWAYS blocked)
 *
 * Credits: Starlight.
 */
public final class FeatureParser {
    public static final int TYPE_BOOLEAN = 1;
    public static final int TYPE_INTEGER = 2;
    public static final int TYPE_STRING = 3;
    public static final int TYPE_INTEGER_ARRAY = 4;
    public static final int TYPE_STRING_ARRAY = 5;
    public static final int TYPE_FLOAT = 6;

    private static final String[] CANDIDATE_XML_PATHS = {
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

    private static final String[] ASSET_XML_PATHS = {
            "device_features/sweetin.xml",
            "device_features/sweet.xml",
            "device_features/OP595DL1.xml",
            "device_features/ossi.xml"
    };

    private static final Map<String, Boolean> sBooleanMap = new HashMap<>();
    private static final Map<String, Integer> sIntMap = new HashMap<>();
    private static final Map<String, Float> sFloatMap = new HashMap<>();
    private static final Map<String, String> sStrMap = new HashMap<>();
    private static final Map<String, int[]> sIntArrMap = new HashMap<>();
    private static final Map<String, String[]> sStrArrMap = new HashMap<>();

    private static volatile Context sAppCtx;
    private static volatile boolean sLoaded = false;
    private static volatile String sLoadedSource = "defaults";

    private FeatureParser() {
    }

    /**
     * Supplies application Context so the 3-tier cascade can read bundled APK
     * assets/device_features/*.xml whenever /system/etc/device_features is not mounted.
     */
    public static void init(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        sAppCtx = app;
        synchronized (FeatureParser.class) {
            if (!sLoaded) {
                ensureLoaded();
            } else if ("defaults".equals(sLoadedSource)) {
                // Upgrade from defaults to bundled APK asset now that Context is available
                if (loadBundledAssetXml(app)) {
                    sBooleanMap.put("is_support_sat_zoom", Boolean.FALSE);
                    StarlightLogger.i("FEATURE_PARSER", "Upgraded FeatureParser source -> " + sLoadedSource);
                }
            }
        }
    }

    private static void ensureLoaded() {
        if (sLoaded) return;
        synchronized (FeatureParser.class) {
            if (sLoaded) return;
            seedSweetinDefaults();
            boolean loadedFromDisk = loadMountedXml();
            if (!loadedFromDisk && sAppCtx != null) {
                loadBundledAssetXml(sAppCtx);
            }
            // Hard safety invariant: NEVER allow SAT zoom (0x9002) on sweet/sweetin V14 HAL
            sBooleanMap.put("is_support_sat_zoom", Boolean.FALSE);
            sLoaded = true;
            StarlightLogger.i("FEATURE_PARSER", "Initialized miui.util.FeatureParser from " + sLoadedSource
                    + " (bools=" + sBooleanMap.size() + ", ints=" + sIntMap.size()
                    + ", strs=" + sStrMap.size() + ")");
        }
    }

    private static void seedSweetinDefaults() {
        // Platform & Leica v5.3 identification
        sBooleanMap.put("is_xiaomi_device", Boolean.TRUE);
        sBooleanMap.put("support_miui_camera", Boolean.TRUE);
        sBooleanMap.put("support_leica_camera", Boolean.TRUE);
        sBooleanMap.put("support_leica_watermark", Boolean.TRUE);
        sBooleanMap.put("support_leica_style", Boolean.TRUE);
        sBooleanMap.put("support_pro_color", Boolean.TRUE);
        sBooleanMap.put("support_camera_pro_color", Boolean.TRUE);
        sBooleanMap.put("support_audio_param_manager", Boolean.FALSE);
        sBooleanMap.put("support_android_flashlight", Boolean.TRUE);
        sBooleanMap.put("support_screen_optimize", Boolean.TRUE);
        sStrMap.put("vendor", "qcom");
        sStrMap.put("hardware", "qcom");

        // Core shooting modes
        sBooleanMap.put("support_camera_manual_function", Boolean.TRUE);
        sBooleanMap.put("support_camera_peaking_mf", Boolean.TRUE);
        sBooleanMap.put("support_camera_gradienter", Boolean.TRUE);
        sBooleanMap.put("support_camera_tilt_shift", Boolean.TRUE);
        sBooleanMap.put("support_camera_magic_mirror", Boolean.TRUE);
        sBooleanMap.put("support_camera_quick_snap", Boolean.TRUE);
        sBooleanMap.put("support_camera_groupshot", Boolean.TRUE);
        sBooleanMap.put("support_camera_torch_capture", Boolean.TRUE);
        sBooleanMap.put("support_camera_record_location", Boolean.TRUE);
        sBooleanMap.put("support_camera_burst_shoot", Boolean.TRUE);
        sBooleanMap.put("support_camera_square_mode", Boolean.TRUE);
        sBooleanMap.put("support_camera_night", Boolean.TRUE);
        sBooleanMap.put("support_super_night_in_capture_mode", Boolean.TRUE);
        sBooleanMap.put("support_camera_portrait", Boolean.TRUE);
        sBooleanMap.put("support_camera_panorama", Boolean.TRUE);
        sBooleanMap.put("support_camera_document_mode", Boolean.TRUE);
        sBooleanMap.put("support_document_mode2", Boolean.FALSE);
        sBooleanMap.put("support_camera_long_exposure", Boolean.TRUE);
        sBooleanMap.put("support_camera_super_moon", Boolean.TRUE);
        sBooleanMap.put("support_camera_clone", Boolean.TRUE);
        sBooleanMap.put("support_camera_dual_video", Boolean.TRUE);
        sBooleanMap.put("support_camera_vlog", Boolean.TRUE);
        sBooleanMap.put("support_camera_short_video", Boolean.TRUE);
        sBooleanMap.put("support_ultra_pixel_photography", Boolean.TRUE);
        sBooleanMap.put("support_super_resolution", Boolean.TRUE);
        sBooleanMap.put("support_front_bokeh", Boolean.TRUE);
        sBooleanMap.put("support_front_hht_enhance", Boolean.TRUE);
        sBooleanMap.put("support_hdr", Boolean.TRUE);
        sBooleanMap.put("support_hht", Boolean.TRUE);
        sBooleanMap.put("support_chroma_flash", Boolean.TRUE);
        sBooleanMap.put("support_object_track", Boolean.TRUE);
        sBooleanMap.put("camera_supported_asd", Boolean.TRUE);
        sBooleanMap.put("support_camera_ai_scene", Boolean.TRUE);
        sBooleanMap.put("support_ai_enhanced_video", Boolean.TRUE);
        sBooleanMap.put("support_mivi2", Boolean.FALSE);
        sBooleanMap.put("support_dynamic_feature", Boolean.FALSE);

        // Aux lenses & zoom (0=wide, 1=front, 2=depth, 3=macro, 7=UW, 8=logical bokeh)
        sBooleanMap.put("support_camera_ultra_wide", Boolean.TRUE);
        sBooleanMap.put("support_ultra_wide_in_video", Boolean.TRUE);
        sBooleanMap.put("support_camera_macro_mode", Boolean.TRUE);
        sBooleanMap.put("support_standalone_macro", Boolean.TRUE);
        sBooleanMap.put("support_macro_in_video", Boolean.TRUE);
        sBooleanMap.put("is_support_optical_zoom", Boolean.TRUE);
        sBooleanMap.put("is_support_sat_zoom", Boolean.FALSE);
        sBooleanMap.put("support_camera_aux_sensor", Boolean.TRUE);
        sIntMap.put("camera_aux_count", 6);
        sStrMap.put("rear_ultra_pixel_photography", "64MP:9248x6936;108MP:12000x9000");

        // Beauty, Portrait & Filters
        sBooleanMap.put("support_camera_skin_beauty", Boolean.TRUE);
        sBooleanMap.put("support_portrait_beauty", Boolean.TRUE);
        sBooleanMap.put("support_portrait_lighting", Boolean.TRUE);
        sBooleanMap.put("support_video_beauty", Boolean.TRUE);
        sBooleanMap.put("support_video_filter", Boolean.TRUE);
        sBooleanMap.put("support_video_bokeh", Boolean.TRUE);
        sBooleanMap.put("support_camera_shader_effect", Boolean.TRUE);
        sBooleanMap.put("support_camera_press_snapshot_mode", Boolean.TRUE);
        sBooleanMap.put("support_camera_boost_brightness", Boolean.TRUE);
        sBooleanMap.put("support_camera_dynamic_light_spot", Boolean.TRUE);

        // Video capabilities
        sBooleanMap.put("support_camera_4k_quality", Boolean.TRUE);
        sBooleanMap.put("support_camera_4k_60fps", Boolean.TRUE);
        sBooleanMap.put("support_camera_4k60", Boolean.TRUE);
        sBooleanMap.put("support_camera_video_60fps", Boolean.TRUE);
        sBooleanMap.put("support_camera_video_120fps", Boolean.TRUE);
        sBooleanMap.put("support_camera_video_240fps", Boolean.TRUE);
        sBooleanMap.put("support_camera_hfr", Boolean.TRUE);
        sBooleanMap.put("support_camera_slow_motion", Boolean.TRUE);
        sBooleanMap.put("support_camera_pro_video", Boolean.TRUE);
        sBooleanMap.put("support_camera_movie_solid", Boolean.TRUE);
        sBooleanMap.put("support_camera_audio_focus", Boolean.TRUE);
        sBooleanMap.put("support_camera_video_tag", Boolean.TRUE);
        sBooleanMap.put("support_camera_subtitle", Boolean.TRUE);

        // Tuning parameters
        sIntMap.put("camera_burst_shoot_count", 100);
        sIntMap.put("camera_exposure_compensation_steps_num", 12);
        sFloatMap.put("camera_exposure_compensation_step", 0.333333f);
        sIntMap.put("support_camera_video_max_fps", 240);
        sIntMap.put("support_slow_motion_max_fps", 240);
        sStrMap.put("supported_video_qualities",
                "720p30,720p60,720p120,720p240,1080p30,1080p60,1080p120,4k30,4k60");
    }

    private static boolean loadMountedXml() {
        for (String path : CANDIDATE_XML_PATHS) {
            File f = new File(path);
            if (!f.isFile() || !f.canRead() || f.length() < 64L) {
                continue;
            }
            try (InputStream is = new FileInputStream(f)) {
                if (parseXmlStream(is, path)) {
                    sLoadedSource = path;
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static boolean loadBundledAssetXml(Context ctx) {
        if (ctx == null || ctx.getAssets() == null) return false;
        for (String assetPath : ASSET_XML_PATHS) {
            try (InputStream is = ctx.getAssets().open(assetPath)) {
                if (parseXmlStream(is, "asset://" + assetPath)) {
                    sLoadedSource = "asset://" + assetPath;
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static boolean parseXmlStream(InputStream is, String label) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(false);
            Document doc = factory.newDocumentBuilder().parse(is);
            Element root = doc.getDocumentElement();
            if (root == null) return false;

            NodeList children = root.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                Node node = children.item(i);
                if (node.getNodeType() != Node.ELEMENT_NODE) continue;
                Element el = (Element) node;
                String tag = el.getTagName();
                String name = el.getAttribute("name");
                if (name == null || name.isEmpty()) continue;

                if ("bool".equals(tag)) {
                    String txt = el.getTextContent();
                    if (txt != null) {
                        sBooleanMap.put(name, Boolean.parseBoolean(txt.trim()));
                    }
                } else if ("integer".equals(tag)) {
                    String txt = el.getTextContent();
                    if (txt != null) {
                        try {
                            sIntMap.put(name, Integer.parseInt(txt.trim()));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                } else if ("float".equals(tag)) {
                    String txt = el.getTextContent();
                    if (txt != null) {
                        try {
                            sFloatMap.put(name, Float.parseFloat(txt.trim()));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                } else if ("string".equals(tag)) {
                    String txt = el.getTextContent();
                    if (txt != null) {
                        sStrMap.put(name, txt.trim());
                    }
                } else if ("integer-array".equals(tag)) {
                    NodeList items = el.getElementsByTagName("item");
                    List<Integer> vals = new ArrayList<>();
                    for (int j = 0; j < items.getLength(); j++) {
                        try {
                            vals.add(Integer.parseInt(items.item(j).getTextContent().trim()));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    int[] arr = new int[vals.size()];
                    for (int j = 0; j < vals.size(); j++) arr[j] = vals.get(j);
                    sIntArrMap.put(name, arr);
                } else if ("string-array".equals(tag)) {
                    NodeList items = el.getElementsByTagName("item");
                    String[] arr = new String[items.getLength()];
                    for (int j = 0; j < items.getLength(); j++) {
                        arr[j] = items.item(j).getTextContent().trim();
                    }
                    sStrArrMap.put(name, arr);
                }
            }
            return true;
        } catch (Throwable t) {
            StarlightLogger.w("FEATURE_PARSER", "Failed parsing " + label + ": " + t.getMessage());
            return false;
        }
    }

    public static String getLoadedSource() {
        ensureLoaded();
        return sLoadedSource;
    }

    public static boolean hasFeature(String name, int type) {
        ensureLoaded();
        if (name == null) return false;
        switch (type) {
            case TYPE_BOOLEAN:
                return sBooleanMap.containsKey(name);
            case TYPE_INTEGER:
                return sIntMap.containsKey(name);
            case TYPE_STRING:
                return sStrMap.containsKey(name);
            case TYPE_INTEGER_ARRAY:
                return sIntArrMap.containsKey(name);
            case TYPE_STRING_ARRAY:
                return sStrArrMap.containsKey(name);
            case TYPE_FLOAT:
                return sFloatMap.containsKey(name);
            default:
                return sBooleanMap.containsKey(name)
                        || sIntMap.containsKey(name)
                        || sStrMap.containsKey(name)
                        || sFloatMap.containsKey(name);
        }
    }

    public static boolean getBoolean(String name, boolean defaultValue) {
        ensureLoaded();
        if (name == null) return defaultValue;
        Boolean val = sBooleanMap.get(name);
        return val != null ? val.booleanValue() : defaultValue;
    }

    public static int getInteger(String name, int defaultValue) {
        ensureLoaded();
        if (name == null) return defaultValue;
        Integer val = sIntMap.get(name);
        return val != null ? val.intValue() : defaultValue;
    }

    public static Float getFloat(String name, float defaultValue) {
        ensureLoaded();
        if (name == null) return Float.valueOf(defaultValue);
        Float val = sFloatMap.get(name);
        return val != null ? val : Float.valueOf(defaultValue);
    }

    public static String getString(String name) {
        ensureLoaded();
        if (name == null) return null;
        return sStrMap.get(name);
    }

    public static int[] getIntArray(String name) {
        ensureLoaded();
        if (name == null) return null;
        return sIntArrMap.get(name);
    }

    public static String[] getStringArray(String name) {
        ensureLoaded();
        if (name == null) return null;
        return sStrArrMap.get(name);
    }
}
