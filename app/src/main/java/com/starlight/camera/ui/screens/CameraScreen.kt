package com.starlight.camera.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CaptureRequest
import android.speech.RecognizerIntent
import android.util.Range
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.starlight.camera.data.TelemetryPosition
import com.starlight.camera.data.VideoResolutionProfile
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.platform.ColorOsGalleryBridge
import com.starlight.camera.ui.components.ArAndMusicStudioDrawer
import com.starlight.camera.ui.components.CurvedFocalZoomWheel
import com.starlight.camera.ui.components.CustomizableTelemetryHud
import com.starlight.camera.ui.components.LeicaMechanicalShutterButton
import com.starlight.camera.ui.components.LiveAiTalkPanel
import com.starlight.camera.ui.components.LookAndShadersDrawer
import com.starlight.camera.ui.components.MoreModesGridSheet
import com.starlight.camera.ui.components.OnScreenFillGlowOverlay
import com.starlight.camera.ui.components.OpticalTapFocusReticle
import com.starlight.camera.ui.components.ProScopesDock
import com.starlight.camera.ui.components.QrTranslateAndDocCard
import com.starlight.camera.ui.components.QuickChip
import com.starlight.camera.ui.components.QuickExpandGlassDrawer
import com.starlight.camera.ui.components.ScreenGlowControlDrawer
import com.starlight.camera.ui.components.StarlightGlassBox
import com.starlight.camera.ui.components.StarlightStartupIntroOverlay
import com.starlight.camera.ui.components.StarlightStudioPermissionStage
import com.starlight.camera.ui.components.ViewfinderArAndGuidesOverlay
import com.starlight.camera.ui.components.rememberStarlightBackdrop
import com.starlight.camera.ui.components.starlightBackdropSource
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.viewmodel.CaptureMode
import com.starlight.camera.viewmodel.FlashOption
import com.starlight.camera.viewmodel.StarlightViewModel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors

@OptIn(ExperimentalCamera2Interop::class)
@Composable
fun CameraScreen(
    viewModel: StarlightViewModel,
    onOpenSettings: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalStarlightPalette.current
    val backdrop = rememberStarlightBackdrop()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasCameraPermission = perms[Manifest.permission.CAMERA] == true || hasCameraPermission
        hasAudioPermission = perms[Manifest.permission.RECORD_AUDIO] == true || hasAudioPermission
    }

    // SAF Pickers for Custom .cube LUT, 3D .obj Model, Custom BG, Music Track & Album Art
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            viewModel.updateSettings { s -> s.copy(customLutUri = it.toString(), colorLook = com.starlight.camera.data.ColorScienceLook.CUSTOM_LUT) }
            viewModel.showBanner("Custom 3D LUT loaded")
        }
    }
    val objPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.import3dObjModel(it) }
    }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.setCustomBackgroundUri(it) }
    }
    val songPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.loadMusicTrack(it, it.lastPathSegment?.substringAfterLast('/') ?: "Track") }
    }
    val artPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.loadMusicAlbumArt(it) }
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) viewModel.sendAiTalkPrompt(spoken, speakReply = true)
    }

    var cameraProviderRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var rebindTick by remember { mutableIntStateOf(0) }
    var tapFocusPoint by remember { mutableStateOf<Offset?>(null) }
    val shutterFlashAlpha = remember { Animatable(0f) }
    val uiScope = rememberCoroutineScope()
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            viewModel.scopesAnalyzer.stopAudioVuMeter()
            analysisExecutor.shutdown()
        }
    }

    LaunchedEffect(hasAudioPermission, state.settings.showAudioVuMeter) {
        if (hasAudioPermission && state.settings.showAudioVuMeter) {
            viewModel.scopesAnalyzer.startAudioVuMeter(true)
        } else {
            viewModel.scopesAnalyzer.stopAudioVuMeter()
        }
    }

    // Bind CameraX + Camera2 Interop + Pure Camera-Only Live Stream Analyzer
    LaunchedEffect(
        hasCameraPermission,
        state.isFrontCamera,
        state.captureMode.isVideoLike,
        state.settings.videoResolution,
        rebindTick
    ) {
        if (!hasCameraPermission) return@LaunchedEffect
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProviderRef = provider
                provider.unbindAll()
                val selector = if (state.isFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val cap = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                    .build()
                val quality = when (state.settings.videoResolution) {
                    VideoResolutionProfile.UHD_4K30 -> Quality.UHD
                    VideoResolutionProfile.HD_720P240 -> Quality.HD
                    else -> Quality.FHD
                }
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(quality))
                    .build()
                val vidCap = VideoCapture.withOutput(recorder)

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build().apply {
                        setAnalyzer(analysisExecutor) { proxy ->
                            try {
                                // 1. Pure camera-only JPEG frame directly into LiveStreamEngine (no UI!)
                                if (viewModel.liveStreamEngine.isRunning()) {
                                    val nv21 = yuvToNv21(proxy)
                                    val yuv = YuvImage(nv21, ImageFormat.NV21, proxy.width, proxy.height, null)
                                    val out = ByteArrayOutputStream()
                                    yuv.compressToJpeg(Rect(0, 0, proxy.width, proxy.height), state.settings.streamQuality.jpegQuality, out)
                                    viewModel.pushLivePreviewJpeg(out.toByteArray())
                                }
                                // 2. Live Scopes + ML Kit Vision analysis
                                val bmp = proxy.toBitmap()
                                viewModel.onPreviewFrameAvailable(bmp)
                                bmp.recycle()
                            } catch (_: Throwable) {
                            } finally {
                                proxy.close()
                            }
                        }
                    }

                val cam = if (state.captureMode.isVideoLike) {
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap, analysis)
                } else {
                    provider.bindToLifecycle(lifecycleOwner, selector, preview, cap, analysis)
                }
                boundCamera = cam
                imageCapture = cap
                videoCapture = vidCap
            } catch (t: Throwable) {
                viewModel.showBanner("Camera bind note: ${t.message}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    // Apply live zoom, flash, exposure EV, and Camera2 Pro/Stabilization interop
    LaunchedEffect(
        boundCamera,
        state.zoomRatio,
        state.flashOption,
        state.proState,
        state.settings.videoStabilization,
        state.settings.videoResolution
    ) {
        val cam = boundCamera ?: return@LaunchedEffect
        try {
            val zRange = cam.cameraInfo.zoomState.value
            val minZ = zRange?.minZoomRatio ?: 0.6f
            val maxZ = zRange?.maxZoomRatio ?: 10f
            cam.cameraControl.setZoomRatio(state.zoomRatio.coerceIn(minZ, maxZ))
            cam.cameraControl.enableTorch(state.flashOption == FlashOption.TORCH)
            cam.cameraControl.setExposureCompensationIndex(state.proState.exposureIndex)
            imageCapture?.flashMode = when (state.flashOption) {
                FlashOption.ON -> ImageCapture.FLASH_MODE_ON
                FlashOption.AUTO -> ImageCapture.FLASH_MODE_AUTO
                else -> ImageCapture.FLASH_MODE_OFF
            }

            val c2 = Camera2CameraControl.from(cam.cameraControl)
            val builder = CaptureRequestOptions.Builder()
            if (state.settings.videoStabilization != VideoStabilizationMode.OFF) {
                builder.setCaptureRequestOption(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
                )
            }
            if (state.proState.manualIso > 0) {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, state.proState.manualIso)
            }
            if (state.proState.manualFocusNormalized > 0.01f) {
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, state.proState.manualFocusNormalized * 10f)
            }
            if (state.captureMode.isVideoLike && !state.settings.videoResolution.highSpeed) {
                val fps = state.settings.videoResolution.fps.coerceAtMost(60)
                builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(fps, fps))
            }
            c2.captureRequestOptions = builder.build()
        } catch (_: Throwable) {
        }
    }

    fun triggerPhotoCapture() {
        uiScope.launch {
            shutterFlashAlpha.snapTo(0.42f)
            shutterFlashAlpha.animateTo(0f, tween(210))
        }
        if (state.captureMode == CaptureMode.ULTRA_RES && !state.isFrontCamera) {
            viewModel.captureDirectHighResPhoto(
                onReleasePreview = { cameraProviderRef?.unbindAll() },
                onRebindPreview = { rebindTick++ }
            )
            return
        }
        val cap = imageCapture ?: return
        val file = viewModel.mediaRepository.createCaptureFile(
            prefix = state.captureMode.smartPrefix,
            isVideo = false,
            smartNaming = state.settings.smartAutoNaming
        )
        val out = ImageCapture.OutputFileOptions.Builder(file).build()
        cap.takePicture(
            out,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    viewModel.onPhotoCaptured(file)
                }

                override fun onError(exception: ImageCaptureException) {
                    viewModel.showBanner("Capture error: ${exception.message}")
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun toggleVideoCapture() {
        val existing = activeRecording
        if (existing != null) {
            existing.stop()
            activeRecording = null
            viewModel.setRecordingState(false)
            return
        }
        val vc = videoCapture ?: return
        val file = viewModel.mediaRepository.createCaptureFile(
            prefix = state.captureMode.smartPrefix,
            isVideo = true,
            smartNaming = state.settings.smartAutoNaming
        )
        val pending = vc.output.prepareRecording(context, FileOutputOptions.Builder(file).build()).let {
            if (hasAudioPermission) it.withAudioEnabled() else it
        }
        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> viewModel.setRecordingState(true)
                is VideoRecordEvent.Finalize -> {
                    viewModel.setRecordingState(false)
                    activeRecording = null
                    if (!event.hasError()) viewModel.onVideoRecorded(file)
                }
            }
        }
    }

    // Remote API triggers from Live Stream Web Studio
    LaunchedEffect(state.remoteCaptureTick) {
        if (state.remoteCaptureTick > 0) triggerPhotoCapture()
    }
    LaunchedEffect(state.remoteVideoToggleTick) {
        if (state.remoteVideoToggleTick > 0) toggleVideoCapture()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
    ) {
        // LAYER 1: Live Camera Preview wrapped in native SDF Liquid Glass Backdrop!
        if (hasCameraPermission) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .starlightBackdropSource(backdrop)
            ) {
                AndroidView(
                    factory = {
                        previewView.setOnTouchListener { v, ev ->
                            if (ev.action == MotionEvent.ACTION_UP) {
                                tapFocusPoint = Offset(ev.x, ev.y)
                                val pt = previewView.meteringPointFactory.createPoint(ev.x, ev.y)
                                boundCamera?.cameraControl?.startFocusAndMetering(
                                    FocusMeteringAction.Builder(pt).build()
                                )
                                v.performClick()
                            }
                            true
                        }
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
                ViewfinderArAndGuidesOverlay(
                    settings = state.settings,
                    sensor = state.sensor,
                    vision = state.vision,
                    scopes = state.scopes,
                    arState = state.arState
                )
            }

            // Subtle Leica Optical Viewfinder Corner Framing Marks
            Canvas(modifier = Modifier.fillMaxSize()) {
                val insetX = 16.dp.toPx()
                val topY = 128.dp.toPx()
                val botY = size.height - 235.dp.toPx()
                val arm = 14.dp.toPx()
                val markCol = Color.White.copy(alpha = 0.24f)
                val sw = 1.25.dp.toPx()
                if (botY > topY + 120f) {
                    drawLine(markCol, Offset(insetX, topY), Offset(insetX + arm, topY), sw)
                    drawLine(markCol, Offset(insetX, topY), Offset(insetX, topY + arm), sw)
                    drawLine(markCol, Offset(size.width - insetX, topY), Offset(size.width - insetX - arm, topY), sw)
                    drawLine(markCol, Offset(size.width - insetX, topY), Offset(size.width - insetX, topY + arm), sw)
                    drawLine(markCol, Offset(insetX, botY), Offset(insetX + arm, botY), sw)
                    drawLine(markCol, Offset(insetX, botY), Offset(insetX, botY - arm), sw)
                    drawLine(markCol, Offset(size.width - insetX, botY), Offset(size.width - insetX - arm, botY), sw)
                    drawLine(markCol, Offset(size.width - insetX, botY), Offset(size.width - insetX, botY - arm), sw)
                }
            }

            // Top & Bottom Cinema Contrast Scrims (keep glass pills legible on bright scenes)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(145.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x9E04060A), Color(0x3804060A), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(255.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x7004060A), Color(0xDF04060A))
                        )
                    )
            )

            // Animated Tap-to-Focus Leica Reticle
            OpticalTapFocusReticle(
                focusOffset = tapFocusPoint,
                onExpired = { tapFocusPoint = null }
            )

            // Crisp Optical Shutter Capture Flash
            if (shutterFlashAlpha.value > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White.copy(alpha = shutterFlashAlpha.value))
                )
            }
        } else {
            // Flagship Leica × ColorOS 17 Atmospheric Permission Stage
            StarlightStudioPermissionStage(
                detectedSensorLabel = state.halReport?.detectedHighResLabel ?: "108MP",
                onGrantPermissions = {
                    permLauncher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
                },
                onOpenStudio = onOpenStudio
            )
        }

        // LAYER 2: On-Screen Fill-Light / Face Glow Overlay
        OnScreenFillGlowOverlay(
            enabled = state.settings.screenGlowEnabled,
            kelvin = state.settings.screenGlowKelvin,
            brightness = state.settings.screenGlowBrightness,
            shape = state.settings.screenGlowShape
        )

        // LAYER 3: Top Safe-Inset Chrome (Telemetry HUD + Primary Action Bar + AI Suggestion Pill)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.settings.cpuGpuOverlay && state.settings.telemetryPosition == TelemetryPosition.TOP) {
                CustomizableTelemetryHud(
                    telemetry = state.telemetry,
                    settings = state.settings,
                    backdrop = backdrop,
                    onTapTelemetry = onOpenSettings,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            // Primary Top Bar
            StarlightGlassBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                backdrop = backdrop,
                cornerRadius = 22.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.cycleFlash() }, modifier = Modifier.testTag("flash_button")) {
                        Icon(
                            when (state.flashOption) {
                                FlashOption.OFF -> Icons.Default.FlashOff
                                FlashOption.AUTO -> Icons.Default.FlashAuto
                                else -> Icons.Default.FlashOn
                            },
                            contentDescription = "Cycle flash",
                            tint = if (state.flashOption != FlashOption.OFF) palette.accent else palette.textPrimary
                        )
                    }
                    QuickChip(state.settings.colorLook.shortLabel, state.lookDrawerOpen) {
                        viewModel.setLookDrawer(!state.lookDrawerOpen)
                    }
                    IconButton(onClick = { viewModel.setGlowDrawer(!state.glowDrawerOpen) }, modifier = Modifier.testTag("glow_button")) {
                        Icon(
                            Icons.Default.WbSunny,
                            contentDescription = "On-screen fill light glow",
                            tint = if (state.settings.screenGlowEnabled) Color(0xFFFFD54F) else palette.textPrimary
                        )
                    }
                    IconButton(onClick = { viewModel.setArDrawer(!state.arDrawerOpen) }, modifier = Modifier.testTag("ar_button")) {
                        Icon(
                            Icons.Default.ViewInAr,
                            contentDescription = "AR 3D, Face Try-On, and 3D Music Studio",
                            tint = if (state.arDrawerOpen) palette.secondaryAccent else palette.textPrimary
                        )
                    }
                    IconButton(onClick = { viewModel.setQuickDrawer(!state.quickDrawerOpen) }, modifier = Modifier.testTag("quick_drawer_button")) {
                        Icon(
                            Icons.Default.ExpandMore,
                            contentDescription = "Quick expand optics & StarUpscale",
                            tint = if (state.quickDrawerOpen) palette.accent else palette.textPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("settings_button")) {
                        Icon(Icons.Default.Settings, contentDescription = "Open settings", tint = palette.textPrimary)
                    }
                }
            }

            // Ultra Processing Progress Indicator Pill
            if (state.isProcessingSr) {
                StarlightGlassBox(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    backdrop = backdrop,
                    cornerRadius = 18.dp,
                    accentBorder = true
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(state.srStatusText ?: "Processing...", fontSize = 11.sp, color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                            Text("${state.srProgress}%", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = palette.accent)
                        }
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (state.srProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                            color = palette.accent,
                            trackColor = palette.surfaceCard
                        )
                    }
                }
            }

            // Live Contextual AI Suggestion Pill
            state.liveSuggestion?.let { sug ->
                StarlightGlassBox(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    backdrop = backdrop,
                    cornerRadius = 999.dp
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { viewModel.executeAiAction(sug.command) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                        Text("${sug.title} · ${sug.detail}", fontSize = 11.sp, color = palette.textPrimary, maxLines = 1)
                        Text(sug.actionLabel, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.secondaryAccent)
                    }
                }
            }

            // Live Stream Status Banner
            if (state.liveStats.isLive) {
                StarlightGlassBox(backdrop = backdrop, cornerRadius = 999.dp, accentBorder = true) {
                    Text(
                        text = "● LIVE CAMERA-ONLY · ${state.liveStats.localUrl} · ${state.liveStats.viewerCount} viewer(s) · ${state.liveStats.fps}fps",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = Color(0xFFFF6E68),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            // Pro Scopes Dock (RGB Histogram, Vectorscope, Audio dB VU)
            if (state.captureMode == CaptureMode.PRO || state.captureMode.isVideoLike || state.settings.showLiveHistogram) {
                ProScopesDock(
                    scopes = state.scopes,
                    showHistogram = state.settings.showLiveHistogram,
                    showVectorscope = state.settings.showVectorscope,
                    showAudioVu = state.settings.showAudioVuMeter && (state.captureMode.isVideoLike || state.captureMode == CaptureMode.PRO)
                )
            }

            // Contextual Interactive Drawers with Spring Animations
            AnimatedVisibility(
                visible = state.quickDrawerOpen,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                QuickExpandGlassDrawer(state, backdrop, viewModel) { viewModel.setQuickDrawer(false) }
            }
            AnimatedVisibility(
                visible = state.lookDrawerOpen,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                LookAndShadersDrawer(
                    state = state,
                    backdrop = backdrop,
                    viewModel = viewModel,
                    onImportCustomLut = { lutPicker.launch(arrayOf("*/*")) },
                    onClose = { viewModel.setLookDrawer(false) }
                )
            }
            AnimatedVisibility(
                visible = state.arDrawerOpen,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                ArAndMusicStudioDrawer(
                    state = state,
                    backdrop = backdrop,
                    viewModel = viewModel,
                    onImportObjModel = { objPicker.launch(arrayOf("*/*")) },
                    onImportCustomBg = { bgPicker.launch(arrayOf("image/*")) },
                    onImportSong = { songPicker.launch(arrayOf("audio/*")) },
                    onImportAlbumArt = { artPicker.launch(arrayOf("image/*")) },
                    onClose = { viewModel.setArDrawer(false) }
                )
            }
            AnimatedVisibility(
                visible = state.glowDrawerOpen,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                ScreenGlowControlDrawer(state, backdrop, viewModel) { viewModel.setGlowDrawer(false) }
            }
            AnimatedVisibility(
                visible = state.modesDrawerOpen,
                enter = fadeIn(tween(180)) + expandVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)),
                exit = fadeOut(tween(150)) + shrinkVertically()
            ) {
                MoreModesGridSheet(
                    activeMode = state.captureMode,
                    backdrop = backdrop,
                    onSelectMode = { viewModel.setCaptureMode(it) },
                    onClose = { viewModel.setModesDrawer(false) }
                )
            }
        }

        // LAYER 4: Bottom Leica Ergonomics Dock (Mode Controls, Zoom Arc, Mode Rail, Shutter, Gallery2)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.bannerMessage?.let { msg ->
                StarlightGlassBox(backdrop = backdrop, cornerRadius = 999.dp) {
                    Text(msg, fontSize = 11.sp, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }

            // Mode-Specific Interactive Panels
            if (state.captureMode == CaptureMode.AI_TALK) {
                LiveAiTalkPanel(state, backdrop, viewModel) {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Starlight AI Director...")
                    }
                    try { voiceLauncher.launch(intent) } catch (_: Throwable) { viewModel.showBanner("Voice recognizer unavailable; type below") }
                }
            }

            if (state.captureMode == CaptureMode.QR_TRANSLATE || state.captureMode == CaptureMode.DOCUMENT) {
                QrTranslateAndDocCard(state, backdrop, viewModel)
            }

            if (state.captureMode == CaptureMode.GIGAPIXEL) {
                StarlightGlassBox(backdrop = backdrop, cornerRadius = 18.dp, accentBorder = true) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gigapixel Tiles: ${state.gigapixelQueuedFrames.size}", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = palette.textPrimary)
                        QuickChip("Stitch Now", state.gigapixelQueuedFrames.size >= 2) { viewModel.stitchGigapixelNow() }
                        QuickChip("Reset", false) { viewModel.clearGigapixelQueue() }
                    }
                }
            }

            if (state.captureMode == CaptureMode.PRO) {
                StarlightGlassBox(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    backdrop = backdrop,
                    cornerRadius = 18.dp
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickChip("EV ${state.proState.exposureIndex}", state.proState.exposureIndex != 0) {
                            viewModel.updateProState { p -> p.copy(exposureIndex = if (p.exposureIndex >= 4) -4 else p.exposureIndex + 1) }
                        }
                        QuickChip("ISO ${if (state.proState.manualIso == 0) "AUTO" else state.proState.manualIso}", state.proState.manualIso > 0) {
                            val steps = listOf(0, 50, 100, 200, 400, 800, 1600, 2000)
                            val next = steps[(steps.indexOf(state.proState.manualIso) + 1) % steps.size]
                            viewModel.updateProState { p -> p.copy(manualIso = next) }
                        }
                        QuickChip("MF ${if (state.proState.manualFocusNormalized < 0.01f) "AF" else "${(state.proState.manualFocusNormalized * 100).toInt()}%"}", state.proState.manualFocusNormalized > 0.01f) {
                            val next = if (state.proState.manualFocusNormalized >= 0.9f) 0f else state.proState.manualFocusNormalized + 0.25f
                            viewModel.updateProState { p -> p.copy(manualFocusNormalized = next) }
                        }
                        QuickChip("RAW DNG", state.proState.rawDngEnabled) {
                            viewModel.updateProState { p -> p.copy(rawDngEnabled = !p.rawDngEnabled) }
                        }
                        QuickChip("AEB HDR", state.proState.aebHdrEnabled) {
                            viewModel.updateProState { p -> p.copy(aebHdrEnabled = !p.aebHdrEnabled) }
                        }
                    }
                }
            }

            if (state.settings.cpuGpuOverlay && state.settings.telemetryPosition == TelemetryPosition.BOTTOM_ABOVE_RAIL) {
                CustomizableTelemetryHud(state.telemetry, state.settings, backdrop, onOpenSettings)
            }

            // Curved Focal-Length Zoom Wheel (Optical ruler + 35mm eq + up to 30x zoom)
            CurvedFocalZoomWheel(
                zoomRatio = state.zoomRatio,
                maxElectronicZoom = state.settings.maxElectronicZoom,
                backdrop = backdrop,
                onSelectZoom = { viewModel.setZoomRatio(it) }
            )

            // Primary Scrollable Mode Rail + 18-Mode More Drawer Trigger
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryModes = listOf(
                    CaptureMode.PRO, CaptureMode.VIDEO, CaptureMode.PHOTO, CaptureMode.PORTRAIT,
                    CaptureMode.ULTRA_RES, CaptureMode.NIGHT, CaptureMode.ASTRO, CaptureMode.AI_TALK,
                    CaptureMode.AR_3D, CaptureMode.MUSIC_3D, CaptureMode.LIVE_STREAM
                )
                primaryModes.forEach { mode ->
                    val selected = state.captureMode == mode
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { viewModel.setCaptureMode(mode) }
                            .padding(horizontal = 4.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (mode == CaptureMode.ULTRA_RES) state.halReport?.detectedHighResLabel ?: "108MP" else mode.label,
                            fontSize = 12.sp,
                            letterSpacing = if (selected) 0.9.sp else 0.4.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else palette.textSecondary
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .size(width = if (selected) 18.dp else 4.dp, height = 3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) palette.accent else Color.Transparent)
                        )
                    }
                }
                IconButton(onClick = { viewModel.setModesDrawer(!state.modesDrawerOpen) }, modifier = Modifier.size(48.dp).testTag("more_modes_button")) {
                    Icon(Icons.Default.GridView, contentDescription = "All 18 modes", tint = palette.textPrimary)
                }
            }

            // Bottom Action Row: Specular Gallery Ring · Machined Leica Shutter · Glass Flip Lens
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery2 Bridge / Secure Studio Review Ring
                val latest = state.mediaItems.firstOrNull()
                StarlightGlassBox(
                    modifier = Modifier
                        .size(56.dp)
                        .clickable {
                            if (latest != null && !ColorOsGalleryBridge.tryOpenInColorOsGallery(context, latest.file, latest.isVideo)) {
                                onOpenStudio()
                            } else if (latest == null) {
                                onOpenStudio()
                            }
                        }
                        .testTag("gallery_button"),
                    backdrop = backdrop,
                    cornerRadius = 28.dp,
                    accentBorder = latest != null
                ) {
                    if (latest != null && !latest.isVideo) {
                        AsyncImage(
                            model = latest.file,
                            contentDescription = "Open Gallery or Studio",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(3.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = "Open Studio", tint = palette.textPrimary)
                    }
                }

                // Precision Machined Leica Mechanical Shutter Button
                LeicaMechanicalShutterButton(
                    isRecording = state.isRecording,
                    isLiveMode = state.captureMode.isLiveMode,
                    isLiveActive = state.liveStats.isLive,
                    isVideoLike = state.captureMode.isVideoLike,
                    recordingSeconds = state.recordingSeconds,
                    shutterStyle = state.settings.shutterStyle,
                    onClick = {
                        when {
                            state.captureMode.isLiveMode -> viewModel.toggleLiveStream()
                            state.captureMode.isVideoLike -> toggleVideoCapture()
                            else -> triggerPhotoCapture()
                        }
                    }
                )

                // Tactile Liquid Glass Lens Switch Button
                StarlightGlassBox(
                    modifier = Modifier
                        .size(54.dp)
                        .clickable { viewModel.toggleFrontCamera() }
                        .testTag("switch_camera_button"),
                    backdrop = backdrop,
                    cornerRadius = 27.dp
                ) {
                    Icon(
                        Icons.Default.Cameraswitch,
                        contentDescription = "Flip front and rear lens",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        // LAYER 5: Cinematic Startup Intro Overlay
        StarlightStartupIntroOverlay(
            visible = state.introVisible,
            onFinished = { viewModel.dismissIntro() }
        )
    }
}

private fun yuvToNv21(image: androidx.camera.core.ImageProxy): ByteArray {
    val yBuf = image.planes[0].buffer
    val uBuf = image.planes[1].buffer
    val vBuf = image.planes[2].buffer
    val ySize = yBuf.remaining()
    val uSize = uBuf.remaining()
    val vSize = vBuf.remaining()
    val nv21 = ByteArray(ySize + uSize + vSize)
    yBuf.get(nv21, 0, ySize)
    vBuf.get(nv21, ySize, vSize)
    uBuf.get(nv21, ySize + vSize, uSize)
    return nv21
}
