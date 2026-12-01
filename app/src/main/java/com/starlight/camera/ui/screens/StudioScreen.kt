package com.starlight.camera.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.starlight.camera.R
import com.starlight.camera.data.StarlightMediaItem
import com.starlight.camera.ui.components.StarlightRainbowBar
import com.starlight.camera.ui.theme.JetBrainsMonoFamily
import com.starlight.camera.ui.theme.SpaceGroteskFamily
import com.starlight.camera.ui.theme.StarlightColors
import com.starlight.camera.viewmodel.StarlightViewModel
import java.io.File
import java.util.Locale

private enum class StudioFilter(val label: String) {
    ALL("All"),
    UPSCALED("Upscaled SR"),
    PHOTOS("Photos"),
    VIDEOS("Videos")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    viewModel: StarlightViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeFilter by remember { mutableStateOf(StudioFilter.ALL) }
    var inspectedItem by remember { mutableStateOf<StarlightMediaItem?>(null) }

    // Zero-permission Android Photo Picker (Google Play policy compliant)
    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importAndOptionallyUpscale(uri)
        }
    }

    val filtered = remember(state.mediaItems, activeFilter) {
        when (activeFilter) {
            StudioFilter.ALL -> state.mediaItems
            StudioFilter.UPSCALED -> state.mediaItems.filter { it.isUpscaled }
            StudioFilter.PHOTOS -> state.mediaItems.filter { !it.isVideo }
            StudioFilter.VIDEOS -> state.mediaItems.filter { it.isVideo }
        }
    }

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
                        modifier = Modifier.testTag("studio_back_button")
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
                            text = stringResource(R.string.studio_title),
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = StarlightColors.Periwinkle
                        )
                        Text(
                            text = "${state.mediaItems.size} items · Local GLES2 / Lanczos3 SR",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = StarlightColors.TextSecondary
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    mediaPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                containerColor = StarlightColors.StarlightCyan,
                contentColor = StarlightColors.OnStarlightCyan,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("studio_import_fab")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = stringResource(R.string.cd_import_media)
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Live SR processing progress strip
            if (state.isProcessingSr) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StarlightColors.ElevatedSurface)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = state.srStatusText ?: "Running Starlight SR...",
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = StarlightColors.StarlightCyan
                    )
                    Spacer(Modifier.height(6.dp))
                    StarlightRainbowBar(isRunning = true, progress = state.srProgress)
                }
            }

            // Filter row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StudioFilter.entries.forEach { filter ->
                    val selected = filter == activeFilter
                    FilterChip(
                        selected = selected,
                        onClick = { activeFilter = filter },
                        label = {
                            Text(
                                text = filter.label,
                                fontFamily = SpaceGroteskFamily,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StarlightColors.Periwinkle,
                            selectedLabelColor = StarlightColors.OnPeriwinkle,
                            containerColor = StarlightColors.ElevatedSurface,
                            labelColor = StarlightColors.TextSecondary
                        ),
                        modifier = Modifier.testTag("filter_${filter.name.lowercase(Locale.US)}")
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.widthIn(max = 360.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(StarlightColors.ElevatedSurface)
                                .border(1.dp, StarlightColors.GlassBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = StarlightColors.StarlightCyan,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.studio_empty_title),
                            fontFamily = SpaceGroteskFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = StarlightColors.TextPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.studio_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StarlightColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = {
                                mediaPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                )
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StarlightColors.Periwinkle,
                                contentColor = StarlightColors.OnPeriwinkle
                            ),
                            modifier = Modifier.testTag("studio_empty_import_button")
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.studio_import_cta), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.file.absolutePath }) { item ->
                        MediaGridCard(
                            item = item,
                            onClick = { inspectedItem = item }
                        )
                    }
                }
            }
        }
    }

    inspectedItem?.let { item ->
        MediaInspectorSheet(
            item = item,
            isProcessingSr = state.isProcessingSr,
            defaultScale = state.settings.upscaleScale,
            onDismiss = { inspectedItem = null },
            onUpscale = { scale ->
                viewModel.upscaleMediaItem(item, overrideScale = scale)
                inspectedItem = null
            },
            onShare = {
                try {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        item.file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = if (item.isVideo) "video/mp4" else "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share Starlight capture"))
                } catch (_: Throwable) {
                    viewModel.showBanner("Unable to share file")
                }
            },
            onDelete = {
                viewModel.deleteMediaItem(item)
                inspectedItem = null
            }
        )
    }
}

@Composable
private fun MediaGridCard(
    item: StarlightMediaItem,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag("media_card_${item.file.name}")
            .fillMaxWidth()
            .aspectRatio(0.82f)
            .clip(RoundedCornerShape(18.dp))
            .background(StarlightColors.ElevatedSurface)
            .border(
                width = if (item.isUpscaled) 1.5.dp else 1.dp,
                color = if (item.isUpscaled) StarlightColors.StarlightCyan.copy(alpha = 0.7f)
                else StarlightColors.DividerSubtle,
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
    ) {
        if (!item.isVideo) {
            AsyncImage(
                model = item.file,
                contentDescription = item.file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(listOf(Color(0xFF192234), Color(0xFF0E121B)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayCircleOutline,
                    contentDescription = "Video capture",
                    tint = StarlightColors.Periwinkle,
                    modifier = Modifier.size(44.dp)
                )
            }
        }

        // Top badges
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (item.isUpscaled) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(StarlightColors.StarlightCyan)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "✦ SR",
                        fontFamily = SpaceGroteskFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = StarlightColors.OnStarlightCyan
                    )
                }
            }
            if (item.megapixels >= 0.5f && !item.isVideo) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xB80E121C))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f MP", item.megapixels),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 9.5.sp,
                        color = Color.White
                    )
                }
            }
        }

        // Bottom gradient caption
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xD90A0C12)))
                )
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = item.file.name,
                fontFamily = SpaceGroteskFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${item.resolutionLabel} · ${formatSize(item.sizeBytes)}",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.5.sp,
                color = StarlightColors.TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaInspectorSheet(
    item: StarlightMediaItem,
    isProcessingSr: Boolean,
    defaultScale: Int,
    onDismiss: () -> Unit,
    onUpscale: (Int) -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var selectedScale by remember { mutableStateOf(defaultScale) }
    var compareSplit by remember { mutableFloatStateOf(0.5f) }
    var showCompare by remember { mutableStateOf(item.originalCounterpart != null && !item.isVideo) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = StarlightColors.ElevatedSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.file.name,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = StarlightColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.resolutionLabel} · ${formatSize(item.sizeBytes)}" +
                            if (!item.isVideo && item.megapixels > 0f) {
                                String.format(Locale.US, " · %.1f MP", item.megapixels)
                            } else "",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        color = StarlightColors.Periwinkle
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.testTag("inspector_share_button")) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_share),
                        tint = StarlightColors.TextPrimary
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("inspector_delete_button")) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete),
                        tint = StarlightColors.RecordRed
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (!item.isVideo) {
                val originalFile = item.originalCounterpart
                if (showCompare && originalFile != null && originalFile.exists()) {
                    BeforeAfterSplitView(
                        originalFile = originalFile,
                        upscaledFile = item.file,
                        splitFraction = compareSplit,
                        onSplitChange = { compareSplit = it }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Drag horizontally to compare Original vs Starlight SR",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = StarlightColors.TextSecondary,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                } else {
                    AsyncImage(
                        model = item.file,
                        contentDescription = item.file.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            if (!item.isUpscaled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(2, 3, 4).forEach { scale ->
                        val active = selectedScale == scale
                        Box(
                            modifier = Modifier
                                .testTag("inspector_scale_${scale}x")
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) StarlightColors.Periwinkle else Color(0xFF252A36))
                                .clickable { selectedScale = scale },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${scale}x SR",
                                fontFamily = SpaceGroteskFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (active) StarlightColors.OnPeriwinkle else StarlightColors.TextPrimary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onUpscale(selectedScale) },
                    enabled = !isProcessingSr,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StarlightColors.StarlightCyan,
                        contentColor = StarlightColors.OnStarlightCyan
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("inspector_run_sr_button")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (item.isVideo) "Run Starlight Video SR (${selectedScale}x)"
                        else "${stringResource(R.string.studio_upscale_now)} (${selectedScale}x)",
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (item.originalCounterpart != null && !item.isVideo) {
                Button(
                    onClick = { showCompare = !showCompare },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StarlightColors.Periwinkle,
                        contentColor = StarlightColors.OnPeriwinkle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("inspector_toggle_compare_button")
                ) {
                    Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (showCompare) "Show Full Upscaled Photo" else "Compare Original vs SR")
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun BeforeAfterSplitView(
    originalFile: File,
    upscaledFile: File,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit
) {
    var containerWidthPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
            .onSizeChanged { containerWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val next = (change.position.x / containerWidthPx).coerceIn(0.08f, 0.92f)
                    onSplitChange(next)
                }
            }
    ) {
        // Right side: Upscaled Starlight SR
        AsyncImage(
            model = upscaledFile,
            contentDescription = "Starlight SR upscaled image",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Left side: Original clipped to splitFraction
        Box(
            modifier = Modifier
                .fillMaxWidth(splitFraction)
                .fillMaxHeight()
                .clip(RectangleShape)
                .clipToBounds()
        ) {
            AsyncImage(
                model = originalFile,
                contentDescription = "Original image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Labels
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(CircleShape)
                .background(Color(0xB8000000))
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text("ORIGINAL", fontFamily = JetBrainsMonoFamily, fontSize = 9.sp, color = Color.White)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(CircleShape)
                .background(StarlightColors.StarlightCyan)
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Text(
                "✦ STARLIGHT SR",
                fontFamily = JetBrainsMonoFamily,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = StarlightColors.OnStarlightCyan
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
