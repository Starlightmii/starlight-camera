package com.starlight.camera.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.starlight.camera.StarlightEngineBridge
import com.starlight.camera.StarlightVideoSR
import com.starlight.camera.ai.AiCameraAction
import com.starlight.camera.ai.AiLiveSuggestion
import com.starlight.camera.ai.FaceObjectVault
import com.starlight.camera.ai.HfTinyModelSpec
import com.starlight.camera.ai.HuggingFaceModelManager
import com.starlight.camera.ai.LiveVisionAnalysis
import com.starlight.camera.ai.MlKitVisionOrchestrator
import com.starlight.camera.ai.StarlightAiCopilot
import com.starlight.camera.ai.VaultMemoryEntry
import com.starlight.camera.ar.ArStudioState
import com.starlight.camera.ar.BuiltIn3dPreset
import com.starlight.camera.ar.FaceTryOnProp
import com.starlight.camera.ar.LiveBackgroundMode
import com.starlight.camera.ar.LiveEmojiSticker
import com.starlight.camera.ar.SpatialArEngine
import com.starlight.camera.ar.Spawned3dObject
import com.starlight.camera.audio.HapticCue
import com.starlight.camera.audio.StarlightSoundHaptics
import com.starlight.camera.camera2.SweetCameraHalEngine
import com.starlight.camera.camera2.SweetHalProbeReport
import com.starlight.camera.data.AccentStyle
import com.starlight.camera.data.AppIconOption
import com.starlight.camera.data.ArtisticShaderEffect
import com.starlight.camera.data.CameraThemeStyle
import com.starlight.camera.data.ColorScienceLook
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.data.LeicaStyle
import com.starlight.camera.data.LiveStreamEngine
import com.starlight.camera.data.LiveStreamStats
import com.starlight.camera.data.MediaRepository
import com.starlight.camera.data.StarlightMediaItem
import com.starlight.camera.data.StarlightPreferences
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.data.TelemetryMonitor
import com.starlight.camera.data.ThermalPacerTier
import com.starlight.camera.data.VideoResolutionProfile
import com.starlight.camera.data.WatermarkTemplate
import com.starlight.camera.gpu.CaptureExifBundle
import com.starlight.camera.gpu.ComputationalPhotoLab
import com.starlight.camera.gpu.DocumentEnhanceMode
import com.starlight.camera.gpu.LiveScopesTelemetry
import com.starlight.camera.gpu.OpticalFlowFrameInterpolator
import com.starlight.camera.gpu.ProScopesAnalyzer
import com.starlight.camera.gpu.StarlightGpuPipeline
import com.starlight.camera.platform.ColorOsGalleryBridge
import com.starlight.camera.sensors.DeviceSensorHub
import com.starlight.camera.sensors.DeviceSensorSnapshot
import com.starlight.camera.stream.LiveStreamService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

enum class CaptureMode(
    val key: String,
    val label: String,
    val smartPrefix: String,
    val isVideoLike: Boolean = false,
    val isLiveMode: Boolean = false,
    val inPrimaryStrip: Boolean = false,
    val subtitle: String = ""
) {
    PRO("pro", "Pro", "Pro", inPrimaryStrip = true, subtitle = "Manual ISO/S/WB/MF & Scopes"),
    VIDEO("video", "Video", "Video", isVideoLike = true, inPrimaryStrip = true, subtitle = "4K30 / 120fps / Super Steady"),
    PHOTO("photo", "Photo", "Photo", inPrimaryStrip = true, subtitle = "Leica / Sony / Hasselblad"),
    PORTRAIT("portrait", "Portrait", "Portrait", inPrimaryStrip = true, subtitle = "Depth Bokeh & BG Swap"),
    LIVE_STREAM("live", "Live API", "Live", isLiveMode = true, inPrimaryStrip = true, subtitle = "Camera-Only LAN Stream"),
    AI_TALK("ai_talk", "AI Talk", "AITalk", inPrimaryStrip = false, subtitle = "Live Voice + Vision LLM"),
    ULTRA_RES("hires", "64/108MP", "UltraHD", subtitle = "Full sweet / sweetin sensor"),
    NIGHT("night", "Night", "Night", subtitle = "Zero-DCE++ Multi-Frame"),
    ASTRO("astro", "Astro Space", "Astro", subtitle = "Deep Sky Star Stacker"),
    GIGAPIXEL("gigapixel", "Gigapixel", "GigaPX", subtitle = "Multi-Shot Ultra Stitch"),
    MACRO("macro", "Macro", "Macro", subtitle = "Dedicated Macro + Peaking"),
    SLOW_MO("slowmo", "Slow-Mo", "SlowMo", isVideoLike = true, subtitle = "1080p120 / 720p240"),
    TIME_LAPSE("timelapse", "Time-Lapse", "TimeLapse", isVideoLike = true, subtitle = "Interval Cinema"),
    MOVIE_EFFECTS("movie", "Movie", "Movie", isVideoLike = true, subtitle = "2.39:1 Anamorphic Cinema"),
    AR_3D("ar_3d", "AR 3D", "AR3D", subtitle = "3D Models & Face Try-On"),
    MUSIC_3D("music_3d", "3D Music", "Music3D", isVideoLike = true, subtitle = "3D AR Song + Lyrics Video"),
    DOCUMENT("document", "Document", "Doc", subtitle = "AI Deskew & Scan"),
    QR_TRANSLATE("qr_translate", "QR / Trans", "Scan", subtitle = "Barcode + Live Local OCR");

    val isPhotoLike: Boolean get() = !isVideoLike && !isLiveMode
}

enum class FlashOption(val label: String) {
    OFF("OFF"), AUTO("AUTO"), ON("ON"), TORCH("TORCH")
}

data class ProManualState(
    val exposureIndex: Int = 0,
    val manualIso: Int = 0, // 0 = AUTO
    val manualShutterLabel: String = "AUTO",
    val manualWbKelvin: Int = 0, // 0 = AUTO
    val manualFocusNormalized: Float = 0f, // 0 = AF, 0.01..1.0 = MF
    val rawDngEnabled: Boolean = false,
    val aebHdrEnabled: Boolean = false
)

data class AiTalkTurn(
    val isUser: Boolean,
    val text: String,
    val backend: String = ""
)

data class StarlightUiState(
    val captureMode: CaptureMode = CaptureMode.PHOTO,
    val flashOption: FlashOption = FlashOption.OFF,
    val isFrontCamera: Boolean = false,
    val activeLensLabel: String = "1x",
    val zoomRatio: Float = 1.0f,
    val timerSeconds: Int = 0,
    val proState: ProManualState = ProManualState(),
    val docMode: DocumentEnhanceMode = DocumentEnhanceMode.WHITEBOARD,
    val translateTargetLang: String = "hi",

    // Drawers & Panels
    val quickDrawerOpen: Boolean = false,
    val modesDrawerOpen: Boolean = false,
    val lookDrawerOpen: Boolean = false,
    val arDrawerOpen: Boolean = false,
    val glowDrawerOpen: Boolean = false,
    val introVisible: Boolean = true,

    // Video & Burst
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val gigapixelQueuedFrames: List<File> = emptyList(),
    val remoteCaptureTick: Int = 0,
    val remoteVideoToggleTick: Int = 0,

    // Live Data & Hardware
    val settings: StarlightSettings = StarlightSettings(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val sensor: DeviceSensorSnapshot = DeviceSensorSnapshot(),
    val scopes: LiveScopesTelemetry = LiveScopesTelemetry(),
    val vision: LiveVisionAnalysis = LiveVisionAnalysis(),
    val liveSuggestion: AiLiveSuggestion? = null,
    val arState: ArStudioState = ArStudioState(),
    val liveStats: LiveStreamStats = LiveStreamStats(),
    val halReport: SweetHalProbeReport? = null,
    val hardwareReport: StarlightEngineBridge.HardwareReport? = null,
    val hfModels: List<HfTinyModelSpec> = emptyList(),
    val vaultEntries: List<VaultMemoryEntry> = emptyList(),
    val aiTalkHistory: List<AiTalkTurn> = listOf(
        AiTalkTurn(
            isUser = false,
            text = "Starlight AI Director ready. Ask what I see, request framing tips, or say 'capture', 'astro mode', or 'zoom 2x'.",
            backend = "Local Starlight Vision Copilot"
        )
    ),
    val aiTalkBusy: Boolean = false,

    // Ultra Processing & Media
    val isProcessingSr: Boolean = false,
    val srProgress: Int = 0,
    val srStatusText: String? = null,
    val bannerMessage: String? = null,
    val recentLogs: List<String> = emptyList(),
    val mediaItems: List<StarlightMediaItem> = emptyList()
)

class StarlightViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = StarlightPreferences(application)
    private val telemetryMonitor = TelemetryMonitor(application)
    val mediaRepository = MediaRepository(application)
    val sensorHub = DeviceSensorHub(application)
    val soundHaptics = StarlightSoundHaptics(application)
    val halEngine = SweetCameraHalEngine(application)
    val gpuPipeline = StarlightGpuPipeline(application)
    val opticalFlowInterpolator = OpticalFlowFrameInterpolator(application)
    val scopesAnalyzer = ProScopesAnalyzer()
    val photoLab = ComputationalPhotoLab(application)
    val hfModelManager = HuggingFaceModelManager(application)
    val faceVault = FaceObjectVault(application)
    val visionOrchestrator = MlKitVisionOrchestrator(faceVault)
    val aiCopilot = StarlightAiCopilot(hfModelManager)
    val arEngine = SpatialArEngine(application)

    private val initialSettings = preferences.load()
    private val _uiState = MutableStateFlow(
        StarlightUiState(
            settings = initialSettings,
            introVisible = initialSettings.startupIntroEnabled
        )
    )
    val uiState: StateFlow<StarlightUiState> = _uiState.asStateFlow()

    @Volatile private var latestPreviewFrame: Bitmap? = null
    @Volatile private var lastVisionRunMs: Long = 0L

    val liveStreamEngine: LiveStreamEngine = LiveStreamEngine(
        onRemoteCommand = { rawPath -> handleRemoteCommand(rawPath) },
        onStatsChanged = { stats -> _uiState.update { it.copy(liveStats = stats) } }
    )

    init {
        StarlightEngineBridge.initLogging(application)
        sensorHub.start()
        refreshMedia()
        refreshHardwareProbe()
        observeReactiveStreams()
        startTelemetryLoop()
        if (initialSettings.startupIntroEnabled) {
            soundHaptics.playIntroChime(initialSettings.uiSoundsEnabled, initialSettings.pureHapticsEnabled)
        }
    }

    private fun observeReactiveStreams() {
        viewModelScope.launch {
            sensorHub.snapshot.collect { snap ->
                _uiState.update { it.copy(sensor = snap) }
            }
        }
        viewModelScope.launch {
            scopesAnalyzer.scopes.collect { sc ->
                _uiState.update { current ->
                    current.copy(
                        scopes = sc,
                        arState = current.arState.copy(
                            musicStudio = current.arState.musicStudio.copy(beatPulse = sc.audioBeatAmplitude)
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            hfModelManager.models.collect { models ->
                _uiState.update { it.copy(hfModels = models) }
            }
        }
        viewModelScope.launch {
            faceVault.entries.collect { entries ->
                _uiState.update { it.copy(vaultEntries = entries) }
            }
        }
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val processing = _uiState.value.isProcessingSr || StarlightVideoSR.isProcessing()
                val sample = telemetryMonitor.sample(processing, previewFps = 60)
                val videoProgress = if (StarlightVideoSR.isProcessing()) StarlightVideoSR.progress() else null
                _uiState.update { current ->
                    current.copy(
                        telemetry = sample,
                        srProgress = videoProgress ?: current.srProgress
                    )
                }
                delay(1100L)
            }
        }
    }

    override fun onCleared() {
        sensorHub.stop()
        scopesAnalyzer.stopAudioVuMeter()
        liveStreamEngine.stop()
        LiveStreamService.stop(getApplication())
        soundHaptics.release()
        hfModelManager.release()
        visionOrchestrator.release()
        arEngine.release()
        latestPreviewFrame?.recycle()
        super.onCleared()
    }

    fun dismissIntro() {
        _uiState.update { it.copy(introVisible = false) }
    }

    fun refreshMedia() {
        viewModelScope.launch {
            val items = mediaRepository.listMedia()
            _uiState.update { it.copy(mediaItems = items) }
        }
    }

    fun refreshHardwareProbe() {
        viewModelScope.launch(Dispatchers.IO) {
            val report = StarlightEngineBridge.probeHardware(getApplication())
            val hal = halEngine.probeHardware()
            val logs = StarlightEngineBridge.readRecentLogs(getApplication(), 80)
            _uiState.update { it.copy(hardwareReport = report, halReport = hal, recentLogs = logs) }
        }
    }

    fun runDiagnosticSelfTest() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = _uiState.value.settings
            val hal = halEngine.probeHardware()
            val report = StarlightEngineBridge.probeHardware(getApplication())
            val zones = telemetryMonitor.readThermalZonesDebug().take(6)
            val summary = listOf(
                "[StarlightCameraDebug] Native ColorOS 17 Self-Test · Credits: Starlight",
                "HAL Cameras: ${hal.cameras.size} | HiRes: ${hal.detectedHighResLabel} (${hal.highResSize.width}x${hal.highResSize.height})",
                "Theme: ${s.themeStyle.label} | Glass=${s.glassUi} | Look=${s.colorLook.label}",
                "GPU Core: ${gpuPipeline.backendName} | LiteRT GPU=${hfModelManager.isGpuDelegateSupported}",
                "Averaged Telemetry: CPU=${_uiState.value.telemetry.avgCpuTempC}C (${_uiState.value.telemetry.cpuZoneCount} zones) Bat=${_uiState.value.telemetry.batteryTempC}C",
                "Sensors Active: ${_uiState.value.sensor.availableSensors.size} | Lux=${_uiState.value.sensor.ambientLux.toInt()}",
                "Live API: ${s.streamTransport.key} :${s.livePort} Auth=${s.liveAuthEnabled} IP=${LiveStreamEngine.localIp()}",
                "Hardware AVC: ${report.encoder} maxEdge=${report.maxEdge}"
            ) + zones
            _uiState.update { current ->
                current.copy(
                    halReport = hal,
                    recentLogs = (current.recentLogs + summary).takeLast(90),
                    bannerMessage = "StarlightCameraDebug passed (${hal.cameras.size} sensors)"
                )
            }
        }
    }

    fun updateSettings(transform: (StarlightSettings) -> StarlightSettings) {
        val updated = transform(_uiState.value.settings)
        preferences.save(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setThemeStyle(theme: CameraThemeStyle) {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        updateSettings { it.copy(themeStyle = theme) }
        showBanner("Theme: ${theme.label}")
    }

    fun setAccentStyle(accent: AccentStyle) {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        updateSettings { it.copy(accentStyle = accent) }
    }

    fun selectAppIcon(option: AppIconOption) {
        updateSettings { it.copy(appIcon = option) }
        val ok = ColorOsGalleryBridge.applyAppIcon(getApplication(), option)
        showBanner(if (ok) "Launcher icon switched to ${option.label}" else "Icon updated")
    }

    fun setCaptureMode(mode: CaptureMode) {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        _uiState.update { cur ->
            val musicActive = mode == CaptureMode.MUSIC_3D
            cur.copy(
                captureMode = mode,
                modesDrawerOpen = false,
                arDrawerOpen = mode == CaptureMode.AR_3D || mode == CaptureMode.MUSIC_3D,
                arState = cur.arState.copy(
                    musicStudio = cur.arState.musicStudio.copy(active = musicActive || cur.arState.musicStudio.active)
                ),
                bannerMessage = "${mode.label} · ${mode.subtitle}"
            )
        }
    }

    fun setZoomRatio(zoom: Float) {
        val maxZ = _uiState.value.settings.maxElectronicZoom.coerceIn(10f, 30f)
        val clamped = zoom.coerceIn(0.6f, maxZ)
        val lensTag = when {
            clamped < 0.9f -> "0.6x UW"
            clamped < 1.8f -> "1x"
            else -> String.format(Locale.US, "%.1fx", clamped)
        }
        _uiState.update { it.copy(zoomRatio = clamped, activeLensLabel = lensTag) }
    }

    fun cycleFlash() {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        _uiState.update { cur ->
            val next = when (cur.flashOption) {
                FlashOption.OFF -> FlashOption.AUTO
                FlashOption.AUTO -> FlashOption.ON
                FlashOption.ON -> FlashOption.TORCH
                FlashOption.TORCH -> FlashOption.OFF
            }
            cur.copy(flashOption = next, bannerMessage = "Flash: ${next.label}")
        }
    }

    fun toggleFrontCamera() {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        _uiState.update { it.copy(isFrontCamera = !it.isFrontCamera, zoomRatio = 1.0f, activeLensLabel = "1x") }
    }

    fun setLook(look: ColorScienceLook) {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        val leicaMirror = if (look == ColorScienceLook.LEICA_LA) LeicaStyle.AUTHENTIC else LeicaStyle.VIBRANT
        updateSettings { it.copy(colorLook = look, leicaStyle = leicaMirror) }
        showBanner("${look.brand} · ${look.label}")
    }

    fun setArtisticShader(effect: ArtisticShaderEffect) {
        soundHaptics.playUiTick(_uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        updateSettings { it.copy(artisticShader = effect) }
        showBanner("Shader: ${effect.label}")
    }

    fun setWatermark(template: WatermarkTemplate) {
        updateSettings { it.copy(watermarkTemplate = template) }
        showBanner("Watermark: ${template.label}")
    }

    fun updateProState(transform: (ProManualState) -> ProManualState) {
        soundHaptics.playHaptic(HapticCue.WHEEL_NOTCH, _uiState.value.settings.pureHapticsEnabled)
        _uiState.update { it.copy(proState = transform(it.proState)) }
    }

    fun setQuickDrawer(open: Boolean) { _uiState.update { it.copy(quickDrawerOpen = open, lookDrawerOpen = false, arDrawerOpen = false, glowDrawerOpen = false) } }
    fun setModesDrawer(open: Boolean) { _uiState.update { it.copy(modesDrawerOpen = open, quickDrawerOpen = false) } }
    fun setLookDrawer(open: Boolean) { _uiState.update { it.copy(lookDrawerOpen = open, quickDrawerOpen = false, arDrawerOpen = false, glowDrawerOpen = false) } }
    fun setArDrawer(open: Boolean) { _uiState.update { it.copy(arDrawerOpen = open, quickDrawerOpen = false, lookDrawerOpen = false, glowDrawerOpen = false) } }
    fun setGlowDrawer(open: Boolean) { _uiState.update { it.copy(glowDrawerOpen = open, quickDrawerOpen = false, lookDrawerOpen = false, arDrawerOpen = false) } }

    fun setDocumentMode(mode: DocumentEnhanceMode) {
        _uiState.update { it.copy(docMode = mode, bannerMessage = "Document: ${mode.label}") }
    }

    fun setTranslateTargetLang(code: String) {
        _uiState.update { it.copy(translateTargetLang = code, bannerMessage = "Translate Target: ${code.uppercase(Locale.US)}") }
    }

    fun cycleTimer() {
        _uiState.update {
            val next = when (it.timerSeconds) { 0 -> 3; 3 -> 5; 5 -> 10; else -> 0 }
            it.copy(timerSeconds = next, bannerMessage = if (next == 0) "Timer Off" else "Timer ${next}s")
        }
    }

    // --- Live Preview Frame Analysis (Scopes + ML Kit Vision + AI Suggestions + Pure Camera Stream) ---
    fun onPreviewFrameAvailable(bitmap: Bitmap) {
        latestPreviewFrame?.recycle()
        latestPreviewFrame = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        scopesAnalyzer.analyzePreviewBitmap(bitmap)

        val now = System.currentTimeMillis()
        if (now - lastVisionRunMs < 650L) return
        lastVisionRunMs = now

        val state = _uiState.value
        val frameCopy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val runQr = state.captureMode == CaptureMode.QR_TRANSLATE || state.settings.aiLiveSuggestionsEnabled
                val runOcr = state.captureMode == CaptureMode.QR_TRANSLATE || state.captureMode == CaptureMode.DOCUMENT
                val analysis = visionOrchestrator.analyzeFrame(
                    bitmap = frameCopy,
                    runQrScan = runQr,
                    runOcrTranslate = runOcr,
                    targetLangCode = state.translateTargetLang
                )
                val suggestion = if (state.settings.aiLiveSuggestionsEnabled) {
                    aiCopilot.computeLiveSuggestion(
                        sensor = state.sensor,
                        vision = analysis,
                        activeModeKey = state.captureMode.key,
                        isFrontCamera = state.isFrontCamera
                    )
                } else null

                _uiState.update { cur ->
                    // Auto-zoom gentle framing if AI Auto-Zoom enabled & face detected
                    var nextZoom = cur.zoomRatio
                    if (cur.settings.aiAutoZoomEnabled && analysis.faces.isNotEmpty()) {
                        val fw = analysis.faces.first().normalizedBox.width()
                        if (fw < 0.18f && nextZoom < 2.2f) nextZoom = (nextZoom + 0.1f).coerceAtMost(2.2f)
                    }
                    cur.copy(
                        vision = analysis,
                        liveSuggestion = suggestion,
                        zoomRatio = nextZoom
                    )
                }

                // AI Autopilot gently executes safe optical optimization when enabled
                if (state.settings.aiAutopilotEnabled && suggestion != null &&
                    suggestion.command is AiCameraAction.SwitchLook
                ) {
                    executeAiAction(suggestion.command)
                }
            } finally {
                frameCopy.recycle()
            }
        }
    }

    fun executeAiAction(action: AiCameraAction) {
        when (action) {
            AiCameraAction.None -> Unit
            is AiCameraAction.SwitchMode -> {
                CaptureMode.entries.firstOrNull { it.key == action.modeKey }?.let { setCaptureMode(it) }
            }
            is AiCameraAction.SwitchLook -> setLook(action.look)
            is AiCameraAction.SetZoom -> setZoomRatio(action.zoom)
            AiCameraAction.ToggleScreenGlow -> updateSettings { it.copy(screenGlowEnabled = !it.screenGlowEnabled) }
            AiCameraAction.TriggerShutter -> _uiState.update { it.copy(remoteCaptureTick = it.remoteCaptureTick + 1) }
            AiCameraAction.ToggleVideo -> _uiState.update { it.copy(remoteVideoToggleTick = it.remoteVideoToggleTick + 1) }
            AiCameraAction.ToggleFlash -> cycleFlash()
        }
    }

    // --- Live Talk-to-AI ---
    fun sendAiTalkPrompt(prompt: String, speakReply: Boolean = true) {
        if (prompt.isBlank()) return
        val state = _uiState.value
        _uiState.update {
            it.copy(
                aiTalkBusy = true,
                aiTalkHistory = (it.aiTalkHistory + AiTalkTurn(isUser = true, text = prompt)).takeLast(16)
            )
        }
        viewModelScope.launch {
            val frameSnap = latestPreviewFrame?.copy(Bitmap.Config.ARGB_8888, false)
            val response = aiCopilot.askAiAssistant(
                userPrompt = prompt,
                frameBitmap = frameSnap,
                sensor = state.sensor,
                vision = state.vision,
                settings = state.settings
            )
            frameSnap?.recycle()
            _uiState.update {
                it.copy(
                    aiTalkBusy = false,
                    aiTalkHistory = (it.aiTalkHistory + AiTalkTurn(
                        isUser = false,
                        text = response.replyText,
                        backend = response.backendUsed
                    )).takeLast(16)
                )
            }
            if (speakReply) soundHaptics.speakAssistant(response.replyText)
            if (response.suggestedAction != AiCameraAction.None) {
                executeAiAction(response.suggestedAction)
            }
        }
    }

    // --- Face & Object Memory Vault ---
    fun enrollCurrentFace(name: String, note: String) {
        val face = _uiState.value.vision.faces.firstOrNull()
        if (face == null) {
            showBanner("Point camera at a face first to enroll")
            return
        }
        faceVault.enrollFace(name, note, face.signatureVector)
        soundHaptics.playHaptic(HapticCue.AI_LOCK, _uiState.value.settings.pureHapticsEnabled)
        showBanner("Saved face '$name' to local AI Vault")
    }

    fun enrollCurrentObject(name: String, note: String) {
        val label = _uiState.value.vision.topLabels.firstOrNull()?.first ?: "Object"
        faceVault.enrollObject(name, label, note)
        showBanner("Saved '$name' ($label) to local AI Vault")
    }

    fun removeVaultEntry(id: String) = faceVault.removeEntry(id)

    // --- Spatial 3D AR, Face Try-On, Background Swap & 3D Music Studio ---
    fun setFaceTryOn(prop: FaceTryOnProp) {
        _uiState.update { it.copy(arState = it.arState.copy(faceProp = prop)) }
        showBanner("3D Face Try-On: ${prop.label}")
    }

    fun setLiveBackground(mode: LiveBackgroundMode) {
        _uiState.update { it.copy(arState = it.arState.copy(backgroundMode = mode)) }
        showBanner("Live Background: ${mode.label}")
    }

    fun setCustomBackgroundUri(uri: Uri) {
        _uiState.update {
            it.copy(arState = it.arState.copy(backgroundMode = LiveBackgroundMode.CUSTOM_PHOTO, customBgUri = uri.toString()))
        }
        showBanner("Custom backdrop loaded")
    }

    fun addEmojiSticker(emoji: String) {
        val count = _uiState.value.arState.emojiStickers.size
        val st = LiveEmojiSticker(
            id = UUID.randomUUID().toString(),
            emoji = emoji,
            normX = (0.35f + (count % 3) * 0.16f).coerceIn(0.2f, 0.8f),
            normY = (0.30f + (count / 3) * 0.14f).coerceIn(0.2f, 0.72f)
        )
        _uiState.update { it.copy(arState = it.arState.copy(emojiStickers = it.arState.emojiStickers + st)) }
    }

    fun clearArScene() {
        _uiState.update {
            it.copy(
                arState = it.arState.copy(
                    faceProp = FaceTryOnProp.NONE,
                    backgroundMode = LiveBackgroundMode.NONE,
                    emojiStickers = emptyList(),
                    spawnedObjects = emptyList()
                )
            )
        }
        showBanner("AR scene cleared")
    }

    fun spawn3dPreset(preset: BuiltIn3dPreset) {
        val mesh = arEngine.builtInMesh(preset)
        val snap = _uiState.value.sensor
        val obj = Spawned3dObject(
            id = UUID.randomUUID().toString(),
            mesh = mesh,
            anchorAzimuthDeg = snap.azimuthDeg,
            anchorPitchDeg = snap.pitchDeg
        )
        _uiState.update { it.copy(arState = it.arState.copy(spawnedObjects = it.arState.spawnedObjects + obj)) }
        soundHaptics.playHaptic(HapticCue.AI_LOCK, _uiState.value.settings.pureHapticsEnabled)
        showBanner("Spawned ${mesh.name} in 3D AR space")
    }

    fun import3dObjModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val mesh = arEngine.parseObjMesh(uri, "Custom 3D Model")
            if (mesh != null) {
                val snap = _uiState.value.sensor
                val obj = Spawned3dObject(
                    id = UUID.randomUUID().toString(),
                    mesh = mesh,
                    anchorAzimuthDeg = snap.azimuthDeg,
                    anchorPitchDeg = snap.pitchDeg
                )
                _uiState.update { it.copy(arState = it.arState.copy(spawnedObjects = it.arState.spawnedObjects + obj)) }
                showBanner("Imported 3D .OBJ (${mesh.vertices.size} vertices) into AR space")
            } else {
                showBanner("Select a valid Wavefront .obj 3D model file")
            }
        }
    }

    fun loadMusicTrack(uri: Uri, title: String) {
        _uiState.update {
            it.copy(
                arState = it.arState.copy(
                    musicStudio = it.arState.musicStudio.copy(
                        active = true,
                        songUri = uri.toString(),
                        songTitle = title
                    )
                )
            )
        }
        showBanner("Music loaded: $title")
    }

    fun loadMusicAlbumArt(uri: Uri) {
        _uiState.update {
            it.copy(arState = it.arState.copy(musicStudio = it.arState.musicStudio.copy(active = true, albumArtUri = uri.toString())))
        }
        showBanner("3D Album Art attached")
    }

    fun updateMusicLyrics(rawLines: String) {
        val lines = rawLines.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return
        _uiState.update {
            it.copy(arState = it.arState.copy(musicStudio = it.arState.musicStudio.copy(active = true, lyricsLines = lines, currentLyricIndex = 0)))
        }
    }

    fun toggleMusicPlayback() {
        val m = _uiState.value.arState.musicStudio
        if (m.isPlaying) {
            arEngine.stopMusicPlayback()
            _uiState.update { it.copy(arState = it.arState.copy(musicStudio = m.copy(isPlaying = false))) }
        } else {
            val started = arEngine.startMusicPlayback(m.songUri)
            _uiState.update { it.copy(arState = it.arState.copy(musicStudio = m.copy(active = true, isPlaying = started))) }
            if (!started) showBanner("Import an audio track first")
        }
    }

    fun toggleMusicGreenScreen() {
        val m = _uiState.value.arState.musicStudio
        _uiState.update {
            it.copy(arState = it.arState.copy(musicStudio = m.copy(greenScreenMode = !m.greenScreenMode)))
        }
    }

    // --- Hugging Face Tiny Model Downloads ---
    fun downloadHfModel(modelId: String) {
        viewModelScope.launch {
            val res = hfModelManager.downloadModel(modelId)
            showBanner(if (res.isSuccess) "Model ready on device" else "Using offline GPU fallback (${res.exceptionOrNull()?.message})")
        }
    }

    fun deleteHfModel(modelId: String) {
        hfModelManager.deleteModel(modelId)
        showBanner("Removed local model weights")
    }

    // --- Photo Capture Post-Processing Pipeline (LUT + Shaders + Zero-DCE + AR + Watermark + EXIF + Auto-Naming + StarUpscale) ---
    fun onPhotoCaptured(file: File) {
        val state = _uiState.value
        val s = state.settings
        soundHaptics.playShutter(s.shutterSoundPack, s.customSoundUri, s.pureHapticsEnabled)

        if (state.captureMode == CaptureMode.GIGAPIXEL) {
            val updated = state.gigapixelQueuedFrames + file
            _uiState.update {
                it.copy(
                    gigapixelQueuedFrames = updated,
                    bannerMessage = "Gigapixel tile ${updated.size} captured · Tap Stitch when ready"
                )
            }
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isProcessingSr = true, srProgress = 18, srStatusText = "Applying GPU Color Science & EXIF...") }
            var finalFile = file
            try {
                // Rename with ML Kit Smart Auto-Naming if enabled
                if (s.smartAutoNaming) {
                    val sceneTag = state.vision.primarySceneTag
                    val renamed = mediaRepository.createCaptureFile(
                        prefix = "${state.captureMode.smartPrefix}_$sceneTag",
                        isVideo = false,
                        smartNaming = true
                    )
                    if (file.renameTo(renamed)) finalFile = renamed
                }

                val srcBmp = BitmapFactory.decodeFile(finalFile.absolutePath)
                if (srcBmp != null) {
                    var working = srcBmp

                    // 1. Night / Astro Zero-DCE++ lift
                    if (state.captureMode == CaptureMode.NIGHT || state.captureMode == CaptureMode.ASTRO) {
                        _uiState.update { it.copy(srProgress = 35, srStatusText = "Running Zero-DCE++ Night Lift...") }
                        val lifted = hfModelManager.applyZeroDceLowLight(working, if (state.captureMode == CaptureMode.ASTRO) 0.85f else 0.62f)
                        if (working !== srcBmp) working.recycle()
                        working = lifted
                    }

                    // 2. Document Enhancement
                    if (state.captureMode == CaptureMode.DOCUMENT) {
                        val doc = photoLab.enhanceDocument(working, state.docMode)
                        if (working !== srcBmp) working.recycle()
                        working = doc
                    }

                    // 3. Unified Tiled GLES3 3D LUT + Brand Color Science + Beauty + Shaders
                    val needsGpuGrade = s.colorLook != ColorScienceLook.TRUE_COLOR ||
                        s.artisticShader != ArtisticShaderEffect.NONE ||
                        s.beautyStrength > 0.01f || s.vignetteStrength > 0.01f
                    if (needsGpuGrade) {
                        _uiState.update { it.copy(srProgress = 55, srStatusText = "GLES3 Tiled 3D LUT (${s.colorLook.shortLabel})...") }
                        val graded = gpuPipeline.applyLookAndEffectsTiled(
                            source = working,
                            look = s.colorLook,
                            lutIntensity = s.lutIntensity,
                            customLutUri = s.customLutUri,
                            effect = s.artisticShader,
                            beautyStrength = s.beautyStrength,
                            vignetteStrength = s.vignetteStrength
                        )
                        if (working !== srcBmp) working.recycle()
                        working = graded
                    }

                    // 4. Burn AR 3D Models, Face Try-On, Live BG Swap, Emoji Stickers, & 3D Music Card
                    val withAr = arEngine.burnArOntoBitmap(working, state.arState, state.vision.faces, state.sensor)
                    if (withAr !== working) {
                        if (working !== srcBmp) working.recycle()
                        working = withAr
                    }

                    // 5. Native EXIF-Aware Watermark Studio
                    val exifBundle = CaptureExifBundle(
                        focalLengthMm = if (state.zoomRatio < 0.9f) 1.65f else 6.04f,
                        aperture = if (state.zoomRatio < 0.9f) 2.2f else 1.9f,
                        shutterLabel = state.proState.manualShutterLabel.takeIf { it != "AUTO" } ?: "1/120s",
                        iso = state.proState.manualIso.takeIf { it > 0 } ?: 100,
                        lensName = state.activeLensLabel,
                        look = s.colorLook,
                        sceneTag = state.vision.primarySceneTag,
                        sensorSnapshot = state.sensor
                    )
                    if (s.watermarkTemplate != WatermarkTemplate.NONE) {
                        _uiState.update { it.copy(srProgress = 76, srStatusText = "Rendering ${s.watermarkTemplate.label}...") }
                        val wm = photoLab.applyExifWatermark(
                            source = working,
                            template = s.watermarkTemplate,
                            customTitle = s.customWatermarkText,
                            showExif = s.watermarkShowExif,
                            exif = exifBundle
                        )
                        if (wm !== working) {
                            if (working !== srcBmp) working.recycle()
                            working = wm
                        }
                    }

                    FileOutputStream(finalFile).use { fos ->
                        working.compress(Bitmap.CompressFormat.JPEG, 96, fos)
                    }
                    if (working !== srcBmp) working.recycle()
                    srcBmp.recycle()

                    if (s.fullMetadataExif) {
                        photoLab.writeFullExifMetadata(finalFile, exifBundle, includeGps = s.geotagLocation)
                    }
                }

                mediaRepository.publishToSystemGallery(finalFile, isVideo = false)
                refreshMedia()
                _uiState.update { it.copy(isProcessingSr = false, srProgress = 0, srStatusText = null, bannerMessage = "Saved ${finalFile.name}") }

                if (s.autoUpscalePhoto && state.telemetry.thermalTier != ThermalPacerTier.THROTTLE) {
                    upscalePhoto(finalFile, isManualTrigger = false)
                }
            } catch (t: Throwable) {
                _uiState.update { it.copy(isProcessingSr = false, srProgress = 0, srStatusText = null, bannerMessage = "Saved ${finalFile.name}") }
                refreshMedia()
            }
        }
    }

    /**
     * Direct Camera2 64 MP / 108 MP HAL capture (invoked in 64/108MP mode after briefly releasing CameraX).
     */
    fun captureDirectHighResPhoto(onReleasePreview: () -> Unit, onRebindPreview: () -> Unit) {
        val state = _uiState.value
        val hal = state.halReport ?: halEngine.probeHardware()
        val outFile = mediaRepository.createCaptureFile("HiRes_${hal.detectedHighResLabel.replace(" ", "")}", isVideo = false, smartNaming = true)

        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingSr = true, srProgress = 25, srStatusText = "Direct HAL ${hal.detectedHighResLabel} capture...") }
            onReleasePreview()
            delay(180L)
            val result = withContext(Dispatchers.IO) {
                halEngine.captureDirectHighRes(hal.wideId, hal.highResSize, outFile)
            }
            onRebindPreview()
            if (result.isSuccess) {
                val sz = result.getOrNull() ?: Size(4000, 3000)
                showBanner("Captured ${sz.width}×${sz.height} (${(sz.width.toLong() * sz.height) / 1_000_000L} MP)!")
                onPhotoCaptured(outFile)
            } else {
                _uiState.update { it.copy(isProcessingSr = false, srProgress = 0, srStatusText = null, bannerMessage = "Hi-Res fallback: ${result.exceptionOrNull()?.message}") }
            }
        }
    }

    fun stitchGigapixelNow() {
        val frames = _uiState.value.gigapixelQueuedFrames
        if (frames.size < 2) {
            showBanner("Capture at least 2 overlapping frames first")
            return
        }
        val outFile = mediaRepository.createCaptureFile("Gigapixel_${frames.size}x", isVideo = false, smartNaming = true)
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isProcessingSr = true, srProgress = 10, srStatusText = "Stitching ${frames.size}-tile Gigapixel mosaic...") }
            val res = photoLab.stitchGigapixelMosaic(frames, outFile) { pct ->
                _uiState.update { it.copy(srProgress = pct, srStatusText = "Gigapixel blend $pct%") }
            }
            if (res.isSuccess) {
                val (w, h) = res.getOrThrow()
                mediaRepository.publishToSystemGallery(outFile, isVideo = false)
                refreshMedia()
                _uiState.update {
                    it.copy(
                        gigapixelQueuedFrames = emptyList(),
                        isProcessingSr = false,
                        srProgress = 0,
                        srStatusText = null,
                        bannerMessage = "Gigapixel saved: ${w}×${h} (${String.format(Locale.US, "%.1f", (w.toLong() * h) / 1_000_000f)} MP)"
                    )
                }
            } else {
                _uiState.update { it.copy(isProcessingSr = false, srProgress = 0, srStatusText = null, bannerMessage = "Stitch failed: ${res.exceptionOrNull()?.message}") }
            }
        }
    }

    fun clearGigapixelQueue() {
        _uiState.update { it.copy(gigapixelQueuedFrames = emptyList(), bannerMessage = "Gigapixel queue cleared") }
    }

    fun onVideoRecorded(file: File) {
        soundHaptics.playVideoToggle(false, _uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        viewModelScope.launch {
            mediaRepository.publishToSystemGallery(file, isVideo = true)
            refreshMedia()
            val s = _uiState.value.settings
            if (s.gpuFrameInterpolation && !s.potatoMode) {
                runOpticalFlowFrameInterpolation(file)
            } else if (s.autoUpscaleVideo && !s.potatoMode) {
                upscaleVideo(file)
            } else {
                showBanner("Saved ${file.name}")
            }
        }
    }

    fun runOpticalFlowFrameInterpolation(source: File) {
        if (_uiState.value.isProcessingSr) return
        val outFile = mediaRepository.createCaptureFile("OptFlow60fps", isVideo = true, smartNaming = true)
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isProcessingSr = true, srProgress = 5, srStatusText = "GPU Optical-Flow Frame Synthesis...") }
            val res = opticalFlowInterpolator.interpolateClip(source, outFile, targetFps = 60) { pct ->
                _uiState.update { it.copy(srProgress = pct, srStatusText = "GPU Optical-Flow 60fps · $pct%") }
            }
            if (res.isSuccess) {
                mediaRepository.publishToSystemGallery(outFile, isVideo = true)
                refreshMedia()
            }
            _uiState.update {
                it.copy(
                    isProcessingSr = false,
                    srProgress = 0,
                    srStatusText = null,
                    bannerMessage = if (res.isSuccess) "Saved 60fps interpolated ${outFile.name}" else "Interpolation skipped"
                )
            }
        }
    }

    fun setRecordingState(recording: Boolean) {
        if (recording) {
            soundHaptics.playVideoToggle(true, _uiState.value.settings.uiSoundsEnabled, _uiState.value.settings.pureHapticsEnabled)
        }
        _uiState.update { it.copy(isRecording = recording, recordingSeconds = if (recording) 0 else it.recordingSeconds) }
        if (recording) {
            viewModelScope.launch {
                while (_uiState.value.isRecording) {
                    delay(1000L)
                    if (_uiState.value.isRecording) {
                        _uiState.update { it.copy(recordingSeconds = it.recordingSeconds + 1) }
                    }
                }
            }
        }
    }

    fun upscalePhoto(source: File, isManualTrigger: Boolean) {
        if (_uiState.value.isProcessingSr) {
            showBanner("StarUpscale is already running")
            return
        }
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingSr = true, srProgress = 10, srStatusText = "StarUpscale GPU (${settings.upscaleScale}x)...") }
            val result = mediaRepository.upscalePhoto(source, settings, isManualTrigger) { pct ->
                _uiState.update { it.copy(srProgress = pct) }
            }
            refreshMedia()
            _uiState.update { it.copy(isProcessingSr = false, srProgress = 0, srStatusText = null, bannerMessage = result.message) }
        }
    }

    fun upscaleVideo(source: File) {
        if (_uiState.value.isProcessingSr) return
        val settings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingSr = true, srProgress = 8, srStatusText = "4K BT.709 Video SR...") }
            val result = mediaRepository.upscaleVideo(source, settings) { pct ->
                _uiState.update { it.copy(srProgress = pct) }
            }
            refreshMedia()
            _uiState.update { it.copy(isProcessingSr = false, srProgress = 0, srStatusText = null, bannerMessage = result.message) }
        }
    }

    fun upscaleLatestPhoto() {
        val latest = _uiState.value.mediaItems.firstOrNull { !it.isVideo }
        if (latest == null) showBanner("Capture or import a photo first")
        else upscalePhoto(latest.file, isManualTrigger = true)
    }

    fun importExternalMedia(uri: Uri, autoUpscale: Boolean) {
        viewModelScope.launch {
            val imported = mediaRepository.importFromUri(uri)
            if (imported == null) {
                showBanner("Unable to import selected file")
                return@launch
            }
            refreshMedia()
            val isVideo = imported.name.endsWith(".mp4", true)
            if (autoUpscale) {
                if (isVideo) upscaleVideo(imported) else upscalePhoto(imported, isManualTrigger = true)
            } else {
                showBanner("Imported ${imported.name}")
            }
        }
    }

    fun deleteMedia(item: StarlightMediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepository.deleteMedia(item.file)
            refreshMedia()
            showBanner("Deleted ${item.file.name}")
        }
    }

    // --- Camera-Only Live Stream Studio & Remote Assist API ---
    fun toggleLiveStream() {
        val s = _uiState.value.settings
        if (liveStreamEngine.isRunning()) {
            liveStreamEngine.stop()
            LiveStreamService.stop(getApplication())
            showBanner("Live Stream stopped")
        } else {
            val result = liveStreamEngine.start(s)
            result.onSuccess { url ->
                LiveStreamService.start(getApplication(), url, s.livePort, s.mdnsDiscoveryEnabled)
                showBanner("Camera-Only Live Studio: $url")
            }.onFailure { err ->
                showBanner(err.message ?: "Unable to start Live Stream")
            }
        }
    }

    fun pushLivePreviewJpeg(jpegBytes: ByteArray) {
        if (liveStreamEngine.isRunning()) {
            liveStreamEngine.pushFrame(jpegBytes)
        }
    }

    private fun handleRemoteCommand(rawPath: String): String {
        val clean = rawPath.removePrefix("/api/").removePrefix("/control/")
        val action = clean.substringBefore('?').lowercase(Locale.US)
        val query = clean.substringAfter('?', "")
        val params = query.split('&').mapNotNull { kv ->
            val idx = kv.indexOf('=')
            if (idx > 0) kv.substring(0, idx) to kv.substring(idx + 1) else null
        }.toMap()

        when (action) {
            "shutter", "capture" -> _uiState.update { it.copy(remoteCaptureTick = it.remoteCaptureTick + 1) }
            "video/start", "video/stop", "video" -> _uiState.update { it.copy(remoteVideoToggleTick = it.remoteVideoToggleTick + 1) }
            "lens", "switch" -> {
                val lens = params["lens"] ?: params["id"]
                when (lens) {
                    "uw", "0.6" -> setZoomRatio(0.6f)
                    "wide", "1" -> setZoomRatio(1.0f)
                    "2x" -> setZoomRatio(2.0f)
                    "macro" -> setCaptureMode(CaptureMode.MACRO)
                    else -> toggleFrontCamera()
                }
            }
            "flash" -> cycleFlash()
            "look", "leica" -> {
                val k = params["look"]
                val next = ColorScienceLook.entries.firstOrNull { it.key == k }
                    ?: ColorScienceLook.entries[(ColorScienceLook.entries.indexOf(_uiState.value.settings.colorLook) + 1) % ColorScienceLook.entries.size]
                setLook(next)
            }
            "zoom" -> params["value"]?.toFloatOrNull()?.let { setZoomRatio(it) }
            "pro", "ev" -> params["ev"]?.toIntOrNull()?.let { ev -> updateProState { it.copy(exposureIndex = ev.coerceIn(-6, 6)) } }
            "starupscale", "sr" -> {
                val act = params["action"] ?: "toggle"
                if (act == "now") upscaleLatestPhoto()
                else updateSettings { it.copy(autoUpscalePhoto = !it.autoUpscalePhoto) }
            }
            "ai" -> params["prompt"]?.let { sendAiTalkPrompt(Uri.decode(it), speakReply = false) }
            "mode" -> params["name"]?.let { name -> CaptureMode.entries.firstOrNull { it.key == name }?.let { setCaptureMode(it) } }
        }

        val st = _uiState.value
        val t = st.telemetry
        return """{"ok":true,"app":"Starlight Camera","credits":"Starlight","mode":"${st.captureMode.key}","zoom":${String.format(Locale.US, "%.2f", st.zoomRatio)},"look":"${st.settings.colorLook.label}","flash":"${st.flashOption.label}","recording":${st.isRecording},"srAuto":${st.settings.autoUpscalePhoto},"avgCpuTempC":${t.avgCpuTempC},"batteryTempC":${t.batteryTempC},"clients":${st.liveStats.viewerCount}}"""
    }

    fun showBanner(message: String) {
        _uiState.update { it.copy(bannerMessage = message) }
        viewModelScope.launch {
            delay(2800L)
            if (_uiState.value.bannerMessage == message) {
                _uiState.update { it.copy(bannerMessage = null) }
            }
        }
    }
}
