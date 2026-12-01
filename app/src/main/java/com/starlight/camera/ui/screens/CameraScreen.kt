package com.starlight.camera.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Camera
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontStyle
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
import com.starlight.camera.ui.components.LiquidGlassQuickDrawer
import com.starlight.camera.ui.components.StarlightRainbowBar
import com.starlight.camera.ui.components.StarlightUpscaleChip
import com.starlight.camera.ui.components.TelemetryGlassPill
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.CaptureMode
import com.starlight.camera.viewmodel.FlashOption
import com.starlight.camera.viewmodel.LensProfile
import com.starlight.camera.viewmodel.StarlightUiState
import com.starlight.camera.viewmodel.StarlightViewModel
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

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

    // Auto-clear transient toast banners
    LaunchedEffect(state.bannerMessage) {
        if (state.bannerMessage != null) {
            delay(2400L)
            viewModel.clearBanner()
        }
    }

    var countdownRemaining by remember { mutableIntStateOf(0) }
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
            delay(120L)
            flashShutterOverlay = false
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var cameraBindError by remember { mutableStateOf<String?>(null) }

    // Bind CameraX whenever lens facing, mode, or permission changes
    LaunchedEffect(hasCameraPermission, state.isFrontCamera, state.captureMode) {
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

                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.FHD))
                    .build()
                val vidCap = VideoCapture.withOutput(recorder)

                cameraProvider.unbindAll()
                val camera = if (state.captureMode == CaptureMode.VIDEO) {
                    cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap)
                } else {
                    cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
                }
                boundCamera = camera
                imageCapture = imgCap
                videoCapture = vidCap
                cameraBindError = null
            } catch (t: Throwable) {
                Log.w("StarlightCamera", "CameraX bind failed: ${t.message}")
                cameraBindError = "Camera preview unavailable — open Studio to upscale photos"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                activeRecording?.stop()
            } catch (_: Throwable) {
            }
        }
    }

    // Apply zoom ratio & exposure bias to CameraX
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

    // Apply flash mode to ImageCapture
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
            viewModel.showBanner("Camera not ready yet")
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
            viewModel.showBanner("Video recorder initializing...")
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
                is VideoRecordEvent.Start -> {
                    viewModel.setRecordingState(true, 0)
                }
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
                        viewModel.showBanner("Video recording error (${event.error})")
                    }
                }
            }
        }
    }

    // Countdown timer effect before capture
    LaunchedEffect(countdownRemaining) {
        if (countdownRemaining > 0) {
            delay(1000L)
            if (countdownRemaining == 1) {
                countdownRemaining = 0
                executePhotoCapture()
            } else {
                countdownRemaining -= 1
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
        // 1. TOP TELEMETRY & QUICK CONTROLS BAR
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
                    isProcessingSr = state.isProcessingSr
                )
                Spacer(Modifier.height(8.dp))
            }

            TopQuickControlsRow(
                state = state,
                onCycleFlash = viewModel::cycleFlash,
                onToggleAwb = viewModel::toggleAwb,
                onOpenSettings = onOpenSettings,
                onToggleDrawer = { viewModel.setQuickDrawerOpen(!state.quickDrawerOpen) },
                onToggleHdr = viewModel::toggleHdrNet,
                onToggleGrid = viewModel::toggleGrid,
                onSelectMacro = { viewModel.setLensProfile(LensProfile.MACRO) }
            )
        }

        // 2. VIEWFINDER CANVAS WITH FLOATING LIQUID GLASS OVERLAYS
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF090B10))
        ) {
            if (hasCameraPermission && cameraBindError == null) {
                AndroidView(
                    factory = {
                        previewView.setOnTouchListener { view, event ->
                            if (event.action == MotionEvent.ACTION_UP) {
                                focusTapOffset = Offset(event.x, event.y)
                                val factory = previewView.meteringPointFactory
                                val point = factory.createPoint(event.x, event.y)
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

            // Optional rule-of-thirds grid overlay
            if (state.gridEnabled) {
                RuleOfThirdsGrid(modifier = Modifier.fillMaxSize())
            }

            // Leica subtle vignette look
            if (state.leicaLookEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color.Transparent, Color(0x70000000))
                            )
                        )
                )
            }

            // Tap-to-focus reticle
            focusTapOffset?.let { tap ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset((tap.x - 36).roundToInt(), (tap.y - 36).roundToInt()) }
                        .size(72.dp)
                        .border(1.5.dp, StarlightColors.StarlightCyan, CircleShape)
                )
            }

            // Recording indicator badge
            if (state.isRecording) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC1A0909))
                        .border(1.dp, StarlightColors.RecordRed, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(StarlightColors.RecordRed)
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

            // Transient Starlight toast banner / SR status pill
            val activeNotice = state.srStatusText ?: state.bannerMessage
            androidx.compose.animation.AnimatedVisibility(
                visible = activeNotice != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (state.isRecording) 48.dp else 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC111622))
                        .border(1.dp, StarlightColors.GlassBorder, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = activeNotice.orEmpty(),
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = StarlightColors.TextPrimary
                    )
                }
            }

            // Countdown display
            if (countdownRemaining > 0) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$countdownRemaining",
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }

            // Left Vertical Controls + Circular Starlight Upscale Chip
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.captureMode != CaptureMode.VIDEO) {
                    LeftGlassStack(
                        state = state,
                        onToggleHdr = viewModel::toggleHdrNet,
                        onToggleLeica = viewModel::toggleLeicaLook,
                        onTogglePro = viewModel::toggleProExposure,
                        onToggleLib = viewModel::toggleLibProfile,
                        onToggleRes = viewModel::toggleHighRes
                    )
                }
                if (state.settings.showUpscaleButton) {
                    val isVideo = state.captureMode == CaptureMode.VIDEO
                    StarlightUpscaleChip(
                        enabled = if (isVideo) state.settings.autoUpscaleVideo else state.settings.autoUpscalePhoto,
                        isVideoMode = isVideo,
                        scaleFactor = state.settings.upscaleScale,
                        isProcessing = state.isProcessingSr,
                        glassEnabled = state.settings.glassUi,
                        onTap = viewModel::toggleUpscaleChip,
                        onHold = viewModel::triggerHoldUpscale
                    )
                }
            }

            // Right Vertical Lens / Profile Stack (B&W, Macro, DSLR, Wide, 108MP)
            RightLensStack(
                selected = state.lensProfile,
                glassEnabled = state.settings.glassUi,
                onSelect = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.setLensProfile(it)
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 16.dp)
            )

            // PRO Exposure Compensation Slider
            androidx.compose.animation.AnimatedVisibility(
                visible = state.proExposureVisible,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 58.dp, start = 76.dp, end = 76.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC121622))
                        .border(1.dp, StarlightColors.GlassBorder, CircleShape)
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "EV ${if (state.exposureIndex > 0) "+" else ""}${state.exposureIndex}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = StarlightColors.Periwinkle
                    )
                    Spacer(Modifier.width(6.dp))
                    Slider(
                        value = state.exposureIndex.toFloat(),
                        onValueChange = { viewModel.setExposureIndex(it.roundToInt()) },
                        valueRange = -6f..6f,
                        colors = SliderDefaults.colors(
                            thumbColor = StarlightColors.Periwinkle,
                            activeTrackColor = StarlightColors.StarlightCyan
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Bottom Center Zoom Pill (0.6 · 1 · 2× · 5)
            ZoomPillSelector(
                currentZoom = state.zoomRatio,
                glassEnabled = state.settings.glassUi,
                onSelectZoom = viewModel::setZoomRatio,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp)
            )

            // Expandable Liquid Glass Quick Controls Drawer
            LiquidGlassQuickDrawer(
                visible = state.quickDrawerOpen,
                state = state,
                onDismiss = { viewModel.setQuickDrawerOpen(false) },
                onToggleOverlay = {
                    viewModel.updateSettings { it.copy(cpuGpuOverlay = !it.cpuGpuOverlay) }
                },
                onCycleStab = {
                    val modes = com.starlight.camera.data.VideoStabilizationMode.entries
                    val next = modes[(modes.indexOf(state.settings.videoStabilization) + 1) % modes.size]
                    viewModel.setStabilization(next)
                },
                onToggleHdr = viewModel::toggleHdrNet,
                onCycleFlash = viewModel::cycleFlash,
                onCycleTimer = viewModel::cycleTimer,
                onOpenSettings = {
                    viewModel.setQuickDrawerOpen(false)
                    onOpenSettings()
                },
                onSelectLens = {
                    viewModel.setLensProfile(it)
                    viewModel.setQuickDrawerOpen(false)
                },
                onSelectZoom = {
                    viewModel.setZoomRatio(it)
                    viewModel.setQuickDrawerOpen(false)
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(12.dp)
                    .widthIn(max = 460.dp)
            )

            // Crisp shutter flash animation
            if (flashShutterOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = 0.45f))
                )
            }
        }

        // 3. BOTTOM SHUTTER DOCK, MODE SWITCHER & RAINBOW PROCESSING BAR
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(StarlightColors.PureBlack)
                .padding(top = 14.dp, bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ShutterDockRow(
                isVideoMode = state.captureMode == CaptureMode.VIDEO,
                isRecording = state.isRecording,
                latestThumbnail = state.mediaItems.firstOrNull()?.file,
                isProcessingSr = state.isProcessingSr,
                onSwitchCamera = viewModel::toggleFrontCamera,
                onShutterClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (state.captureMode == CaptureMode.VIDEO) {
                        toggleVideoRecording()
                    } else if (state.timerSeconds > 0 && countdownRemaining == 0) {
                        countdownRemaining = state.timerSeconds
                    } else {
                        executePhotoCapture()
                    }
                },
                onOpenStudio = onOpenStudio
            )

            Spacer(Modifier.height(14.dp))

            ModeSwitcherRow(
                selectedMode = state.captureMode,
                onSelectMode = viewModel::setCaptureMode,
                onOpenStudio = onOpenStudio
            )

            Spacer(Modifier.height(8.dp))

            // Authentic StarlightProcessingBar custom Java View at the very bottom
            StarlightRainbowBar(
                isRunning = state.isProcessingSr,
                progress = state.srProgress,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
    }
}

@Composable
private fun TopQuickControlsRow(
    state: StarlightUiState,
    onCycleFlash: () -> Unit,
    onToggleAwb: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDrawer: () -> Unit,
    onToggleHdr: () -> Unit,
    onToggleGrid: () -> Unit,
    onSelectMacro: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TopCircleBadge(
            active = state.flashOption != FlashOption.OFF,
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
                tint = if (state.flashOption != FlashOption.OFF) StarlightColors.OnPeriwinkle else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        TopCircleBadge(
            active = state.awbEnabled,
            onClick = onToggleAwb,
            tag = "top_awb_button"
        ) {
            Text(
                text = "AWB",
                fontFamily = SpaceGroteskFamily,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = if (state.awbEnabled) StarlightColors.OnPeriwinkle else Color.White
            )
        }

        // Center pill: Settings gear + Liquid Glass drawer arrow (matches ui-camera.jpg)
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (state.settings.glassUi) Color(0xFF1F2430) else Color(0xFF1A1C22))
                .border(1.dp, StarlightColors.GlassBorder.copy(alpha = 0.5f), CircleShape),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .testTag("settings_button")
                    .size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onToggleDrawer,
                modifier = Modifier
                    .testTag("quick_drawer_button")
                    .size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_quick_drawer),
                    tint = StarlightColors.Periwinkle,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        TopCircleBadge(
            active = state.hdrNetEnabled,
            onClick = onToggleHdr,
            tag = "top_hdr_button"
        ) {
            Icon(
                imageVector = Icons.Rounded.WbSunny,
                contentDescription = "Toggle HDR+",
                tint = if (state.hdrNetEnabled) StarlightColors.OnPeriwinkle else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        TopCircleBadge(
            active = state.gridEnabled,
            onClick = onToggleGrid,
            tag = "top_grid_button"
        ) {
            Icon(
                imageVector = Icons.Rounded.GridOn,
                contentDescription = "Toggle composition grid",
                tint = if (state.gridEnabled) StarlightColors.OnPeriwinkle else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        TopCircleBadge(
            active = state.lensProfile == LensProfile.MACRO,
            onClick = onSelectMacro,
            tag = "top_macro_button"
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalFlorist,
                contentDescription = "Macro focus preset",
                tint = if (state.lensProfile == LensProfile.MACRO) StarlightColors.OnPeriwinkle else Color.White,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun TopCircleBadge(
    active: Boolean,
    onClick: () -> Unit,
    tag: String,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(tag)
            .size(36.dp)
            .clip(CircleShape)
            .background(if (active) StarlightColors.Periwinkle else Color(0xFF1D212B))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun LeftGlassStack(
    state: StarlightUiState,
    onToggleHdr: () -> Unit,
    onToggleLeica: () -> Unit,
    onTogglePro: () -> Unit,
    onToggleLib: () -> Unit,
    onToggleRes: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (state.settings.glassUi) StarlightColors.GlassSurface else Color(0xCC16181F))
            .border(1.dp, StarlightColors.GlassBorder.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .padding(vertical = 4.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        StackPillItem("HDR+\nNET", state.hdrNetEnabled, onToggleHdr, tag = "stack_hdr_button")
        StackPillItem("Leica", state.leicaLookEnabled, onToggleLeica, italic = true, tag = "stack_leica_button")
        StackPillItem("PRO", state.proExposureVisible, onTogglePro, tag = "stack_pro_button")
        StackPillItem("LIB", state.libProfileActive, onToggleLib, tag = "stack_lib_button")
        StackPillItem("RES", state.highResActive, onToggleRes, tag = "stack_res_button")
    }
}

@Composable
private fun RightLensStack(
    selected: LensProfile,
    glassEnabled: Boolean,
    onSelect: (LensProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (glassEnabled) StarlightColors.GlassSurface else Color(0xCC16181F))
            .border(1.dp, StarlightColors.GlassBorder.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .padding(vertical = 4.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        LensProfile.entries.forEach { profile ->
            StackPillItem(
                label = profile.label,
                active = selected == profile,
                onClick = { onSelect(profile) },
                tag = "lens_${profile.name.lowercase(Locale.US)}_button"
            )
        }
    }
}

@Composable
private fun StackPillItem(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    italic: Boolean = false,
    tag: String
) {
    Box(
        modifier = Modifier
            .testTag(tag)
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) StarlightColors.Periwinkle else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFamily,
            fontSize = 9.5.sp,
            lineHeight = 10.5.sp,
            fontWeight = FontWeight.Bold,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            color = if (active) StarlightColors.OnPeriwinkle else Color.White,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ZoomPillSelector(
    currentZoom: Float,
    glassEnabled: Boolean,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val stops = listOf(0.6f, 1.0f, 2.0f, 5.0f)
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(if (glassEnabled) StarlightColors.GlassSurface else Color(0xCC1A1D24))
            .border(1.dp, StarlightColors.GlassBorder.copy(alpha = 0.45f), CircleShape)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        stops.forEach { stop ->
            val selected = kotlin.math.abs(currentZoom - stop) < 0.25f
            val text = when {
                stop == 0.6f -> ".6"
                selected -> "${stop.toInt()}×"
                else -> "${stop.toInt()}"
            }
            Box(
                modifier = Modifier
                    .testTag("zoom_${stop}_button")
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color(0x805C6B8A) else Color.Transparent)
                    .clickable { onSelectZoom(stop) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ShutterDockRow(
    isVideoMode: Boolean,
    isRecording: Boolean,
    latestThumbnail: File?,
    isProcessingSr: Boolean,
    onSwitchCamera: () -> Unit,
    onShutterClick: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val shutterScale by animateFloatAsState(
        targetValue = if (isRecording) 0.92f else 1.0f,
        animationSpec = spring(dampingRatio = 0.6f),
        label = "shutterScale"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Switch camera
        Box(
            modifier = Modifier
                .testTag("switch_camera_button")
                .size(54.dp)
                .clip(CircleShape)
                .border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                .clickable(onClick = onSwitchCamera),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Cameraswitch,
                contentDescription = stringResource(R.string.cd_switch_camera),
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }

        // Main Shutter / Video Record Button
        Box(
            modifier = Modifier
                .testTag("shutter_button")
                .size(78.dp)
                .scale(shutterScale)
                .clip(CircleShape)
                .border(3.5.dp, Color.White, CircleShape)
                .clickable(onClick = onShutterClick),
            contentAlignment = Alignment.Center
        ) {
            when {
                isRecording -> {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(StarlightColors.RecordRed),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.cd_shutter_video_stop),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                isVideoMode -> {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(StarlightColors.RecordRed)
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

        // Preview Thumbnail / Studio Entry
        Box(
            modifier = Modifier
                .testTag("gallery_thumbnail_button")
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF1A1F2B))
                .border(
                    width = if (isProcessingSr) 2.5.dp else 2.dp,
                    color = if (isProcessingSr) StarlightColors.StarlightCyan else StarlightColors.Periwinkle,
                    shape = CircleShape
                )
                .clickable(onClick = onOpenStudio),
            contentAlignment = Alignment.Center
        ) {
            if (latestThumbnail != null) {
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
                    tint = StarlightColors.Periwinkle,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun ModeSwitcherRow(
    selectedMode: CaptureMode,
    onSelectMode: (CaptureMode) -> Unit,
    onOpenStudio: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaptureMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            Box(
                modifier = Modifier
                    .testTag("mode_${mode.name.lowercase(Locale.US)}_tab")
                    .clip(CircleShape)
                    .background(if (selected) StarlightColors.Periwinkle else Color.Transparent)
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 13.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) StarlightColors.OnPeriwinkle else Color.White.copy(alpha = 0.85f),
                    maxLines = 1
                )
            }
        }

        Box(
            modifier = Modifier
                .testTag("mode_studio_tab")
                .clip(CircleShape)
                .clickable(onClick = onOpenStudio)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.mode_studio),
                fontFamily = SpaceGroteskFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = StarlightColors.StarlightCyan,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RuleOfThirdsGrid(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val color = Color.White.copy(alpha = 0.25f)
        val thirdW = size.width / 3f
        val thirdH = size.height / 3f
        drawLine(color, Offset(thirdW, 0f), Offset(thirdW, size.height), strokeWidth = 1f)
        drawLine(color, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), strokeWidth = 1f)
        drawLine(color, Offset(0f, thirdH), Offset(size.width, thirdH), strokeWidth = 1f)
        drawLine(color, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), strokeWidth = 1f)
    }
}

@Composable
private fun CameraPermissionPlaceholder(
    hasPermission: Boolean,
    errorMessage: String?,
    onRequestPermission: () -> Unit,
    onOpenStudio: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0D111A), Color(0xFF080A10))
                )
            )
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 360.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(StarlightColors.GlassSurface)
                    .border(1.5.dp, StarlightColors.Periwinkle, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (hasPermission) Icons.Rounded.AutoAwesome else Icons.Rounded.Camera,
                    contentDescription = null,
                    tint = StarlightColors.StarlightCyan,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (hasPermission) "Starlight SR Engine Ready" else stringResource(R.string.permission_camera_title),
                fontFamily = SpaceGroteskFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = StarlightColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = errorMessage ?: stringResource(R.string.permission_camera_body),
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = StarlightColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(20.dp))
            if (!hasPermission) {
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StarlightColors.Periwinkle,
                        contentColor = StarlightColors.OnPeriwinkle
                    ),
                    modifier = Modifier.testTag("grant_camera_permission_button")
                ) {
                    Text(stringResource(R.string.permission_camera_button), fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(10.dp))
            }
            OutlinedButton(
                onClick = onOpenStudio,
                modifier = Modifier.testTag("open_studio_fallback_button")
            ) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.permission_open_studio))
            }
        }
    }
}
