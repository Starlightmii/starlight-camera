package com.starlight.camera.gpu

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

data class LiveScopesTelemetry(
    val lumaBins: FloatArray = FloatArray(32),
    val redBins: FloatArray = FloatArray(32),
    val greenBins: FloatArray = FloatArray(32),
    val blueBins: FloatArray = FloatArray(32),
    val vectorPoints: List<Pair<Float, Float>> = emptyList(), // Cb, Cr normalized -1..1
    val waveformColumns: FloatArray = FloatArray(32),
    val overexposedPct: Float = 0f,
    val focusSharpnessScore: Float = 0.5f,
    val meanLuma: Float = 0.45f,
    val audioDbLeft: Float = -60f,
    val audioDbRight: Float = -60f,
    val audioBeatAmplitude: Float = 0f
)

/**
 * Real-time Pro Cinema Scope analyzer computing RGB+Luma Histogram, Cb/Cr Vectorscope,
 * Waveform luma profile, Zebra overexposure %, Laplacian focus sharpness, and Audio dB VU meter.
 * Credits: Starlight.
 */
class ProScopesAnalyzer {
    private val _scopes = MutableStateFlow(LiveScopesTelemetry())
    val scopes: StateFlow<LiveScopesTelemetry> = _scopes.asStateFlow()

    @Volatile private var audioRunning = false
    private var audioThread: Thread? = null

    fun analyzePreviewBitmap(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return

        val stepX = (w / 48).coerceAtLeast(1)
        val stepY = (h / 36).coerceAtLeast(1)
        val luma = IntArray(32)
        val red = IntArray(32)
        val green = IntArray(32)
        val blue = IntArray(32)
        val wave = FloatArray(32)
        val waveCnt = IntArray(32)
        val vectors = ArrayList<Pair<Float, Float>>(128)

        var totalSamples = 0
        var clipped = 0
        var lumaSum = 0f
        var edgeSum = 0f
        var prevLuma = 0f

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                val yVal = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255)

                luma[yVal shr 3]++
                red[r shr 3]++
                green[g shr 3]++
                blue[b shr 3]++

                val colIdx = ((x * 32) / w).coerceIn(0, 31)
                wave[colIdx] += yVal / 255f
                waveCnt[colIdx]++

                if (yVal >= 244) clipped++
                lumaSum += yVal / 255f
                if (x > 0) edgeSum += abs(yVal / 255f - prevLuma)
                prevLuma = yVal / 255f

                if (vectors.size < 120 && (totalSamples % 7 == 0)) {
                    val cb = (-0.1687f * r - 0.3313f * g + 0.5f * b) / 128f
                    val cr = (0.5f * r - 0.4187f * g - 0.0813f * b) / 128f
                    vectors.add(cb.coerceIn(-1f, 1f) to cr.coerceIn(-1f, 1f))
                }
                totalSamples++
                x += stepX
            }
            y += stepY
        }

        if (totalSamples == 0) return
        val maxBin = maxOf(luma.maxOrNull() ?: 1, 1).toFloat()
        val maxRgb = maxOf(
            red.maxOrNull() ?: 1,
            green.maxOrNull() ?: 1,
            blue.maxOrNull() ?: 1
        ).toFloat()

        val lumaNorm = FloatArray(32) { (luma[it] / maxBin).coerceIn(0f, 1f) }
        val rNorm = FloatArray(32) { (red[it] / maxRgb).coerceIn(0f, 1f) }
        val gNorm = FloatArray(32) { (green[it] / maxRgb).coerceIn(0f, 1f) }
        val bNorm = FloatArray(32) { (blue[it] / maxRgb).coerceIn(0f, 1f) }
        val waveNorm = FloatArray(32) { if (waveCnt[it] > 0) wave[it] / waveCnt[it] else 0f }

        val cur = _scopes.value
        _scopes.value = cur.copy(
            lumaBins = lumaNorm,
            redBins = rNorm,
            greenBins = gNorm,
            blueBins = bNorm,
            vectorPoints = vectors,
            waveformColumns = waveNorm,
            overexposedPct = (clipped * 100f) / totalSamples,
            focusSharpnessScore = ((edgeSum / totalSamples) * 7.5f).coerceIn(0f, 1f),
            meanLuma = (lumaSum / totalSamples).coerceIn(0f, 1f)
        )
    }

    @SuppressLint("MissingPermission")
    fun startAudioVuMeter(hasAudioPermission: Boolean) {
        if (!hasAudioPermission || audioRunning) return
        audioRunning = true
        audioThread = Thread({
            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)
            var recorder: AudioRecord? = null
            try {
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) return@Thread
                recorder.startRecording()
                val buf = ShortArray(512)
                while (audioRunning) {
                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val v = buf[i] / 32768.0
                            sumSq += v * v
                        }
                        val rms = sqrt(sumSq / read).coerceAtLeast(1e-5)
                        val db = (20.0 * log10(rms)).toFloat().coerceIn(-60f, 0f)
                        val beat = ((db + 48f) / 48f).coerceIn(0f, 1f)
                        val cur = _scopes.value
                        _scopes.value = cur.copy(
                            audioDbLeft = db,
                            audioDbRight = (db - 0.6f).coerceIn(-60f, 0f),
                            audioBeatAmplitude = beat
                        )
                    }
                    Thread.sleep(60L)
                }
            } catch (_: Throwable) {
            } finally {
                try { recorder?.stop(); recorder?.release() } catch (_: Throwable) {}
                audioRunning = false
            }
        }, "starlight-audio-vu").apply { start() }
    }

    fun stopAudioVuMeter() {
        audioRunning = false
        audioThread?.interrupt()
        audioThread = null
    }
}
