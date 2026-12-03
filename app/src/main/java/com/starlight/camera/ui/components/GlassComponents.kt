package com.starlight.camera.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader as AndroidShader
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.data.ScreenGlowShape
import com.starlight.camera.data.ShutterStyle
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.data.TelemetryShape
import com.starlight.camera.data.ThermalPacerTier
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Native ColorOS 17 Reflective Liquid Glass backdrop holder backed by Compose GraphicsLayer
 * and Android 13–17 SDF AGSL RuntimeShader + RenderEffect optical refraction.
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

/**
 * True SDF Rounded-Rectangle ColorOS 17 Reflective Liquid Glass AGSL shader:
 * Computes continuous rounded-box signed distance, glass bevel refraction normal,
 * optical RGB chromatic dispersion on the outer lens rim, top-left Fresnel caustic rim,
 * and adaptive luminance vibrancy.
 */
private const val STARLIGHT_LIQUID_GLASS_AGSL = """
    uniform shader content;
    uniform float2 resolution;
    uniform float cornerPx;

    float sdRoundBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
    }

    half4 main(float2 fragCoord) {
        float2 safeRes = max(resolution, float2(2.0, 2.0));
        float2 halfSize = safeRes * 0.5;
        float2 p = fragCoord - halfSize;
        float r = min(cornerPx, min(halfSize.x, halfSize.y));
        float d = sdRoundBox(p, halfSize, r);

        // Compute optical lens normal from SDF gradient near the glass bevel
        float bevelWidth = clamp(min(safeRes.x, safeRes.y) * 0.24, 10.0, 28.0);
        float edgeFactor = smoothstep(-bevelWidth, 0.0, d);
        float2 grad = normalize(p / max(halfSize, float2(1.0)) + float2(0.0001));

        // Optical refraction displacement + subtle RGB chromatic dispersion along bevel
        float refractMag = edgeFactor * edgeFactor * 9.5;
        float2 samplePos = clamp(fragCoord - grad * refractMag, float2(0.0), safeRes - float2(1.0));
        float2 rPos = clamp(samplePos - grad * (1.8 * edgeFactor), float2(0.0), safeRes - float2(1.0));
        float2 bPos = clamp(samplePos + grad * (1.8 * edgeFactor), float2(0.0), safeRes - float2(1.0));

        half4 centerCol = content.eval(samplePos);
        half rCh = content.eval(rPos).r;
        half bCh = content.eval(bPos).b;
        half3 refracted = mix(centerCol.rgb, half3(rCh, centerCol.g, bCh), half(edgeFactor * 0.55));

        // Adaptive optical vibrancy for clear glass legibility
        half luma = dot(refracted, half3(0.299h, 0.587h, 0.114h));
        half3 vibrant = mix(half3(luma), refracted, 1.22h);

        // Directional top-left Fresnel specular caustic sheen along the curved glass rim
        float2 lightDir = normalize(float2(-0.62, -0.78));
        float fresnel = pow(edgeFactor, 2.2) * (0.35 + 0.65 * clamp(dot(grad, lightDir) * 0.5 + 0.5, 0.0, 1.0));
        half3 finalRgb = clamp(vibrant + half3(fresnel * 0.16), 0.0h, 1.0h);
        return half4(finalRgb, centerCol.a);
    }
"""

/**
 * ColorOS 17 Reflective Liquid Glass container powered by native Android 13–17 SDF AGSL
 * RuntimeShader + hardware RenderEffect blur & edge refraction when Liquid Glass is ON,
 * falling back cleanly to precision matte acrylic for Leica Classic, Pitch Black OLED,
 * or Liquid Glass OFF.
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
    val density = LocalDensity.current
    val cornerPx = with(density) { cornerRadius.toPx() }
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (accentBorder) {
        Brush.linearGradient(
            listOf(
                palette.accent.copy(alpha = 0.92f),
                Color.White.copy(alpha = 0.42f),
                palette.secondaryAccent.copy(alpha = 0.72f)
            )
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = if (palette.useGlassBlur) 0.44f else 0.18f),
                palette.borderSpecular,
                Color.White.copy(alpha = 0.07f),
                Color.White.copy(alpha = if (palette.useGlassBlur) 0.20f else 0.08f)
            )
        )
    }

    var boxRootPos by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(Size.Zero) }

    val glassRenderEffect = remember(palette.useGlassBlur, boxSize, cornerPx) {
        if (!palette.useGlassBlur || boxSize.width < 2f || boxSize.height < 2f) {
            null
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val blur = AndroidRenderEffect.createBlurEffect(24f, 24f, AndroidShader.TileMode.CLAMP)
                val shader = RuntimeShader(STARLIGHT_LIQUID_GLASS_AGSL).apply {
                    setFloatUniform("resolution", boxSize.width, boxSize.height)
                    setFloatUniform("cornerPx", cornerPx)
                }
                val refract = AndroidRenderEffect.createRuntimeShaderEffect(shader, "content")
                AndroidRenderEffect.createChainEffect(refract, blur).asComposeRenderEffect()
            } catch (_: Throwable) {
                AndroidRenderEffect.createBlurEffect(20f, 20f, AndroidShader.TileMode.CLAMP).asComposeRenderEffect()
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AndroidRenderEffect.createBlurEffect(20f, 20f, AndroidShader.TileMode.CLAMP).asComposeRenderEffect()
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
            .border(width = 0.95.dp, brush = borderBrush, shape = shape),
        contentAlignment = contentAlignment
    ) {
        // Background glass layer (refracted + blurred backdrop + liquid tint)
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
                            if (palette.useGlassBlur) palette.surfaceGlass.copy(alpha = (palette.surfaceGlass.alpha * 0.68f).coerceIn(0.24f, 0.72f))
                            else palette.surfaceGlass,
                            palette.surfaceGlass.copy(alpha = (palette.surfaceGlass.alpha * 0.88f).coerceIn(0.36f, 0.96f))
                        )
                    )
                )
        )
        // Top specular liquid glass reflection sheen
        if (palette.useGlassBlur) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = 0.18f),
                            0.28f to Color.White.copy(alpha = 0.03f),
                            0.72f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.14f)
                        )
                    )
            )
        }
        // Foreground content remains razor-sharp
        content()
    }
}

/**
 * Precision Machined Leica × ColorOS 17 Mechanical Shutter Button:
 * Knurled metallic outer ring, animated spring press feedback, glowing accent halo,
 * live pulsing video record progress ring, and cinema MM:SS timer readout.
 */
@Composable
fun LeicaMechanicalShutterButton(
    isRecording: Boolean,
    isLiveMode: Boolean,
    isLiveActive: Boolean,
    isVideoLike: Boolean,
    recordingSeconds: Int,
    shutterStyle: ShutterStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStarlightPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "shutter_scale"
    )
    val pulseTransition = rememberInfiniteTransition(label = "record_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse_alpha"
    )

    val outerRingColor = when {
        isRecording || isLiveActive -> palette.dangerRed.copy(alpha = pulseAlpha)
        isLiveMode -> palette.secondaryAccent
        else -> palette.accent
    }
    val innerColor = when {
        isLiveMode -> if (isLiveActive) palette.dangerRed else palette.secondaryAccent
        isVideoLike -> palette.dangerRed
        shutterStyle == ShutterStyle.RED_DOT -> palette.accent
        else -> Color(0xFFF8FAFC)
    }
    val innerSize by animateFloatAsState(
        targetValue = if (isRecording) 34f else 62f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "inner_size"
    )
    val innerCorner by animateFloatAsState(
        targetValue = if (isRecording || shutterStyle == ShutterStyle.CINEMA_SQUARE) 12f else 31f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "inner_corner"
    )

    Box(
        modifier = modifier
            .size(84.dp)
            .scale(scale)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .testTag("shutter_button"),
        contentAlignment = Alignment.Center
    ) {
        // Machined knurled metallic bezel + specular ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.47f
            // Subtle outer optical glow
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(outerRingColor.copy(alpha = 0.22f), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.5f
                ),
                radius = size.minDimension * 0.5f
            )
            // Outer anodized ring
            drawCircle(
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.65f),
                        outerRingColor,
                        Color.White.copy(alpha = 0.25f)
                    )
                ),
                radius = r,
                style = Stroke(width = 3.2.dp.toPx())
            )
            // 24 fine machined knurl ticks around outer bezel
            for (i in 0 until 24) {
                val a = (i * 15.0) * PI / 180.0
                val p1 = Offset(center.x + (cos(a) * (r - 2.dp.toPx())).toFloat(), center.y + (sin(a) * (r - 2.dp.toPx())).toFloat())
                val p2 = Offset(center.x + (cos(a) * (r + 1.2.dp.toPx())).toFloat(), center.y + (sin(a) * (r + 1.2.dp.toPx())).toFloat())
                drawLine(Color.White.copy(alpha = 0.28f), p1, p2, strokeWidth = 1.dp.toPx())
            }
            // Recessed dark shutter well
            drawCircle(
                color = Color(0xCC06080C),
                radius = r - 3.dp.toPx()
            )
        }

        // Tactile inner shutter cap
        Box(
            modifier = Modifier
                .size(innerSize.dp)
                .clip(RoundedCornerShape(innerCorner.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            innerColor,
                            innerColor.copy(alpha = 0.86f)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(innerCorner.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isRecording) {
                Text(
                    text = String.format(Locale.US, "%02d:%02d", recordingSeconds / 60, recordingSeconds % 60),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            } else if (shutterStyle == ShutterStyle.CLASSIC_RING || shutterStyle == ShutterStyle.LIQUID_ORB) {
                // Signature Leica center precision micro-dot
                Box(
                    modifier = Modifier
                        .size(if (isVideoLike) 12.dp else 9.dp)
                        .clip(CircleShape)
                        .background(if (isVideoLike) Color.White else palette.accent)
                )
            }
        }
    }
}

/**
 * Flagship ColorOS 17 / Leica Curved Focal-Length Zoom Capsule:
 * Displays optical ruler ticks, zoom multiplier pills (0.6× to 30×), and live
 * 35mm-equivalent focal length readout (e.g., 15mm, 24mm, 48mm, 75mm, 120mm, 240mm).
 */
@Composable
fun CurvedFocalZoomWheel(
    zoomRatio: Float,
    maxElectronicZoom: Float,
    backdrop: Backdrop?,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStarlightPalette.current
    val zoomStops = remember(maxElectronicZoom) {
        buildList {
            add(0.6f); add(1.0f); add(2.0f); add(3.2f); add(5.0f); add(10.0f)
            if (maxElectronicZoom >= 20f) add(20.0f)
            if (maxElectronicZoom >= 30f) add(30.0f)
        }
    }
    val eqMm = (24f * zoomRatio).roundToInt().coerceIn(14, 720)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // Precision Leica focal-length millimeter optical indicator
        Text(
            text = "${eqMm}mm · ${String.format(Locale.US, "%.1f", zoomRatio)}×",
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = palette.textPrimary.copy(alpha = 0.88f)
        )

        StarlightGlassBox(backdrop = backdrop, cornerRadius = 999.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Fine optical ruler tick marks along top curve of capsule
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(5.dp)
                        .padding(top = 2.dp)
                ) {
                    val ticks = 21
                    for (i in 0 until ticks) {
                        val x = size.width * i / (ticks - 1f)
                        val isMajor = i % 5 == 0
                        drawLine(
                            color = if (isMajor) palette.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.25f),
                            start = Offset(x, 0f),
                            end = Offset(x, if (isMajor) size.height else size.height * 0.55f),
                            strokeWidth = if (isMajor) 1.4f else 0.9f
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    zoomStops.forEach { z ->
                        val active = abs(zoomRatio - z) < 0.25f
                        val label = if (z == z.toInt().toFloat()) "${z.toInt()}×" else "${z}×"
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (active) Brush.horizontalGradient(listOf(palette.accent, palette.accent.copy(alpha = 0.82f)))
                                    else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                )
                                .border(
                                    width = if (active) 0.8.dp else 0.dp,
                                    color = if (active) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onSelectZoom(z) }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = label,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) Color.White else palette.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Animated Leica Optical AF/AE Tap-to-Focus Reticle with spring lock-in and corner ticks.
 */
@Composable
fun OpticalTapFocusReticle(
    focusOffset: Offset?,
    onExpired: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    val scale = remember { Animatable(1.45f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(focusOffset) {
        if (focusOffset == null) return@LaunchedEffect
        scale.snapTo(1.45f)
        alpha.snapTo(1f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        delay(1250L)
        alpha.animateTo(0f, tween(320))
        onExpired()
    }

    if (focusOffset == null || alpha.value <= 0.01f) return
    val sizePx = with(LocalDensity.current) { 74.dp.toPx() }

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (focusOffset.x - sizePx * 0.5f).roundToInt(),
                    (focusOffset.y - sizePx * 0.5f).roundToInt()
                )
            }
            .size(74.dp)
            .scale(scale.value)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val col = palette.accent.copy(alpha = alpha.value)
            val corner = 14.dp.toPx()
            val stroke = 2.dp.toPx()
            // Outer rounded reticle
            drawRoundRect(
                color = col.copy(alpha = alpha.value * 0.85f),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = stroke)
            )
            // Center optical crosshair ticks
            val c = center
            drawLine(col, Offset(c.x - 6.dp.toPx(), c.y), Offset(c.x + 6.dp.toPx(), c.y), 1.4.dp.toPx())
            drawLine(col, Offset(c.x, c.y - 6.dp.toPx()), Offset(c.x, c.y + 6.dp.toPx()), 1.4.dp.toPx())
            // Side focus bracket pips
            drawLine(Color.White.copy(alpha = alpha.value * 0.9f), Offset(0f, c.y), Offset(corner * 0.45f, c.y), stroke)
            drawLine(Color.White.copy(alpha = alpha.value * 0.9f), Offset(size.width - corner * 0.45f, c.y), Offset(size.width, c.y), stroke)
        }
    }
}

/**
 * Flagship Animated Optical Stage shown while Camera permission is awaiting approval
 * (gives the Google AI Studio streaming emulator a stunning Leica Liquid Glass first impression).
 */
@Composable
fun StarlightStudioPermissionStage(
    detectedSensorLabel: String,
    onGrantPermissions: () -> Unit,
    onOpenStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStarlightPalette.current
    val inf = rememberInfiniteTransition(label = "optical_bokeh")
    val drift by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "bokeh_drift"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    listOf(
                        Color(0xFF131B2B),
                        palette.canvasBackground,
                        Color(0xFF030407)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Atmospheric optical lens rings & ambient cyan/crimson bokeh orbs
        Canvas(modifier = Modifier.fillMaxSize()) {
            val ox1 = center.x + cos(drift) * size.width * 0.22f
            val oy1 = center.y * 0.65f + sin(drift) * size.height * 0.08f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(palette.accent.copy(alpha = 0.24f), Color.Transparent),
                    center = Offset(ox1, oy1),
                    radius = size.minDimension * 0.46f
                ),
                center = Offset(ox1, oy1),
                radius = size.minDimension * 0.46f
            )
            val ox2 = center.x - sin(drift * 0.8f) * size.width * 0.24f
            val oy2 = center.y * 1.25f + cos(drift * 0.8f) * size.height * 0.08f
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(palette.secondaryAccent.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(ox2, oy2),
                    radius = size.minDimension * 0.42f
                ),
                center = Offset(ox2, oy2),
                radius = size.minDimension * 0.42f
            )
            // Precision machined concentric lens calibration rings
            val r = size.minDimension * 0.36f
            drawCircle(Color.White.copy(alpha = 0.06f), radius = r, style = Stroke(1.5f))
            drawCircle(Color.White.copy(alpha = 0.04f), radius = r * 1.32f, style = Stroke(1.2f))
            drawCircle(palette.accent.copy(alpha = 0.14f), radius = r * 0.72f, style = Stroke(1.2f))
        }

        StarlightGlassBox(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            cornerRadius = 28.dp,
            accentBorder = true
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Leica Precision Emblem
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(Color(0xFF1F242E), Color(0xFF0A0C10)))
                        )
                        .border(1.5.dp, palette.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CameraAlt,
                        contentDescription = "Starlight Camera Optical Engine",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                    )
                }

                Text(
                    text = "STARLIGHT CAMERA",
                    fontFamily = SpaceGroteskFontFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.4.sp,
                    color = palette.textPrimary
                )
                Text(
                    text = "COLOROS 17 LIQUID GLASS · $detectedSensorLabel HAL",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    color = palette.secondaryAccent
                )
                Text(
                    text = "Enable Camera & Microphone to launch the live GLES3 Leica viewfinder, 3D AR Studio, StarUpscale GPU engine, and Camera-Only LAN Live Stream.",
                    color = palette.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(4.dp))

                Button(
                    onClick = onGrantPermissions,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("grant_camera_button")
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Activate Optical Viewfinder", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceCard)
                        .border(1.dp, palette.borderSpecular, RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenStudio),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Starlight Studio & Gallery", color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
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
                    horizontal = if (settings.telemetryShape == TelemetryShape.COMPACT) 9.dp else 13.dp,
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
        aperture.animateTo(1f, tween(durationMillis = 780, easing = FastOutSlowInEasing))
        delay(220L)
        alpha.animateTo(0f, tween(durationMillis = 340))
        onFinished()
    }

    if (!visible || alpha.value <= 0.01f) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF04060A).copy(alpha = alpha.value)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(220.dp)) {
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
                    color = Color.White.copy(alpha = 0.58f * alpha.value),
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = 3.2f
                )
            }
            // Signature Leica precision dot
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
                fontSize = 21.sp,
                letterSpacing = 4.5.sp,
                color = Color.White.copy(alpha = alpha.value)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "COLOROS 17 LIQUID GLASS · SWEET / SWEETIN",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                letterSpacing = 1.6.sp,
                color = palette.accent.copy(alpha = alpha.value)
            )
        }
    }
}
