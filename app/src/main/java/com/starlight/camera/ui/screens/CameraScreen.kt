package com.starlight.camera.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.CamcorderProfile
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.starlight.camera.R
import com.starlight.camera.data.LeicaStyle
import com.starlight.camera.data.VideoFovAlignment
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.ui.components.AssistLiveModeHud
import com.starlight.camera.ui.components.LiquidGlassModesDrawer
import com.starlight.camera.ui.components.StarlightRainbowBar
import com.starlight.camera.ui.components.TelemetryGlassPill
import com.starlight.camera.ui.components.TopBarLeicaAndStarPair
import com.starlight.camera.ui.components.VideoSubmenuTray
import com.starlight.camera.ui.components.liquidGlassSurface
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.CaptureMode
import com.starlight.camera.viewmodel.FlashOption
import com.starlight.camera.viewmodel.StarlightUiState
import com.starlight.camera.viewmodel.StarlightViewModel
import kotlinx.coroutines.delay
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Native MIUI Camera 6.1 + ColorOS 17 "Living Flow" Liquid Soft Glass Camera Screen.
 * Zero floating viewfinder rails:
 * - Photo/picture modes: compact Star (✦) button sits cleanly beside the top Leica badge.
 * - Video modes: SR button sits cleanly inside the expandable Video Submenu.
 * - Live Stream mode: first-class mode (Assist Cam rebuilt) inside the Mode carousel & Modes sheet.
 * - Main Camera Settings gear controls every Starlight option from one unified screen.
 * Credits: Starlight.
 */
@Composable
fun CameraScreen(
    viewModel: StarlightViewModel,
    onOpenSettings: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        hasAudioPermission = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        val toRequest = mutableListOf<String>()
        if (!hasCameraPermission) toRequest.add(Manifest.permission.CAMERA)
        if (!hasAudioPermission) toRequest.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            toRequest.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (toRequest.isNotEmpty()) {
            permissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    LaunchedEffect(state.bannerMessage) {
        if (state.bannerMessage != null) {
            delay(2400L)
            viewModel.clearBanner()
        }
    }

    var flashShutterOverlay by remember { mutableStateOf(false) }
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1100L)
            focusTapOffset = null
        }
    }

    LaunchedEffect(flashShutterOverlay) {
        if (flashShutterOverlay) {
            delay(110L)
            flashShutterOverlay = false
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val streamExecutor = remember { Executors.newSingleThreadExecutor() }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var cameraBindError by remember { mutableStateOf<String?>(null) }

    val bindModeKey = when {
        state.captureMode.isLiveMode -> "LIVE"
        state.captureMode.isVideoLike -> "VIDEO"
        else -> "PHOTO"
    }

    LaunchedEffect(hasCameraPermission, state.isFrontCamera, bindModeKey, state.videoResolution4k) {
        if (!hasCameraPermission) return@LaunchedEffect
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val cameraProvider = providerFuture.get()
                val preferredSelector = if (state.isFrontCamera) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val selector = when {
                    cameraProvider.hasCamera(preferredSelector) -> preferredSelector
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> null
                }
                if (selector == null) {
                    cameraBindError = "No camera hardware detected on this device"
                    return@addListener
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val imgCap = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()

                val vidCap: VideoCapture<Recorder>? = if (bindModeKey == "VIDEO" &&
                    hasSupportedVideoEncoderProfiles(context, selector == CameraSelector.DEFAULT_FRONT_CAMERA)
                ) {
                    val preferredQualities = if (state.videoResolution4k) {
                        listOf(Quality.UHD, Quality.FHD, Quality.HD, Quality.SD, Quality.LOWEST)
                    } else {
                        listOf(Quality.FHD, Quality.HD, Quality.SD, Quality.LOWEST)
                    }
                    val qualitySelector = QualitySelector.fromOrderedList(
                        preferredQualities,
                        FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                    )
                    val recorder = Recorder.Builder()
                        .setQualitySelector(qualitySelector)
                        .build()
                    VideoCapture.withOutput(recorder)
                } else {
                    null
                }

                val analysis = if (bindModeKey == "LIVE") {
                    ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build().also { analyzer ->
                            analyzer.setAnalyzer(streamExecutor) { proxy ->
                                try {
                                    if (viewModel.liveStreamEngine.isRunning()) {
                                        val quality = viewModel.uiState.value.settings.streamQuality
                                        val jpeg = imageProxyToJpeg(proxy, quality.maxWidth, quality.jpegQuality)
                                        if (jpeg != null) {
                                            viewModel.pushLivePreviewJpeg(jpeg)
                                        }
                                    }
                                } catch (_: Throwable) {
                                } finally {
                                    proxy.close()
                                }
                            }
                        }
                } else {
                    null
                }

                cameraProvider.unbindAll()
                val camera = when {
                    bindModeKey == "VIDEO" && vidCap != null ->
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap)
                    bindModeKey == "LIVE" && analysis != null ->
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap, analysis)
                    else ->
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
                }
                boundCamera = camera
                imageCapture = imgCap
                videoCapture = vidCap
                cameraBindError = null
            } catch (t: Throwable) {
                Log.w("StarlightCamera", "CameraX bind failed: ${t.message}")
                cameraBindError = "Camera preview unavailable — open Studio to run StarUpscale"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                activeRecording?.stop()
            } catch (_: Throwable) {
            }
            streamExecutor.shutdown()
        }
    }

    LaunchedEffect(boundCamera, state.zoomRatio) {
        val cam = boundCamera ?: return@LaunchedEffect
        val zoomState = cam.cameraInfo.zoomState.value
        val minZ = zoomState?.minZoomRatio ?: 1.0f
        val maxZ = zoomState?.maxZoomRatio ?: 8.0f
        cam.cameraControl.setZoomRatio(state.zoomRatio.coerceIn(minZ, maxZ))
    }

    LaunchedEffect(boundCamera, state.exposureIndex) {
        val cam = boundCamera ?: return@LaunchedEffect
        val range = cam.cameraInfo.exposureState.exposureCompensationRange
        if (range.lower < range.upper) {
            cam.cameraControl.setExposureCompensationIndex(
                state.exposureIndex.coerceIn(range.lower, range.upper)
            )
        }
    }

    LaunchedEffect(imageCapture, state.flashOption) {
        imageCapture?.flashMode = when (state.flashOption) {
            FlashOption.OFF -> ImageCapture.FLASH_MODE_OFF
            FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
            FlashOption.ON -> ImageCapture.FLASH_MODE_ON
        }
    }

    fun executePhotoCapture() {
        val cap = imageCapture
        if (cap == null) {
            viewModel.showBanner("Camera initializing...")
            return
        }
        val outFile = viewModel.createNextCaptureFile(isVideo = false)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        flashShutterOverlay = true
        cap.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    viewModel.onPhotoCaptured(outFile)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("StarlightCamera", "Photo capture failed", exception)
                    viewModel.showBanner("Capture failed: ${exception.message}")
                }
            }
        )
    }

    // Respond to Assist Cam HTTP /control/capture remote triggers
    LaunchedEffect(state.remoteCaptureTick) {
        if (state.remoteCaptureTick > 0) {
            executePhotoCapture()
        }
    }

    @SuppressLint("MissingPermission")
    fun toggleVideoRecording() {
        val existing = activeRecording
        if (existing != null) {
            existing.stop()
            activeRecording = null
            viewModel.setRecordingState(false, 0)
            return
        }
        val vidCap = videoCapture
        if (vidCap == null) {
            viewModel.showBanner("Video encoder profiles unavailable on this camera")
            return
        }
        val outFile = viewModel.createNextCaptureFile(isVideo = true)
        val options = FileOutputOptions.Builder(outFile).build()
        var pending = vidCap.output.prepareRecording(context, options)
        if (hasAudioPermission) {
            pending = pending.withAudioEnabled()
        }
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> viewModel.setRecordingState(true, 0)
                is VideoRecordEvent.Status -> {
                    val secs = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos).toInt()
                    viewModel.setRecordingState(true, secs)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    viewModel.setRecordingState(false, 0)
                    if (!event.hasError()) {
                        viewModel.onVideoCaptured(outFile)
                    } else {
                        viewModel.showBanner("Video error (${event.error})")
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StarlightColors.PureBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. NATIVE MIUI 6.1 TOP BAR (Leica + Star ✦ in photo modes, Video Submenu trigger in video modes, Live pill in Live mode)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (state.settings.cpuGpuOverlay) {
                TelemetryGlassPill(
                    telemetry = state.telemetry,
                    glassEnabled = state.settings.glassUi,
                    glassIntensity = state.settings.glassIntensity,
                    isProcessingSr = state.isProcessingSr
                )
                Spacer(Modifier.height(6.dp))
            }

            NativeMiuiTopBar(
                state = state,
                onCycleFlash = viewModel::cycleFlash,
                onToggleHdr = viewModel::toggleHdrNet,
                onToggleLeica = viewModel::toggleLeicaStyle,
                onTapPhotoStar = viewModel::togglePhotoStarUpscale,
                onHoldPhotoStar = { viewModel.triggerHoldUpscale(forceVideo = false) },
                onToggleVideoSubmenu = { viewModel.setVideoSubmenuOpen(!state.videoSubmenuOpen) },
                onToggleGrid = viewModel::toggleGrid,
                onOpenSettings = onOpenSettings
            )
        }

        // 2. CLEAN FULL-BLEED VIEWFINDER (NO FLOATING SIDE RAILS!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF070A10))
        ) {
            if (hasCameraPermission && cameraBindError == null) {
                AndroidView(
                    factory = {
                        previewView.setOnTouchListener { view, event ->
                            if (event.action == MotionEvent.ACTION_UP) {
                                focusTapOffset = Offset(event.x, event.y)
                                val point = previewView.meteringPointFactory.createPoint(event.x, event.y)
                                val action = FocusMeteringAction.Builder(point)
                                    .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                    .build()
                                boundCamera?.cameraControl?.startFocusAndMetering(action)
                                view.performClick()
                            }
                            true
                        }
                        previewView
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("camera_preview")
                )
            } else {
                CameraPermissionPlaceholder(
                    hasPermission = hasCameraPermission,
                    errorMessage = cameraBindError,
                    onRequestPermission = {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    },
                    onOpenStudio = onOpenStudio
                )
            }

            if (state.gridEnabled) {
                RuleOfThirdsGrid(modifier = Modifier.fillMaxSize())
            }

            // Leica Authentic subtle optical vignette (zero white preview bug!)
            if (state.captureMode.isPhotoLike && state.settings.leicaStyle == LeicaStyle.AUTHENTIC) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color.Transparent, Color(0x52000000))
                            )
                        )
                )
            }

            // Movie Effects 2.39:1 subtle cinema bars preview
            if (state.captureMode == CaptureMode.MOVIE_EFFECTS) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .align(Alignment.TopCenter)
                        .background(Color(0xCC000000))
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .align(Alignment.BottomCenter)
                        .background(Color(0xCC000000))
                )
            }

            // Tap-to-focus luminous reticle
            focusTapOffset?.let { tap ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset((tap.x - 36).roundToInt(), (tap.y - 36).roundToInt()) }
                        .size(72.dp)
                        .border(1.5.dp, StarlightColors.LuminousCyan, CircleShape)
                )
            }

            // Expandable Video Submenu (contains Video SR toggle — Video modes ONLY!)
            if (state.captureMode.isVideoLike) {
                VideoSubmenuTray(
                    visible = state.videoSubmenuOpen,
                    state = state,
                    onToggleResolution = viewModel::toggleVideoResolution,
                    onToggleFps = viewModel::toggleVideoFps,
                    onCycleStab = {
                        val all = VideoStabilizationMode.entries
                        val next = all[(all.indexOf(state.settings.videoStabilization) + 1) % all.size]
                        viewModel.setStabilization(next)
                    },
                    onToggleFov = {
                        val next = if (state.settings.videoFovAlignment == VideoFovAlignment.OPLUS_MATCH) {
                            VideoFovAlignment.NATIVE
                        } else {
                            VideoFovAlignment.OPLUS_MATCH
                        }
                        viewModel.setVideoFovAlignment(next)
                    },
                    onTapVideoSr = viewModel::toggleVideoSr,
                    onHoldVideoSr = { viewModel.triggerHoldUpscale(forceVideo = true) },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .widthIn(max = 460.dp)
                )
            }

            // Assist Cam -> Live Stream Mode HUD (Live Stream mode ONLY!)
            if (state.captureMode.isLiveMode) {
                AssistLiveModeHud(
                    stats = state.liveStats,
                    transport = state.settings.streamTransport,
                    port = state.settings.livePort,
                    authEnabled = state.settings.liveAuthEnabled,
                    remoteApiEnabled = state.settings.remoteControlEnabled,
                    glassEnabled = state.settings.glassUi,
                    glassIntensity = state.settings.glassIntensity,
                    onCopyUrl = { url ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("Starlight Live URL", url))
                        viewModel.showBanner("Copied $url")
                    },
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .widthIn(max = 460.dp)
                )
            }

            // Video Recording badge
            if (state.isRecording) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .clip(CircleShape)
                        .background(Color(0xD91A0909))
                        .border(1.dp, StarlightColors.LeicaCrimson, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(StarlightColors.LeicaCrimson)
                    )
                    Text(
                        text = String.format(
                            Locale.US,
                            "%02d:%02d",
                            state.recordingSeconds / 60,
                            state.recordingSeconds % 60
                        ),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }

            // Slim luminous status toast pill
            val activeNotice = state.srStatusText ?: state.bannerMessage
            androidx.compose.animation.AnimatedVisibility(
                visible = activeNotice != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (state.captureMode.isLiveMode || state.videoSubmenuOpen) 118.dp else 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .liquidGlassSurface(
                            enabled = state.settings.glassUi,
                            intensity = state.settings.glassIntensity,
                            shape = CircleShape
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = activeNotice.orEmpty(),
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = StarlightColors.TextPrimary
                    )
                }
            }

            // Pro mode EV compensation slider
            androidx.compose.animation.AnimatedVisibility(
                visible = state.proExposureVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 60.dp, start = 48.dp, end = 48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .liquidGlassSurface(
                            enabled = state.settings.glassUi,
                            intensity = state.settings.glassIntensity,
                            shape = CircleShape
                        )
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EV ${if (state.exposureIndex > 0) "+" else ""}${state.exposureIndex}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = StarlightColors.LuminousCyan
                    )
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = state.exposureIndex.toFloat(),
                        onValueChange = { viewModel.setExposureIndex(it.roundToInt()) },
                        valueRange = -6f..6f,
                        colors = SliderDefaults.colors(
                            thumbColor = StarlightColors.LuminousCyan,
                            activeTrackColor = StarlightColors.LuminousCyan
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Bottom Center Zoom Pill (0.6× · 1× · 2× · 5×)
            ZoomPillSelector(
                currentZoom = state.zoomRatio,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onSelectZoom = viewModel::setZoomRatio,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
            )

            // ColorOS 17 Liquid Glass Camera Modes Drawer (Supermoon, Movie Effects, Live Stream, 108MP, etc.)
            LiquidGlassModesDrawer(
                visible = state.modesDrawerOpen,
                selectedMode = state.captureMode,
                highResLabel = state.settings.deviceProfile.highResLabel,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onSelectMode = viewModel::setCaptureMode,
                onDismiss = { viewModel.setModesDrawerOpen(false) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
                    .widthIn(max = 520.dp)
            )

            if (flashShutterOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.42f))
                )
            }
        }

        // 3. BOTTOM SHUTTER DOCK, NATIVE MODE CAROUSEL & SLIM PROCESSING BAR
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(StarlightColors.PureBlack)
                .padding(top = 12.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PrimaryModeStrip(
                selectedMode = state.captureMode,
                highResLabel = state.settings.deviceProfile.highResLabel,
                modesDrawerOpen = state.modesDrawerOpen,
                onSelectMode = viewModel::setCaptureMode,
                onToggleMore = { viewModel.setModesDrawerOpen(!state.modesDrawerOpen) }
            )

            Spacer(Modifier.height(14.dp))

            ShutterDockRow(
                mode = state.captureMode,
                isRecording = state.isRecording,
                isLiveStreaming = state.liveStats.isLive,
                latestThumbnail = state.mediaItems.firstOrNull()?.file,
                isProcessingSr = state.isProcessingSr,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onSwitchCamera = viewModel::toggleFrontCamera,
                onShutterClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    when {
                        state.captureMode.isLiveMode -> viewModel.toggleLiveStream()
                        state.captureMode.isVideoLike -> toggleVideoRecording()
                        else -> executePhotoCapture()
                    }
                },
                onOpenStudio = onOpenStudio
            )

            Spacer(Modifier.height(8.dp))

            StarlightRainbowBar(
                isRunning = state.isProcessingSr,
                progress = state.srProgress,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}

@Composable
private fun NativeMiuiTopBar(
    state: StarlightUiState,
    onCycleFlash: () -> Unit,
    onToggleHdr: () -> Unit,
    onToggleLeica: () -> Unit,
    onTapPhotoStar: () -> Unit,
    onHoldPhotoStar: () -> Unit,
    onToggleVideoSubmenu: () -> Unit,
    onToggleGrid: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Flash + HDR
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopBarCircleButton(
                active = state.flashOption != FlashOption.OFF,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onClick = onCycleFlash,
                tag = "top_flash_button"
            ) {
                val icon = when (state.flashOption) {
                    FlashOption.OFF -> Icons.Rounded.FlashOff
                    FlashOption.AUTO -> Icons.Rounded.FlashAuto
                    FlashOption.ON -> Icons.Rounded.FlashOn
                }
                Icon(
                    imageVector = icon,
                    contentDescription = stringResource(R.string.cd_flash),
                    tint = if (state.flashOption != FlashOption.OFF) StarlightColors.OnLuminousCyan else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            TopBarCircleButton(
                active = state.hdrNetEnabled,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onClick = onToggleHdr,
                tag = "top_hdr_button"
            ) {
                Icon(
                    imageVector = Icons.Rounded.WbSunny,
                    contentDescription = stringResource(R.string.cd_hdr),
                    tint = if (state.hdrNetEnabled) StarlightColors.OnLuminousCyan else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Center: Mode-native control group
        when {
            state.captureMode.isPhotoLike -> {
                TopBarLeicaAndStarPair(
                    leicaStyle = state.settings.leicaStyle,
                    showStarButton = state.settings.showUpscaleButton,
                    starAutoEnabled = state.settings.autoUpscalePhoto,
                    scaleFactor = state.settings.upscaleScale,
                    glassEnabled = state.settings.glassUi,
                    glassIntensity = state.settings.glassIntensity,
                    counterGlow = state.settings.luminousCounterGlow,
                    springMotion = state.settings.fluidSpringMotion,
                    onToggleLeica = onToggleLeica,
                    onTapStar = onTapPhotoStar,
                    onHoldStar = onHoldPhotoStar
                )
            }

            state.captureMode.isVideoLike -> {
                Row(
                    modifier = Modifier
                        .testTag("video_submenu_toggle_button")
                        .height(36.dp)
                        .liquidGlassSurface(
                            enabled = state.settings.glassUi,
                            intensity = state.settings.glassIntensity,
                            shape = CircleShape,
                            accentBorder = if (state.settings.autoUpscaleVideo) StarlightColors.LuminousCyan else StarlightColors.GlassBorder
                        )
                        .clickable(onClick = onToggleVideoSubmenu)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${if (state.videoResolution4k) "4K" else "1080p"} · ${state.videoFps}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StarlightColors.TextPrimary
                    )
                    if (state.settings.autoUpscaleVideo && !state.settings.potatoMode) {
                        Text(
                            text = "SR",
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = StarlightColors.LuminousCyan
                        )
                    }
                    Icon(
                        imageVector = if (state.videoSubmenuOpen) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_video_submenu),
                        tint = StarlightColors.LuminousCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            else -> {
                // Live Stream Mode top indicator
                Row(
                    modifier = Modifier
                        .height(36.dp)
                        .liquidGlassSurface(
                            enabled = state.settings.glassUi,
                            intensity = state.settings.glassIntensity,
                            shape = CircleShape,
                            accentBorder = StarlightColors.LeicaCrimson
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sensors,
                        contentDescription = null,
                        tint = if (state.liveStats.isLive) StarlightColors.LeicaCrimson else StarlightColors.LuminousCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (state.liveStats.isLive) "ON AIR" else "ASSIST LIVE",
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = StarlightColors.TextPrimary
                    )
                }
            }
        }

        // Right: Grid + Main Camera Settings gear (unified hub for everything)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TopBarCircleButton(
                active = state.gridEnabled,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onClick = onToggleGrid,
                tag = "top_grid_button"
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridOn,
                    contentDescription = "Toggle grid",
                    tint = if (state.gridEnabled) StarlightColors.OnLuminousCyan else Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }

            TopBarCircleButton(
                active = false,
                glassEnabled = state.settings.glassUi,
                glassIntensity = state.settings.glassIntensity,
                onClick = onOpenSettings,
                tag = "settings_button"
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun TopBarCircleButton(
    active: Boolean,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onClick: () -> Unit,
    tag: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(tag)
            .size(36.dp)
            .clip(CircleShape)
            .then(
                if (active) {
                    Modifier.background(StarlightColors.LuminousCyan)
                } else {
                    Modifier.liquidGlassSurface(
                        enabled = glassEnabled,
                        intensity = glassIntensity,
                        shape = CircleShape
                    )
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun PrimaryModeStrip(
    selectedMode: CaptureMode,
    highResLabel: String,
    modesDrawerOpen: Boolean,
    onSelectMode: (CaptureMode) -> Unit,
    onToggleMore: () -> Unit
) {
    val primaryModes = listOf(
        CaptureMode.PRO,
        CaptureMode.PORTRAIT,
        CaptureMode.PHOTO,
        CaptureMode.VIDEO,
        CaptureMode.LIVE_STREAM
    )
    val isExtraSelected = !selectedMode.inPrimaryStrip
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        primaryModes.forEach { mode ->
            val selected = selectedMode == mode && !modesDrawerOpen
            Column(
                modifier = Modifier
                    .testTag("mode_tab_${mode.name.lowercase()}")
                    .clip(CircleShape)
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = mode.label,
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = when {
                        selected && mode.isLiveMode -> StarlightColors.LeicaCrimson
                        selected -> StarlightColors.ChampagneGold
                        else -> StarlightColors.TextSecondary
                    }
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(if (selected) 5.dp else 0.dp)
                        .clip(CircleShape)
                        .background(if (mode.isLiveMode) StarlightColors.LeicaCrimson else StarlightColors.ChampagneGold)
                )
            }
        }

        // More Modes drawer trigger (Supermoon, Movie Effects, 108MP/64MP, Street, Vlog, etc.)
        val moreLabel = if (isExtraSelected) {
            if (selectedMode == CaptureMode.ULTRA_RES) highResLabel else selectedMode.label
        } else {
            stringResource(R.string.mode_more)
        }
        Column(
            modifier = Modifier
                .testTag("mode_tab_more")
                .clip(CircleShape)
                .clickable(onClick = onToggleMore)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = moreLabel,
                fontFamily = SpaceGroteskFamily,
                fontSize = 12.5.sp,
                fontWeight = if (modesDrawerOpen || isExtraSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (modesDrawerOpen || isExtraSelected) StarlightColors.LuminousCyan else StarlightColors.TextSecondary
            )
            Spacer(Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .size(if (modesDrawerOpen || isExtraSelected) 5.dp else 0.dp)
                    .clip(CircleShape)
                    .background(StarlightColors.LuminousCyan)
            )
        }
    }
}

@Composable
private fun ZoomPillSelector(
    currentZoom: Float,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val stops = listOf(0.6f, 1.0f, 2.0f, 5.0f)
    Row(
        modifier = modifier
            .liquidGlassSurface(
                enabled = glassEnabled,
                intensity = glassIntensity,
                shape = CircleShape
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stops.forEach { stop ->
            val selected = kotlin.math.abs(currentZoom - stop) < 0.25f
            val text = when {
                stop == 0.6f -> if (selected) ".6×" else ".6"
                selected -> "${stop.toInt()}×"
                else -> "${stop.toInt()}"
            }
            Box(
                modifier = Modifier
                    .testTag("zoom_${stop}_button")
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color(0x477CE0FF) else Color.Transparent)
                    .clickable { onSelectZoom(stop) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) StarlightColors.ChampagneGold else Color.White
                )
            }
        }
    }
}

@Composable
private fun ShutterDockRow(
    mode: CaptureMode,
    isRecording: Boolean,
    isLiveStreaming: Boolean,
    latestThumbnail: File?,
    isProcessingSr: Boolean,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onSwitchCamera: () -> Unit,
    onShutterClick: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val shutterScale by animateFloatAsState(
        targetValue = if (isRecording || isLiveStreaming) 0.93f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 380f),
        label = "shutterScale"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Gallery / Starlight Studio Thumbnail
        Box(
            modifier = Modifier
                .testTag("gallery_studio_button")
                .size(52.dp)
                .clip(CircleShape)
                .liquidGlassSurface(
                    enabled = glassEnabled,
                    intensity = glassIntensity,
                    shape = CircleShape,
                    accentBorder = if (isProcessingSr) StarlightColors.LuminousCyan else StarlightColors.GlassBorder
                )
                .clickable(onClick = onOpenStudio),
            contentAlignment = Alignment.Center
        ) {
            if (latestThumbnail != null && latestThumbnail.exists()) {
                AsyncImage(
                    model = latestThumbnail,
                    contentDescription = stringResource(R.string.cd_gallery_preview),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = stringResource(R.string.cd_gallery_preview),
                    tint = StarlightColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Main Shutter / Video / Go Live Button
        Box(
            modifier = Modifier
                .testTag("shutter_button")
                .size(76.dp)
                .scale(shutterScale)
                .clip(CircleShape)
                .border(
                    width = 3.5.dp,
                    color = when {
                        mode.isLiveMode && isLiveStreaming -> StarlightColors.LeicaCrimson
                        mode.isLiveMode -> StarlightColors.LuminousCyan
                        else -> Color.White
                    },
                    shape = CircleShape
                )
                .clickable(onClick = onShutterClick),
            contentAlignment = Alignment.Center
        ) {
            when {
                isRecording || isLiveStreaming -> {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(StarlightColors.LeicaCrimson),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = if (mode.isLiveMode) stringResource(R.string.cd_shutter_live_stop)
                            else stringResource(R.string.cd_shutter_video_stop),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                mode.isLiveMode -> {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(StarlightColors.LeicaCrimson),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "LIVE",
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            letterSpacing = 1.sp,
                            color = Color.White
                        )
                    }
                }
                mode.isVideoLike -> {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(StarlightColors.LeicaCrimson)
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }
        }

        // Switch Front/Rear Camera
        Box(
            modifier = Modifier
                .testTag("switch_camera_button")
                .size(52.dp)
                .liquidGlassSurface(
                    enabled = glassEnabled,
                    intensity = glassIntensity,
                    shape = CircleShape
                )
                .clickable(onClick = onSwitchCamera),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Cameraswitch,
                contentDescription = stringResource(R.string.cd_switch_camera),
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val lineColor = Color.White.copy(alpha = 0.24f)
        val thirdW = size.width / 3f
        val thirdH = size.height / 3f
        drawLine(lineColor, Offset(thirdW, 0f), Offset(thirdW, size.height), strokeWidth = 1f)
        drawLine(lineColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), strokeWidth = 1f)
        drawLine(lineColor, Offset(0f, thirdH), Offset(size.width, thirdH), strokeWidth = 1f)
        drawLine(lineColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), strokeWidth = 1f)
    }
}

@Composable
private fun CameraPermissionPlaceholder(
    hasPermission: Boolean,
    errorMessage: String?,
    onRequestPermission: () -> Unit,
    onOpenStudio: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(Color(0x287CE0FF))
                .border(1.dp, StarlightColors.GlassBorderCyan, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Camera,
                contentDescription = null,
                tint = StarlightColors.LuminousCyan,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (!hasPermission) stringResource(R.string.permission_camera_title) else "Camera Preview Unavailable",
            fontFamily = SpaceGroteskFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = StarlightColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = errorMessage ?: stringResource(R.string.permission_camera_body),
            fontSize = 13.5.sp,
            color = StarlightColors.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        if (!hasPermission) {
            Button(
                onClick = onRequestPermission,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StarlightColors.LuminousCyan,
                    contentColor = StarlightColors.OnLuminousCyan
                ),
                modifier = Modifier.testTag("grant_camera_permission_button")
            ) {
                Text(stringResource(R.string.permission_camera_button), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
        }
        OutlinedButton(
            onClick = onOpenStudio,
            modifier = Modifier.testTag("placeholder_open_studio_button")
        ) {
            Text(stringResource(R.string.permission_open_studio), color = StarlightColors.LuminousCyan)
        }
    }
}

private fun imageProxyToJpeg(image: ImageProxy, maxWidth: Int, quality: Int): ByteArray? {
    val yBuffer = image.planes[0].buffer
    val uBuffer = image.planes[1].buffer
    val vBuffer = image.planes[2].buffer
    val ySize = yBuffer.remaining()
    val uSize = uBuffer.remaining()
    val vSize = vBuffer.remaining()
    val nv21 = ByteArray(ySize + uSize + vSize)
    yBuffer.get(nv21, 0, ySize)
    vBuffer.get(nv21, ySize, vSize)
    uBuffer.get(nv21, ySize + vSize, uSize)
    val yuv = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
    val rawOut = ByteArrayOutputStream()
    yuv.compressToJpeg(Rect(0, 0, image.width, image.height), quality, rawOut)
    val rawBytes = rawOut.toByteArray()
    if (image.width <= maxWidth) return rawBytes
    val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return rawBytes
    val targetH = ((bmp.height.toFloat() / bmp.width.toFloat()) * maxWidth).roundToInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(bmp, maxWidth, targetH, true)
    bmp.recycle()
    val finalOut = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, finalOut)
    scaled.recycle()
    return finalOut.toByteArray()
}

private fun hasSupportedVideoEncoderProfiles(context: Context, isFront: Boolean): Boolean {
    return try {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
        val targetFacing = if (isFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            val facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
            facing == targetFacing
        } ?: manager.cameraIdList.firstOrNull() ?: return false

        val qualities = intArrayOf(
            CamcorderProfile.QUALITY_2160P,
            CamcorderProfile.QUALITY_1080P,
            CamcorderProfile.QUALITY_720P,
            CamcorderProfile.QUALITY_480P,
            CamcorderProfile.QUALITY_HIGH,
            CamcorderProfile.QUALITY_LOW
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            qualities.any { q ->
                val profiles = CamcorderProfile.getAll(cameraId, q)
                profiles != null && profiles.videoProfiles.isNotEmpty()
            }
        } else {
            val numericId = cameraId.toIntOrNull()
            qualities.any { q ->
                if (numericId != null) {
                    CamcorderProfile.hasProfile(numericId, q)
                } else {
                    CamcorderProfile.hasProfile(q)
                }
            }
        }
    } catch (_: Throwable) {
        false
    }
}

