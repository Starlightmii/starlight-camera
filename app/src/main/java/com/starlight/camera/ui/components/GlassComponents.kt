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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FilterFrames
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Panorama
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Streetview
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.starlight.camera.R
import com.starlight.camera.StarlightProcessingBar
import com.starlight.camera.data.DeviceTelemetry
import com.starlight.camera.data.LeicaStyle
import com.starlight.camera.data.LiveStreamStats
import com.starlight.camera.data.StreamTransportMode
import com.starlight.camera.data.VideoFovAlignment
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.PlusJakartaSansFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.CaptureMode
import com.starlight.camera.viewmodel.StarlightUiState

/**
 * ColorOS 17 "Living Flow" soft liquid glass surface modifier.
 * Uses layered translucent acrylic gradients, top-edge specular sheen,
 * and a luminous hairline rim driven live by glassIntensity.
 */
fun Modifier.liquidGlassSurface(
    enabled: Boolean,
    intensity: Float,
    shape: Shape = RoundedCornerShape(24.dp),
    accentBorder: Color = StarlightColors.LuminousCyan
): Modifier {
    val bgBrush = if (enabled) {
        Brush.verticalGradient(
            colors = listOf(
                StarlightColors.glassTop(intensity),
                StarlightColors.glassBottom(intensity)
            )
        )
    } else {
        Brush.verticalGradient(listOf(Color(0xEB10141C), Color(0xEB0B0E14)))
    }
    val rimBrush = Brush.verticalGradient(
        colors = listOf(
            if (enabled) StarlightColors.glassRimTop(intensity) else Color(0x28FFFFFF),
            accentBorder.copy(alpha = if (enabled) 0.16f * intensity.coerceIn(0.4f, 1.2f) else 0.08f)
        )
    )
    return this
        .clip(shape)
        .background(bgBrush)
        .drawBehind {
            if (enabled) {
                // Soft top specular acrylic sheen
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.White.copy(alpha = (0.10f * intensity).coerceIn(0.03f, 0.16f)),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = size.height * 0.52f
                    )
                )
            }
        }
        .border(width = 1.dp, brush = rimBrush, shape = shape)
}

/**
 * Native top-bar Leica (Vibrant / Authentic) + Star (✦) StarUpscale pair for photo modes ONLY.
 * Zero floating viewfinder rail — lives right inside MIUI Camera's top toolbar.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopBarLeicaAndStarPair(
    leicaStyle: LeicaStyle,
    showStarButton: Boolean,
    starAutoEnabled: Boolean,
    scaleFactor: Int,
    glassEnabled: Boolean,
    glassIntensity: Float,
    counterGlow: Boolean,
    springMotion: Boolean,
    onToggleLeica: () -> Unit,
    onTapStar: () -> Unit,
    onHoldStar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val leicaInteraction = remember { MutableInteractionSource() }
    val leicaPressed by leicaInteraction.collectIsPressedAsState()
    val leicaScale by animateFloatAsState(
        targetValue = if (leicaPressed && springMotion) 0.91f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "leicaScale"
    )

    val starInteraction = remember { MutableInteractionSource() }
    val starPressed by starInteraction.collectIsPressedAsState()
    val starScale by animateFloatAsState(
        targetValue = if (starPressed && springMotion) 0.88f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 440f),
        label = "starScale"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Leica Vibrant / Authentic native top pill
        val leicaCd = stringResource(R.string.cd_leica)
        Row(
            modifier = Modifier
                .testTag("top_leica_button")
                .scale(leicaScale)
                .height(36.dp)
                .liquidGlassSurface(
                    enabled = glassEnabled,
                    intensity = glassIntensity,
                    shape = CircleShape,
                    accentBorder = StarlightColors.LeicaCrimson
                )
                .drawBehind {
                    if (counterGlow && leicaPressed) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(StarlightColors.LeicaCrimson.copy(alpha = 0.36f), Color.Transparent),
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = size.maxDimension * 0.75f
                            )
                        )
                    }
                }
                .semantics { contentDescription = leicaCd }
                .clickable(
                    interactionSource = leicaInteraction,
                    indication = null
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleLeica()
                }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(StarlightColors.LeicaCrimson)
            )
            Text(
                text = "Leica",
                fontFamily = SpaceGroteskFamily,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                color = StarlightColors.TextPrimary
            )
            Text(
                text = leicaStyle.shortLabel,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 9.5.sp,
                color = if (leicaStyle == LeicaStyle.VIBRANT) StarlightColors.ChampagneGold else StarlightColors.TextSecondary
            )
        }

        // Compact native Star (✦) StarUpscale icon right beside Leica (Photo modes ONLY)
        if (showStarButton) {
            val starCd = stringResource(R.string.cd_star_upscale)
            Box(
                modifier = Modifier
                    .testTag("top_star_upscale_button")
                    .scale(starScale)
                    .size(36.dp)
                    .clip(CircleShape)
                    .then(
                        if (starAutoEnabled) {
                            Modifier
                                .background(
                                    Brush.verticalGradient(
                                        listOf(StarlightColors.LuminousCyan, Color(0xFF4FB6E8))
                                    )
                                )
                                .border(1.dp, Color(0x99FFFFFF), CircleShape)
                        } else {
                            Modifier.liquidGlassSurface(
                                enabled = glassEnabled,
                                intensity = glassIntensity,
                                shape = CircleShape,
                                accentBorder = StarlightColors.LuminousCyan
                            )
                        }
                    )
                    .drawBehind {
                        if (counterGlow && (starPressed || starAutoEnabled)) {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        StarlightColors.LuminousCyan.copy(alpha = if (starPressed) 0.48f else 0.22f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width / 2f, size.height / 2f),
                                    radius = size.maxDimension * 0.85f
                                )
                            )
                        }
                    }
                    .semantics { contentDescription = "$starCd (${scaleFactor}x)" }
                    .combinedClickable(
                        interactionSource = starInteraction,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTapStar()
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onHoldStar()
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "✦",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (starAutoEnabled) StarlightColors.OnLuminousCyan else StarlightColors.TextPrimary
                )
            }
        }
    }
}

/**
 * Native expandable Video Submenu tray containing Resolution, FPS, Steady EIS,
 * Oplus 1x FOV alignment, and the Video SR toggle (Tap = ON/OFF, Hold = enhance last video).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoSubmenuTray(
    visible: Boolean,
    state: StarlightUiState,
    onToggleResolution: () -> Unit,
    onToggleFps: () -> Unit,
    onCycleStab: () -> Unit,
    onToggleFov: () -> Unit,
    onTapVideoSr: () -> Unit,
    onHoldVideoSr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + expandVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f)),
        exit = fadeOut(tween(140)) + shrinkVertically(tween(160)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .testTag("video_submenu_tray")
                .fillMaxWidth()
                .liquidGlassSurface(
                    enabled = state.settings.glassUi,
                    intensity = state.settings.glassIntensity,
                    shape = RoundedCornerShape(22.dp)
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SubmenuPill(
                    label = if (state.videoResolution4k) "4K UHD" else "1080p",
                    active = state.videoResolution4k,
                    onClick = onToggleResolution,
                    modifier = Modifier.weight(1f).testTag("video_sub_res")
                )
                SubmenuPill(
                    label = "${state.videoFps} FPS",
                    active = state.videoFps == 60,
                    onClick = onToggleFps,
                    modifier = Modifier.weight(1f).testTag("video_sub_fps")
                )
                SubmenuPill(
                    label = when (state.settings.videoStabilization) {
                        VideoStabilizationMode.OFF -> "Steady OFF"
                        VideoStabilizationMode.EIS -> "Steady EIS"
                        VideoStabilizationMode.EIS_OIS -> "Steady Pro"
                    },
                    active = state.settings.videoStabilization != VideoStabilizationMode.OFF,
                    onClick = onCycleStab,
                    modifier = Modifier.weight(1.25f).testTag("video_sub_stab")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SubmenuPill(
                    label = if (state.settings.videoFovAlignment == VideoFovAlignment.OPLUS_MATCH) {
                        "1x FOV: Oplus Match"
                    } else {
                        "1x FOV: Native"
                    },
                    active = state.settings.videoFovAlignment == VideoFovAlignment.OPLUS_MATCH,
                    onClick = onToggleFov,
                    modifier = Modifier.weight(1.3f).testTag("video_sub_fov")
                )

                // Video SR button inside Video Submenu (Tap = ON/OFF, Hold = enhance last video)
                val srActive = state.settings.autoUpscaleVideo && !state.settings.potatoMode
                val srCd = stringResource(R.string.cd_video_sr)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("video_submenu_sr_button")
                        .height(38.dp)
                        .clip(RoundedCornerShape(19.dp))
                        .background(
                            if (srActive) StarlightColors.LuminousCyan
                            else Color(0x661C2738)
                        )
                        .border(
                            1.dp,
                            if (srActive) Color(0xB3FFFFFF) else StarlightColors.GlassBorderCyan,
                            RoundedCornerShape(19.dp)
                        )
                        .semantics { contentDescription = srCd }
                        .combinedClickable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTapVideoSr()
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onHoldVideoSr()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (srActive) "✦ SR ON (${state.settings.upscaleScale}x)" else "✦ SR · Hold",
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (srActive) StarlightColors.OnLuminousCyan else StarlightColors.TextPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SubmenuPill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (active) Color(0x3D7CE0FF) else Color(0x52161E2B))
            .border(
                1.dp,
                if (active) StarlightColors.LuminousCyan.copy(alpha = 0.7f) else StarlightColors.GlassBorder,
                RoundedCornerShape(19.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = SpaceGroteskFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) StarlightColors.LuminousCyan else StarlightColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Native Live Stream mode studio bar (rebuilt from MIUI Assist Cam / Friend Mode).
 * Displays transport mode (Local LAN / Online / Dual), copyable URL, viewer count,
 * live bitrate/FPS, and quick link to Main Camera Settings.
 */
@Composable
fun AssistLiveModeHud(
    stats: LiveStreamStats,
    transport: StreamTransportMode,
    port: Int,
    authEnabled: Boolean,
    remoteApiEnabled: Boolean,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onCopyUrl: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayUrl = stats.localUrl.ifEmpty { "http://${com.starlight.camera.data.LiveStreamEngine.localIp()}:$port/" }
    val pulseAnim = rememberInfiniteTransition(label = "liveDot")
    val dotAlpha by pulseAnim.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "liveDotAlpha"
    )

    Column(
        modifier = modifier
            .testTag("assist_live_hud")
            .fillMaxWidth()
            .liquidGlassSurface(
                enabled = glassEnabled,
                intensity = glassIntensity,
                shape = RoundedCornerShape(22.dp),
                accentBorder = if (stats.isLive) StarlightColors.LeicaCrimson else StarlightColors.LuminousCyan
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(
                            if (stats.isLive) StarlightColors.LeicaCrimson.copy(alpha = dotAlpha)
                            else StarlightColors.TextSecondary.copy(alpha = 0.5f)
                        )
                )
                Text(
                    text = if (stats.isLive) "LIVE · ASSIST CAM" else "ASSIST LIVE READY",
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp,
                    color = StarlightColors.TextPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x337CE0FF))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = when (transport) {
                            StreamTransportMode.LOCAL_LAN -> "LAN"
                            StreamTransportMode.ONLINE_RTMP -> "ONLINE"
                            StreamTransportMode.DUAL -> "LAN + ONLINE"
                        },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StarlightColors.LuminousCyan
                    )
                }
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.size(34.dp).testTag("live_hud_settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Configure Live Stream in Main Camera Settings",
                    tint = StarlightColors.LuminousCyan,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x52050A12))
                .clickable { onCopyUrl(displayUrl) }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = displayUrl,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.5.sp,
                color = StarlightColors.LuminousCyan,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy Live Stream URL",
                tint = StarlightColors.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (stats.isLive) {
                    "${stats.viewerCount} viewer(s) · ${stats.fps} fps · ${stats.bitrateKbps} kbps"
                } else {
                    "Auth: ${if (authEnabled) "Login" else "Open"} · Remote API: ${if (remoteApiEnabled) "ON" else "OFF"}"
                },
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.sp,
                color = StarlightColors.TextSecondary
            )
            if (transport != StreamTransportMode.LOCAL_LAN) {
                Text(
                    text = stats.onlineState,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    color = StarlightColors.ChampagneGold
                )
            }
        }
    }
}

/**
 * ColorOS 17 Liquid Glass Camera Modes Drawer (Supermoon, Movie Effects, Live Stream,
 * 108MP/64MP, Street, Vlog, Dual Video, Clone, Panorama, Document, Pro).
 */
@Composable
fun LiquidGlassModesDrawer(
    visible: Boolean,
    selectedMode: CaptureMode,
    highResLabel: String,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onSelectMode: (CaptureMode) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.76f, stiffness = 360f)),
        exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.95f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .testTag("modes_drawer_sheet")
                .fillMaxWidth()
                .liquidGlassSurface(
                    enabled = glassEnabled,
                    intensity = (glassIntensity + 0.12f).coerceAtMost(1.25f),
                    shape = RoundedCornerShape(28.dp)
                )
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "CAMERA MODES",
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        letterSpacing = 1.6.sp,
                        color = StarlightColors.TextPrimary
                    )
                    Text(
                        text = "MIUI 6.1 · Assist Cam Live · Credits: Starlight",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.5.sp,
                        color = StarlightColors.TextSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(44.dp).testTag("modes_drawer_close")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close camera modes",
                        tint = StarlightColors.TextPrimary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(330.dp)
            ) {
                items(CaptureMode.entries) { mode ->
                    val active = mode == selectedMode
                    val displayLabel = if (mode == CaptureMode.ULTRA_RES) highResLabel else mode.label
                    val isLive = mode == CaptureMode.LIVE_STREAM
                    Column(
                        modifier = Modifier
                            .testTag("mode_tile_${mode.name.lowercase()}")
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                when {
                                    active -> Color(0x477CE0FF)
                                    isLive -> Color(0x2EE53935)
                                    else -> Color(0x40182230)
                                }
                            )
                            .border(
                                1.dp,
                                when {
                                    active -> StarlightColors.LuminousCyan
                                    isLive -> StarlightColors.LeicaCrimson.copy(alpha = 0.65f)
                                    else -> StarlightColors.GlassBorder
                                },
                                RoundedCornerShape(18.dp)
                            )
                            .clickable { onSelectMode(mode) }
                            .padding(vertical = 12.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = modeIcon(mode),
                            contentDescription = displayLabel,
                            tint = when {
                                active -> StarlightColors.LuminousCyan
                                isLive -> StarlightColors.LeicaCrimson
                                else -> StarlightColors.TextPrimary
                            },
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = displayLabel,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            color = StarlightColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        if (isLive) {
                            Text(
                                text = "Assist Cam",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 8.5.sp,
                                color = StarlightColors.ChampagneGold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun modeIcon(mode: CaptureMode): ImageVector = when (mode) {
    CaptureMode.PRO -> Icons.Rounded.Tune
    CaptureMode.PORTRAIT -> Icons.Rounded.Person
    CaptureMode.PHOTO -> Icons.Rounded.CameraAlt
    CaptureMode.VIDEO -> Icons.Rounded.Videocam
    CaptureMode.LIVE_STREAM -> Icons.Rounded.Sensors
    CaptureMode.NIGHT -> Icons.Rounded.NightsStay
    CaptureMode.ULTRA_RES -> Icons.Rounded.Hd
    CaptureMode.SUPERMOON -> Icons.Rounded.AutoAwesome
    CaptureMode.MOVIE_EFFECTS -> Icons.Rounded.Movie
    CaptureMode.STREET -> Icons.Rounded.Streetview
    CaptureMode.VLOG -> Icons.Rounded.SlowMotionVideo
    CaptureMode.DUAL_VIDEO -> Icons.Rounded.Cast
    CaptureMode.CLONE -> Icons.Rounded.FilterFrames
    CaptureMode.PANORAMA -> Icons.Rounded.Panorama
    CaptureMode.DOCUMENT -> Icons.Rounded.DocumentScanner
}

@Composable
fun TelemetryGlassPill(
    telemetry: DeviceTelemetry,
    glassEnabled: Boolean,
    glassIntensity: Float,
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

    Row(
        modifier = modifier
            .testTag("telemetry_pill")
            .liquidGlassSurface(
                enabled = glassEnabled,
                intensity = glassIntensity,
                shape = CircleShape,
                accentBorder = if (isProcessingSr) StarlightColors.LuminousCyan else StarlightColors.GlassBorder
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .scale(pulse)
                .clip(CircleShape)
                .background(if (isProcessingSr) StarlightColors.LuminousCyan else StarlightColors.TelemetryGpu)
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = StarlightColors.TelemetryCpu)) { append("CPU ${telemetry.cpuPercent}%") }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryGpu)) { append("GPU ${telemetry.gpuPercent}%") }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryMem)) { append("MEM ${telemetry.memPercent}%") }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryBat)) { append("${telemetry.batteryTempC}C") }
                withStyle(SpanStyle(color = StarlightColors.TextSecondary)) { append(" · ") }
                withStyle(SpanStyle(color = StarlightColors.TelemetryFree)) { append("${telemetry.freeStorageGb}G") }
            },
            fontFamily = JetBrainsMonoFamily,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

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
                .height(4.dp)
        )
    }
}
