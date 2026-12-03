package com.starlight.camera.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.starlight.camera.data.StarlightMediaItem
import com.starlight.camera.platform.ColorOsGalleryBridge
import com.starlight.camera.ui.theme.JetBrainsMonoFontFamily
import com.starlight.camera.ui.theme.LocalStarlightPalette
import com.starlight.camera.ui.theme.SpaceGroteskFontFamily
import com.starlight.camera.viewmodel.StarlightViewModel
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    viewModel: StarlightViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalStarlightPalette.current
    val items = uiState.mediaItems

    var selectedPath by remember { mutableStateOf<String?>(null) }
    val activeItem: StarlightMediaItem? = remember(items, selectedPath) {
        items.firstOrNull { it.file.absolutePath == selectedPath } ?: items.firstOrNull()
    }
    var compareEnabled by remember { mutableStateOf(false) }
    var compareSplit by remember { mutableFloatStateOf(0.5f) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalMedia(uri, autoUpscale = false)
        }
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
                    IconButton(onClick = onBack, modifier = Modifier.testTag("studio_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.textPrimary)
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Starlight Studio & Gallery",
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "${items.size} captures · StarUpscale GPU & Optical-Flow 60fps",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            color = palette.accent
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        },
                        modifier = Modifier.testTag("studio_import_button")
                    ) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Import media", tint = palette.textPrimary)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Ultra processing progress bar
            if (uiState.isProcessingSr) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceCard)
                        .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${uiState.srStatusText ?: "Processing..."} (${uiState.srProgress}%)",
                        color = palette.textPrimary,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp
                    )
                    LinearProgressIndicator(
                        progress = { (uiState.srProgress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = palette.accent
                    )
                }
            }

            // Main preview / Before-After comparison stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black)
                    .border(1.dp, palette.borderSpecular, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (activeItem == null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(palette.surfaceCard)
                                .border(1.5.dp, palette.accent.copy(alpha = 0.7f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Empty Starlight Studio",
                                tint = palette.accent,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = "STARLIGHT STUDIO READY",
                            color = palette.textPrimary,
                            fontFamily = SpaceGroteskFontFamily,
                            fontSize = 17.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Capture a photo/video or tap the top-right Photo Picker to run StarUpscale GPU & Optical-Flow 60fps.",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                } else if (compareEnabled && !activeItem.isVideo && activeItem.originalCounterpart != null) {
                    BeforeAfterComparisonView(
                        beforeFile = activeItem.originalCounterpart,
                        afterFile = activeItem.file,
                        split = compareSplit
                    )
                } else {
                    AsyncImage(
                        model = activeItem.file,
                        contentDescription = activeItem.file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (activeItem.isVideo) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(Color(0xAA000000))
                                .clickable {
                                    if (!ColorOsGalleryBridge.tryOpenInColorOsGallery(context, activeItem.file, isVideo = true)) {
                                        viewModel.showBanner("ColorOS Gallery2 unavailable on this device")
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.PlayCircle, contentDescription = "Play video", tint = Color.White, modifier = Modifier.size(38.dp))
                        }
                    }
                }

                if (activeItem != null) {
                    val mp = String.format(Locale.US, "%.1f MP", activeItem.megapixels)
                    val mb = String.format(Locale.US, "%.2f MB", activeItem.sizeBytes / (1024f * 1024f))
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xB8090C12))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${activeItem.file.name} · ${activeItem.resolutionLabel} ($mp · $mb)",
                            color = Color.White,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp
                        )
                    }
                }
            }

            // Before/After slider when comparing upscaled vs original
            if (activeItem != null && !activeItem.isVideo && activeItem.originalCounterpart != null && compareEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("ORIGINAL", color = palette.textSecondary, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)
                    Slider(
                        value = compareSplit,
                        onValueChange = { compareSplit = it },
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent)
                    )
                    Text("STARUPSCALE", color = palette.accent, fontFamily = JetBrainsMonoFontFamily, fontSize = 10.sp)
                }
            }

            // Action toolbar for active capture
            if (activeItem != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioPillButton(
                        icon = Icons.Filled.AutoAwesome,
                        label = if (activeItem.isVideo) "4K Video SR" else "StarUpscale",
                        accent = true,
                        modifier = Modifier.weight(1f).testTag("studio_upscale_button"),
                        onClick = {
                            if (activeItem.isVideo) viewModel.upscaleVideo(activeItem.file)
                            else viewModel.upscalePhoto(activeItem.file, isManualTrigger = true)
                        }
                    )
                    if (activeItem.isVideo) {
                        StudioPillButton(
                            icon = Icons.Filled.SlowMotionVideo,
                            label = "60fps AI",
                            accent = false,
                            modifier = Modifier.weight(1f).testTag("studio_interpolate_button"),
                            onClick = { viewModel.runOpticalFlowFrameInterpolation(activeItem.file) }
                        )
                    } else if (activeItem.originalCounterpart != null) {
                        StudioPillButton(
                            icon = Icons.Filled.Compare,
                            label = if (compareEnabled) "Single" else "Compare",
                            accent = compareEnabled,
                            modifier = Modifier.weight(1f),
                            onClick = { compareEnabled = !compareEnabled }
                        )
                    }
                    StudioPillButton(
                        icon = Icons.AutoMirrored.Filled.OpenInNew,
                        label = "Gallery2",
                        accent = false,
                        modifier = Modifier.weight(1f).testTag("studio_gallery2_button"),
                        onClick = {
                            val opened = ColorOsGalleryBridge.tryOpenInColorOsGallery(context, activeItem.file, activeItem.isVideo)
                            if (!opened) viewModel.showBanner("Showing inside Starlight Studio (ColorOS Gallery2 not present)")
                        }
                    )
                    IconButton(
                        onClick = { shareMediaFile(context, activeItem.file, activeItem.isVideo) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceCard)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "Share", tint = palette.textPrimary)
                    }
                    IconButton(
                        onClick = {
                            viewModel.deleteMedia(activeItem)
                            selectedPath = null
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.surfaceCard)
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = palette.dangerRed)
                    }
                }
            }

            // Filmstrip thumbnail rail
            if (items.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items, key = { it.file.absolutePath }) { item ->
                        val isSel = item.file.absolutePath == activeItem?.file?.absolutePath
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isSel) 2.dp else 1.dp,
                                    color = if (isSel) palette.accent else palette.borderSpecular,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    selectedPath = item.file.absolutePath
                                    compareEnabled = false
                                }
                        ) {
                            AsyncImage(
                                model = item.file,
                                contentDescription = item.file.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (item.isUpscaled) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(palette.accent)
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                ) {
                                    Text("SR", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (item.isVideo) {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircle,
                                    contentDescription = "Video",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(3.dp)
                                        .size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BeforeAfterComparisonView(
    beforeFile: File,
    afterFile: File,
    split: Float
) {
    val palette = LocalStarlightPalette.current
    Box(modifier = Modifier.fillMaxSize()) {
        AsyncImage(
            model = afterFile,
            contentDescription = "Upscaled image",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(split.coerceIn(0.05f, 0.95f))
                .clipToBounds()
        ) {
            AsyncImage(
                model = beforeFile,
                contentDescription = "Original image",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(split.coerceIn(0.05f, 0.95f))
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(2.dp)
                    .background(palette.accent)
            )
        }
    }
}

@Composable
private fun StudioPillButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    accent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalStarlightPalette.current
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (accent) palette.accent else palette.surfaceCard)
            .border(1.dp, if (accent) palette.accent else palette.borderSpecular, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun shareMediaFile(context: android.content.Context, file: File, isVideo: Boolean) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (isVideo) "video/mp4" else "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share via Starlight Camera"))
    }
}
