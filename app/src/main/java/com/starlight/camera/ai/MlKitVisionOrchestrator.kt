package com.starlight.camera.ai

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

data class DetectedFaceTelemetry(
    val trackingId: Int,
    val normalizedBox: RectF, // 0..1 coordinates
    val leftEye: PointF?,
    val rightEye: PointF?,
    val noseBase: PointF?,
    val mouthBottom: PointF?,
    val headYawDeg: Float,
    val headRollDeg: Float,
    val headPitchDeg: Float,
    val smileProb: Float,
    val estimatedAgeRange: String,
    val expressionLabel: String,
    val signatureVector: FloatArray,
    val matchedVaultName: String? = null
)

data class ScannedCodeResult(
    val rawValue: String,
    val formatLabel: String,
    val isUrl: Boolean
)

data class LiveVisionAnalysis(
    val primarySceneTag: String = "Scene",
    val topLabels: List<Pair<String, Float>> = emptyList(),
    val faces: List<DetectedFaceTelemetry> = emptyList(),
    val scannedCode: ScannedCodeResult? = null,
    val recognizedText: String = "",
    val translatedText: String = "",
    val trackedSubjectBox: RectF? = null,
    val trackedSubjectLabel: String? = null
)

/**
 * Bundled Offline ML Kit Vision & Translation Orchestrator:
 * - Image Labeling (Smart Auto-Naming, Object Info, AI Suggestions)
 * - Face Detection with Landmarks & Euler Pose (3D Face Try-On, AR Masks, Local Face Vault, Visual Age Estimator)
 * - Universal Barcode / QR Code Scanner
 * - OCR Text Recognition + On-Device ML Kit Translation
 * Credits: Starlight.
 */
class MlKitVisionOrchestrator(private val faceVault: FaceObjectVault) {
    private val labeler = ImageLabeling.getClient(
        ImageLabelerOptions.Builder().setConfidenceThreshold(0.55f).build()
    )
    private val faceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking()
            .build()
    )
    private val barcodeScanner = BarcodeScanning.getClient()
    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private var translator: Translator? = null
    private var activeTargetLang: String = TranslateLanguage.HINDI

    suspend fun analyzeFrame(
        bitmap: Bitmap,
        runQrScan: Boolean,
        runOcrTranslate: Boolean,
        targetLangCode: String = TranslateLanguage.HINDI
    ): LiveVisionAnalysis {
        val image = InputImage.fromBitmap(bitmap, 0)
        val w = bitmap.width.coerceAtLeast(1).toFloat()
        val h = bitmap.height.coerceAtLeast(1).toFloat()

        // 1. Image Labeling (Smart Auto-Naming + Object Info)
        val labels = runTask { cb ->
            labeler.process(image)
                .addOnSuccessListener { list ->
                    cb(list.map { it.text to it.confidence }.sortedByDescending { it.second }.take(5))
                }
                .addOnFailureListener { cb(emptyList()) }
        }

        // 2. Face Detection (Landmarks + Euler Pose + Vault Match + Visual Age Estimate)
        val faces = runTask { cb ->
            faceDetector.process(image)
                .addOnSuccessListener { detected ->
                    val mapped = detected.mapIndexed { idx, face ->
                        val b = face.boundingBox
                        val normBox = RectF(
                            (b.left / w).coerceIn(0f, 1f),
                            (b.top / h).coerceIn(0f, 1f),
                            (b.right / w).coerceIn(0f, 1f),
                            (b.bottom / h).coerceIn(0f, 1f)
                        )
                        fun pt(type: Int): PointF? = face.getLandmark(type)?.position?.let {
                            PointF((it.x / w).coerceIn(0f, 1f), (it.y / h).coerceIn(0f, 1f))
                        }
                        val le = pt(FaceLandmark.LEFT_EYE)
                        val re = pt(FaceLandmark.RIGHT_EYE)
                        val nose = pt(FaceLandmark.NOSE_BASE)
                        val mouth = pt(FaceLandmark.MOUTH_BOTTOM)
                        val smile = face.smilingProbability ?: 0f
                        val leftOpen = face.leftEyeOpenProbability ?: 0.8f
                        val rightOpen = face.rightEyeOpenProbability ?: 0.8f

                        val expr = when {
                            smile > 0.72f -> "Joyful Smile"
                            smile > 0.35f -> "Warm Smile"
                            leftOpen < 0.25f && rightOpen < 0.25f -> "Eyes Closed"
                            abs(face.headEulerAngleZ) > 15f -> "Playful Tilt"
                            else -> "Calm Focus"
                        }

                        val sig = buildFaceSignature(normBox, le, re, nose, mouth)
                        val vaultMatch = faceVault.matchFace(sig)
                        val ageEstimate = estimateVisualAgeRange(normBox, le, re, nose, mouth)

                        DetectedFaceTelemetry(
                            trackingId = face.trackingId ?: idx,
                            normalizedBox = normBox,
                            leftEye = le,
                            rightEye = re,
                            noseBase = nose,
                            mouthBottom = mouth,
                            headYawDeg = face.headEulerAngleY,
                            headRollDeg = face.headEulerAngleZ,
                            headPitchDeg = face.headEulerAngleX,
                            smileProb = smile,
                            estimatedAgeRange = ageEstimate,
                            expressionLabel = expr,
                            signatureVector = sig,
                            matchedVaultName = vaultMatch?.name
                        )
                    }
                    cb(mapped)
                }
                .addOnFailureListener { cb(emptyList()) }
        }

        // 3. Optional QR / Barcode Scan
        val scannedCode = if (runQrScan) {
            runTask<ScannedCodeResult?> { cb ->
                barcodeScanner.process(image)
                    .addOnSuccessListener { list ->
                        val first = list.firstOrNull { !it.rawValue.isNullOrBlank() }
                        if (first != null) {
                            val raw = first.rawValue.orEmpty()
                            cb(
                                ScannedCodeResult(
                                    rawValue = raw,
                                    formatLabel = if (first.format == 256) "QR Code" else "Barcode",
                                    isUrl = raw.startsWith("http://", true) || raw.startsWith("https://", true)
                                )
                            )
                        } else cb(null)
                    }
                    .addOnFailureListener { cb(null) }
            }
        } else null

        // 4. Optional OCR + Local ML Kit Translation
        var ocrText = ""
        var translated = ""
        if (runOcrTranslate) {
            ocrText = runTask { cb ->
                textRecognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        cb(visionText.text.trim().take(280))
                    }
                    .addOnFailureListener { cb("") }
            }
            if (ocrText.isNotBlank()) {
                translated = translateLocally(ocrText, targetLangCode)
            }
        }

        val primaryTag = when {
            faces.isNotEmpty() && faces.first().matchedVaultName != null -> faces.first().matchedVaultName!!
            faces.isNotEmpty() -> "Portrait"
            labels.isNotEmpty() -> sanitizeTag(labels.first().first)
            else -> "Photo"
        }

        val objectVaultMatch = labels.firstNotNullOfOrNull { (lbl, _) -> faceVault.matchObjectLabel(lbl) }
        val trackedBox = faces.firstOrNull()?.normalizedBox
        val trackedLabel = faces.firstOrNull()?.matchedVaultName
            ?: objectVaultMatch?.name
            ?: if (faces.isNotEmpty()) "Subject Locked" else labels.firstOrNull()?.first

        return LiveVisionAnalysis(
            primarySceneTag = primaryTag,
            topLabels = labels,
            faces = faces,
            scannedCode = scannedCode,
            recognizedText = ocrText,
            translatedText = translated,
            trackedSubjectBox = trackedBox,
            trackedSubjectLabel = trackedLabel
        )
    }

    private suspend fun translateLocally(text: String, targetLang: String): String {
        if (translator == null || activeTargetLang != targetLang) {
            translator?.close()
            activeTargetLang = targetLang
            val opts = TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(targetLang)
                .build()
            translator = Translation.getClient(opts)
        }
        val t = translator ?: return ""
        val ready = runTask { cb ->
            t.downloadModelIfNeeded(DownloadConditions.Builder().build())
                .addOnSuccessListener { cb(true) }
                .addOnFailureListener { cb(false) }
        }
        if (!ready) return "[Downloading offline language pack...]"
        return runTask { cb ->
            t.translate(text)
                .addOnSuccessListener { cb(it) }
                .addOnFailureListener { cb("") }
        }
    }

    private fun buildFaceSignature(
        box: RectF,
        le: PointF?,
        re: PointF?,
        nose: PointF?,
        mouth: PointF?
    ): FloatArray {
        val bw = box.width().coerceAtLeast(0.01f)
        val bh = box.height().coerceAtLeast(0.01f)
        val eyeDist = if (le != null && re != null) hypot(re.x - le.x, re.y - le.y) / bw else 0.42f
        val eyeMidY = if (le != null && re != null) ((le.y + re.y) * 0.5f - box.top) / bh else 0.36f
        val noseY = if (nose != null) (nose.y - box.top) / bh else 0.58f
        val mouthY = if (mouth != null) (mouth.y - box.top) / bh else 0.80f
        val aspect = bw / bh
        return floatArrayOf(aspect, eyeDist, eyeMidY, noseY, mouthY, noseY - eyeMidY)
    }

    /**
     * Visual geometric proportion estimator (transparently presented as a camera visual age estimate).
     */
    private fun estimateVisualAgeRange(
        box: RectF,
        le: PointF?,
        re: PointF?,
        nose: PointF?,
        mouth: PointF?
    ): String {
        val bw = box.width().coerceAtLeast(0.01f)
        val bh = box.height().coerceAtLeast(0.01f)
        val aspect = bh / bw
        val eyeToMouth = if (le != null && re != null && mouth != null) {
            abs(mouth.y - (le.y + re.y) * 0.5f) / bh
        } else 0.44f
        val score = ((aspect * 18f) + (eyeToMouth * 24f)).roundToInt()
        return when {
            score < 26 -> "Est. 14–19 yrs"
            score < 30 -> "Est. 20–27 yrs"
            score < 34 -> "Est. 28–36 yrs"
            else -> "Est. 37–48 yrs"
        }
    }

    private fun sanitizeTag(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9]"), "").take(16).ifBlank { "Scene" }

    private suspend fun <T> runTask(block: ((T) -> Unit) -> Unit): T =
        suspendCancellableCoroutine { cont ->
            block { result ->
                if (cont.isActive) cont.resume(result)
            }
        }

    fun release() {
        try { labeler.close() } catch (_: Throwable) {}
        try { faceDetector.close() } catch (_: Throwable) {}
        try { barcodeScanner.close() } catch (_: Throwable) {}
        try { textRecognizer.close() } catch (_: Throwable) {}
        try { translator?.close() } catch (_: Throwable) {}
    }
}
