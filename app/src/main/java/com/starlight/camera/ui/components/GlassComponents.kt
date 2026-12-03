package com.starlight.camera.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader as AndroidShader
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.data.ScreenGlowShape
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.data.TelemetryShape
import com.starlight.camera.data.ThermalPacerTier
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * Native ColorOS 17 Reflective Liquid Glass backdrop holder backed by Compose GraphicsLayer
 * and Android 13–17 AGSL RuntimeShader + RenderEffect refraction (zero external SDK 37 deps).
 * Credits: Starlight.
 */
class StarlightBackdrop(val layer: GraphicsLayer) {
    var rootOffset: Offset by mutableStateOf(Offset.Zero)
}

typealias Backdrop = StarlightBackdrop

@Composable
fun rememberStarlightBackdrop(): StarlightBackdrop {
    val graphicsLayer = rememberGraphicsLayer()
    return remember(graphicsLayer) { StarlightBackdrop(graphicsLayer) }
}

fun Modifier.starlightBackdropSource(backdrop: StarlightBackdrop): Modifier =
    this
        .onGloballyPositioned { coords ->
            backdrop.rootOffset = coords.positionInRoot()
        }
        .drawWithContent {
            backdrop.layer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(backdrop.layer)
        }

private const val STARLIGHT_LIQUID_GLASS_AGSL = """
    uniform shader content;
    uniform float2 resolution;
    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(resolution, float2(1.0, 1.0));
        float2 edge = min(uv, 1.0 - uv);
        float bevel = smoothstep(0.0, 0.16, min(edge.x, edge.y));
        float2 dir = uv - float2(0.5, 0.5);
        float refractAmt = (1.0 - bevel) * 6.5;
        float2 samplePos = clamp(fragCoord + dir * refractAmt, float2(0.0), resolution - float2(1.0));
        half4 baseCol = content.eval(samplePos);
        // Subtle chromatic edge dispersion & specular rim
        float2 rPos = clamp(samplePos + dir * 1.4, float2(0.0), resolution - float2(1.0));
        float2 bPos = clamp(samplePos - dir * 1.4, float2(0.0), resolution - float2(1.0));
        half r = content.eval(rPos).r;
        half b = content.eval(bPos).b;
        half3 refracted = mix(baseCol.rgb, half3(r, baseCol.g, b), half(1.0 - bevel) * 0.45h);
        // Boost vibrancy slightly for liquid glass clarity
        half luma = dot(refracted, half3(0.299h, 0.587h, 0.114h));
        half3 vibrant = mix(half3(luma), refracted, 1.16h);
        return half4(clamp(vibrant, 0.0h, 1.0h), baseCol.a);
    }
"""

/**
 * ColorOS 17 Reflective Liquid Glass container powered by native Android 13–17 AGSL RuntimeShader
 * + hardware RenderEffect blur & edge refraction when Liquid Glass is ON, falling back cleanly
 * to precision matte acrylic for Leica Classic, Pitch Black OLED, or Liquid Glass OFF.
 * Credits: Starlight.
 */
@Composable
fun StarlightGlassBox(
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    cornerRadius: Dp = LocalStarlightPalette.current.cornerRadius,
    accentBorder: Boolean = false,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalStarlightPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (accentBorder) {
        Brush.linearGradient(
            listOf(
                palette.accent.copy(alpha = 0.85f),
                palette.borderSpecular,
                palette.secondaryAccent.copy(alpha = 0.65f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (palette.useGlassBlur) 0.36f else 0.16f),
                palette.borderSpecular,
                Color.White.copy(alpha = 0.06f)
            )
        )
    }

    var boxRootPos by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(Size.Zero) }

    val glassRenderEffect = remember(palette.useGlassBlur, boxSize) {
        if (!palette.useGlassBlur || boxSize.width < 2f || boxSize.height < 2f) {
            null
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val blur = AndroidRenderEffect.createBlurEffect(20f, 20f, AndroidShader.TileMode.CLAMP)
                val shader = RuntimeShader(STARLIGHT_LIQUID_GLASS_AGSL).apply {
                    setFloatUniform("resolution", boxSize.width, boxSize.height)
                }
                val refract = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                AndroidRenderEffect.createChainEffect(refract, blur).asComposeRenderEffect()
            } catch (_: Throwable) {
                AndroidRenderEffect.createBlurEffect(18f, 18f, AndroidShader.TileMode.CLAMP).asComposeRenderEffect()
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AndroidRenderEffect.createBlurEffect(18f, 18f, AndroidShader.TileMode.CLAMP).asComposeRenderEffect()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .onGloballyPositioned { coords ->
                boxRootPos = coords.positionInRoot()
                boxSize = Size(coords.size.width.toFloat(), coords.size.height.toFloat())
            }
            .border(width = 0.9.dp, brush = borderBrush, shape = shape),
        contentAlignment = contentAlignment
    ) {
        // Background glass layer (refracted + blurred backdrop + specular sheen)
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(
                    if (palette.useGlassBlur && backdrop != null) {
                        Modifier
                            .graphicsLayer {
                                if (glassRenderEffect != null) {
                                    renderEffect = glassRenderEffect
                                }
                            }
                            .drawWithContent {
                                val dx = backdrop.rootOffset.x - boxRootPos.x
                                val dy = backdrop.rootOffset.y - boxRootPos.y
                                withTransform({ translate(left = dx, top = dy) }) {
                                    drawLayer(backdrop.layer)
                                }
                                drawContent()
                            }
                    } else {
                        Modifier
                    }
                )
                .background(
                    brush = Brush.verticalGradient(
                        listOf(
                            if (palette.useGlassBlur) palette.surfaceGlass.copy(alpha = (palette.surfaceGlass.alpha * 0.72f).coerceIn(0.28f, 0.78f))
                            else palette.surfaceGlass,
                            palette.surfaceGlass.copy(alpha = (palette.surfaceGlass.alpha * 0.88f).coerceIn(0.38f, 0.96f))
                        )
                    )
                )
        )
        // Top specular liquid glass highlight arc
        if (palette.useGlassBlur) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.14f),
                            0.35f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.10f)
                        )
                    )
            )
        }
        // Foreground content remains crisp and unblurred
        content()
    }
}

/**
 * Customizable Live System Telemetry Strip showing All-Core Averaged CPU Temp,
 * Battery/Skin Temp, CPU%, Adreno GPU% + MHz, RAM, Battery%, FPS, and ThermalPacer tier.
 */
@Composable
fun CustomizableTelemetryHud(
    telemetry: DeviceTelemetry,
    settings: StarlightSettings,
    backdrop: Backdrop?,
    onTapTelemetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStarlightPalette.current
    val radius = when (settings.telemetryShape) {
        TelemetryShape.CAPSULE -> 999.dp
        TelemetryShape.COMPACT -> 12.dp
        TelemetryShape.FULL_BAR -> 16.dp
    }
    val tierColor = when (telemetry.thermalTier) {
        ThermalPacerTier.NOMINAL -> Color(0xFF4ADE80)
        ThermalPacerTier.WARM -> Color(0xFFFBBF24)
        ThermalPacerTier.THROTTLE -> Color(0xFFEF4444)
    }

    val segments = buildList {
        if (settings.telemetryShowAvgCpuTemp) {
            add("AVG ${String.format(Locale.US, "%.1f", telemetry.avgCpuTempC)}°C")
        }
        if (settings.telemetryShowBatteryTemp) {
            add("BAT ${String.format(Locale.US, "%.1f", telemetry.batteryTempC)}°C")
        }
        if (settings.telemetryShowCpuPct) {
            add("CPU ${telemetry.cpuPercent}%")
        }
        if (settings.telemetryShowGpuStats) {
            add("GPU ${telemetry.gpuPercent}% ${telemetry.gpuFreqMhz}MHz")
        }
        if (settings.telemetryShowRam) {
            add("RAM ${telemetry.memPercent}%")
        }
        if (settings.telemetryShowBatteryPct) {
            add("${telemetry.batteryPercent}%")
        }
        if (settings.telemetryShowFps) {
            add("${telemetry.previewFps}fps")
        }
    }
    if (segments.isEmpty()) return

    StarlightGlassBox(
        modifier = modifier
            .then(if (settings.telemetryShape == TelemetryShape.FULL_BAR) Modifier.fillMaxWidth() else Modifier)
            .clickable(onClick = onTapTelemetry),
        backdrop = backdrop,
        cornerRadius = radius
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(
                    horizontal = if (settings.telemetryShape == TelemetryShape.COMPACT) 8.dp else 12.dp,
                    vertical = if (settings.telemetryShape == TelemetryShape.COMPACT) 4.dp else 6.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(tierColor)
            )
            segments.forEachIndexed { idx, seg ->
                Text(
                    text = seg,
                    color = if (idx == 0) palette.textPrimary else palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = if (settings.telemetryShape == TelemetryShape.COMPACT) 9.sp else 10.sp,
                    fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium
                )
            }
            Text(
                text = telemetry.thermalTier.label,
                color = tierColor,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * On-Screen Studio Fill-Light / Face Glow overlay with real Kelvin color temperature (2700K Warm - 7500K Cold),
 * adjustable brightness, and Ring / Softbox / Dual-Tone optical glow shapes.
 */
@Composable
fun OnScreenFillGlowOverlay(
    enabled: Boolean,
    kelvin: Int,
    brightness: Float,
    shape: ScreenGlowShape,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = enabled,
        enter = fadeIn(tween(240)),
        exit = fadeOut(tween(240)),
        modifier = modifier.fillMaxSize()
    ) {
        val tintColor = kelvinToColor(kelvin).copy(alpha = brightness.coerceIn(0.25f, 0.92f))
        val secondaryTint = kelvinToColor((kelvin + 1800).coerceIn(2700, 7500)).copy(alpha = brightness.coerceIn(0.25f, 0.85f))
        Canvas(modifier = Modifier.fillMaxSize()) {
            when (shape) {
                ScreenGlowShape.RING -> {
                    val strokeW = size.minDimension * 0.13f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, tintColor.copy(alpha = tintColor.alpha * 0.65f), tintColor),
                            center = center,
                            radius = size.minDimension * 0.56f
                        ),
                        radius = size.minDimension * 0.44f,
                        style = Stroke(width = strokeW)
                    )
                }
                ScreenGlowShape.SOFTBOX -> {
                    val borderW = size.minDimension * 0.11f
                    drawRect(
                        color = tintColor,
                        topLeft = Offset(borderW * 0.5f, borderW * 0.5f),
                        size = Size(size.width - borderW, size.height - borderW),
                        style = Stroke(width = borderW)
                    )
                }
                ScreenGlowShape.DUAL_TONE -> {
                    val borderW = size.minDimension * 0.11f
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(tintColor, secondaryTint)),
                        topLeft = Offset(borderW * 0.5f, borderW * 0.5f),
                        size = Size(size.width - borderW, size.height - borderW),
                        style = Stroke(width = borderW)
                    )
                }
            }
        }
    }
}

fun kelvinToColor(kelvin: Int): Color {
    val temp = kelvin.coerceIn(2000, 9000) / 100.0
    val r = if (temp <= 66) 255.0 else (329.698727446 * (temp - 60.0).pow(-0.1332047592)).coerceIn(0.0, 255.0)
    val g = if (temp <= 66) {
        (99.4708025861 * ln(temp) - 161.1195681661).coerceIn(0.0, 255.0)
    } else {
        (288.1221695283 * (temp - 60.0).pow(-0.0755148492)).coerceIn(0.0, 255.0)
    }
    val b = when {
        temp >= 66 -> 255.0
        temp <= 19 -> 0.0
        else -> (138.5177312231 * ln(temp - 10.0) - 305.0447927307).coerceIn(0.0, 255.0)
    }
    return Color(r.toInt(), g.toInt(), b.toInt())
}

/**
 * Cinematic Starlight AI Camera Startup Intro:
 * Animated 8-blade mechanical Leica aperture opening + optical cyan/red lens flare + Starlight emblem.
 */
@Composable
fun StarlightStartupIntroOverlay(
    visible: Boolean,
    onFinished: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    val aperture = remember { Animatable(0f) }
    val alpha = remember { Animatable(1f) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        aperture.animateTo(1f, tween(durationMillis = 820, easing = FastOutSlowInEasing))
        delay(260L)
        alpha.animateTo(0f, tween(durationMillis = 360))
        onFinished()
    }

    if (!visible || alpha.value <= 0.01f) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF05070B).copy(alpha = alpha.value)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(210.dp)) {
            val prog = aperture.value
            val r = size.minDimension * 0.44f
            // Precision brushed lens ring
            drawCircle(
                color = Color(0xFF232833).copy(alpha = alpha.value),
                radius = r,
                style = Stroke(width = 14f)
            )
            // 8 opening iris blades
            for (i in 0 until 8) {
                val angle = (i * 45.0 + prog * 36.0) * PI / 180.0
                val innerR = r * (0.14f + prog * 0.62f)
                val x1 = center.x + (cos(angle) * innerR).toFloat()
                val y1 = center.y + (sin(angle) * innerR).toFloat()
                val x2 = center.x + (cos(angle + 0.65) * r * 0.92f).toFloat()
                val y2 = center.y + (sin(angle + 0.65) * r * 0.92f).toFloat()
                drawLine(
                    color = Color.White.copy(alpha = 0.55f * alpha.value),
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = 3.2f
                )
            }
            // Signature precision dot
            drawCircle(
                color = palette.accent.copy(alpha = alpha.value),
                radius = 10f,
                center = Offset(center.x + r * 0.72f, center.y - r * 0.68f)
            )
            // Optical center glint
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        palette.secondaryAccent.copy(alpha = 0.55f * prog * alpha.value),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r * 0.7f
                ),
                radius = r * 0.7f
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "STARLIGHT CAMERA",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                letterSpacing = 4.sp,
                color = Color.White.copy(alpha = alpha.value)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "AI OPTICAL ENGINE · SWEET / SWEETIN",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                color = palette.accent.copy(alpha = alpha.value)
            )
        }
    }
}
