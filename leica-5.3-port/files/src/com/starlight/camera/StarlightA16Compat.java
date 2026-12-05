package com.starlight.camera;

import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.params.InputConfiguration;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.MemoryFile;
import android.os.MessageQueue;
import android.os.Process;
import android.os.UserHandle;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.util.Size;
import android.view.InputEvent;
import android.view.Surface;
import android.view.View;
import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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
            Class<?> metaCls = Class.forName("android.hardware.camera2.impl.CameraMetadataNative");
            Constructor<CaptureRequest.Builder> ctor = CaptureRequest.Builder.class.getDeclaredConstructor(
                    metaCls, boolean.class, int.class, String.class, Set.class);
            ctor.setAccessible(true);
            return ctor.newInstance(nativeMeta, reprocess, reprocessSessionId, logicalCameraId, physicalCameraIdSet);
        } catch (Throwable t) {
            sFallbackHits.incrementAndGet();
            StarlightLogger.w(TAG, "CaptureRequest.Builder hidden ctor fallback: " + t.getClass().getSimpleName());
            return null;
        }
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
    }
}
