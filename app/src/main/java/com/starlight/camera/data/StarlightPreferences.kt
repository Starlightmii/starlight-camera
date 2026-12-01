@file:Suppress("DEPRECATION")

package com.starlight.camera.data

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager

enum class PhotoQualityPreset(val key: String, val label: String, val summary: String) {
    DEFAULT(
        key = "default",
        label = "Default — 2x, 24 MP, JPEG 98",
        summary = "Fast multi-step bicubic + calibrated 0.45 unsharp"
    ),
    MAX(
        key = "max",
        label = "vMax — up to 4x, 40 MP, JPEG 100",
        summary = "GLES2 GPU / Lanczos3 pipeline with EXIF + DNG guard"
    );

    companion object {
        fun fromKey(key: String?): PhotoQualityPreset =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

enum class VideoUpscaleTier(val key: String, val label: String) {
    AUTO("auto", "Auto (capability probe)"),
    UHD_2160("2160", "4K UHD (2160p)"),
    QHD_1440("1440", "2.5K QHD (1440p)"),
    FHD_1080("1080", "Full HD (1080p)"),
    OFF("off", "Off");

    companion object {
        fun fromKey(key: String?): VideoUpscaleTier =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class VideoStabilizationMode(val key: String, val label: String) {
    OFF("0", "Off"),
    EIS("1", "Steady Video (EIS)"),
    EIS_OIS("2", "Steady Pro (EIS + OIS)");

    companion object {
        fun fromKey(key: String?): VideoStabilizationMode =
            entries.firstOrNull { it.key == key } ?: EIS
    }
}

enum class StreamTransportMode(val key: String, val label: String) {
    LOCAL_LAN("lan", "Local LAN (Wi-Fi / Browser)"),
    ONLINE_RTMP("online", "Online Server (RTMP / Push URL)"),
    DUAL("dual", "Dual (Local LAN + Online Relay)");

    companion object {
        fun fromKey(key: String?): StreamTransportMode =
            entries.firstOrNull { it.key == key } ?: LOCAL_LAN
    }
}

enum class StreamQualityPreset(val key: String, val label: String, val maxWidth: Int, val jpegQuality: Int) {
    SD_480("480p", "480p · Low Latency", 640, 60),
    HD_720("720p", "720p · Balanced HD", 960, 70),
    FHD_1080("1080p", "1080p · Crisp Studio", 1280, 78);

    companion object {
        fun fromKey(key: String?): StreamQualityPreset =
            entries.firstOrNull { it.key == key } ?: HD_720
    }
}

enum class DeviceSensorProfile(val key: String, val label: String, val highResLabel: String) {
    SWEETIN_108MP("sweetin", "sweetin (Redmi Note 10 Pro Max · 108 MP)", "108MP"),
    SWEET_64MP("sweet", "sweet (Redmi Note 10 Pro · 64 MP)", "64MP");

    companion object {
        fun fromKey(key: String?): DeviceSensorProfile =
            entries.firstOrNull { it.key == key } ?: SWEETIN_108MP
    }
}

enum class LeicaStyle(val key: String, val shortLabel: String, val label: String) {
    VIBRANT("vibrant", "VIB", "Leica Vibrant"),
    AUTHENTIC("authentic", "AUTH", "Leica Authentic");

    companion object {
        fun fromKey(key: String?): LeicaStyle =
            entries.firstOrNull { it.key == key } ?: VIBRANT
    }
}

enum class VideoFovAlignment(val key: String, val label: String) {
    OPLUS_MATCH("oplus", "Oplus 1x FOV Match (Fixes Crop)"),
    NATIVE("native", "MIUI Native Sensor Crop");

    companion object {
        fun fromKey(key: String?): VideoFovAlignment =
            entries.firstOrNull { it.key == key } ?: OPLUS_MATCH
    }
}

data class StarlightSettings(
    // StarUpscale & Colour Science
    val smartAutoNaming: Boolean = true,
    val autoUpscalePhoto: Boolean = false,
    val autoUpscaleVideo: Boolean = false,
    val potatoMode: Boolean = false,
    val videoTier: VideoUpscaleTier = VideoUpscaleTier.AUTO,
    val showUpscaleButton: Boolean = true,
    val photoQuality: PhotoQualityPreset = PhotoQualityPreset.DEFAULT,
    val upscaleScale: Int = 2,
    val sharpenStrength: Float = 0.45f,
    val starlightColorProfile: Boolean = true,
    val deleteOriginalAfterUpscale: Boolean = false,
    val hardwareAcceleration: Boolean = true,

    // ColorOS 17 "Living Flow" Liquid Soft Glass
    val cpuGpuOverlay: Boolean = false,
    val glassUi: Boolean = true,
    val glassIntensity: Float = 0.85f,
    val luminousCounterGlow: Boolean = true,
    val fluidSpringMotion: Boolean = true,

    // Assist Cam -> Live Stream & Remote Control API
    val streamTransport: StreamTransportMode = StreamTransportMode.LOCAL_LAN,
    val livePort: Int = 8080,
    val liveAuthEnabled: Boolean = false,
    val liveUsername: String = "starlight",
    val livePassword: String = "",
    val onlineServerUrl: String = "",
    val onlineStreamKey: String = "",
    val streamQuality: StreamQualityPreset = StreamQualityPreset.HD_720,
    val streamFps: Int = 15,
    val remoteControlEnabled: Boolean = true,

    // MIUI Camera 6.1 ColorOS 17 (sweet/sweetin) Port Tuning
    val videoStabilization: VideoStabilizationMode = VideoStabilizationMode.EIS,
    val deviceProfile: DeviceSensorProfile = DeviceSensorProfile.SWEETIN_108MP,
    val leicaStyle: LeicaStyle = LeicaStyle.VIBRANT,
    val videoFovAlignment: VideoFovAlignment = VideoFovAlignment.OPLUS_MATCH,
    val leicaNullSessionGuard: Boolean = true,
    val debugLoggingEnabled: Boolean = true
)

/**
 * Unified Main Camera Settings store synchronized with StarlightPolicy, StarlightSR,
 * StarlightVideoTranscoder, ColorOS 17 Liquid Glass, and Assist Cam Live Stream.
 * Credits: Starlight.
 */
class StarlightPreferences(context: Context) {
    private val prefs: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    companion object {
        const val KEY_SMART_NAMING = "pref_starlight_smartname_key"
        const val KEY_AUTO_UPSCALE = "pref_starlight_upscale_key"
        const val KEY_AUTO_VIDEO = "pref_starlight_video_upscale_key"
        const val KEY_POTATO = "pref_starlight_potato_key"
        const val KEY_VIDEO_TIER = "pref_starlight_video_tier_key"
        const val KEY_SHOW_BUTTON = "pref_starlight_upscale_button_key"
        const val KEY_PHOTO_QUALITY = "pref_starlight_photo_quality_key"
        const val KEY_SCALE = "pref_starlight_upscale_scale_value_key"
        const val KEY_SHARPEN = "pref_starlight_sharpen_key"
        const val KEY_COLOR_PROFILE = "pref_starlight_color_profile_key"
        const val KEY_DELETE_ORIGINAL = "pref_starlight_delete_original_key"
        const val KEY_HW_ACCEL = "pref_starlight_hw_accel_key"

        const val KEY_OVERLAY = "pref_starlight_overlay_key"
        const val KEY_GLASS = "pref_starlight_glass_key"
        const val KEY_GLASS_INTENSITY = "pref_starlight_glass_intensity_key"
        const val KEY_COUNTER_GLOW = "pref_starlight_counter_glow_key"
        const val KEY_SPRING_MOTION = "pref_starlight_spring_motion_key"

        const val KEY_STREAM_TRANSPORT = "pref_starlight_live_transport_key"
        const val KEY_LIVE_PORT = "pref_starlight_live_port_key"
        const val KEY_LIVE_AUTH = "pref_starlight_live_auth_key"
        const val KEY_LIVE_USER = "pref_starlight_live_user_key"
        const val KEY_LIVE_PASS = "pref_starlight_live_pass_key"
        const val KEY_ONLINE_URL = "pref_starlight_online_url_key"
        const val KEY_ONLINE_KEY = "pref_starlight_online_key"
        const val KEY_STREAM_QUALITY = "pref_starlight_stream_quality_key"
        const val KEY_STREAM_FPS = "pref_starlight_stream_fps_key"
        const val KEY_REMOTE_CONTROL = "pref_starlight_remote_control_key"

        const val KEY_STAB = "pref_starlight_stab_key"
        const val KEY_DEVICE_PROFILE = "pref_starlight_device_profile_key"
        const val KEY_LEICA_STYLE = "pref_starlight_leica_style_key"
        const val KEY_VIDEO_FOV = "pref_starlight_video_fov_key"
        const val KEY_LEICA_GUARD = "pref_starlight_leica_guard_key"
        const val KEY_DEBUG_LOGS = "pref_starlight_debug_logs"
    }

    fun load(): StarlightSettings {
        val potato = prefs.getBoolean(KEY_POTATO, false)
        val rawAutoVideo = readBoolOrString(KEY_AUTO_VIDEO, false)
        val rawScale = readIntOrString(KEY_SCALE, 2).coerceIn(2, 4)
        return StarlightSettings(
            smartAutoNaming = prefs.getBoolean(KEY_SMART_NAMING, true),
            autoUpscalePhoto = prefs.getBoolean(KEY_AUTO_UPSCALE, false),
            autoUpscaleVideo = if (potato) false else rawAutoVideo,
            potatoMode = potato,
            videoTier = VideoUpscaleTier.fromKey(prefs.getString(KEY_VIDEO_TIER, "auto")),
            showUpscaleButton = prefs.getBoolean(KEY_SHOW_BUTTON, true),
            photoQuality = PhotoQualityPreset.fromKey(prefs.getString(KEY_PHOTO_QUALITY, "default")),
            upscaleScale = if (potato) 2 else rawScale,
            sharpenStrength = prefs.getFloat(KEY_SHARPEN, 0.45f).coerceIn(0.10f, 1.00f),
            starlightColorProfile = prefs.getBoolean(KEY_COLOR_PROFILE, true),
            deleteOriginalAfterUpscale = prefs.getBoolean(KEY_DELETE_ORIGINAL, false),
            hardwareAcceleration = prefs.getBoolean(KEY_HW_ACCEL, true),
            cpuGpuOverlay = prefs.getBoolean(KEY_OVERLAY, false),
            glassUi = prefs.getBoolean(KEY_GLASS, true),
            glassIntensity = prefs.getFloat(KEY_GLASS_INTENSITY, 0.85f).coerceIn(0.35f, 1.25f),
            luminousCounterGlow = prefs.getBoolean(KEY_COUNTER_GLOW, true),
            fluidSpringMotion = prefs.getBoolean(KEY_SPRING_MOTION, true),
            streamTransport = StreamTransportMode.fromKey(prefs.getString(KEY_STREAM_TRANSPORT, "lan")),
            livePort = prefs.getInt(KEY_LIVE_PORT, 8080).coerceIn(1024, 65535),
            liveAuthEnabled = prefs.getBoolean(KEY_LIVE_AUTH, false),
            liveUsername = prefs.getString(KEY_LIVE_USER, "starlight").orEmpty(),
            livePassword = prefs.getString(KEY_LIVE_PASS, "").orEmpty(),
            onlineServerUrl = prefs.getString(KEY_ONLINE_URL, "").orEmpty(),
            onlineStreamKey = prefs.getString(KEY_ONLINE_KEY, "").orEmpty(),
            streamQuality = StreamQualityPreset.fromKey(prefs.getString(KEY_STREAM_QUALITY, "720p")),
            streamFps = prefs.getInt(KEY_STREAM_FPS, 15).coerceIn(5, 30),
            remoteControlEnabled = prefs.getBoolean(KEY_REMOTE_CONTROL, true),
            videoStabilization = VideoStabilizationMode.fromKey(prefs.getString(KEY_STAB, "1")),
            deviceProfile = DeviceSensorProfile.fromKey(prefs.getString(KEY_DEVICE_PROFILE, "sweetin")),
            leicaStyle = LeicaStyle.fromKey(prefs.getString(KEY_LEICA_STYLE, "vibrant")),
            videoFovAlignment = VideoFovAlignment.fromKey(prefs.getString(KEY_VIDEO_FOV, "oplus")),
            leicaNullSessionGuard = prefs.getBoolean(KEY_LEICA_GUARD, true),
            debugLoggingEnabled = prefs.getBoolean(KEY_DEBUG_LOGS, true)
        )
    }

    fun save(settings: StarlightSettings) {
        val effectiveScale = if (settings.potatoMode) 2 else settings.upscaleScale.coerceIn(2, 4)
        val effectiveAutoVideo = if (settings.potatoMode) false else settings.autoUpscaleVideo
        prefs.edit()
            .putBoolean(KEY_SMART_NAMING, settings.smartAutoNaming)
            .putBoolean(KEY_AUTO_UPSCALE, settings.autoUpscalePhoto)
            .putString(KEY_AUTO_VIDEO, if (effectiveAutoVideo) "1" else "0")
            .putBoolean(KEY_POTATO, settings.potatoMode)
            .putString(KEY_VIDEO_TIER, settings.videoTier.key)
            .putBoolean(KEY_SHOW_BUTTON, settings.showUpscaleButton)
            .putString(KEY_PHOTO_QUALITY, settings.photoQuality.key)
            .putString(KEY_SCALE, effectiveScale.toString())
            .putFloat(KEY_SHARPEN, settings.sharpenStrength.coerceIn(0.10f, 1.00f))
            .putBoolean(KEY_COLOR_PROFILE, settings.starlightColorProfile)
            .putBoolean(KEY_DELETE_ORIGINAL, settings.deleteOriginalAfterUpscale)
            .putBoolean(KEY_HW_ACCEL, settings.hardwareAcceleration)
            .putBoolean(KEY_OVERLAY, settings.cpuGpuOverlay)
            .putBoolean(KEY_GLASS, settings.glassUi)
            .putFloat(KEY_GLASS_INTENSITY, settings.glassIntensity.coerceIn(0.35f, 1.25f))
            .putBoolean(KEY_COUNTER_GLOW, settings.luminousCounterGlow)
            .putBoolean(KEY_SPRING_MOTION, settings.fluidSpringMotion)
            .putString(KEY_STREAM_TRANSPORT, settings.streamTransport.key)
            .putInt(KEY_LIVE_PORT, settings.livePort.coerceIn(1024, 65535))
            .putBoolean(KEY_LIVE_AUTH, settings.liveAuthEnabled)
            .putString(KEY_LIVE_USER, settings.liveUsername)
            .putString(KEY_LIVE_PASS, settings.livePassword)
            .putString(KEY_ONLINE_URL, settings.onlineServerUrl)
            .putString(KEY_ONLINE_KEY, settings.onlineStreamKey)
            .putString(KEY_STREAM_QUALITY, settings.streamQuality.key)
            .putInt(KEY_STREAM_FPS, settings.streamFps.coerceIn(5, 30))
            .putBoolean(KEY_REMOTE_CONTROL, settings.remoteControlEnabled)
            .putString(KEY_STAB, settings.videoStabilization.key)
            .putString(KEY_DEVICE_PROFILE, settings.deviceProfile.key)
            .putString(KEY_LEICA_STYLE, settings.leicaStyle.key)
            .putString(KEY_VIDEO_FOV, settings.videoFovAlignment.key)
            .putBoolean(KEY_LEICA_GUARD, settings.leicaNullSessionGuard)
            .putBoolean(KEY_DEBUG_LOGS, settings.debugLoggingEnabled)
            .apply()
    }

    private fun readBoolOrString(key: String, def: Boolean): Boolean {
        val raw = prefs.all[key] ?: return def
        return when (raw) {
            is Boolean -> raw
            is String -> raw == "1" || raw.equals("true", ignoreCase = true)
            else -> def
        }
    }

    private fun readIntOrString(key: String, def: Int): Int {
        val raw = prefs.all[key] ?: return def
        return when (raw) {
            is Int -> raw
            is String -> raw.toIntOrNull() ?: def
            else -> def
        }
    }
}
