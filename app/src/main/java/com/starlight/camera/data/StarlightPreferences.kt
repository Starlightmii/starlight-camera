@file:Suppress("DEPRECATION")

package com.starlight.camera.data

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager

enum class PhotoQualityPreset(val key: String, val label: String, val summary: String) {
    DEFAULT(
        key = "default",
        label = "Default — 2x, 24 MP, JPEG 98",
        summary = "Fast multi-step bicubic + edge-gated unsharp"
    ),
    MAX(
        key = "max",
        label = "vMax — up to 4x, 40 MP, JPEG 100",
        summary = "GLES2 GPU / Lanczos3 pipeline with EXIF copy"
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
    EIS("1", "EIS (standard digital)"),
    EIS_OIS("2", "EIS + OIS (active hybrid)");

    companion object {
        fun fromKey(key: String?): VideoStabilizationMode =
            entries.firstOrNull { it.key == key } ?: EIS
    }
}

data class StarlightSettings(
    val smartAutoNaming: Boolean = true,
    val autoUpscalePhoto: Boolean = true,
    val autoUpscaleVideo: Boolean = false,
    val potatoMode: Boolean = false,
    val videoTier: VideoUpscaleTier = VideoUpscaleTier.AUTO,
    val showUpscaleButton: Boolean = true,
    val photoQuality: PhotoQualityPreset = PhotoQualityPreset.DEFAULT,
    val upscaleScale: Int = 2,
    val deleteOriginalAfterUpscale: Boolean = false,
    val hardwareAcceleration: Boolean = true,
    val cpuGpuOverlay: Boolean = true,
    val glassUi: Boolean = true,
    val videoStabilization: VideoStabilizationMode = VideoStabilizationMode.EIS
)

/**
 * Reads and writes the exact SharedPreferences keys used by StarlightPolicy,
 * StarlightSR, and StarlightVideoTranscoder so UI toggles immediately govern
 * the underlying Java engines.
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
        const val KEY_DELETE_ORIGINAL = "pref_starlight_delete_original_key"
        const val KEY_HW_ACCEL = "pref_starlight_hw_accel_key"
        const val KEY_OVERLAY = "pref_starlight_overlay_key"
        const val KEY_GLASS = "pref_starlight_glass_key"
        const val KEY_STAB = "pref_starlight_stab_key"
    }

    fun load(): StarlightSettings {
        val potato = prefs.getBoolean(KEY_POTATO, false)
        val rawAutoVideo = readBoolOrString(KEY_AUTO_VIDEO, false)
        val rawScale = readIntOrString(KEY_SCALE, 2).coerceIn(2, 4)
        return StarlightSettings(
            smartAutoNaming = prefs.getBoolean(KEY_SMART_NAMING, true),
            autoUpscalePhoto = prefs.getBoolean(KEY_AUTO_UPSCALE, true),
            autoUpscaleVideo = if (potato) false else rawAutoVideo,
            potatoMode = potato,
            videoTier = VideoUpscaleTier.fromKey(prefs.getString(KEY_VIDEO_TIER, "auto")),
            showUpscaleButton = prefs.getBoolean(KEY_SHOW_BUTTON, true),
            photoQuality = PhotoQualityPreset.fromKey(prefs.getString(KEY_PHOTO_QUALITY, "default")),
            upscaleScale = if (potato) 2 else rawScale,
            deleteOriginalAfterUpscale = prefs.getBoolean(KEY_DELETE_ORIGINAL, false),
            hardwareAcceleration = prefs.getBoolean(KEY_HW_ACCEL, true),
            cpuGpuOverlay = prefs.getBoolean(KEY_OVERLAY, true),
            glassUi = prefs.getBoolean(KEY_GLASS, true),
            videoStabilization = VideoStabilizationMode.fromKey(prefs.getString(KEY_STAB, "1"))
        )
    }

    fun save(settings: StarlightSettings) {
        val effectiveScale = if (settings.potatoMode) 2 else settings.upscaleScale.coerceIn(2, 4)
        val effectiveAutoVideo = if (settings.potatoMode) false else settings.autoUpscaleVideo
        prefs.edit()
            .putBoolean(KEY_SMART_NAMING, settings.smartAutoNaming)
            .putBoolean(KEY_AUTO_UPSCALE, settings.autoUpscalePhoto)
            // StarlightPolicy.autoVideo reads string "1"/"0"
            .putString(KEY_AUTO_VIDEO, if (effectiveAutoVideo) "1" else "0")
            .putBoolean(KEY_POTATO, settings.potatoMode)
            .putString(KEY_VIDEO_TIER, settings.videoTier.key)
            .putBoolean(KEY_SHOW_BUTTON, settings.showUpscaleButton)
            .putString(KEY_PHOTO_QUALITY, settings.photoQuality.key)
            .putString(KEY_SCALE, effectiveScale.toString())
            .putBoolean(KEY_DELETE_ORIGINAL, settings.deleteOriginalAfterUpscale)
            .putBoolean(KEY_HW_ACCEL, settings.hardwareAcceleration)
            .putBoolean(KEY_OVERLAY, settings.cpuGpuOverlay)
            .putBoolean(KEY_GLASS, settings.glassUi)
            .putString(KEY_STAB, settings.videoStabilization.key)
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
