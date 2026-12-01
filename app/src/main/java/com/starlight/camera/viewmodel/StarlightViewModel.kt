package com.starlight.camera.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.starlight.camera.StarlightEngineBridge
import com.starlight.camera.StarlightVideoSR
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.data.MediaRepository
import com.starlight.camera.data.PhotoQualityPreset
import com.starlight.camera.data.StarlightMediaItem
import com.starlight.camera.data.StarlightPreferences
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.data.TelemetryMonitor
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

enum class CaptureMode(val label: String, val smartPrefix: String) {
    NIGHT_SIGHT("Night Sight", "Night"),
    PORTRAIT("Portrait", "Portrait"),
    CAMERA("Camera", "Photo"),
    VIDEO("Video", "Video")
}

enum class LensProfile(val label: String, val zoomRatio: Float, val smartPrefix: String) {
    BW("B&W", 1.0f, "B&W"),
    MACRO("Macro", 2.0f, "Macro"),
    DSLR("DSLR", 1.0f, "Photo"),
    WIDE("Wide", 0.6f, "Wide"),
    MP_108("108MP", 1.0f, "108MP")
}

enum class FlashOption(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON")
}

data class StarlightUiState(
    val captureMode: CaptureMode = CaptureMode.CAMERA,
    val lensProfile: LensProfile = LensProfile.DSLR,
    val flashOption: FlashOption = FlashOption.OFF,
    val isFrontCamera: Boolean = false,
    val hdrNetEnabled: Boolean = true,
    val awbEnabled: Boolean = true,
    val leicaLookEnabled: Boolean = false,
    val proExposureVisible: Boolean = false,
    val exposureIndex: Int = 0,
    val libProfileActive: Boolean = true,
    val highResActive: Boolean = true,
    val zoomRatio: Float = 1.0f,
    val gridEnabled: Boolean = false,
    val timerSeconds: Int = 0,
    val quickDrawerOpen: Boolean = false,
    val isRecording: Boolean = false,
    val recordingSeconds: Int = 0,
    val settings: StarlightSettings = StarlightSettings(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val hardwareReport: StarlightEngineBridge.HardwareReport? = null,
    val recentLogs: List<String> = emptyList(),
    val mediaItems: List<StarlightMediaItem> = emptyList(),
    val isProcessingSr: Boolean = false,
    val srProgress: Int = 0,
    val srStatusText: String? = null,
    val bannerMessage: String? = null
)

class StarlightViewModel(application: Application) : AndroidViewModel(application) {
    private val preferences = StarlightPreferences(application)
    private val telemetryMonitor = TelemetryMonitor(application)
    val mediaRepository = MediaRepository(application)

    private val _uiState = MutableStateFlow(
        StarlightUiState(settings = preferences.load())
    )
    val uiState: StateFlow<StarlightUiState> = _uiState.asStateFlow()

    init {
        StarlightEngineBridge.initLogging(application)
        refreshMedia()
        refreshHardwareProbe()
        startTelemetryLoop()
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

    fun setCaptureMode(mode: CaptureMode) {
        _uiState.update { it.copy(captureMode = mode) }
    }

    fun setLensProfile(profile: LensProfile) {
        _uiState.update {
            it.copy(
                lensProfile = profile,
                zoomRatio = profile.zoomRatio
            )
        }
    }

    fun setZoomRatio(zoom: Float) {
        _uiState.update { it.copy(zoomRatio = zoom.coerceIn(0.6f, 10.0f)) }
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
            it.copy(hdrNetEnabled = next, bannerMessage = if (next) "HDR+ Enhanced ON" else "HDR+ OFF")
        }
    }

    fun toggleAwb() {
        _uiState.update {
            val next = !it.awbEnabled
            it.copy(awbEnabled = next, bannerMessage = if (next) "Google AWB ON" else "AWB Auto")
        }
    }

    fun toggleLeicaLook() {
        _uiState.update {
            val next = !it.leicaLookEnabled
            it.copy(leicaLookEnabled = next, bannerMessage = if (next) "Leica Vignette ON" else "Leica Vignette OFF")
        }
    }

    fun toggleProExposure() {
        _uiState.update { it.copy(proExposureVisible = !it.proExposureVisible) }
    }

    fun setExposureIndex(ev: Int) {
        _uiState.update { it.copy(exposureIndex = ev) }
    }

    fun toggleLibProfile() {
        _uiState.update {
            val next = !it.libProfileActive
            it.copy(
                libProfileActive = next,
                bannerMessage = if (next) "EOS R10 DSLR profile active" else "Stock sensor curve"
            )
        }
    }

    fun toggleHighRes() {
        _uiState.update {
            val next = !it.highResActive
            it.copy(highResActive = next, bannerMessage = if (next) "High-Res SR pipeline ON" else "Standard resolution")
        }
    }

    fun toggleGrid() {
        _uiState.update { it.copy(gridEnabled = !it.gridEnabled) }
    }

    fun cycleTimer() {
        _uiState.update { current ->
            val next = when (current.timerSeconds) {
                0 -> 3
                3 -> 10
                else -> 0
            }
            current.copy(
                timerSeconds = next,
                bannerMessage = if (next == 0) "Timer OFF" else "Timer ${next}s"
            )
        }
    }

    fun setQuickDrawerOpen(open: Boolean) {
        _uiState.update { it.copy(quickDrawerOpen = open) }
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

    fun toggleUpscaleChip() {
        val state = _uiState.value
        val isVideo = state.captureMode == CaptureMode.VIDEO
        val updated = if (isVideo) {
            if (state.settings.potatoMode) {
                showBanner("Potato mode disables auto video SR")
                return
            }
            state.settings.copy(autoUpscaleVideo = !state.settings.autoUpscaleVideo)
        } else {
            state.settings.copy(autoUpscalePhoto = !state.settings.autoUpscalePhoto)
        }
        updateSettings(updated)
        val scale = updated.upscaleScale
        val msg = if (isVideo) {
            if (updated.autoUpscaleVideo) "Video SR ON · ${scale}x auto"
            else "Video SR OFF · hold to process last video"
        } else {
            if (updated.autoUpscalePhoto) "Starlight SR ON · ${scale}x auto"
            else "Starlight SR OFF · hold to process last photo"
        }
        showBanner(msg)
    }

    fun updateSettings(transform: (StarlightSettings) -> StarlightSettings) {
        val next = transform(_uiState.value.settings)
        updateSettings(next)
    }

    private fun updateSettings(next: StarlightSettings) {
        val normalized = if (next.potatoMode) {
            next.copy(
                upscaleScale = 2,
                autoUpscaleVideo = false,
                photoQuality = PhotoQualityPreset.DEFAULT
            )
        } else {
            next
        }
        preferences.save(normalized)
        _uiState.update { it.copy(settings = normalized) }
        refreshHardwareProbe()
    }

    fun setVideoTier(tier: VideoUpscaleTier) = updateSettings { it.copy(videoTier = tier) }
    fun setPhotoQuality(preset: PhotoQualityPreset) = updateSettings { it.copy(photoQuality = preset) }
    fun setUpscaleScale(scale: Int) = updateSettings { it.copy(upscaleScale = scale.coerceIn(2, 4)) }
    fun setStabilization(mode: VideoStabilizationMode) = updateSettings { it.copy(videoStabilization = mode) }

    fun createNextCaptureFile(isVideo: Boolean): File {
        val state = _uiState.value
        val prefix = when {
            isVideo -> "Video"
            state.isFrontCamera -> "Selfie"
            state.captureMode == CaptureMode.NIGHT_SIGHT -> "Night"
            state.captureMode == CaptureMode.PORTRAIT -> "Portrait"
            else -> state.lensProfile.smartPrefix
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

    fun triggerHoldUpscale() {
        val state = _uiState.value
        if (state.isProcessingSr) {
            showBanner("Starlight SR already running...")
            return
        }
        val isVideo = state.captureMode == CaptureMode.VIDEO
        val candidate = state.mediaItems.firstOrNull { item ->
            item.isVideo == isVideo && !item.isUpscaled
        }
        if (candidate == null) {
            showBanner(if (isVideo) "No source video found to upscale" else "No source photo found to upscale")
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
            showBanner("Starlight SR already running...")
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
            showBanner("Imported ${imported.name} — ready for Starlight SR")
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
                    srStatusText = "Upscaling photo (${settings.upscaleScale}x)..."
                )
            }
            val result = mediaRepository.upscalePhoto(
                source = file,
                settings = settings,
                isManualTrigger = isManualTrigger,
                onProgress = { pct ->
                    _uiState.update { it.copy(srProgress = pct) }
                }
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
                    srStatusText = "Transcoding video with Starlight Video SR..."
                )
            }
            val result = mediaRepository.upscaleVideo(
                source = file,
                settings = settings,
                onProgress = { pct ->
                    _uiState.update { it.copy(srProgress = pct) }
                }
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
