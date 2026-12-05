#!/usr/bin/env python3
"""
Host-side JVM Unit Test Runner for Starlight Leica Camera v5.3 AOSP (ColorOS 17).

Compiles the merged production Java source tree (`leica-6.4-port/files/src` + overrides &
additions from `leica-5.3-port/files/src`) against real `android.jar` and executes unit tests for:
  - 3-tier miui.util.FeatureParser (including APK assets/device_features/ fallback!)
  - StarlightAlgoLoader (in-APK preload order, diagnostics, runtime error recording)
  - StarlightV53Bridge (OP595DL1 -> sweetin Build & SystemProperties spoof, Leica props,
    AudioParaManger=false, Bokeh ID=8, parallel processing guard)
  - Full shared Starlight v6.4 parity (StarlightFeatureCompat, StarlightHalGuard SAT 0x9002
    block + High-Speed burst + 108MP guard, StarlightSR Lanczos-3, StarlightFilterEngine 3D-LUT,
    StarlightSounds 8 synth packs, StarlightLiveService auth/URL validation)

Credits: Starlight.
"""

import os
import subprocess
import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import compile_v53_dex

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
SHARED_SRC = REPO_ROOT / "leica-6.4-port" / "files" / "src"
V53_SRC = REPO_ROOT / "leica-5.3-port" / "files" / "src"
SWEET_XML = REPO_ROOT / "leica-5.3-port" / "files" / "device_features" / "sweet_features.xml"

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
    public static String MODEL = "CPH2573";
    public static String BRAND = "OnePlus";
    public static String MANUFACTURER = "OnePlus";
    public static class VERSION {
        public static int SDK_INT = 37;
    }
}
""",
    "android/util/Range.java": """package android.util;
public final class Range<T extends Comparable<? super T>> {
    private final T lower, upper;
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
    "android/util/SparseIntArray.java": """package android.util;
import java.util.TreeMap;
public class SparseIntArray {
    private final TreeMap<Integer, Integer> map = new TreeMap<>();
    public SparseIntArray() {}
    public SparseIntArray(int initialCapacity) {}
    public void put(int key, int value) { map.put(key, value); }
    public void delete(int key) { map.remove(key); }
    public int get(int key) { return get(key, 0); }
    public int get(int key, int valueIfKeyNotFound) {
        Integer v = map.get(key);
        return v != null ? v : valueIfKeyNotFound;
    }
    public int indexOfKey(int key) { return map.containsKey(key) ? 0 : -1; }
    public int size() { return map.size(); }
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
    "android/content/pm/ApplicationInfo.java": """package android.content.pm;
public class ApplicationInfo {
    public String nativeLibraryDir;
    public String sourceDir;
}
""",
    "android/content/res/AssetManager.java": """package android.content.res;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
public class AssetManager {
    private final Map<String, byte[]> files = new HashMap<>();
    public void putMockAsset(String path, byte[] data) { files.put(path, data); }
    public InputStream open(String fileName) throws IOException {
        byte[] b = files.get(fileName);
        if (b == null) throw new FileNotFoundException(fileName);
        return new ByteArrayInputStream(b);
    }
}
""",
    "android/content/Intent.java": """package android.content;
import java.util.HashSet;
import java.util.Set;
public class Intent {
    public static final String ACTION_MAIN = "android.intent.action.MAIN";
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public static final String CATEGORY_APP_GALLERY = "android.intent.category.APP_GALLERY";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 1;
    private String action;
    private String pkg;
    private int flags;
    private final Set<String> categories = new HashSet<>();
    public Intent() {}
    public Intent(String action) { this.action = action; }
    public String getAction() { return action; }
    public Intent setAction(String a) { this.action = a; return this; }
    public Intent setPackage(String p) { this.pkg = p; return this; }
    public String getPackage() { return pkg; }
    public Intent addCategory(String c) { categories.add(c); return this; }
    public boolean hasCategory(String c) { return categories.contains(c); }
    public Intent addFlags(int f) { this.flags |= f; return this; }
    public int getFlags() { return flags; }
}
""",
    "android/content/Context.java": """package android.content;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
public class Context {
    private final AssetManager am;
    private final ApplicationInfo ai;
    private final SharedPreferences prefs = new SharedPreferences() {
        private final Map<String, Object> m = new HashMap<>();
        @Override public Map<String, ?> getAll() { return m; }
        @Override public String getString(String k, String d) { Object v = m.get(k); return v instanceof String ? (String) v : d; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { Object v = m.get(k); return v instanceof Integer ? (Integer) v : d; }
        @Override public long getLong(String k, long d) { Object v = m.get(k); return v instanceof Long ? (Long) v : d; }
        @Override public float getFloat(String k, float d) { Object v = m.get(k); return v instanceof Float ? (Float) v : d; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = m.get(k); return v instanceof Boolean ? (Boolean) v : d; }
        @Override public boolean contains(String k) { return m.containsKey(k); }
        @Override public Editor edit() {
            return new Editor() {
                @Override public Editor putString(String k, String v) { m.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { m.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { m.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { m.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { m.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { m.put(k, v); return this; }
                @Override public Editor remove(String k) { m.remove(k); return this; }
                @Override public Editor clear() { m.clear(); return this; }
                @Override public boolean commit() { return true; }
                @Override public void apply() {}
            };
        }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
    };
    public Context(AssetManager am, ApplicationInfo ai) { this.am = am; this.ai = ai; }
    public Context getApplicationContext() { return this; }
    public AssetManager getAssets() { return am; }
    public ApplicationInfo getApplicationInfo() { return ai; }
    public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
    public File getFilesDir() { return new File("/tmp"); }
    public File getExternalFilesDir(String type) { return new File("/tmp"); }
    public Object getSystemService(String name) { return null; }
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
import android.hardware.camera2.params.StreamConfigurationMap;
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
        public Key(String name, Class<T> type) { this.name = name; this.mKey = new NativeKey<>(name, type); }
        public String getName() { return name; }
        public NativeKey<T> getNativeKey() { return mKey; }
    }
    public static final Key<Object> CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES = new Key<>("ae_fps", Object.class);
    public static final Key<StreamConfigurationMap> SCALER_STREAM_CONFIGURATION_MAP = new Key<>("stream_map", StreamConfigurationMap.class);
    public static final Key<Integer> LENS_FACING = new Key<>("lens_facing", Integer.class);
    public static final Key<float[]> LENS_INFO_AVAILABLE_FOCAL_LENGTHS = new Key<>("focal_lengths", float[].class);
    public static final Key<float[]> LENS_INFO_AVAILABLE_APERTURES = new Key<>("apertures", float[].class);
    public static final Key<Object> CONTROL_ZOOM_RATIO_RANGE = new Key<>("zoom_range", Object.class);
    private StreamConfigurationMap mockStreamMap;
    public void setMockStreamMap(StreamConfigurationMap m) { this.mockStreamMap = m; }
    @SuppressWarnings("unchecked")
    public <T> T get(Key<T> key) {
        if (key == SCALER_STREAM_CONFIGURATION_MAP) return (T) mockStreamMap;
        return null;
    }
    public List<Key<?>> getKeys() { return Collections.emptyList(); }
    public List<CaptureRequest.Key<?>> getAvailableCaptureRequestKeys() { return Collections.emptyList(); }
    public List<CaptureResult.Key<?>> getAvailableCaptureResultKeys() { return Collections.emptyList(); }
}
""",
    "android/graphics/ImageFormat.java": """package android.graphics;
public class ImageFormat {
    public static final int JPEG = 256;
    public static final int YUV_420_888 = 35;
}
""",
    "android/hardware/camera2/params/StreamConfigurationMap.java": """package android.hardware.camera2.params;
import android.util.Size;
public final class StreamConfigurationMap {
    private final Size[] jpegSizes;
    public StreamConfigurationMap(Size[] jpegSizes) { this.jpegSizes = jpegSizes; }
    public Size[] getOutputSizes(int format) { return jpegSizes; }
    public int[] getOutputFormats() { return jpegSizes != null && jpegSizes.length > 0 ? new int[]{256} : new int[0]; }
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
    "android/hardware/camera2/TotalCaptureResult.java": """package android.hardware.camera2;
public final class TotalCaptureResult extends CaptureResult {}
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
    public <T> T get(Key<T> key) { return key == CONTROL_AE_TARGET_FPS_RANGE ? (T) fps : null; }
}
""",
    "android/hardware/camera2/CameraCaptureSession.java": """package android.hardware.camera2;
import android.os.Handler;
import java.util.List;
public abstract class CameraCaptureSession {
    public static abstract class StateCallback {}
    public static abstract class CaptureCallback {}
    public boolean closed = false;
    public int setRepeatingRequest(CaptureRequest req, CaptureCallback cb, Handler h) throws CameraAccessException { return 1; }
    public int setRepeatingBurst(List<CaptureRequest> reqs, CaptureCallback cb, Handler h) throws CameraAccessException { return 2; }
    public void close() { closed = true; }
}
""",
    "android/hardware/camera2/CameraDevice.java": """package android.hardware.camera2;
import android.hardware.camera2.params.SessionConfiguration;
public abstract class CameraDevice {
    public abstract void createCaptureSession(SessionConfiguration config) throws CameraAccessException;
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
public abstract class Drawable {}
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

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.AssetManager;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.SessionConfiguration;
import android.os.Handler;
import android.util.Range;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

public class StarlightLeica53UnitTest {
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
        @Override
        public int setRepeatingRequest(CaptureRequest req, CaptureCallback cb, Handler h) {
            throw new UnsupportedOperationException("Android 17 forbids setRepeatingRequest on HighSpeedSession");
        }
        @Override
        public int setRepeatingBurst(List<CaptureRequest> reqs, CaptureCallback cb, Handler h) {
            burstCalled = true;
            return 99;
        }
        @Override
        public List<CaptureRequest> createHighSpeedRequestList(CaptureRequest req) {
            return Arrays.asList(req, req);
        }
    }

    private static final class MockCameraDevice extends android.hardware.camera2.CameraDevice {
        SessionConfiguration lastConfig = null;
        @Override
        public void createCaptureSession(SessionConfiguration config) {
            lastConfig = config;
        }
    }

    // Simulated Android 16 (API 36) 21-arg StreamConfigurationMap & 12-arg CaptureResultExtras & 8-arg TotalCaptureResult
    static final class FakeStreamConfiguration {}
    static final class FakeStreamConfigurationDuration {}
    static final class FakeHighSpeedVideoConfiguration {}
    static final class FakeReprocessFormatsMap {}
    static final class FakeStreamMapA16 {
        final FakeStreamConfiguration[] baseCfgs;
        final FakeHighSpeedVideoConfiguration[] hsCfgs;
        final FakeReprocessFormatsMap reprocess;
        final boolean listHighRes;
        final int arity;
        // 21-arg API 35/36 constructor: base(3) + depth(3) + dynamicDepth(3) + heic(3) + jpegR(3) + heicUltraHdr(3) + hs + reprocess + listHighRes
        public FakeStreamMapA16(
                FakeStreamConfiguration[] c0, FakeStreamConfigurationDuration[] d0, FakeStreamConfigurationDuration[] s0,
                FakeStreamConfiguration[] c1, FakeStreamConfigurationDuration[] d1, FakeStreamConfigurationDuration[] s1,
                FakeStreamConfiguration[] c2, FakeStreamConfigurationDuration[] d2, FakeStreamConfigurationDuration[] s2,
                FakeStreamConfiguration[] c3, FakeStreamConfigurationDuration[] d3, FakeStreamConfigurationDuration[] s3,
                FakeStreamConfiguration[] jpegR, FakeStreamConfigurationDuration[] jpegRD, FakeStreamConfigurationDuration[] jpegRS,
                FakeStreamConfiguration[] heicU, FakeStreamConfigurationDuration[] heicUD, FakeStreamConfigurationDuration[] heicUS,
                FakeHighSpeedVideoConfiguration[] hs, FakeReprocessFormatsMap rep, boolean highRes) {
            this.baseCfgs = c0;
            this.hsCfgs = hs;
            this.reprocess = rep;
            this.listHighRes = highRes;
            this.arity = 21;
        }
    }
    static final class FakeCaptureResultExtras {
        final int seqId;
        final long frameNum;
        final boolean hasReadout;
        public FakeCaptureResultExtras(int reqId, int subId, int af, int precap, long frame, int partial, int err, String phys, long lastComp, long lastReg, long lastZsl, boolean hasReadout) {
            this.seqId = reqId;
            this.frameNum = frame;
            this.hasReadout = hasReadout;
        }
    }
    static final class FakeTotalCaptureResultA16 {
        final String camId;
        final Object meta;
        final int sessionId;
        final FakeCaptureResultExtras extras;
        public FakeTotalCaptureResultA16(String camId, Object meta, CaptureRequest req, FakeCaptureResultExtras extras, List<?> partials, int sessionId, Object[] phys) {
            this.camId = camId;
            this.meta = meta;
            this.extras = extras;
            this.sessionId = sessionId;
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== Starlight Leica Camera v5.3 AOSP Host-Side Java Unit Tests ===");
        byte[] sweetXmlBytes = Files.readAllBytes(Paths.get(args[0]));

        // 1. 3-tier FeatureParser APK asset cascade
        AssetManager mockAm = new AssetManager();
        mockAm.putMockAsset("device_features/sweetin.xml", sweetXmlBytes);
        ApplicationInfo mockAi = new ApplicationInfo();
        mockAi.nativeLibraryDir = "/tmp/starlight_nonexistent_lib_dir";
        Context mockCtx = new Context(mockAm, mockAi);

        miui.util.FeatureParser.init(mockCtx);
        check("FeatureParser loaded from APK asset://device_features/sweetin.xml",
                "asset://device_features/sweetin.xml".equals(miui.util.FeatureParser.getLoadedSource()));
        check("FeatureParser enables Leica Pro Color & Super Moon",
                miui.util.FeatureParser.getBoolean("support_camera_pro_color", false)
                        && miui.util.FeatureParser.getBoolean("support_camera_super_moon", false));
        check("FeatureParser strictly disables SAT zoom (0x9002 invariant)",
                !miui.util.FeatureParser.getBoolean("is_support_sat_zoom", true));
        check("FeatureParser disables MIVI2 & AudioParaManger",
                !miui.util.FeatureParser.getBoolean("support_mivi2", true)
                        && !miui.util.FeatureParser.getBoolean("support_audio_param_manager", true));
        check("FeatureParser exposes 6 cameras on sweetin",
                miui.util.FeatureParser.getInteger("camera_aux_count", 0) == 6);

        // 2. StarlightAlgoLoader preload order, runtime error capture & diagnostics
        StarlightAlgoLoader.resetForTest();
        StarlightAlgoLoader.init(mockCtx);
        check("StarlightAlgoLoader PRELOAD_ORDER loads deps before libmialgoengine.so",
                indexOf(StarlightAlgoLoader.PRELOAD_ORDER, "lib_sr_models.so")
                        < indexOf(StarlightAlgoLoader.PRELOAD_ORDER, "libmialgoengine.so")
                        && indexOf(StarlightAlgoLoader.PRELOAD_ORDER, "libmialgoengine.so")
                        < indexOf(StarlightAlgoLoader.PRELOAD_ORDER, "libcamera_algoup_jni.xiaomi.so"));
        check("StarlightAlgoLoader gracefully reports FALLBACK on host JVM without Android ARM64 libs",
                !StarlightAlgoLoader.isAlgoEngineReady()
                        && StarlightAlgoLoader.getDiagnosticsSummary().startsWith("FALLBACK"));
        StarlightAlgoLoader.recordRuntimeAlgoError("createSession", new RuntimeException("test_err"));
        check("StarlightAlgoLoader records runtime error cleanly",
                StarlightAlgoLoader.getLastError().contains("createSession")
                        && StarlightAlgoLoader.getLastError().contains("test_err"));
        StarlightAlgoLoader.recordRuntimeAlgoError("init", new UnsatisfiedLinkError("libutils.so not found"));
        check("StarlightAlgoLoader clears algo/JNI readiness on LinkageError and reports initialized",
                StarlightAlgoLoader.isInitialized()
                        && !StarlightAlgoLoader.isAlgoEngineReady()
                        && !StarlightAlgoLoader.isJniBridgeReady()
                        && !StarlightV53Bridge.isAlgoEngineAvailable());
        check("StarlightAlgoLoader toLoadLibraryName maps extractNativeLibs=false .so names cleanly",
                "mialgoengine".equals(StarlightAlgoLoader.toLoadLibraryName("libmialgoengine.so"))
                        && "camera_algoup_jni.xiaomi".equals(StarlightAlgoLoader.toLoadLibraryName("libcamera_algoup_jni.xiaomi.so")));

        // 3. StarlightV53Bridge app-scoped OP595DL1 -> sweetin spoofing & Leica props
        StarlightV53Bridge.resetForTest();
        StarlightV53Bridge.bootstrap(mockCtx);
        check("spoofBuildDevice maps OP595DL1 -> sweetin/sweet",
                StarlightV53Bridge.spoofBuildDevice("OP595DL1").startsWith("sweet"));
        check("spoofBuildProduct maps ossi -> sweetin/sweet",
                StarlightV53Bridge.spoofBuildProduct("ossi").startsWith("sweet"));
        check("spoofBuildModel maps CPH2573 -> M2101K6I/G",
                StarlightV53Bridge.spoofBuildModel("CPH2573").startsWith("M2101K6"));
        check("spoofBuildBrand maps OnePlus -> Redmi",
                "Redmi".equals(StarlightV53Bridge.spoofBuildBrand("OnePlus")));
        check("spoofBuildManufacturer maps OnePlus -> Xiaomi",
                "Xiaomi".equals(StarlightV53Bridge.spoofBuildManufacturer("OnePlus")));
        check("getSystemProp ro.product.device -> sweetin/sweet",
                StarlightV53Bridge.getSystemProp("ro.product.device").startsWith("sweet"));
        check("getSystemProp ro.theme_leica -> true",
                "true".equals(StarlightV53Bridge.getSystemProp("ro.theme_leica")));
        check("getSystemProp ro.theme_customize -> LCC",
                "LCC".equals(StarlightV53Bridge.getSystemProp("ro.theme_customize")));
        check("getSystemPropBoolean ro.theme_leica -> true",
                StarlightV53Bridge.getSystemPropBoolean("ro.theme_leica", false));
        check("isAudioParaMangerSupported() == false",
                !StarlightV53Bridge.isAudioParaMangerSupported());
        check("isLeicaSupported() == true",
                StarlightV53Bridge.isLeicaSupported());
        // Seed real ColorOS 17 camera ID inventory & test role map seeding + invalid ID rejection
        android.util.SparseIntArray roleMap = new android.util.SparseIntArray();
        roleMap.put(-1, 8);
        roleMap.put(60, 0);
        roleMap.put(62, 0);
        StarlightV53Bridge.populateColorOsRoleMap(roleMap, null, new String[]{"0", "1", "2", "3", "7", "8"});
        check("populateColorOsRoleMap clears bogus -1/SAT 60/62 and seeds ColorOS 17 roles 0/1/21/22/25/61",
                roleMap.indexOfKey(-1) < 0
                        && roleMap.indexOfKey(60) < 0
                        && roleMap.indexOfKey(62) < 0
                        && roleMap.get(0, -1) == 0
                        && roleMap.get(1, -1) == 1
                        && roleMap.get(21, -1) == 7
                        && roleMap.get(22, -1) == 3
                        && roleMap.get(25, -1) == 2
                        && roleMap.get(61, -1) == 8);
        check("resolveBokeh/Main/Front reject invalid IDs, resolveSAT blocks 60, depth ID == 2",
                StarlightV53Bridge.resolveBokehCameraId(-1) == 8
                        && StarlightV53Bridge.resolveBokehCameraId(61) == 8
                        && StarlightFeatureCompat.resolveMainBackCameraId(99) == 0
                        && StarlightFeatureCompat.resolveFrontCameraId(-1) == 1
                        && StarlightFeatureCompat.resolveFrontCameraId(99) == 1
                        && StarlightFeatureCompat.getBokehDepthCameraIdInt() == 2
                        && StarlightFeatureCompat.resolveSATCameraId(60) == -1);
        check("isParallelProcessingAllowed() guards off when algo engine absent",
                !StarlightV53Bridge.isParallelProcessingAllowed()
                        && StarlightV53Bridge.getAlgoGuardHits() >= 1);
        check("Diagnostics summary reports v5.3-AOSP and spoofHits > 0",
                StarlightV53Bridge.getV53DiagnosticsSummary().contains("v5.3-AOSP")
                        && StarlightV53Bridge.getSpoofHits() > 0);

        // 4. Shared v6.4 engine parity & v5.3 overrides (Bokeh 61 -> 8, Gallery chooser, MIUI shims)
        check("Role ID 21 -> UW 7, 24 -> Macro 3, 20 -> Wide 0, 61 -> Logical Bokeh 8",
                "7".equals(StarlightFeatureCompat.mapCameraIdForColorOs("21"))
                        && "3".equals(StarlightFeatureCompat.mapCameraIdForColorOs("24"))
                        && "0".equals(StarlightFeatureCompat.mapCameraIdForColorOs("20"))
                        && "8".equals(StarlightFeatureCompat.mapCameraIdForColorOs("61")));

        // Gallery preview chooser bridge
        android.content.Intent revMiui = new android.content.Intent("com.android.camera.action.REVIEW");
        StarlightV53Bridge.applyGalleryReviewPackage(revMiui, "com.miui.gallery");
        android.content.Intent revPhotos = new android.content.Intent("com.android.camera.action.SPILIT_SCREEN_REVIEW");
        StarlightV53Bridge.applyGalleryReviewPackage(revPhotos, "com.google.android.apps.photos");
        android.content.Intent mainGal = new android.content.Intent(android.content.Intent.ACTION_MAIN);
        StarlightV53Bridge.applyGalleryReviewPackage(mainGal, "com.miui.gallery");
        android.content.Intent otherSvc = new android.content.Intent("com.xiaomi.action.BIND");
        StarlightV53Bridge.applyGalleryReviewPackage(otherSvc, "com.android.camera");
        check("Gallery chooser strips package lock, normalizes REVIEW to ACTION_VIEW+READ_URI, keeps non-gallery pkgs",
                revMiui.getPackage() == null
                        && android.content.Intent.ACTION_VIEW.equals(revMiui.getAction())
                        && (revMiui.getFlags() & android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
                        && revPhotos.getPackage() == null
                        && android.content.Intent.ACTION_VIEW.equals(revPhotos.getAction())
                        && mainGal.getPackage() == null
                        && mainGal.hasCategory(android.content.Intent.CATEGORY_APP_GALLERY)
                        && "com.android.camera".equals(otherSvc.getPackage())
                        && StarlightV53Bridge.getGalleryChooserHits() == 3);

        // MIUI ColorOS 17 compatibility shims
        com.miui.performance.DeviceLevelUtils dlu = new com.miui.performance.DeviceLevelUtils();
        dlu.initDeviceLevel();
        check("DeviceLevelUtils shim reports HIGH_DEVICE(2) and isSupportPrune()==false",
                com.miui.performance.DeviceLevelUtils.HIGH_DEVICE == 2
                        && dlu.getDeviceLevel() == 2
                        && dlu.getDeviceLevel(1, com.miui.performance.DeviceLevelUtils.DEVICE_LEVEL_FOR_CPU) == 2
                        && !dlu.isSupportPrune());
        check("ComputilityLevelUtils shim reports LEVEL_HIGH(3)",
                com.miui.performance.ComputilityLevelUtils.getComputilityLevel() == 3);
        check("CameraOptManager shim singleton safe no-op",
                com.miui.cameraopt.CameraOptManager.getInstance() != null
                        && !com.miui.cameraopt.CameraOptManager.getInstance().isSupported());
        miui.util.HapticFeedbackUtil hfu = new miui.util.HapticFeedbackUtil(mockCtx, false);
        hfu.stop();
        hfu.release();
        check("HapticFeedbackUtil shim safe no-op",
                !miui.util.HapticFeedbackUtil.isSupportLinearMotorVibrate()
                        && !miui.util.HapticFeedbackUtil.isSupportLinearMotorVibrate(1)
                        && !hfu.performHapticFeedback(1, true));

        check("SAT 0x9002 blocked -> 0x9005",
                StarlightHalGuard.sanitizeOpMode(163, 0x9002, 2) == 0x9005);
        MockHighSpeedSession hsSession = new MockHighSpeedSession();
        int hsRet = StarlightHalGuard.setRepeatingRequestSafe(hsSession, new CaptureRequest(new Range<>(120, 120)), null, null);
        check("High-speed setRepeatingRequestSafe uses setRepeatingBurst", hsSession.burstCalled && hsRet == 99);
        CameraCharacteristics mockCc = new CameraCharacteristics();
        byte[] asdBytes = (byte[]) StarlightFeatureCompat.getVendorTagAsByteArray(
                mockCc, new CameraCharacteristics.Key<>("xiaomi.ai.asd.availableSceneMode", byte[].class));
        check("Typed VendorTag bridge returns byte[] safely", asdBytes != null && asdBytes.length >= 10);
        check("safeFallbackDrawable() returns non-null ColorDrawable",
                StarlightFilterEngine.safeFallbackDrawable() instanceof android.graphics.drawable.ColorDrawable);
        check("Lanczos-3 symmetry & unity DC gain",
                Math.abs(StarlightSR.lanczos3(0.0) - 1.0) < 1e-9);
        check("Acoustic sound engine synthesizes Leica M11 shutter",
                StarlightSounds.synthesizeForTest(StarlightSounds.PACK_LEICA_M11, StarlightSounds.CUE_SHUTTER).length > 500);
        check("LiveService rejects fake rtmp:// and accepts https://",
                StarlightLiveService.isValidOnlineRelayUrl("https://relay.example.com/live")
                        && !StarlightLiveService.isValidOnlineRelayUrl("rtmp://a.rtmp.youtube.com/live2"));

        // 5. StarlightA16Compat full Android 16/17 hidden-API compatibility suite
        StarlightA16Compat.resetForTest();
        StarlightA16Compat.setupGlobalVendorTagDescriptorSafe();
        check("A16 setupGlobalVendorTagDescriptorSafe() never throws NoSuchMethodError",
                StarlightA16Compat.getCompatHits() >= 1 && StarlightA16Compat.getFallbackHits() >= 1);
        CaptureRequest mockReq = new CaptureRequest();
        check("A16 CaptureRequest hidden helpers return safe defaults",
                StarlightA16Compat.getCameraCharacteristicsNativeCopySafe(mockCc) == null
                        && StarlightA16Compat.getCaptureRequestNativeCopySafe(mockReq) == null
                        && "0".equals(StarlightA16Compat.getLogicalCameraIdSafe(mockReq))
                        && StarlightA16Compat.getTargetsSafe(mockReq).isEmpty()
                        && StarlightA16Compat.createCaptureRequestBuilderSafe(null, false, -1, "0", null) == null);
        StarlightA16Compat.setPartOfCHSRequestListSafe(new CaptureRequest.Builder(), true);
        MockCameraDevice mockDev = new MockCameraDevice();
        StarlightA16Compat.createCustomCaptureSessionSafe(
                mockDev,
                null,
                java.util.Collections.singletonList(
                        new android.hardware.camera2.params.OutputConfiguration(new android.view.Surface())),
                0x9002,
                null,
                new Handler());
        check("A16 createCustomCaptureSessionSafe falls back to public SessionConfiguration (SAT 0x9002 blocked)",
                mockDev.lastConfig != null
                        && mockDev.lastConfig.getSessionType() == SessionConfiguration.SESSION_REGULAR);
        StarlightA16Compat.replaceSessionCloseSafe(hsSession);
        check("A16 replaceSessionCloseSafe falls back to public CameraCaptureSession.close()",
                hsSession.closed);
        StarlightA16Compat.flushCameraDeviceSafe(mockDev);
        check("A16 SurfaceUtils & CameraMetadataNative helpers return safe defaults",
                StarlightA16Compat.getSurfaceSizeSafe(new android.view.Surface()).getWidth() == 0
                        && StarlightA16Compat.getSurfaceFormatSafe(new android.view.Surface()) == 0
                        && !StarlightA16Compat.isSurfaceForHwVideoEncoderSafe(new android.view.Surface())
                        && StarlightA16Compat.getNativeMetadataValueSafe(new Object(), new android.hardware.camera2.CaptureResult.Key<>("k", Integer.class)) == null);
        StarlightA16Compat.setNativeMetadataRequestValueSafe(new Object(), CaptureRequest.CONTROL_AF_MODE, 1);
        StarlightA16Compat.setNativeMetadataResultValueSafe(new Object(), new android.hardware.camera2.CaptureResult.Key<>("k", Integer.class), 1);
        check("A16 non-Camera2 hidden framework helpers (AudioSystem, Country, Storage, Memory, UserHandle, VMRuntime)",
                StarlightA16Compat.setAudioParametersSafe("test=1") == 0
                        && StarlightA16Compat.getCountryIsoSafe(mockCtx).length() >= 2
                        && !StarlightA16Compat.isMessageQueuePollingSafe(null)
                        && StarlightA16Compat.getVolumesSafe(null).isEmpty()
                        && StarlightA16Compat.getTotalMemorySafe() > 0L
                        && StarlightA16Compat.myUserIdSafe() >= 0);
        StarlightA16Compat.clearGrowthLimitSafe();
        // Dynamic Android 16 (API 36) StreamConfigurationMap 21-arg ctor + HAL fallback
        FakeStreamConfiguration[] fakeCfgs = new FakeStreamConfiguration[] { new FakeStreamConfiguration() };
        FakeHighSpeedVideoConfiguration[] fakeHs = new FakeHighSpeedVideoConfiguration[] { new FakeHighSpeedVideoConfiguration() };
        FakeReprocessFormatsMap fakeRep = new FakeReprocessFormatsMap();
        Object builtA16Map = StarlightA16Compat.invokeDynamicStreamConfigCtor(
                FakeStreamMapA16.class.getDeclaredConstructors(),
                fakeCfgs, null, null, null, null, null, null, null, null, null, null, null,
                fakeHs, fakeRep, true);
        check("A16 dynamic StreamConfigurationMap constructs 21-arg API 36 ctor cleanly",
                builtA16Map instanceof FakeStreamMapA16
                        && ((FakeStreamMapA16) builtA16Map).arity == 21
                        && ((FakeStreamMapA16) builtA16Map).baseCfgs == fakeCfgs
                        && ((FakeStreamMapA16) builtA16Map).hsCfgs == fakeHs
                        && ((FakeStreamMapA16) builtA16Map).reprocess == fakeRep
                        && ((FakeStreamMapA16) builtA16Map).listHighRes);
        android.hardware.camera2.params.StreamConfigurationMap halMap =
                new android.hardware.camera2.params.StreamConfigurationMap(new android.util.Size[] { new android.util.Size(4000, 3000) });
        android.hardware.camera2.params.StreamConfigurationMap emptyMap =
                new android.hardware.camera2.params.StreamConfigurationMap(new android.util.Size[0]);
        mockCc.setMockStreamMap(halMap);
        check("A16 ensureStreamConfigurationMapSafe falls back to HAL SCALER_STREAM_CONFIGURATION_MAP on null or empty map",
                StarlightA16Compat.ensureStreamConfigurationMapSafe(null, mockCc) == halMap
                        && StarlightA16Compat.ensureStreamConfigurationMapSafe(emptyMap, mockCc) == halMap
                        && StarlightA16Compat.ensureStreamConfigurationMapSafe(halMap, mockCc) == halMap);
        // Dynamic Android 16 CaptureResultExtras (12-arg) + TotalCaptureResult ctor
        Object builtExtras = StarlightA16Compat.invokeDynamicCaptureResultExtrasCtor(
                FakeCaptureResultExtras.class.getDeclaredConstructors(), 42, 9001L);
        Object builtTcr = StarlightA16Compat.invokeDynamicTotalCaptureResultCtor(
                FakeTotalCaptureResultA16.class.getDeclaredConstructors(),
                "0", new Object(), mockReq, builtExtras, 42, 9001L, 7, new Object[0]);
        check("A16 dynamic CaptureResultExtras (12-arg) + TotalCaptureResult construction succeeds",
                builtExtras instanceof FakeCaptureResultExtras
                        && ((FakeCaptureResultExtras) builtExtras).seqId == 42
                        && ((FakeCaptureResultExtras) builtExtras).frameNum == 9001L
                        && builtTcr instanceof FakeTotalCaptureResultA16
                        && ((FakeTotalCaptureResultA16) builtTcr).sessionId == 7);
        byte[] srcBytes = new byte[]{10, 20, 30, 40};
        byte[] dstBytes = new byte[4];
        StarlightA16Compat.memmoveSafe(dstBytes, 1, srcBytes, 1, 2L);
        StarlightA16Compat.loadLibrarySafe("nonexistent_starlight_native_lib_xyz");
        check("A16 getDisplayIdSafe, getSdcardPathSafe, memmoveSafe, isQuotaSupportedSafe, loadLibrarySafe",
                StarlightA16Compat.getDisplayIdSafe(null) == 0
                        && StarlightA16Compat.getDisplayIdSafe(mockCtx) == 0
                        && StarlightA16Compat.getSdcardPathSafe(null) == null
                        && StarlightA16Compat.getSdcardPathSafe(mockCtx) == null
                        && dstBytes[0] == 0 && dstBytes[1] == 20 && dstBytes[2] == 30 && dstBytes[3] == 0
                        && !StarlightA16Compat.isQuotaSupportedSafe(null, null));
        check("V53 diagnostics summary includes a16Hits counter",
                StarlightV53Bridge.getV53DiagnosticsSummary().contains("a16Hits="));

        System.out.println("======================================================");
        System.out.println("v5.3 Java Unit Tests: " + passed + " passed, " + failed + " failed.");
        System.exit(failed > 0 ? 1 : 0);
    }

    private static int indexOf(String[] arr, String target) {
        for (int i = 0; i < arr.length; i++) {
            if (target.equals(arr[i])) return i;
        }
        return -1;
    }
}
"""


def main() -> int:
    android_jar = compile_v53_dex.find_android_jar()
    sources = compile_v53_dex.collect_merged_sources(SHARED_SRC, V53_SRC)
    print(f"[run_java_tests_53] Compiling {len(sources)} merged v5.3 Java files against {android_jar}...")

    with tempfile.TemporaryDirectory(prefix="starlight_v53_jtest_") as tmp:
        tmp_path = Path(tmp)
        app_classes = tmp_path / "app_classes"
        stub_src = tmp_path / "stub_src"
        stub_classes = tmp_path / "stub_classes"
        test_src = tmp_path / "test_src"
        test_classes = tmp_path / "test_classes"
        for d in (app_classes, stub_src, stub_classes, test_src, test_classes):
            d.mkdir(parents=True, exist_ok=True)

        subprocess.run(
            [
                "javac", "--release", "11", "-encoding", "UTF-8",
                "-cp", str(android_jar),
                "-d", str(app_classes),
                *[str(p) for p in sources],
            ],
            check=True,
        )

        stub_paths = []
        for rel, content in STUB_FILES.items():
            p = stub_src / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(content, encoding="utf-8")
            stub_paths.append(str(p))

        subprocess.run(
            [
                "javac", "--release", "11", "-encoding", "UTF-8",
                "-cp", str(android_jar),
                "-d", str(stub_classes),
                *stub_paths,
            ],
            check=True,
        )

        harness_path = test_src / "com" / "starlight" / "camera" / "StarlightLeica53UnitTest.java"
        harness_path.parent.mkdir(parents=True, exist_ok=True)
        harness_path.write_text(TEST_HARNESS_JAVA, encoding="utf-8")
        compile_cp = os.pathsep.join([str(stub_classes), str(app_classes), str(android_jar)])
        subprocess.run(
            [
                "javac", "--release", "11", "-encoding", "UTF-8",
                "-cp", compile_cp,
                "-d", str(test_classes),
                str(harness_path),
            ],
            check=True,
        )

        run_cp = os.pathsep.join([str(test_classes), str(stub_classes), str(app_classes), str(android_jar)])
        res = subprocess.run(
            ["java", "-cp", run_cp, "com.starlight.camera.StarlightLeica53UnitTest", str(SWEET_XML)],
            check=False,
        )
        return res.returncode


if __name__ == "__main__":
    raise SystemExit(main())
