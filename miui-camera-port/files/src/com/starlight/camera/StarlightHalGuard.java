package com.starlight.camera;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.OutputConfiguration;
import android.hardware.camera2.params.SessionConfiguration;
import android.os.Handler;
import android.util.Range;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Starlight Camera2 HAL Guard, True High-FPS Video Pipeline & High-Res Non-ZSL Stabilizer.
 *
 * Fixes confirmed ColorOS 17 sweet/sweetin (sm6150 / com.qti.chi.override.so) failures:
 *  1. Tombstone SIGSEGV in FeatureZSL::GetRequiredPipelines during High-Res (175) & 4K60
 *     session setup -> sanitizes incompatible Xiaomi vendor opModes (>=0x8000) to
 *     SESSION_REGULAR (0) with an automatic try/catch crash guard.
 *  2. VLC 29.974 fps lock in 1080p60/120 -> tracks selected FPS from d1/u0, negotiates
 *     true hardware-supported CONTROL_AE_TARGET_FPS_RANGE, and boosts MediaRecorder FPS/bitrate.
 *  3. Zoomed-in Video 1x FOV -> disables forced EIS crop in VideoModule.updateVideoStabilization
 *     when Video 1x FOV Alignment is enabled (unless ShootSteady is explicitly active).
 *  4. Full live HAL telemetry logged to StarlightLogger / MiuiCameraDebug.
 *
 * Credits: Starlight.
 */
public final class StarlightHalGuard {
    private static final int MODE_VIDEO = 162;
    private static final int MODE_FAST_MOTION = 169;
    private static final int MODE_SLOW_MOTION = 172;
    private static final int MODE_HIGH_RES = 175;
    private static final int MODE_PRO_VIDEO = 180;

    private static volatile Context sAppCtx;
    private static volatile String sLastCameraId = "0";
    private static volatile int sSelectedVideoFps = 30;
    private static volatile int sNegotiatedFps = 30;
    private static volatile boolean sShootSteadyActive = false;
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

    /**
     * Hooked from d1/u0.smali -> v(ILjava/lang/String;)V when the user selects 30 / 60 / 120 FPS.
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
                // Bare MIUI quality codes ("5"=720p30, "6"=1080p30, "7"=2.8K30, "8"=4K30) mean 30fps
                parsed = raw < 24 ? 30 : raw;
            }
            if (parsed >= 24 && parsed <= 240) {
                sSelectedVideoFps = parsed;
                StarlightLogger.i("VIDEO", "Selected UI video FPS=" + parsed
                        + " raw='" + fpsText + "'"
                        + " (4k60Unlock=" + StarlightGlass.is4k60Unlocked()
                        + ", highFpsUnlock=" + StarlightGlass.isHighFpsUnlocked() + ")");
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Hooked from ea/p2.smali -> a(CameraDevice, int opMode, ArrayList outputs,
     * CaptureRequest sessionParams, StateCallback cb, Handler handler).
     *
     * Eliminates com.qti.chi.override.so FeatureZSL::GetRequiredPipelines SIGSEGV
     * on High-Res (175) and 4K60/120fps Video while logging full HAL session telemetry.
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
        int outCount = outputs == null ? 0 : outputs.size();
        int finalOpMode = sanitizeOpMode(modeId, opMode, outCount);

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
                + " outputs=" + outCount
                + " targetFps=" + sSelectedVideoFps);

        List<OutputConfiguration> outList = outputs == null ? new ArrayList<>() : outputs;
        try {
            SessionConfiguration cfg = new SessionConfiguration(finalOpMode, outList, executor, callback);
            device.createCaptureSession(cfg);
        } catch (CameraAccessException | IllegalArgumentException | UnsupportedOperationException primaryErr) {
            StarlightLogger.e("HAL", "createCaptureSession failed with op=0x"
                    + Integer.toHexString(finalOpMode) + "; falling back to SESSION_REGULAR(0)", primaryErr);
            if (finalOpMode != SessionConfiguration.SESSION_REGULAR) {
                SessionConfiguration fallback = new SessionConfiguration(
                        SessionConfiguration.SESSION_REGULAR, outList, executor, callback);
                device.createCaptureSession(fallback);
                if (modeId == MODE_VIDEO || modeId == MODE_PRO_VIDEO) {
                    sNegotiatedFps = Math.min(sSelectedVideoFps, 30);
                    StarlightGlass.status("HAL Crash Guard active: safe fallback session");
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

        // 1. High-Res (175 / 64MP-108MP UltraPixel):
        // Xiaomi vendor opModes >= 0x8000 (e.g. 0x8005, 0x800f, 0x8021) trigger
        // FeatureZSL::GetRequiredPipelines SIGSEGV on ColorOS 17 sweetin (camera.disable_zsl_mode=1).
        if (modeId == MODE_HIGH_RES && guardHighRes && origOpMode >= 0x8000) {
            StarlightLogger.i("HIRES", "Sanitizing High-Res opMode 0x"
                    + Integer.toHexString(origOpMode) + " -> SESSION_REGULAR (non-ZSL)");
            return SessionConfiguration.SESSION_REGULAR;
        }

        // 2. Video / Pro Video / FastMotion:
        // Strip Xiaomi proprietary ZSL/60fps vendor opModes (>=0x8000) that crash Oplus CHI override.
        if ((modeId == MODE_VIDEO || modeId == MODE_PRO_VIDEO || modeId == MODE_FAST_MOTION)
                && guard4k60 && origOpMode >= 0x8000) {
            if (sSelectedVideoFps >= 120 && outputCount <= 2) {
                // Keep regular unless sensor explicitly needs high-speed; regular with [60,60]/[120,120]
                // avoids constrained-high-speed MediaRecorder crashes on sm6150.
                StarlightLogger.i("VIDEO", "Sanitizing high-FPS video opMode 0x"
                        + Integer.toHexString(origOpMode) + " -> SESSION_REGULAR");
            }
            return SessionConfiguration.SESSION_REGULAR;
        }

        // 3. SlowMotion (172): preserve SESSION_HIGH_SPEED (1), sanitize >0x8000
        if (modeId == MODE_SLOW_MOTION && origOpMode >= 0x8000) {
            return SessionConfiguration.SESSION_HIGH_SPEED;
        }

        return origOpMode;
    }

    /**
     * Hooked from ea/z.smali before CaptureRequest.Builder.set(CONTROL_AE_TARGET_FPS_RANGE, range).
     * Ensures 60fps / 120fps Video actually pushes real high-FPS AE ranges supported by the sensor.
     */
    public static Range<Integer> adjustFpsRange(Range<Integer> requested) {
        int modeId = StarlightGlass.getCurrentModeId();
        boolean isVideo = (modeId == MODE_VIDEO || modeId == MODE_PRO_VIDEO || modeId == MODE_SLOW_MOTION);
        if (!isVideo) {
            if (requested != null) {
                sNegotiatedFps = requested.getUpper();
            }
            return requested;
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

    private static Range<Integer> findBestHardwareFpsRange(
            String cameraId, int desiredFps, Range<Integer> fallback) {
        if (desiredFps <= 30) {
            return fallback;
        }
        Range<Integer>[] supported = getSupportedFpsRanges(cameraId);
        if (supported == null || supported.length == 0) {
            return new Range<>(desiredFps, desiredFps);
        }
        // Prefer exact fixed [desired, desired] first, then highest fixed [N, N] <= desired,
        // then highest variable [min, max] where max >= 60.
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
        // If sensor only advertised <=30 in standard list, request [60, 60] for CamX high-fps override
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

    /**
     * Hooked from cj/u.smali before MediaRecorder.setVideoFrameRate(fps).
     * Fixes the 29.974fps VLC output when user selected 60 or 120 FPS.
     */
    public static int adjustRecorderFps(int origFps) {
        int out = origFps;
        if (sSelectedVideoFps >= 60 && origFps < sSelectedVideoFps) {
            // Respect real negotiated ceiling so encoder timestamps match sensor cadence
            int target = Math.max(sNegotiatedFps, Math.min(sSelectedVideoFps, 120));
            if (target >= 60) {
                out = target;
            }
        }
        StarlightLogger.i("VIDEO", "MediaRecorder.setVideoFrameRate orig=" + origFps
                + " selected=" + sSelectedVideoFps + " negotiated=" + sNegotiatedFps + " -> final=" + out);
        return out;
    }

    /**
     * Hooked from cj/u.smali before MediaRecorder.setVideoEncodingBitRate(bps).
     * Raises bitrate cleanly for high-FPS 1080p60/120 & 4K60 recordings.
     */
    public static int adjustRecorderBitrate(int origBitrate) {
        int out = origBitrate;
        if (sSelectedVideoFps >= 120) {
            out = Math.max(origBitrate, 80_000_000);
        } else if (sSelectedVideoFps >= 60) {
            out = Math.max(origBitrate, 55_000_000);
        } else {
            out = Math.max(origBitrate, 36_000_000);
        }
        if (out != origBitrate) {
            StarlightLogger.i("VIDEO", "MediaRecorder bitrate boosted " + origBitrate + " -> " + out);
        }
        return out;
    }

    /**
     * Hooked from VideoModule.updateVideoStabilization(La0/p5;Z).
     * Fixes the zoomed-in ~1.45x Video 1x FOV crop by disabling automatic EIS crop
     * when Video 1x FOV Alignment is enabled (ShootSteady can still override it).
     */
    public static boolean resolveVideoEis(boolean requestedEis) {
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
