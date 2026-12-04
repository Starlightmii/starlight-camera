#!/usr/bin/env python3
"""
Host-side JVM Unit Test Runner for Starlight Leica Camera v6.4 HyperOS shims.

Compiles the real Java sources under leica-6.4-port/files/src/ against android.jar,
layers lightweight JVM test stubs ahead of android.jar on the runtime classpath, and
executes comprehensive unit tests covering:
  - miui.util.FeatureParser (real sweet_features.xml parsing & mode flags)
  - StarlightFeatureCompat (mode gates, SAT/MIVI2/MiLive guards, role-ID remapping,
    VendorTagHelper fallbacks, Documents MediaEditor bypass, Vlog offline bypass)
  - StarlightHalGuard (SAT 0x9002 blocking, Night/UltraHD/SlowMo/ShortVideo/Vlog op-mode
    sanitization, FPS selection, bitrate & FPS negotiation, CamcorderProfile bridge,
    and Android 17 ConstrainedHighSpeed setRepeatingRequestSafe -> setRepeatingBurst)

Credits: Starlight.
"""

import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC_DIR = ROOT / "files" / "src"
SWEET_XML = ROOT / "files" / "device_features" / "sweet_features.xml"


def find_android_jar() -> Path:
    sdk_candidates = [
        os.environ.get("ANDROID_SDK_ROOT"),
        os.environ.get("ANDROID_HOME"),
        "/opt/android-sdk",
        "/usr/local/lib/android/sdk",
        str(Path.home() / "Android" / "Sdk"),
    ]
    for base in sdk_candidates:
        if not base:
            continue
        platforms = Path(base) / "platforms"
        if platforms.is_dir():
            jars = sorted(platforms.glob("android-*/android.jar"), reverse=True)
            if jars:
                return jars[0]
    raise FileNotFoundError("Could not locate android.jar under ANDROID_SDK_ROOT/ANDROID_HOME")


STUB_FILES = {
    "android/util/Log.java": """package android.util;
public final class Log {
    public static int i(String tag, String msg) { return 0; }
    public static int w(String tag, String msg) { return 0; }
    public static int w(String tag, String msg, Throwable t) { return 0; }
    public static int e(String tag, String msg) { return 0; }
    public static int e(String tag, String msg, Throwable t) { return 0; }
    public static int d(String tag, String msg) { return 0; }
}
""",
    "android/os/Build.java": """package android.os;
public class Build {
    public static String DEVICE = "OP595DL1";
    public static String PRODUCT = "OP595DL1";
    public static String MODEL = "Redmi Note 10 Pro";
    public static class VERSION {
        public static int SDK_INT = 37;
    }
}
""",
    "android/util/Range.java": """package android.util;
public final class Range<T extends Comparable<? super T>> {
    private final T lower;
    private final T upper;
    public Range(T lower, T upper) { this.lower = lower; this.upper = upper; }
    public T getLower() { return lower; }
    public T getUpper() { return upper; }
    @Override public String toString() { return "[" + lower + ", " + upper + "]"; }
}
""",
    "android/util/Size.java": """package android.util;
public final class Size {
    private final int w, h;
    public Size(int w, int h) { this.w = w; this.h = h; }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
}
""",
    "android/os/Handler.java": """package android.os;
public class Handler {
    public Handler() {}
    public Handler(Looper l) {}
    public boolean post(Runnable r) { if (r != null) r.run(); return true; }
    public boolean postDelayed(Runnable r, long delay) { return true; }
    public void removeCallbacks(Runnable r) {}
}
""",
    "android/os/Looper.java": """package android.os;
public final class Looper {
    private static final Looper MAIN = new Looper();
    public static Looper getMainLooper() { return MAIN; }
}
""",
    "android/media/CamcorderProfile.java": """package android.media;
public class CamcorderProfile {
    public static boolean hasProfile(int cameraId, int quality) { return false; }
}
""",
    "android/hardware/camera2/params/SessionConfiguration.java": """package android.hardware.camera2.params;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CaptureRequest;
import java.util.List;
import java.util.concurrent.Executor;
public final class SessionConfiguration {
    public static final int SESSION_REGULAR = 0;
    public static final int SESSION_HIGH_SPEED = 1;
    private final int type;
    private final List<OutputConfiguration> outputs;
    private final Executor executor;
    private final CameraCaptureSession.StateCallback cb;
    private CaptureRequest params;
    public SessionConfiguration(int type, List<OutputConfiguration> outputs, Executor executor, CameraCaptureSession.StateCallback cb) {
        this.type = type; this.outputs = outputs; this.executor = executor; this.cb = cb;
    }
    public int getSessionType() { return type; }
    public List<OutputConfiguration> getOutputConfigurations() { return outputs; }
    public Executor getExecutor() { return executor; }
    public CameraCaptureSession.StateCallback getStateCallback() { return cb; }
    public InputConfiguration getInputConfiguration() { return null; }
    public void setInputConfiguration(InputConfiguration in) {}
    public CaptureRequest getSessionParameters() { return params; }
    public void setSessionParameters(CaptureRequest p) { this.params = p; }
}
""",
    "android/hardware/camera2/CameraCharacteristics.java": """package android.hardware.camera2;
import java.util.Collections;
import java.util.List;
public class CameraCharacteristics {
    public static final class NativeKey<T> {
        private final String mName;
        private final Class<T> mType;
        public NativeKey(String name, Class<T> type) { this.mName = name; this.mType = type; }
        public String getName() { return mName; }
        public Class<T> getType() { return mType; }
    }
    public static final class Key<T> {
        private final String name;
        private final NativeKey<T> mKey;
        private final boolean blockReflection;
        public Key(String name, Class<T> type) {
            this(name, type, false);
        }
        public Key(String name, Class<T> type, boolean blockReflection) {
            this.name = name;
            this.mKey = blockReflection ? null : new NativeKey<>(name, type);
            this.blockReflection = blockReflection;
        }
        public String getName() { return name; }
        public NativeKey<T> getNativeKey() {
            if (blockReflection) throw new SecurityException("Blocked on Android 17");
            return mKey;
        }
    }
    public static final Key<Object> CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES = new Key<>("ae_fps", Object.class);
    public static final Key<Object> SCALER_STREAM_CONFIGURATION_MAP = new Key<>("stream_map", Object.class);
    public static final Key<Integer> LENS_FACING = new Key<>("lens_facing", Integer.class);
    public static final Key<float[]> LENS_INFO_AVAILABLE_FOCAL_LENGTHS = new Key<>("focal_lengths", float[].class);
    public static final Key<float[]> LENS_INFO_AVAILABLE_APERTURES = new Key<>("apertures", float[].class);
    public static final Key<Object> CONTROL_ZOOM_RATIO_RANGE = new Key<>("zoom_range", Object.class);
    public <T> T get(Key<T> key) { return null; }
    public List<Key<?>> getKeys() { return Collections.emptyList(); }
    public List<CaptureRequest.Key<?>> getAvailableCaptureRequestKeys() { return Collections.emptyList(); }
    public List<CaptureResult.Key<?>> getAvailableCaptureResultKeys() { return Collections.emptyList(); }
}
""",
    "android/hardware/camera2/CaptureResult.java": """package android.hardware.camera2;
public class CaptureResult {
    public static final class Key<T> {
        private final String name;
        public Key(String name, Class<T> type) { this.name = name; }
        public String getName() { return name; }
    }
}
""",
    "android/view/Surface.java": """package android.view;
public class Surface {
    private final String desc;
    public Surface() { this("Surface(name=PreviewSurface)"); }
    public Surface(String desc) { this.desc = desc; }
    public boolean isValid() { return true; }
    @Override public String toString() { return desc; }
}
""",
    "android/hardware/camera2/params/OutputConfiguration.java": """package android.hardware.camera2.params;
import android.view.Surface;
public final class OutputConfiguration {
    private final Surface surface;
    public OutputConfiguration(Surface surface) { this.surface = surface; }
    public Surface getSurface() { return surface; }
}
""",
    "android/hardware/camera2/CaptureRequest.java": """package android.hardware.camera2;
import android.util.Range;
public class CaptureRequest {
    public static final class Key<T> {
        private final String name;
        public Key(String name, Class<T> type) { this.name = name; }
        public String getName() { return name; }
    }
    public static final Key<Range<Integer>> CONTROL_AE_TARGET_FPS_RANGE = new Key<>("android.control.aeTargetFpsRange", (Class) Range.class);
    public static final Key<Byte> JPEG_QUALITY = new Key<>("android.jpeg.quality", Byte.class);
    public static final Key<Integer> CONTROL_AF_MODE = new Key<>("android.control.afMode", Integer.class);
    public static class Builder {
        public <T> void set(Key<T> key, T value) {}
    }
    private Range<Integer> fps;
    public CaptureRequest() {}
    public CaptureRequest(Range<Integer> fps) { this.fps = fps; }
    @SuppressWarnings("unchecked")
    public <T> T get(Key<T> key) {
        if (key == CONTROL_AE_TARGET_FPS_RANGE) return (T) fps;
        return null;
    }
}
""",
    "android/hardware/camera2/CameraCaptureSession.java": """package android.hardware.camera2;
import android.os.Handler;
import java.util.List;
public abstract class CameraCaptureSession {
    public static abstract class StateCallback {}
    public static abstract class CaptureCallback {}
    public int setRepeatingRequest(CaptureRequest req, CaptureCallback cb, Handler h) throws CameraAccessException { return 1; }
    public int setRepeatingBurst(List<CaptureRequest> reqs, CaptureCallback cb, Handler h) throws CameraAccessException { return 2; }
}
""",
    "android/hardware/camera2/CameraConstrainedHighSpeedCaptureSession.java": """package android.hardware.camera2;
import java.util.Collections;
import java.util.List;
public abstract class CameraConstrainedHighSpeedCaptureSession extends CameraCaptureSession {
    public List<CaptureRequest> createHighSpeedRequestList(CaptureRequest req) throws CameraAccessException {
        return Collections.singletonList(req);
    }
}
""",
    "android/hardware/camera2/CameraAccessException.java": """package android.hardware.camera2;
public class CameraAccessException extends Exception {
    public CameraAccessException(int problem, String msg) { super(msg); }
}
""",
    "android/graphics/drawable/Drawable.java": """package android.graphics.drawable;
public abstract class Drawable {
}
""",
    "android/graphics/drawable/ColorDrawable.java": """package android.graphics.drawable;
public class ColorDrawable extends Drawable {
    private final int color;
    public ColorDrawable(int color) { this.color = color; }
    public int getColor() { return color; }
}
""",
}

TEST_HARNESS_JAVA = """package com.starlight.camera;

import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.os.Handler;
import android.util.Range;
import android.view.Surface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

public class StarlightLeica64UnitTest {
    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond) {
        if (cond) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.err.println("  [FAIL] " + name);
        }
    }

    private static final class MockHighSpeedSession extends CameraConstrainedHighSpeedCaptureSession {
        boolean burstCalled = false;
        int burstSize = 0;
        @Override
        public int setRepeatingRequest(CaptureRequest req, CaptureCallback cb, Handler h) {
            throw new UnsupportedOperationException("Android 17 forbids setRepeatingRequest on HighSpeedSession!");
        }
        @Override
        public int setRepeatingBurst(List<CaptureRequest> reqs, CaptureCallback cb, Handler h) {
            burstCalled = true;
            burstSize = reqs == null ? 0 : reqs.size();
            return 42;
        }
        @Override
        public List<CaptureRequest> createHighSpeedRequestList(CaptureRequest req) {
            return Arrays.asList(req, req, req, req);
        }
    }

    private static final class MockRegularSession extends CameraCaptureSession {
        boolean singleCalled = false;
        @Override
        public int setRepeatingRequest(CaptureRequest req, CaptureCallback cb, Handler h) {
            singleCalled = true;
            return 7;
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Starlight Leica v6.4 Host-Side Java Unit Tests ===");

        // 1. miui.util.FeatureParser seeded sweet/sweetin defaults & safety invariants
        check("FeatureParser identifies Xiaomi device", miui.util.FeatureParser.getBoolean("is_xiaomi_device", false));
        check("FeatureParser enables 4K60", miui.util.FeatureParser.getBoolean("support_camera_4k60", false));
        check("FeatureParser enables 1080p120", miui.util.FeatureParser.getBoolean("support_camera_video_120fps", false));
        check("FeatureParser enables 720p240", miui.util.FeatureParser.getBoolean("support_camera_video_240fps", false));
        check("FeatureParser enables AI Scene", miui.util.FeatureParser.getBoolean("support_camera_ai_scene", false));
        check("FeatureParser enables Portrait Beauty", miui.util.FeatureParser.getBoolean("support_portrait_beauty", false));
        check("FeatureParser enables Document mode", miui.util.FeatureParser.getBoolean("support_camera_document_mode", false));
        check("FeatureParser blocks Document mode 2 (MediaEditor)", !miui.util.FeatureParser.getBoolean("support_document_mode2", true));
        check("FeatureParser blocks SAT zoom (0x9002)", !miui.util.FeatureParser.getBoolean("is_support_sat_zoom", true));
        check("FeatureParser blocks MIVI2 hang", !miui.util.FeatureParser.getBoolean("support_mivi2", true));
        check("FeatureParser enables Vlog offline", miui.util.FeatureParser.getBoolean("support_camera_vlog", false));
        check("FeatureParser enables Ultra Wide & Macro",
                miui.util.FeatureParser.getBoolean("support_camera_ultra_wide", false)
                        && miui.util.FeatureParser.getBoolean("support_camera_macro_mode", false));

        // 2. StarlightFeatureCompat mode gates & safety invariants
        check("Mode gate blocks SAT", !StarlightFeatureCompat.isSweetModeEnabled("sat_zoom"));
        check("Mode gate blocks document_mode2", !StarlightFeatureCompat.isSweetModeEnabled("document_mode2"));
        check("Mode gate blocks dynamic_feature", !StarlightFeatureCompat.isSweetModeEnabled("dynamic_feature"));
        check("Mode gate enables night", StarlightFeatureCompat.isSweetModeEnabled("night"));
        check("Mode gate enables ultra_pixel", StarlightFeatureCompat.isSweetModeEnabled("ultra_pixel"));
        check("Mode gate enables slow_motion", StarlightFeatureCompat.isSweetModeEnabled("slow_motion"));
        check("Mode gate enables video_4k60", StarlightFeatureCompat.isSweetModeEnabled("video_4k60"));
        check("Mode gate enables video_120fps", StarlightFeatureCompat.isSweetModeEnabled("video_120fps"));
        check("Mode gate enables video_240fps", StarlightFeatureCompat.isSweetModeEnabled("video_240fps"));
        check("Mode gate enables ai_scene", StarlightFeatureCompat.isSweetModeEnabled("ai_scene"));
        check("Mode gate enables portrait_beauty", StarlightFeatureCompat.isSweetModeEnabled("portrait_beauty"));
        check("Mode gate enables document", StarlightFeatureCompat.isSweetModeEnabled("document"));
        check("Mode gate enables vlog", StarlightFeatureCompat.isSweetModeEnabled("vlog"));
        check("Mode gate enables short_video", StarlightFeatureCompat.isSweetModeEnabled("short_video"));
        check("Mode gate blocks mi_live duplicate", !StarlightFeatureCompat.isSweetModeEnabled("mi_live"));
        check("Annotation blocks supportSat", !StarlightFeatureCompat.isFeatureAnnotationEnabled("supportSatZoom", true));
        check("Annotation blocks docMode2", !StarlightFeatureCompat.isFeatureAnnotationEnabled("isSupportDocumentMode2", true));
        check("Annotation blocks needDownload", !StarlightFeatureCompat.isFeatureAnnotationEnabled("isNeedDownload", true));
        check("Annotation enables 4k60", StarlightFeatureCompat.isFeatureAnnotationEnabled("isSupport4k60", false));
        check("Annotation enables portraitBeauty", StarlightFeatureCompat.isFeatureAnnotationEnabled("isSupportPortraitBeauty", false));

        // 3. Verified 6-camera ColorOS 17 topology (0,1,2,3,7,8) & role-ID remapping
        check("FeatureParser camera_aux_count == 6", miui.util.FeatureParser.getInteger("camera_aux_count", 0) == 6);
        check("Camera count == 6", StarlightFeatureCompat.getCameraTotalNum() == 6);
        check("Role ID 20 -> 0", "0".equals(StarlightFeatureCompat.mapCameraIdForColorOs("20")));
        check("Role ID 60 -> 0", "0".equals(StarlightFeatureCompat.mapCameraIdForColorOs("60")));
        check("Role ID 40 -> 1", "1".equals(StarlightFeatureCompat.mapCameraIdForColorOs("40")));
        check("Role ID 21 -> UW public ID 7", "7".equals(StarlightFeatureCompat.mapCameraIdForColorOs("21")));
        check("Role ID 24 -> Macro public ID 3", "3".equals(StarlightFeatureCompat.mapCameraIdForColorOs("24")));
        check("resolveUltraWideCameraId(-1) == 7", StarlightFeatureCompat.resolveUltraWideCameraId(-1) == 7);
        check("resolveStandaloneMacroCameraId(-1) == 3", StarlightFeatureCompat.resolveStandaloneMacroCameraId(-1) == 3);
        check("resolveMainBackCameraId(-1) == 0", StarlightFeatureCompat.resolveMainBackCameraId(-1) == 0);

        // 4. Docs / Vlog / Type-Safe VendorTag bridges & r12 CameraSetup ClassCastException regression suite
        check("MediaEditor available bypass", StarlightFeatureCompat.isMediaEditorAvailable());
        check("Vlog dynamic feature installed bypass", StarlightFeatureCompat.isDynamicFeatureInstalled("com.xiaomi.camera.vlog"));
        check("Skip dynamic feature download", StarlightFeatureCompat.shouldSkipDynamicFeatureDownload());

        CameraCharacteristics mockCc = new CameraCharacteristics();
        CameraCharacteristics.Key<Byte> aiKey = new CameraCharacteristics.Key<>("xiaomi.ai.asd.available", Byte.class);
        Object aiFallback = StarlightFeatureCompat.getVendorTagSafe(mockCc, aiKey);
        check("VendorTagSafe supplies Byte AI fallback", aiFallback instanceof Byte && ((Byte) aiFallback).byteValue() == 1);
        CameraCharacteristics.Key<Boolean> uwBoolKey = new CameraCharacteristics.Key<>("com.xiaomi.camera.ultraWide.supported", Boolean.class);
        Object uwFallback = StarlightFeatureCompat.getVendorTagSafe(mockCc, uwBoolKey);
        check("VendorTagSafe coerces UW fallback to Boolean", uwFallback instanceof Boolean && ((Boolean) uwFallback).booleanValue());

        // Exact r12 crash regression: h0.k.I queries ASD / aperture modes as byte[] (MUST NEVER return int[]!)
        CameraCharacteristics.Key<byte[]> asdByteArrKey = new CameraCharacteristics.Key<>("xiaomi.ai.asd.availableSceneMode", byte[].class);
        byte[] asdBytes = (byte[]) StarlightFeatureCompat.getVendorTagSafe(mockCc, asdByteArrKey);
        check("ASD scene modes Key<byte[]> returns byte[] (no int[]->byte[] crash)",
                asdBytes != null && asdBytes.length >= 10 && asdBytes[0] == 1);

        CameraCharacteristics.Key<int[]> asdIntArrKey = new CameraCharacteristics.Key<>("xiaomi.ai.asd.availableSceneMode", int[].class);
        int[] asdInts = (int[]) StarlightFeatureCompat.getVendorTagSafe(mockCc, asdIntArrKey);
        check("ASD scene modes Key<int[]> returns int[]",
                asdInts != null && asdInts.length >= 10 && asdInts[0] == 1);

        CameraCharacteristics.Key<byte[]> apByteArrKey = new CameraCharacteristics.Key<>("com.xiaomi.lens.info.availableApertureModes", byte[].class);
        byte[] apBytes = (byte[]) StarlightFeatureCompat.getVendorTagSafe(mockCc, apByteArrKey);
        check("ApertureModes Key<byte[]> returns byte[]", apBytes != null && apBytes.length == 1 && apBytes[0] == 0);

        CameraCharacteristics.Key<float[]> apFloatKey = new CameraCharacteristics.Key<>("com.xiaomi.lens.info.availableApertures", float[].class);
        float[] apFloats = (float[]) StarlightFeatureCompat.getVendorTagSafe(mockCc, apFloatKey);
        check("AvailableApertures Key<float[]> returns float[]", apFloats != null && apFloats.length >= 1 && apFloats[0] > 1.0f);

        // Fail-closed safety when Android 17 blocks reflection on Key OR key type is Object/unknown
        CameraCharacteristics.Key<Object> opaqueKey = new CameraCharacteristics.Key<>("xiaomi.ai.asd.availableSceneMode", Object.class, true);
        check("Opaque/blocked Key fails closed to null on generic getVendorTagSafe",
                StarlightFeatureCompat.getVendorTagSafe(mockCc, opaqueKey) == null);
        // Layer 1 static smali check-cast bridge STILL succeeds safely even when reflection is blocked!
        byte[] layer1Bytes = (byte[]) StarlightFeatureCompat.getVendorTagAsByteArray(mockCc, opaqueKey);
        check("Layer 1 getVendorTagAsByteArray succeeds even when reflection is blocked",
                layer1Bytes != null && layer1Bytes.length >= 10);

        // Real HAL wire-format mismatch protection: V14 HAL returns int[] where HyperOS 6.4 expects byte[]
        CameraCharacteristics mismatchedHalCc = new CameraCharacteristics() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T get(Key<T> key) {
                if (key != null && "com.xiaomi.lens.info.availableApertureModes".equals(key.getName())) {
                    return (T) (Object) new int[]{0, 1, 2};
                }
                return null;
            }
        };
        byte[] coercedHal = (byte[]) StarlightFeatureCompat.getVendorTagAsByteArray(mismatchedHalCc, apByteArrKey);
        check("Mismatched HAL int[] coerced cleanly to byte[] by getVendorTagAsByteArray",
                coercedHal != null && coercedHal.length == 3 && coercedHal[2] == 2
                        && StarlightFeatureCompat.getVendorTagTypeCoercions() >= 1);

        // Xiaomi VendorTag wrapper introspection via getVendorTagFallback
        Object mockVendorTag = new Object() {
            @SuppressWarnings("unused")
            public String getName() { return "com.xiaomi.camera.supportedfeatures.beauty"; }
            @SuppressWarnings("unused")
            public Class<?> getType() { return Integer.class; }
        };
        Object vtInt = StarlightFeatureCompat.getVendorTagFallback(mockCc, mockVendorTag, null);
        check("Xiaomi VendorTag wrapper introspects Integer type cleanly",
                vtInt instanceof Integer && ((Integer) vtInt).intValue() == 1);

        Object throwingHashTag = new Object() {
            @Override
            public int hashCode() { throw new RuntimeException("bad hashCode"); }
            @SuppressWarnings("unused")
            public String getName() { return "com.xiaomi.camera.supportedfeatures.superNight"; }
            @SuppressWarnings("unused")
            public Class<?> getType() { return Boolean.class; }
        };
        Object vtSafe = StarlightFeatureCompat.getVendorTagFallback(mockCc, throwingHashTag, null);
        check("VendorTag with throwing hashCode() never crashes and resolves Boolean cleanly",
                vtSafe instanceof Boolean && ((Boolean) vtSafe).booleanValue());

        // CameraSetup audit: CaptureResult.Key enumeration & non-Integer Range<Float> safety
        CameraCharacteristics keyListCc = new CameraCharacteristics() {
            @Override
            public List<CaptureResult.Key<?>> getAvailableCaptureResultKeys() {
                return Arrays.<CaptureResult.Key<?>>asList(new CaptureResult.Key<>("xiaomi.asd.result", byte[].class));
            }
        };
        ArrayList<?> resKeys = StarlightHalGuard.getAllVendorKeysSafeArrayList(keyListCc, CaptureResult.Key.class);
        check("getAllVendorKeysSafeArrayList supports CaptureResult.Key with type filtering",
                resKeys != null && resKeys.size() == 1 && resKeys.get(0) instanceof CaptureResult.Key);

        Range<Float> floatZoomRange = new Range<>(0.6f, 10.0f);
        check("adjustFpsRangeObj leaves Range<Float> untouched without ClassCastException",
                StarlightHalGuard.adjustFpsRangeObj(floatZoomRange) == floatZoomRange);

        check("Telemetry tracks Docs/Vlog/VendorTag hits",
                StarlightFeatureCompat.getDocsBypassHits() >= 1
                        && StarlightFeatureCompat.getVlogBypassHits() >= 2
                        && StarlightFeatureCompat.getVendorTagFallbackHits() >= 4);

        // 5. StarlightHalGuard op-mode sanitization, 108MP CaptureRequest key guard & High-Speed surface selector
        check("SAT 0x9002 blocked -> 0x9005", StarlightHalGuard.sanitizeOpMode(163, 0x9002, 2) == 0x9005);
        check("SAT blocked counter incremented", StarlightHalGuard.getSatBlockedCount() >= 1);
        check("Night (173) MIVI op-mode -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(173, 0x8009, 2) == SessionConfiguration.SESSION_REGULAR);
        check("Ultra HD (175) vendor op-mode -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(175, 0x8011, 2) == SessionConfiguration.SESSION_REGULAR);
        check("Video (162) vendor op-mode -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(162, 0x8004, 2) == SessionConfiguration.SESSION_REGULAR);
        check("Short Video (161) vendor op-mode -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(161, 0x8008, 2) == SessionConfiguration.SESSION_REGULAR);
        check("Vlog (179) vendor op-mode -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(179, 0x800c, 2) == SessionConfiguration.SESSION_REGULAR);
        check("Document (186) vendor op-mode -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(186, 0x800f, 2) == SessionConfiguration.SESSION_REGULAR);
        check("Slow Motion (172) 2 outputs -> SESSION_HIGH_SPEED", StarlightHalGuard.sanitizeOpMode(172, 0x8004, 2) == SessionConfiguration.SESSION_HIGH_SPEED);
        check("Slow Motion (172) 1 output -> SESSION_REGULAR", StarlightHalGuard.sanitizeOpMode(172, 0x8004, 1) == SessionConfiguration.SESSION_REGULAR);

        final List<String> appliedKeys = new ArrayList<>();
        CaptureRequest.Builder camx108Builder = new CaptureRequest.Builder() {
            @Override
            public <T> void set(CaptureRequest.Key<T> key, T value) {
                if (key == CaptureRequest.JPEG_QUALITY) {
                    throw new UnsupportedOperationException("Expected native type 1, but got 0");
                }
                appliedKeys.add(key.getName());
            }
        };
        StarlightGlass.onModeChanged(null, 175); // MODE_HIGH_RES (108MP / 64MP)
        StarlightHalGuard.setCaptureRequestKeySafe(camx108Builder, CaptureRequest.JPEG_QUALITY, (byte) 95);
        StarlightHalGuard.setCaptureRequestKeySafe(camx108Builder, CaptureRequest.CONTROL_AF_MODE, 4);
        check("108MP guard strips JPEG_QUALITY & CONTROL_AF_MODE in MODE_HIGH_RES",
                appliedKeys.isEmpty() && StarlightHalGuard.getHiResKeyGuardCount() >= 2);
        StarlightGlass.onModeChanged(null, 163); // MODE_CAPTURE
        StarlightHalGuard.setCaptureRequestKeySafe(camx108Builder, CaptureRequest.CONTROL_AF_MODE, 4);
        StarlightHalGuard.setCaptureRequestKeySafe(camx108Builder, CaptureRequest.JPEG_QUALITY, (byte) 95); // throws -> caught!
        check("CaptureRequest key guard passes normal keys in Photo & catches CamX exception",
                appliedKeys.contains("android.control.afMode") && StarlightHalGuard.getHiResKeyGuardCount() >= 3);

        List<OutputConfiguration> threeOutputs = Arrays.asList(
                new OutputConfiguration(new Surface("Surface(name=SurfaceView - Preview)")),
                new OutputConfiguration(new Surface("Surface(name=ImageReader-4000x3000f100)")),
                new OutputConfiguration(new Surface("Surface(name=MediaRecorder-CodecInput)"))
        );
        List<OutputConfiguration> hsPicked = StarlightHalGuard.selectHighSpeedOutputs(threeOutputs);
        check("selectHighSpeedOutputs keeps Preview + MediaRecorder and skips ImageReader",
                hsPicked.size() == 2
                        && hsPicked.get(0).getSurface().toString().contains("Preview")
                        && hsPicked.get(1).getSurface().toString().contains("MediaRecorder"));

        // 6. Video FPS selection, CamcorderProfile bridge & Android 17 High-Speed setRepeatingRequestSafe
        StarlightGlass.onModeChanged(null, 162);
        StarlightHalGuard.onVideoFpsSelected("6,120");
        check("Parsed 6,120 -> selected FPS=120", StarlightHalGuard.getSelectedVideoFps() == 120);
        StarlightHalGuard.onVideoFpsSelected("8,60");
        check("Parsed 8,60 -> selected FPS=60", StarlightHalGuard.getSelectedVideoFps() == 60);
        check("adjustRecorderFps boosts 30 -> 60", StarlightHalGuard.adjustRecorderFps(30) == 60);
        check("adjustRecorderBitrate boosts 20M -> >=55M", StarlightHalGuard.adjustRecorderBitrate(20_000_000) >= 55_000_000);
        check("hasCamcorderProfileSafe(0, 8=4K) true", StarlightHalGuard.hasCamcorderProfileSafe(0, 8));
        check("hasCamcorderProfileSafe(0, 2005=4K60) true", StarlightHalGuard.hasCamcorderProfileSafe(0, 2005));
        check("hasCamcorderProfileSafe(0, 2004=1080pHFR) true", StarlightHalGuard.hasCamcorderProfileSafe(0, 2004));
        check("hasCamcorderProfileSafe(0, 2003=720pHFR) true", StarlightHalGuard.hasCamcorderProfileSafe(0, 2003));
        check("resolveVideoEis disables EIS for 1x Wide FOV by default", !StarlightHalGuard.resolveVideoEis(true));
        StarlightHalGuard.setShootSteadyActive(true);
        check("resolveVideoEis preserves ShootSteady EIS", StarlightHalGuard.resolveVideoEis(true));
        StarlightHalGuard.setShootSteadyActive(false);

        MockHighSpeedSession hsSession = new MockHighSpeedSession();
        CaptureRequest hsReq = new CaptureRequest(new Range<>(120, 120));
        int hsRet = StarlightHalGuard.setRepeatingRequestSafe(hsSession, hsReq, null, null);
        check("setRepeatingRequestSafe converts HighSpeedSession -> setRepeatingBurst", hsSession.burstCalled && hsSession.burstSize == 4 && hsRet == 42);

        MockRegularSession regSession = new MockRegularSession();
        int regRet = StarlightHalGuard.setRepeatingRequestSafe(regSession, hsReq, null, null);
        check("setRepeatingRequestSafe keeps RegularSession -> setRepeatingRequest", regSession.singleCalled && regRet == 7);

        // 7. StarlightSR: Lanczos-3 math symmetry, DC unity gain, aspect cap & TIFF IFD0 0x0112 orientation
        check("Lanczos-3(0) == 1.0", Math.abs(StarlightSR.lanczos3(0.0) - 1.0) < 1e-9);
        check("Lanczos-3 symmetric f(x)==f(-x)", Math.abs(StarlightSR.lanczos3(1.35) - StarlightSR.lanczos3(-1.35)) < 1e-12);
        check("Lanczos-3 zero outside (-3,3)", StarlightSR.lanczos3(3.0) == 0.0 && StarlightSR.lanczos3(-3.5) == 0.0);
        int[] flatRow = new int[16];
        Arrays.fill(flatRow, 0xFF7A9BC4);
        int[] upscaledRow = StarlightSR.resampleRowLanczos3(flatRow, 16, 32);
        boolean flatPreserved = upscaledRow.length == 32;
        for (int px : upscaledRow) {
            if (px != 0xFF7A9BC4) {
                flatPreserved = false;
                break;
            }
        }
        check("Lanczos-3 2x row resample preserves constant color exactly (DC gain == 1.0)", flatPreserved);
        int[] cappedDim = StarlightSR.computeTargetSize(4000, 3000, 4, 24_000_000L);
        check("StarlightSR.computeTargetSize caps pixels within maxOutputPixels",
                (long) cappedDim[0] * cappedDim[1] <= 24_500_000L && cappedDim[0] > 4000);

        byte[] leTiff6 = buildSyntheticTiff(true, 6);
        byte[] beTiff8 = buildSyntheticTiff(false, 8);
        byte[] jpegExif3 = wrapJpegApp1(buildSyntheticTiff(true, 3));
        check("TIFF LE (II) IFD0 0x0112 parses orientation=6", StarlightSR.parseTiffOrientation(leTiff6) == 6);
        check("TIFF BE (MM) IFD0 0x0112 parses orientation=8", StarlightSR.parseTiffOrientation(beTiff8) == 8);
        check("JPEG APP1 Exif wrapper parses orientation=3", StarlightSR.parseTiffOrientation(jpegExif3) == 3);

        // 8. StarlightFilterEngine: multi-layout cube inference & 8-corner trilinear interpolation
        check("inferLutCubeDim 512x512 -> 64", StarlightFilterEngine.inferLutCubeDim(512, 512) == 64);
        check("inferLutCubeDim 64x64 -> 16", StarlightFilterEngine.inferLutCubeDim(64, 64) == 16);
        check("inferLutCubeDim 256x128 -> 32", StarlightFilterEngine.inferLutCubeDim(256, 128) == 32);
        check("inferLutCubeDim 256x16 strip -> 16", StarlightFilterEngine.inferLutCubeDim(256, 16) == 16);
        check("inferLutCubeDim 1024x32 strip -> 32", StarlightFilterEngine.inferLutCubeDim(1024, 32) == 32);
        check("inferLutCubeDim 4096x64 strip -> 64", StarlightFilterEngine.inferLutCubeDim(4096, 64) == 64);

        // Build exact 16^3 identity cube in 64x64 (4x4 tiles of 16x16) layout
        int dim = 16;
        int lw = 64, lh = 64;
        int[] idLut = new int[lw * lh];
        for (int bi = 0; bi < dim; bi++) {
            int tx = bi % 4;
            int ty = bi / 4;
            int bv = (int) Math.round(bi * 255.0 / (dim - 1));
            for (int gi = 0; gi < dim; gi++) {
                int gv = (int) Math.round(gi * 255.0 / (dim - 1));
                for (int ri = 0; ri < dim; ri++) {
                    int rv = (int) Math.round(ri * 255.0 / (dim - 1));
                    idLut[(ty * dim + gi) * lw + (tx * dim + ri)] = 0xFF000000 | (rv << 16) | (gv << 8) | bv;
                }
            }
        }
        // Test midpoint (127, 64, 200) -> with true trilinear interpolation max error <= 1 (nearest-neighbor error is ~8!)
        int midSample = StarlightFilterEngine.sampleLutTrilinear(idLut, lw, lh, dim, 127, 64, 200);
        int sr = (midSample >> 16) & 0xFF;
        int sg = (midSample >> 8) & 0xFF;
        int sb = midSample & 0xFF;
        check("Trilinear 3D-LUT 64x64 identity midpoint error <= 1 (got " + sr + "," + sg + "," + sb + ")",
                Math.abs(sr - 127) <= 1 && Math.abs(sg - 64) <= 1 && Math.abs(sb - 200) <= 1);
        int exactCorner = StarlightFilterEngine.sampleLutTrilinear(idLut, lw, lh, dim, 255, 0, 255);
        check("Trilinear 3D-LUT exact corner (255,0,255) delta == 0", exactCorner == 0xFFFF00FF);

        // 9. StarlightSounds: all 8 acoustic packs + AudioTrack MODE_STATIC zero-padding
        String[] synthPacks = {
                StarlightSounds.PACK_LEICA_M11,
                StarlightSounds.PACK_LEICA_M6_FILM,
                StarlightSounds.PACK_LEICA_Q3_LEAF,
                StarlightSounds.PACK_HASSELBLAD_X2D,
                StarlightSounds.PACK_PRO_DSLR,
                StarlightSounds.PACK_VINTAGE_SLR,
                StarlightSounds.PACK_STUDIO_OPTIC,
                StarlightSounds.PACK_CINEMA_SLATE
        };
        boolean allPacksValid = true;
        for (String pk : synthPacks) {
            short[] sh = StarlightSounds.synthesizeForTest(pk, StarlightSounds.CUE_SHUTTER);
            short[] ui = StarlightSounds.synthesizeForTest(pk, StarlightSounds.CUE_UI_CLICK);
            if (sh == null || sh.length < 500 || ui == null || ui.length < 200 || peakAbs(sh) < 500 || peakAbs(ui) < 200) {
                allPacksValid = false;
                break;
            }
        }
        check("All 8 acoustic sound packs synthesize valid non-zero shutter & UI PCM", allPacksValid);
        short[] shortClip = new short[]{1000, -1000, 500};
        short[] paddedClip = StarlightSounds.padForStaticTrack(shortClip, 4096);
        check("padForStaticTrack zero-pads short PCM to minBufBytes/2",
                paddedClip.length == 2048 && paddedClip[0] == 1000 && paddedClip[2] == 500 && paddedClip[2047] == 0);

        // 10. StarlightLiveService URL validation & Basic Auth + StarlightStatsHud mirrored CPU parser
        check("LiveService accepts https:// relay URL", StarlightLiveService.isValidOnlineRelayUrl("https://relay.example.com/ingest"));
        check("LiveService accepts http:// relay URL", StarlightLiveService.isValidOnlineRelayUrl("http://192.168.1.50:9000/push"));
        check("LiveService rejects fake rtmp:// URL", !StarlightLiveService.isValidOnlineRelayUrl("rtmp://a.rtmp.youtube.com/live2"));
        check("LiveService rejects fake rtmps:// URL", !StarlightLiveService.isValidOnlineRelayUrl("rtmps://live.example.com/app"));
        String validAuth = "Basic " + Base64.getEncoder().encodeToString("starlight:s3cr3t".getBytes(StandardCharsets.UTF_8));
        String wrongAuth = "Basic " + Base64.getEncoder().encodeToString("starlight:wrong".getBytes(StandardCharsets.UTF_8));
        check("LiveService Basic Auth accepts matching credentials",
                StarlightLiveService.verifyBasicAuthHeader(validAuth, true, "starlight", "s3cr3t"));
        check("LiveService Basic Auth rejects wrong credentials",
                !StarlightLiveService.verifyBasicAuthHeader(wrongAuth, true, "starlight", "s3cr3t"));
        check("LiveService Basic Auth rejects missing header when required",
                !StarlightLiveService.verifyBasicAuthHeader(null, true, "starlight", "s3cr3t"));
        check("StatsHud parses KernelSU mirrored cpu= token",
                StarlightStatsHud.parseMirroredCpuPct("busy=32 freq=585 cpu=47") == 47);
        check("StatsHud ignores absent/invalid cpu= token",
                StarlightStatsHud.parseMirroredCpuPct("busy=32 freq=585") == -1);

        // 11. r14 Deep-Scan fixes: x8.a obfu_res fallback drawables, MIUI Haptic shims, MediaEditor versionCode
        android.graphics.drawable.Drawable fbZero = StarlightFilterEngine.safeFallbackDrawable();
        android.graphics.drawable.Drawable fbAsset = StarlightFilterEngine.safeFallbackDrawableForAsset("obfu_res/ic_leica.webp");
        check("safeFallbackDrawable() returns non-null transparent ColorDrawable",
                fbZero instanceof android.graphics.drawable.ColorDrawable);
        check("safeFallbackDrawableForAsset(String) returns non-null transparent ColorDrawable",
                fbAsset instanceof android.graphics.drawable.ColorDrawable);
        check("MiuiHapticFeedbackConstants defines standard MIUI flags",
                miui.view.MiuiHapticFeedbackConstants.FLAG_MIUI_HAPTIC_VERSION == 2
                        && miui.view.MiuiHapticFeedbackConstants.FLAG_MIUI_HAPTIC_TAP_NORMAL == 0x10000001
                        && miui.view.MiuiHapticFeedbackConstants.FLAG_MIUI_HAPTIC_FLICK_LIGHT == 0x1000000E);
        miui.util.HapticFeedbackUtil hfu = new miui.util.HapticFeedbackUtil(null);
        hfu.stop();
        check("HapticFeedbackUtil supports V2 haptic feedback & HyperOS overloads",
                miui.util.HapticFeedbackUtil.isSupportV2HapticFeedback()
                        && miui.util.HapticFeedbackUtil.isSupportLinearMotorVibrate()
                        && !hfu.performHapticFeedback(miui.view.MiuiHapticFeedbackConstants.FLAG_MIUI_HAPTIC_TAP_NORMAL, 1.0, "shutter"));
        check("MediaEditor synthetic versionCode bypass returns high int & long values",
                StarlightFeatureCompat.getMediaEditorVersionCode() >= 2000000000
                        && StarlightFeatureCompat.getMediaEditorLongVersionCode() >= 2000000000L);

        System.out.println("======================================================");
        System.out.println("Java Unit Tests: " + passed + " passed, " + failed + " failed.");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static int peakAbs(short[] pcm) {
        int peak = 0;
        for (short s : pcm) {
            int a = Math.abs((int) s);
            if (a > peak) peak = a;
        }
        return peak;
    }

    private static byte[] buildSyntheticTiff(boolean le, int orientation) {
        byte[] b = new byte[26];
        if (le) {
            b[0] = 'I'; b[1] = 'I';
            b[2] = 42; b[3] = 0;
            b[4] = 8; // IFD0 offset = 8
            b[8] = 1; b[9] = 0; // 1 entry
            b[10] = 0x12; b[11] = 0x01; // tag 0x0112
            b[12] = 3; b[13] = 0; // SHORT
            b[14] = 1; // count = 1
            b[18] = (byte) orientation; b[19] = 0;
        } else {
            b[0] = 'M'; b[1] = 'M';
            b[2] = 0; b[3] = 42;
            b[7] = 8; // IFD0 offset = 8
            b[8] = 0; b[9] = 1; // 1 entry
            b[10] = 0x01; b[11] = 0x12; // tag 0x0112
            b[12] = 0; b[13] = 3; // SHORT
            b[17] = 1; // count = 1
            b[18] = 0; b[19] = (byte) orientation;
        }
        return b;
    }

    private static byte[] wrapJpegApp1(byte[] tiff) {
        int segLen = 2 + 6 + tiff.length;
        byte[] out = new byte[2 + 2 + segLen];
        out[0] = (byte) 0xFF; out[1] = (byte) 0xD8; // SOI
        out[2] = (byte) 0xFF; out[3] = (byte) 0xE1; // APP1
        out[4] = (byte) ((segLen >> 8) & 0xFF);
        out[5] = (byte) (segLen & 0xFF);
        out[6] = 'E'; out[7] = 'x'; out[8] = 'i'; out[9] = 'f'; out[10] = 0; out[11] = 0;
        System.arraycopy(tiff, 0, out, 12, tiff.length);
        return out;
    }
}
"""


def main() -> int:
    android_jar = find_android_jar()
    print(f"[run_java_tests] Using android.jar: {android_jar}")

    with tempfile.TemporaryDirectory(prefix="starlight_java_test_") as tmp:
        tmp_path = Path(tmp)
        app_classes = tmp_path / "app_classes"
        stub_src = tmp_path / "stub_src"
        stub_classes = tmp_path / "stub_classes"
        test_src = tmp_path / "test_src"
        test_classes = tmp_path / "test_classes"
        for d in (app_classes, stub_src, stub_classes, test_src, test_classes):
            d.mkdir(parents=True, exist_ok=True)

        # 1. Compile all production Java files against real android.jar (verifies full Android SDK compatibility!)
        prod_sources = sorted(str(p) for p in SRC_DIR.rglob("*.java"))
        print(f"[run_java_tests] Compiling {len(prod_sources)} production Java files against android.jar...")
        subprocess.run(
            [
                "javac",
                "--release", "11",
                "-encoding", "UTF-8",
                "-cp", str(android_jar),
                "-d", str(app_classes),
                *prod_sources,
            ],
            check=True,
        )

        # 2. Compile lightweight JVM runtime stubs
        stub_paths = []
        for rel, content in STUB_FILES.items():
            p = stub_src / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(content, encoding="utf-8")
            stub_paths.append(str(p))

        subprocess.run(
            [
                "javac",
                "--release", "11",
                "-encoding", "UTF-8",
                "-cp", str(android_jar),
                "-d", str(stub_classes),
                *stub_paths,
            ],
            check=True,
        )

        # 3. Compile & run the Java unit test harness (in com.starlight.camera package) with stub_classes ahead of android.jar
        harness_path = test_src / "com" / "starlight" / "camera" / "StarlightLeica64UnitTest.java"
        harness_path.parent.mkdir(parents=True, exist_ok=True)
        harness_path.write_text(TEST_HARNESS_JAVA, encoding="utf-8")
        compile_cp = os.pathsep.join([str(stub_classes), str(app_classes), str(android_jar)])
        subprocess.run(
            [
                "javac",
                "--release", "11",
                "-encoding", "UTF-8",
                "-cp", compile_cp,
                "-d", str(test_classes),
                str(harness_path),
            ],
            check=True,
        )

        run_cp = os.pathsep.join([str(test_classes), str(stub_classes), str(app_classes), str(android_jar)])
        res = subprocess.run(
            ["java", "-cp", run_cp, "com.starlight.camera.StarlightLeica64UnitTest", str(SWEET_XML)],
            check=False,
        )
        return res.returncode


if __name__ == "__main__":
    raise SystemExit(main())
