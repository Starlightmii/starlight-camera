package com.starlight.camera.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starlight.camera.R
import com.starlight.camera.StarlightEngineBridge
import com.starlight.camera.data.DeviceSensorProfile
import com.starlight.camera.data.LeicaStyle
import com.starlight.camera.data.LiveStreamEngine
import com.starlight.camera.data.PhotoQualityPreset
import com.starlight.camera.data.StreamQualityPreset
import com.starlight.camera.data.StreamTransportMode
import com.starlight.camera.data.VideoFovAlignment
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.data.VideoUpscaleTier
import com.starlight.camera.ui.components.liquidGlassSurface
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.StarlightViewModel
import java.util.Locale

private enum class ActiveSettingsDialog {
    NONE,
    VIDEO_TIER,
    PHOTO_QUALITY,
    SCALE_FACTOR,
    STABILIZATION,
    STREAM_TRANSPORT,
    STREAM_QUALITY,
    STREAM_FPS,
    DEVICE_PROFILE,
    LEICA_STYLE,
    VIDEO_FOV,
    LIVE_NETWORK_CONFIG,
    LOGS
}

/**
 * Unified Main Camera Settings Screen — single control hub for:
 * 1. StarUpscale & Colour Science (calibrated 0.45 sharpen, 2x-4x, GPU accel)
 * 2. ColorOS 17 "Living Flow" Liquid Soft Glass (live intensity slider, Counter Glow, Spring)
 * 3. Assist Cam -> Live Stream (Local LAN + Online RTMP/Push + Optional Login + Remote API)
 * 4. MIUI Camera 6.1 ColorOS 17 (sweet/sweetin) Port Tuning & MiuiCameraDebug Console
 * Credits: Starlight.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: StarlightViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    var activeDialog by remember { mutableStateOf(ActiveSettingsDialog.NONE) }

    Scaffold(
        containerColor = StarlightColors.ObsidianSurface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = StarlightColors.ObsidianSurface,
                    titleContentColor = StarlightColors.TextPrimary,
                    navigationIconContentColor = StarlightColors.TextPrimary
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.settings_title),
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = StarlightColors.TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.settings_subtitle),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 9.5.sp,
                            color = StarlightColors.LuminousCyan
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.refreshHardwareProbe()
                            activeDialog = ActiveSettingsDialog.LOGS
                        },
                        modifier = Modifier.testTag("settings_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = "Open MiuiCameraDebug logs",
                            tint = StarlightColors.LuminousCyan
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // SECTION 1: STARUPSCALE & COLOUR SCIENCE
                item {
                    GlassSettingsCard(
                        title = "STARUPSCALE & COLOUR SCIENCE",
                        icon = Icons.Rounded.AutoAwesome,
                        glassEnabled = settings.glassUi,
                        glassIntensity = settings.glassIntensity
                    ) {
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_auto_upscale_title),
                            subtitle = stringResource(R.string.setting_auto_upscale_desc),
                            checked = settings.autoUpscalePhoto,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoUpscalePhoto = v) } },
                            tag = "switch_auto_upscale"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_auto_video_title),
                            subtitle = stringResource(R.string.setting_auto_video_desc),
                            checked = settings.autoUpscaleVideo,
                            enabled = !settings.potatoMode,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoUpscaleVideo = v) } },
                            tag = "switch_auto_video"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = stringResource(R.string.setting_scale_factor_title),
                            value = "${settings.upscaleScale}x deterministic SR",
                            onClick = { activeDialog = ActiveSettingsDialog.SCALE_FACTOR },
                            tag = "row_scale_factor"
                        )
                        SettingsDivider()
                        SettingSliderRow(
                            title = "Edge-gated sharpen strength",
                            valueText = String.format(Locale.US, "%.2f (calibrated 0.45)", settings.sharpenStrength),
                            value = settings.sharpenStrength,
                            range = 0.10f..1.00f,
                            onValueChange = { v -> viewModel.updateSettings { it.copy(sharpenStrength = v) } },
                            tag = "slider_sharpen"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Starlight / Tensei colour profile",
                            subtitle = "Balanced film colour matrix with halo-free edge unsharp",
                            checked = settings.starlightColorProfile,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(starlightColorProfile = v) } },
                            tag = "switch_color_profile"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = stringResource(R.string.setting_photo_range_title),
                            value = if (settings.potatoMode) "Potato — 2x, 16 MP, JPEG 95" else settings.photoQuality.label,
                            onClick = { activeDialog = ActiveSettingsDialog.PHOTO_QUALITY },
                            tag = "row_photo_quality"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = stringResource(R.string.setting_video_tier_title),
                            value = if (settings.potatoMode) "1080p30 (Potato cap)" else settings.videoTier.label,
                            onClick = { activeDialog = ActiveSettingsDialog.VIDEO_TIER },
                            tag = "row_video_tier"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_upscale_button_title),
                            subtitle = stringResource(R.string.setting_upscale_button_desc),
                            checked = settings.showUpscaleButton,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(showUpscaleButton = v) } },
                            tag = "switch_upscale_button"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_hw_accel_title),
                            subtitle = stringResource(R.string.setting_hw_accel_desc),
                            checked = settings.hardwareAcceleration,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(hardwareAcceleration = v) } },
                            tag = "switch_hw_accel"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_delete_original_title),
                            subtitle = stringResource(R.string.setting_delete_original_desc),
                            checked = settings.deleteOriginalAfterUpscale,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(deleteOriginalAfterUpscale = v) } },
                            tag = "switch_delete_original"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_potato_title),
                            subtitle = stringResource(R.string.setting_potato_desc),
                            checked = settings.potatoMode,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(potatoMode = v) } },
                            tag = "switch_potato_mode"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_smart_naming_title),
                            subtitle = stringResource(R.string.setting_smart_naming_desc),
                            checked = settings.smartAutoNaming,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(smartAutoNaming = v) } },
                            tag = "switch_smart_naming"
                        )
                    }
                }

                // SECTION 2: COLOROS 17 LIQUID SOFT GLASS
                item {
                    GlassSettingsCard(
                        title = "COLOROS 17 LIQUID SOFT GLASS",
                        icon = Icons.Rounded.Tune,
                        glassEnabled = settings.glassUi,
                        glassIntensity = settings.glassIntensity
                    ) {
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_glass_ui_title),
                            subtitle = stringResource(R.string.setting_glass_ui_desc),
                            checked = settings.glassUi,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(glassUi = v) } },
                            tag = "switch_glass_ui"
                        )
                        SettingsDivider()
                        SettingSliderRow(
                            title = "Liquid Glass intensity",
                            valueText = "${(settings.glassIntensity * 100).toInt()}% acrylic depth",
                            value = settings.glassIntensity,
                            range = 0.35f..1.25f,
                            onValueChange = { v -> viewModel.updateSettings { it.copy(glassIntensity = v) } },
                            tag = "slider_glass_intensity"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Luminous Counter Glow",
                            subtitle = "Touch-reactive soft light dispersion on camera controls",
                            checked = settings.luminousCounterGlow,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(luminousCounterGlow = v) } },
                            tag = "switch_counter_glow"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Fluid Spring Motion",
                            subtitle = "Elastic ColorOS 17 compression & bounce physics",
                            checked = settings.fluidSpringMotion,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(fluidSpringMotion = v) } },
                            tag = "switch_spring_motion"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = stringResource(R.string.setting_overlay_title),
                            subtitle = stringResource(R.string.setting_overlay_desc),
                            checked = settings.cpuGpuOverlay,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(cpuGpuOverlay = v) } },
                            tag = "switch_overlay"
                        )
                    }
                }

                // SECTION 3: LIVE STREAM & ASSIST CAM REMOTE CONTROL
                item {
                    GlassSettingsCard(
                        title = "LIVE STREAM · ASSIST CAM SERVER",
                        icon = Icons.Rounded.Sensors,
                        glassEnabled = settings.glassUi,
                        glassIntensity = settings.glassIntensity
                    ) {
                        SettingValueRow(
                            title = "Stream transport",
                            value = settings.streamTransport.label,
                            onClick = { activeDialog = ActiveSettingsDialog.STREAM_TRANSPORT },
                            tag = "row_stream_transport"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = "Local LAN & Online server setup",
                            value = "http://${LiveStreamEngine.localIp()}:${settings.livePort}/ · ${
                                if (settings.liveAuthEnabled) "Login ON" else "No Password"
                            }${if (settings.onlineServerUrl.isNotBlank()) " · Online Configured" else ""}",
                            onClick = { activeDialog = ActiveSettingsDialog.LIVE_NETWORK_CONFIG },
                            tag = "row_live_network_config"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Security layer (Require Login)",
                            subtitle = "Optional HTTP Basic Auth username/password; turn off for open LAN",
                            checked = settings.liveAuthEnabled,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(liveAuthEnabled = v) } },
                            tag = "switch_live_auth"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Assist Cam Remote Control API",
                            subtitle = "Remote shutter, zoom (0.6x–30x), lens switch, flash, EV & SR via HTTP",
                            checked = settings.remoteControlEnabled,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(remoteControlEnabled = v) } },
                            tag = "switch_remote_api"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = "Stream quality",
                            value = settings.streamQuality.label,
                            onClick = { activeDialog = ActiveSettingsDialog.STREAM_QUALITY },
                            tag = "row_stream_quality"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = "Target stream frame rate",
                            value = "${settings.streamFps} FPS",
                            onClick = { activeDialog = ActiveSettingsDialog.STREAM_FPS },
                            tag = "row_stream_fps"
                        )
                    }
                }

                // SECTION 4: MIUI 6.1 COLOROS 17 (SWEET / SWEETIN) PORT & DIAGNOSTICS
                item {
                    GlassSettingsCard(
                        title = "MIUI 6.1 PORT · SWEET / SWEETIN",
                        icon = Icons.Rounded.BugReport,
                        glassEnabled = settings.glassUi,
                        glassIntensity = settings.glassIntensity
                    ) {
                        SettingValueRow(
                            title = "Device sensor profile",
                            value = settings.deviceProfile.label,
                            onClick = { activeDialog = ActiveSettingsDialog.DEVICE_PROFILE },
                            tag = "row_device_profile"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = "Default Leica colour look",
                            value = settings.leicaStyle.label,
                            onClick = { activeDialog = ActiveSettingsDialog.LEICA_STYLE },
                            tag = "row_leica_style"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "Leica null-session preview guard",
                            subtitle = "Prevents white preview when vendor libmialgoengine.so is unmounted",
                            checked = settings.leicaNullSessionGuard,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(leicaNullSessionGuard = v) } },
                            tag = "switch_leica_guard"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = stringResource(R.string.setting_stab_title),
                            value = settings.videoStabilization.label,
                            onClick = { activeDialog = ActiveSettingsDialog.STABILIZATION },
                            tag = "row_stabilization"
                        )
                        SettingsDivider()
                        SettingValueRow(
                            title = "Video 1x FOV alignment",
                            value = settings.videoFovAlignment.label,
                            onClick = { activeDialog = ActiveSettingsDialog.VIDEO_FOV },
                            tag = "row_video_fov"
                        )
                        SettingsDivider()
                        SettingSwitchRow(
                            title = "MiuiCameraDebug diagnostic logger",
                            subtitle = "Structured session, containsTarget, and engine logs",
                            checked = settings.debugLoggingEnabled,
                            onCheckedChange = { v -> viewModel.updateSettings { it.copy(debugLoggingEnabled = v) } },
                            tag = "switch_debug_logs"
                        )
                    }
                }

                // HARDWARE PROBE + SELF-TEST + CREDITS
                item {
                    HardwareProbeCard(
                        report = state.hardwareReport,
                        glassEnabled = settings.glassUi,
                        glassIntensity = settings.glassIntensity,
                        onRefresh = viewModel::refreshHardwareProbe,
                        onRunSelfTest = {
                            viewModel.runDiagnosticSelfTest()
                            activeDialog = ActiveSettingsDialog.LOGS
                        }
                    )
                }

                item {
                    Text(
                        text = "Credits: Starlight · MIUI Camera 6.1 ColorOS 17 (sweet / sweetin)",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.5.sp,
                        color = StarlightColors.TextSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .testTag("settings_credits_footer")
                    )
                }
            }
        }
    }

    // DIALOGS
    when (activeDialog) {
        ActiveSettingsDialog.VIDEO_TIER -> OptionPickerDialog(
            title = stringResource(R.string.setting_video_tier_title),
            options = VideoUpscaleTier.entries.map { it to it.label },
            selected = settings.videoTier,
            onSelect = {
                viewModel.setVideoTier(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.PHOTO_QUALITY -> OptionPickerDialog(
            title = stringResource(R.string.setting_photo_range_title),
            options = PhotoQualityPreset.entries.map { it to it.label },
            selected = settings.photoQuality,
            onSelect = {
                viewModel.setPhotoQuality(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.SCALE_FACTOR -> OptionPickerDialog(
            title = stringResource(R.string.setting_scale_factor_title),
            options = listOf(
                2 to "2x — Balanced detail & speed (24 MP)",
                3 to "3x — High detail multi-step",
                4 to "4x — Maximum up to 40 MP"
            ),
            selected = settings.upscaleScale,
            onSelect = {
                viewModel.setUpscaleScale(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.STABILIZATION -> OptionPickerDialog(
            title = stringResource(R.string.setting_stab_title),
            options = VideoStabilizationMode.entries.map { it to it.label },
            selected = settings.videoStabilization,
            onSelect = {
                viewModel.setStabilization(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.STREAM_TRANSPORT -> OptionPickerDialog(
            title = "Live Stream Transport",
            options = StreamTransportMode.entries.map { it to it.label },
            selected = settings.streamTransport,
            onSelect = {
                viewModel.setStreamTransport(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.STREAM_QUALITY -> OptionPickerDialog(
            title = "Stream Quality Preset",
            options = StreamQualityPreset.entries.map { it to it.label },
            selected = settings.streamQuality,
            onSelect = {
                viewModel.setStreamQuality(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.STREAM_FPS -> OptionPickerDialog(
            title = "Target Stream FPS",
            options = listOf(15 to "15 FPS — Low bandwidth", 24 to "24 FPS — Cinema smooth", 30 to "30 FPS — High fluidity"),
            selected = settings.streamFps,
            onSelect = {
                viewModel.updateSettings { s -> s.copy(streamFps = it) }
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.DEVICE_PROFILE -> OptionPickerDialog(
            title = "Device Sensor Profile",
            options = DeviceSensorProfile.entries.map { it to it.label },
            selected = settings.deviceProfile,
            onSelect = {
                viewModel.setDeviceProfile(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.LEICA_STYLE -> OptionPickerDialog(
            title = "Leica Colour Look",
            options = LeicaStyle.entries.map { it to it.label },
            selected = settings.leicaStyle,
            onSelect = {
                viewModel.updateSettings { s -> s.copy(leicaStyle = it) }
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.VIDEO_FOV -> OptionPickerDialog(
            title = "Video 1x FOV Alignment",
            options = VideoFovAlignment.entries.map { it to it.label },
            selected = settings.videoFovAlignment,
            onSelect = {
                viewModel.setVideoFovAlignment(it)
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.LIVE_NETWORK_CONFIG -> LiveNetworkConfigDialog(
            initialPort = settings.livePort,
            initialUser = settings.liveUsername,
            initialPass = settings.livePassword,
            initialOnlineUrl = settings.onlineServerUrl,
            initialOnlineKey = settings.onlineStreamKey,
            onSave = { port, user, pass, url, key ->
                viewModel.updateSettings {
                    it.copy(
                        livePort = port.coerceIn(1024, 65535),
                        liveUsername = user.trim(),
                        livePassword = pass,
                        onlineServerUrl = url.trim(),
                        onlineStreamKey = key.trim()
                    )
                }
                activeDialog = ActiveSettingsDialog.NONE
            },
            onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
        )

        ActiveSettingsDialog.LOGS -> AlertDialog(
            onDismissRequest = { activeDialog = ActiveSettingsDialog.NONE },
            containerColor = StarlightColors.ElevatedSurface,
            title = {
                Text(
                    text = "MiuiCameraDebug · starlight.log",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 14.sp,
                    color = StarlightColors.LuminousCyan
                )
            },
            text = {
                val text = if (state.recentLogs.isEmpty()) {
                    "No diagnostic entries yet. Run Self-Test or capture media to record telemetry."
                } else {
                    state.recentLogs.takeLast(24).joinToString("\n")
                }
                Text(
                    text = text,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    color = StarlightColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { activeDialog = ActiveSettingsDialog.NONE }) {
                    Text("Close", color = StarlightColors.LuminousCyan)
                }
            }
        )

        ActiveSettingsDialog.NONE -> Unit
    }
}

@Composable
private fun GlassSettingsCard(
    title: String,
    icon: ImageVector,
    glassEnabled: Boolean,
    glassIntensity: Float,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlassSurface(
                enabled = glassEnabled,
                intensity = glassIntensity,
                shape = RoundedCornerShape(24.dp)
            )
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = StarlightColors.LuminousCyan,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                color = StarlightColors.LuminousCyan
            )
        }
        content()
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) StarlightColors.TextPrimary else StarlightColors.TextSecondary
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = StarlightColors.TextSecondary
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StarlightColors.OnLuminousCyan,
                checkedTrackColor = StarlightColors.LuminousCyan,
                uncheckedThumbColor = Color(0xFFB5BAC6),
                uncheckedTrackColor = Color(0xFF232B38)
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun SettingValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    tag: String
) {
    Column(
        modifier = Modifier
            .testTag(tag)
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 13.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = StarlightColors.TextPrimary
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = StarlightColors.LuminousCyan
        )
    }
}

@Composable
private fun SettingSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    tag: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StarlightColors.TextPrimary
            )
            Text(
                text = valueText,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = StarlightColors.LuminousCyan
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = StarlightColors.LuminousCyan,
                activeTrackColor = StarlightColors.LuminousCyan,
                inactiveTrackColor = Color(0xFF253244)
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = StarlightColors.DividerSubtle,
        thickness = 0.75.dp,
        modifier = Modifier.padding(horizontal = 18.dp)
    )
}

@Composable
private fun HardwareProbeCard(
    report: StarlightEngineBridge.HardwareReport?,
    glassEnabled: Boolean,
    glassIntensity: Float,
    onRefresh: () -> Unit,
    onRunSelfTest: () -> Unit
) {
    Column(
        modifier = Modifier
            .testTag("hardware_probe_card")
            .fillMaxWidth()
            .liquidGlassSurface(
                enabled = glassEnabled,
                intensity = glassIntensity,
                shape = RoundedCornerShape(24.dp)
            )
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                tint = StarlightColors.LuminousCyan,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Hardware & MiuiCameraDebug Probe",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                color = StarlightColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("probe_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh hardware probe",
                    tint = StarlightColors.LuminousCyan,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        if (report == null) {
            Text(
                text = "Probing MediaCodec video encoders and thermal limits...",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 11.sp,
                color = StarlightColors.TextSecondary
            )
        } else {
            ProbeMetric("AVC Encoder", report.encoder)
            ProbeMetric("AVC Decoder", report.decoder)
            ProbeMetric("Max Video Edge", "${report.maxEdge}px (${if (report.hardware4k) "4K HW" else "FHD/QHD"})")
            ProbeMetric("Tier / Memory", "Tier ${report.tier} · ${if (report.lowRam) "Low RAM" else "Standard RAM"}")
            ProbeMetric("Local LAN IP", LiveStreamEngine.localIp())
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onRunSelfTest,
            colors = ButtonDefaults.buttonColors(
                containerColor = StarlightColors.LuminousCyan,
                contentColor = StarlightColors.OnLuminousCyan
            ),
            modifier = Modifier.fillMaxWidth().testTag("run_selftest_button")
        ) {
            Text("Run MiuiCameraDebug Self-Test", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ProbeMetric(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.5.sp,
            color = StarlightColors.TextSecondary
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 10.5.sp,
            color = StarlightColors.LuminousCyan,
            maxLines = 1
        )
    }
}

@Composable
private fun LiveNetworkConfigDialog(
    initialPort: Int,
    initialUser: String,
    initialPass: String,
    initialOnlineUrl: String,
    initialOnlineKey: String,
    onSave: (Int, String, String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var portText by remember { mutableStateOf(initialPort.toString()) }
    var userText by remember { mutableStateOf(initialUser) }
    var passText by remember { mutableStateOf(initialPass) }
    var urlText by remember { mutableStateOf(initialOnlineUrl) }
    var keyText by remember { mutableStateOf(initialOnlineKey) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = StarlightColors.LuminousCyan,
        unfocusedBorderColor = StarlightColors.GlassBorder,
        focusedTextColor = StarlightColors.TextPrimary,
        unfocusedTextColor = StarlightColors.TextPrimary,
        focusedLabelColor = StarlightColors.LuminousCyan,
        unfocusedLabelColor = StarlightColors.TextSecondary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StarlightColors.ElevatedSurface,
        title = {
            Text(
                text = "Live Stream Network & Security",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                color = StarlightColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Local IP: ${LiveStreamEngine.localIp()}",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 11.sp,
                    color = StarlightColors.LuminousCyan
                )
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Local Port (1024–65535)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("input_live_port")
                )
                OutlinedTextField(
                    value = userText,
                    onValueChange = { userText = it },
                    label = { Text("Username (optional if login off)") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("input_live_user")
                )
                OutlinedTextField(
                    value = passText,
                    onValueChange = { passText = it },
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("input_live_pass")
                )
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    label = { Text("Online RTMP / Push URL") },
                    placeholder = { Text("rtmp://live.server/app or https://...") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("input_online_url")
                )
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("Online Stream Key") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("input_online_key")
                )
                if (errorText != null) {
                    Text(
                        text = errorText.orEmpty(),
                        fontSize = 11.sp,
                        color = StarlightColors.LeicaCrimson
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val p = portText.toIntOrNull()
                    if (p == null || p !in 1024..65535) {
                        errorText = "Port must be between 1024 and 65535"
                        return@TextButton
                    }
                    onSave(p, userText, passText, urlText, keyText)
                },
                modifier = Modifier.testTag("save_live_config_button")
            ) {
                Text("Save", color = StarlightColors.LuminousCyan)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StarlightColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun <T> OptionPickerDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StarlightColors.ElevatedSurface,
        title = {
            Text(
                text = title,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                color = StarlightColors.TextPrimary
            )
        },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(value) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = { onSelect(value) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = StarlightColors.TextPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = StarlightColors.LuminousCyan)
            }
        }
    )
}
