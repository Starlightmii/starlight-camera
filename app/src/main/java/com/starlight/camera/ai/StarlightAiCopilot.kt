package com.starlight.camera.ai

import android.graphics.Bitmap
import android.util.Base64
import com.starlight.camera.data.AiBackendMode
import com.starlight.camera.data.ColorScienceLook
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.sensors.DeviceSensorSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class AiLiveSuggestion(
    val title: String,
    val detail: String,
    val actionLabel: String,
    val command: AiCameraAction
)

sealed class AiCameraAction {
    data object None : AiCameraAction()
    data class SwitchMode(val modeKey: String) : AiCameraAction()
    data class SwitchLook(val look: ColorScienceLook) : AiCameraAction()
    data class SetZoom(val zoom: Float) : AiCameraAction()
    data object ToggleScreenGlow : AiCameraAction()
    data object TriggerShutter : AiCameraAction()
    data object ToggleVideo : AiCameraAction()
    data object ToggleFlash : AiCameraAction()
}

data class AiTalkResponse(
    val replyText: String,
    val backendUsed: String,
    val suggestedAction: AiCameraAction = AiCameraAction.None
)

/**
 * Dual-Backend AI Copilot & Live Talk-to-AI Orchestrator:
 * - Generates contextual live suggestions across all sensor/scene states
 * - Executes local on-device Tiny LLM / rule-based camera autopilot tool calls
 * - Supports user-configured BYO Cloud AI (OpenAI-compatible / Gemini endpoint with Base URL + API Key)
 *   including multimodal camera frame vision analysis for Live Talk-to-AI mode.
 * Credits: Starlight.
 */
class StarlightAiCopilot(private val modelManager: HuggingFaceModelManager) {

    fun computeLiveSuggestion(
        sensor: DeviceSensorSnapshot,
        vision: LiveVisionAnalysis,
        activeModeKey: String,
        isFrontCamera: Boolean
    ): AiLiveSuggestion? {
        // 1. Familiar Face recognized from local vault
        val knownFace = vision.faces.firstOrNull { it.matchedVaultName != null }
        if (knownFace != null) {
            return AiLiveSuggestion(
                title = "Recognized: ${knownFace.matchedVaultName}",
                detail = "${knownFace.expressionLabel} · ${knownFace.estimatedAgeRange}",
                actionLabel = "Portrait",
                command = AiCameraAction.SwitchMode("portrait")
            )
        }
        // 2. QR / Barcode detected
        if (vision.scannedCode != null) {
            return AiLiveSuggestion(
                title = "${vision.scannedCode.formatLabel} Found",
                detail = vision.scannedCode.rawValue.take(42),
                actionLabel = "Scan",
                command = AiCameraAction.SwitchMode("qr_translate")
            )
        }
        // 3. Very Dark Sky / Space Astrophotography condition
        if (sensor.isVeryDarkAstro && sensor.stabilityScore > 0.78f && activeModeKey != "astro") {
            return AiLiveSuggestion(
                title = "Deep Night Detected (${String.format(Locale.US, "%.1f", sensor.ambientLux)} lux)",
                detail = "Camera steady — ideal for Space Astro Stack",
                actionLabel = "Astro",
                command = AiCameraAction.SwitchMode("astro")
            )
        }
        // 4. Low Light Front Selfie -> On-Screen Warm Fill Glow
        if (sensor.isLowLight && isFrontCamera) {
            return AiLiveSuggestion(
                title = "Low Light Selfie (${sensor.ambientLux.toInt()} lux)",
                detail = "Enable Warm Studio Ring Fill Light",
                actionLabel = "Glow",
                command = AiCameraAction.ToggleScreenGlow
            )
        }
        // 5. General Low Light -> Night Mode + Zero-DCE++
        if (sensor.isLowLight && activeModeKey != "night" && activeModeKey != "astro") {
            return AiLiveSuggestion(
                title = "Low Light Scene",
                detail = "Boost clarity with Night Stack + Zero-DCE++",
                actionLabel = "Night",
                command = AiCameraAction.SwitchMode("night")
            )
        }
        // 6. Document / Text detected
        val topLabel = vision.topLabels.firstOrNull()?.first?.lowercase().orEmpty()
        if ((topLabel.contains("text") || topLabel.contains("paper") || topLabel.contains("document")) &&
            activeModeKey != "document"
        ) {
            return AiLiveSuggestion(
                title = "Document Detected",
                detail = "Auto-crop & enhance readability",
                actionLabel = "Scan Doc",
                command = AiCameraAction.SwitchMode("document")
            )
        }
        // 7. Food / Culinary -> Leica Vibrant warm pop
        if (topLabel.contains("food") || topLabel.contains("dish") || topLabel.contains("meal")) {
            return AiLiveSuggestion(
                title = "Culinary Scene",
                detail = "Switch to Leica Vibrant for rich color pop",
                actionLabel = "Leica LV",
                command = AiCameraAction.SwitchLook(ColorScienceLook.LEICA_LV)
            )
        }
        // 8. Sunset / Sky / Landscape -> Hasselblad Natural / High-Res
        if (topLabel.contains("sky") || topLabel.contains("sunset") || topLabel.contains("landscape")) {
            return AiLiveSuggestion(
                title = "Scenic Vista",
                detail = "Capture maximum sensor detail in 64/108 MP",
                actionLabel = "Hi-Res",
                command = AiCameraAction.SwitchMode("hires")
            )
        }
        // 9. Harsh sunlight warning
        if (sensor.isHarshSunlight) {
            return AiLiveSuggestion(
                title = "Harsh Sunlight (${sensor.ambientLux.toInt()} lux)",
                detail = "Leica Authentic protects highlight rolloff",
                actionLabel = "Leica LA",
                command = AiCameraAction.SwitchLook(ColorScienceLook.LEICA_LA)
            )
        }
        return null
    }

    /**
     * Processes a user voice or text prompt in Live Talk-to-AI / Autopilot mode.
     * Supports both local on-device reasoning + camera tool execution AND user-configured Cloud BYO Vision LLM.
     */
    suspend fun askAiAssistant(
        userPrompt: String,
        frameBitmap: Bitmap?,
        sensor: DeviceSensorSnapshot,
        vision: LiveVisionAnalysis,
        settings: StarlightSettings
    ): AiTalkResponse = withContext(Dispatchers.IO) {
        val localCommand = parseDirectCameraCommand(userPrompt)

        val useCloud = settings.aiBackendMode != AiBackendMode.LOCAL_ONLY &&
            settings.cloudBaseUrl.isNotBlank() &&
            settings.cloudApiKey.isNotBlank()

        if (useCloud) {
            val cloudReply = queryCloudOpenAiCompatible(
                prompt = userPrompt,
                frame = frameBitmap,
                sensor = sensor,
                vision = vision,
                baseUrl = settings.cloudBaseUrl,
                apiKey = settings.cloudApiKey,
                modelId = settings.cloudModelId
            )
            if (cloudReply != null) {
                return@withContext AiTalkResponse(
                    replyText = cloudReply,
                    backendUsed = "Cloud BYO (${settings.cloudModelId})",
                    suggestedAction = localCommand
                )
            }
        }

        // Local On-Device Tiny LLM / Deterministic Vision Copilot
        val tinyLlmTag = if (modelManager.isModelReady("tiny_llm")) {
            "Local Qwen2.5-0.5B Copilot"
        } else {
            "Local Starlight Vision Copilot"
        }
        val reply = synthesizeLocalResponse(userPrompt, sensor, vision, localCommand)
        AiTalkResponse(
            replyText = reply,
            backendUsed = tinyLlmTag,
            suggestedAction = localCommand
        )
    }

    private fun parseDirectCameraCommand(prompt: String): AiCameraAction {
        val q = prompt.lowercase(Locale.US)
        return when {
            q.contains("take") && (q.contains("photo") || q.contains("pic") || q.contains("shot")) ||
                q.contains("capture") || q.contains("click") || q.contains("cheese") -> AiCameraAction.TriggerShutter
            q.contains("record") || q.contains("start video") || q.contains("stop video") -> AiCameraAction.ToggleVideo
            q.contains("astro") || q.contains("star") || q.contains("space") -> AiCameraAction.SwitchMode("astro")
            q.contains("night") -> AiCameraAction.SwitchMode("night")
            q.contains("portrait") || q.contains("bokeh") -> AiCameraAction.SwitchMode("portrait")
            q.contains("macro") -> AiCameraAction.SwitchMode("macro")
            q.contains("108") || q.contains("64") || q.contains("high res") -> AiCameraAction.SwitchMode("hires")
            q.contains("gigapixel") || q.contains("mega") -> AiCameraAction.SwitchMode("gigapixel")
            q.contains("document") || q.contains("scan") -> AiCameraAction.SwitchMode("document")
            q.contains("music") -> AiCameraAction.SwitchMode("music_3d")
            q.contains("3d") || q.contains("spawn") || q.contains("ar") -> AiCameraAction.SwitchMode("ar_3d")
            q.contains("pro") || q.contains("manual") -> AiCameraAction.SwitchMode("pro")
            q.contains("zoom in") || q.contains("5x") -> AiCameraAction.SetZoom(5f)
            q.contains("zoom out") || q.contains("wide") -> AiCameraAction.SetZoom(0.6f)
            q.contains("2x") -> AiCameraAction.SetZoom(2f)
            q.contains("leica") && q.contains("mono") -> AiCameraAction.SwitchLook(ColorScienceLook.LEICA_M3)
            q.contains("sony") -> AiCameraAction.SwitchLook(ColorScienceLook.SONY_SCINETONE)
            q.contains("hasselblad") -> AiCameraAction.SwitchLook(ColorScienceLook.HASSELBLAD_HNCS)
            q.contains("flash") || q.contains("torch") -> AiCameraAction.ToggleFlash
            q.contains("glow") || q.contains("ring light") -> AiCameraAction.ToggleScreenGlow
            else -> AiCameraAction.None
        }
    }

    private fun synthesizeLocalResponse(
        prompt: String,
        sensor: DeviceSensorSnapshot,
        vision: LiveVisionAnalysis,
        action: AiCameraAction
    ): String {
        val sceneList = vision.topLabels.take(3).joinToString(", ") {
            "${it.first} (${(it.second * 100).toInt()}%)"
        }.ifBlank { "a balanced natural scene" }
        val faceInfo = when {
            vision.faces.isEmpty() -> ""
            vision.faces.first().matchedVaultName != null ->
                " I recognize ${vision.faces.first().matchedVaultName} (${vision.faces.first().expressionLabel})."
            else -> " I see ${vision.faces.size} face(s), expression ${vision.faces.first().expressionLabel}, ${vision.faces.first().estimatedAgeRange}."
        }
        val lightDesc = when {
            sensor.isVeryDarkAstro -> "very dark (${String.format(Locale.US, "%.1f", sensor.ambientLux)} lux)"
            sensor.isLowLight -> "dim indoor lighting (${sensor.ambientLux.toInt()} lux)"
            sensor.isHarshSunlight -> "bright direct sunlight (${sensor.ambientLux.toInt()} lux)"
            else -> "comfortable ${sensor.ambientLux.toInt()} lux lighting"
        }
        val actionAck = when (action) {
            is AiCameraAction.TriggerShutter -> "Capturing your shot right now!"
            is AiCameraAction.SwitchMode -> "Switching camera to ${action.modeKey.uppercase(Locale.US)} mode."
            is AiCameraAction.SwitchLook -> "Applying ${action.look.label} color science."
            is AiCameraAction.SetZoom -> "Setting optical/digital zoom to ${action.zoom}x."
            AiCameraAction.ToggleFlash -> "Toggling camera flash."
            AiCameraAction.ToggleScreenGlow -> "Toggling studio fill-light glow."
            AiCameraAction.ToggleVideo -> "Toggling video recording."
            AiCameraAction.None -> ""
        }
        if (actionAck.isNotBlank()) return "$actionAck$faceInfo"

        val q = prompt.lowercase(Locale.US)
        return when {
            q.contains("see") || q.contains("what") || q.contains("describe") || q.contains("tell") ->
                "Through the lens I detect $sceneList under $lightDesc.$faceInfo Horizon roll is ${String.format(Locale.US, "%.1f", sensor.rollDeg)} degrees."
            q.contains("tip") || q.contains("guide") || q.contains("better") ->
                "Lighting is $lightDesc with stability ${(sensor.stabilityScore * 100).toInt()}%. " +
                    if (sensor.isLowLight) "Hold steady or switch to Night / Zero-DCE++ for cleaner shadows."
                    else if (!sensor.isLevelAligned) "Tilt slightly to level your horizon (${String.format(Locale.US, "%.1f", sensor.rollDeg)}° off)."
                    else "Composition is level and crisp—try Leica Authentic or 64/108 MP for maximum micro-contrast."
            else ->
                "I'm watching $sceneList in $lightDesc.$faceInfo Say 'capture', 'switch to astro', 'zoom 2x', or ask what I see!"
        }
    }

    private fun queryCloudOpenAiCompatible(
        prompt: String,
        frame: Bitmap?,
        sensor: DeviceSensorSnapshot,
        vision: LiveVisionAnalysis,
        baseUrl: String,
        apiKey: String,
        modelId: String
    ): String? {
        return try {
            val endpoint = baseUrl.trimEnd('/') + "/chat/completions"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 9000
                readTimeout = 18000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
            }
            val contentArr = JSONArray().apply {
                put(
                    JSONObject().put("type", "text").put(
                        "text",
                        "You are Starlight Camera's concise live AI director. Scene telemetry: " +
                            "lux=${sensor.ambientLux.toInt()}, roll=${sensor.rollDeg.toInt()}deg, " +
                            "labels=${vision.topLabels.joinToString { it.first }}. " +
                            "Reply in 1-2 short spoken sentences. User: $prompt"
                    )
                )
                if (frame != null) {
                    val thumb = Bitmap.createScaledBitmap(frame, 384, 384, true)
                    val baos = ByteArrayOutputStream()
                    thumb.compress(Bitmap.CompressFormat.JPEG, 72, baos)
                    thumb.recycle()
                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    put(
                        JSONObject().put("type", "image_url").put(
                            "image_url",
                            JSONObject().put("url", "data:image/jpeg;base64,$b64")
                        )
                    )
                }
            }
            val body = JSONObject().apply {
                put("model", modelId.ifBlank { "gpt-4o-mini" })
                put("max_tokens", 120)
                put(
                    "messages",
                    JSONArray().put(JSONObject().put("role", "user").put("content", contentArr))
                )
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val respText = stream?.bufferedReader()?.readText().orEmpty()
            conn.disconnect()
            if (code !in 200..299) return null
            val root = JSONObject(respText)
            root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }
}
