package com.starlight.camera.ar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaPlayer
import android.net.Uri
import com.starlight.camera.ai.DetectedFaceTelemetry
import com.starlight.camera.sensors.DeviceSensorSnapshot
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class FaceTryOnProp(val key: String, val label: String) {
    NONE("none", "Off"),
    AVIATOR_GLASSES("aviator", "3D Aviator Shades"),
    CYBER_VISOR("cyber", "Neon Cyber Visor"),
    STUDIO_CAP("cap", "Rangefinder Cap"),
    CROWN_GOLD("crown", "Starlight Gold Crown"),
    ANIME_EARS("ears", "Anime Cat Ears"),
    HALO_STAR("halo", "Floating Halo")
}

enum class LiveBackgroundMode(val key: String, val label: String) {
    NONE("none", "Real World"),
    STUDIO_BOKEH("bokeh", "Studio Depth Blur"),
    GREEN_SCREEN("greenscreen", "Chroma Green Screen"),
    NEON_CYBER("neon", "Cyber Studio Grid"),
    COSMOS_STARLIGHT("cosmos", "Starlight Nebula"),
    CUSTOM_PHOTO("custom", "Custom Backdrop")
}

enum class BuiltIn3dPreset(val key: String, val label: String) {
    LEICA_PRISM("prism", "3D Optical Prism"),
    STARLIGHT_CRYSTAL("crystal", "Animated Star Crystal"),
    CYBER_CUBE("cube", "Holographic Cube"),
    MUSIC_STAGE("stage", "3D Music Visualizer"),
    IMPORTED_OBJ("imported", "Imported .OBJ Mesh")
}

data class Vec3(val x: Float, val y: Float, val z: Float)

data class Mesh3d(
    val name: String,
    val vertices: List<Vec3>,
    val edges: List<Pair<Int, Int>>,
    val colorHex: Int = Color.parseColor("#38BDF8")
)

data class Spawned3dObject(
    val id: String,
    val mesh: Mesh3d,
    val anchorAzimuthDeg: Float,
    val anchorPitchDeg: Float,
    val scale: Float = 1.0f,
    val animatedSpin: Boolean = true
)

data class LiveEmojiSticker(
    val id: String,
    val emoji: String,
    val normX: Float = 0.5f,
    val normY: Float = 0.35f,
    val scale: Float = 1.0f
)

data class Music3dStudioState(
    val active: Boolean = false,
    val songUri: String = "",
    val songTitle: String = "No Track Loaded",
    val albumArtUri: String = "",
    val lyricsLines: List<String> = listOf(
        "✦ STARLIGHT 3D MUSIC STUDIO ✦",
        "Import your song, cover art & lyrics",
        "Placed live in 3D AR space"
    ),
    val currentLyricIndex: Int = 0,
    val greenScreenMode: Boolean = false,
    val transparentCardMode: Boolean = true,
    val isPlaying: Boolean = false,
    val beatPulse: Float = 0f
)

data class ArStudioState(
    val faceProp: FaceTryOnProp = FaceTryOnProp.NONE,
    val backgroundMode: LiveBackgroundMode = LiveBackgroundMode.NONE,
    val customBgUri: String = "",
    val emojiStickers: List<LiveEmojiSticker> = emptyList(),
    val spawnedObjects: List<Spawned3dObject> = emptyList(),
    val musicStudio: Music3dStudioState = Music3dStudioState()
)

/**
 * Sensor-driven 3D Spatial AR Engine, 3D Face Try-On, Live Background Swap,
 * `.obj` 3D Model Loader, and 3D AI Music Video Compositor.
 * Works natively on sweet/sweetin without OEM ARCore dependencies and renders identically
 * on both live viewfinder and captured photos.
 * Credits: Starlight.
 */
class SpatialArEngine(private val context: Context) {
    private val appContext = context.applicationContext
    private var musicPlayer: MediaPlayer? = null
    private var cachedAlbumArt: Bitmap? = null
    private var cachedAlbumUri: String = ""
    private var cachedCustomBg: Bitmap? = null
    private var cachedCustomBgUri: String = ""

    fun builtInMesh(preset: BuiltIn3dPreset): Mesh3d = when (preset) {
        BuiltIn3dPreset.LEICA_PRISM -> Mesh3d(
            name = "Optical Prism",
            vertices = listOf(
                Vec3(0f, 1.1f, 0f),
                Vec3(-0.9f, -0.7f, 0.7f),
                Vec3(0.9f, -0.7f, 0.7f),
                Vec3(0f, -0.7f, -0.95f)
            ),
            edges = listOf(0 to 1, 0 to 2, 0 to 3, 1 to 2, 2 to 3, 3 to 1),
            colorHex = Color.parseColor("#E2231A")
        )
        BuiltIn3dPreset.STARLIGHT_CRYSTAL -> Mesh3d(
            name = "Starlight Crystal",
            vertices = listOf(
                Vec3(0f, 1.3f, 0f),
                Vec3(0.85f, 0f, 0f),
                Vec3(0f, 0f, 0.85f),
                Vec3(-0.85f, 0f, 0f),
                Vec3(0f, 0f, -0.85f),
                Vec3(0f, -1.3f, 0f)
            ),
            edges = listOf(
                0 to 1, 0 to 2, 0 to 3, 0 to 4,
                5 to 1, 5 to 2, 5 to 3, 5 to 4,
                1 to 2, 2 to 3, 3 to 4, 4 to 1
            ),
            colorHex = Color.parseColor("#38BDF8")
        )
        BuiltIn3dPreset.CYBER_CUBE, BuiltIn3dPreset.IMPORTED_OBJ -> Mesh3d(
            name = "Hologram Cube",
            vertices = listOf(
                Vec3(-0.75f, -0.75f, -0.75f), Vec3(0.75f, -0.75f, -0.75f),
                Vec3(0.75f, 0.75f, -0.75f), Vec3(-0.75f, 0.75f, -0.75f),
                Vec3(-0.75f, -0.75f, 0.75f), Vec3(0.75f, -0.75f, 0.75f),
                Vec3(0.75f, 0.75f, 0.75f), Vec3(-0.75f, 0.75f, 0.75f)
            ),
            edges = listOf(
                0 to 1, 1 to 2, 2 to 3, 3 to 0,
                4 to 5, 5 to 6, 6 to 7, 7 to 4,
                0 to 4, 1 to 5, 2 to 6, 3 to 7
            ),
            colorHex = Color.parseColor("#F5C36C")
        )
        BuiltIn3dPreset.MUSIC_STAGE -> Mesh3d(
            name = "3D Music Ring",
            vertices = (0 until 12).map { i ->
                val a = (i * 2.0 * PI / 12.0).toFloat()
                Vec3(cos(a) * 1.1f, sin(a) * 0.45f, sin(a * 2f) * 0.45f)
            },
            edges = (0 until 12).map { i -> i to ((i + 1) % 12) } + (0 until 6).map { i -> i to (i + 6) },
            colorHex = Color.parseColor("#FF6A00")
        )
    }

    /**
     * Parses a user-imported Wavefront `.obj` 3D mesh from SAF Uri into normalized wireframe/solid vertices.
     */
    fun parseObjMesh(uri: Uri, fallbackName: String = "Imported 3D"): Mesh3d? {
        return try {
            val verts = ArrayList<Vec3>()
            val edges = LinkedHashSet<Pair<Int, Int>>()
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream)).useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.startsWith("v ")) {
                            val p = line.split(Regex("\\s+"))
                            if (p.size >= 4) {
                                val x = p[1].toFloatOrNull() ?: 0f
                                val y = p[2].toFloatOrNull() ?: 0f
                                val z = p[3].toFloatOrNull() ?: 0f
                                if (verts.size < 600) verts.add(Vec3(x, y, z))
                            }
                        } else if (line.startsWith("f ") && edges.size < 1200) {
                            val p = line.split(Regex("\\s+")).drop(1)
                            val idxs = p.mapNotNull { tok ->
                                tok.substringBefore('/').toIntOrNull()?.let { it - 1 }
                            }.filter { it in verts.indices }
                            for (i in idxs.indices) {
                                val a = idxs[i]
                                val b = idxs[(i + 1) % idxs.size]
                                edges.add(if (a < b) a to b else b to a)
                            }
                        }
                    }
                }
            }
            if (verts.size < 3) return null
            // Normalize scale to unit cube [-1, 1]
            val maxCoord = verts.maxOf { maxOf(kotlin.math.abs(it.x), kotlin.math.abs(it.y), kotlin.math.abs(it.z)) }
                .coerceAtLeast(0.001f)
            val normVerts = verts.map { Vec3(it.x / maxCoord, it.y / maxCoord, it.z / maxCoord) }
            val finalEdges = if (edges.isNotEmpty()) edges.toList() else (0 until normVerts.size - 1).map { it to it + 1 }
            Mesh3d(fallbackName, normVerts, finalEdges, Color.parseColor("#00E5FF"))
        } catch (_: Throwable) {
            null
        }
    }

    fun startMusicPlayback(uriStr: String): Boolean {
        stopMusicPlayback()
        if (uriStr.isBlank()) return false
        return try {
            val mp = MediaPlayer().apply {
                setDataSource(appContext, Uri.parse(uriStr))
                isLooping = true
                prepare()
                start()
            }
            musicPlayer = mp
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun stopMusicPlayback() {
        try {
            musicPlayer?.stop()
            musicPlayer?.release()
        } catch (_: Throwable) {
        }
        musicPlayer = null
    }

    fun loadAlbumArt(uriStr: String): Bitmap? {
        if (uriStr.isBlank()) return null
        if (uriStr == cachedAlbumUri && cachedAlbumArt != null) return cachedAlbumArt
        return try {
            appContext.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                BitmapFactory.decodeStream(stream)?.also {
                    cachedAlbumArt?.recycle()
                    cachedAlbumArt = it
                    cachedAlbumUri = uriStr
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun loadCustomBackdrop(uriStr: String): Bitmap? {
        if (uriStr.isBlank()) return null
        if (uriStr == cachedCustomBgUri && cachedCustomBg != null) return cachedCustomBg
        return try {
            appContext.contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream ->
                BitmapFactory.decodeStream(stream)?.also {
                    cachedCustomBg?.recycle()
                    cachedCustomBg = it
                    cachedCustomBgUri = uriStr
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Composites Live Background Swap, 3D Face Try-On props, Emoji Stickers, 3D AR Models,
     * and 3D Music Studio Cards directly onto a captured photo bitmap so saved shots match preview.
     */
    fun burnArOntoBitmap(
        source: Bitmap,
        arState: ArStudioState,
        faces: List<DetectedFaceTelemetry>,
        sensor: DeviceSensorSnapshot,
        animPhaseRad: Float = 0.6f
    ): Bitmap {
        val hasAny = arState.faceProp != FaceTryOnProp.NONE ||
            arState.backgroundMode != LiveBackgroundMode.NONE ||
            arState.emojiStickers.isNotEmpty() ||
            arState.spawnedObjects.isNotEmpty() ||
            arState.musicStudio.active
        if (!hasAny) return source

        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        // 1. Live Background Swap around subject oval/face region
        if (arState.backgroundMode != LiveBackgroundMode.NONE) {
            applySubjectBackgroundComposite(c, source, arState.backgroundMode, arState.customBgUri, faces)
        }

        // 2. 3D AR Spawned Objects anchored by device orientation + ambient light glow
        val lightGain = (sensor.ambientLux / 350f).coerceIn(0.45f, 1.35f)
        for (obj in arState.spawnedObjects) {
            drawProjected3dMesh(c, w, h, obj, sensor, animPhaseRad, lightGain)
        }

        // 3. 3D Face Try-On Props driven by ML Kit Face Landmarks
        if (arState.faceProp != FaceTryOnProp.NONE) {
            for (face in faces) {
                drawFaceProp(c, w, h, face, arState.faceProp)
            }
        }

        // 4. Draggable Live Emoji Stickers
        val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
        for (st in arState.emojiStickers) {
            emojiPaint.textSize = (minOf(w, h) * 0.14f * st.scale).coerceIn(36f, 280f)
            c.drawText(st.emoji, st.normX * w, st.normY * h, emojiPaint)
        }

        // 5. 3D AI Music Studio Floating Card + Lyrics
        if (arState.musicStudio.active) {
            drawMusic3dOverlay(c, w, h, arState.musicStudio, sensor)
        }

        return out
    }

    private fun applySubjectBackgroundComposite(
        canvas: Canvas,
        original: Bitmap,
        mode: LiveBackgroundMode,
        customBgUri: String,
        faces: List<DetectedFaceTelemetry>
    ) {
        val w = original.width.toFloat()
        val h = original.height.toFloat()
        val bgBmp = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val bc = Canvas(bgBmp)

        when (mode) {
            LiveBackgroundMode.GREEN_SCREEN -> bc.drawColor(Color.parseColor("#00D84A"))
            LiveBackgroundMode.NEON_CYBER -> {
                bc.drawPaint(Paint().apply {
                    shader = LinearGradient(0f, 0f, w, h, Color.parseColor("#0B0824"), Color.parseColor("#1D0B3B"), Shader.TileMode.CLAMP)
                })
                val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(120, 0, 229, 255); strokeWidth = (w * 0.003f).coerceAtLeast(2f)
                }
                for (i in 1..8) {
                    bc.drawLine(0f, h * i / 9f, w, h * i / 9f, grid)
                    bc.drawLine(w * i / 9f, 0f, w * i / 9f, h, grid)
                }
            }
            LiveBackgroundMode.COSMOS_STARLIGHT -> {
                bc.drawPaint(Paint().apply {
                    shader = RadialGradient(w * 0.5f, h * 0.35f, maxOf(w, h) * 0.8f, Color.parseColor("#1A2B5C"), Color.parseColor("#04060D"), Shader.TileMode.CLAMP)
                })
            }
            LiveBackgroundMode.CUSTOM_PHOTO -> {
                val custom = loadCustomBackdrop(customBgUri)
                if (custom != null) {
                    bc.drawBitmap(custom, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
                } else {
                    bc.drawColor(Color.parseColor("#111827"))
                }
            }
            LiveBackgroundMode.STUDIO_BOKEH -> {
                // Fast downscale-upscale bokeh blur of background
                val small = Bitmap.createScaledBitmap(original, (original.width / 18).coerceAtLeast(16), (original.height / 18).coerceAtLeast(16), true)
                bc.drawBitmap(small, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
                small.recycle()
            }
            LiveBackgroundMode.NONE -> return
        }

        // Preserve foreground subject cutout around detected face/torso (or centered portrait oval)
        val fgLayer = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888)
        val fc = Canvas(fgLayer)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val subjectRect = faces.firstOrNull()?.normalizedBox?.let { b ->
            val cx = (b.left + b.right) * 0.5f * w
            val cy = (b.top + b.bottom) * 0.5f * h
            val rw = b.width() * w * 1.45f
            val rh = b.height() * h * 2.6f
            RectF(cx - rw, cy - b.height() * h * 0.9f, cx + rw, (cy + rh).coerceAtMost(h * 1.05f))
        } ?: RectF(w * 0.22f, h * 0.16f, w * 0.78f, h * 0.98f)

        maskPaint.shader = RadialGradient(
            subjectRect.centerX(), subjectRect.centerY(),
            maxOf(subjectRect.width(), subjectRect.height()) * 0.55f,
            intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        fc.drawOval(subjectRect, maskPaint)
        val srcIn = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        fc.drawBitmap(original, 0f, 0f, srcIn)

        canvas.drawBitmap(bgBmp, 0f, 0f, null)
        canvas.drawBitmap(fgLayer, 0f, 0f, null)
        bgBmp.recycle()
        fgLayer.recycle()
    }

    private fun drawProjected3dMesh(
        canvas: Canvas,
        w: Float,
        h: Float,
        obj: Spawned3dObject,
        sensor: DeviceSensorSnapshot,
        animPhaseRad: Float,
        lightGain: Float
    ) {
        val dAz = ((obj.anchorAzimuthDeg - sensor.azimuthDeg + 540f) % 360f) - 180f
        val dPitch = obj.anchorPitchDeg - sensor.pitchDeg
        val cx = w * 0.5f + (dAz / 55f) * w * 0.5f
        val cy = h * 0.5f + (dPitch / 45f) * h * 0.45f
        val spin = if (obj.animatedSpin) animPhaseRad else 0.35f
        val size = minOf(w, h) * 0.24f * obj.scale

        val cosY = cos(spin)
        val sinY = sin(spin)
        val cosX = cos(0.32f)
        val sinX = sin(0.32f)

        val projected = obj.mesh.vertices.map { v ->
            val rx = v.x * cosY - v.z * sinY
            val rz1 = v.x * sinY + v.z * cosY
            val ry = v.y * cosX - rz1 * sinX
            val rz = v.y * sinX + rz1 * cosX + 3.2f
            val persp = 2.4f / rz.coerceAtLeast(0.6f)
            (cx + rx * size * persp) to (cy - ry * size * persp)
        }

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = obj.mesh.colorHex
            alpha = (95 * lightGain).toInt().coerceIn(50, 160)
            strokeWidth = (size * 0.065f).coerceAtLeast(6f)
            style = Paint.Style.STROKE
        }
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = obj.mesh.colorHex
            strokeWidth = (size * 0.025f).coerceAtLeast(2.5f)
            style = Paint.Style.STROKE
        }
        for ((a, b) in obj.mesh.edges) {
            if (a in projected.indices && b in projected.indices) {
                val (x1, y1) = projected[a]
                val (x2, y2) = projected[b]
                canvas.drawLine(x1, y1, x2, y2, glowPaint)
                canvas.drawLine(x1, y1, x2, y2, edgePaint)
            }
        }
    }

    private fun drawFaceProp(
        canvas: Canvas,
        w: Float,
        h: Float,
        face: DetectedFaceTelemetry,
        prop: FaceTryOnProp
    ) {
        val le = face.leftEye ?: return
        val re = face.rightEye ?: return
        val lx = le.x * w; val ly = le.y * h
        val rx = re.x * w; val ry = re.y * h
        val midX = (lx + rx) * 0.5f
        val midY = (ly + ry) * 0.5f
        val eyeDist = hypot(rx - lx, ry - ly).coerceAtLeast(24f)

        canvas.save()
        canvas.rotate(-face.headRollDeg, midX, midY)
        when (prop) {
            FaceTryOnProp.AVIATOR_GLASSES -> {
                val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#D4AF37"); style = Paint.Style.STROKE; strokeWidth = eyeDist * 0.08f
                }
                val lens = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(175, 18, 28, 42); style = Paint.Style.FILL
                }
                val lw = eyeDist * 0.55f; val lh = eyeDist * 0.44f
                val leftR = RectF(midX - eyeDist * 0.85f, midY - lh * 0.45f, midX - eyeDist * 0.10f, midY + lh * 0.65f)
                val rightR = RectF(midX + eyeDist * 0.10f, midY - lh * 0.45f, midX + eyeDist * 0.85f, midY + lh * 0.65f)
                canvas.drawRoundRect(leftR, lw * 0.35f, lh * 0.45f, lens)
                canvas.drawRoundRect(rightR, lw * 0.35f, lh * 0.45f, lens)
                canvas.drawRoundRect(leftR, lw * 0.35f, lh * 0.45f, frame)
                canvas.drawRoundRect(rightR, lw * 0.35f, lh * 0.45f, frame)
                canvas.drawLine(leftR.right, midY - lh * 0.15f, rightR.left, midY - lh * 0.15f, frame)
            }
            FaceTryOnProp.CYBER_VISOR -> {
                val visorRect = RectF(midX - eyeDist * 1.1f, midY - eyeDist * 0.34f, midX + eyeDist * 1.1f, midY + eyeDist * 0.36f)
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(visorRect.left, visorRect.top, visorRect.right, visorRect.bottom, Color.argb(185, 0, 229, 255), Color.argb(185, 226, 35, 26), Shader.TileMode.CLAMP)
                }
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = eyeDist * 0.06f
                }
                canvas.drawRoundRect(visorRect, eyeDist * 0.2f, eyeDist * 0.2f, fill)
                canvas.drawRoundRect(visorRect, eyeDist * 0.2f, eyeDist * 0.2f, stroke)
            }
            FaceTryOnProp.STUDIO_CAP -> {
                val capTop = midY - eyeDist * 1.35f
                val dome = RectF(midX - eyeDist * 1.2f, capTop, midX + eyeDist * 1.2f, midY - eyeDist * 0.32f)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#181A20") }
                canvas.drawArc(dome, 180f, 180f, true, p)
                canvas.drawRoundRect(RectF(midX - eyeDist * 1.45f, midY - eyeDist * 0.85f, midX + eyeDist * 1.45f, midY - eyeDist * 0.62f), 16f, 16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E2231A") })
            }
            FaceTryOnProp.CROWN_GOLD -> {
                val baseY = midY - eyeDist * 0.88f
                val path = Path().apply {
                    moveTo(midX - eyeDist * 0.9f, baseY)
                    lineTo(midX - eyeDist * 0.7f, baseY - eyeDist * 0.75f)
                    lineTo(midX - eyeDist * 0.3f, baseY - eyeDist * 0.3f)
                    lineTo(midX, baseY - eyeDist * 0.95f)
                    lineTo(midX + eyeDist * 0.3f, baseY - eyeDist * 0.3f)
                    lineTo(midX + eyeDist * 0.7f, baseY - eyeDist * 0.75f)
                    lineTo(midX + eyeDist * 0.9f, baseY)
                    close()
                }
                canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F5C36C") })
            }
            FaceTryOnProp.ANIME_EARS -> {
                val earY = midY - eyeDist * 0.95f
                val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E1E26") }
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF79A8") }
                for (sign in listOf(-1f, 1f)) {
                    val pOut = Path().apply {
                        moveTo(midX + sign * eyeDist * 0.35f, earY)
                        lineTo(midX + sign * eyeDist * 1.05f, earY - eyeDist * 0.95f)
                        lineTo(midX + sign * eyeDist * 1.25f, earY + eyeDist * 0.1f)
                        close()
                    }
                    val pIn = Path().apply {
                        moveTo(midX + sign * eyeDist * 0.52f, earY - eyeDist * 0.05f)
                        lineTo(midX + sign * eyeDist * 0.98f, earY - eyeDist * 0.68f)
                        lineTo(midX + sign * eyeDist * 1.10f, earY + eyeDist * 0.02f)
                        close()
                    }
                    canvas.drawPath(pOut, outer)
                    canvas.drawPath(pIn, inner)
                }
            }
            FaceTryOnProp.HALO_STAR -> {
                val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FFE57F"); style = Paint.Style.STROKE; strokeWidth = eyeDist * 0.11f
                }
                canvas.drawOval(RectF(midX - eyeDist * 0.95f, midY - eyeDist * 1.55f, midX + eyeDist * 0.95f, midY - eyeDist * 1.15f), haloPaint)
            }
            FaceTryOnProp.NONE -> Unit
        }
        canvas.restore()
    }

    private fun drawMusic3dOverlay(
        canvas: Canvas,
        w: Float,
        h: Float,
        music: Music3dStudioState,
        sensor: DeviceSensorSnapshot
    ) {
        val parallaxX = (sensor.rollDeg.coerceIn(-25f, 25f) / 25f) * w * 0.08f
        val pulse = 1f + music.beatPulse * 0.08f
        val cardW = w * 0.72f * pulse
        val cardH = h * 0.17f * pulse
        val left = (w - cardW) * 0.5f + parallaxX
        val top = h * 0.14f
        val rect = RectF(left, top, left + cardW, top + cardH)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when {
                music.greenScreenMode -> Color.parseColor("#00D84A")
                music.transparentCardMode -> Color.argb(150, 12, 16, 26)
                else -> Color.argb(235, 16, 18, 24)
            }
        }
        canvas.drawRoundRect(rect, 34f, 34f, bgPaint)
        canvas.drawRoundRect(
            rect, 34f, 34f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 255, 255, 255); style = Paint.Style.STROKE; strokeWidth = 2.5f
            }
        )

        val artPad = cardH * 0.14f
        val artSize = cardH - artPad * 2f
        val artRect = RectF(left + artPad, top + artPad, left + artPad + artSize, top + artPad + artSize)
        val artBmp = loadAlbumArt(music.albumArtUri)
        if (artBmp != null) {
            canvas.drawBitmap(artBmp, null, artRect, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRoundRect(
                artRect, 20f, 20f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(artRect.left, artRect.top, artRect.right, artRect.bottom, Color.parseColor("#E2231A"), Color.parseColor("#38BDF8"), Shader.TileMode.CLAMP)
                }
            )
            canvas.drawText(
                "♪",
                artRect.centerX(),
                artRect.centerY() + artSize * 0.22f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE; textSize = artSize * 0.55f; textAlign = Paint.Align.CENTER
                }
            )
        }

        val textX = artRect.right + artPad
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (cardH * 0.21f).coerceIn(22f, 52f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val lyricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7CE0FF")
            textSize = (cardH * 0.19f).coerceIn(18f, 44f)
        }
        canvas.drawText(music.songTitle.take(22), textX, top + cardH * 0.42f, titlePaint)
        val lyric = music.lyricsLines.getOrElse(music.currentLyricIndex % music.lyricsLines.size.coerceAtLeast(1)) { "" }
        canvas.drawText(lyric.take(28), textX, top + cardH * 0.74f, lyricPaint)
    }

    fun release() {
        stopMusicPlayback()
        cachedAlbumArt?.recycle()
        cachedCustomBg?.recycle()
    }
}
