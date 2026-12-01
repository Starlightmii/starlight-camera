package com.starlight.camera.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starlight.camera.R
import com.starlight.camera.StarlightEngineBridge
import com.starlight.camera.data.PhotoQualityPreset
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.data.VideoUpscaleTier
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.StarlightViewModel

private enum class ActiveSettingsDialog {
    NONE, VIDEO_TIER, PHOTO_QUALITY, SCALE_FACTOR, STABILIZATION, LOGS
}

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
                            color = StarlightColors.Periwinkle
                        )
                        Text(
                            text = stringResource(R.string.settings_subtitle),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = StarlightColors.TextSecondary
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
                            contentDescription = "Open Starlight diagnostics log",
                            tint = StarlightColors.Periwinkle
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
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_smart_naming_title),
                        subtitle = stringResource(R.string.setting_smart_naming_desc),
                        checked = settings.smartAutoNaming,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(smartAutoNaming = v) } },
                        tag = "switch_smart_naming"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_auto_upscale_title),
                        subtitle = stringResource(R.string.setting_auto_upscale_desc),
                        checked = settings.autoUpscalePhoto,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoUpscalePhoto = v) } },
                        tag = "switch_auto_upscale"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_auto_video_title),
                        subtitle = stringResource(R.string.setting_auto_video_desc),
                        checked = settings.autoUpscaleVideo,
                        enabled = !settings.potatoMode,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoUpscaleVideo = v) } },
                        tag = "switch_auto_video"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_potato_title),
                        subtitle = stringResource(R.string.setting_potato_desc),
                        checked = settings.potatoMode,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(potatoMode = v) } },
                        tag = "switch_potato_mode"
                    )
                    SettingsDivider()
                }

                item {
                    SettingValueRow(
                        title = stringResource(R.string.setting_video_tier_title),
                        value = if (settings.potatoMode) "1080p30 (Potato mode cap)" else settings.videoTier.label,
                        onClick = { activeDialog = ActiveSettingsDialog.VIDEO_TIER },
                        tag = "row_video_tier"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_upscale_button_title),
                        subtitle = stringResource(R.string.setting_upscale_button_desc),
                        checked = settings.showUpscaleButton,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(showUpscaleButton = v) } },
                        tag = "switch_upscale_button"
                    )
                    SettingsDivider()
                }

                item {
                    SettingValueRow(
                        title = stringResource(R.string.setting_photo_range_title),
                        value = if (settings.potatoMode) "Potato — 2x, 16 MP, JPEG 95" else settings.photoQuality.label,
                        onClick = { activeDialog = ActiveSettingsDialog.PHOTO_QUALITY },
                        tag = "row_photo_quality"
                    )
                    SettingsDivider()
                }

                item {
                    SettingValueRow(
                        title = stringResource(R.string.setting_scale_factor_title),
                        value = "${settings.upscaleScale}x super-resolution",
                        onClick = { activeDialog = ActiveSettingsDialog.SCALE_FACTOR },
                        tag = "row_scale_factor"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_delete_original_title),
                        subtitle = stringResource(R.string.setting_delete_original_desc),
                        checked = settings.deleteOriginalAfterUpscale,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(deleteOriginalAfterUpscale = v) } },
                        tag = "switch_delete_original"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_hw_accel_title),
                        subtitle = stringResource(R.string.setting_hw_accel_desc),
                        checked = settings.hardwareAcceleration,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(hardwareAcceleration = v) } },
                        tag = "switch_hw_accel"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_overlay_title),
                        subtitle = stringResource(R.string.setting_overlay_desc),
                        checked = settings.cpuGpuOverlay,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(cpuGpuOverlay = v) } },
                        tag = "switch_overlay"
                    )
                    SettingsDivider()
                }

                item {
                    SettingSwitchRow(
                        title = stringResource(R.string.setting_glass_ui_title),
                        subtitle = stringResource(R.string.setting_glass_ui_desc),
                        checked = settings.glassUi,
                        onCheckedChange = { v -> viewModel.updateSettings { it.copy(glassUi = v) } },
                        tag = "switch_glass_ui"
                    )
                    SettingsDivider()
                }

                item {
                    SettingValueRow(
                        title = stringResource(R.string.setting_stab_title),
                        value = settings.videoStabilization.label,
                        onClick = { activeDialog = ActiveSettingsDialog.STABILIZATION },
                        tag = "row_stabilization"
                    )
                    SettingsDivider()
                }

                item {
                    Spacer(Modifier.height(16.dp))
                    HardwareProbeCard(
                        report = state.hardwareReport,
                        onRefresh = viewModel::refreshHardwareProbe,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }

    when (activeDialog) {
        ActiveSettingsDialog.VIDEO_TIER -> {
            OptionPickerDialog(
                title = stringResource(R.string.setting_video_tier_title),
                options = VideoUpscaleTier.entries.map { it to it.label },
                selected = settings.videoTier,
                onSelect = {
                    viewModel.setVideoTier(it)
                    activeDialog = ActiveSettingsDialog.NONE
                },
                onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
            )
        }
        ActiveSettingsDialog.PHOTO_QUALITY -> {
            OptionPickerDialog(
                title = stringResource(R.string.setting_photo_range_title),
                options = PhotoQualityPreset.entries.map { it to it.label },
                selected = settings.photoQuality,
                onSelect = {
                    viewModel.setPhotoQuality(it)
                    activeDialog = ActiveSettingsDialog.NONE
                },
                onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
            )
        }
        ActiveSettingsDialog.SCALE_FACTOR -> {
            OptionPickerDialog(
                title = stringResource(R.string.setting_scale_factor_title),
                options = listOf(
                    2 to "2x — Balanced detail & speed",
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
        }
        ActiveSettingsDialog.STABILIZATION -> {
            OptionPickerDialog(
                title = stringResource(R.string.setting_stab_title),
                options = VideoStabilizationMode.entries.map { it to it.label },
                selected = settings.videoStabilization,
                onSelect = {
                    viewModel.setStabilization(it)
                    activeDialog = ActiveSettingsDialog.NONE
                },
                onDismiss = { activeDialog = ActiveSettingsDialog.NONE }
            )
        }
        ActiveSettingsDialog.LOGS -> {
            AlertDialog(
                onDismissRequest = { activeDialog = ActiveSettingsDialog.NONE },
                containerColor = StarlightColors.ElevatedSurface,
                title = {
                    Text(
                        text = "starlight.log",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 15.sp,
                        color = StarlightColors.Periwinkle
                    )
                },
                text = {
                    val text = if (state.recentLogs.isEmpty()) {
                        "No diagnostic entries yet. Capture a photo or run Starlight SR to record telemetry."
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
                        Text("Close", color = StarlightColors.Periwinkle)
                    }
                }
            )
        }
        ActiveSettingsDialog.NONE -> Unit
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
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) StarlightColors.TextPrimary else StarlightColors.TextSecondary
            )
            Spacer(Modifier.height(4.dp))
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
                checkedThumbColor = StarlightColors.Periwinkle,
                checkedTrackColor = Color(0xFF3E4B68),
                uncheckedThumbColor = Color(0xFFB5BAC6),
                uncheckedTrackColor = Color(0xFF2B2E36)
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
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = StarlightColors.TextPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = StarlightColors.Periwinkle
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = StarlightColors.DividerSubtle,
        thickness = 0.75.dp
    )
}

@Composable
private fun HardwareProbeCard(
    report: StarlightEngineBridge.HardwareReport?,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .testTag("hardware_probe_card")
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(StarlightColors.ElevatedSurface)
            .border(1.dp, StarlightColors.GlassBorder.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                tint = StarlightColors.StarlightCyan,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Hardware Capability Probe",
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = StarlightColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("probe_refresh_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Re-run hardware capability probe",
                    tint = StarlightColors.Periwinkle,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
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
            ProbeMetric("Thermal / Power", "Thermal ${report.thermalStatus} · PowerSave ${if (report.powerSave) "ON" else "OFF"}")
        }
    }
}

@Composable
private fun ProbeMetric(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            color = StarlightColors.TextSecondary
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontSize = 11.sp,
            color = StarlightColors.StarlightCyan,
            maxLines = 1
        )
    }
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
                Text("Cancel", color = StarlightColors.Periwinkle)
            }
        }
    )
}
