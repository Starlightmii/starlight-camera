package com.starlight.camera.data

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.starlight.camera.StarlightEngineBridge
import com.starlight.camera.StarlightProgressNotifier
import com.starlight.camera.StarlightSR
import com.starlight.camera.StarlightSRDefault
import com.starlight.camera.StarlightVideoSR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StarlightMediaItem(
    val file: File,
    val isVideo: Boolean,
    val isUpscaled: Boolean,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val timestampMs: Long,
    val originalCounterpart: File? = null
) {
    val megapixels: Float
        get() = if (width > 0 && height > 0) (width.toLong() * height.toLong()) / 1_000_000f else 0f

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "Unknown"
}

data class UpscaleResult(
    val success: Boolean,
    val outputFile: File?,
    val durationMs: Long,
    val engineLabel: String,
    val message: String
)

class MediaRepository(private val context: Context) {
    private val appContext = context.applicationContext

    fun mediaDir(): File {
        val base = appContext.getExternalFilesDir(Environment.DIRECTORY_DCIM)
            ?: File(appContext.filesDir, "DCIM")
        val dir = File(base, "Starlight")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun createCaptureFile(prefix: String, isVideo: Boolean, smartNaming: Boolean): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val ext = if (isVideo) "mp4" else "jpg"
        val cleanPrefix = if (smartNaming) prefix else if (isVideo) "VID" else "IMG"
        val suffix = if (smartNaming) "_Starlight" else ""
        return File(mediaDir(), "${cleanPrefix}_${stamp}${suffix}.$ext")
    }

    suspend fun listMedia(): List<StarlightMediaItem> = withContext(Dispatchers.IO) {
        val dir = mediaDir()
        val files = dir.listFiles { f ->
            f.isFile && f.length() > 0L && (
                f.name.endsWith(".jpg", true) ||
                    f.name.endsWith(".jpeg", true) ||
                    f.name.endsWith(".png", true) ||
                    f.name.endsWith(".mp4", true)
                )
        }?.sortedByDescending { it.lastModified() } ?: emptyList()

        val byStem = files.filterNot { isUpscaledName(it.name) }
            .associateBy { normalizedStem(it.name) }

        files.map { file ->
            val isVideo = file.name.endsWith(".mp4", true)
            val isUpscaled = isUpscaledName(file.name)
            val (w, h) = if (isVideo) readVideoBounds(file) else readImageBounds(file)
            val counterpart = if (isUpscaled) {
                val rawStem = file.nameWithoutExtension
                    .removePrefix("Upscaled_")
                    .replace(Regex("_\\d+$"), "")
                byStem[rawStem]
            } else {
                null
            }
            StarlightMediaItem(
                file = file,
                isVideo = isVideo,
                isUpscaled = isUpscaled,
                width = w,
                height = h,
                sizeBytes = file.length(),
                timestampMs = file.lastModified(),
                originalCounterpart = counterpart
            )
        }
    }

    suspend fun importFromUri(uri: Uri): File? = withContext(Dispatchers.IO) {
        try {
            val mime = appContext.contentResolver.getType(uri) ?: "image/jpeg"
            val isVideo = mime.startsWith("video/")
            val target = createCaptureFile(
                prefix = if (isVideo) "Video" else "Photo",
                isVideo = isVideo,
                smartNaming = true
            )
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            }
            if (target.exists() && target.length() > 0L) {
                StarlightEngineBridge.logInfo("Imported external media: ${target.name} (${target.length()} B)")
                target
            } else {
                target.delete()
                null
            }
        } catch (t: Throwable) {
            StarlightEngineBridge.logJob("Import failed: ${t.message}")
            null
        }
    }

    suspend fun publishToSystemGallery(file: File, isVideo: Boolean) = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() == 0L) return@withContext
        try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, if (isVideo) "video/mp4" else "image/jpeg")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        if (isVideo) "${Environment.DIRECTORY_DCIM}/Starlight"
                        else "${Environment.DIRECTORY_DCIM}/Starlight"
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val collection = if (isVideo) {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
            val uri = appContext.contentResolver.insert(collection, values) ?: return@withContext
            appContext.contentResolver.openOutputStream(uri)?.use { out ->
                FileInputStream(file).use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                appContext.contentResolver.update(uri, done, null, null)
            }
        } catch (_: Throwable) {
            // Best effort export; app-scoped copy remains accessible in Starlight Studio
        }
    }

    suspend fun upscalePhoto(
        source: File,
        settings: StarlightSettings,
        isManualTrigger: Boolean,
        onProgress: (Int) -> Unit
    ): UpscaleResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        if (!source.exists() || source.length() == 0L) {
            return@withContext UpscaleResult(false, null, 0L, "None", "Source photo not found")
        }
        val beforeNames = mediaDir().list()?.toSet() ?: emptySet()
        val maxQuality = settings.photoQuality == PhotoQualityPreset.MAX && !settings.potatoMode
        val effectiveScale = StarlightEngineBridge.photoScale(appContext, settings.upscaleScale)
        val maxPixels = StarlightEngineBridge.photoCap(appContext, maxQuality)
        val quality = StarlightEngineBridge.photoQuality(appContext, maxQuality)
        val sharpen = if (settings.potatoMode) {
            settings.sharpenStrength.coerceAtMost(0.30f)
        } else {
            settings.sharpenStrength.coerceIn(0.10f, 1.00f)
        }
        val engineLabel = when {
            maxQuality && settings.hardwareAcceleration -> "Starlight SR vMax (GLES2 / Lanczos3)"
            maxQuality -> "Starlight SR vMax (Lanczos3 CPU)"
            else -> "Starlight SR Default (2x+2x Bicubic)"
        }

        onProgress(15)
        StarlightProgressNotifier.update(appContext, "Starlight Photo SR", 20)
        StarlightEngineBridge.logJob(
            "photo_sr start file=${source.name} scale=${effectiveScale}x maxPx=$maxPixels maxQ=$maxQuality"
        )

        val ok = try {
            onProgress(40)
            if (maxQuality) {
                StarlightSR.process(appContext, source, effectiveScale, quality, maxPixels, sharpen)
            } else {
                StarlightSRDefault.process(appContext, source, effectiveScale, quality, maxPixels, sharpen)
            }
        } catch (oom: OutOfMemoryError) {
            StarlightEngineBridge.logJob("photo_sr OOM retry at 16MP: ${oom.message}")
            System.gc()
            try {
                StarlightSRDefault.process(appContext, source, 2, 95, 16_000_000L, 0.20f)
            } catch (_: Throwable) {
                false
            }
        } catch (t: Throwable) {
            StarlightEngineBridge.logJob("photo_sr error: ${t.message}")
            false
        }

        onProgress(90)
        StarlightProgressNotifier.stop(appContext)
        val elapsed = System.currentTimeMillis() - started

        if (!ok) {
            onProgress(100)
            return@withContext UpscaleResult(
                success = false,
                outputFile = null,
                durationMs = elapsed,
                engineLabel = engineLabel,
                message = "Photo already at megapixel cap or unsupported format"
            )
        }

        val created = mediaDir().listFiles()
            ?.filter { it.isFile && it.name !in beforeNames && it.name.startsWith("Upscaled_") }
            ?.maxByOrNull { it.lastModified() }

        if (created != null) {
            publishToSystemGallery(created, isVideo = false)
            if (!isManualTrigger && settings.deleteOriginalAfterUpscale && source.exists()) {
                source.delete()
            }
        }

        onProgress(100)
        val (w, h) = created?.let { readImageBounds(it) } ?: (0 to 0)
        val mp = if (w > 0 && h > 0) String.format(Locale.US, "%.1f MP", (w.toLong() * h) / 1_000_000f) else ""
        UpscaleResult(
            success = created != null,
            outputFile = created,
            durationMs = elapsed,
            engineLabel = engineLabel,
            message = if (created != null) {
                "Saved ${created.name} ($mp in ${String.format(Locale.US, "%.1fs", elapsed / 1000f)})"
            } else {
                "Upscale finished"
            }
        )
    }

    suspend fun upscaleVideo(
        source: File,
        settings: StarlightSettings,
        onProgress: (Int) -> Unit
    ): UpscaleResult = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        if (!source.exists() || source.length() == 0L) {
            return@withContext UpscaleResult(false, null, 0L, "Video SR", "Source video not found")
        }
        val beforeNames = mediaDir().list()?.toSet() ?: emptySet()
        val effectiveScale = if (settings.potatoMode) 2 else settings.upscaleScale.coerceIn(2, 4)
        onProgress(10)
        StarlightEngineBridge.logJob("video_sr start file=${source.name} scale=${effectiveScale}x")

        val ok = try {
            StarlightVideoSR.process(appContext, source, effectiveScale, 30, 0)
        } catch (t: Throwable) {
            StarlightEngineBridge.logJob("video_sr error: ${t.message}")
            false
        }

        val elapsed = System.currentTimeMillis() - started
        onProgress(100)

        val created = mediaDir().listFiles()
            ?.filter { it.isFile && it.name !in beforeNames && it.name.startsWith("Upscaled_") }
            ?.maxByOrNull { it.lastModified() }

        if (created != null) {
            publishToSystemGallery(created, isVideo = true)
        }

        UpscaleResult(
            success = ok,
            outputFile = created,
            durationMs = elapsed,
            engineLabel = "Starlight Video SR (Two-Pass GLES2)",
            message = if (ok) {
                "4K Video SR saved in ${String.format(Locale.US, "%.1fs", elapsed / 1000f)}"
            } else {
                "Video SR skipped (already at tier ceiling or codec unsupported)"
            }
        )
    }

    fun deleteMedia(file: File): Boolean = try {
        file.delete()
    } catch (_: Throwable) {
        false
    }

    private fun readImageBounds(file: File): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
    }

    private fun readVideoBounds(file: File): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            w to h
        } catch (_: Throwable) {
            0 to 0
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun isUpscaledName(name: String): Boolean =
        name.startsWith("Upscaled_") || name.contains("_Upscaled")

    private fun normalizedStem(name: String): String {
        val noExt = name.substringBeforeLast('.')
        val stripped = noExt.replace("_Starlight", "").replace("_Upscaled", "")
        return when {
            stripped.startsWith("DSC_") || stripped.startsWith("IMG_") ||
                stripped.startsWith("VID_") || stripped.startsWith("TIMELAPSE_") ->
                stripped.substringAfter('_')
            else -> stripped
        }
    }
}
