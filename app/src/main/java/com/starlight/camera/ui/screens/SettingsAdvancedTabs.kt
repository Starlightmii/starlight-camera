package com.starlight.camera.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starlight.camera.ai.HfModelState
import com.starlight.camera.data.AiBackendMode
import com.starlight.camera.data.LiveStreamEngine
import com.starlight.camera.data.StreamQualityPreset
import com.starlight.camera.data.StreamTransportMode
import com.starlight.camera.data.TelemetryPosition
import com.starlight.camera.data.TelemetryShape
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.ui.theme.SpaceGroteskFontFamily
import com.starlight.camera.viewmodel.StarlightUiState
import com.starlight.camera.viewmodel.StarlightViewModel
import java.util.Locale

@Composable
internal fun AiAndModelsTab(
    uiState: StarlightUiState,
    viewModel: StarlightViewModel
) {
    val settings = uiState.settings
    val palette = LocalStarlightPalette.current
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.borderSpecular,
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard("AI Autopilot, Vision & Live Suggestions") {
            SettingsChipGroup(
                title = "AI Execution Backend",
                options = AiBackendMode.entries,
                selected = settings.aiBackendMode,
                labelOf = { it.label },
                onSelect = { m -> viewModel.updateSettings { it.copy(aiBackendMode = m) } }
            )
            SettingsSwitchRow(
                title = "Tiny-LLM AI Camera Autopilot",
                subtitle = "Automatically tunes color look & optical settings per live scene",
                checked = settings.aiAutopilotEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiAutopilotEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "Live Contextual AI Suggestions",
                subtitle = "Smart 1-tap chips for Night, Astro, Portrait, Macro, Document & Fill Glow",
                checked = settings.aiLiveSuggestionsEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiLiveSuggestionsEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "AI Subject Tracking & Focus Lock",
                subtitle = "Tracks faces & objects across photo, video & AR modes",
                checked = settings.aiSubjectTrackingEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiSubjectTrackingEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "AI Auto-Zoom Framing",
                subtitle = "Gently adjusts zoom toward detected portrait subjects",
                checked = settings.aiAutoZoomEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiAutoZoomEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "On-Device Visual Age Estimator (Approximate)",
                subtitle = "Displays approximate facial age-group tag on live viewfinder",
                checked = settings.aiAgeEstimatorEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiAgeEstimatorEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "Local Face & Object Memory Vault",
                subtitle = "100% on-device recognition for your enrolled people & objects",
                checked = settings.aiFaceVaultEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiFaceVaultEnabled = v) } }
            )
        }

        SettingsCard("One-Tap Hugging Face Tiny Model Hub (LiteRT GPU)") {
            Text(
                text = "Adreno LiteRT GPU Delegate: ${if (viewModel.hfModelManager.isGpuDelegateSupported) "SUPPORTED" else "CPU XNNPACK + GLES3 FALLBACK"}",
                color = palette.secondaryAccent,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp
            )
            uiState.hfModels.forEach { model ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.canvasBackground.copy(alpha = 0.55f))
                        .border(1.dp, palette.borderSpecular, RoundedCornerShape(12.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${model.name} (${model.sizeLabel})",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            Text(model.task, color = palette.textSecondary, fontSize = 11.sp)
                            Text(
                                text = "${model.repo} · ${model.statusNote}",
                                color = palette.secondaryAccent,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.sp
                            )
                        }
                        if (model.state == HfModelState.READY || model.state == HfModelState.ACTIVE_GPU) {
                            IconButton(onClick = { viewModel.deleteHfModel(model.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete model", tint = palette.dangerRed)
                            }
                        } else {
                            IconButton(
                                onClick = { viewModel.downloadHfModel(model.id) },
                                modifier = Modifier.testTag("download_hf_${model.id}")
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = "Download model", tint = palette.accent)
                            }
                        }
                    }
                    if (model.state == HfModelState.DOWNLOADING) {
                        LinearProgressIndicator(
                            progress = { (model.progressPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = palette.accent
                        )
                    }
                }
            }
        }

        SettingsCard("Bring-Your-Own Cloud AI Endpoint (Optional)") {
            Text(
                text = "Used only when AI Backend is Hybrid or Cloud BYO. Supports any OpenAI-compatible Chat/Vision Base URL.",
                color = palette.textSecondary,
                fontSize = 11.sp
            )
            OutlinedTextField(
                value = settings.cloudBaseUrl,
                onValueChange = { v -> viewModel.updateSettings { it.copy(cloudBaseUrl = v) } },
                label = { Text("Cloud Base URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = textFieldColors
            )
            OutlinedTextField(
                value = settings.cloudModelId,
                onValueChange = { v -> viewModel.updateSettings { it.copy(cloudModelId = v) } },
                label = { Text("Model ID (e.g. gpt-4o-mini / gemini-2.5-flash)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = textFieldColors
            )
            OutlinedTextField(
                value = settings.cloudApiKey,
                onValueChange = { v -> viewModel.updateSettings { it.copy(cloudApiKey = v) } },
                label = { Text("API Key (stored locally on device)") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = textFieldColors
            )
        }

        SettingsCard("Local Face & Object Memory Vault (${uiState.vaultEntries.size})") {
            if (uiState.vaultEntries.isEmpty()) {
                Text(
                    text = "No faces or objects saved yet. Enroll directly from the Camera AR/AI drawer.",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            } else {
                uiState.vaultEntries.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.canvasBackground.copy(alpha = 0.5f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Face, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${entry.name} (${entry.kind})", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            if (entry.note.isNotBlank()) {
                                Text(entry.note, color = palette.textSecondary, fontSize = 11.sp)
                            }
                        }
                        IconButton(onClick = { viewModel.removeVaultEntry(entry.id) }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = palette.dangerRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LiveStreamApiTab(
    uiState: StarlightUiState,
    viewModel: StarlightViewModel
) {
    val settings = uiState.settings
    val live = uiState.liveStats
    val palette = LocalStarlightPalette.current
    val ip = LiveStreamEngine.localIp()
    val url = live.localUrl.ifBlank { "http://$ip:${settings.livePort}/" }
    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.borderSpecular,
        focusedTextColor = palette.textPrimary,
        unfocusedTextColor = palette.textPrimary
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard("Camera-Only Live Stream Studio (Zero Screen Capture)") {
            Text(
                text = if (live.isLive) "LIVE ON AIR · ${live.viewerCount} viewers · ${live.fps} fps" else "STANDBY · Pure camera YUV→JPEG pipeline",
                color = if (live.isLive) Color(0xFF4ADE80) else palette.textSecondary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Endpoint: $url\nFeed: ${url}stream.mjpeg\nCLI: curl -X POST ${url}api/shutter",
                color = palette.secondaryAccent,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (live.isLive) palette.dangerRed else palette.accent)
                    .clickable { viewModel.toggleLiveStream() }
                    .padding(vertical = 12.dp)
                    .testTag("settings_live_toggle"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (live.isLive) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = "Toggle Live Stream",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (live.isLive) "Stop Camera-Only Live Stream" else "Start Camera-Only Live Stream",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }

        SettingsCard("Network Transport, Security & Assist API") {
            SettingsChipGroup(
                title = "Stream Transport",
                options = StreamTransportMode.entries,
                selected = settings.streamTransport,
                labelOf = { it.label },
                onSelect = { t -> viewModel.updateSettings { it.copy(streamTransport = t) } }
            )
            SettingsChipGroup(
                title = "Stream Resolution Preset",
                options = StreamQualityPreset.entries,
                selected = settings.streamQuality,
                labelOf = { it.label },
                onSelect = { q -> viewModel.updateSettings { it.copy(streamQuality = q) } }
            )
            SettingsSliderRow(
                title = "Target Stream FPS",
                valueLabel = "${settings.streamFps} fps",
                value = settings.streamFps.toFloat(),
                range = 5f..30f,
                steps = 4,
                onValueChange = { v -> viewModel.updateSettings { it.copy(streamFps = v.toInt()) } }
            )
            OutlinedTextField(
                value = settings.livePort.toString(),
                onValueChange = { txt ->
                    txt.toIntOrNull()?.let { p ->
                        viewModel.updateSettings { it.copy(livePort = p.coerceIn(1024, 65535)) }
                    }
                },
                label = { Text("LAN HTTP Port (1024–65535)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = textFieldColors
            )
            SettingsSwitchRow(
                title = "Require Username & Password (HTTP Basic Auth)",
                subtitle = "OFF = Open LAN for instant browser/OBS preview; ON = Protected",
                checked = settings.liveAuthEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(liveAuthEnabled = v) } }
            )
            if (settings.liveAuthEnabled) {
                OutlinedTextField(
                    value = settings.liveUsername,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(liveUsername = v) } },
                    label = { Text("Username") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = textFieldColors
                )
                OutlinedTextField(
                    value = settings.livePassword,
                    onValueChange = { v -> viewModel.updateSettings { it.copy(livePassword = v) } },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = textFieldColors
                )
            }
            SettingsSwitchRow(
                title = "Remote Assist Camera API (/api/* & /control/*)",
                subtitle = "Allow remote shutter, lens, zoom, look, EV, video & AI commands",
                checked = settings.remoteControlEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(remoteControlEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "mDNS / NSD Auto-Discovery (_starlightcam._tcp)",
                subtitle = "Broadcasts camera studio on local Wi-Fi network",
                checked = settings.mdnsDiscoveryEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(mdnsDiscoveryEnabled = v) } }
            )
        }
    }
}

@Composable
internal fun TelemetryAndDebugTab(
    uiState: StarlightUiState,
    viewModel: StarlightViewModel
) {
    val settings = uiState.settings
    val t = uiState.telemetry
    val hal = uiState.halReport
    val palette = LocalStarlightPalette.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard("Customizable Averaged System Telemetry HUD") {
            Text(
                text = "Live Reading: AVG CPU ${String.format(Locale.US, "%.1f", t.avgCpuTempC)}°C (${t.cpuZoneCount} cores) · BAT ${String.format(Locale.US, "%.1f", t.batteryTempC)}°C · CPU ${t.cpuPercent}% · GPU ${t.gpuPercent}% (${t.gpuFreqMhz} MHz) · RAM ${t.memPercent}% · ${t.thermalTier.label}",
                color = palette.secondaryAccent,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp
            )
            SettingsSwitchRow(
                title = "Show Live Telemetry HUD Overlay",
                subtitle = "All-core trimmed-mean CPU temperature + hardware stats",
                checked = settings.cpuGpuOverlay,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(cpuGpuOverlay = v) } }
            )
            SettingsChipGroup(
                title = "HUD Position",
                options = TelemetryPosition.entries,
                selected = settings.telemetryPosition,
                labelOf = { it.label },
                onSelect = { p -> viewModel.updateSettings { it.copy(telemetryPosition = p) } }
            )
            SettingsChipGroup(
                title = "HUD Shape Style",
                options = TelemetryShape.entries,
                selected = settings.telemetryShape,
                labelOf = { it.label },
                onSelect = { sh -> viewModel.updateSettings { it.copy(telemetryShape = sh) } }
            )
            SettingsSwitchRow("Avg Multi-Core CPU Temp (°C)", "Outlier-rejected cluster average", settings.telemetryShowAvgCpuTemp) { v ->
                viewModel.updateSettings { it.copy(telemetryShowAvgCpuTemp = v) }
            }
            SettingsSwitchRow("Battery / Skin Temp (°C)", "Real BatteryManager EXTRA_TEMPERATURE", settings.telemetryShowBatteryTemp) { v ->
                viewModel.updateSettings { it.copy(telemetryShowBatteryTemp = v) }
            }
            SettingsSwitchRow("CPU Usage %", "/proc/stat delta utilization", settings.telemetryShowCpuPct) { v ->
                viewModel.updateSettings { it.copy(telemetryShowCpuPct = v) }
            }
            SettingsSwitchRow("Adreno GPU Load & Clock MHz", "Live KGSL GPU busy % and frequency", settings.telemetryShowGpuStats) { v ->
                viewModel.updateSettings { it.copy(telemetryShowGpuStats = v) }
            }
            SettingsSwitchRow("RAM Usage %", "Active system memory pressure", settings.telemetryShowRam) { v ->
                viewModel.updateSettings { it.copy(telemetryShowRam = v) }
            }
            SettingsSwitchRow("Battery Level % & Live FPS", "Battery charge & preview framerate", settings.telemetryShowBatteryPct && settings.telemetryShowFps) { v ->
                viewModel.updateSettings { it.copy(telemetryShowBatteryPct = v, telemetryShowFps = v) }
            }
            SettingsSwitchRow(
                title = "Smart ThermalPacer Guard",
                subtitle = "Protects device at 41°C/44°C battery by pausing heavy background SR",
                checked = settings.thermalPacerEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(thermalPacerEnabled = v) } }
            )
        }

        SettingsCard("StarlightCameraDebug · HAL & Sensor Diagnostics") {
            Text(
                text = if (hal != null) {
                    "HAL Sensors: ${hal.cameras.size} | Hi-Res: ${hal.detectedHighResLabel} (${hal.highResSize.width}×${hal.highResSize.height})\nActive Device Sensors: ${uiState.sensor.availableSensors.size} | Light: ${uiState.sensor.ambientLux.toInt()} lux | Pitch: ${uiState.sensor.pitchDeg.toInt()}° | Azimuth: ${uiState.sensor.azimuthDeg.toInt()}°"
                } else {
                    "Probing Camera2 HAL..."
                },
                color = palette.textPrimary,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp
            )
            hal?.cameras?.forEach { cam ->
                Text(
                    text = "ID ${cam.cameraId} [${cam.role}] · ${cam.hardwareLevel} · ${cam.focalLengthMm}mm f/${cam.aperture} · Max ${cam.highResMp}MP · RAW=${cam.supportsRaw} · 120fps=${cam.supportsHighSpeed120}",
                    color = palette.textSecondary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp
                )
            }
            SettingsActionButton(
                label = "Run StarlightCameraDebug Self-Test",
                onClick = { viewModel.runDiagnosticSelfTest() },
                accentFill = true
            )
            if (uiState.recentLogs.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.canvasBackground)
                        .padding(10.dp)
                ) {
                    Text(
                        text = uiState.recentLogs.takeLast(14).joinToString("\n"),
                        color = palette.secondaryAccent,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        lineHeight = 13.sp
                    )
                }
            }
        }

        SettingsCard("About & Credits") {
            Text(
                text = "Starlight Camera · Native ColorOS 17 Leica & Liquid Glass Pro Suite",
                color = palette.textPrimary,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                text = "Built 100% natively for sweet (108 MP) & sweetin (64 MP / 108 MP) with tiled GLES3 color science, Adreno GPU optical-flow interpolation, LiteRT tiny AI models, Spatial 3D AR, and pure Camera-Only Live Stream API.\n\nCredits: Starlight",
                color = palette.textSecondary,
                fontSize = 12.sp
            )
        }
    }
}
