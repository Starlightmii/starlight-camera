package com.starlight.camera.camera2

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import com.starlight.camera.StarlightEngineBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream

data class HalCameraDescriptor(
    val cameraId: String,
    val role: String,
    val facing: Int,
    val hardwareLevel: String,
    val focalLengthMm: Float,
    val aperture: Float,
    val normalMaxJpeg: Size,
    val highResMaxJpeg: Size?,
    val maxDigitalZoom: Float,
    val isoRange: IntRange,
    val exposureRangeNs: LongRange,
    val supportsRaw: Boolean,
    val supportsHighSpeed120: Boolean,
    val supportsHighSpeed240: Boolean,
    val supportsEis: Boolean
) {
    val highResMp: Int
        get() {
            val s = highResMaxJpeg ?: normalMaxJpeg
            return ((s.width.toLong() * s.height.toLong()) / 1_000_000L).toInt()
        }
}

data class SweetHalProbeReport(
    val cameras: List<HalCameraDescriptor>,
    val wideId: String,
    val ultraWideId: String?,
    val macroId: String?,
    val frontId: String?,
    val logicalDepthId: String?,
    val detectedHighResLabel: String, // "108 MP" on sweet / sweetin Pro Max, "64 MP" on sweetin standard, etc.
    val highResSize: Size
)

/**
 * Native Camera2 HAL prober and direct 64 MP / 108 MP / High-Speed session controller
 * tailored to sweet (108 MP S5KHM2) & sweetin (64 MP GW3 / 108 MP HM2) on ColorOS 17 CamX HAL.
 *
 * Implements the hardware-proven `hires108-probe` path:
 * - Public camera "0" opens with a 1440x1080 preview + 12000x9000 (108 MP) or 9248x6936 (64 MP) JPEG ImageReader.
 * - Fires a clean TEMPLATE_STILL_CAPTURE omitting JPEG_QUALITY & CONTROL_AF_MODE to avoid CamX's
 *   verified `UnsupportedOperationException: Expected native type 1, but got 0`.
 * Credits: Starlight.
 */
class SweetCameraHalEngine(private val context: Context) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    fun probeHardware(): SweetHalProbeReport {
        val descriptors = mutableListOf<HalCameraDescriptor>()
        val ids = try {
            cameraManager.cameraIdList
        } catch (_: Throwable) {
            emptyArray()
        }

        for (id in ids) {
            try {
                val c = cameraManager.getCameraCharacteristics(id)
                val facing = c.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
                val hwLevelInt = c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL) ?: -1
                val hwLevel = when (hwLevelInt) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                    else -> "LEGACY"
                }
                val focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4.7f
                val aperture = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull() ?: 1.9f
                val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
                val highResSizes = map?.getHighResolutionOutputSizes(ImageFormat.JPEG)?.toList().orEmpty()
                val normalMax = jpegSizes.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: Size(4000, 3000)
                val allHigh = (jpegSizes + highResSizes)
                    .maxByOrNull { it.width.toLong() * it.height.toLong() }
                val highResCandidate = allHigh?.takeIf {
                    it.width.toLong() * it.height.toLong() > normalMax.width.toLong() * normalMax.height.toLong() ||
                        it.width >= 8000
                }

                val maxZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 10f
                val isoR = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) ?: Range(50, 2000)
                val expR = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                    ?: Range(41_580L, 39_078_949_140L)
                val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet().orEmpty()
                val supportsRaw = CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW in caps
                val hsRanges = map?.highSpeedVideoFpsRanges?.toList().orEmpty()
                val hs120 = hsRanges.any { it.upper >= 120 }
                val hs240 = hsRanges.any { it.upper >= 240 }
                val eisModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                    ?.toSet().orEmpty()
                val supportsEis = CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON in eisModes

                val role = when {
                    facing == CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    id == "0" -> "Wide Primary"
                    id == "7" || focal < 2.2f -> "UltraWide"
                    id == "3" -> "Macro"
                    id == "2" -> "Depth"
                    id == "8" -> "Logical Depth+Wide"
                    else -> "Aux Back ($id)"
                }

                descriptors.add(
                    HalCameraDescriptor(
                        cameraId = id,
                        role = role,
                        facing = facing,
                        hardwareLevel = hwLevel,
                        focalLengthMm = focal,
                        aperture = aperture,
                        normalMaxJpeg = normalMax,
                        highResMaxJpeg = highResCandidate,
                        maxDigitalZoom = maxZoom,
                        isoRange = isoR.lower..isoR.upper,
                        exposureRangeNs = expR.lower..expR.upper,
                        supportsRaw = supportsRaw,
                        supportsHighSpeed120 = hs120,
                        supportsHighSpeed240 = hs240,
                        supportsEis = supportsEis
                    )
                )
            } catch (_: Throwable) {
            }
        }

        val wide = descriptors.firstOrNull { it.cameraId == "0" }
            ?: descriptors.firstOrNull { it.facing == CameraCharacteristics.LENS_FACING_BACK }
        val uw = descriptors.firstOrNull { it.role == "UltraWide" }
        val macro = descriptors.firstOrNull { it.role == "Macro" }
        val front = descriptors.firstOrNull { it.facing == CameraCharacteristics.LENS_FACING_FRONT }
        val depth = descriptors.firstOrNull { it.role == "Logical Depth+Wide" }

        // Detect 108 MP (sweet / sweetin Pro Max) vs 64 MP (sweetin standard) vs 50 MP / 12 MP
        val chosenHiRes = when {
            wide?.highResMaxJpeg != null -> wide.highResMaxJpeg
            else -> {
                val mp = ((wide?.normalMaxJpeg?.width?.toLong() ?: 4000L) * (wide?.normalMaxJpeg?.height?.toLong() ?: 3000L))
                if (mp >= 60_000_000L) wide!!.normalMaxJpeg else Size(12000, 9000)
            }
        }
        val mpInt = ((chosenHiRes.width.toLong() * chosenHiRes.height.toLong()) / 1_000_000L).toInt()
        val hiResLabel = when {
            mpInt >= 100 -> "108 MP"
            mpInt >= 60 -> "64 MP"
            mpInt >= 45 -> "50 MP"
            else -> "${mpInt.coerceAtLeast(12)} MP"
        }

        return SweetHalProbeReport(
            cameras = descriptors,
            wideId = wide?.cameraId ?: "0",
            ultraWideId = uw?.cameraId,
            macroId = macro?.cameraId,
            frontId = front?.cameraId,
            logicalDepthId = depth?.cameraId,
            detectedHighResLabel = hiResLabel,
            highResSize = chosenHiRes
        )
    }

    /**
     * Captures a genuine 108 MP (`12000x9000`) or 64 MP (`9248x6936`) still directly from Camera2 ID "0",
     * automatically falling back to 50 MP (`8192x6144`) or native max JPEG if the device is not sweet/sweetin.
     * Caller should unbind CameraX preview briefly before invoking and rebind immediately after completion.
     */
    @SuppressLint("MissingPermission")
    suspend fun captureDirectHighRes(
        cameraId: String,
        preferredSize: Size,
        outputFile: File
    ): Result<Size> {
        val candidates = listOf(
            preferredSize,
            Size(12000, 9000),
            Size(9248, 6936),
            Size(8192, 6144),
            Size(4000, 3000)
        ).distinct()

        for (size in candidates) {
            val attempt = trySingleHighResCapture(cameraId, size, outputFile)
            if (attempt.isSuccess) {
                return attempt
            }
            StarlightEngineBridge.logJob("HighRes ${size.width}x${size.height} fallback: ${attempt.exceptionOrNull()?.message}")
        }
        return Result.failure(IllegalStateException("Direct high-res capture failed across all sensor tiers"))
    }

    @SuppressLint("MissingPermission")
    private suspend fun trySingleHighResCapture(
        cameraId: String,
        targetSize: Size,
        outputFile: File
    ): Result<Size> {
        val thread = HandlerThread("starlight-hires-hal").apply { start() }
        val handler = Handler(thread.looper)
        val done = CompletableDeferred<Result<Size>>()
        var device: CameraDevice? = null
        var reader: ImageReader? = null
        var previewReader: ImageReader? = null

        try {
            reader = ImageReader.newInstance(targetSize.width, targetSize.height, ImageFormat.JPEG, 2)
            previewReader = ImageReader.newInstance(1440, 1080, ImageFormat.YUV_420_888, 2)

            reader.setOnImageAvailableListener({ r ->
                try {
                    val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    img.use { image ->
                        val buf = image.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        FileOutputStream(outputFile).use { fos -> fos.write(bytes) }
                        if (!done.isCompleted) {
                            done.complete(Result.success(Size(image.width, image.height)))
                        }
                    }
                } catch (t: Throwable) {
                    if (!done.isCompleted) done.complete(Result.failure(t))
                }
            }, handler)

            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    device = cam
                    try {
                        val surfaces = listOf(previewReader.surface, reader.surface)
                        val stateCb = object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(session: CameraCaptureSession) {
                                try {
                                    // Proven hires108-probe rule: clean TEMPLATE_STILL_CAPTURE WITHOUT
                                    // JPEG_QUALITY or CONTROL_AF_MODE to avoid CamX native type crash!
                                    val captureReq = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                        addTarget(reader.surface)
                                    }
                                    session.capture(
                                        captureReq.build(),
                                        object : CameraCaptureSession.CaptureCallback() {
                                            override fun onCaptureCompleted(
                                                s: CameraCaptureSession,
                                                req: CaptureRequest,
                                                res: TotalCaptureResult
                                            ) {
                                                StarlightEngineBridge.logInfo(
                                                    "Direct HAL HighRes captured ${targetSize.width}x${targetSize.height}"
                                                )
                                            }
                                        },
                                        handler
                                    )
                                } catch (t: Throwable) {
                                    if (!done.isCompleted) done.complete(Result.failure(t))
                                }
                            }

                            override fun onConfigureFailed(session: CameraCaptureSession) {
                                if (!done.isCompleted) {
                                    done.complete(Result.failure(IllegalStateException("Session configure failed")))
                                }
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val outputs = surfaces.map { OutputConfiguration(it) }
                            val config = SessionConfiguration(
                                SessionConfiguration.SESSION_REGULAR,
                                outputs,
                                { r -> handler.post(r) },
                                stateCb
                            )
                            cam.createCaptureSession(config)
                        } else {
                            @Suppress("DEPRECATION")
                            cam.createCaptureSession(surfaces, stateCb, handler)
                        }
                    } catch (t: Throwable) {
                        if (!done.isCompleted) done.complete(Result.failure(t))
                    }
                }

                override fun onDisconnected(cam: CameraDevice) {
                    cam.close()
                    if (!done.isCompleted) done.complete(Result.failure(IllegalStateException("Camera disconnected")))
                }

                override fun onError(cam: CameraDevice, error: Int) {
                    cam.close()
                    if (!done.isCompleted) done.complete(Result.failure(IllegalStateException("Camera error $error")))
                }
            }, handler)

            return withTimeoutOrNull(9500L) { done.await() }
                ?: Result.failure(IllegalStateException("HighRes capture timeout"))
        } catch (t: Throwable) {
            return Result.failure(t)
        } finally {
            try { device?.close() } catch (_: Throwable) {}
            try { reader?.close() } catch (_: Throwable) {}
            try { previewReader?.close() } catch (_: Throwable) {}
            try { thread.quitSafely() } catch (_: Throwable) {}
        }
    }
}
