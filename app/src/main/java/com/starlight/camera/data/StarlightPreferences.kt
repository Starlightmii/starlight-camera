@file:Suppress("DEPRECATION")

package com.starlight.camera.data

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager

enum class CameraThemeStyle(val key: String, val label: String, val subtitle: String) {
    LIQUID_GLASS("liquid_glass", "ColorOS 17 Liquid Glass", "Refractive backdrop glass + AGSL specular rim"),
    LEICA_CLASSIC("leica_classic", "Default Leica Classic", "Matte German rangefinder chrome & brass"),
    MIUI_LIQUID("miui_liquid", "MIUI Liquid", "HyperOS ergonomics with frosted floating pills"),
    PITCH_BLACK_OLED("pitch_black", "Pitch Black OLED", "Pure #000000 stealth cinema & astro battery saver"),
    PRO_ALPHA("pro_alpha", "Pro Alpha / Hasselblad", "Tactical orange/cyan scopes & rangefinder HUD");

    companion object {
        fun fromKey(key: String?): CameraThemeStyle =
            entries.firstOrNull { it.key == key } ?: LIQUID_GLASS
    }
}

enum class AccentStyle(val key: String, val label: String) {
    LEICA_RED("leica_red", "Leica Red (#E2231A)"),
    LEICA_GOLD("leica_gold", "Leica Gold (#F5C36C)"),
    HASSELBLAD_ORANGE("hasselblad_orange", "Hasselblad Orange (#FF6A00)"),
    HYPER_CYAN("hyper_cyan", "Starlight Cyan (#38BDF8)");

    companion object {
        fun fromKey(key: String?): AccentStyle =
            entries.firstOrNull { it.key == key } ?: LEICA_RED
    }
}

enum class AppIconOption(val key: String, val label: String, val aliasSuffix: String?) {
    LEICA_LENS("leica", "Precision Leica Lens", null),
    APERTURE("aperture", "Starlight Aperture", ".IconApertureAlias"),
    GOLD("gold", "Gold Rangefinder", ".IconGoldAlias"),
    OLED("oled", "Stealth OLED", ".IconOledAlias"),
    PRISM("prism", "Cyber Prism Pro", ".IconPrismAlias");

    companion object {
        fun fromKey(key: String?): AppIconOption =
            entries.firstOrNull { it.key == key } ?: LEICA_LENS
    }
}

enum class ShutterStyle(val key: String, val label: String) {
    CLASSIC_RING("classic", "Leica Precision Ring"),
    RED_DOT("red_dot", "Crimson Red Dot"),
    LIQUID_ORB("orb", "Liquid Glass Orb"),
    CINEMA_SQUARE("cinema", "Cinema Tally Square");

    companion object {
        fun fromKey(key: String?): ShutterStyle =
            entries.firstOrNull { it.key == key } ?: CLASSIC_RING
    }
}

enum class ShutterSoundPack(val key: String, val label: String) {
    DEFAULT("default", "Default Mechanical"),
    MODERN("modern", "Modern Crisp"),
    ART("art", "Art Rangefinder"),
    OLD("old", "Vintage Leica M3"),
    ANIME_STARLIGHT("anime", "Starlight Anime Voice"),
    CUSTOM("custom", "Custom Imported Audio"),
    SILENT("silent", "Silent");

    companion object {
        fun fromKey(key: String?): ShutterSoundPack =
            entries.firstOrNull { it.key == key } ?: OLD
    }
}

enum class ColorScienceLook(
    val key: String,
    val shortLabel: String,
    val label: String,
    val brand: String,
    val assetLut: String? = null
) {
    LEICA_LA("leica_la", "LA", "Leica Authentic", "Leica", "luts/lut_effect_db.png"),
    LEICA_LV("leica_lv", "LV", "Leica Vibrant", "Leica", "luts/lut_effect_ltg.png"),
    LEICA_M9("leica_m9", "M9", "Leica M9 CCD", "Leica", "luts/lut_normal_classic.png"),
    LEICA_M3("leica_m3", "M3", "Leica M3 Mono", "Leica", "luts/lut_effect_tbw.png"),
    SONY_SCINETONE("sony_scine", "S-CINE", "Sony S-Cinetone", "Sony", "luts/lut_log_709.png"),
    SONY_FL("sony_fl", "FL", "Sony Creative FL", "Sony", "luts/lut_normal_film.png"),
    HASSELBLAD_HNCS("hncs", "HNCS", "Hasselblad Natural", "Hasselblad", "luts/lut_normal_natural.png"),
    HASSELBLAD_XPAN("xpan", "XPAN", "Hasselblad XPAN", "Hasselblad", "luts/lut_normal_whiteandblack.png"),
    FUJI_CHROME("fuji_cc", "CC", "Fuji Classic Chrome", "Fujifilm", "luts/lut_normal_japanese.png"),
    STARLIGHT_TENSEI("tensei", "TENSEI", "Starlight Tensei", "Starlight", "luts/lut_effect_tc.png"),
    TRUE_COLOR("true_color", "TRUE", "True Color 1:1", "Neutral", null),
    AI_BOOST("ai_boost", "AI+", "AI Dynamic Boost", "Starlight AI", "luts/lut_normal_lively.png"),
    CINE_BLACKGOLD("blackgold", "B&G", "Black Gold Cinema", "MIUI Film", "luts/lut_video_blackgold.png"),
    CINE_CYBER("cyber", "CYBER", "Cyber Neon", "MIUI Film", "luts/lut_video_cyberpink.png"),
    CUSTOM_LUT("custom_lut", "LUT", "Custom Imported LUT", "Custom", null);

    companion object {
        fun fromKey(key: String?): ColorScienceLook =
            entries.firstOrNull { it.key == key } ?: LEICA_LV
    }
}

enum class ArtisticShaderEffect(val key: String, val label: String) {
    NONE("none", "Clean Optical"),
    PAPER_SKETCH("paper", "Paper Sketch"),
    MATTE_FILM("matte", "Matte Editorial"),
    HALATION("halation", "35mm Halation"),
    ANAMORPHIC("anamorphic", "Anamorphic Flare"),
    WATERCOLOR("watercolor", "Watercolor Paint"),
    VINTAGE_GRAIN("grain", "35mm Film Grain"),
    TILT_SHIFT("tilt_shift", "Miniature Tilt-Shift");

    companion object {
        fun fromKey(key: String?): ArtisticShaderEffect =
            entries.firstOrNull { it.key == key } ?: NONE
    }
}

enum class WatermarkTemplate(val key: String, val label: String) {
    NONE("none", "Off"),
    LEICA_CLASSIC("leica_classic", "Leica Classic Bar"),
    LEICA_LIMITED("leica_limited", "Leica Limited Dark"),
    HASSELBLAD_XPAN("hasselblad_xpan", "Hasselblad XPAN Strip"),
    SONY_ALPHA("sony_alpha", "Sony Alpha Telemetry"),
    FILM_FRAME("film_frame", "35mm Film Sprocket"),
    SPORTS_EXIF("sports_exif", "Sports EXIF Telemetry"),
    STARLIGHT_CUSTOM("starlight_custom", "Starlight Custom Badge");

    companion object {
        fun fromKey(key: String?): WatermarkTemplate =
            entries.firstOrNull { it.key == key } ?: LEICA_CLASSIC
    }
}

enum class TelemetryPosition(val key: String, val label: String) {
    TOP("top", "Top Safe Bar"),
    FLOATING_LEFT("float_left", "Floating Left Pill"),
    BOTTOM_ABOVE_RAIL("bottom", "Above Mode Rail");

    companion object {
        fun fromKey(key: String?): TelemetryPosition =
            entries.firstOrNull { it.key == key } ?: TOP
    }
}

enum class TelemetryShape(val key: String, val label: String) {
    CAPSULE("capsule", "Liquid Capsule"),
    COMPACT("compact", "Micro Strip"),
    FULL_BAR("full_bar", "Full Telemetry Bar");

    companion object {
        fun fromKey(key: String?): TelemetryShape =
            entries.firstOrNull { it.key == key } ?: CAPSULE
    }
}

enum class AiBackendMode(val key: String, val label: String) {
    LOCAL_ONLY("local", "Local On-Device Only"),
    HYBRID("hybrid", "Hybrid (Local + Cloud Fallback)"),
    CLOUD_BYO("cloud", "Cloud BYO Endpoint");

    companion object {
        fun fromKey(key: String?): AiBackendMode =
            entries.firstOrNull { it.key == key } ?: LOCAL_ONLY
    }
}

enum class MicInputSource(val key: String, val label: String) {
    AUTO_AI("auto_ai", "AI Voice Focus + Denoise"),
    STEREO_WIDE("stereo", "Stereo Ambience"),
    DIRECTIONAL("directional", "Directional Shot"),
    EXTERNAL_USB("usb", "External USB-C / 3.5mm"),
    BLUETOOTH("bt", "Bluetooth Mic");

    companion object {
        fun fromKey(key: String?): MicInputSource =
            entries.firstOrNull { it.key == key } ?: AUTO_AI
    }
}

enum class ScreenGlowShape(val key: String, val label: String) {
    RING("ring", "Studio Ring Glow"),
    SOFTBOX("softbox", "Full Softbox Border"),
    DUAL_TONE("dual", "Dual-Tone Split");

    companion object {
        fun fromKey(key: String?): ScreenGlowShape =
            entries.firstOrNull { it.key == key } ?: RING
    }
}

enum class MotionPhotoStyle(val key: String, val label: String) {
    CLASSIC("classic", "Classic Live Motion"),
    BOOMERANG("boomerang", "Loop Boomerang"),
    ACTION_PAN("action_pan", "Action Pan Blur"),
    LONG_EXPOSURE("long_exp", "Silky Motion Trail");

    companion object {
        fun fromKey(key: String?): MotionPhotoStyle =
            entries.firstOrNull { it.key == key } ?: CLASSIC
    }
}

enum class PhotoQualityPreset(val key: String, val label: String, val summary: String) {
    DEFAULT(
        key = "default",
        label = "Default — 2x, 24 MP, JPEG 98",
        summary = "Fast tiled GPU Lanczos3 + calibrated Tensei unsharp"
    ),
    MAX(
        key = "max",
        label = "vMax — up to 4x, 40 MP, JPEG 100",
        summary = "Tiled GLES3 GPU / Lanczos3 + LiteRT SR with EXIF guard"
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

enum class VideoResolutionProfile(
    val key: String,
    val label: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val highSpeed: Boolean = false
) {
    UHD_4K30("4k30", "4K · 30 fps", 3840, 2160, 30),
    FHD_1080P60("1080p60", "1080p · 60 fps", 1920, 1080, 60),
    FHD_1080P30("1080p30", "1080p · 30 fps", 1920, 1080, 30),
    FHD_1080P120("1080p120", "1080p · 120 fps High-Speed", 1920, 1080, 120, true),
    HD_720P240("720p240", "720p · 240 fps Slow-Mo", 1280, 720, 240, true);

    companion object {
        fun fromKey(key: String?): VideoResolutionProfile =
            entries.firstOrNull { it.key == key } ?: UHD_4K30
    }
}

enum class VideoStabilizationMode(val key: String, val label: String) {
    OFF("0", "Off"),
    EIS("1", "Steady Video (EIS)"),
    SUPER_STEADY("2", "Super Steady (Gyro + Crop EIS)");

    companion object {
        fun fromKey(key: String?): VideoStabilizationMode =
            entries.firstOrNull { it.key == key } ?: EIS
    }
}

enum class StreamTransportMode(val key: String, val label: String) {
    LOCAL_LAN("lan", "Local LAN (Wi-Fi / Browser / CLI)"),
    ONLINE_RTMP("online", "Online Server (RTMP / Push URL)"),
    DUAL("dual", "Dual (Local LAN + Online Relay)");

    companion object {
        fun fromKey(key: String?): StreamTransportMode =
            entries.firstOrNull { it.key == key } ?: LOCAL_LAN
    }
}

enum class StreamQualityPreset(val key: String, val label: String, val maxWidth: Int, val jpegQuality: Int) {
    SD_480("480p", "480p · Ultra Low Latency", 640, 62),
    HD_720("720p", "720p · Balanced HD", 960, 72),
    FHD_1080("1080p", "1080p · Crisp Studio", 1280, 80);

    companion object {
        fun fromKey(key: String?): StreamQualityPreset =
            entries.firstOrNull { it.key == key } ?: HD_720
    }
}

enum class DeviceSensorProfile(val key: String, val label: String, val highResLabel: String) {
    AUTO("auto", "Auto Probe (sweet 108 MP / sweetin 64–108 MP)", "108MP"),
    SWEETIN_108MP("sweetin_108", "sweet / sweetin Pro Max (108 MP S5KHM2)", "108MP"),
    SWEETIN_64MP("sweetin_64", "sweetin Standard (64 MP GW3)", "64MP");

    companion object {
        fun fromKey(key: String?): DeviceSensorProfile =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class LeicaStyle(val key: String, val shortLabel: String, val label: String) {
    VIBRANT("vibrant", "LV", "Leica Vibrant"),
    AUTHENTIC("authentic", "LA", "Leica Authentic");

    companion object {
        fun fromKey(key: String?): LeicaStyle =
            entries.firstOrNull { it.key == key } ?: VIBRANT
    }
}

enum class VideoFovAlignment(val key: String, val label: String) {
    OPLUS_MATCH("oplus", "Oplus 1x FOV Match (Fixes Crop)"),
    NATIVE("native", "Sensor Native Crop");

    companion object {
        fun fromKey(key: String?): VideoFovAlignment =
            entries.firstOrNull { it.key == key } ?: OPLUS_MATCH
    }
}

data class StarlightSettings(
    // Themes, Icons, Motion & Audio
    val themeStyle: CameraThemeStyle = CameraThemeStyle.LIQUID_GLASS,
    val accentStyle: AccentStyle = AccentStyle.LEICA_RED,
    val appIcon: AppIconOption = AppIconOption.LEICA_LENS,
    val shutterStyle: ShutterStyle = ShutterStyle.CLASSIC_RING,
    val glassUi: Boolean = true,
    val glassIntensity: Float = 0.88f,
    val luminousCounterGlow: Boolean = true,
    val fluidSpringMotion: Boolean = true,
    val startupIntroEnabled: Boolean = true,
    val pureHapticsEnabled: Boolean = true,
    val shutterSoundPack: ShutterSoundPack = ShutterSoundPack.OLD,
    val uiSoundsEnabled: Boolean = true,
    val customSoundUri: String = "",

    // Customizable System Telemetry HUD & Thermal Control
    val cpuGpuOverlay: Boolean = true,
    val telemetryPosition: TelemetryPosition = TelemetryPosition.TOP,
    val telemetryShape: TelemetryShape = TelemetryShape.CAPSULE,
    val telemetryShowAvgCpuTemp: Boolean = true,
    val telemetryShowBatteryTemp: Boolean = true,
    val telemetryShowCpuPct: Boolean = true,
    val telemetryShowGpuStats: Boolean = true,
    val telemetryShowRam: Boolean = true,
    val telemetryShowBatteryPct: Boolean = true,
    val telemetryShowFps: Boolean = true,
    val thermalPacerEnabled: Boolean = true,

    // Color Science, Effects, Beauty & Watermarks
    val colorLook: ColorScienceLook = ColorScienceLook.LEICA_LV,
    val lutIntensity: Float = 0.85f,
    val customLutUri: String = "",
    val artisticShader: ArtisticShaderEffect = ArtisticShaderEffect.NONE,
    val beautyStrength: Float = 0.0f,
    val vignetteStrength: Float = 0.12f,
    val watermarkTemplate: WatermarkTemplate = WatermarkTemplate.LEICA_CLASSIC,
    val customWatermarkText: String = "STARLIGHT OPTICS",
    val watermarkShowExif: Boolean = true,

    // StarUpscale & GPU Frame Interpolation
    val smartAutoNaming: Boolean = true,
    val autoUpscalePhoto: Boolean = false,
    val autoUpscaleVideo: Boolean = false,
    val gpuFrameInterpolation: Boolean = false,
    val potatoMode: Boolean = false,
    val videoTier: VideoUpscaleTier = VideoUpscaleTier.AUTO,
    val showUpscaleButton: Boolean = true,
    val photoQuality: PhotoQualityPreset = PhotoQualityPreset.DEFAULT,
    val upscaleScale: Int = 2,
    val sharpenStrength: Float = 0.45f,
    val starlightColorProfile: Boolean = true,
    val deleteOriginalAfterUpscale: Boolean = false,
    val hardwareAcceleration: Boolean = true,

    // Hardware Sensors, Zoom, Video, Mic & Fill Light
    val deviceProfile: DeviceSensorProfile = DeviceSensorProfile.AUTO,
    val maxElectronicZoom: Float = 10f,
    val videoResolution: VideoResolutionProfile = VideoResolutionProfile.UHD_4K30,
    val videoStabilization: VideoStabilizationMode = VideoStabilizationMode.EIS,
    val videoFovAlignment: VideoFovAlignment = VideoFovAlignment.OPLUS_MATCH,
    val leicaStyle: LeicaStyle = LeicaStyle.VIBRANT,
    val leicaNullSessionGuard: Boolean = true,
    val micInputSource: MicInputSource = MicInputSource.AUTO_AI,
    val aiMicNoiseCancel: Boolean = true,
    val showAudioVuMeter: Boolean = true,
    val fullMetadataExif: Boolean = true,
    val geotagLocation: Boolean = false,
    val motionPhotoEnabled: Boolean = false,
    val motionPhotoStyle: MotionPhotoStyle = MotionPhotoStyle.CLASSIC,
    val screenGlowEnabled: Boolean = false,
    val screenGlowKelvin: Int = 5200,
    val screenGlowBrightness: Float = 0.85f,
    val screenGlowShape: ScreenGlowShape = ScreenGlowShape.RING,

    // Pro Scopes & Guides
    val showGrid: Boolean = true,
    val showSpiritLevel: Boolean = true,
    val showLiveHistogram: Boolean = true,
    val showVectorscope: Boolean = false,
    val focusPeakingEnabled: Boolean = false,
    val zebraStripesEnabled: Boolean = false,

    // Hybrid AI Hub (Local LiteRT / Tiny LLM + Cloud BYO)
    val aiBackendMode: AiBackendMode = AiBackendMode.LOCAL_ONLY,
    val aiAutopilotEnabled: Boolean = false,
    val aiLiveSuggestionsEnabled: Boolean = true,
    val aiSubjectTrackingEnabled: Boolean = true,
    val aiAutoZoomEnabled: Boolean = false,
    val aiAgeEstimatorEnabled: Boolean = false,
    val aiFaceVaultEnabled: Boolean = true,
    val cloudBaseUrl: String = "https://api.openai.com/v1",
    val cloudApiKey: String = "",
    val cloudModelId: String = "gpt-4o-mini",

    // Live Stream Studio & Remote Assist API (Camera-Only)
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
    val mdnsDiscoveryEnabled: Boolean = true,
    val debugLoggingEnabled: Boolean = true
)

/**
 * Unified preferences store synchronized across Starlight Camera UI, HAL, GLES3,
 * StarlightSR, LiteRT AI Hub, and Camera-Only Live Stream Studio.
 * Credits: Starlight.
 */
class StarlightPreferences(context: Context) {
    private val prefs: SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    companion object {
        const val KEY_THEME_STYLE = "pref_starlight_theme_style"
        const val KEY_ACCENT_STYLE = "pref_starlight_accent_style"
        const val KEY_APP_ICON = "pref_starlight_app_icon"
        const val KEY_SHUTTER_STYLE = "pref_starlight_shutter_style"
        const val KEY_GLASS = "pref_starlight_glass_key"
        const val KEY_GLASS_INTENSITY = "pref_starlight_glass_intensity_key"
        const val KEY_COUNTER_GLOW = "pref_starlight_counter_glow_key"
        const val KEY_SPRING_MOTION = "pref_starlight_spring_motion_key"
        const val KEY_STARTUP_INTRO = "pref_starlight_startup_intro"
        const val KEY_HAPTICS = "pref_starlight_pure_haptics"
        const val KEY_SHUTTER_SOUND = "pref_starlight_shutter_sound"
        const val KEY_UI_SOUNDS = "pref_starlight_ui_sounds"
        const val KEY_CUSTOM_SOUND_URI = "pref_starlight_custom_sound_uri"

        const val KEY_OVERLAY = "pref_starlight_overlay_key"
        const val KEY_TELEM_POS = "pref_starlight_telem_pos"
        const val KEY_TELEM_SHAPE = "pref_starlight_telem_shape"
        const val KEY_TELEM_CPU_TEMP = "pref_starlight_telem_cpu_temp"
        const val KEY_TELEM_BAT_TEMP = "pref_starlight_telem_bat_temp"
        const val KEY_TELEM_CPU_PCT = "pref_starlight_telem_cpu_pct"
        const val KEY_TELEM_GPU = "pref_starlight_telem_gpu"
        const val KEY_TELEM_RAM = "pref_starlight_telem_ram"
        const val KEY_TELEM_BAT_PCT = "pref_starlight_telem_bat_pct"
        const val KEY_TELEM_FPS = "pref_starlight_telem_fps"
        const val KEY_THERMAL_PACER = "pref_starlight_thermal_pacer"

        const val KEY_COLOR_LOOK = "pref_starlight_color_look"
        const val KEY_LUT_INTENSITY = "pref_starlight_lut_intensity"
        const val KEY_CUSTOM_LUT_URI = "pref_starlight_custom_lut_uri"
        const val KEY_ART_SHADER = "pref_starlight_art_shader"
        const val KEY_BEAUTY = "pref_starlight_beauty"
        const val KEY_VIGNETTE = "pref_starlight_vignette"
        const val KEY_WATERMARK = "pref_starlight_watermark"
        const val KEY_WATERMARK_TEXT = "pref_starlight_watermark_text"
        const val KEY_WATERMARK_EXIF = "pref_starlight_watermark_exif"

        const val KEY_SMART_NAMING = "pref_starlight_smartname_key"
        const val KEY_AUTO_UPSCALE = "pref_starlight_upscale_key"
        const val KEY_AUTO_VIDEO = "pref_starlight_video_upscale_key"
        const val KEY_FRAME_INTERP = "pref_starlight_frame_interp"
        const val KEY_POTATO = "pref_starlight_potato_key"
        const val KEY_VIDEO_TIER = "pref_starlight_video_tier_key"
        const val KEY_SHOW_BUTTON = "pref_starlight_upscale_button_key"
        const val KEY_PHOTO_QUALITY = "pref_starlight_photo_quality_key"
        const val KEY_SCALE = "pref_starlight_upscale_scale_value_key"
        const val KEY_SHARPEN = "pref_starlight_sharpen_key"
        const val KEY_COLOR_PROFILE = "pref_starlight_color_profile_key"
        const val KEY_DELETE_ORIGINAL = "pref_starlight_delete_original_key"
        const val KEY_HW_ACCEL = "pref_starlight_hw_accel_key"

        const val KEY_DEVICE_PROFILE = "pref_starlight_device_profile_key"
        const val KEY_MAX_ZOOM = "pref_starlight_max_zoom"
        const val KEY_VIDEO_RES = "pref_starlight_video_res"
        const val KEY_STAB = "pref_starlight_stab_key"
        const val KEY_VIDEO_FOV = "pref_starlight_video_fov_key"
        const val KEY_LEICA_STYLE = "pref_starlight_leica_style_key"
        const val KEY_LEICA_GUARD = "pref_starlight_leica_guard_key"
        const val KEY_MIC_SOURCE = "pref_starlight_mic_source"
        const val KEY_AI_MIC = "pref_starlight_ai_mic"
        const val KEY_AUDIO_VU = "pref_starlight_audio_vu"
        const val KEY_FULL_META = "pref_starlight_full_meta"
        const val KEY_GEOTAG = "pref_starlight_geotag"
        const val KEY_MOTION_PHOTO = "pref_starlight_motion_photo"
        const val KEY_MOTION_STYLE = "pref_starlight_motion_style"
        const val KEY_SCREEN_GLOW = "pref_starlight_screen_glow"
        const val KEY_SCREEN_GLOW_K = "pref_starlight_screen_glow_k"
        const val KEY_SCREEN_GLOW_B = "pref_starlight_screen_glow_b"
        const val KEY_SCREEN_GLOW_SHAPE = "pref_starlight_screen_glow_shape"

        const val KEY_GRID = "pref_starlight_grid"
        const val KEY_LEVEL = "pref_starlight_level"
        const val KEY_HISTOGRAM = "pref_starlight_histogram"
        const val KEY_VECTORSCOPE = "pref_starlight_vectorscope"
        const val KEY_PEAKING = "pref_starlight_peaking"
        const val KEY_ZEBRAS = "pref_starlight_zebras"

        const val KEY_AI_BACKEND = "pref_starlight_ai_backend"
        const val KEY_AI_AUTOPILOT = "pref_starlight_ai_autopilot"
        const val KEY_AI_SUGGEST = "pref_starlight_ai_suggest"
        const val KEY_AI_TRACK = "pref_starlight_ai_track"
        const val KEY_AI_AUTOZOOM = "pref_starlight_ai_autozoom"
        const val KEY_AI_AGE = "pref_starlight_ai_age"
        const val KEY_AI_FACE_VAULT = "pref_starlight_ai_face_vault"
        const val KEY_CLOUD_URL = "pref_starlight_cloud_url"
        const val KEY_CLOUD_KEY = "pref_starlight_cloud_key"
        const val KEY_CLOUD_MODEL = "pref_starlight_cloud_model"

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
        const val KEY_MDNS = "pref_starlight_mdns"
        const val KEY_DEBUG_LOGS = "pref_starlight_debug_logs"
    }

    fun load(): StarlightSettings {
        val potato = prefs.getBoolean(KEY_POTATO, false)
        val rawAutoVideo = readBoolOrString(KEY_AUTO_VIDEO, false)
        val rawScale = readIntOrString(KEY_SCALE, 2).coerceIn(2, 4)
        return StarlightSettings(
            themeStyle = CameraThemeStyle.fromKey(prefs.getString(KEY_THEME_STYLE, "liquid_glass")),
            accentStyle = AccentStyle.fromKey(prefs.getString(KEY_ACCENT_STYLE, "leica_red")),
            appIcon = AppIconOption.fromKey(prefs.getString(KEY_APP_ICON, "leica")),
            shutterStyle = ShutterStyle.fromKey(prefs.getString(KEY_SHUTTER_STYLE, "classic")),
            glassUi = prefs.getBoolean(KEY_GLASS, true),
            glassIntensity = prefs.getFloat(KEY_GLASS_INTENSITY, 0.88f).coerceIn(0.35f, 1.25f),
            luminousCounterGlow = prefs.getBoolean(KEY_COUNTER_GLOW, true),
            fluidSpringMotion = prefs.getBoolean(KEY_SPRING_MOTION, true),
            startupIntroEnabled = prefs.getBoolean(KEY_STARTUP_INTRO, true),
            pureHapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            shutterSoundPack = ShutterSoundPack.fromKey(prefs.getString(KEY_SHUTTER_SOUND, "old")),
            uiSoundsEnabled = prefs.getBoolean(KEY_UI_SOUNDS, true),
            customSoundUri = prefs.getString(KEY_CUSTOM_SOUND_URI, "").orEmpty(),

            cpuGpuOverlay = prefs.getBoolean(KEY_OVERLAY, true),
            telemetryPosition = TelemetryPosition.fromKey(prefs.getString(KEY_TELEM_POS, "top")),
            telemetryShape = TelemetryShape.fromKey(prefs.getString(KEY_TELEM_SHAPE, "capsule")),
            telemetryShowAvgCpuTemp = prefs.getBoolean(KEY_TELEM_CPU_TEMP, true),
            telemetryShowBatteryTemp = prefs.getBoolean(KEY_TELEM_BAT_TEMP, true),
            telemetryShowCpuPct = prefs.getBoolean(KEY_TELEM_CPU_PCT, true),
            telemetryShowGpuStats = prefs.getBoolean(KEY_TELEM_GPU, true),
            telemetryShowRam = prefs.getBoolean(KEY_TELEM_RAM, true),
            telemetryShowBatteryPct = prefs.getBoolean(KEY_TELEM_BAT_PCT, true),
            telemetryShowFps = prefs.getBoolean(KEY_TELEM_FPS, true),
            thermalPacerEnabled = prefs.getBoolean(KEY_THERMAL_PACER, true),

            colorLook = ColorScienceLook.fromKey(prefs.getString(KEY_COLOR_LOOK, "leica_lv")),
            lutIntensity = prefs.getFloat(KEY_LUT_INTENSITY, 0.85f).coerceIn(0f, 1f),
            customLutUri = prefs.getString(KEY_CUSTOM_LUT_URI, "").orEmpty(),
            artisticShader = ArtisticShaderEffect.fromKey(prefs.getString(KEY_ART_SHADER, "none")),
            beautyStrength = prefs.getFloat(KEY_BEAUTY, 0f).coerceIn(0f, 1f),
            vignetteStrength = prefs.getFloat(KEY_VIGNETTE, 0.12f).coerceIn(0f, 1f),
            watermarkTemplate = WatermarkTemplate.fromKey(prefs.getString(KEY_WATERMARK, "leica_classic")),
            customWatermarkText = prefs.getString(KEY_WATERMARK_TEXT, "STARLIGHT OPTICS").orEmpty(),
            watermarkShowExif = prefs.getBoolean(KEY_WATERMARK_EXIF, true),

            smartAutoNaming = prefs.getBoolean(KEY_SMART_NAMING, true),
            autoUpscalePhoto = prefs.getBoolean(KEY_AUTO_UPSCALE, false),
            autoUpscaleVideo = if (potato) false else rawAutoVideo,
            gpuFrameInterpolation = if (potato) false else prefs.getBoolean(KEY_FRAME_INTERP, false),
            potatoMode = potato,
            videoTier = VideoUpscaleTier.fromKey(prefs.getString(KEY_VIDEO_TIER, "auto")),
            showUpscaleButton = prefs.getBoolean(KEY_SHOW_BUTTON, true),
            photoQuality = PhotoQualityPreset.fromKey(prefs.getString(KEY_PHOTO_QUALITY, "default")),
            upscaleScale = if (potato) 2 else rawScale,
            sharpenStrength = prefs.getFloat(KEY_SHARPEN, 0.45f).coerceIn(0.10f, 1.00f),
            starlightColorProfile = prefs.getBoolean(KEY_COLOR_PROFILE, true),
            deleteOriginalAfterUpscale = prefs.getBoolean(KEY_DELETE_ORIGINAL, false),
            hardwareAcceleration = prefs.getBoolean(KEY_HW_ACCEL, true),

            deviceProfile = DeviceSensorProfile.fromKey(prefs.getString(KEY_DEVICE_PROFILE, "auto")),
            maxElectronicZoom = prefs.getFloat(KEY_MAX_ZOOM, 10f).coerceIn(10f, 30f),
            videoResolution = VideoResolutionProfile.fromKey(prefs.getString(KEY_VIDEO_RES, "4k30")),
            videoStabilization = VideoStabilizationMode.fromKey(prefs.getString(KEY_STAB, "1")),
            videoFovAlignment = VideoFovAlignment.fromKey(prefs.getString(KEY_VIDEO_FOV, "oplus")),
            leicaStyle = LeicaStyle.fromKey(prefs.getString(KEY_LEICA_STYLE, "vibrant")),
            leicaNullSessionGuard = prefs.getBoolean(KEY_LEICA_GUARD, true),
            micInputSource = MicInputSource.fromKey(prefs.getString(KEY_MIC_SOURCE, "auto_ai")),
            aiMicNoiseCancel = prefs.getBoolean(KEY_AI_MIC, true),
            showAudioVuMeter = prefs.getBoolean(KEY_AUDIO_VU, true),
            fullMetadataExif = prefs.getBoolean(KEY_FULL_META, true),
            geotagLocation = prefs.getBoolean(KEY_GEOTAG, false),
            motionPhotoEnabled = prefs.getBoolean(KEY_MOTION_PHOTO, false),
            motionPhotoStyle = MotionPhotoStyle.fromKey(prefs.getString(KEY_MOTION_STYLE, "classic")),
            screenGlowEnabled = prefs.getBoolean(KEY_SCREEN_GLOW, false),
            screenGlowKelvin = prefs.getInt(KEY_SCREEN_GLOW_K, 5200).coerceIn(2700, 7500),
            screenGlowBrightness = prefs.getFloat(KEY_SCREEN_GLOW_B, 0.85f).coerceIn(0.2f, 1f),
            screenGlowShape = ScreenGlowShape.fromKey(prefs.getString(KEY_SCREEN_GLOW_SHAPE, "ring")),

            showGrid = prefs.getBoolean(KEY_GRID, true),
            showSpiritLevel = prefs.getBoolean(KEY_LEVEL, true),
            showLiveHistogram = prefs.getBoolean(KEY_HISTOGRAM, true),
            showVectorscope = prefs.getBoolean(KEY_VECTORSCOPE, false),
            focusPeakingEnabled = prefs.getBoolean(KEY_PEAKING, false),
            zebraStripesEnabled = prefs.getBoolean(KEY_ZEBRAS, false),

            aiBackendMode = AiBackendMode.fromKey(prefs.getString(KEY_AI_BACKEND, "local")),
            aiAutopilotEnabled = prefs.getBoolean(KEY_AI_AUTOPILOT, false),
            aiLiveSuggestionsEnabled = prefs.getBoolean(KEY_AI_SUGGEST, true),
            aiSubjectTrackingEnabled = prefs.getBoolean(KEY_AI_TRACK, true),
            aiAutoZoomEnabled = prefs.getBoolean(KEY_AI_AUTOZOOM, false),
            aiAgeEstimatorEnabled = prefs.getBoolean(KEY_AI_AGE, false),
            aiFaceVaultEnabled = prefs.getBoolean(KEY_AI_FACE_VAULT, true),
            cloudBaseUrl = prefs.getString(KEY_CLOUD_URL, "https://api.openai.com/v1").orEmpty(),
            cloudApiKey = prefs.getString(KEY_CLOUD_KEY, "").orEmpty(),
            cloudModelId = prefs.getString(KEY_CLOUD_MODEL, "gpt-4o-mini").orEmpty(),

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
            mdnsDiscoveryEnabled = prefs.getBoolean(KEY_MDNS, true),
            debugLoggingEnabled = prefs.getBoolean(KEY_DEBUG_LOGS, true)
        )
    }

    fun save(settings: StarlightSettings) {
        val effectiveScale = if (settings.potatoMode) 2 else settings.upscaleScale.coerceIn(2, 4)
        val effectiveAutoVideo = if (settings.potatoMode) false else settings.autoUpscaleVideo
        prefs.edit()
            .putString(KEY_THEME_STYLE, settings.themeStyle.key)
            .putString(KEY_ACCENT_STYLE, settings.accentStyle.key)
            .putString(KEY_APP_ICON, settings.appIcon.key)
            .putString(KEY_SHUTTER_STYLE, settings.shutterStyle.key)
            .putBoolean(KEY_GLASS, settings.glassUi)
            .putFloat(KEY_GLASS_INTENSITY, settings.glassIntensity.coerceIn(0.35f, 1.25f))
            .putBoolean(KEY_COUNTER_GLOW, settings.luminousCounterGlow)
            .putBoolean(KEY_SPRING_MOTION, settings.fluidSpringMotion)
            .putBoolean(KEY_STARTUP_INTRO, settings.startupIntroEnabled)
            .putBoolean(KEY_HAPTICS, settings.pureHapticsEnabled)
            .putString(KEY_SHUTTER_SOUND, settings.shutterSoundPack.key)
            .putBoolean(KEY_UI_SOUNDS, settings.uiSoundsEnabled)
            .putString(KEY_CUSTOM_SOUND_URI, settings.customSoundUri)

            .putBoolean(KEY_OVERLAY, settings.cpuGpuOverlay)
            .putString(KEY_TELEM_POS, settings.telemetryPosition.key)
            .putString(KEY_TELEM_SHAPE, settings.telemetryShape.key)
            .putBoolean(KEY_TELEM_CPU_TEMP, settings.telemetryShowAvgCpuTemp)
            .putBoolean(KEY_TELEM_BAT_TEMP, settings.telemetryShowBatteryTemp)
            .putBoolean(KEY_TELEM_CPU_PCT, settings.telemetryShowCpuPct)
            .putBoolean(KEY_TELEM_GPU, settings.telemetryShowGpuStats)
            .putBoolean(KEY_TELEM_RAM, settings.telemetryShowRam)
            .putBoolean(KEY_TELEM_BAT_PCT, settings.telemetryShowBatteryPct)
            .putBoolean(KEY_TELEM_FPS, settings.telemetryShowFps)
            .putBoolean(KEY_THERMAL_PACER, settings.thermalPacerEnabled)

            .putString(KEY_COLOR_LOOK, settings.colorLook.key)
            .putFloat(KEY_LUT_INTENSITY, settings.lutIntensity.coerceIn(0f, 1f))
            .putString(KEY_CUSTOM_LUT_URI, settings.customLutUri)
            .putString(KEY_ART_SHADER, settings.artisticShader.key)
            .putFloat(KEY_BEAUTY, settings.beautyStrength.coerceIn(0f, 1f))
            .putFloat(KEY_VIGNETTE, settings.vignetteStrength.coerceIn(0f, 1f))
            .putString(KEY_WATERMARK, settings.watermarkTemplate.key)
            .putString(KEY_WATERMARK_TEXT, settings.customWatermarkText)
            .putBoolean(KEY_WATERMARK_EXIF, settings.watermarkShowExif)

            .putBoolean(KEY_SMART_NAMING, settings.smartAutoNaming)
            .putBoolean(KEY_AUTO_UPSCALE, settings.autoUpscalePhoto)
            .putString(KEY_AUTO_VIDEO, if (effectiveAutoVideo) "1" else "0")
            .putBoolean(KEY_FRAME_INTERP, if (settings.potatoMode) false else settings.gpuFrameInterpolation)
            .putBoolean(KEY_POTATO, settings.potatoMode)
            .putString(KEY_VIDEO_TIER, settings.videoTier.key)
            .putBoolean(KEY_SHOW_BUTTON, settings.showUpscaleButton)
            .putString(KEY_PHOTO_QUALITY, settings.photoQuality.key)
            .putString(KEY_SCALE, effectiveScale.toString())
            .putFloat(KEY_SHARPEN, settings.sharpenStrength.coerceIn(0.10f, 1.00f))
            .putBoolean(KEY_COLOR_PROFILE, settings.starlightColorProfile)
            .putBoolean(KEY_DELETE_ORIGINAL, settings.deleteOriginalAfterUpscale)
            .putBoolean(KEY_HW_ACCEL, settings.hardwareAcceleration)

            .putString(KEY_DEVICE_PROFILE, settings.deviceProfile.key)
            .putFloat(KEY_MAX_ZOOM, settings.maxElectronicZoom.coerceIn(10f, 30f))
            .putString(KEY_VIDEO_RES, settings.videoResolution.key)
            .putString(KEY_STAB, settings.videoStabilization.key)
            .putString(KEY_VIDEO_FOV, settings.videoFovAlignment.key)
            .putString(KEY_LEICA_STYLE, settings.leicaStyle.key)
            .putBoolean(KEY_LEICA_GUARD, settings.leicaNullSessionGuard)
            .putString(KEY_MIC_SOURCE, settings.micInputSource.key)
            .putBoolean(KEY_AI_MIC, settings.aiMicNoiseCancel)
            .putBoolean(KEY_AUDIO_VU, settings.showAudioVuMeter)
            .putBoolean(KEY_FULL_META, settings.fullMetadataExif)
            .putBoolean(KEY_GEOTAG, settings.geotagLocation)
            .putBoolean(KEY_MOTION_PHOTO, settings.motionPhotoEnabled)
            .putString(KEY_MOTION_STYLE, settings.motionPhotoStyle.key)
            .putBoolean(KEY_SCREEN_GLOW, settings.screenGlowEnabled)
            .putInt(KEY_SCREEN_GLOW_K, settings.screenGlowKelvin.coerceIn(2700, 7500))
            .putFloat(KEY_SCREEN_GLOW_B, settings.screenGlowBrightness.coerceIn(0.2f, 1f))
            .putString(KEY_SCREEN_GLOW_SHAPE, settings.screenGlowShape.key)

            .putBoolean(KEY_GRID, settings.showGrid)
            .putBoolean(KEY_LEVEL, settings.showSpiritLevel)
            .putBoolean(KEY_HISTOGRAM, settings.showLiveHistogram)
            .putBoolean(KEY_VECTORSCOPE, settings.showVectorscope)
            .putBoolean(KEY_PEAKING, settings.focusPeakingEnabled)
            .putBoolean(KEY_ZEBRAS, settings.zebraStripesEnabled)

            .putString(KEY_AI_BACKEND, settings.aiBackendMode.key)
            .putBoolean(KEY_AI_AUTOPILOT, settings.aiAutopilotEnabled)
            .putBoolean(KEY_AI_SUGGEST, settings.aiLiveSuggestionsEnabled)
            .putBoolean(KEY_AI_TRACK, settings.aiSubjectTrackingEnabled)
            .putBoolean(KEY_AI_AUTOZOOM, settings.aiAutoZoomEnabled)
            .putBoolean(KEY_AI_AGE, settings.aiAgeEstimatorEnabled)
            .putBoolean(KEY_AI_FACE_VAULT, settings.aiFaceVaultEnabled)
            .putString(KEY_CLOUD_URL, settings.cloudBaseUrl)
            .putString(KEY_CLOUD_KEY, settings.cloudApiKey)
            .putString(KEY_CLOUD_MODEL, settings.cloudModelId)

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
            .putBoolean(KEY_MDNS, settings.mdnsDiscoveryEnabled)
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
