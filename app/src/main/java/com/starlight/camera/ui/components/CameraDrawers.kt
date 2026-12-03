package com.starlight.camera.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.starlight.camera.ar.BuiltIn3dPreset
import com.starlight.camera.ar.FaceTryOnProp
import com.starlight.camera.ar.LiveBackgroundMode
import com.starlight.camera.data.ArtisticShaderEffect
import com.starlight.camera.data.ColorScienceLook
import com.starlight.camera.data.ScreenGlowShape
import com.starlight.camera.data.WatermarkTemplate
import com.starlight.camera.gpu.DocumentEnhanceMode
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.viewmodel.CaptureMode
import com.starlight.camera.viewmodel.StarlightUiState
import com.starlight.camera.viewmodel.StarlightViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun QuickExpandGlassDrawer(
    state: StarlightUiState,
    backdrop: Backdrop?,
    viewModel: StarlightViewModel,
    onClose: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    val s = state.settings
    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 26.dp,
        accentBorder = true
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("QUICK OPTICS & STARUPSCALE", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = palette.secondaryAccent, fontWeight = FontWeight.Bold)
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close quick drawer", tint = palette.textSecondary)
                }
            }

            // Primary StarUpscale Adreno GPU pill (Tap = Auto toggle, Hold = Upscale Latest!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (s.autoUpscalePhoto) palette.accent.copy(alpha = 0.25f) else palette.surfaceCard)
                    .border(1.dp, if (s.autoUpscalePhoto) palette.accent else palette.borderSpecular, RoundedCornerShape(16.dp))
                    .combinedClickable(
                        onClick = {
                            viewModel.updateSettings { it.copy(autoUpscalePhoto = !it.autoUpscalePhoto) }
                            viewModel.showBanner(if (!s.autoUpscalePhoto) "Auto StarUpscale ON" else "Auto StarUpscale OFF")
                        },
                        onLongClick = { viewModel.upscaleLatestPhoto() }
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("✦ STARUPSCALE · ADRENO GPU", fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                        Text("Tap: Auto (${if (s.autoUpscalePhoto) "ON" else "OFF"}) · Hold: Upscale Latest Now", fontSize = 11.sp, color = palette.textSecondary)
                    }
                    Text("${s.upscaleScale}×", fontFamily = JetBrainsMonoFontFamily, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickChip("Grid", s.showGrid) { viewModel.updateSettings { it.copy(showGrid = !it.showGrid) } }
                QuickChip("3D Level", s.showSpiritLevel) { viewModel.updateSettings { it.copy(showSpiritLevel = !it.showSpiritLevel) } }
                QuickChip("Histogram", s.showLiveHistogram) { viewModel.updateSettings { it.copy(showLiveHistogram = !it.showLiveHistogram) } }
                QuickChip("Vectorscope", s.showVectorscope) { viewModel.updateSettings { it.copy(showVectorscope = !it.showVectorscope) } }
                QuickChip("Peaking", s.focusPeakingEnabled) { viewModel.updateSettings { it.copy(focusPeakingEnabled = !it.focusPeakingEnabled) } }
                QuickChip("Zebras", s.zebraStripesEnabled) { viewModel.updateSettings { it.copy(zebraStripesEnabled = !it.zebraStripesEnabled) } }
                QuickChip("AI Autopilot", s.aiAutopilotEnabled) { viewModel.updateSettings { it.copy(aiAutopilotEnabled = !it.aiAutopilotEnabled) } }
                QuickChip("Motion Pic", s.motionPhotoEnabled) { viewModel.updateSettings { it.copy(motionPhotoEnabled = !it.motionPhotoEnabled) } }
                QuickChip("Timer ${state.timerSeconds}s", state.timerSeconds > 0) { viewModel.cycleTimer() }
                QuickChip("WM: ${s.watermarkTemplate.label.take(10)}", s.watermarkTemplate != WatermarkTemplate.NONE) {
                    val idx = (WatermarkTemplate.entries.indexOf(s.watermarkTemplate) + 1) % WatermarkTemplate.entries.size
                    viewModel.setWatermark(WatermarkTemplate.entries[idx])
                }
            }
        }
    }
}

@Composable
fun LookAndShadersDrawer(
    state: StarlightUiState,
    backdrop: Backdrop?,
    viewModel: StarlightViewModel,
    onImportCustomLut: () -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    val s = state.settings
    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 26.dp
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("BRAND COLOR SCIENCE, LUTS & SHADERS", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = palette.accent, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuickChip("+ .CUBE LUT", s.customLutUri.isNotBlank()) { onImportCustomLut() }
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close looks", tint = palette.textSecondary)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ColorScienceLook.entries.forEach { look ->
                    val selected = s.colorLook == look
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.28f) else palette.surfaceCard)
                            .border(1.dp, if (selected) palette.accent else palette.borderSpecular, RoundedCornerShape(14.dp))
                            .clickable { viewModel.setLook(look) }
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(look.shortLabel, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (selected) palette.accent else palette.textPrimary)
                        Text(look.brand, fontSize = 9.sp, color = palette.textSecondary)
                    }
                }
            }

            Text("Artistic Effects & Shaders", fontSize = 11.sp, color = palette.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ArtisticShaderEffect.entries.forEach { eff ->
                    QuickChip(eff.label, s.artisticShader == eff) { viewModel.setArtisticShader(eff) }
                }
            }

            CompactSliderRow("LUT Strength", s.lutIntensity, 0f..1f, "${(s.lutIntensity * 100).toInt()}%") { v ->
                viewModel.updateSettings { it.copy(lutIntensity = v) }
            }
            CompactSliderRow("AI Beauty", s.beautyStrength, 0f..1f, "${(s.beautyStrength * 100).toInt()}%") { v ->
                viewModel.updateSettings { it.copy(beautyStrength = v) }
            }
            CompactSliderRow("Optical Vignette", s.vignetteStrength, 0f..1f, "${(s.vignetteStrength * 100).toInt()}%") { v ->
                viewModel.updateSettings { it.copy(vignetteStrength = v) }
            }
        }
    }
}

@Composable
fun ArAndMusicStudioDrawer(
    state: StarlightUiState,
    backdrop: Backdrop?,
    viewModel: StarlightViewModel,
    onImportObjModel: () -> Unit,
    onImportCustomBg: () -> Unit,
    onImportSong: () -> Unit,
    onImportAlbumArt: () -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    val ar = state.arState
    var lyricsDraft by remember(ar.musicStudio.lyricsLines) {
        mutableStateOf(ar.musicStudio.lyricsLines.joinToString("\n"))
    }

    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 26.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("3D AR · FACE TRY-ON · BG SWAP · 3D MUSIC", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = palette.secondaryAccent, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    QuickChip("Clear", false) { viewModel.clearArScene() }
                    IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close AR studio", tint = palette.textSecondary)
                    }
                }
            }

            Text("3D Face Try-On (Live Pose Tracking)", fontSize = 11.sp, color = palette.textSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FaceTryOnProp.entries.forEach { prop ->
                    QuickChip(prop.label, ar.faceProp == prop) { viewModel.setFaceTryOn(prop) }
                }
            }

            Text("Live Background Swap", fontSize = 11.sp, color = palette.textSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LiveBackgroundMode.entries.forEach { bg ->
                    QuickChip(bg.label, ar.backgroundMode == bg) {
                        if (bg == LiveBackgroundMode.CUSTOM_PHOTO) onImportCustomBg()
                        else viewModel.setLiveBackground(bg)
                    }
                }
            }

            Text("Spawn 3D Models in Live Space (${ar.spawnedObjects.size} active)", fontSize = 11.sp, color = palette.textSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickChip("+ Import .OBJ", false) { onImportObjModel() }
                BuiltIn3dPreset.entries.filter { it != BuiltIn3dPreset.IMPORTED_OBJ }.forEach { preset ->
                    QuickChip(preset.label, false) { viewModel.spawn3dPreset(preset) }
                }
            }

            Text("Live Emoji Stickers", fontSize = 11.sp, color = palette.textSecondary)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("✨", "🔥", "❤️", "📸", "🎵", "👑", "😎", "🌙").forEach { em ->
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(palette.surfaceCard)
                            .clickable { viewModel.addEmojiSticker(em) },
                        contentAlignment = Alignment.Center
                    ) { Text(em, fontSize = 18.sp) }
                }
            }

            // 3D AI Music Video Studio block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceCard)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        Text("3D AI Music Studio · ${ar.musicStudio.songTitle.take(18)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    }
                    IconButton(onClick = { viewModel.toggleMusicPlayback() }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            if (ar.musicStudio.isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = "Play or stop 3D music",
                            tint = palette.accent
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickChip("Import Song", ar.musicStudio.songUri.isNotBlank()) { onImportSong() }
                    QuickChip("Album Art", ar.musicStudio.albumArtUri.isNotBlank()) { onImportAlbumArt() }
                    QuickChip("Green Screen", ar.musicStudio.greenScreenMode) { viewModel.toggleMusicGreenScreen() }
                }
                OutlinedTextField(
                    value = lyricsDraft,
                    onValueChange = {
                        lyricsDraft = it
                        viewModel.updateMusicLyrics(it)
                    },
                    label = { Text("3D Floating Lyrics (1 line per card)", fontSize = 10.sp) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2
                )
            }
        }
    }
}

@Composable
fun ScreenGlowControlDrawer(
    state: StarlightUiState,
    backdrop: Backdrop?,
    viewModel: StarlightViewModel,
    onClose: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    val s = state.settings
    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 24.dp
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("STUDIO FILL-LIGHT & FACE GLOW", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, color = palette.secondaryAccent, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickChip(if (s.screenGlowEnabled) "GLOW ON" else "GLOW OFF", s.screenGlowEnabled) {
                        viewModel.updateSettings { it.copy(screenGlowEnabled = !it.screenGlowEnabled) }
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close glow", tint = palette.textSecondary)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScreenGlowShape.entries.forEach { shape ->
                    QuickChip(shape.label, s.screenGlowShape == shape) {
                        viewModel.updateSettings { it.copy(screenGlowShape = shape, screenGlowEnabled = true) }
                    }
                }
            }
            CompactSliderRow("Warm ↔ Cold", s.screenGlowKelvin.toFloat(), 2700f..7500f, "${s.screenGlowKelvin}K") { v ->
                viewModel.updateSettings { it.copy(screenGlowKelvin = v.toInt(), screenGlowEnabled = true) }
            }
            CompactSliderRow("Intensity", s.screenGlowBrightness, 0.2f..1f, "${(s.screenGlowBrightness * 100).toInt()}%") { v ->
                viewModel.updateSettings { it.copy(screenGlowBrightness = v, screenGlowEnabled = true) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoreModesGridSheet(
    activeMode: CaptureMode,
    backdrop: Backdrop?,
    onSelectMode: (CaptureMode) -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 28.dp,
        accentBorder = true
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("ALL STARLIGHT MODES (18)", fontFamily = JetBrainsMonoFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = palette.accent)
                IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close modes", tint = palette.textSecondary)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CaptureMode.entries.forEach { mode ->
                    val selected = mode == activeMode
                    Column(
                        modifier = Modifier
                            .width(102.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) palette.accent.copy(alpha = 0.25f) else palette.surfaceCard)
                            .border(1.dp, if (selected) palette.accent else palette.borderSpecular, RoundedCornerShape(16.dp))
                            .clickable { onSelectMode(mode) }
                            .padding(10.dp)
                    ) {
                        Text(mode.label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (selected) palette.accent else palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(mode.subtitle, fontSize = 9.sp, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun LiveAiTalkPanel(
    state: StarlightUiState,
    backdrop: Backdrop?,
    viewModel: StarlightViewModel,
    onStartVoiceListen: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    var promptText by remember { mutableStateOf("") }
    var vaultName by remember { mutableStateOf("") }

    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 24.dp,
        accentBorder = true
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Text("LIVE TALK-TO-AI · ${state.settings.aiBackendMode.label}", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
                }
                if (state.aiTalkBusy) {
                    Text("THINKING...", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = palette.secondaryAccent)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 120.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(state.aiTalkHistory.takeLast(4)) { turn ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (turn.isUser) palette.accent.copy(alpha = 0.22f) else palette.surfaceCard)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = if (turn.isUser) "You: ${turn.text}" else turn.text,
                            fontSize = 12.sp,
                            color = palette.textPrimary
                        )
                        if (turn.backend.isNotBlank()) {
                            Text(turn.backend, fontSize = 9.sp, fontFamily = JetBrainsMonoFontFamily, color = palette.textSecondary)
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onStartVoiceListen,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Speak to AI", tint = Color.White)
                }
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    placeholder = { Text("Ask AI or say 'take photo'...", fontSize = 12.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                IconButton(
                    onClick = {
                        if (promptText.isNotBlank()) {
                            viewModel.sendAiTalkPrompt(promptText)
                            promptText = ""
                        }
                    },
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceCard)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send prompt", tint = palette.secondaryAccent)
                }
            }

            // Quick Face/Object Memory Vault Enrollment Row
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = vaultName,
                    onValueChange = { vaultName = it },
                    placeholder = { Text("Name face/object...", fontSize = 11.sp) },
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )
                QuickChip("Save Face", false) {
                    viewModel.enrollCurrentFace(vaultName.ifBlank { "Friend" }, "Enrolled live")
                    vaultName = ""
                }
                QuickChip("Save Obj", false) {
                    viewModel.enrollCurrentObject(vaultName.ifBlank { "Item" }, "Enrolled live")
                    vaultName = ""
                }
            }
        }
    }
}

@Composable
fun QrTranslateAndDocCard(
    state: StarlightUiState,
    backdrop: Backdrop?,
    viewModel: StarlightViewModel
) {
    val palette = LocalStarlightPalette.current
    StarlightGlassBox(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        backdrop = backdrop,
        cornerRadius = 20.dp
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (state.captureMode == CaptureMode.DOCUMENT) {
                Text("AI DOCUMENT ENHANCER", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = palette.accent, fontWeight = FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DocumentEnhanceMode.entries.forEach { m ->
                        QuickChip(m.label, state.docMode == m) { viewModel.setDocumentMode(m) }
                    }
                }
            } else {
                Text("AI QR · BARCODE · LIVE LOCAL TRANSLATE", fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = palette.secondaryAccent, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("hi" to "Hindi", "es" to "Spanish", "ja" to "Japanese", "fr" to "French", "de" to "German").forEach { (code, lbl) ->
                        QuickChip(lbl, state.translateTargetLang == code) { viewModel.setTranslateTargetLang(code) }
                    }
                }
                state.vision.scannedCode?.let { code ->
                    Text("${code.formatLabel}: ${code.rawValue}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4ADE80))
                }
                if (state.vision.recognizedText.isNotBlank()) {
                    Text("OCR: ${state.vision.recognizedText.take(90)}", fontSize = 11.sp, color = palette.textPrimary)
                }
                if (state.vision.translatedText.isNotBlank()) {
                    Text("Translated: ${state.vision.translatedText.take(110)}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = palette.secondaryAccent)
                }
            }
        }
    }
}

@Composable
fun QuickChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalStarlightPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.28f) else palette.surfaceCard)
            .border(0.9.dp, if (selected) palette.accent else palette.borderSpecular, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) palette.textPrimary else palette.textSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit
) {
    val palette = LocalStarlightPalette.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 11.sp, color = palette.textSecondary, modifier = Modifier.width(86.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.weight(1f).height(26.dp),
            colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
        )
        Text(valueLabel, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp, color = palette.textPrimary, modifier = Modifier.width(42.dp))
    }
}
