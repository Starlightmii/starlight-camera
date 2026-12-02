package com.starlight.camera;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Handler;
import android.util.Range;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Starlight Camera2 HAL Guard, Android 17 API Shim, Auto 1080p 120fps High-Speed Session
 * & Mode-Scoped FPS/Bitrate Controller for sweet/sweetin (Compat22).
 *
 * Compat22 Fixes:
 *  1. True 1080p 120fps High-Speed Recording on Snapdragon 732G (sm6150):
 *     When Video (162) selects 120fps on main lens ("0"), automatically transitions to
 *     SessionConfiguration.SESSION_HIGH_SPEED (0x1) with 2 active surfaces (preview + recorder,
 *     dropping the 3rd snapshot surface), EIS disabled, and [120, 120] AE FPS range, using
 *     official createHighSpeedRequestList() — with automatic fallback to 60fps regular session
 *     if HAL declines.
 *  2. Movie Mode 24fps Isolation:
 *     Strictly scopes sSelectedVideoFps overrides to Video (162) and Pro Video (180) so Movie
 *     mode (211 / 227) preserves native 24fps cadence and Slow-Mo (172) preserves 120/240fps.
 *  3. Android 17 Slow-Mo & CameraCharacteristics getNativeCopy() Shim (ea/n0.d2 & ea/c).
 *  4. High-Res (175) & 4K60 Non-ZSL opMode sanitizer + configurable Video Bitrate Boost Tiers.
 *
 * Credits: Starlight.
 */
public final class StarlightHalGuard {
    private static final int MODE_VIDEO = 162;
    private static final int MODE_FAST_MOTION = 169;
    private static final int MODE_SLOW_MOTION = 172;
    private static final int MODE_HIGH_RES = 175;
    private static final int MODE_PRO_VIDEO = 180;
    private static final int MODE_MOVIE_A = 211;
    private static final int MODE_MOVIE_B = 227;

    private static volatile Context sAppCtx;
    private static volatile String sLastCameraId = "0";
    private static volatile int sSelectedVideoFps = 30;
    private static volatile int sNegotiatedFps = 30;
    private static volatile boolean sShootSteadyActive = false;
    private static volatile boolean sActiveHighSpeedVideo = false;
    private static final Map<String, Range<Integer>[]> sFpsRangesCache = new HashMap<>();

    private StarlightHalGuard() {
    }

    public static void init(Context context) {
        if (context != null) {
            sAppCtx = context.getApplicationContext();
        }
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

    /**
     * Hooked right at the entry of ea/n0;->d2(CaptureRequest)Ljava/util/List;
     * Fixes Android 17 Slow-Mo NoSuchMethodError AND powers 1080p 120fps High-Speed Video bursts!
     */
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
                    StarlightLogger.i("HIGH_SPEED", "Official createHighSpeedRequestList succeeded: batch=" + list.size());
                    return list;
                }
            } catch (Throwable t) {
                StarlightLogger.w("HIGH_SPEED", "ConstrainedHighSpeedSession.createHighSpeedRequestList fallback: " + t.getMessage());
            }
        }
        try {
            Range<Integer> fps = request.get(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE);
            int batch = 1;
            if (fps != null && fps.getUpper() != null && fps.getUpper() >= 60) {
                batch = Math.max(1, Math.min(4, fps.getUpper() / 30));
            }
            if (session instanceof CameraConstrainedHighSpeedCaptureSession && batch > 1) {
                ArrayList<CaptureRequest> burst = new ArrayList<>(batch);
                for (int i = 0; i < batch; i++) {
                    burst.add(request);
                }
                StarlightLogger.i("HIGH_SPEED", "Safe burst list built: batch=" + batch + " fps=" + fps);
                return Collections.unmodifiableList(burst);
            }
        } catch (Throwable ignored) {
        }
        return Collections.singletonList(request);
    }

    /**
     * Safe shim for ea/c.smali replacing removed Android 17 CameraCharacteristics.getNativeCopy().
     */
    @SuppressWarnings("unchecked")
    public static ArrayList<?> getAllVendorKeysSafe(CameraCharacteristics cc, Class<?> keyClass) {
        if (cc == null || keyClass == null) {
            return null;
        }
        try {
            Method getNative = cc.getClass().getMethod("getNativeCopy");
            Object nativeMeta = getNative.invoke(cc);
            if (nativeMeta != null) {
                Method getAll = nativeMeta.getClass().getMethod("getAllVendorKeys", Class.class);
                Object res = getAll.invoke(nativeMeta, keyClass);
                if (res instanceof ArrayList) {
                    return (ArrayList<?>) res;
                }
            }
        } catch (Throwable t) {
            StarlightLogger.w("HAL", "CameraCharacteristics.getNativeCopy unavailable on Android 17; using public keys");
        }
        try {
            if (CaptureRequest.Key.class.equals(keyClass)) {
                List<CaptureRequest.Key<?>> keys = cc.getAvailableCaptureRequestKeys();
                if (keys != null) {
                    return new ArrayList<>(keys);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Hooked from d1/u0.smali -> v()/w() when the user selects 24 / 30 / 60 / 120 FPS.
     */
    public static void onVideoFpsSelected(String fpsText) {
        if (fpsText == null) {
            return;
        }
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
                StarlightLogger.i("VIDEO", "Selected UI video FPS=" + parsed
                        + " raw='" + fpsText + "'"
                        + " (4k60Unlock=" + StarlightGlass.is4k60Unlocked()
                        + ", highFpsUnlock=" + StarlightGlass.isHighFpsUnlocked()
                        + ", auto120HS=" + isAuto120HighSpeedEnabled() + ")");
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isAuto120HighSpeedEnabled() {
        Context ctx = sAppCtx;
        return ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_VIDEO_120_HIGHSPEED, true);
    }

    /**
     * Hooked from ea/p2.smali -> a(CameraDevice, int opMode, ArrayList outputs,
     * CaptureRequest sessionParams, StateCallback cb, Handler handler).
     */
    @SuppressWarnings("unchecked")
    public static void createCaptureSession(
            CameraDevice device,
            int opMode,
            ArrayList outputs,
            CaptureRequest sessionParams,
            CameraCaptureSession.StateCallback callback,
            Handler handler) throws CameraAccessException {
        if (device == null) {
            return;
        }
        String camId = "0";
        try {
            camId = device.getId();
            sLastCameraId = camId;
        } catch (Throwable ignored) {
        }

        int modeId = StarlightGlass.getCurrentModeId();
        List<OutputConfiguration> origOutputs = outputs == null ? new ArrayList<>() : new ArrayList<>(outputs);
        int outCount = origOutputs.size();

        boolean wantAuto120HighSpeed = (modeId == MODE_VIDEO)
                && sSelectedVideoFps >= 120
                && isAuto120HighSpeedEnabled()
                && "0".equals(camId)
                && outCount >= 2;

        List<OutputConfiguration> activeOutputs = origOutputs;
        int finalOpMode;
        if (wantAuto120HighSpeed) {
            // Android Camera2 High-Speed Sessions strictly accept <= 2 surfaces (preview + encoder)
            if (origOutputs.size() > 2) {
                activeOutputs = new ArrayList<>(2);
                activeOutputs.add(origOutputs.get(0));
                activeOutputs.add(origOutputs.get(1));
            }
            finalOpMode = SessionConfiguration.SESSION_HIGH_SPEED;
            sActiveHighSpeedVideo = true;
            sNegotiatedFps = 120;
        } else {
            sActiveHighSpeedVideo = false;
            finalOpMode = sanitizeOpMode(modeId, opMode, outCount);
        }

        Executor executor = handler == null
                ? Runnable::run
                : command -> {
                    if (command != null) {
                        handler.post(command);
                    }
                };

        StarlightLogger.i("HAL", "createCaptureSession cam=" + camId
                + " mode=" + modeId + "(" + StarlightGlass.currentModeName() + ")"
                + " origOp=0x" + Integer.toHexString(opMode)
                + " -> finalOp=0x" + Integer.toHexString(finalOpMode)
                + " outputs=" + activeOutputs.size() + "/" + outCount
                + " targetFps=" + sSelectedVideoFps
                + " hs120=" + sActiveHighSpeedVideo);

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
                StarlightGlass.status("1080p 120fps High-Speed Session active (main lens)");
            }
        } catch (CameraAccessException | IllegalArgumentException | UnsupportedOperationException primaryErr) {
            StarlightLogger.e("HAL", "createCaptureSession failed with op=0x"
                    + Integer.toHexString(finalOpMode) + "; falling back to SESSION_REGULAR(0)", primaryErr);
            boolean wasHs120 = sActiveHighSpeedVideo;
            sActiveHighSpeedVideo = false;
            if (finalOpMode != SessionConfiguration.SESSION_REGULAR) {
                SessionConfiguration fallback = new SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR, origOutputs, executor, callback);
                device.createCaptureSession(fallback);
                if (isStandardVideoMode(modeId)) {
                    sNegotiatedFps = wasHs120 ? 60 : Math.min(sSelectedVideoFps, 30);
                    StarlightGlass.status(wasHs120
                            ? "120fps HFR declined by HAL -> 60fps smooth fallback"
                            : "HAL Crash Guard active: safe fallback session");
                }
            } else {
                throw primaryErr;
            }
        }
    }

    private static int sanitizeOpMode(int modeId, int origOpMode, int outputCount) {
        Context ctx = sAppCtx;
        boolean guardHighRes = ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_HIRES_GUARD, true);
        boolean guard4k60 = ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_4K60_GUARD, true);

        if (modeId == MODE_HIGH_RES && guardHighRes && origOpMode >= 0x8000) {
            StarlightLogger.i("HIRES", "Sanitizing High-Res opMode 0x"
                    + Integer.toHexString(origOpMode) + " -> SESSION_REGULAR (non-ZSL)");
            return SessionConfiguration.SESSION_REGULAR;
        }

        if ((isStandardVideoMode(modeId) || modeId == MODE_FAST_MOTION || isMovieMode(modeId))
                && guard4k60 && origOpMode >= 0x8000) {
            return SessionConfiguration.SESSION_REGULAR;
        }

        if (modeId == MODE_SLOW_MOTION && origOpMode >= 0x8000) {
            return outputCount <= 2 ? SessionConfiguration.SESSION_HIGH_SPEED : SessionConfiguration.SESSION_REGULAR;
        }

        return origOpMode;
    }

    public static Range<Integer> adjustFpsRange(Range<Integer> requested) {
        int modeId = StarlightGlass.getCurrentModeId();

        // Movie mode (211 / 227) MUST preserve its native 24fps cinematic cadence!
        if (isMovieMode(modeId)) {
            sNegotiatedFps = requested != null ? requested.getUpper() : 24;
            return requested;
        }

        if (modeId == MODE_SLOW_MOTION) {
            if (requested != null) {
                sNegotiatedFps = requested.getUpper();
            }
            return requested;
        }

        if (!isStandardVideoMode(modeId)) {
            if (requested != null) {
                sNegotiatedFps = requested.getUpper();
            }
            return requested;
        }

        // Active 1080p 120fps High-Speed Video Session on main lens
        if (sActiveHighSpeedVideo && sSelectedVideoFps >= 120) {
            Range<Integer> hsRange = findBestHighSpeedFpsRange(sLastCameraId, 120);
            sNegotiatedFps = hsRange.getUpper();
            StarlightLogger.i("VIDEO", "High-Speed 120fps AE Range cam=" + sLastCameraId
                    + " req=" + requested + " -> applied=" + hsRange);
            return hsRange;
        }

        int desired = sSelectedVideoFps;
        if (requested != null && requested.getUpper() > desired) {
            desired = requested.getUpper();
        }
        Context ctx = sAppCtx;
        if (ctx != null && desired >= 60) {
            int maxTarget = StarlightGlass.getTarget1080pMaxFps(ctx);
            if (desired > maxTarget) {
                desired = maxTarget;
            }
        }

        Range<Integer> best = findBestHardwareFpsRange(sLastCameraId, desired, requested);
        if (best != null) {
            sNegotiatedFps = best.getUpper();
            if (requested == null || !best.equals(requested)) {
                StarlightLogger.i("VIDEO", "AE FPS Range override cam=" + sLastCameraId
                        + " req=" + requested + " desired=" + desired + " -> applied=" + best);
            }
            return best;
        }
        if (requested != null) {
            sNegotiatedFps = requested.getUpper();
        }
        return requested;
    }

    private static Range<Integer> findBestHighSpeedFpsRange(String cameraId, int targetFps) {
        Context ctx = sAppCtx;
        if (ctx != null) {
            try {
                CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
                if (cm != null) {
                    CameraCharacteristics cc = cm.getCameraCharacteristics(cameraId == null ? "0" : cameraId);
                    StreamConfigurationMap map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                    if (map != null) {
                        Range<Integer>[] hsRanges = map.getHighSpeedVideoFpsRanges();
                        if (hsRanges != null) {
                            Range<Integer> best = null;
                            for (Range<Integer> r : hsRanges) {
                                if (r == null) continue;
                                if (r.getLower() == targetFps && r.getUpper() == targetFps) {
                                    return r;
                                }
                                if (r.getUpper() == targetFps && (best == null || r.getLower() > best.getLower())) {
                                    best = r;
                                }
                            }
                            if (best != null) {
                                return best;
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return new Range<>(targetFps, targetFps);
    }

    private static Range<Integer> findBestHardwareFpsRange(
            String cameraId, int desiredFps, Range<Integer> fallback) {
        if (desiredFps <= 30) {
            return fallback;
        }
        Range<Integer>[] supported = getSupportedFpsRanges(cameraId);
        if (supported == null || supported.length == 0) {
            return new Range<>(Math.min(desiredFps, 60), Math.min(desiredFps, 60));
        }
        Range<Integer> bestFixed = null;
        Range<Integer> bestVar = null;
        for (Range<Integer> r : supported) {
            if (r == null) {
                continue;
            }
            int lo = r.getLower();
            int hi = r.getUpper();
            if (lo == desiredFps && hi == desiredFps) {
                return r;
            }
            if (lo == hi && hi <= desiredFps && hi >= 60) {
                if (bestFixed == null || hi > bestFixed.getUpper()) {
                    bestFixed = r;
                }
            }
            if (hi <= desiredFps && hi >= 60) {
                if (bestVar == null || hi > bestVar.getUpper()
                        || (hi == bestVar.getUpper() && lo > bestVar.getLower())) {
                    bestVar = r;
                }
            }
        }
        if (bestFixed != null) {
            return bestFixed;
        }
        if (bestVar != null) {
            return bestVar;
        }
        if (desiredFps >= 60) {
            return new Range<>(Math.min(desiredFps, 60), Math.min(desiredFps, 60));
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    private static Range<Integer>[] getSupportedFpsRanges(String cameraId) {
        String key = cameraId == null ? "0" : cameraId;
        Range<Integer>[] cached = sFpsRangesCache.get(key);
        if (cached != null) {
            return cached;
        }
        Context ctx = sAppCtx;
        if (ctx == null) {
            return null;
        }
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
        } catch (Throwable t) {
            StarlightLogger.w("HAL", "getSupportedFpsRanges(" + key + "): " + t.getMessage());
        }
        return null;
    }

    public static int adjustRecorderFps(int origFps) {
        int modeId = StarlightGlass.getCurrentModeId();
        // Strictly isolate Movie mode (24fps) and Slow-Mo (native 120/240fps) from Video FPS overrides!
        if (!isStandardVideoMode(modeId)) {
            StarlightLogger.i("VIDEO", "MediaRecorder.setVideoFrameRate preserved mode=" + modeId + " orig=" + origFps);
            return origFps;
        }
        int out = origFps;
        if (sActiveHighSpeedVideo && sSelectedVideoFps >= 120) {
            out = 120;
        } else if (sSelectedVideoFps >= 60 && origFps < sSelectedVideoFps) {
            int target = Math.max(sNegotiatedFps, Math.min(sSelectedVideoFps, 60));
            if (target >= 60) {
                out = target;
            }
        }
        StarlightLogger.i("VIDEO", "MediaRecorder.setVideoFrameRate mode=" + modeId
                + " orig=" + origFps + " selected=" + sSelectedVideoFps
                + " negotiated=" + sNegotiatedFps + " hs120=" + sActiveHighSpeedVideo + " -> final=" + out);
        return out;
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
            // high_55m (Default balanced pro tier)
            if (sActiveHighSpeedVideo || sSelectedVideoFps >= 120) {
                floor = 80_000_000;
            } else if (sSelectedVideoFps >= 60) {
                floor = 55_000_000;
            } else {
                floor = 36_000_000;
            }
        }
        int out = Math.max(origBitrate, floor);
        if (out != origBitrate) {
            StarlightLogger.i("VIDEO", "MediaRecorder bitrate (" + tier + ") " + origBitrate + " -> " + out);
        }
        return out;
    }

    public static boolean resolveVideoEis(boolean requestedEis) {
        if (sActiveHighSpeedVideo) {
            StarlightLogger.i("VIDEO", "1080p 120fps High-Speed Session: EIS disabled for hardware HFR stability");
            return false;
        }
        Context ctx = sAppCtx;
        boolean fovAlign = ctx == null || StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_VIDEO_FOV, true);
        boolean finalEis = requestedEis;
        if (fovAlign && requestedEis && !sShootSteadyActive) {
            finalEis = false;
            StarlightLogger.i("VIDEO", "Video 1x FOV Alignment: disabled forced EIS crop (wide 1x active)");
        }
        return finalEis;
    }

    public static void setShootSteadyActive(boolean active) {
        sShootSteadyActive = active;
    }
}
