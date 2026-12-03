package com.starlight.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starlight.camera.ai.LiveVisionAnalysis
import com.starlight.camera.ar.ArStudioState
import com.starlight.camera.ar.FaceTryOnProp
import com.starlight.camera.ar.LiveBackgroundMode
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.gpu.LiveScopesTelemetry
import com.starlight.camera.sensors.DeviceSensorSnapshot
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Full real-time viewfinder HUD & Spatial AR Canvas:
 * - Rule-of-Thirds Grid & Dual-Axis 3D Spirit Level
 * - AI Subject Tracking Box, Face Vault Name Tag, & Visual Age/Expression Chip
 * - Real-time 3D AR Spawned Models, 3D Face Try-On, Draggable Emoji Stickers, & 3D Music Studio Card
 * - Focus Peaking & Zebra Overexposure Indicators
 * Credits: Starlight.
 */
@Composable
fun ViewfinderArAndGuidesOverlay(
    settings: StarlightSettings,
    sensor: DeviceSensorSnapshot,
    vision: LiveVisionAnalysis,
    scopes: LiveScopesTelemetry,
    arState: ArStudioState,
    modifier: Modifier = Modifier
) {
    val palette = LocalStarlightPalette.current
    var animPhase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(arState.spawnedObjects.isNotEmpty(), arState.musicStudio.active) {
        if (arState.spawnedObjects.isEmpty() && !arState.musicStudio.active) return@LaunchedEffect
        while (true) {
            animPhase = (animPhase + 0.055f) % 6.28318f
            delay(33L)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // 1. Live Background Chroma / Nebula preview tint when active
        when (arState.backgroundMode) {
            LiveBackgroundMode.GREEN_SCREEN -> drawRect(Color(0x5500D84A))
            LiveBackgroundMode.NEON_CYBER -> {
                drawRect(Color(0x381D0B3B))
                for (i in 1..6) {
                    drawLine(Color(0x4400E5FF), Offset(0f, h * i / 7f), Offset(w, h * i / 7f), 1.5f)
                    drawLine(Color(0x4400E5FF), Offset(w * i / 7f, 0f), Offset(w * i / 7f, h), 1.5f)
                }
            }
            LiveBackgroundMode.COSMOS_STARLIGHT -> drawRect(Color(0x3D1A2B5C))
            LiveBackgroundMode.STUDIO_BOKEH -> {
                drawRect(
                    color = Color(0x28000000),
                    topLeft = Offset.Zero,
                    size = size,
                    style = Stroke(width = w * 0.08f)
                )
            }
            else -> Unit
        }

        // 2. Rule-of-Thirds Grid
        if (settings.showGrid) {
            val gridColor = Color.White.copy(alpha = 0.22f)
            drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), 1f)
            drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), 1f)
            drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), 1f)
            drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), 1f)
        }

        // 3. 3D Dual-Axis Artificial Horizon / Spirit Level
        if (settings.showSpiritLevel) {
            val levelCol = if (sensor.isLevelAligned) Color(0xFF4ADE80) else palette.accent
            val lineHalf = w * 0.14f
            val rad = Math.toRadians((-sensor.rollDeg.coerceIn(-45f, 45f)).toDouble())
            val dx = (cos(rad) * lineHalf).toFloat()
            val dy = (sin(rad) * lineHalf).toFloat()
            val cy = h * 0.5f + (sensor.pitchDeg.coerceIn(-25f, 25f) / 25f) * 28f
            drawLine(levelCol.copy(alpha = 0.85f), Offset(w * 0.5f - dx, cy - dy), Offset(w * 0.5f + dx, cy + dy), 2.5f)
            drawCircle(levelCol, radius = 4.5f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(2f))
        }

        // 4. Focus Peaking & Zebra Edge Warning Halo
        if (settings.focusPeakingEnabled && scopes.focusSharpnessScore > 0.35f) {
            drawRect(
                color = palette.accent.copy(alpha = (scopes.focusSharpnessScore * 0.45f).coerceIn(0.15f, 0.55f)),
                topLeft = Offset(10f, 10f),
                size = Size(w - 20f, h - 20f),
                style = Stroke(width = 4f)
            )
        }
        if (settings.zebraStripesEnabled && scopes.overexposedPct > 4.5f) {
            for (i in 0..8) {
                drawLine(
                    color = Color(0x88FFEB3B),
                    start = Offset(w - 90f + i * 10f, 110f),
                    end = Offset(w - 110f + i * 10f, 140f),
                    strokeWidth = 2.5f
                )
            }
        }

        // 5. AI Subject Tracking & Face Vault Recognition Box
        if (settings.aiSubjectTrackingEnabled) {
            for (face in vision.faces) {
                val b = face.normalizedBox
                val left = b.left * w
                val top = b.top * h
                val bw = b.width() * w
                val bh = b.height() * h
                val boxColor = if (face.matchedVaultName != null) Color(0xFF4ADE80) else palette.accent
                drawRoundRect(
                    color = boxColor,
                    topLeft = Offset(left, top),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(18f, 18f),
                    style = Stroke(width = 3.2f)
                )
                val badge = buildString {
                    append(face.matchedVaultName ?: "AI LOCK")
                    if (settings.aiAgeEstimatorEnabled) {
                        append(" · ${face.estimatedAgeRange}")
                    }
                    append(" · ${face.expressionLabel}")
                }
                val textPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.WHITE
                    textSize = 28f
                    isAntiAlias = true
                    isFakeBoldText = true
                }
                drawContext.canvas.nativeCanvas.drawText(badge, left, (top - 12f).coerceAtLeast(36f), textPaint)

                // Live 3D Face Try-On preview
                if (arState.faceProp != FaceTryOnProp.NONE && face.leftEye != null && face.rightEye != null) {
                    val lx = face.leftEye.x * w; val ly = face.leftEye.y * h
                    val rx = face.rightEye.x * w; val ry = face.rightEye.y * h
                    val mx = (lx + rx) * 0.5f; val my = (ly + ry) * 0.5f
                    val ed = hypot(rx - lx, ry - ly).coerceAtLeast(24f)
                    when (arState.faceProp) {
                        FaceTryOnProp.AVIATOR_GLASSES -> {
                            drawRoundRect(Color(0xB0101A28), Offset(mx - ed * 0.85f, my - ed * 0.2f), Size(ed * 0.72f, ed * 0.5f), CornerRadius(14f, 14f))
                            drawRoundRect(Color(0xB0101A28), Offset(mx + ed * 0.13f, my - ed * 0.2f), Size(ed * 0.72f, ed * 0.5f), CornerRadius(14f, 14f))
                            drawRoundRect(Color(0xFFF5C36C), Offset(mx - ed * 0.85f, my - ed * 0.2f), Size(ed * 0.72f, ed * 0.5f), CornerRadius(14f, 14f), Stroke(4f))
                            drawRoundRect(Color(0xFFF5C36C), Offset(mx + ed * 0.13f, my - ed * 0.2f), Size(ed * 0.72f, ed * 0.5f), CornerRadius(14f, 14f), Stroke(4f))
                        }
                        FaceTryOnProp.CYBER_VISOR -> {
                            drawRoundRect(Color(0xAA00E5FF), Offset(mx - ed * 1.05f, my - ed * 0.3f), Size(ed * 2.1f, ed * 0.62f), CornerRadius(18f, 18f))
                            drawRoundRect(Color.White, Offset(mx - ed * 1.05f, my - ed * 0.3f), Size(ed * 2.1f, ed * 0.62f), CornerRadius(18f, 18f), Stroke(3.5f))
                        }
                        FaceTryOnProp.CROWN_GOLD -> {
                            val by = my - ed * 0.85f
                            val p = Path().apply {
                                moveTo(mx - ed * 0.85f, by)
                                lineTo(mx - ed * 0.65f, by - ed * 0.65f)
                                lineTo(mx, by - ed * 0.9f)
                                lineTo(mx + ed * 0.65f, by - ed * 0.65f)
                                lineTo(mx + ed * 0.85f, by)
                                close()
                            }
                            drawPath(p, Color(0xFFF5C36C))
                        }
                        FaceTryOnProp.HALO_STAR -> {
                            drawOval(Color(0xFFFFE57F), Offset(mx - ed * 0.9f, my - ed * 1.45f), Size(ed * 1.8f, ed * 0.36f), style = Stroke(8f))
                        }
                        FaceTryOnProp.STUDIO_CAP -> {
                            drawRoundRect(Color(0xFF181A20), Offset(mx - ed * 1.15f, my - ed * 1.25f), Size(ed * 2.3f, ed * 0.55f), CornerRadius(28f, 28f))
                            drawRoundRect(Color(0xFFE2231A), Offset(mx - ed * 1.35f, my - ed * 0.82f), Size(ed * 2.7f, ed * 0.22f), CornerRadius(14f, 14f))
                        }
                        FaceTryOnProp.ANIME_EARS -> {
                            val ey = my - ed * 0.92f
                            for (s in listOf(-1f, 1f)) {
                                val ep = Path().apply {
                                    moveTo(mx + s * ed * 0.35f, ey)
                                    lineTo(mx + s * ed * 1.0f, ey - ed * 0.85f)
                                    lineTo(mx + s * ed * 1.15f, ey + ed * 0.08f)
                                    close()
                                }
                                drawPath(ep, Color(0xFFFF79A8))
                            }
                        }
                        FaceTryOnProp.NONE -> Unit
                    }
                }
            }
        }

        // 6. Sensor-Driven 3D Spawned AR Objects
        for (obj in arState.spawnedObjects) {
            val dAz = ((obj.anchorAzimuthDeg - sensor.azimuthDeg + 540f) % 360f) - 180f
            val dPitch = obj.anchorPitchDeg - sensor.pitchDeg
            val cx = w * 0.5f + (dAz / 55f) * w * 0.5f
            val cy = h * 0.5f + (dPitch / 45f) * h * 0.45f
            val spin = if (obj.animatedSpin) animPhase else 0.4f
            val meshScale = minOf(w, h) * 0.22f * obj.scale
            val cosY = cos(spin); val sinY = sin(spin)
            val cosX = cos(0.32f); val sinX = sin(0.32f)

            val proj = obj.mesh.vertices.map { v ->
                val rx = v.x * cosY - v.z * sinY
                val rz1 = v.x * sinY + v.z * cosY
                val ry = v.y * cosX - rz1 * sinX
                val rz = v.y * sinX + rz1 * cosX + 3.2f
                val persp = 2.4f / rz.coerceAtLeast(0.6f)
                Offset(cx + rx * meshScale * persp, cy - ry * meshScale * persp)
            }
            val col = Color(obj.mesh.colorHex)
            for ((a, b) in obj.mesh.edges) {
                if (a in proj.indices && b in proj.indices) {
                    drawLine(col.copy(alpha = 0.35f), proj[a], proj[b], strokeWidth = 10f)
                    drawLine(col, proj[a], proj[b], strokeWidth = 3.2f)
                }
            }
        }

        // 7. Live Draggable Emoji Stickers
        val ep = android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
        for (st in arState.emojiStickers) {
            ep.textSize = (minOf(w, h) * 0.13f * st.scale).coerceIn(48f, 180f)
            drawContext.canvas.nativeCanvas.drawText(st.emoji, st.normX * w, st.normY * h, ep)
        }
    }
}

/**
 * Pro Cinema Scopes Widget: RGB + Luma Histogram, Cb/Cr Vectorscope, & Audio dB VU Meter.
 */
@Composable
fun ProScopesDock(
    scopes: LiveScopesTelemetry,
    showHistogram: Boolean,
    showVectorscope: Boolean,
    showAudioVu: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalStarlightPalette.current
    if (!showHistogram && !showVectorscope && !showAudioVu) return

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showHistogram) {
            Column(
                modifier = Modifier
                    .width(126.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xB80A0D12))
                    .border(0.75.dp, palette.borderSpecular, RoundedCornerShape(12.dp))
                    .padding(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RGB HIST", fontSize = 8.sp, fontFamily = JetBrainsMonoFontFamily, color = palette.textSecondary)
                    Text(
                        "CLIP ${scopes.overexposedPct.toInt()}%",
                        fontSize = 8.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = if (scopes.overexposedPct > 5f) Color(0xFFFFEB3B) else palette.secondaryAccent
                    )
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .padding(top = 3.dp)
                ) {
                    val step = size.width / scopes.lumaBins.size.coerceAtLeast(1)
                    for (i in scopes.lumaBins.indices) {
                        val x = i * step
                        drawLine(Color(0x99FF4D4F), Offset(x, size.height), Offset(x, size.height * (1f - scopes.redBins[i])), step * 0.7f)
                        drawLine(Color(0x994ADE80), Offset(x, size.height), Offset(x, size.height * (1f - scopes.greenBins[i])), step * 0.7f)
                        drawLine(Color(0x9938BDF8), Offset(x, size.height), Offset(x, size.height * (1f - scopes.blueBins[i])), step * 0.7f)
                        drawLine(Color(0xCCFFFFFF), Offset(x, size.height), Offset(x, size.height * (1f - scopes.lumaBins[i])), step * 0.35f)
                    }
                }
            }
        }

        if (showVectorscope) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xB80A0D12))
                    .border(0.75.dp, palette.borderSpecular, RoundedCornerShape(12.dp))
                    .padding(4.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val r = size.minDimension * 0.46f
                    drawCircle(Color(0x44FFFFFF), radius = r, style = Stroke(1f))
                    drawLine(Color(0x33FFFFFF), Offset(center.x - r, center.y), Offset(center.x + r, center.y), 0.8f)
                    drawLine(Color(0x33FFFFFF), Offset(center.x, center.y - r), Offset(center.x, center.y + r), 0.8f)
                    scopes.vectorPoints.forEach { (cb, cr) ->
                        drawCircle(
                            color = Color(0xCC00E5FF),
                            radius = 1.6f,
                            center = Offset(center.x + cb * r, center.y - cr * r)
                        )
                    }
                }
            }
        }

        if (showAudioVu) {
            val norm = ((scopes.audioDbLeft + 60f) / 60f).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .width(68.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xB80A0D12))
                    .border(0.75.dp, palette.borderSpecular, RoundedCornerShape(12.dp))
                    .padding(6.dp)
            ) {
                Text(
                    text = "MIC ${scopes.audioDbLeft.toInt()}dB",
                    fontSize = 8.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = if (norm > 0.85f) palette.dangerRed else Color(0xFF4ADE80)
                )
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x33FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(norm)
                            .height(8.dp)
                            .background(
                                if (norm > 0.85f) palette.dangerRed
                                else if (norm > 0.6f) Color(0xFFFBBF24)
                                else Color(0xFF4ADE80)
                            )
                    )
                }
            }
        }
    }
}
