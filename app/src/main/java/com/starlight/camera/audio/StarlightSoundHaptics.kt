package com.starlight.camera.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import com.starlight.camera.data.ShutterSoundPack
import java.util.Locale

enum class HapticCue {
    SHUTTER_CAPTURE,
    LENS_TICK,
    WHEEL_NOTCH,
    AI_LOCK,
    INTRO_APERTURE,
    ERROR_THUD
}

/**
 * Pure haptic feedback, verified multi-pack shutter sounds, custom user audio importer,
 * and Starlight Anime Voice shutter/assistant cues.
 * Credits: Starlight.
 */
class StarlightSoundHaptics(context: Context) {
    private val appContext = context.applicationContext
    private val soundPool: SoundPool
    private val loadedSounds = mutableMapOf<String, Int>()
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val animeShutterLines = listOf(
        "Starlight focus locked! Capturing now!",
        "Perfect lighting! Click!",
        "Moment frozen in starlight!",
        "Aperture clear! Masterpiece saved!",
        "Ready, aim, sparkle!"
    )
    private var animeIdx = 0

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(attrs)
            .build()

        preloadAsset("default_shutter", "sounds/default/camera_click_v9.ogg")
        preloadAsset("modern_shutter", "sounds/modern/camera_click_v9.ogg")
        preloadAsset("art_shutter", "sounds/art/camera_click_v9.ogg")
        preloadAsset("old_shutter", "sounds/old/camera_click_v9.ogg")
        preloadAsset("ui_tick", "sounds/old/camera_focus_v9.ogg")
        preloadAsset("video_start", "sounds/old/video_record_start_v9.ogg")
        preloadAsset("video_stop", "sounds/old/video_record_end_v9.ogg")
        preloadAsset("scan_ok", "sounds/scanner_success.ogg")

        try {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale.US
                    ttsReady = true
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun preloadAsset(key: String, assetPath: String) {
        try {
            appContext.assets.openFd(assetPath).use { afd ->
                loadedSounds[key] = soundPool.load(afd, 1)
            }
        } catch (_: Throwable) {
            // Try fallback sound file inside the pack directory if filename differs
            val dir = assetPath.substringBeforeLast('/')
            try {
                val first = appContext.assets.list(dir)
                    ?.firstOrNull { it.endsWith(".ogg") || it.endsWith(".mp3") }
                if (first != null) {
                    appContext.assets.openFd("$dir/$first").use { afd ->
                        loadedSounds[key] = soundPool.load(afd, 1)
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun playHaptic(cue: HapticCue, enabled: Boolean) {
        if (!enabled || vibrator == null || !vibrator.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val effect = when (cue) {
                    HapticCue.SHUTTER_CAPTURE -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.9f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.45f, 24)
                        .compose()
                    HapticCue.LENS_TICK -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.7f)
                        .compose()
                    HapticCue.WHEEL_NOTCH -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.4f)
                        .compose()
                    HapticCue.AI_LOCK -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.65f, 55)
                        .compose()
                    HapticCue.INTRO_APERTURE -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.65f)
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f, 110)
                        .compose()
                    HapticCue.ERROR_THUD -> VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.85f)
                        .compose()
                }
                vibrator.vibrate(effect)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ms = when (cue) {
                    HapticCue.SHUTTER_CAPTURE -> 28L
                    HapticCue.INTRO_APERTURE -> 45L
                    HapticCue.AI_LOCK -> 20L
                    HapticCue.LENS_TICK -> 12L
                    HapticCue.WHEEL_NOTCH -> 7L
                    HapticCue.ERROR_THUD -> 40L
                }
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Throwable) {
        }
    }

    fun playShutter(pack: ShutterSoundPack, customUri: String, hapticsEnabled: Boolean) {
        playHaptic(HapticCue.SHUTTER_CAPTURE, hapticsEnabled)
        when (pack) {
            ShutterSoundPack.SILENT -> Unit
            ShutterSoundPack.DEFAULT -> playLoaded("default_shutter")
            ShutterSoundPack.MODERN -> playLoaded("modern_shutter")
            ShutterSoundPack.ART -> playLoaded("art_shutter")
            ShutterSoundPack.OLD -> playLoaded("old_shutter")
            ShutterSoundPack.ANIME_STARLIGHT -> {
                playLoaded("art_shutter", 0.55f)
                val line = animeShutterLines[animeIdx % animeShutterLines.size]
                animeIdx++
                speakAnimeCue(line)
            }
            ShutterSoundPack.CUSTOM -> {
                if (customUri.isNotBlank()) {
                    playCustomUri(customUri)
                } else {
                    playLoaded("old_shutter")
                }
            }
        }
    }

    fun playUiTick(enabled: Boolean, hapticsEnabled: Boolean) {
        playHaptic(HapticCue.LENS_TICK, hapticsEnabled)
        if (enabled) playLoaded("ui_tick", 0.45f)
    }

    fun playVideoToggle(starting: Boolean, enabled: Boolean, hapticsEnabled: Boolean) {
        playHaptic(HapticCue.SHUTTER_CAPTURE, hapticsEnabled)
        if (enabled) playLoaded(if (starting) "video_start" else "video_stop", 0.8f)
    }

    fun playIntroChime(enabled: Boolean, hapticsEnabled: Boolean) {
        playHaptic(HapticCue.INTRO_APERTURE, hapticsEnabled)
        if (enabled) playLoaded("scan_ok", 0.7f)
    }

    fun speakAnimeCue(text: String) {
        if (!ttsReady) return
        try {
            tts?.setPitch(1.38f)
            tts?.setSpeechRate(1.12f)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "starlight_anime")
        } catch (_: Throwable) {
        }
    }

    fun speakAssistant(text: String) {
        if (!ttsReady) return
        try {
            tts?.setPitch(1.05f)
            tts?.setSpeechRate(1.04f)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "starlight_ai")
        } catch (_: Throwable) {
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
    }

    private fun playLoaded(key: String, volume: Float = 0.9f) {
        val id = loadedSounds[key] ?: return
        try {
            soundPool.play(id, volume, volume, 1, 0, 1.0f)
        } catch (_: Throwable) {
        }
    }

    private fun playCustomUri(uriStr: String) {
        try {
            val mp = MediaPlayer()
            mp.setDataSource(appContext, Uri.parse(uriStr))
            mp.setOnCompletionListener { it.release() }
            mp.setOnErrorListener { player, _, _ ->
                player.release()
                true
            }
            mp.prepare()
            mp.start()
        } catch (_: Throwable) {
            playLoaded("old_shutter")
        }
    }

    fun release() {
        try {
            soundPool.release()
            tts?.stop()
            tts?.shutdown()
        } catch (_: Throwable) {
        }
    }
}
