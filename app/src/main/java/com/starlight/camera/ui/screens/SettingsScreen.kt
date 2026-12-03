package com.starlight.camera.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starlight.camera.data.AccentStyle
import com.starlight.camera.data.AppIconOption
import com.starlight.camera.data.ArtisticShaderEffect
import com.starlight.camera.data.CameraThemeStyle
import com.starlight.camera.data.ColorScienceLook
import com.starlight.camera.data.DeviceSensorProfile
import com.starlight.camera.data.MicInputSource
import com.starlight.camera.data.MotionPhotoStyle
import com.starlight.camera.data.PhotoQualityPreset
import com.starlight.camera.data.ShutterSoundPack
import com.starlight.camera.data.ShutterStyle
import com.starlight.camera.data.StarlightSettings
import com.starlight.camera.data.VideoFovAlignment
import com.starlight.camera.data.VideoResolutionProfile
import com.starlight.camera.data.VideoStabilizationMode
import com.starlight.camera.data.VideoUpscaleTier
import com.starlight.camera.data.WatermarkTemplate
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.ui.theme.SpaceGroteskFontFamily
import com.starlight.camera.viewmodel.StarlightViewModel
import java.util.Locale

private data class SettingsTabDef(val title: String, val icon: ImageVector)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: StarlightViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val palette = LocalStarlightPalette.current
    var selectedTab by remember { mutableIntStateOf(0) }

    val customSoundLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.updateSettings {
                it.copy(
                    shutterSoundPack = ShutterSoundPack.CUSTOM,
                    customSoundUri = uri.toString()
                )
            }
            viewModel.showBanner("Custom shutter audio imported")
        }
    }

    val customLutLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.updateSettings {
                it.copy(
                    colorLook = ColorScienceLook.CUSTOM_LUT,
                    customLutUri = uri.toString()
                )
            }
            viewModel.showBanner("Custom 3D LUT loaded")
        }
    }

    val tabs = remember {
        listOf(
            SettingsTabDef("Themes & Audio", Icons.Filled.Palette),
            SettingsTabDef("Photo & Looks", Icons.Filled.CameraAlt),
            SettingsTabDef("Video & Pro", Icons.Filled.Videocam),
            SettingsTabDef("AI & Models", Icons.Filled.AutoAwesome),
            SettingsTabDef("Live API", Icons.Filled.Podcasts),
            SettingsTabDef("Telemetry & Debug", Icons.Filled.Speed)
        )
    }

    Scaffold(
        containerColor = palette.canvasBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = palette.surfaceSheet,
                    titleContentColor = palette.textPrimary
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Camera",
                            tint = palette.textPrimary
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Starlight Master Settings",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "${settings.themeStyle.label} · Credits: Starlight",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = palette.accent
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Flagship Liquid Glass Optics Status Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                palette.accent.copy(alpha = 0.22f),
                                palette.surfaceCard,
                                palette.secondaryAccent.copy(alpha = 0.14f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = 0.35f),
                                palette.borderSpecular,
                                palette.accent.copy(alpha = 0.45f)
                            )
                        ),
                        shape = RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${settings.themeStyle.label.uppercase()} · ${if (palette.useGlassBlur) "AGSL GLASS ON" else "MATTE ACRYLIC"}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = palette.secondaryAccent
                        )
                        Text(
                            text = "${uiState.halReport?.detectedHighResLabel ?: "108MP"} HAL · ${settings.colorLook.shortLabel} · ${settings.shutterStyle.label}",
                            color = palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(palette.accent)
                            .border(1.5.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    )
                }
            }

            // Horizontal pill tab bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surfaceSheet)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, tab ->
                    val active = idx == selectedTab
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (active) Brush.horizontalGradient(listOf(palette.accent, palette.accent.copy(alpha = 0.82f)))
                                else Brush.horizontalGradient(listOf(palette.surfaceCard, palette.surfaceCard))
                            )
                            .border(
                                1.dp,
                                if (active) Color.White.copy(alpha = 0.45f) else palette.borderSpecular,
                                RoundedCornerShape(999.dp)
                            )
                            .clickable { selectedTab = idx }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                            .testTag("settings_tab_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = if (active) Color.White else palette.textSecondary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = tab.title,
                            color = if (active) Color.White else palette.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        item {
                            ThemesAndAudioTab(
                                settings = settings,
                                viewModel = viewModel,
                                onImportCustomSound = { customSoundLauncher.launch(arrayOf("audio/*")) }
                            )
                        }
                    }
                    1 -> {
                        item {
                            PhotoAndLooksTab(
                                settings = settings,
                                viewModel = viewModel,
                                onImportCustomLut = { customLutLauncher.launch(arrayOf("*/*")) }
                            )
                        }
                    }
                    2 -> {
                        item {
                            VideoAndProTab(
                                settings = settings,
                                viewModel = viewModel
                            )
                        }
                    }
                    3 -> {
                        item {
                            AiAndModelsTab(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }
                    }
                    4 -> {
                        item {
                            LiveStreamApiTab(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }
                    }
                    5 -> {
                        item {
                            TelemetryAndDebugTab(
                                uiState = uiState,
                                viewModel = viewModel
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun ThemesAndAudioTab(
    settings: StarlightSettings,
    viewModel: StarlightViewModel,
    onImportCustomSound: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard("5 Native Camera UI Themes") {
            CameraThemeStyle.entries.forEach { theme ->
                val selected = settings.themeStyle == theme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) palette.accent.copy(alpha = 0.18f) else palette.canvasBackground.copy(alpha = 0.5f))
                        .border(
                            1.dp,
                            if (selected) palette.accent else palette.borderSpecular,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { viewModel.setThemeStyle(theme) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("theme_option_${theme.key}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(theme.label, color = palette.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(theme.subtitle, color = palette.textSecondary, fontSize = 11.sp)
                    }
                    if (selected) {
                        Icon(Icons.Filled.Check, contentDescription = "Selected", tint = palette.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        SettingsCard("Accent Color & Liquid Glass Engine") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccentStyle.entries.forEach { accent ->
                    val swatch = when (accent) {
                        AccentStyle.LEICA_RED -> Color(0xFFE2231A)
                        AccentStyle.LEICA_GOLD -> Color(0xFFF5C36C)
                        AccentStyle.HASSELBLAD_ORANGE -> Color(0xFFFF6A00)
                        AccentStyle.HYPER_CYAN -> Color(0xFF38BDF8)
                    }
                    val active = settings.accentStyle == accent
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) swatch.copy(alpha = 0.2f) else palette.canvasBackground.copy(alpha = 0.45f))
                            .border(1.dp, if (active) swatch else palette.borderSpecular, RoundedCornerShape(12.dp))
                            .clickable { viewModel.setAccentStyle(accent) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(swatch)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = accent.name.substringBefore('_'),
                            color = palette.textPrimary,
                            fontSize = 10.sp,
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    }
                }
            }

            SettingsSwitchRow(
                title = "ColorOS 17 Liquid Glass Backdrop",
                subtitle = "Real-time refractive glass blur & specular edges",
                checked = settings.glassUi,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(glassUi = v) } }
            )
            SettingsSliderRow(
                title = "Liquid Glass Refraction Intensity",
                valueLabel = "${(settings.glassIntensity * 100).toInt()}%",
                value = settings.glassIntensity,
                range = 0.35f..1.25f,
                onValueChange = { v -> viewModel.updateSettings { it.copy(glassIntensity = v) } }
            )
            SettingsChipGroup(
                title = "Shutter Button Style",
                options = ShutterStyle.entries,
                selected = settings.shutterStyle,
                labelOf = { it.label },
                onSelect = { style -> viewModel.updateSettings { it.copy(shutterStyle = style) } }
            )
        }

        SettingsCard("5 Selectable Launcher Icons") {
            SettingsChipGroup(
                title = "Active Home Screen Icon",
                options = AppIconOption.entries,
                selected = settings.appIcon,
                labelOf = { it.label },
                onSelect = { opt -> viewModel.selectAppIcon(opt) }
            )
        }

        SettingsCard("Startup Intro, Pure Haptics & Shutter Audio") {
            SettingsSwitchRow(
                title = "Cinematic Aperture Startup Intro",
                subtitle = "8-blade iris reveal + chime + haptic pulse on launch",
                checked = settings.startupIntroEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(startupIntroEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "Pure Tactile Haptics",
                subtitle = "Distinct shutter click, zoom wheel notches, and AI lock ticks",
                checked = settings.pureHapticsEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(pureHapticsEnabled = v) } }
            )
            SettingsSwitchRow(
                title = "UI Interaction Sounds",
                subtitle = "Precision dial & mode switch acoustics",
                checked = settings.uiSoundsEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(uiSoundsEnabled = v) } }
            )
            SettingsChipGroup(
                title = "Shutter Sound Pack (Including Starlight Anime Voice)",
                options = ShutterSoundPack.entries,
                selected = settings.shutterSoundPack,
                labelOf = { it.label },
                onSelect = { pack ->
                    viewModel.updateSettings { it.copy(shutterSoundPack = pack) }
                    viewModel.soundHaptics.playShutter(pack, settings.customSoundUri, settings.pureHapticsEnabled)
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.accent.copy(alpha = 0.16f))
                    .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onImportCustomSound)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.AudioFile, contentDescription = "Import audio", tint = palette.accent, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text("Import Custom Shutter / Voice Audio (.ogg / .mp3 / .wav)", color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = settings.customSoundUri.ifBlank { "Uses SAF zero-permission document picker" },
                        color = palette.textSecondary,
                        fontSize = 10.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoAndLooksTab(
    settings: StarlightSettings,
    viewModel: StarlightViewModel,
    onImportCustomLut: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard("Brand Color Science, 3D LUTs & Shaders") {
            SettingsChipGroup(
                title = "Active Color Science Look",
                options = ColorScienceLook.entries,
                selected = settings.colorLook,
                labelOf = { "${it.shortLabel} · ${it.label}" },
                onSelect = { viewModel.setLook(it) }
            )
            SettingsSliderRow(
                title = "LUT Grade Intensity",
                valueLabel = "${(settings.lutIntensity * 100).toInt()}%",
                value = settings.lutIntensity,
                range = 0f..1f,
                onValueChange = { v -> viewModel.updateSettings { it.copy(lutIntensity = v) } }
            )
            SettingsChipGroup(
                title = "Artistic GLES3 Shader",
                options = ArtisticShaderEffect.entries,
                selected = settings.artisticShader,
                labelOf = { it.label },
                onSelect = { viewModel.setArtisticShader(it) }
            )
            SettingsSliderRow(
                title = "Edge-Preserving AI Beauty",
                valueLabel = "${(settings.beautyStrength * 100).toInt()}%",
                value = settings.beautyStrength,
                range = 0f..1f,
                onValueChange = { v -> viewModel.updateSettings { it.copy(beautyStrength = v) } }
            )
            SettingsSliderRow(
                title = "Leica Optical Vignette",
                valueLabel = "${(settings.vignetteStrength * 100).toInt()}%",
                value = settings.vignetteStrength,
                range = 0f..1f,
                onValueChange = { v -> viewModel.updateSettings { it.copy(vignetteStrength = v) } }
            )
            SettingsActionButton(
                label = "Import Custom .CUBE / PNG 3D LUT",
                onClick = onImportCustomLut
            )
        }

        SettingsCard("EXIF Watermark Studio") {
            SettingsChipGroup(
                title = "Watermark Template",
                options = WatermarkTemplate.entries,
                selected = settings.watermarkTemplate,
                labelOf = { it.label },
                onSelect = { viewModel.setWatermark(it) }
            )
            OutlinedTextField(
                value = settings.customWatermarkText,
                onValueChange = { txt -> viewModel.updateSettings { it.copy(customWatermarkText = txt) } },
                label = { Text("Custom Watermark Signature") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.borderSpecular,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )
            SettingsSwitchRow(
                title = "Stamp Live EXIF (mm · f/ · Shutter · ISO)",
                subtitle = "Embeds focal length, aperture, exposure, and timestamp",
                checked = settings.watermarkShowExif,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(watermarkShowExif = v) } }
            )
        }

        SettingsCard("StarUpscale GPU Super-Resolution & Naming") {
            SettingsSwitchRow(
                title = "Smart AI Auto-Naming",
                subtitle = "Labels files with ML Kit scene tag (e.g. Photo_Sunset_Starlight.jpg)",
                checked = settings.smartAutoNaming,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(smartAutoNaming = v) } }
            )
            SettingsSwitchRow(
                title = "Auto-Upscale Photos After Capture",
                subtitle = "Runs tiled Adreno GPU Lanczos3 + LiteRT SR in background",
                checked = settings.autoUpscalePhoto,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoUpscalePhoto = v) } }
            )
            SettingsChipGroup(
                title = "StarUpscale Quality Preset",
                options = PhotoQualityPreset.entries,
                selected = settings.photoQuality,
                labelOf = { it.label },
                onSelect = { p -> viewModel.updateSettings { it.copy(photoQuality = p) } }
            )
            SettingsSliderRow(
                title = "Upscale Multiplier",
                valueLabel = "${settings.upscaleScale}x",
                value = settings.upscaleScale.toFloat(),
                range = 2f..4f,
                steps = 1,
                onValueChange = { v -> viewModel.updateSettings { it.copy(upscaleScale = v.toInt().coerceIn(2, 4)) } }
            )
            SettingsSliderRow(
                title = "Detail Sharpening Strength",
                valueLabel = "${(settings.sharpenStrength * 100).toInt()}%",
                value = settings.sharpenStrength,
                range = 0.1f..1f,
                onValueChange = { v -> viewModel.updateSettings { it.copy(sharpenStrength = v) } }
            )
            SettingsSwitchRow(
                title = "Potato Mode (Low-RAM / Cool Running)",
                subtitle = "Caps scale at 2x and disables auto video SR / frame interpolation",
                checked = settings.potatoMode,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(potatoMode = v) } }
            )
            SettingsSwitchRow(
                title = "Delete Original After StarUpscale",
                subtitle = "Keep only the super-resolved output to save storage",
                checked = settings.deleteOriginalAfterUpscale,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(deleteOriginalAfterUpscale = v) } }
            )
        }

        SettingsCard("Sensor Profile, Zoom & Metadata") {
            SettingsChipGroup(
                title = "sweet / sweetin High-Res Sensor Profile",
                options = DeviceSensorProfile.entries,
                selected = settings.deviceProfile,
                labelOf = { it.label },
                onSelect = { p -> viewModel.updateSettings { it.copy(deviceProfile = p) } }
            )
            SettingsSliderRow(
                title = "Max Electronic Zoom Cap",
                valueLabel = "${settings.maxElectronicZoom.toInt()}x",
                value = settings.maxElectronicZoom,
                range = 10f..30f,
                steps = 3,
                onValueChange = { v -> viewModel.updateSettings { it.copy(maxElectronicZoom = v) } }
            )
            SettingsSwitchRow(
                title = "Full Rich EXIF + Sensor Metadata",
                subtitle = "Writes pitch, heading, lux, look, and lens tags into JPEG",
                checked = settings.fullMetadataExif,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(fullMetadataExif = v) } }
            )
            SettingsSwitchRow(
                title = "Motion Photo Burst Capture",
                subtitle = "Saves pre/post frame reel with selected style",
                checked = settings.motionPhotoEnabled,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(motionPhotoEnabled = v) } }
            )
            if (settings.motionPhotoEnabled) {
                SettingsChipGroup(
                    title = "Motion Photo Style",
                    options = MotionPhotoStyle.entries,
                    selected = settings.motionPhotoStyle,
                    labelOf = { it.label },
                    onSelect = { m -> viewModel.updateSettings { it.copy(motionPhotoStyle = m) } }
                )
            }
        }
    }
}

@Composable
private fun VideoAndProTab(
    settings: StarlightSettings,
    viewModel: StarlightViewModel
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsCard("Video Resolution, High-Speed & Stabilization") {
            SettingsChipGroup(
                title = "Capture Resolution & FPS",
                options = VideoResolutionProfile.entries,
                selected = settings.videoResolution,
                labelOf = { it.label },
                onSelect = { res -> viewModel.updateSettings { it.copy(videoResolution = res) } }
            )
            SettingsChipGroup(
                title = "Electronic Stabilization",
                options = VideoStabilizationMode.entries,
                selected = settings.videoStabilization,
                labelOf = { it.label },
                onSelect = { stab -> viewModel.updateSettings { it.copy(videoStabilization = stab) } }
            )
            SettingsChipGroup(
                title = "Video FOV Alignment",
                options = VideoFovAlignment.entries,
                selected = settings.videoFovAlignment,
                labelOf = { it.label },
                onSelect = { fov -> viewModel.updateSettings { it.copy(videoFovAlignment = fov) } }
            )
            SettingsChipGroup(
                title = "Video StarUpscale Target Tier",
                options = VideoUpscaleTier.entries,
                selected = settings.videoTier,
                labelOf = { it.label },
                onSelect = { tier -> viewModel.updateSettings { it.copy(videoTier = tier) } }
            )
            SettingsSwitchRow(
                title = "Auto 4K Video StarUpscale",
                subtitle = "Runs BT.709 GPU Video SR after recording stops",
                checked = settings.autoUpscaleVideo,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(autoUpscaleVideo = v) } }
            )
            SettingsSwitchRow(
                title = "Local GPU Optical-Flow 60fps Frame Interpolation",
                subtitle = "Synthesizes real motion-compensated mid-frames on device (Adreno GPU)",
                checked = settings.gpuFrameInterpolation,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(gpuFrameInterpolation = v) } }
            )
        }

        SettingsCard("Pro Audio & Studio Scopes") {
            SettingsChipGroup(
                title = "Microphone Source",
                options = MicInputSource.entries,
                selected = settings.micInputSource,
                labelOf = { it.label },
                onSelect = { mic -> viewModel.updateSettings { it.copy(micInputSource = mic) } }
            )
            SettingsSwitchRow(
                title = "AI Voice Isolation & Noise Cancellation",
                subtitle = "Filters wind and background hum during video recording",
                checked = settings.aiMicNoiseCancel,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(aiMicNoiseCancel = v) } }
            )
            SettingsSwitchRow(
                title = "Live Stereo dB VU Meter",
                subtitle = "Real-time audio level meter on viewfinder",
                checked = settings.showAudioVuMeter,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(showAudioVuMeter = v) } }
            )
            SettingsSwitchRow(
                title = "Rule-of-Thirds Optical Grid",
                subtitle = "Subtle viewfinder framing guide",
                checked = settings.showGrid,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(showGrid = v) } }
            )
            SettingsSwitchRow(
                title = "3-Axis Gyro Spirit Level",
                subtitle = "Precision roll horizon lock indicator",
                checked = settings.showSpiritLevel,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(showSpiritLevel = v) } }
            )
            SettingsSwitchRow(
                title = "Live RGB Luminance Histogram",
                subtitle = "Real-time exposure distribution curve",
                checked = settings.showLiveHistogram,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(showLiveHistogram = v) } }
            )
            SettingsSwitchRow(
                title = "Chroma Vectorscope",
                subtitle = "Real-time Cb/Cr color saturation scope",
                checked = settings.showVectorscope,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(showVectorscope = v) } }
            )
            SettingsSwitchRow(
                title = "Manual Focus Peaking & Highlight Zebras",
                subtitle = "Highlights sharp focus edges and >95% clipped highlights",
                checked = settings.focusPeakingEnabled || settings.zebraStripesEnabled,
                onCheckedChange = { v ->
                    viewModel.updateSettings { it.copy(focusPeakingEnabled = v, zebraStripesEnabled = v) }
                }
            )
        }
    }
}

@Composable
internal fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalStarlightPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.surfaceCard)
            .border(1.dp, palette.borderSpecular, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title.uppercase(Locale.US),
            color = palette.accent,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        content()
    }
}

@Composable
internal fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalStarlightPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent
            )
        )
    }
}

@Composable
internal fun SettingsSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit
) {
    val palette = LocalStarlightPalette.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(valueLabel, color = palette.accent, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = palette.accent,
                activeTrackColor = palette.accent
            )
        )
    }
}

@Composable
internal fun <T> SettingsChipGroup(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit
) {
    val palette = LocalStarlightPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { opt ->
                val active = opt == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) palette.accent else palette.canvasBackground.copy(alpha = 0.55f))
                        .border(1.dp, if (active) palette.accent else palette.borderSpecular, RoundedCornerShape(10.dp))
                        .clickable { onSelect(opt) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = labelOf(opt),
                        color = if (active) Color.White else palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsActionButton(
    label: String,
    onClick: () -> Unit,
    accentFill: Boolean = false
) {
    val palette = LocalStarlightPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (accentFill) palette.accent else palette.accent.copy(alpha = 0.16f))
            .border(1.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
