package com.starlight.camera.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.starlight.camera.StarlightProcessingBar
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.FlashOption
import com.starlight.camera.viewmodel.LensProfile
import com.starlight.camera.viewmodel.StarlightUiState

@Composable
fun TelemetryGlassPill(
    telemetry: DeviceTelemetry,
    glassEnabled: Boolean,
    isProcessingSr: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "orb")
    val pulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isProcessingSr) 550 else 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbPulse"
    )

    val bgBrush = if (glassEnabled) {
        Brush.horizontalGradient(
            colors = listOf(
                Color(0xCC121723),
                Color(0xB81D2538),
                Color(0xCC121723)
            )
        )
    } else {
        Brush.horizontalGradient(listOf(Color(0xE614161B), Color(0xE614161B)))
    }

    Row(
        modifier = modifier
            .testTag("telemetry_pill")
            .clip(CircleShape)
            .background(bgBrush)
            .border(
                width = 1.dp,
                color = if (isProcessingSr) StarlightColors.StarlightCyan.copy(alpha = 0.7f)
                else StarlightColors.GlassBorder,
                shape = CircleShape
            )
            .padding(horizontal = 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                    if (isProcessingSr) StarlightColors.StarlightCyan
                    else StarlightColors.TelemetryCpu
                )
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = StarlightColors.TelemetryCpu)) {
                    append("CPU ${telemetry.cpuPercent}%")
                }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryGpu)) {
                    append("GPU ${telemetry.gpuPercent}%")
                }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryMem)) {
                    append("MEM ${telemetry.memPercent}%")
                }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryBat)) {
                    append("BAT ${telemetry.batteryPercent}% ${telemetry.batteryTempC}C")
                }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryFree)) {
                    append("FREE ${telemetry.freeStorageGb}G")
                }
            },
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StarlightUpscaleChip(
    enabled: Boolean,
    isVideoMode: Boolean,
    scaleFactor: Int,
    isProcessing: Boolean,
    glassEnabled: Boolean,
    onTap: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val chipScale by animateFloatAsState(
        targetValue = if (isProcessing) 1.07f else 1.0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 320f),
        label = "chipScale"
    )
    val bgColor = when {
        enabled -> StarlightColors.StarlightCyan
        glassEnabled -> StarlightColors.GlassSurface
        else -> Color(0xCC1B202B)
    }
    val borderColor = if (enabled) Color(0xFFCCF5FF) else StarlightColors.GlassBorder
    val contentColor = if (enabled) StarlightColors.OnStarlightCyan else StarlightColors.TextPrimary
    val badgeText = if (isVideoMode) "V${scaleFactor}x" else "UP ${scaleFactor}x"
    val cdText = if (enabled) {
        "Starlight auto upscale on, $badgeText. Tap to turn off, hold to process last capture."
    } else {
        "Starlight auto upscale off. Tap to turn on, hold to process last capture."
    }

    Box(
        modifier = modifier
            .testTag("upscale_chip_button")
            .size(56.dp)
            .scale(chipScale)
            .clip(CircleShape)
            .background(bgColor)
            .border(width = if (enabled) 2.dp else 1.dp, color = borderColor, shape = CircleShape)
            .semantics { contentDescription = cdText }
            .combinedClickable(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onTap()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onHold()
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "✦",
                color = contentColor,
                fontSize = 15.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = badgeText,
                color = contentColor,
                fontFamily = SpaceGroteskFamily,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Embeds the repository's authentic StarlightProcessingBar Java custom View
 * (animated rainbow shader glow bar) directly into Compose.
 */
@Composable
fun StarlightRainbowBar(
    isRunning: Boolean,
    progress: Int,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isRunning,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(260)),
        modifier = modifier
    ) {
        AndroidView(
            factory = { ctx ->
                StarlightProcessingBar(ctx).apply {
                    setRunning(isRunning)
                    setProgress(progress.coerceAtLeast(10))
                }
            },
            update = { view ->
                view.setRunning(isRunning)
                view.setProgress(progress.coerceAtLeast(10))
            },
            modifier = Modifier
                .testTag("starlight_processing_bar")
                .fillMaxWidth()
                .height(6.dp)
        )
    }
}

@Composable
fun LiquidGlassQuickDrawer(
    visible: Boolean,
    state: StarlightUiState,
    onDismiss: () -> Unit,
    onToggleOverlay: () -> Unit,
    onCycleStab: () -> Unit,
    onToggleHdr: () -> Unit,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectLens: (LensProfile) -> Unit,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.78f)),
        exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.95f),
        modifier = modifier
    ) {
        val bg = if (state.settings.glassUi) Color(0xE6141926) else Color(0xF515181F)
        Column(
            modifier = Modifier
                .testTag("liquid_glass_drawer")
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(bg)
                .border(1.dp, StarlightColors.GlassBorder, RoundedCornerShape(28.dp))
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(StarlightColors.StarlightCyan)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "STARLIGHT",
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 2.sp,
                            color = StarlightColors.TextPrimary
                        )
                    }
                    Text(
                        text = "LIQUID GLASS · vMax .51",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        letterSpacing = 1.8.sp,
                        color = StarlightColors.Periwinkle
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .testTag("drawer_close_button")
                        .size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close quick controls",
                        tint = StarlightColors.TextPrimary
                    )
                }
            }

            HorizontalDivider(
                color = StarlightColors.DividerSubtle,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            DrawerSectionLabel("QUICK CONTROLS")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DrawerChip(
                    label = if (state.settings.cpuGpuOverlay) "OVERLAY ON" else "OVERLAY",
                    active = state.settings.cpuGpuOverlay,
                    onClick = onToggleOverlay,
                    modifier = Modifier.weight(1f).testTag("drawer_overlay_chip")
                )
                DrawerChip(
                    label = "STAB ${state.settings.videoStabilization.name.replace("_", "+")}",
                    active = state.settings.videoStabilization.key != "0",
                    onClick = onCycleStab,
                    modifier = Modifier.weight(1f).testTag("drawer_stab_chip")
                )
                DrawerChip(
                    label = if (state.hdrNetEnabled) "HDR+ ON" else "HDR+ OFF",
                    active = state.hdrNetEnabled,
                    onClick = onToggleHdr,
                    modifier = Modifier.weight(1f).testTag("drawer_hdr_chip")
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                DrawerChip(
                    label = "FLASH ${state.flashOption.label}",
                    active = state.flashOption != FlashOption.OFF,
                    onClick = onCycleFlash,
                    modifier = Modifier.weight(1f).testTag("drawer_flash_chip")
                )
                DrawerChip(
                    label = if (state.timerSeconds == 0) "TIMER OFF" else "TIMER ${state.timerSeconds}s",
                    active = state.timerSeconds > 0,
                    onClick = onCycleTimer,
                    modifier = Modifier.weight(1f).testTag("drawer_timer_chip")
                )
                DrawerChip(
                    label = "SETTINGS",
                    active = false,
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f).testTag("drawer_settings_chip")
                )
            }

            DrawerSectionLabel("SENSOR PROFILE")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                LensProfile.entries.forEach { profile ->
                    DrawerChip(
                        label = profile.label,
                        active = state.lensProfile == profile,
                        onClick = { onSelectLens(profile) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            DrawerSectionLabel("ZOOM")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf(0.6f, 1.0f, 2.0f, 5.0f, 10.0f).forEach { z ->
                    val label = if (z == 0.6f) "0.6" else "${z.toInt()}x"
                    DrawerChip(
                        label = label,
                        active = kotlin.math.abs(state.zoomRatio - z) < 0.15f,
                        onClick = { onSelectZoom(z) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerSectionLabel(text: String) {
    Text(
        text = text,
        fontFamily = JetBrainsMonoFamily,
        fontSize = 9.sp,
        letterSpacing = 1.6.sp,
        color = StarlightColors.TextSecondary,
        modifier = Modifier.padding(top = 10.dp, bottom = 5.dp)
    )
}

@Composable
private fun DrawerChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (active) StarlightColors.Periwinkle else Color(0x80242A3B))
            .border(
                1.dp,
                if (active) StarlightColors.Periwinkle else StarlightColors.GlassBorder,
                RoundedCornerShape(19.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) StarlightColors.OnPeriwinkle else StarlightColors.TextPrimary,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}
