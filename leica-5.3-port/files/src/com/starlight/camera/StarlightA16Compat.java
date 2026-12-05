package com.starlight.camera;

import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.InputConfiguration;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.MemoryFile;
import android.os.MessageQueue;
import android.os.Process;
import android.os.UserHandle;
import android.app.usage.StorageStatsManager;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Size;
import android.view.Display;
import android.view.InputEvent;
import android.view.Surface;
import android.view.View;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileReader;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Android 16 / 17 (ColorOS 17) Hidden-API Compatibility Bridge for Starlight Leica Camera v5.3 AOSP.
 *
 * Leica v5.3 AOSP is compiled against Android 11 (SDK 30) and directly invokes removed/restricted
 * internal framework APIs on Android 16/17 — most critically
 * {@code CameraMetadataNative.setupGlobalVendorTagDescriptor()} inside
 * {@code Camera2CompatAdapterRole.init()} during {@code attachBaseContext()}, which crashes the
 * process with {@code NoSuchMethodError} before the UI even builds.
 *
 * Every method in this class uses cached safe reflection with public Android SDK fallbacks and
 * catches {@link Throwable} (including {@link NoSuchMethodError}, {@link NoClassDefFoundError},
 * {@link IllegalAccessError}, and {@link ClassCastException}) so v5.3 runs cleanly on Android 15–17.
 *
 * Credits: Starlight.
 */
public final class StarlightA16Compat {
    private static final String TAG = "A16_COMPAT";
    private static final AtomicInteger sCompatHits = new AtomicInteger(0);
    private static final AtomicInteger sFallbackHits = new AtomicInteger(0);

    private static volatile boolean sVendorTagChecked = false;
    private static volatile Method sSetupVendorTagMethod = null;
    private static volatile boolean sSurfaceUtilsChecked = false;
    private static volatile Method sGetSurfaceSizeMethod = null;
    private static volatile Method sGetSurfaceFormatMethod = null;
    private static volatile Method sIsSurfaceHwEncMethod = null;
    private static volatile boolean sMetaMethodsChecked = false;
    private static volatile Method sMetaGetResultMethod = null;
    private static volatile Method sMetaSetReqMethod = null;
    private static volatile Method sMetaSetResMethod = null;
    private static volatile boolean sAudioSystemChecked = false;
    private static volatile Method sAudioSystemSetParams = null;
    private static volatile boolean sStreamMapLogged = false;
    private static volatile boolean sStreamMapFallbackLogged = false;

    private StarlightA16Compat() {
    }

    // -------------------------------------------------------------------------
    // 1. Camera2 Hidden-API Guards
    // -------------------------------------------------------------------------

    /**
     * Safe replacement for removed {@code CameraMetadataNative.setupGlobalVendorTagDescriptor()}.
     * On Android 14–17, CameraManager initializes global vendor tags automatically; invoking the
     * removed static method directly throws {@link NoSuchMethodError} in attachBaseContext().
     */
    public static void setupGlobalVendorTagDescriptorSafe() {
        sCompatHits.incrementAndGet();
        if (!sVendorTagChecked) {
            sVendorTagChecked = true;
            try {
                Class<?> cls = Class.forName("android.hardware.camera2.impl.CameraMetadataNative");
                Method m = cls.getDeclaredMethod("setupGlobalVendorTagDescriptor");
                m.setAccessible(true);
                sSetupVendorTagMethod = m;
            } catch (Throwable t) {
                sSetupVendorTagMethod = null;
                sFallbackHits.incrementAndGet();
                StarlightLogger.i(TAG, "setupGlobalVendorTagDescriptor removed on this Android framework -> safe no-op");
            }
        }
        Method m = sSetupVendorTagMethod;
        if (m != null) {
            try {
                m.invoke(null);
            } catch (Throwable t) {
                sFallbackHits.incrementAndGet();
                StarlightLogger.w(TAG, "setupGlobalVendorTagDescriptor invoke fallback: " + t.getMessage());
            }
        }
    }

    public static Object getCameraCharacteristicsNativeCopySafe(CameraCharacteristics cc) {
        sCompatHits.incrementAndGet();
        if (cc == null) return null;
        try {
            Method m = cc.getClass().getMethod("getNativeCopy");
            return m.invoke(cc);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            return null;
        }
    }

    public static Object getCaptureRequestNativeCopySafe(CaptureRequest req) {
        sCompatHits.incrementAndGet();
        if (req == null) return null;
        try {
            Method m = req.getClass().getMethod("getNativeCopy");
            return m.invoke(req);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            return null;
        }
    }

    public static boolean containsTargetSafe(CaptureRequest req, Surface surface) {
        sCompatHits.incrementAndGet();
        return StarlightHalGuard.containsTarget(req, surface);
    }

    public static String getLogicalCameraIdSafe(CaptureRequest req) {
        sCompatHits.incrementAndGet();
        if (req == null) return "0";
        try {
            Method m = req.getClass().getMethod("getLogicalCameraId");
            Object res = m.invoke(req);
            if (res instanceof String) {
                return (String) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return "0";
    }

    @SuppressWarnings("unchecked")
    public static Collection<Surface> getTargetsSafe(CaptureRequest req) {
        sCompatHits.incrementAndGet();
        if (req == null) return Collections.emptyList();
        try {
            Method m = req.getClass().getMethod("getTargets");
            Object res = m.invoke(req);
            if (res instanceof Collection) {
                return (Collection<Surface>) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return Collections.emptyList();
    }

    public static void setPartOfCHSRequestListSafe(CaptureRequest.Builder builder, boolean partOf) {
        sCompatHits.incrementAndGet();
        if (builder == null) return;
        try {
            Method m = builder.getClass().getMethod("setPartOfCHSRequestList", boolean.class);
            m.invoke(builder, partOf);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
    }

    public static CaptureRequest.Builder createCaptureRequestBuilderSafe(
            Object nativeMeta,
            boolean reprocess,
            int reprocessSessionId,
            String logicalCameraId,
            Set<String> physicalCameraIdSet) {
        sCompatHits.incrementAndGet();
        if (nativeMeta == null) return null;
        try {
            Object built = invokeDynamicCaptureRequestBuilderCtor(
                    CaptureRequest.Builder.class.getDeclaredConstructors(),
                    nativeMeta,
                    reprocess,
                    reprocessSessionId,
                    logicalCameraId,
                    physicalCameraIdSet);
            if (built instanceof CaptureRequest.Builder) {
                return (CaptureRequest.Builder) built;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            StarlightLogger.w(TAG, "CaptureRequest.Builder hidden ctor fallback: " + t.getClass().getSimpleName());
        }
        return null;
    }

    static Object invokeDynamicCaptureRequestBuilderCtor(
            Constructor<?>[] ctors,
            Object nativeMeta,
            boolean reprocess,
            int reprocessSessionId,
            String logicalCameraId,
            Set<String> physicalCameraIdSet) {
        if (ctors == null || nativeMeta == null) return null;
        for (Constructor<?> ctor : ctors) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length < 4) continue;
            if (!params[0].isInstance(nativeMeta)) continue;
            Object[] args = new Object[params.length];
            boolean ok = true;
            boolean usedBool = false;
            boolean usedInt = false;
            boolean usedStr = false;
            boolean usedSet = false;
            for (int i = 0; i < params.length; i++) {
                Class<?> p = params[i];
                if (i == 0) {
                    args[i] = nativeMeta;
                } else if (p == boolean.class || p == Boolean.class) {
                    args[i] = usedBool ? Boolean.FALSE : Boolean.valueOf(reprocess);
                    usedBool = true;
                } else if (p == int.class || p == Integer.class) {
                    args[i] = usedInt ? Integer.valueOf(0) : Integer.valueOf(reprocessSessionId);
                    usedInt = true;
                } else if (p == String.class) {
                    args[i] = usedStr ? null : logicalCameraId;
                    usedStr = true;
                } else if (Set.class.isAssignableFrom(p)) {
                    args[i] = usedSet ? Collections.emptySet() : physicalCameraIdSet;
                    usedSet = true;
                } else if (!p.isPrimitive()) {
                    args[i] = null;
                } else if (p == long.class) {
                    args[i] = Long.valueOf(0L);
                } else {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            try {
                ctor.setAccessible(true);
                return ctor.newInstance(args);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /**
     * Dynamic Android 11–17 replacement for {@code CameraConstructCompat.getStreamConfigurationMap(...)}.
     *
     * Leica v5.3 hardcodes Android 11's 15-arg {@link StreamConfigurationMap} constructor via reflection,
     * which throws {@link NoSuchMethodException} on Android 14/15/16/17 (where jpegR / heicUltraHDR /
     * additional stream configuration triplets expanded the constructor to 18, 21, or 24+ arguments),
     * leaving {@code CameraCapabilities} with a {@code null} map and crashing
     * {@code PictureSizeManager.initializeBase} with
     * {@code IllegalArgumentException: The supported picture size list return from hal is null!}.
     */
    public static StreamConfigurationMap createStreamConfigurationMapSafe(
            Object configurations,
            Object minFrameDurations,
            Object stallDurations,
            Object depthConfigurations,
            Object depthMinFrameDurations,
            Object depthStallDurations,
            Object dynamicDepthConfigurations,
            Object dynamicDepthMinFrameDurations,
            Object dynamicDepthStallDurations,
            Object heicConfigurations,
            Object heicMinFrameDurations,
            Object heicStallDurations,
            Object highSpeedVideoConfigurations,
            Object inputOutputFormatsMap,
            boolean listHighResolution) {
        sCompatHits.incrementAndGet();
        if (configurations == null) {
            sFallbackHits.incrementAndGet();
            return null;
        }
        try {
            Object built = invokeDynamicStreamConfigCtor(
                    StreamConfigurationMap.class.getDeclaredConstructors(),
                    configurations,
                    minFrameDurations,
                    stallDurations,
                    depthConfigurations,
                    depthMinFrameDurations,
                    depthStallDurations,
                    dynamicDepthConfigurations,
                    dynamicDepthMinFrameDurations,
                    dynamicDepthStallDurations,
                    heicConfigurations,
                    heicMinFrameDurations,
                    heicStallDurations,
                    highSpeedVideoConfigurations,
                    inputOutputFormatsMap,
                    listHighResolution);
            if (built instanceof StreamConfigurationMap) {
                return (StreamConfigurationMap) built;
            }
        } catch (Throwable t) {
            StarlightLogger.w(TAG, "StreamConfigurationMap dynamic ctor error: " + t.getClass().getSimpleName());
        }
        sFallbackHits.incrementAndGet();
        return null;
    }

    static Object invokeDynamicStreamConfigCtor(
            Constructor<?>[] ctors,
            Object configurations,
            Object minFrameDurations,
            Object stallDurations,
            Object depthConfigurations,
            Object depthMinFrameDurations,
            Object depthStallDurations,
            Object dynamicDepthConfigurations,
            Object dynamicDepthMinFrameDurations,
            Object dynamicDepthStallDurations,
            Object heicConfigurations,
            Object heicMinFrameDurations,
            Object heicStallDurations,
            Object highSpeedVideoConfigurations,
            Object inputOutputFormatsMap,
            boolean listHighResolution) {
        if (ctors == null || configurations == null) return null;
        Object[] cfgSlots = new Object[] {
                configurations,
                depthConfigurations,
                dynamicDepthConfigurations,
                heicConfigurations
        };
        Object[] durSlots = new Object[] {
                minFrameDurations,
                stallDurations,
                depthMinFrameDurations,
                depthStallDurations,
                dynamicDepthMinFrameDurations,
                dynamicDepthStallDurations,
                heicMinFrameDurations,
                heicStallDurations
        };

        // Pick the richest constructor matching StreamConfigurationMap's parameter families
        Constructor<?> bestCtor = null;
        Object[] bestArgs = null;
        int bestScore = -1;

        for (Constructor<?> ctor : ctors) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length < 3) continue;
            Object[] args = new Object[params.length];
            int cfgIdx = 0;
            int durIdx = 0;
            boolean usedHighSpeed = false;
            boolean usedReprocess = false;
            boolean usedBool = false;
            boolean matchedAnyCfg = false;
            boolean compatible = true;

            for (int i = 0; i < params.length; i++) {
                Class<?> p = params[i];
                String name = p.getName();
                if (p.isArray() && p.getComponentType() != null) {
                    String compName = p.getComponentType().getName();
                    if (compName.endsWith("StreamConfiguration") && !compName.endsWith("Duration")) {
                        Object val = (cfgIdx < cfgSlots.length) ? cfgSlots[cfgIdx] : null;
                        if (val != null && !p.isInstance(val)) {
                            compatible = false;
                            break;
                        }
                        args[i] = val;
                        cfgIdx++;
                        matchedAnyCfg = true;
                    } else if (compName.endsWith("StreamConfigurationDuration")) {
                        Object val = (durIdx < durSlots.length) ? durSlots[durIdx] : null;
                        if (val != null && !p.isInstance(val)) {
                            compatible = false;
                            break;
                        }
                        args[i] = val;
                        durIdx++;
                    } else if (compName.endsWith("HighSpeedVideoConfiguration")) {
                        Object val = usedHighSpeed ? null : highSpeedVideoConfigurations;
                        if (val != null && !p.isInstance(val)) {
                            compatible = false;
                            break;
                        }
                        args[i] = val;
                        usedHighSpeed = true;
                    } else {
                        // Future Android 16/17 array parameter (e.g., extra format configs) -> null
                        args[i] = null;
                    }
                } else if (name.endsWith("ReprocessFormatsMap")) {
                    Object val = usedReprocess ? null : inputOutputFormatsMap;
                    if (val != null && !p.isInstance(val)) {
                        compatible = false;
                        break;
                    }
                    args[i] = val;
                    usedReprocess = true;
                } else if (p == boolean.class || p == Boolean.class) {
                    args[i] = usedBool ? Boolean.FALSE : Boolean.valueOf(listHighResolution);
                    usedBool = true;
                } else if (p == int.class || p == Integer.class) {
                    args[i] = Integer.valueOf(0);
                } else if (p == long.class || p == Long.class) {
                    args[i] = Long.valueOf(0L);
                } else if (!p.isPrimitive()) {
                    args[i] = null;
                } else {
                    compatible = false;
                    break;
                }
            }

            if (!compatible || !matchedAnyCfg) continue;
            int score = params.length
                    + (usedHighSpeed ? 20 : 0)
                    + (usedReprocess ? 20 : 0)
                    + (usedBool ? 10 : 0)
                    + (params.length == 15 ? 5 : 0);
            if (score > bestScore) {
                bestScore = score;
                bestCtor = ctor;
                bestArgs = args;
            }
        }

        if (bestCtor != null && bestArgs != null) {
            try {
                bestCtor.setAccessible(true);
                Object result = bestCtor.newInstance(bestArgs);
                if (result != null) {
                    if (!sStreamMapLogged) {
                        sStreamMapLogged = true;
                        StarlightLogger.i(TAG, "Constructed StreamConfigurationMap via dynamic "
                                + bestCtor.getParameterTypes().length + "-arg ctor");
                    }
                    return result;
                }
            } catch (Throwable t) {
                StarlightLogger.w(TAG, "StreamConfigurationMap " + bestCtor.getParameterTypes().length
                        + "-arg ctor failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
            }
        }
        return null;
    }

    /**
     * Guaranteed non-null HAL fallback for {@code CameraCapabilities.getStreamConfigurationMap(int)}.
     *
     * Even if reflective {@link StreamConfigurationMap} construction is blocked by hidden-API policy
     * or returns a map with empty JPEG sizes on ColorOS 17 / Android 16+, falls back directly to
     * {@link CameraCharacteristics#SCALER_STREAM_CONFIGURATION_MAP} from the HAL so
     * {@code PictureSizeManager.initializeBase} never throws an {@link IllegalArgumentException}.
     */
    public static StreamConfigurationMap ensureStreamConfigurationMapSafe(
            StreamConfigurationMap candidate,
            CameraCharacteristics characteristics) {
        sCompatHits.incrementAndGet();
        if (isUsableStreamConfigMap(candidate)) {
            return candidate;
        }
        if (characteristics != null) {
            try {
                StreamConfigurationMap halMap = characteristics.get(
                        CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (halMap != null) {
                    sFallbackHits.incrementAndGet();
                    if (!sStreamMapFallbackLogged) {
                        sStreamMapFallbackLogged = true;
                        StarlightLogger.i(TAG, "Using direct HAL SCALER_STREAM_CONFIGURATION_MAP fallback");
                    }
                    return halMap;
                }
            } catch (Throwable t) {
                StarlightLogger.w(TAG, "HAL SCALER_STREAM_CONFIGURATION_MAP read error: " + t.getMessage());
            }
        }
        return candidate;
    }

    private static boolean isUsableStreamConfigMap(StreamConfigurationMap map) {
        if (map == null) return false;
        try {
            Size[] jpegSizes = map.getOutputSizes(ImageFormat.JPEG);
            if (jpegSizes != null && jpegSizes.length > 0) {
                return true;
            }
            int[] formats = map.getOutputFormats();
            return formats != null && formats.length > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Dynamic Android 11–17 replacement for {@code ICustomCaptureResult.toTotalCaptureResult(...)}.
     *
     * Stock v5.3 hardcodes 11-arg/8-arg {@code CaptureResultExtras} constructors (which expanded to
     * 12 args on Android 14–16 with {@code hasReadoutTimestamp}) and blindly assumes an 8-arg
     * {@code TotalCaptureResult} constructor, causing {@code null capture result!} on photo capture.
     */
    public static TotalCaptureResult createTotalCaptureResultSafe(
            Object customCaptureResult,
            int sessionId,
            boolean preferPhysical) {
        sCompatHits.incrementAndGet();
        if (customCaptureResult == null) return null;
        try {
            Class<?> customCls = customCaptureResult.getClass();
            int sequenceId = ((Integer) customCls.getMethod("getSequenceId").invoke(customCaptureResult)).intValue();
            long frameNumber = ((Long) customCls.getMethod("getFrameNumber").invoke(customCaptureResult)).longValue();
            CaptureRequest request = (CaptureRequest) customCls.getMethod("getRequest").invoke(customCaptureResult);
            Object rawMeta = null;
            if (preferPhysical) {
                rawMeta = customCls.getMethod("getMainPhysicalResult").invoke(customCaptureResult);
            }
            if (rawMeta == null) {
                rawMeta = customCls.getMethod("getResults").invoke(customCaptureResult);
            }
            if (rawMeta == null) return null;

            Object metaCopy = copyCameraMetadataNativeSafe(rawMeta);
            if (metaCopy == null) {
                metaCopy = rawMeta;
            }

            String logicalCameraId = getLogicalCameraIdSafe(request);
            Object extras = constructCaptureResultExtrasSafe(sequenceId, frameNumber);
            Object physicalArray = null;
            try {
                Class<?> physCls = Class.forName("android.hardware.camera2.impl.PhysicalCaptureResultInfo");
                physicalArray = Array.newInstance(physCls, 0);
            } catch (Throwable ignored) {
            }

            Object built = invokeDynamicTotalCaptureResultCtor(
                    TotalCaptureResult.class.getDeclaredConstructors(),
                    logicalCameraId,
                    metaCopy,
                    request,
                    extras,
                    sequenceId,
                    frameNumber,
                    sessionId,
                    physicalArray);
            if (built instanceof TotalCaptureResult) {
                return (TotalCaptureResult) built;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            StarlightLogger.w(TAG, "TotalCaptureResult dynamic ctor fallback: " + t.getClass().getSimpleName());
        }
        return null;
    }

    private static Object copyCameraMetadataNativeSafe(Object srcMeta) {
        if (srcMeta == null) return null;
        try {
            Class<?> metaCls = Class.forName("android.hardware.camera2.impl.CameraMetadataNative");
            Constructor<?> copyCtor = metaCls.getDeclaredConstructor(metaCls);
            copyCtor.setAccessible(true);
            return copyCtor.newInstance(srcMeta);
        } catch (Throwable ignored) {
            return srcMeta;
        }
    }

    private static Object constructCaptureResultExtrasSafe(int sequenceId, long frameNumber) {
        try {
            Class<?> extrasCls = Class.forName("android.hardware.camera2.impl.CaptureResultExtras");
            return invokeDynamicCaptureResultExtrasCtor(extrasCls.getDeclaredConstructors(), sequenceId, frameNumber);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Object invokeDynamicCaptureResultExtrasCtor(
            Constructor<?>[] ctors, int sequenceId, long frameNumber) {
        if (ctors == null) return null;
        Constructor<?> best = null;
        Object[] bestArgs = null;
        for (Constructor<?> ctor : ctors) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length < 5) continue;
            Object[] args = new Object[params.length];
            boolean usedFirstInt = false;
            boolean usedFirstLong = false;
            boolean ok = true;
            for (int i = 0; i < params.length; i++) {
                Class<?> p = params[i];
                if (p == int.class || p == Integer.class) {
                    args[i] = usedFirstInt ? Integer.valueOf(0) : Integer.valueOf(sequenceId);
                    usedFirstInt = true;
                } else if (p == long.class || p == Long.class) {
                    args[i] = usedFirstLong ? Long.valueOf(0L) : Long.valueOf(frameNumber);
                    usedFirstLong = true;
                } else if (p == boolean.class || p == Boolean.class) {
                    args[i] = Boolean.FALSE;
                } else if (!p.isPrimitive()) {
                    args[i] = null;
                } else {
                    ok = false;
                    break;
                }
            }
            if (!ok) continue;
            if (best == null || params.length > best.getParameterTypes().length) {
                best = ctor;
                bestArgs = args;
            }
        }
        if (best != null && bestArgs != null) {
            try {
                best.setAccessible(true);
                return best.newInstance(bestArgs);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    static Object invokeDynamicTotalCaptureResultCtor(
            Constructor<?>[] ctors,
            String logicalCameraId,
            Object metaCopy,
            CaptureRequest request,
            Object extras,
            int sequenceId,
            long frameNumber,
            int sessionId,
            Object physicalArray) {
        if (ctors == null || metaCopy == null) return null;
        // Prefer constructors with most parameters (full metadata + sessionId + physicalArray)
        Constructor<?>[] sorted = ctors.clone();
        java.util.Arrays.sort(sorted, new java.util.Comparator<Constructor<?>>() {
            @Override
            public int compare(Constructor<?> a, Constructor<?> b) {
                return Integer.compare(b.getParameterTypes().length, a.getParameterTypes().length);
            }
        });
        for (Constructor<?> ctor : sorted) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length < 3) continue;
            Object[] args = new Object[params.length];
            boolean ok = true;
            boolean usedStr = false;
            boolean usedMeta = false;
            boolean usedReq = false;
            boolean usedExtras = false;
            int intCount = 0;
            boolean usedLong = false;
            for (int i = 0; i < params.length; i++) {
                Class<?> p = params[i];
                String name = p.getName();
                if (p == String.class) {
                    args[i] = usedStr ? null : logicalCameraId;
                    usedStr = true;
                } else if (p.isInstance(metaCopy) && !usedMeta) {
                    args[i] = metaCopy;
                    usedMeta = true;
                } else if (p == CaptureRequest.class) {
                    args[i] = usedReq ? null : request;
                    usedReq = true;
                } else if (name.endsWith("CaptureResultExtras")) {
                    if (extras == null || !p.isInstance(extras)) {
                        ok = false;
                        break;
                    }
                    args[i] = extras;
                    usedExtras = true;
                } else if (List.class.isAssignableFrom(p)) {
                    args[i] = null;
                } else if (p.isArray() && p.getComponentType() != null
                        && p.getComponentType().getName().endsWith("PhysicalCaptureResultInfo")) {
                    args[i] = (physicalArray != null && p.isInstance(physicalArray)) ? physicalArray : null;
                } else if (p == int.class || p == Integer.class) {
                    if (!usedExtras && intCount == 0 && params.length >= 8) {
                        args[i] = Integer.valueOf(sequenceId);
                    } else {
                        args[i] = Integer.valueOf(sessionId);
                    }
                    intCount++;
                } else if (p == long.class || p == Long.class) {
                    args[i] = usedLong ? Long.valueOf(0L) : Long.valueOf(frameNumber);
                    usedLong = true;
                } else if (p == boolean.class || p == Boolean.class) {
                    args[i] = Boolean.FALSE;
                } else if (!p.isPrimitive()) {
                    args[i] = null;
                } else {
                    ok = false;
                    break;
                }
            }
            if (!ok || !usedMeta) continue;
            try {
                ctor.setAccessible(true);
                Object result = ctor.newInstance(args);
                if (result != null) return result;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /**
     * Safe bridge for hidden {@code CameraDevice.createCustomCaptureSession(...)}.
     * Always enforces SAT 0x9002 sanitization and falls back cleanly to public
     * {@link CameraDevice#createCaptureSession(SessionConfiguration)} when hidden API is removed.
     */
    public static void createCustomCaptureSessionSafe(
            CameraDevice device,
            InputConfiguration inputConfig,
            List<OutputConfiguration> outputs,
            int operatingMode,
            CameraCaptureSession.StateCallback callback,
            final Handler handler) throws CameraAccessException {
        sCompatHits.incrementAndGet();
        if (device == null) return;
        int safeMode = StarlightHalGuard.sanitizeOpMode(-1, operatingMode, outputs != null ? outputs.size() : 0);
        try {
            Method m = device.getClass().getMethod(
                    "createCustomCaptureSession",
                    InputConfiguration.class,
                    List.class,
                    int.class,
                    CameraCaptureSession.StateCallback.class,
                    Handler.class);
            m.invoke(device, inputConfig, outputs, safeMode, callback, handler);
            return;
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause();
            if (cause instanceof CameraAccessException) {
                throw (CameraAccessException) cause;
            }
            sFallbackHits.incrementAndGet();
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }

        // Public Android SDK SessionConfiguration fallback (routes through StarlightHalGuard)
        int sessionType = (safeMode == SessionConfiguration.SESSION_HIGH_SPEED)
                ? SessionConfiguration.SESSION_HIGH_SPEED
                : SessionConfiguration.SESSION_REGULAR;
        Executor exec = new Executor() {
            @Override
            public void execute(Runnable command) {
                if (command == null) return;
                if (handler != null) {
                    handler.post(command);
                } else {
                    command.run();
                }
            }
        };
        List<OutputConfiguration> safeOutputs = outputs != null ? outputs : Collections.<OutputConfiguration>emptyList();
        SessionConfiguration cfg = new SessionConfiguration(sessionType, safeOutputs, exec, callback);
        if (inputConfig != null) {
            try {
                cfg.setInputConfiguration(inputConfig);
            } catch (Throwable ignored) {
            }
        }
        StarlightHalGuard.createCaptureSessionSafe(device, cfg);
    }

    /**
     * Safe replacement for internal {@code CameraCaptureSessionImpl.replaceSessionClose()} and
     * {@code CameraConstrainedHighSpeedCaptureSessionImpl.replaceSessionClose()}.
     */
    public static void replaceSessionCloseSafe(Object sessionObj) {
        sCompatHits.incrementAndGet();
        if (sessionObj == null) return;
        try {
            Method m = sessionObj.getClass().getMethod("replaceSessionClose");
            m.invoke(sessionObj);
            return;
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        if (sessionObj instanceof CameraCaptureSession) {
            try {
                ((CameraCaptureSession) sessionObj).close();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Safe replacement for internal {@code CameraDeviceImpl.flush()}.
     */
    public static void flushCameraDeviceSafe(Object deviceObj) throws CameraAccessException {
        sCompatHits.incrementAndGet();
        if (deviceObj == null) return;
        try {
            Method m = deviceObj.getClass().getMethod("flush");
            m.invoke(deviceObj);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause();
            if (cause instanceof CameraAccessException) {
                throw (CameraAccessException) cause;
            }
            sFallbackHits.incrementAndGet();
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
    }

    private static void initMetaMethods() {
        if (sMetaMethodsChecked) return;
        sMetaMethodsChecked = true;
        try {
            Class<?> cls = Class.forName("android.hardware.camera2.impl.CameraMetadataNative");
            try {
                sMetaGetResultMethod = cls.getMethod("get", CaptureResult.Key.class);
            } catch (Throwable ignored) {
            }
            try {
                sMetaSetReqMethod = cls.getMethod("set", CaptureRequest.Key.class, Object.class);
            } catch (Throwable ignored) {
            }
            try {
                sMetaSetResMethod = cls.getMethod("set", CaptureResult.Key.class, Object.class);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    public static Object getNativeMetadataValueSafe(Object metadataNative, CaptureResult.Key<?> key) {
        sCompatHits.incrementAndGet();
        if (metadataNative == null || key == null) return null;
        initMetaMethods();
        try {
            Method m = sMetaGetResultMethod;
            if (m != null) {
                return m.invoke(metadataNative, key);
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return null;
    }

    public static void setNativeMetadataRequestValueSafe(Object metadataNative, CaptureRequest.Key<?> key, Object val) {
        sCompatHits.incrementAndGet();
        if (metadataNative == null || key == null) return;
        initMetaMethods();
        try {
            Method m = sMetaSetReqMethod;
            if (m != null) {
                m.invoke(metadataNative, key, val);
                return;
            }
        } catch (Throwable ignored) {
        }
        sFallbackHits.incrementAndGet();
    }

    public static void setNativeMetadataResultValueSafe(Object metadataNative, CaptureResult.Key<?> key, Object val) {
        sCompatHits.incrementAndGet();
        if (metadataNative == null || key == null) return;
        initMetaMethods();
        try {
            Method m = sMetaSetResMethod;
            if (m != null) {
                m.invoke(metadataNative, key, val);
                return;
            }
        } catch (Throwable ignored) {
        }
        sFallbackHits.incrementAndGet();
    }

    private static void initSurfaceUtils() {
        if (sSurfaceUtilsChecked) return;
        sSurfaceUtilsChecked = true;
        try {
            Class<?> cls = Class.forName("android.hardware.camera2.utils.SurfaceUtils");
            try {
                sGetSurfaceSizeMethod = cls.getMethod("getSurfaceSize", Surface.class);
            } catch (Throwable ignored) {
            }
            try {
                sGetSurfaceFormatMethod = cls.getMethod("getSurfaceFormat", Surface.class);
            } catch (Throwable ignored) {
            }
            try {
                sIsSurfaceHwEncMethod = cls.getMethod("isSurfaceForHwVideoEncoder", Surface.class);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
    }

    public static Size getSurfaceSizeSafe(Surface surface) {
        sCompatHits.incrementAndGet();
        if (surface == null) return new Size(0, 0);
        initSurfaceUtils();
        try {
            Method m = sGetSurfaceSizeMethod;
            if (m != null) {
                Object res = m.invoke(null, surface);
                if (res instanceof Size) {
                    return (Size) res;
                }
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return new Size(0, 0);
    }

    public static int getSurfaceFormatSafe(Surface surface) {
        sCompatHits.incrementAndGet();
        if (surface == null) return 0;
        initSurfaceUtils();
        try {
            Method m = sGetSurfaceFormatMethod;
            if (m != null) {
                Object res = m.invoke(null, surface);
                if (res instanceof Integer) {
                    return (Integer) res;
                }
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return 0;
    }

    public static boolean isSurfaceForHwVideoEncoderSafe(Surface surface) {
        sCompatHits.incrementAndGet();
        if (surface == null) return false;
        initSurfaceUtils();
        try {
            Method m = sIsSurfaceHwEncMethod;
            if (m != null) {
                Object res = m.invoke(null, surface);
                if (res instanceof Boolean) {
                    return (Boolean) res;
                }
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // 2. Non-Camera2 Android 16 / 17 Hidden Framework API Guards
    // -------------------------------------------------------------------------

    public static int setAudioParametersSafe(String keyValuePairs) {
        sCompatHits.incrementAndGet();
        if (keyValuePairs == null) return 0;
        if (!sAudioSystemChecked) {
            sAudioSystemChecked = true;
            try {
                Class<?> cls = Class.forName("android.media.AudioSystem");
                sAudioSystemSetParams = cls.getMethod("setParameters", String.class);
            } catch (Throwable ignored) {
            }
        }
        try {
            Method m = sAudioSystemSetParams;
            if (m != null) {
                Object res = m.invoke(null, keyValuePairs);
                if (res instanceof Integer) {
                    return (Integer) res;
                }
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return 0;
    }

    public static AudioAttributes.Builder setInternalLegacyStreamTypeSafe(
            AudioAttributes.Builder builder, int streamType) {
        sCompatHits.incrementAndGet();
        if (builder == null) return null;
        try {
            Method m = builder.getClass().getMethod("setInternalLegacyStreamType", int.class);
            Object res = m.invoke(builder, streamType);
            if (res instanceof AudioAttributes.Builder) {
                return (AudioAttributes.Builder) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            try {
                return builder.setLegacyStreamType(streamType);
            } catch (Throwable ignored) {
            }
        }
        return builder;
    }

    public static void overrideDurationScaleSafe(ValueAnimator animator, float scale) {
        sCompatHits.incrementAndGet();
        if (animator == null) return;
        try {
            Method m = animator.getClass().getMethod("overrideDurationScale", float.class);
            m.invoke(animator, scale);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
    }

    public static void setTemporaryAutoBrightnessAdjustmentSafe(DisplayManager dm, float adjustment) {
        sCompatHits.incrementAndGet();
        if (dm == null) return;
        try {
            Method m = dm.getClass().getMethod("setTemporaryAutoBrightnessAdjustment", float.class);
            m.invoke(dm, adjustment);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
    }

    public static boolean injectInputEventSafe(InputManager im, InputEvent event, int mode) {
        sCompatHits.incrementAndGet();
        if (im == null || event == null) return false;
        try {
            Method m = im.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
            Object res = m.invoke(im, event, mode);
            if (res instanceof Boolean) {
                return (Boolean) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return false;
    }

    public static String getCountryIsoSafe(Context context) {
        sCompatHits.incrementAndGet();
        if (context != null) {
            try {
                Context app = context.getApplicationContext();
                Object detector = (app != null ? app : context).getSystemService("country_detector");
                if (detector != null) {
                    Object country = detector.getClass().getMethod("detectCountry").invoke(detector);
                    if (country != null) {
                        Object iso = country.getClass().getMethod("getCountryIso").invoke(country);
                        if (iso instanceof String && !((String) iso).isEmpty()) {
                            return (String) iso;
                        }
                    }
                }
            } catch (Throwable t) {
                sFallbackHits.incrementAndGet();
            }
        }
        String loc = Locale.getDefault().getCountry();
        return (loc != null && !loc.isEmpty()) ? loc : "US";
    }

    public static boolean isMessageQueuePollingSafe(MessageQueue queue) {
        sCompatHits.incrementAndGet();
        if (queue == null) return false;
        try {
            Method m = queue.getClass().getMethod("isPolling");
            Object res = m.invoke(queue);
            if (res instanceof Boolean) {
                return (Boolean) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return false;
    }

    public static String getSecureStringForUserSafe(ContentResolver cr, String name, int userHandle) {
        sCompatHits.incrementAndGet();
        if (cr == null || name == null) return null;
        try {
            Method m = Settings.Secure.class.getMethod("getStringForUser", ContentResolver.class, String.class, int.class);
            Object res = m.invoke(null, cr, name, userHandle);
            return res instanceof String ? (String) res : null;
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            try {
                return Settings.Secure.getString(cr, name);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    public static List<?> getVolumesSafe(StorageManager sm) {
        sCompatHits.incrementAndGet();
        if (sm == null) return Collections.emptyList();
        try {
            Method m = sm.getClass().getMethod("getVolumes");
            Object res = m.invoke(sm);
            if (res instanceof List) {
                return (List<?>) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return Collections.emptyList();
    }

    public static FileDescriptor getMemoryFileDescriptorSafe(MemoryFile mf) {
        sCompatHits.incrementAndGet();
        if (mf == null) return null;
        try {
            Method m = mf.getClass().getMethod("getFileDescriptor");
            Object res = m.invoke(mf);
            if (res instanceof FileDescriptor) {
                return (FileDescriptor) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return null;
    }

    public static long getTotalMemorySafe() {
        sCompatHits.incrementAndGet();
        try {
            Method m = Process.class.getMethod("getTotalMemory");
            Object res = m.invoke(null);
            if (res instanceof Long && (Long) res > 0L) {
                return (Long) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        // Fallback: parse MemTotal from /proc/meminfo
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemTotal:")) {
                    String[] parts = line.trim().split("\\s+");
                    if (parts.length >= 2) {
                        return Long.parseLong(parts[1]) * 1024L;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return 6L * 1024L * 1024L * 1024L;
    }

    public static int myUserIdSafe() {
        sCompatHits.incrementAndGet();
        try {
            Method m = UserHandle.class.getMethod("myUserId");
            Object res = m.invoke(null);
            if (res instanceof Integer) {
                return (Integer) res;
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        try {
            return Process.myUid() / 100000;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void clearGrowthLimitSafe() {
        sCompatHits.incrementAndGet();
        try {
            Class<?> cls = Class.forName("dalvik.system.VMRuntime");
            Object rt = cls.getMethod("getRuntime").invoke(null);
            if (rt != null) {
                cls.getMethod("clearGrowthLimit").invoke(rt);
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
    }

    public static UserHandle createUserHandleSafe(int userId) {
        sCompatHits.incrementAndGet();
        try {
            Constructor<UserHandle> ctor = UserHandle.class.getDeclaredConstructor(int.class);
            ctor.setAccessible(true);
            return ctor.newInstance(userId);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        try {
            Method of = UserHandle.class.getMethod("of", int.class);
            Object res = of.invoke(null, userId);
            if (res instanceof UserHandle) {
                return (UserHandle) res;
            }
        } catch (Throwable ignored) {
        }
        try {
            return Process.myUserHandle();
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static ContentResolver getContentResolverForUserSafe(Context ctx, UserHandle user) {
        sCompatHits.incrementAndGet();
        if (ctx == null) return null;
        if (user != null) {
            try {
                Method m = ctx.getClass().getMethod("getContentResolverForUser", UserHandle.class);
                Object res = m.invoke(ctx, user);
                if (res instanceof ContentResolver) {
                    return (ContentResolver) res;
                }
            } catch (Throwable t) {
                sFallbackHits.incrementAndGet();
            }
        }
        return ctx.getContentResolver();
    }

    public static ActivityOptions makeScaleUpAnimationSafe(
            View source, Bitmap thumbnail, int startX, int startY, int width, int height) {
        sCompatHits.incrementAndGet();
        sFallbackHits.incrementAndGet();
        if (source == null) return null;
        try {
            if (thumbnail != null) {
                return ActivityOptions.makeThumbnailScaleUpAnimation(source, thumbnail, startX, startY);
            }
            return ActivityOptions.makeScaleUpAnimation(source, startX, startY, width, height);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Safe replacement for {@code com.xiaomi.compat.common.ContextCompat.getDisplayId(Context)}.
     * On Android 11–17, calling {@code Context.getDisplay()} on a non-visual (Application) Context
     * throws {@link UnsupportedOperationException}; falls back cleanly to {@link Display#DEFAULT_DISPLAY}.
     */
    public static int getDisplayIdSafe(Context context) {
        sCompatHits.incrementAndGet();
        if (context == null) return Display.DEFAULT_DISPLAY;
        try {
            Display d = context.getDisplay();
            if (d != null) {
                return d.getDisplayId();
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return Display.DEFAULT_DISPLAY;
    }

    /**
     * Safe Android 16/17 replacement for {@code CompatibilityUtils.getSdcardPath(Context)},
     * eliminating unguarded direct calls to hidden {@code VolumeInfo}/{@code DiskInfo} classes.
     */
    public static String getSdcardPathSafe(Context context) {
        sCompatHits.incrementAndGet();
        if (context == null) return null;
        try {
            StorageManager sm = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
            if (sm == null) return null;
            List<StorageVolume> volumes = sm.getStorageVolumes();
            if (volumes != null) {
                for (StorageVolume vol : volumes) {
                    if (vol == null || !vol.isRemovable()) continue;
                    String state = vol.getState();
                    if (!"mounted".equals(state)) continue;
                    try {
                        File dir = vol.getDirectory();
                        if (dir != null && dir.canWrite()) {
                            return dir.getPath();
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        Method getPath = vol.getClass().getMethod("getPath");
                        Object p = getPath.invoke(vol);
                        if (p instanceof String && !((String) p).isEmpty()) {
                            return (String) p;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return null;
    }

    /**
     * Safe Android 16/17 replacement for {@code com.xiaomi.compat.common.MemoryCompat.memmove(...)}.
     * Falls back cleanly to {@link System#arraycopy} for array operands if {@code libcore.io.Memory}
     * is restricted or throws {@link LinkageError}.
     */
    public static void memmoveSafe(Object dstObject, int dstOffset, Object srcObject, int srcOffset, long byteCount) {
        sCompatHits.incrementAndGet();
        if (dstObject == null || srcObject == null || byteCount <= 0L) return;
        try {
            Class<?> memCls = Class.forName("libcore.io.Memory");
            Method m = memCls.getDeclaredMethod(
                    "memmove", Object.class, int.class, Object.class, int.class, long.class);
            m.setAccessible(true);
            m.invoke(null, dstObject, dstOffset, srcObject, srcOffset, byteCount);
            return;
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        try {
            if (dstObject instanceof byte[] && srcObject instanceof byte[]) {
                int len = (int) Math.min(byteCount,
                        Math.min(((byte[]) srcObject).length - srcOffset, ((byte[]) dstObject).length - dstOffset));
                if (len > 0) {
                    System.arraycopy(srcObject, srcOffset, dstObject, dstOffset, len);
                }
            } else if (dstObject instanceof int[] && srcObject instanceof int[]) {
                int len = (int) Math.min(byteCount / 4L,
                        Math.min(((int[]) srcObject).length - srcOffset, ((int[]) dstObject).length - dstOffset));
                if (len > 0) {
                    System.arraycopy(srcObject, srcOffset, dstObject, dstOffset, len);
                }
            } else if (dstObject instanceof short[] && srcObject instanceof short[]) {
                int len = (int) Math.min(byteCount / 2L,
                        Math.min(((short[]) srcObject).length - srcOffset, ((short[]) dstObject).length - dstOffset));
                if (len > 0) {
                    System.arraycopy(srcObject, srcOffset, dstObject, dstOffset, len);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Safe replacement for {@code com.xiaomi.compat.manager.StorageStatsManagerCompat.isQuotaSupported}.
     * Fixes stock v5.3's reflection bug (which invoked the 1-arg method with 0 args, throwing uncaught
     * {@link IllegalArgumentException}) and guards hidden API restrictions on Android 16/17.
     */
    public static boolean isQuotaSupportedSafe(StorageStatsManager ssm, UUID storageUuid) {
        sCompatHits.incrementAndGet();
        if (ssm == null || storageUuid == null) return false;
        try {
            Method m = StorageStatsManager.class.getDeclaredMethod("isQuotaSupported", UUID.class);
            m.setAccessible(true);
            Object res = m.invoke(ssm, storageUuid);
            if (res instanceof Boolean) {
                return ((Boolean) res).booleanValue();
            }
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
        }
        return false;
    }

    /**
     * Safe native library loader for unguarded {@code <clinit>} blocks (e.g. {@code ImageCodec})
     * so missing optional MIUI vendor JNI libraries never crash the process with
     * {@link ExceptionInInitializerError}.
     */
    public static void loadLibrarySafe(String libName) {
        sCompatHits.incrementAndGet();
        if (libName == null || libName.isEmpty()) return;
        try {
            System.loadLibrary(libName);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            StarlightLogger.w(TAG, "Optional native lib load skipped (" + libName + "): "
                    + t.getClass().getSimpleName());
        }
    }

    public static int getCompatHits() {
        return sCompatHits.get();
    }

    public static int getFallbackHits() {
        return sFallbackHits.get();
    }

    static void resetForTest() {
        sCompatHits.set(0);
        sFallbackHits.set(0);
        sVendorTagChecked = false;
        sSetupVendorTagMethod = null;
        sSurfaceUtilsChecked = false;
        sGetSurfaceSizeMethod = null;
        sGetSurfaceFormatMethod = null;
        sIsSurfaceHwEncMethod = null;
        sMetaMethodsChecked = false;
        sMetaGetResultMethod = null;
        sMetaSetReqMethod = null;
        sMetaSetResMethod = null;
        sAudioSystemChecked = false;
        sAudioSystemSetParams = null;
        sStreamMapLogged = false;
        sStreamMapFallbackLogged = false;
    }
}
