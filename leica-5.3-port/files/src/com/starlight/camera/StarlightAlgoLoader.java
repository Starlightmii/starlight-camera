package com.starlight.camera;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * In-APK Xiaomi V14 Algorithm Engine Preloader for Starlight Leica Camera v5.3 AOSP (ColorOS 17).
 *
 * Why this exists:
 *   On ColorOS 17 (sweetin), overlaying /vendor/lib64 in KernelSU post-fs-data.sh can freeze boot,
 *   while omitting /vendor/lib64/libmialgoengine.so causes libcamera_algoup_jni.xiaomi.so to fail
 *   with "open libmialgoengine.so failed!" and breaks Photo save, Portrait, Night, Beauty, and
 *   64/108MP capture.
 *
 * How this solves both permanently with zero /vendor overlay:
 *   1. All sweet V14 algo libraries are bundled uncompressed (ZIP_STORED, 4K-aligned) directly
 *      inside the APK's lib/arm64-v8a/ directory.
 *   2. At Application startup (before MiCameraAlgo loads libcamera_algoup_jni.xiaomi.so), this
 *      loader preloads the dependency chain in topological order from ApplicationInfo.nativeLibraryDir.
 *   3. Because libcamera_algoup_jni.xiaomi.so is ELF-redirected from "/vendor/lib64/libmialgoengine.so"
 *      to "libmialgoengine.so", Android's linker resolves it directly to the already-loaded in-APK
 *      library inside the app's namespace.
 *
 * Credits: Starlight.
 */
public final class StarlightAlgoLoader {
    /**
     * Topological load order: leaf models/shims first, libmialgoengine.so after its deps,
     * followed by optional MIUI JNI/postproc bridge libs.
     */
    static final String[] PRELOAD_ORDER = {
            "libgui_shim_miuicamera.so",
            "libdmabufheap.so",
            "libion.so",
            "lib_sr_models.so",
            "libsdk_sr.so",
            "librelight_only.so",
            "libbeauty_face_interface.so",
            "libmialgo_ie_capture.so",
            "libmiai_portraitsupernight.so",
            "libmialgoengine.so",
            "libmicampostproc_client.so",
            "libcamera_mianode_jni.xiaomi.so",
            "libcamera_algoup_jni.xiaomi.so"
    };

    private static final String[] SYSTEM_ALGO_CANDIDATES = {
            "/vendor/lib64/libmialgoengine.so",
            "/system/vendor/lib64/libmialgoengine.so",
            "/odm/lib64/libmialgoengine.so"
    };

    private static volatile boolean sInitialized = false;
    private static volatile boolean sAlgoEngineReady = false;
    private static volatile boolean sJniBridgeReady = false;
    private static volatile String sNativeLibDir = "";
    private static volatile String sAlgoSource = "not-loaded";
    private static volatile String sLastError = "";
    private static volatile List<String> sLoadedLibs = Collections.emptyList();
    private static volatile List<String> sFailedLibs = Collections.emptyList();

    private StarlightAlgoLoader() {
    }

    /**
     * Preloads bundled Xiaomi V14 algo engine libraries from the app's nativeLibraryDir.
     * Safe to invoke multiple times; executes once per process.
     */
    public static void init(Context context) {
        if (sInitialized) {
            return;
        }
        synchronized (StarlightAlgoLoader.class) {
            if (sInitialized) {
                return;
            }
            sInitialized = true;
            String libDir = resolveNativeLibDir(context);
            String apkPath = resolveSourceApkPath(context);
            sNativeLibDir = libDir == null ? "" : libDir;
            Set<String> bundledInApk = listBundledArm64Libs(apkPath);

            List<String> loaded = new ArrayList<>();
            List<String> failed = new ArrayList<>();
            boolean engineLoaded = false;
            boolean jniBridgeLoaded = false;

            // Topological preload: supports BOTH extracted nativeLibraryDir AND extractNativeLibs="false"
            // (where Android's linker maps uncompressed 4K-aligned lib/arm64-v8a/*.so directly from APK!)
            for (String soName : PRELOAD_ORDER) {
                File candidate = sNativeLibDir.isEmpty() ? null : new File(sNativeLibDir, soName);
                boolean hasExtracted = candidate != null && candidate.isFile() && candidate.length() >= 64L;
                boolean hasInApk = bundledInApk.contains(soName);
                if (!hasExtracted && !hasInApk) {
                    continue;
                }
                try {
                    if (hasExtracted) {
                        System.load(candidate.getAbsolutePath());
                        loaded.add(soName);
                        if ("libmialgoengine.so".equals(soName)) {
                            engineLoaded = true;
                            sAlgoSource = "in-apk:" + candidate.getAbsolutePath();
                        } else if ("libcamera_algoup_jni.xiaomi.so".equals(soName)) {
                            jniBridgeLoaded = true;
                        }
                    } else {
                        String baseName = toLoadLibraryName(soName);
                        System.loadLibrary(baseName);
                        loaded.add(soName + "(zip)");
                        if ("libmialgoengine.so".equals(soName)) {
                            engineLoaded = true;
                            sAlgoSource = "apk-zip:" + soName;
                        } else if ("libcamera_algoup_jni.xiaomi.so".equals(soName)) {
                            jniBridgeLoaded = true;
                        }
                    }
                } catch (Throwable t) {
                    String msg = soName + "(" + t.getClass().getSimpleName() + ": " + t.getMessage() + ")";
                    failed.add(msg);
                    if ("libmialgoengine.so".equals(soName) || "libcamera_algoup_jni.xiaomi.so".equals(soName)) {
                        sLastError = msg;
                    }
                    StarlightLogger.w("ALGO", "Preload failed for " + msg);
                }
            }

            // Fallback: try System.loadLibrary("mialgoengine") even if sourceDir wasn't readable
            if (!engineLoaded) {
                try {
                    System.loadLibrary("mialgoengine");
                    engineLoaded = true;
                    loaded.add("libmialgoengine.so(zip)");
                    sAlgoSource = "apk-zip:libmialgoengine.so";
                } catch (Throwable t) {
                    if (sLastError.isEmpty()) {
                        sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
                    }
                }
            }

            // Final check: stock vendor lib on disk if device already ships it
            if (!engineLoaded) {
                for (String sysPath : SYSTEM_ALGO_CANDIDATES) {
                    File f = new File(sysPath);
                    if (f.isFile() && f.canRead() && f.length() > 1024L) {
                        engineLoaded = true;
                        sAlgoSource = "system:" + sysPath;
                        break;
                    }
                }
            }

            // Verify JNI bridge is also linkable (prevents /data/app namespace UnsatisfiedLinkError!)
            if (engineLoaded && !jniBridgeLoaded) {
                try {
                    System.loadLibrary("camera_algoup_jni.xiaomi");
                    jniBridgeLoaded = true;
                    loaded.add("libcamera_algoup_jni.xiaomi.so(zip)");
                } catch (Throwable t) {
                    sLastError = "libcamera_algoup_jni.xiaomi.so(" + t.getClass().getSimpleName()
                            + ": " + t.getMessage() + ")";
                    failed.add(sLastError);
                    StarlightLogger.w("ALGO", "JNI bridge unavailable -> direct-JPEG fallback active: " + sLastError);
                }
            }

            sLoadedLibs = Collections.unmodifiableList(loaded);
            sFailedLibs = Collections.unmodifiableList(failed);
            sJniBridgeReady = jniBridgeLoaded;
            sAlgoEngineReady = engineLoaded && jniBridgeLoaded;

            StarlightLogger.i("ALGO", "StarlightAlgoLoader init done: ready=" + sAlgoEngineReady
                    + " engine=" + engineLoaded
                    + " jni=" + jniBridgeLoaded
                    + " source=" + sAlgoSource
                    + " bundledArm64=" + bundledInApk.size()
                    + " loaded=" + loaded.size()
                    + " failed=" + failed.size()
                    + (sLastError.isEmpty() ? "" : " lastErr=" + sLastError));
        }
    }

    static String toLoadLibraryName(String soName) {
        if (soName == null) return "";
        String s = soName;
        if (s.startsWith("lib")) {
            s = s.substring(3);
        }
        if (s.endsWith(".so")) {
            s = s.substring(0, s.length() - 3);
        }
        return s;
    }

    private static String resolveNativeLibDir(Context context) {
        if (context == null) {
            return null;
        }
        try {
            ApplicationInfo info = context.getApplicationInfo();
            if (info != null && info.nativeLibraryDir != null && !info.nativeLibraryDir.isEmpty()) {
                return info.nativeLibraryDir;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String resolveSourceApkPath(Context context) {
        if (context == null) {
            return null;
        }
        try {
            ApplicationInfo info = context.getApplicationInfo();
            if (info != null && info.sourceDir != null && !info.sourceDir.isEmpty()) {
                return info.sourceDir;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Set<String> listBundledArm64Libs(String apkPath) {
        Set<String> result = new HashSet<>();
        if (apkPath == null || apkPath.isEmpty()) {
            return result;
        }
        File apkFile = new File(apkPath);
        if (!apkFile.isFile() || !apkFile.canRead()) {
            return result;
        }
        try (ZipFile zf = new ZipFile(apkFile)) {
            for (String soName : PRELOAD_ORDER) {
                ZipEntry e = zf.getEntry("lib/arm64-v8a/" + soName);
                if (e != null && e.getSize() >= 64L) {
                    result.add(soName);
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    /**
     * Records a runtime MiCameraAlgo failure so diagnostics can surface it and callers can
     * degrade gracefully instead of crashing the camera process.
     */
    public static void recordRuntimeAlgoError(String stage, Throwable error) {
        String msg = (stage == null ? "algo" : stage) + ": "
                + (error == null ? "unknown" : error.getClass().getSimpleName() + ": " + error.getMessage());
        sLastError = msg;
        if (error instanceof LinkageError) {
            sAlgoEngineReady = false;
            sJniBridgeReady = false;
        }
        StarlightLogger.w("ALGO", "Runtime algo error recorded -> " + msg);
    }

    public static boolean isAlgoEngineReady() {
        return sAlgoEngineReady;
    }

    public static boolean isJniBridgeReady() {
        return sJniBridgeReady;
    }

    public static boolean isInitialized() {
        return sInitialized;
    }

    public static String getAlgoSource() {
        return sAlgoSource;
    }

    public static String getNativeLibDir() {
        return sNativeLibDir;
    }

    public static String getLastError() {
        return sLastError;
    }

    public static int getLoadedCount() {
        return sLoadedLibs.size();
    }

    public static int getFailedCount() {
        return sFailedLibs.size();
    }

    public static List<String> getLoadedLibs() {
        return sLoadedLibs;
    }

    public static List<String> getFailedLibs() {
        return sFailedLibs;
    }

    public static String getDiagnosticsSummary() {
        StringBuilder sb = new StringBuilder();
        sb.append(sAlgoEngineReady ? "READY" : "FALLBACK");
        sb.append(" (").append(sAlgoSource).append(", loaded=").append(sLoadedLibs.size());
        if (!sFailedLibs.isEmpty()) {
            sb.append(", failed=").append(sFailedLibs.size());
        }
        sb.append(")");
        if (!sLastError.isEmpty() && !sAlgoEngineReady) {
            sb.append(" [").append(sLastError).append("]");
        }
        return sb.toString();
    }

    /** Package-private test reset helper. */
    static void resetForTest() {
        synchronized (StarlightAlgoLoader.class) {
            sInitialized = false;
            sAlgoEngineReady = false;
            sJniBridgeReady = false;
            sNativeLibDir = "";
            sAlgoSource = "not-loaded";
            sLastError = "";
            sLoadedLibs = Collections.emptyList();
            sFailedLibs = Collections.emptyList();
        }
    }
}
