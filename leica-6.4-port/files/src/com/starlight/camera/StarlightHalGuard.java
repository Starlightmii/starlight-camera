package com.starlight.camera;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.MediaRecorder;
import android.os.Handler;
import android.util.Range;
import android.util.Size;
import android.view.Surface;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Starlight Camera2 HAL Guard, Android 17 API Shim, High-FPS (720p240 / 1080p120 / 4K60)
 * Session & Bitrate Controller for Xiaomi Leica Camera v6.4 (sweet/sweetin · ColorOS 17).
 *
 * Key safety rules on sweet/sweetin ColorOS 17:
 *  - NEVER force Xiaomi SAT op-mode 0x9002 (crashes on MIUI V14 vendor HAL).
 *  - Preserve safe normal op-mode 0x9005 / SESSION_REGULAR; use SESSION_HIGH_SPEED only on
 *    main rear camera when 1080p >= 90fps or 720p >= 120fps is requested with graceful fallback.
 *  - Exact smali hook signatures for MediaRecorder, getAllVendorKeysSafe, createHighSpeedRequestList.
 *
 * Credits: Starlight.
 */
public final class StarlightHalGuard {
    private static final int MODE_FUN = 161;
    private static final int MODE_VIDEO = 162;
    private static final int MODE_FAST_MOTION = 169;
    private static final int MODE_SLOW_MOTION = 172;
    private static final int MODE_NIGHT = 173;
    private static final int MODE_LIVE = 174;
    private static final int MODE_HIGH_RES = 175;
    private static final int MODE_VV = 179;
    private static final int MODE_PRO_VIDEO = 180;
    private static final int MODE_MI_LIVE = 183;
    private static final int MODE_DOCUMENT = 186;
    private static final int MODE_MOVIE_A = 211;
    private static final int MODE_VLOG_PRO = 219;
    private static final int MODE_MOVIE_B = 227;
    private static final int OP_MODE_SAT_UNSAFE = 0x9002;
    private static final int OP_MODE_SAFE_NORMAL = 0x9005;

    private static volatile Context sAppCtx;
    private static volatile String sLastCameraId = "0";
    private static volatile int sSelectedVideoFps = 30;
    private static volatile int sNegotiatedFps = 30;
    private static volatile int sLastVideoWidth = 1920;
    private static volatile int sLastVideoHeight = 1080;
    private static volatile boolean sShootSteadyActive = false;
    private static volatile boolean sActiveHighSpeedVideo = false;
    private static final Map<String, Range<Integer>[]> sFpsRangesCache = new HashMap<>();
    private static final java.util.concurrent.atomic.AtomicInteger sRoleIdRemapCount = new java.util.concurrent.atomic.AtomicInteger(0);
    private static final java.util.concurrent.atomic.AtomicInteger sHighSpeedUpgrades = new java.util.concurrent.atomic.AtomicInteger(0);
    private static final java.util.concurrent.atomic.AtomicInteger sSatBlockedCount = new java.util.concurrent.atomic.AtomicInteger(0);
    private static final java.util.concurrent.atomic.AtomicInteger sHiResKeyGuardCount = new java.util.concurrent.atomic.AtomicInteger(0);

    private StarlightHalGuard() {
    }

    public static void init(Context context) {
        if (context != null) {
            sAppCtx = context.getApplicationContext();
        }
    }

    /**
     * Universal Android 17 replacement for removed hidden CaptureRequest.containsTarget(Surface).
     */
    public static boolean containsTarget(CaptureRequest request, Surface surface) {
        if (request == null || surface == null) return false;
        try {
            Method m = request.getClass().getMethod("containsTarget", Surface.class);
            Object res = m.invoke(request, surface);
            if (res instanceof Boolean) return (Boolean) res;
        } catch (Throwable ignored) {
        }
        try {
            Method getTargets = request.getClass().getMethod("getTargets");
            Object targets = getTargets.invoke(request);
            if (targets instanceof java.util.Collection) {
                return ((java.util.Collection<?>) targets).contains(surface);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * Safe CameraManager.openCamera wrappers that remap Xiaomi logical/role IDs (21=UW, 22/24=Macro,
     * 20/60=Wide) to probed ColorOS 17 sweet/sweetin public IDs (0, 1, 3, 4/5) so 0.6x & Macro switch cleanly.
     */
    public static void openCameraSafe(
            CameraManager manager,
            String cameraId,
            CameraDevice.StateCallback callback,
            Handler handler) throws CameraAccessException {
        if (manager == null) return;
        String mapped = StarlightFeatureCompat.mapCameraIdForColorOs(cameraId);
        if (cameraId != null && !cameraId.equals(mapped)) {
            sRoleIdRemapCount.incrementAndGet();
        }
        sLastCameraId = mapped;
        manager.openCamera(mapped, callback, handler);
    }

    public static void openCameraSafe(
            CameraManager manager,
            String cameraId,
            Executor executor,
            CameraDevice.StateCallback callback) throws CameraAccessException {
        if (manager == null) return;
        String mapped = StarlightFeatureCompat.mapCameraIdForColorOs(cameraId);
        if (cameraId != null && !cameraId.equals(mapped)) {
            sRoleIdRemapCount.incrementAndGet();
        }
        sLastCameraId = mapped;
        manager.openCamera(mapped, executor, callback);
    }

    public static CameraCharacteristics getCameraCharacteristicsSafe(
            CameraManager manager, String cameraId) throws CameraAccessException {
        if (manager == null) {
            throw new IllegalArgumentException("CameraManager is null");
        }
        String mapped = StarlightFeatureCompat.mapCameraIdForColorOs(cameraId);
        if (cameraId != null && !cameraId.equals(mapped)) {
            sRoleIdRemapCount.incrementAndGet();
        }
        try {
            return manager.getCameraCharacteristics(mapped);
        } catch (IllegalArgumentException badId) {
            if (!"0".equals(mapped)) {
                StarlightLogger.w("HAL", "getCameraCharacteristicsSafe id=" + cameraId
                        + " (mapped=" + mapped + ") rejected; falling back to 0");
                sRoleIdRemapCount.incrementAndGet();
                return manager.getCameraCharacteristics("0");
            }
            throw badId;
        }
    }

    public static int getRoleIdRemapCount() {
        return sRoleIdRemapCount.get();
    }

    public static int getHighSpeedUpgrades() {
        return sHighSpeedUpgrades.get();
    }

    public static int getSatBlockedCount() {
        return sSatBlockedCount.get();
    }

    public static int getHiResKeyGuardCount() {
        return sHiResKeyGuardCount.get();
    }

    public static String getTelemetrySummary() {
        return "remaps=" + sRoleIdRemapCount.get()
                + " hsUpgrades=" + sHighSpeedUpgrades.get()
                + " satBlocked=" + sSatBlockedCount.get()
                + " hiResGuards=" + sHiResKeyGuardCount.get()
                + " lastCam=" + sLastCameraId
                + " fps=" + sNegotiatedFps;
    }

    /**
     * Proven sweet/sweetin 108 MP / 64 MP CamX CaptureRequest guard (hires108-probe ground truth):
     * On ColorOS 17 sweet CamX HAL, setting CaptureRequest.JPEG_QUALITY or CONTROL_AF_MODE on a
     * 12000x9000 / 9248x6936 Ultra HD request throws UnsupportedOperationException ("Expected native
     * type 1, but got 0"). Skips those two keys in MODE_HIGH_RES (175) and catches any Android 17
     * native-type mismatch on all modes cleanly.
     */
    @SuppressWarnings("unchecked")
    public static <T> void setCaptureRequestKeySafe(
            CaptureRequest.Builder builder, CaptureRequest.Key<T> key, T value) {
        if (builder == null || key == null) return;
        int modeId = StarlightGlass.getCurrentModeId();
        if (modeId == MODE_HIGH_RES) {
            Context ctx = sAppCtx;
            boolean guardHighRes = ctx == null
                    || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_HIRES_GUARD, true);
            if (guardHighRes) {
                String kName = key.getName();
                if (CaptureRequest.JPEG_QUALITY.equals(key)
                        || CaptureRequest.CONTROL_AF_MODE.equals(key)
                        || "android.jpeg.quality".equals(kName)
                        || "android.control.afMode".equals(kName)) {
                    sHiResKeyGuardCount.incrementAndGet();
                    return;
                }
            }
        }
        try {
            builder.set(key, value);
        } catch (UnsupportedOperationException | IllegalArgumentException e) {
            sHiResKeyGuardCount.incrementAndGet();
            StarlightLogger.w("HAL", "Skipped incompatible CaptureRequest key "
                    + key.getName() + " in mode=" + modeId + ": " + e.getMessage());
        }
    }

    /**
     * Safe CamcorderProfile.hasProfile wrapper ensuring 4K, 1080p, 720p, and High-Speed profiles
     * remain discoverable on sweet/sweetin ColorOS 17 for both main wide and remapped aux lenses.
     */
    public static boolean hasCamcorderProfileSafe(int cameraId, int quality) {
        int mappedId = cameraId;
        try {
            mappedId = Integer.parseInt(StarlightFeatureCompat.mapCameraIdForColorOs(String.valueOf(cameraId)));
        } catch (Throwable ignored) {
        }
        try {
            if (android.media.CamcorderProfile.hasProfile(mappedId, quality)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        // Standard CamcorderProfile quality constants:
        // QUALITY_720P=5, QUALITY_1080P=6, QUALITY_2160P=8,
        // QUALITY_HIGH_SPEED_720P=2003, QUALITY_HIGH_SPEED_1080P=2004, QUALITY_HIGH_SPEED_2160P=2005
        if (mappedId == 0) {
            if (quality == 5 || quality == 6 || quality == 8 || quality == 2003 || quality == 2004) {
                return true;
            }
            if (quality == 2005 && StarlightGlass.is4k60Unlocked()) {
                return true;
            }
        }
        return false;
    }

    public static int getNegotiatedFps() {
        return sNegotiatedFps;
    }

    public static int getSelectedVideoFps() {
        return sSelectedVideoFps;
    }

    public static String getLastCameraId() {
        return sLastCameraId;
    }

    public static boolean isActiveHighSpeedVideo() {
        return sActiveHighSpeedVideo;
    }

    public static boolean isMovieMode(int modeId) {
        return modeId == MODE_MOVIE_A || modeId == MODE_MOVIE_B;
    }

    private static boolean isStandardVideoMode(int modeId) {
        return modeId == MODE_VIDEO || modeId == MODE_PRO_VIDEO;
    }

    private static boolean isShortOrVlogMode(int modeId) {
        return modeId == MODE_FUN || modeId == MODE_LIVE || modeId == MODE_MI_LIVE
                || modeId == MODE_VV || modeId == MODE_VLOG_PRO;
    }

    /**
     * Exact overload matching smali hook for CameraConstrainedHighSpeedCaptureSession.
     */
    public static List<CaptureRequest> createHighSpeedRequestList(
            CameraConstrainedHighSpeedCaptureSession session, CaptureRequest request) {
        return createHighSpeedRequestList((CameraCaptureSession) session, request);
    }

    public static List<CaptureRequest> createHighSpeedRequestList(
            CameraCaptureSession session, CaptureRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Input capture request must not be null");
        }
        if (session instanceof CameraConstrainedHighSpeedCaptureSession) {
            try {
                List<CaptureRequest> list = ((CameraConstrainedHighSpeedCaptureSession) session)
                        .createHighSpeedRequestList(request);
                if (list != null && !list.isEmpty()) {
                    return list;
                }
            } catch (Throwable t) {
                StarlightLogger.w("HIGH_SPEED", "ConstrainedHighSpeedSession fallback: " + t.getMessage());
            }
        }
        try {
            Range<Integer> fps = request.get(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE);
            int batch = 1;
            if (fps != null && fps.getUpper() != null && fps.getUpper() >= 60) {
                batch = Math.max(1, Math.min(8, fps.getUpper() / 30));
            }
            if (session instanceof CameraConstrainedHighSpeedCaptureSession && batch > 1) {
                ArrayList<CaptureRequest> burst = new ArrayList<>(batch);
                for (int i = 0; i < batch; i++) {
                    burst.add(request);
                }
                return Collections.unmodifiableList(burst);
            }
        } catch (Throwable ignored) {
        }
        return Collections.singletonList(request);
    }

    /**
     * Exact List<?> return type matching CameraCharacteristics.getAllVendorKeys(Class) smali descriptor.
     */
    public static List<?> getAllVendorKeysSafe(CameraCharacteristics cc, Class<?> keyClass) {
        return getAllVendorKeysSafeArrayList(cc, keyClass);
    }

    /**
     * Exact ArrayList<?> return type matching Android 17 removed
     * CameraCharacteristics.getNativeCopy().getAllVendorKeys(Class)Ljava/util/ArrayList;.
     */
    @SuppressWarnings("unchecked")
    public static ArrayList<?> getAllVendorKeysSafeArrayList(CameraCharacteristics cc, Class<?> keyClass) {
        if (cc == null || keyClass == null) return new ArrayList<>();
        try {
            Method getNative = cc.getClass().getMethod("getNativeCopy");
            Object nativeMeta = getNative.invoke(cc);
            if (nativeMeta != null) {
                Method getAll = nativeMeta.getClass().getMethod("getAllVendorKeys", Class.class);
                Object res = getAll.invoke(nativeMeta, keyClass);
                if (res instanceof List) {
                    return filterKeysByClass((List<?>) res, keyClass);
                }
            }
        } catch (Throwable t) {
            StarlightLogger.w("HAL", "CameraCharacteristics.getNativeCopy unavailable on Android 17; using public keys");
        }
        try {
            if (CaptureRequest.Key.class.equals(keyClass)) {
                return filterKeysByClass(cc.getAvailableCaptureRequestKeys(), keyClass);
            } else if (CaptureResult.Key.class.equals(keyClass)) {
                return filterKeysByClass(cc.getAvailableCaptureResultKeys(), keyClass);
            } else if (CameraCharacteristics.Key.class.equals(keyClass)) {
                return filterKeysByClass(cc.getKeys(), keyClass);
            }
        } catch (Throwable ignored) {
        }
        return new ArrayList<>();
    }

    private static ArrayList<Object> filterKeysByClass(List<?> rawKeys, Class<?> keyClass) {
        ArrayList<Object> out = new ArrayList<>();
        if (rawKeys == null || keyClass == null) return out;
        for (Object item : rawKeys) {
            if (item != null && keyClass.isInstance(item)) {
                out.add(item);
            }
        }
        return out;
    }

    public static void onVideoFpsSelected(String fpsText) {
        if (fpsText == null) return;
        try {
            String trimmed = fpsText.trim();
            int parsed;
            if (trimmed.contains(",")) {
                String[] parts = trimmed.split(",");
                parsed = Integer.parseInt(parts[parts.length - 1].trim());
            } else {
                int raw = Integer.parseInt(trimmed);
                parsed = raw < 24 ? 30 : raw;
            }
            if (parsed >= 24 && parsed <= 240) {
                sSelectedVideoFps = parsed;
                StarlightLogger.i("VIDEO", "Selected UI video FPS=" + parsed + " raw='" + fpsText + "'");
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Hooked onto MediaRecorder.setVideoSize(int, int) so FPS/bitrate targets adapt to 720p / 1080p / 4K.
     */
    public static void applyVideoSize(MediaRecorder recorder, int width, int height) {
        sLastVideoWidth = width;
        sLastVideoHeight = height;
        if (recorder != null) {
            recorder.setVideoSize(width, height);
        }
    }

    /**
     * Hooked onto MediaRecorder.setVideoFrameRate(int) by patch_leica_64.py.
     */
    public static void applyVideoFrameRate(MediaRecorder recorder, int origFps) {
        if (recorder == null) return;
        int adjusted = adjustRecorderFps(origFps);
        StarlightLogger.i("VIDEO", "MediaRecorder FPS " + origFps + " -> " + adjusted
                + " (" + sLastVideoWidth + "x" + sLastVideoHeight + ")");
        try {
            recorder.setVideoFrameRate(adjusted);
        } catch (Throwable t) {
            StarlightLogger.w("VIDEO", "setVideoFrameRate(" + adjusted + ") fallback -> " + origFps);
            recorder.setVideoFrameRate(origFps);
        }
    }

    /**
     * Hooked onto MediaRecorder.setVideoEncodingBitRate(int) by patch_leica_64.py.
     */
    public static void applyVideoBitrateBoost(MediaRecorder recorder, int origBitrate) {
        if (recorder == null) return;
        int adjusted = adjustRecorderBitrate(origBitrate);
        StarlightLogger.i("VIDEO", "MediaRecorder bitrate " + origBitrate + " -> " + adjusted);
        try {
            recorder.setVideoEncodingBitRate(adjusted);
        } catch (Throwable t) {
            recorder.setVideoEncodingBitRate(origBitrate);
        }
    }

    public static boolean isAutoHighSpeedEnabled() {
        Context ctx = sAppCtx;
        return ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_VIDEO_120_HIGHSPEED, true);
    }

    private static int resolveTargetMaxFpsForCurrentResolution(Context ctx) {
        int shortEdge = Math.min(sLastVideoWidth, sLastVideoHeight);
        if (shortEdge >= 1800) {
            // 4K UHD
            return StarlightGlass.is4k60Unlocked(ctx) ? 60 : 30;
        }
        if (shortEdge <= 800) {
            // 720p HD
            return StarlightGlass.getTarget720pMaxFps(ctx);
        }
        // 1080p FHD
        return StarlightGlass.getTarget1080pMaxFps(ctx);
    }

    /**
     * Direct smali hook for CameraDevice.createCaptureSession(SessionConfiguration).
     * - Blocks crashing SAT op-mode 0x9002 -> 0x9005
     * - Auto-upgrades standard Video (162/180) targeting 1080p120 / 720p240 to SESSION_HIGH_SPEED
     *   when hardware supports the high-speed FPS range and enforces Android 17's <= 2 surface limit
     * - Strips MIVI/ZSL vendor op-modes for Night (173), Ultra HD (175), Short Video & Vlog on V14 HAL
     * - Falls back cleanly to SESSION_REGULAR on any HAL rejection (eliminates "Cannot connect to camera")
     */
    public static void createCaptureSessionSafe(CameraDevice device, SessionConfiguration config)
            throws CameraAccessException {
        if (device == null || config == null) return;
        String camId = "0";
        try {
            camId = device.getId();
            sLastCameraId = camId;
        } catch (Throwable ignored) {
        }
        int modeId = StarlightGlass.getCurrentModeId();
        int origOp = config.getSessionType();
        List<OutputConfiguration> outputs = config.getOutputConfigurations();
        int outCount = outputs == null ? 0 : outputs.size();
        int targetMax = resolveTargetMaxFpsForCurrentResolution(sAppCtx);

        boolean wantHighSpeed = isStandardVideoMode(modeId)
                && (sSelectedVideoFps >= 90 || targetMax >= 120)
                && sSelectedVideoFps >= 60
                && isAutoHighSpeedEnabled()
                && "0".equals(camId)
                && Math.min(sLastVideoWidth, sLastVideoHeight) <= 1088
                && outCount >= 2;

        int safeOp;
        if (wantHighSpeed) {
            int hsTarget = Math.min(targetMax, Math.min(sLastVideoWidth, sLastVideoHeight) <= 800 ? 240 : 120);
            Range<Integer> hsCheck = findBestHighSpeedFpsRange(camId, hsTarget, sLastVideoWidth, sLastVideoHeight);
            if (hsCheck != null && hsCheck.getUpper() > 60) {
                safeOp = SessionConfiguration.SESSION_HIGH_SPEED;
                sActiveHighSpeedVideo = true;
                sNegotiatedFps = hsCheck.getUpper();
                sHighSpeedUpgrades.incrementAndGet();
            } else {
                sActiveHighSpeedVideo = false;
                safeOp = sanitizeOpMode(modeId, origOp, outCount);
            }
        } else {
            sActiveHighSpeedVideo = false;
            safeOp = sanitizeOpMode(modeId, origOp, outCount);
        }

        List<OutputConfiguration> targetOutputs = outputs;
        boolean trimmedOutputs = false;
        if (safeOp == SessionConfiguration.SESSION_HIGH_SPEED && outputs != null && outputs.size() > 2) {
            targetOutputs = selectHighSpeedOutputs(outputs);
            trimmedOutputs = true;
        }

        SessionConfiguration targetConfig = config;
        if ((safeOp != origOp || trimmedOutputs) && targetOutputs != null) {
            StarlightLogger.i("HAL", "createCaptureSessionSafe cam=" + camId
                    + " mode=" + modeId + "(" + StarlightGlass.currentModeName() + ")"
                    + " op 0x" + Integer.toHexString(origOp) + " -> 0x" + Integer.toHexString(safeOp)
                    + " outputs=" + targetOutputs.size() + "/" + outCount
                    + " hs=" + sActiveHighSpeedVideo + " negFps=" + sNegotiatedFps);
            SessionConfiguration rebuilt = new SessionConfiguration(
                    safeOp, targetOutputs, config.getExecutor(), config.getStateCallback());
            if (!trimmedOutputs && config.getInputConfiguration() != null) {
                rebuilt.setInputConfiguration(config.getInputConfiguration());
            }
            if (config.getSessionParameters() != null
                    && (safeOp == SessionConfiguration.SESSION_HIGH_SPEED || safeOp == OP_MODE_SAFE_NORMAL)) {
                try {
                    rebuilt.setSessionParameters(config.getSessionParameters());
                } catch (Throwable ignored) {
                }
            }
            targetConfig = rebuilt;
        }

        try {
            device.createCaptureSession(targetConfig);
            if (sActiveHighSpeedVideo) {
                StarlightGlass.status("High-Speed Video Session active (" + sNegotiatedFps + "fps)");
            }
        } catch (CameraAccessException | IllegalArgumentException | UnsupportedOperationException primaryErr) {
            boolean wasHs = sActiveHighSpeedVideo;
            sActiveHighSpeedVideo = false;
            if (outputs != null && (targetConfig.getSessionType() != SessionConfiguration.SESSION_REGULAR || trimmedOutputs)) {
                StarlightLogger.w("HAL", "createCaptureSessionSafe op=0x"
                        + Integer.toHexString(targetConfig.getSessionType())
                        + " mode=" + modeId + " failed (" + primaryErr.getMessage() + "); retrying SESSION_REGULAR");
                SessionConfiguration fallback = new SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR, outputs,
                        config.getExecutor(), config.getStateCallback());
                device.createCaptureSession(fallback);
                if (isStandardVideoMode(modeId)) {
                    sNegotiatedFps = wasHs ? 60 : Math.min(sSelectedVideoFps, 30);
                }
            } else {
                throw primaryErr;
            }
        }
    }

    /**
     * Android 17 safe CameraCaptureSession.setRepeatingRequest bridge:
     * When a session was auto-upgraded to CameraConstrainedHighSpeedCaptureSession,
     * standard setRepeatingRequest() throws UnsupportedOperationException on Android 17.
     * Transparently converts it to setRepeatingBurst(createHighSpeedRequestList(...)).
     */
    public static int setRepeatingRequestSafe(
            CameraCaptureSession session,
            CaptureRequest request,
            CameraCaptureSession.CaptureCallback listener,
            Handler handler) throws CameraAccessException {
        if (session == null || request == null) return -1;
        if (session instanceof CameraConstrainedHighSpeedCaptureSession) {
            List<CaptureRequest> burst = createHighSpeedRequestList(session, request);
            return session.setRepeatingBurst(burst, listener, handler);
        }
        return session.setRepeatingRequest(request, listener, handler);
    }

    @SuppressWarnings("unchecked")
    public static void createCaptureSession(
            CameraDevice device,
            int opMode,
            ArrayList outputs,
            CaptureRequest sessionParams,
            CameraCaptureSession.StateCallback callback,
            Handler handler) throws CameraAccessException {
        if (device == null) return;
        String camId = "0";
        try {
            camId = device.getId();
            sLastCameraId = camId;
        } catch (Throwable ignored) {
        }

        int modeId = StarlightGlass.getCurrentModeId();
        List<OutputConfiguration> origOutputs = outputs == null ? new ArrayList<>() : new ArrayList<>(outputs);
        int outCount = origOutputs.size();
        int targetMax = resolveTargetMaxFpsForCurrentResolution(sAppCtx);

        boolean wantHighSpeed = isStandardVideoMode(modeId)
                && (sSelectedVideoFps >= 90 || targetMax >= 120)
                && sSelectedVideoFps >= 60
                && isAutoHighSpeedEnabled()
                && "0".equals(camId)
                && Math.min(sLastVideoWidth, sLastVideoHeight) <= 1088
                && outCount >= 2;

        List<OutputConfiguration> activeOutputs = origOutputs;
        int finalOpMode;
        if (wantHighSpeed) {
            int hsTarget = Math.min(targetMax, Math.min(sLastVideoWidth, sLastVideoHeight) <= 800 ? 240 : 120);
            Range<Integer> hsCheck = findBestHighSpeedFpsRange(camId, hsTarget, sLastVideoWidth, sLastVideoHeight);
            if (hsCheck != null && hsCheck.getUpper() > 60) {
                if (origOutputs.size() > 2) {
                    activeOutputs = selectHighSpeedOutputs(origOutputs);
                }
                finalOpMode = SessionConfiguration.SESSION_HIGH_SPEED;
                sActiveHighSpeedVideo = true;
                sNegotiatedFps = hsCheck.getUpper();
                sHighSpeedUpgrades.incrementAndGet();
            } else {
                sActiveHighSpeedVideo = false;
                finalOpMode = sanitizeOpMode(modeId, opMode, outCount);
            }
        } else {
            sActiveHighSpeedVideo = false;
            finalOpMode = sanitizeOpMode(modeId, opMode, outCount);
            if (finalOpMode == SessionConfiguration.SESSION_HIGH_SPEED && origOutputs.size() > 2) {
                activeOutputs = selectHighSpeedOutputs(origOutputs);
            }
        }

        Executor executor = handler == null
                ? Runnable::run
                : command -> {
                    if (command != null) handler.post(command);
                };

        StarlightLogger.i("HAL", "createCaptureSession cam=" + camId
                + " mode=" + modeId + " origOp=0x" + Integer.toHexString(opMode)
                + " -> finalOp=0x" + Integer.toHexString(finalOpMode)
                + " outputs=" + activeOutputs.size() + "/" + outCount
                + " hs=" + sActiveHighSpeedVideo + " negFps=" + sNegotiatedFps);

        try {
            SessionConfiguration cfg = new SessionConfiguration(finalOpMode, activeOutputs, executor, callback);
            if (sessionParams != null && finalOpMode == SessionConfiguration.SESSION_HIGH_SPEED) {
                try {
                    cfg.setSessionParameters(sessionParams);
                } catch (Throwable ignored) {
                }
            }
            device.createCaptureSession(cfg);
            if (sActiveHighSpeedVideo) {
                StarlightGlass.status("High-Speed Video Session active (" + sNegotiatedFps + "fps)");
            }
        } catch (CameraAccessException | IllegalArgumentException | UnsupportedOperationException primaryErr) {
            StarlightLogger.e("HAL", "createCaptureSession failed op=0x"
                    + Integer.toHexString(finalOpMode) + "; falling back to SESSION_REGULAR", primaryErr);
            boolean wasHs = sActiveHighSpeedVideo;
            sActiveHighSpeedVideo = false;
            if (finalOpMode != SessionConfiguration.SESSION_REGULAR) {
                SessionConfiguration fallback = new SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR, origOutputs, executor, callback);
                device.createCaptureSession(fallback);
                if (isStandardVideoMode(modeId)) {
                    sNegotiatedFps = wasHs ? 60 : Math.min(sSelectedVideoFps, 30);
                }
            } else {
                throw primaryErr;
            }
        }
    }

    /**
     * Selects up to 2 surfaces for CameraConstrainedHighSpeedCaptureSession, preferring preview
     * and MediaRecorder/codec surfaces over ImageReader/JPEG/RAW outputs so high-speed video
     * recording never drops its recorder surface when MIUI passes 3+ outputs.
     */
    static List<OutputConfiguration> selectHighSpeedOutputs(List<OutputConfiguration> outputs) {
        if (outputs == null || outputs.size() <= 2) {
            return outputs;
        }
        List<OutputConfiguration> preferred = new ArrayList<>(2);
        List<OutputConfiguration> fallback = new ArrayList<>(outputs.size());
        for (OutputConfiguration cfg : outputs) {
            if (cfg == null) continue;
            if (isImageReaderOutput(cfg)) {
                fallback.add(cfg);
            } else {
                preferred.add(cfg);
            }
        }
        List<OutputConfiguration> selected = new ArrayList<>(2);
        for (OutputConfiguration cfg : preferred) {
            if (selected.size() < 2) selected.add(cfg);
        }
        for (OutputConfiguration cfg : fallback) {
            if (selected.size() < 2) selected.add(cfg);
        }
        return selected.isEmpty() ? outputs.subList(0, 2) : selected;
    }

    private static boolean isImageReaderOutput(OutputConfiguration cfg) {
        try {
            android.view.Surface surface = cfg.getSurface();
            if (surface == null) return false;
            String desc = surface.toString();
            if (desc == null) return false;
            String lower = desc.toLowerCase(java.util.Locale.US);
            return lower.contains("imagereader")
                    || lower.contains("jpeg")
                    || lower.contains("raw")
                    || lower.contains("yuv_image");
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Never allows SAT op-mode 0x9002 on sweet/sweetin (known crash on MIUI V14 vendor HAL);
     * strips incompatible MIVI/ZSL vendor op-modes (>= 0x8000) for Night (173), Ultra HD (175),
     * Slow Motion (172), Short Video, Vlog, and Document on ColorOS 17 V14 HAL.
     */
    public static int sanitizeOpMode(int modeId, int origOpMode, int outputCount) {
        Context ctx = sAppCtx;
        boolean guardHighRes = ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_HIRES_GUARD, true);
        boolean guard4k60 = ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_4K60_GUARD, true);

        if (origOpMode == OP_MODE_SAT_UNSAFE) {
            sSatBlockedCount.incrementAndGet();
            return OP_MODE_SAFE_NORMAL;
        }
        if (modeId == MODE_NIGHT && !StarlightFeatureCompat.hasMiviVendorLibs() && origOpMode >= 0x8000) {
            return SessionConfiguration.SESSION_REGULAR;
        }
        if (modeId == MODE_HIGH_RES && guardHighRes && origOpMode >= 0x8000) {
            return SessionConfiguration.SESSION_REGULAR;
        }
        if ((isStandardVideoMode(modeId) || modeId == MODE_FAST_MOTION || isMovieMode(modeId))
                && guard4k60 && origOpMode >= 0x8000 && origOpMode != OP_MODE_SAFE_NORMAL) {
            return SessionConfiguration.SESSION_REGULAR;
        }
        if ((isShortOrVlogMode(modeId) || modeId == MODE_DOCUMENT) && origOpMode >= 0x8000) {
            return SessionConfiguration.SESSION_REGULAR;
        }
        if (modeId == MODE_SLOW_MOTION && origOpMode >= 0x8000) {
            return outputCount >= 2 ? SessionConfiguration.SESSION_HIGH_SPEED : SessionConfiguration.SESSION_REGULAR;
        }
        return origOpMode;
    }

    @SuppressWarnings("unchecked")
    public static Object adjustFpsRangeObj(Object requested) {
        if (requested instanceof Range) {
            Range<?> raw = (Range<?>) requested;
            if (raw.getLower() instanceof Integer && raw.getUpper() instanceof Integer) {
                return adjustFpsRange((Range<Integer>) raw);
            }
        }
        return requested;
    }

    public static Range<Integer> adjustFpsRange(Range<Integer> requested) {
        int modeId = StarlightGlass.getCurrentModeId();
        if (isMovieMode(modeId)) {
            sNegotiatedFps = requested != null ? requested.getUpper() : 24;
            return requested;
        }
        if (modeId == MODE_SLOW_MOTION || !isStandardVideoMode(modeId)) {
            if (requested != null) sNegotiatedFps = requested.getUpper();
            return requested;
        }
        int targetMax = resolveTargetMaxFpsForCurrentResolution(sAppCtx);
        if (sActiveHighSpeedVideo) {
            Range<Integer> hsRange = findBestHighSpeedFpsRange(
                    sLastCameraId, targetMax, sLastVideoWidth, sLastVideoHeight);
            if (hsRange != null) {
                sNegotiatedFps = hsRange.getUpper();
                return hsRange;
            }
        }
        int desired = sSelectedVideoFps;
        if (requested != null && requested.getUpper() > desired) {
            desired = requested.getUpper();
        }
        if (desired >= 60 && targetMax > desired) {
            desired = targetMax;
        }
        if (desired > targetMax) {
            desired = targetMax;
        }
        Range<Integer> best = findBestHardwareFpsRange(sLastCameraId, desired, requested);
        if (best != null) {
            sNegotiatedFps = best.getUpper();
            return best;
        }
        if (requested != null) sNegotiatedFps = requested.getUpper();
        return requested;
    }

    private static Range<Integer> findBestHighSpeedFpsRange(
            String cameraId, int targetFps, int width, int height) {
        Context ctx = sAppCtx;
        if (ctx != null) {
            try {
                CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
                if (cm != null) {
                    CameraCharacteristics cc = cm.getCameraCharacteristics(cameraId == null ? "0" : cameraId);
                    StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map != null) {
                        Range<Integer>[] hsRanges = null;
                        if (width > 0 && height > 0) {
                            try {
                                hsRanges = map.getHighSpeedVideoFpsRangesFor(new Size(width, height));
                            } catch (Throwable ignored) {
                            }
                        }
                        if (hsRanges == null || hsRanges.length == 0) {
                            hsRanges = map.getHighSpeedVideoFpsRanges();
                        }
                        if (hsRanges != null) {
                            Range<Integer> best = null;
                            for (Range<Integer> r : hsRanges) {
                                if (r == null) continue;
                                if (r.getUpper() <= targetFps) {
                                    if (best == null || r.getUpper() > best.getUpper()
                                            || (r.getUpper().equals(best.getUpper()) && r.getLower() > best.getLower())) {
                                        best = r;
                                    }
                                }
                            }
                            if (best != null) return best;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static Range<Integer> findBestHardwareFpsRange(
            String cameraId, int desiredFps, Range<Integer> fallback) {
        if (desiredFps <= 30) return fallback;
        Range<Integer>[] supported = getSupportedFpsRanges(cameraId);
        if (supported == null || supported.length == 0) {
            return new Range<>(Math.min(desiredFps, 60), Math.min(desiredFps, 60));
        }
        Range<Integer> bestFixed = null;
        Range<Integer> bestVar = null;
        for (Range<Integer> r : supported) {
            if (r == null) continue;
            int lo = r.getLower();
            int hi = r.getUpper();
            if (lo == desiredFps && hi == desiredFps) return r;
            if (lo == hi && hi <= desiredFps && hi >= 60) {
                if (bestFixed == null || hi > bestFixed.getUpper()) bestFixed = r;
            }
            if (hi <= desiredFps && hi >= 60) {
                if (bestVar == null || hi > bestVar.getUpper()
                        || (hi == bestVar.getUpper() && lo > bestVar.getLower())) {
                    bestVar = r;
                }
            }
        }
        if (bestFixed != null) return bestFixed;
        if (bestVar != null) return bestVar;
        return new Range<>(Math.min(desiredFps, 60), Math.min(desiredFps, 60));
    }

    @SuppressWarnings("unchecked")
    private static Range<Integer>[] getSupportedFpsRanges(String cameraId) {
        String key = cameraId == null ? "0" : cameraId;
        Range<Integer>[] cached = sFpsRangesCache.get(key);
        if (cached != null) return cached;
        Context ctx = sAppCtx;
        if (ctx == null) return null;
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm != null) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(key);
                Range<Integer>[] ranges = cc.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
                if (ranges != null) {
                    sFpsRangesCache.put(key, ranges);
                    StarlightLogger.i("HAL", "Camera " + key + " AE FPS ranges=" + Arrays.toString(ranges));
                    return ranges;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static int adjustRecorderFps(int origFps) {
        int modeId = StarlightGlass.getCurrentModeId();
        if (!isStandardVideoMode(modeId)) return origFps;
        int targetMax = resolveTargetMaxFpsForCurrentResolution(sAppCtx);
        if (sActiveHighSpeedVideo && sNegotiatedFps > origFps) {
            return Math.min(sNegotiatedFps, targetMax);
        }
        if (origFps >= 60 && targetMax > origFps) {
            // Allow 720p120/240 and 1080p90/120 when user raises max FPS above stock 60fps
            Range<Integer> hs = findBestHighSpeedFpsRange(sLastCameraId, targetMax, sLastVideoWidth, sLastVideoHeight);
            if (hs != null && hs.getUpper() > origFps) {
                return hs.getUpper();
            }
        }
        if (sSelectedVideoFps >= 60 && origFps < sSelectedVideoFps) {
            int capped = Math.min(sSelectedVideoFps, targetMax);
            if (capped >= 60) return capped;
        }
        return origFps;
    }

    public static int adjustRecorderBitrate(int origBitrate) {
        Context ctx = sAppCtx;
        String tier = ctx == null ? "high_55m"
                : StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_VIDEO_BITRATE_TIER, "high_55m");
        int floor;
        if ("cinema_100m".equalsIgnoreCase(tier)) {
            floor = 100_000_000;
        } else if ("pro_80m".equalsIgnoreCase(tier)) {
            floor = 80_000_000;
        } else if ("standard".equalsIgnoreCase(tier)) {
            floor = origBitrate;
        } else {
            if (sActiveHighSpeedVideo || sNegotiatedFps >= 120) {
                floor = 80_000_000;
            } else if (sSelectedVideoFps >= 60 || sNegotiatedFps >= 60) {
                floor = 55_000_000;
            } else {
                floor = 36_000_000;
            }
        }
        return Math.max(origBitrate, floor);
    }

    public static boolean resolveVideoEis(boolean requestedEis) {
        if (sActiveHighSpeedVideo) return false;
        Context ctx = sAppCtx;
        boolean fovAlign = ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_VIDEO_FOV, true);
        if (fovAlign && requestedEis && !sShootSteadyActive) return false;
        return requestedEis;
    }

    public static void setShootSteadyActive(boolean active) {
        sShootSteadyActive = active;
    }
}
