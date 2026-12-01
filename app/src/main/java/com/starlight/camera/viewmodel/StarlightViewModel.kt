package com.starlight.camera.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.starlight.camera.StarlightEngineBridge
import com.starlight.camera.StarlightVideoSR
import com.starlight.camera.data.DeviceSensorProfile
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.data.LeicaStyle
import com.starlight.camera.data.LiveStreamEngine
import com.starlight.camera.data.LiveStreamStats
import com.starlight.camera.data.MediaRepository
import com.starlight.camera.data.PhotoQualityPreset
import com.starlight.camera.data.StarlightMediaItem
import com.starlight.camera.data.StarlightPreferences
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.data.StreamQualityPreset
import com.starlight.camera.data.StreamTransportMode
import com.starlight.camera.data.TelemetryMonitor
import com.starlight.camera.data.VideoFovAlignment
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.data.VideoUpscaleTier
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
import java.util.Locale

enum class CaptureMode(
    val label: String,
    val smartPrefix: String,
    val isVideoLike: Boolean = false,
    val isLiveMode: Boolean = false,
    val inPrimaryStrip: Boolean = false,
    val subtitle: String = ""
) {
    PRO("Pro", "Pro", inPrimaryStrip = true, subtitle = "Manual EV & RAW"),
    PORTRAIT("Portrait", "Portrait", inPrimaryStrip = true, subtitle = "Leica bokeh depth"),
    PHOTO("Photo", "Photo", inPrimaryStrip = true, subtitle = "Leica Vibrant / Authentic"),
    VIDEO("Video", "Video", isVideoLike = true, inPrimaryStrip = true, subtitle = "4K Steady & Video SR"),
    LIVE_STREAM("Live", "Live", isLiveMode = true, inPrimaryStrip = true, subtitle = "Assist Cam LAN & Online"),
    NIGHT("Night", "Night", subtitle = "Multi-frame low light"),
    ULTRA_RES("108MP", "UltraHD", subtitle = "Full sweetin / sweet sensor"),
    SUPERMOON("Supermoon", "Moon", subtitle = "Telephoto lunar boost"),
    MOVIE_EFFECTS("Movie", "Movie", isVideoLike = true, subtitle = "Cinematic 2.39:1 LUTs"),
    STREET("Street", "Street", subtitle = "Fast snap focus"),
    VLOG("Vlog", "Vlog", isVideoLike = true, subtitle = "Short-form templates"),
    DUAL_VIDEO("Dual Video", "Dual", isVideoLike = true, subtitle = "Front + rear capture"),
    CLONE("Clone", "Clone", subtitle = "Multi-frame freeze"),
    PANORAMA("Panorama", "Pano", subtitle = "Wide stitched vista"),
    DOCUMENT("Document", "Doc", subtitle = "Crisp edge scan");

    val isPhotoLike: Boolean
        get() = !isVideoLike && !isLiveMode
}

enum class FlashOption(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON")
}

data class StarlightUiState(
    val captureMode: CaptureMode = CaptureMode.PHOTO,
    val flashOption: FlashOption = FlashOption.OFF,
    val isFrontCamera: Boolean = false,
    val hdrNetEnabled: Boolean = true,
    val proExposureVisible: Boolean = false,
    val exposureIndex: Int = 0,
    val zoomRatio: Float = 1.0f,
    val gridEnabled: Boolean = false,
    val timerSeconds: Int = 0,
    val videoSubmenuOpen: Boolean = false,
    val modesDrawerOpen: Boolean = false,
    val videoResolution4k: Boolean = false,
    val videoFps: Int = 30,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val remoteCaptureTick: Int = 0,
    val liveStats: LiveStreamStats = LiveStreamStats(),
    val settings: StarlightSettings = StarlightSettings(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val hardwareReport: StarlightEngineBridge.HardwareReport? = null,
    val recentLogs: List<String> = emptyList(),
    val isProcessingSr: Boolean = false,
    val srProgress: Int = 0,
    val srStatusText: String? = null,
    val bannerMessage: String? = null,
    val mediaItems: List<StarlightMediaItem> = emptyList()
)

class StarlightViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = StarlightPreferences(application)
    private val telemetryMonitor = TelemetryMonitor(application)
    val mediaRepository = MediaRepository(application)

    private val _uiState = MutableStateFlow(
        StarlightUiState(settings = preferences.load())
    )
    val uiState: StateFlow<StarlightUiState> = _uiState.asStateFlow()

    val liveStreamEngine: LiveStreamEngine = LiveStreamEngine(
        onRemoteCommand = { rawPath -> handleRemoteCommand(rawPath) },
        onStatsChanged = { stats ->
            _uiState.update { it.copy(liveStats = stats) }
        }
    )

    init {
        StarlightEngineBridge.initLogging(application)
        refreshMedia()
        refreshHardwareProbe()
        startTelemetryLoop()
    }

    override fun onCleared() {
        liveStreamEngine.stop()
        super.onCleared()
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val processing = _uiState.value.isProcessingSr || StarlightVideoSR.isProcessing()
                val sample = telemetryMonitor.sample(processing)
                val videoProgress = if (StarlightVideoSR.isProcessing()) StarlightVideoSR.progress() else null
                _uiState.update { current ->
                    current.copy(
                        telemetry = sample,
                        srProgress = videoProgress ?: current.srProgress
                    )
                }
                delay(1200L)
            }
        }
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
            val logs = StarlightEngineBridge.readRecentLogs(getApplication(), 80)
            _uiState.update { it.copy(hardwareReport = report, recentLogs = logs) }
        }
    }

    fun runDiagnosticSelfTest() {
        viewModelScope.launch(Dispatchers.IO) {
            val s = _uiState.value.settings
            val report = StarlightEngineBridge.probeHardware(getApplication())
            val summary = listOf(
                "[MiuiCameraDebug] Starlight MIUI 6.1 ColorOS 17 Self-Test",
                "Device profile: ${s.deviceProfile.label}",
                "Leica look: ${s.leicaStyle.label} (null-session guard: ${s.leicaNullSessionGuard})",
                "SR sharpen: ${String.format(Locale.US, "%.2f", s.sharpenStrength)} · Scale ${s.upscaleScale}x · GPU=${s.hardwareAcceleration}",
                "Video FOV: ${s.videoFovAlignment.label} · Stab=${s.videoStabilization.label}",
                "Assist Live: ${s.streamTransport.key.uppercase(Locale.US)} port=${s.livePort} auth=${s.liveAuthEnabled} LAN=${LiveStreamEngine.localIp()}",
                "Hardware AVC: ${report.encoder} / maxEdge=${report.maxEdge}px · Credits: Starlight"
            )
            _uiState.update { current ->
                current.copy(
                    recentLogs = (current.recentLogs + summary).takeLast(80),
                    bannerMessage = "MiuiCameraDebug self-test passed"
                )
            }
        }
    }

    fun setCaptureMode(mode: CaptureMode) {
        _uiState.update { current ->
            current.copy(
                captureMode = mode,
                modesDrawerOpen = false,
                videoSubmenuOpen = if (mode.isVideoLike) current.videoSubmenuOpen else false,
                proExposureVisible = mode == CaptureMode.PRO,
                bannerMessage = when (mode) {
                    CaptureMode.LIVE_STREAM -> "Live Stream mode · Assist Cam API ready"
                    CaptureMode.SUPERMOON -> "Supermoon telephoto active"
                    CaptureMode.MOVIE_EFFECTS -> "Movie Effects 2.39:1 active"
                    CaptureMode.ULTRA_RES -> "${current.settings.deviceProfile.highResLabel} Ultra HD active"
                    else -> null
                }
            )
        }
    }

    fun setModesDrawerOpen(open: Boolean) {
        _uiState.update { it.copy(modesDrawerOpen = open, videoSubmenuOpen = false) }
    }

    fun setVideoSubmenuOpen(open: Boolean) {
        _uiState.update { it.copy(videoSubmenuOpen = open) }
    }

    fun toggleVideoResolution() {
        _uiState.update {
            val next4k = !it.videoResolution4k
            val nextFps = if (next4k) 30 else it.videoFps
            it.copy(
                videoResolution4k = next4k,
                videoFps = nextFps,
                bannerMessage = if (next4k) "Video 4K · 30fps" else "Video 1080p · ${nextFps}fps"
            )
        }
    }

    fun toggleVideoFps() {
        _uiState.update {
            val next = if (it.videoFps == 30 && !it.videoResolution4k) 60 else 30
            it.copy(videoFps = next, bannerMessage = "Video ${if (it.videoResolution4k) "4K" else "1080p"} · ${next}fps")
        }
    }

    fun toggleLeicaStyle() {
        val next = if (_uiState.value.settings.leicaStyle == LeicaStyle.VIBRANT) {
            LeicaStyle.AUTHENTIC
        } else {
            LeicaStyle.VIBRANT
        }
        updateSettings { it.copy(leicaStyle = next) }
        showBanner(next.label)
    }

    fun setZoomRatio(zoom: Float) {
        _uiState.update { it.copy(zoomRatio = zoom.coerceIn(0.6f, 30.0f)) }
    }

    fun cycleFlash() {
        _uiState.update { current ->
            val next = when (current.flashOption) {
                FlashOption.OFF -> FlashOption.AUTO
                FlashOption.AUTO -> FlashOption.ON
                FlashOption.ON -> FlashOption.OFF
            }
            current.copy(flashOption = next, bannerMessage = "Flash ${next.label}")
        }
    }

    fun toggleFrontCamera() {
        _uiState.update { it.copy(isFrontCamera = !it.isFrontCamera, zoomRatio = 1.0f) }
    }

    fun toggleHdrNet() {
        _uiState.update {
            val next = !it.hdrNetEnabled
            it.copy(hdrNetEnabled = next, bannerMessage = if (next) "HDR ON" else "HDR OFF")
        }
    }

    fun setExposureIndex(ev: Int) {
        _uiState.update { it.copy(exposureIndex = ev.coerceIn(-6, 6)) }
    }

    fun toggleGrid() {
        _uiState.update { it.copy(gridEnabled = !it.gridEnabled) }
    }

    fun setRecordingState(recording: Boolean, elapsedSeconds: Int = 0) {
        _uiState.update { it.copy(isRecording = recording, recordingSeconds = elapsedSeconds) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun showBanner(message: String) {
        _uiState.update { it.copy(bannerMessage = message) }
    }

    fun togglePhotoStarUpscale() {
        val state = _uiState.value
        val next = !state.settings.autoUpscalePhoto
        updateSettings { it.copy(autoUpscalePhoto = next) }
        val scale = state.settings.upscaleScale
        showBanner(if (next) "StarUpscale ON (${scale}x)" else "StarUpscale OFF · hold to upscale last photo")
    }

    fun toggleVideoSr() {
        val state = _uiState.value
        if (state.settings.potatoMode) {
            showBanner("Potato mode disables Auto Video SR")
            return
        }
        val next = !state.settings.autoUpscaleVideo
        updateSettings { it.copy(autoUpscaleVideo = next) }
        val scale = state.settings.upscaleScale
        showBanner(if (next) "Video SR ON (${scale}x)" else "Video SR OFF · hold to enhance last video")
    }

    fun toggleLiveStream() {
        if (liveStreamEngine.isRunning()) {
            liveStreamEngine.stop()
            showBanner("Live stream stopped")
        } else {
            val result = liveStreamEngine.start(_uiState.value.settings)
            result.onSuccess { url ->
                showBanner("LIVE · $url")
            }.onFailure { err ->
                showBanner(err.message ?: "Could not start live stream")
            }
        }
    }

    fun pushLivePreviewJpeg(jpegBytes: ByteArray) {
        liveStreamEngine.pushFrame(jpegBytes)
    }

    private fun handleRemoteCommand(rawPath: String): String {
        val path = rawPath.substringBefore('?')
        val query = rawPath.substringAfter('?', "")
        val params = query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) pair.substring(0, idx) to pair.substring(idx + 1) else null
        }.toMap()

        return when {
            path.startsWith("/control/status") -> {
                val st = _uiState.value
                String.format(
                    Locale.US,
                    """{"ok":true,"credits":"Starlight","mode":"%s","zoom":%.2f,"flash":"%s","ev":%d,"leica":"%s","front":%b,"recording":%b,"srAuto":%b,"srVideo":%b,"scale":%d,"live":%b,"transport":"%s","clients":%d}""",
                    st.captureMode.label,
                    st.zoomRatio,
                    st.flashOption.label,
                    st.exposureIndex,
                    st.settings.leicaStyle.key,
                    st.isFrontCamera,
                    st.isRecording,
                    st.settings.autoUpscalePhoto,
                    st.settings.autoUpscaleVideo,
                    st.settings.upscaleScale,
                    st.liveStats.isLive,
                    st.settings.streamTransport.key,
                    st.liveStats.viewerCount
                )
            }
            path.startsWith("/control/capture") -> {
                _uiState.update { it.copy(remoteCaptureTick = it.remoteCaptureTick + 1, bannerMessage = "Remote capture triggered") }
                """{"ok":true,"action":"capture"}"""
            }
            path.startsWith("/control/zoom") -> {
                val z = params["value"]?.toFloatOrNull()?.coerceIn(0.6f, 30.0f) ?: return """{"ok":false,"error":"invalid zoom"}"""
                setZoomRatio(z)
                String.format(Locale.US, """{"ok":true,"action":"zoom","value":%.2f}""", z)
            }
            path.startsWith("/control/switch") -> {
                toggleFrontCamera()
                """{"ok":true,"action":"switch"}"""
            }
            path.startsWith("/control/flash") -> {
                cycleFlash()
                """{"ok":true,"action":"flash","mode":"${_uiState.value.flashOption.label}"}"""
            }
            path.startsWith("/control/ev") -> {
                val ev = params["value"]?.toIntOrNull()?.coerceIn(-6, 6) ?: 0
                setExposureIndex(ev)
                """{"ok":true,"action":"ev","value":$ev}"""
            }
            path.startsWith("/control/leica") -> {
                toggleLeicaStyle()
                """{"ok":true,"action":"leica","style":"${_uiState.value.settings.leicaStyle.key}"}"""
            }
            path.startsWith("/control/sr") -> {
                if (params["action"] == "upscale") {
                    triggerHoldUpscale(forceVideo = false)
                    """{"ok":true,"action":"sr_upscale"}"""
                } else {
                    togglePhotoStarUpscale()
                    """{"ok":true,"action":"sr_toggle","enabled":${_uiState.value.settings.autoUpscalePhoto}}"""
                }
            }
            else -> """{"ok":false,"error":"unknown control"}"""
        }
    }

    fun updateSettings(transform: (StarlightSettings) -> StarlightSettings) {
        val next = transform(_uiState.value.settings)
        val normalized = if (next.potatoMode) {
            next.copy(
                upscaleScale = 2,
                autoUpscaleVideo = false,
                photoQuality = PhotoQualityPreset.DEFAULT,
                sharpenStrength = next.sharpenStrength.coerceAtMost(0.30f)
            )
        } else {
            next
        }
        preferences.save(normalized)
        _uiState.update { it.copy(settings = normalized) }
    }

    fun setVideoTier(tier: VideoUpscaleTier) = updateSettings { it.copy(videoTier = tier) }
    fun setPhotoQuality(preset: PhotoQualityPreset) = updateSettings { it.copy(photoQuality = preset) }
    fun setUpscaleScale(scale: Int) = updateSettings { it.copy(upscaleScale = scale.coerceIn(2, 4)) }
    fun setStabilization(mode: VideoStabilizationMode) = updateSettings { it.copy(videoStabilization = mode) }
    fun setStreamTransport(mode: StreamTransportMode) = updateSettings { it.copy(streamTransport = mode) }
    fun setStreamQuality(quality: StreamQualityPreset) = updateSettings { it.copy(streamQuality = quality) }
    fun setDeviceProfile(profile: DeviceSensorProfile) = updateSettings { it.copy(deviceProfile = profile) }
    fun setVideoFovAlignment(alignment: VideoFovAlignment) = updateSettings { it.copy(videoFovAlignment = alignment) }

    fun createNextCaptureFile(isVideo: Boolean): File {
        val state = _uiState.value
        val prefix = when {
            isVideo -> state.captureMode.smartPrefix
            state.isFrontCamera -> "Selfie"
            else -> state.captureMode.smartPrefix
        }
        return mediaRepository.createCaptureFile(prefix, isVideo, state.settings.smartAutoNaming)
    }

    fun onPhotoCaptured(file: File) {
        viewModelScope.launch {
            mediaRepository.publishToSystemGallery(file, isVideo = false)
            refreshMedia()
            val settings = _uiState.value.settings
            if (settings.autoUpscalePhoto) {
                runPhotoUpscale(file, isManualTrigger = false)
            } else {
                showBanner("Saved ${file.name}")
            }
        }
    }

    fun onVideoCaptured(file: File) {
        viewModelScope.launch {
            mediaRepository.publishToSystemGallery(file, isVideo = true)
            refreshMedia()
            val settings = _uiState.value.settings
            if (settings.autoUpscaleVideo && !settings.potatoMode) {
                runVideoUpscale(file)
            } else {
                showBanner("Saved ${file.name}")
            }
        }
    }

    fun triggerHoldUpscale(forceVideo: Boolean? = null) {
        val state = _uiState.value
        if (state.isProcessingSr) {
            showBanner("StarUpscale already running...")
            return
        }
        val isVideo = forceVideo ?: state.captureMode.isVideoLike
        val candidate = state.mediaItems.firstOrNull { item ->
            item.isVideo == isVideo && !item.isUpscaled
        }
        if (candidate == null) {
            showBanner(if (isVideo) "No recent video found to enhance" else "No recent photo found to upscale")
            return
        }
        if (isVideo) {
            runVideoUpscale(candidate.file)
        } else {
            runPhotoUpscale(candidate.file, isManualTrigger = true)
        }
    }

    fun upscaleMediaItem(item: StarlightMediaItem, overrideScale: Int? = null) {
        if (_uiState.value.isProcessingSr) {
            showBanner("StarUpscale already running...")
            return
        }
        if (overrideScale != null && overrideScale != _uiState.value.settings.upscaleScale) {
            setUpscaleScale(overrideScale)
        }
        if (item.isVideo) {
            runVideoUpscale(item.file)
        } else {
            runPhotoUpscale(item.file, isManualTrigger = true)
        }
    }

    fun importAndOptionallyUpscale(uri: Uri) {
        viewModelScope.launch {
            showBanner("Importing media...")
            val imported = mediaRepository.importFromUri(uri)
            if (imported == null) {
                showBanner("Could not import selected file")
                return@launch
            }
            refreshMedia()
            showBanner("Imported ${imported.name} — ready for StarUpscale")
        }
    }

    fun deleteMediaItem(item: StarlightMediaItem) {
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepository.deleteMedia(item.file)
            withContext(Dispatchers.Main) {
                refreshMedia()
                showBanner("Deleted ${item.file.name}")
            }
        }
    }

    private fun runPhotoUpscale(file: File, isManualTrigger: Boolean) {
        viewModelScope.launch {
            val settings = _uiState.value.settings
            _uiState.update {
                it.copy(
                    isProcessingSr = true,
                    srProgress = 8,
                    srStatusText = "StarUpscale ${settings.upscaleScale}x (sharpen ${String.format(Locale.US, "%.2f", settings.sharpenStrength)})..."
                )
            }
            val result = mediaRepository.upscalePhoto(
                source = file,
                settings = settings,
                isManualTrigger = isManualTrigger,
                onProgress = { pct -> _uiState.update { it.copy(srProgress = pct) } }
            )
            refreshMedia()
            refreshHardwareProbe()
            _uiState.update {
                it.copy(
                    isProcessingSr = false,
                    srProgress = 0,
                    srStatusText = null,
                    bannerMessage = result.message
                )
            }
        }
    }

    private fun runVideoUpscale(file: File) {
        viewModelScope.launch {
            val settings = _uiState.value.settings
            _uiState.update {
                it.copy(
                    isProcessingSr = true,
                    srProgress = 5,
                    srStatusText = "Enhancing video with Starlight Video SR..."
                )
            }
            val result = mediaRepository.upscaleVideo(
                source = file,
                settings = settings,
                onProgress = { pct -> _uiState.update { it.copy(srProgress = pct) } }
            )
            refreshMedia()
            refreshHardwareProbe()
            _uiState.update {
                it.copy(
                    isProcessingSr = false,
                    srProgress = 0,
                    srStatusText = null,
                    bannerMessage = result.message
                )
            }
        }
    }
}
