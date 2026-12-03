package com.starlight.camera.gpu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLUtils
import com.starlight.camera.data.ArtisticShaderEffect
import com.starlight.camera.data.ColorScienceLook
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.min

/**
 * Abstraction for core native/GPU pixel processing units.
 * Uses native Adreno 618 GLES3 shaders in Kotlin today, and exposes a drop-in hook
 * for optional Rust/C++ JNI libraries built via `native-core/` on Arch Linux.
 * Credits: Starlight.
 */
interface NativeCoreAccelerator {
    val backendName: String
    fun applyLookAndEffectsTiled(
        source: Bitmap,
        look: ColorScienceLook,
        lutIntensity: Float,
        customLutUri: String,
        effect: ArtisticShaderEffect,
        beautyStrength: Float,
        vignetteStrength: Float
    ): Bitmap
}

data class ParsedCubeLut(
    val size: Int,
    val rgbData: ByteArray // size * size * size * 3 RGB bytes
)

/**
 * Unified OpenGL ES 3.0 (EGL14/GLES30) GPU pipeline supporting:
 * - Verified extracted 2D-strip PNG LUTs & custom `.cube` 3D LUTs
 * - Camera brand color science (Leica LA/LV/M9/M3, Sony S-Cinetone, Hasselblad HNCS, Fuji, Tensei)
 * - Artistic real-time effects (Paper Sketch, Matte Film, Halation, Anamorphic, Watercolor, Grain, Tilt-Shift)
 * - Bilateral skin beauty smoothing & optical lens vignette
 * - Tiled 2048x2048 FBO rendering (Android 17 MemoryLimiter & Adreno 618 128 MB SSBO safe!)
 * Credits: Starlight.
 */
class StarlightGpuPipeline(private val context: Context) : NativeCoreAccelerator {
    private val appContext = context.applicationContext
    override val backendName: String = "Adreno GLES 3.0 Tiled Shader Core"

    companion object {
        const val TILE_EDGE = 2048

        private const val VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec2 aUv;
            out vec2 vUv;
            void main() {
                vUv = aUv;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """#version 300 es
            precision highp float;
            in vec2 vUv;
            out vec4 fragColor;

            uniform sampler2D uTex;
            uniform sampler2D uLutTex;
            uniform int uHasLut;
            uniform float uLutGrid; // 16.0 for 64x64 (4x4), 64.0 for 512x512 (8x8)
            uniform float uLutIntensity;
            uniform int uLookMode;
            uniform int uEffectMode;
            uniform float uBeauty;
            uniform float uVignette;
            uniform vec2 uTexel;
            uniform vec2 uTileOrigin;
            uniform vec2 uTileScale;

            float luma(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }

            vec3 sampleStripLut(vec3 rgb, float grid) {
                float slicesPerRow = sqrt(grid);
                float blueColor = clamp(rgb.b, 0.0, 1.0) * (grid - 1.0);
                vec2 quad1;
                quad1.y = floor(floor(blueColor) / slicesPerRow);
                quad1.x = floor(blueColor) - (quad1.y * slicesPerRow);
                vec2 quad2;
                quad2.y = floor(ceil(blueColor) / slicesPerRow);
                quad2.x = ceil(blueColor) - (quad2.y * slicesPerRow);

                float invRow = 1.0 / slicesPerRow;
                float texDim = grid * slicesPerRow;
                float halfPx = 0.5 / texDim;
                float inner = invRow - (1.0 / texDim);

                vec2 uv1 = vec2(quad1.x * invRow + halfPx + inner * rgb.r,
                                quad1.y * invRow + halfPx + inner * rgb.g);
                vec2 uv2 = vec2(quad2.x * invRow + halfPx + inner * rgb.r,
                                quad2.y * invRow + halfPx + inner * rgb.g);
                vec3 c1 = texture(uLutTex, uv1).rgb;
                vec3 c2 = texture(uLutTex, uv2).rgb;
                return mix(c1, c2, fract(blueColor));
            }

            vec3 applyBrandMatrix(vec3 c, int mode) {
                if (mode == 1) { // Leica Authentic: rich contrast, deep shadows, subtle warm rolloff
                    c = pow(max(c, 0.0), vec3(1.04, 1.03, 1.05));
                    float y = luma(c);
                    c = mix(vec3(y), c, 0.94);
                    c *= vec3(1.03, 1.00, 0.96);
                } else if (mode == 2) { // Leica Vibrant: clean vivid highlights
                    float y = luma(c);
                    c = mix(vec3(y), c, 1.18);
                    c = c * 1.03 - 0.01;
                } else if (mode == 3) { // Leica M3 Mono
                    float y = dot(c, vec3(0.28, 0.62, 0.10));
                    y = smoothstep(0.03, 0.97, y);
                    c = vec3(y);
                } else if (mode == 4) { // Sony S-Cinetone: silky midtones & skin
                    c = mix(c, smoothstep(0.0, 1.0, c), 0.25);
                    c *= vec3(1.01, 1.00, 1.02);
                } else if (mode == 5) { // Hasselblad HNCS: natural balanced gamut
                    float y = luma(c);
                    c = mix(vec3(y), c, 1.06);
                    c = vec3(c.r * 1.01, c.g * 1.015, c.b * 0.99);
                } else if (mode == 6) { // Starlight Tensei
                    float y = luma(c);
                    c = mix(vec3(y), c, 1.14);
                    c += vec3(0.012, 0.004, 0.018) * (1.0 - y);
                } else if (mode == 7) { // AI Dynamic Boost
                    float y = luma(c);
                    c = mix(vec3(y), c, 1.24);
                    c = pow(max(c, 0.0), vec3(0.95));
                }
                return clamp(c, 0.0, 1.0);
            }

            void main() {
                vec3 base = texture(uTex, vUv).rgb;

                // Edge-preserving skin beauty smoothing
                if (uBeauty > 0.01) {
                    vec3 sum = base;
                    float wSum = 1.0;
                    for (int dx = -1; dx <= 1; dx++) {
                        for (int dy = -1; dy <= 1; dy++) {
                            if (dx == 0 && dy == 0) continue;
                            vec3 s = texture(uTex, vUv + vec2(float(dx), float(dy)) * uTexel * 2.0).rgb;
                            float dist = length(s - base);
                            float w = exp(-dist * dist * 42.0);
                            sum += s * w;
                            wSum += w;
                        }
                    }
                    vec3 smoothCol = sum / wSum;
                    base = mix(base, smoothCol, clamp(uBeauty * 0.85, 0.0, 0.85));
                }

                // 3D LUT + Brand Color Science
                vec3 graded = applyBrandMatrix(base, uLookMode);
                if (uHasLut == 1) {
                    vec3 lutCol = sampleStripLut(base, uLutGrid);
                    graded = mix(graded, lutCol, uLutIntensity);
                }

                // Artistic Shaders
                if (uEffectMode == 1) { // Paper Sketch (Sobel ink lines on warm paper)
                    float tl = luma(texture(uTex, vUv + vec2(-uTexel.x, -uTexel.y)).rgb);
                    float tr = luma(texture(uTex, vUv + vec2(uTexel.x, -uTexel.y)).rgb);
                    float bl = luma(texture(uTex, vUv + vec2(-uTexel.x, uTexel.y)).rgb);
                    float br = luma(texture(uTex, vUv + vec2(uTexel.x, uTexel.y)).rgb);
                    float edge = clamp(abs(tl - br) + abs(tr - bl), 0.0, 1.0);
                    vec3 paper = vec3(0.96, 0.93, 0.87) * (0.65 + 0.35 * luma(graded));
                    graded = mix(paper, vec3(0.10, 0.09, 0.09), smoothstep(0.08, 0.32, edge));
                } else if (uEffectMode == 2) { // Matte Editorial
                    graded = graded * 0.88 + vec3(0.06, 0.058, 0.065);
                } else if (uEffectMode == 3) { // 35mm Halation
                    float hi = smoothstep(0.74, 1.0, luma(graded));
                    vec3 blurHi = (
                        texture(uTex, vUv + vec2(uTexel.x * 3.0, 0.0)).rgb +
                        texture(uTex, vUv - vec2(uTexel.x * 3.0, 0.0)).rgb +
                        texture(uTex, vUv + vec2(0.0, uTexel.y * 3.0)).rgb +
                        texture(uTex, vUv - vec2(0.0, uTexel.y * 3.0)).rgb
                    ) * 0.25;
                    graded = clamp(graded + vec3(0.32, 0.07, 0.02) * max(hi, smoothstep(0.78, 1.0, luma(blurHi))), 0.0, 1.0);
                } else if (uEffectMode == 4) { // Anamorphic Cyan Streak
                    float hi = smoothstep(0.82, 1.0, luma(graded));
                    vec3 streak = (
                        texture(uTex, vUv + vec2(uTexel.x * 8.0, 0.0)).rgb +
                        texture(uTex, vUv - vec2(uTexel.x * 8.0, 0.0)).rgb
                    ) * 0.5;
                    graded = clamp(graded + vec3(0.04, 0.22, 0.36) * smoothstep(0.75, 1.0, luma(streak)) + vec3(0.0, 0.1, 0.16) * hi, 0.0, 1.0);
                } else if (uEffectMode == 5) { // Watercolor quantize + smooth
                    graded = floor(graded * 10.0 + 0.5) / 10.0;
                } else if (uEffectMode == 6) { // 35mm Grain
                    vec2 globalUv = uTileOrigin + vUv * uTileScale;
                    float n = fract(sin(dot(globalUv * 812.3, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
                    graded = clamp(graded + vec3(n * 0.075), 0.0, 1.0);
                } else if (uEffectMode == 7) { // Tilt-Shift
                    vec2 globalUv = uTileOrigin + vUv * uTileScale;
                    float blurAmt = smoothstep(0.14, 0.42, abs(globalUv.y - 0.5));
                    if (blurAmt > 0.01) {
                        vec3 b = (
                            texture(uTex, vUv + vec2(uTexel.x * 3.5, 0.0)).rgb +
                            texture(uTex, vUv - vec2(uTexel.x * 3.5, 0.0)).rgb +
                            texture(uTex, vUv + vec2(0.0, uTexel.y * 3.5)).rgb +
                            texture(uTex, vUv - vec2(0.0, uTexel.y * 3.5)).rgb
                        ) * 0.25;
                        graded = mix(graded, b, blurAmt);
                    }
                }

                // Optical Vignette (tile-aware global UV so tiled 108MP has zero seams!)
                if (uVignette > 0.005) {
                    vec2 globalUv = uTileOrigin + vUv * uTileScale;
                    float d = distance(globalUv, vec2(0.5, 0.5));
                    float vig = 1.0 - smoothstep(0.32, 0.88, d) * uVignette * 0.85;
                    graded *= vig;
                }

                fragColor = vec4(clamp(graded, 0.0, 1.0), 1.0);
            }
        """
    }

    /**
     * Parses a standard Adobe `.cube` 3D LUT file from a SAF Uri and rasterizes it into
     * a 2D square strip PNG-compatible Bitmap so the GLES3 shader samples it identically to built-in LUTs.
     */
    fun loadCustomCubeLutAsBitmap(uriStr: String): Bitmap? {
        if (uriStr.isBlank()) return null
        return try {
            val uri = Uri.parse(uriStr)
            val mime = appContext.contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("image/") || uriStr.endsWith(".png", true)) {
                appContext.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } else {
                val parsed = parseCubeLut(uri) ?: return null
                cubeToStripBitmap(parsed)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseCubeLut(uri: Uri): ParsedCubeLut? {
        var size = 0
        val values = ArrayList<Float>(17 * 17 * 17 * 3)
        appContext.contentResolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream)).useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEach
                    if (line.startsWith("LUT_3D_SIZE", ignoreCase = true)) {
                        size = line.substringAfter(' ').trim().toIntOrNull() ?: 0
                        return@forEach
                    }
                    if (line[0].isDigit() || line[0] == '-' || line[0] == '.') {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size >= 3) {
                            val r = parts[0].toFloatOrNull() ?: return@forEach
                            val g = parts[1].toFloatOrNull() ?: return@forEach
                            val b = parts[2].toFloatOrNull() ?: return@forEach
                            values.add(r.coerceIn(0f, 1f))
                            values.add(g.coerceIn(0f, 1f))
                            values.add(b.coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }
        if (size !in 2..65 || values.size < size * size * size * 3) return null
        val bytes = ByteArray(size * size * size * 3)
        for (i in bytes.indices) {
            bytes[i] = (values[i] * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()
        }
        return ParsedCubeLut(size, bytes)
    }

    private fun cubeToStripBitmap(cube: ParsedCubeLut): Bitmap {
        // Resample arbitrary N^3 cube into clean 16^3 -> 64x64 (4x4 slices) strip bitmap
        val grid = 16
        val slicesPerRow = 4
        val dim = grid * slicesPerRow
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888)
        val n = cube.size
        for (b in 0 until grid) {
            val sb = ((b.toFloat() / (grid - 1)) * (n - 1)).toInt().coerceIn(0, n - 1)
            val qy = b / slicesPerRow
            val qx = b % slicesPerRow
            for (g in 0 until grid) {
                val sg = ((g.toFloat() / (grid - 1)) * (n - 1)).toInt().coerceIn(0, n - 1)
                for (r in 0 until grid) {
                    val sr = ((r.toFloat() / (grid - 1)) * (n - 1)).toInt().coerceIn(0, n - 1)
                    val idx = ((sb * n + sg) * n + sr) * 3
                    val rr = cube.rgbData[idx].toInt() and 0xFF
                    val gg = cube.rgbData[idx + 1].toInt() and 0xFF
                    val bb = cube.rgbData[idx + 2].toInt() and 0xFF
                    bmp.setPixel(qx * grid + r, qy * grid + g, (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb)
                }
            }
        }
        return bmp
    }

    override fun applyLookAndEffectsTiled(
        source: Bitmap,
        look: ColorScienceLook,
        lutIntensity: Float,
        customLutUri: String,
        effect: ArtisticShaderEffect,
        beautyStrength: Float,
        vignetteStrength: Float
    ): Bitmap {
        val lutBmp = loadLutBitmap(look, customLutUri)
        val gpuResult = try {
            runGles3TiledPass(source, lutBmp, look, lutIntensity, effect, beautyStrength, vignetteStrength)
        } catch (_: Throwable) {
            null
        }
        lutBmp?.recycle()
        return gpuResult ?: applySoftwareFallback(source, look, effect, vignetteStrength)
    }

    private fun loadLutBitmap(look: ColorScienceLook, customLutUri: String): Bitmap? {
        if (look == ColorScienceLook.CUSTOM_LUT && customLutUri.isNotBlank()) {
            return loadCustomCubeLutAsBitmap(customLutUri)
        }
        val path = look.assetLut ?: return null
        return try {
            appContext.assets.open(path).use { BitmapFactory.decodeStream(it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun runGles3TiledPass(
        source: Bitmap,
        lutBmp: Bitmap?,
        look: ColorScienceLook,
        lutIntensity: Float,
        effect: ArtisticShaderEffect,
        beautyStrength: Float,
        vignetteStrength: Float
    ): Bitmap? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (display == EGL14.EGL_NO_DISPLAY) return null
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null

        val cfgAttribs = intArrayOf(
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numCfg = IntArray(1)
        if (!EGL14.eglChooseConfig(display, cfgAttribs, 0, configs, 0, 1, numCfg, 0) || numCfg[0] == 0) {
            EGL14.eglTerminate(display)
            return null
        }
        val config = configs[0] ?: return null
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        val eglCtx: EGLContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglCtx == EGL14.EGL_NO_CONTEXT) {
            EGL14.eglTerminate(display)
            return null
        }

        val tileWMax = min(source.width, TILE_EDGE)
        val tileHMax = min(source.height, TILE_EDGE)
        val pbufAttribs = intArrayOf(
            EGL14.EGL_WIDTH, tileWMax,
            EGL14.EGL_HEIGHT, tileHMax,
            EGL14.EGL_NONE
        )
        val surface: EGLSurface = EGL14.eglCreatePbufferSurface(display, config, pbufAttribs, 0)
        if (surface == EGL14.EGL_NO_SURFACE) {
            EGL14.eglDestroyContext(display, eglCtx)
            EGL14.eglTerminate(display)
            return null
        }

        val outBitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBitmap)

        try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, eglCtx)) return null
            val program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            if (program == 0) return null
            GLES30.glUseProgram(program)

            val quad = floatArrayOf(
                -1f, -1f, 0f, 0f,
                1f, -1f, 1f, 0f,
                -1f, 1f, 0f, 1f,
                1f, 1f, 1f, 1f
            )
            val vb: FloatBuffer = ByteBuffer.allocateDirect(quad.size * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(quad); position(0) }

            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, vb)
            vb.position(2)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, vb)

            val textures = IntArray(2)
            GLES30.glGenTextures(2, textures, 0)
            val srcTex = textures[0]
            val lutTex = textures[1]

            // Upload LUT if present
            val hasLut = if (lutBmp != null) {
                GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lutTex)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, lutBmp, 0)
                1
            } else 0

            val lutGrid = if (lutBmp != null && lutBmp.width >= 512) 64f else 16f
            val lookCode = when (look) {
                ColorScienceLook.LEICA_LA, ColorScienceLook.LEICA_M9 -> 1
                ColorScienceLook.LEICA_LV -> 2
                ColorScienceLook.LEICA_M3, ColorScienceLook.HASSELBLAD_XPAN -> 3
                ColorScienceLook.SONY_SCINETONE, ColorScienceLook.SONY_FL -> 4
                ColorScienceLook.HASSELBLAD_HNCS, ColorScienceLook.FUJI_CHROME -> 5
                ColorScienceLook.STARLIGHT_TENSEI -> 6
                ColorScienceLook.AI_BOOST -> 7
                else -> 0
            }
            val effectCode = when (effect) {
                ArtisticShaderEffect.NONE -> 0
                ArtisticShaderEffect.PAPER_SKETCH -> 1
                ArtisticShaderEffect.MATTE_FILM -> 2
                ArtisticShaderEffect.HALATION -> 3
                ArtisticShaderEffect.ANAMORPHIC -> 4
                ArtisticShaderEffect.WATERCOLOR -> 5
                ArtisticShaderEffect.VINTAGE_GRAIN -> 6
                ArtisticShaderEffect.TILT_SHIFT -> 7
            }

            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uTex"), 0)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uLutTex"), 1)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uHasLut"), hasLut)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uLutGrid"), lutGrid)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uLutIntensity"), lutIntensity)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uLookMode"), lookCode)
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uEffectMode"), effectCode)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBeauty"), beautyStrength)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uVignette"), vignetteStrength)

            val locTexel = GLES30.glGetUniformLocation(program, "uTexel")
            val locOrigin = GLES30.glGetUniformLocation(program, "uTileOrigin")
            val locScale = GLES30.glGetUniformLocation(program, "uTileScale")

            // Tiled 2048x2048 loop — safe for 64 MP / 108 MP under Android 17 MemoryLimiter!
            var y = 0
            while (y < source.height) {
                val th = min(TILE_EDGE, source.height - y)
                var x = 0
                while (x < source.width) {
                    val tw = min(TILE_EDGE, source.width - x)
                    val tileBmp = Bitmap.createBitmap(source, x, y, tw, th)

                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, srcTex)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
                    GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
                    GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, tileBmp, 0)
                    tileBmp.recycle()

                    GLES30.glViewport(0, 0, tw, th)
                    GLES30.glUniform2f(locTexel, 1f / tw.toFloat(), 1f / th.toFloat())
                    GLES30.glUniform2f(locOrigin, x.toFloat() / source.width, y.toFloat() / source.height)
                    GLES30.glUniform2f(locScale, tw.toFloat() / source.width, th.toFloat() / source.height)
                    GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
                    GLES30.glFinish()

                    val pixels = ByteBuffer.allocateDirect(tw * th * 4).order(ByteOrder.nativeOrder())
                    GLES30.glReadPixels(0, 0, tw, th, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
                    pixels.rewind()
                    val renderedTile = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                    renderedTile.copyPixelsFromBuffer(pixels)
                    canvas.drawBitmap(renderedTile, x.toFloat(), y.toFloat(), null)
                    renderedTile.recycle()
                    x += TILE_EDGE
                }
                y += TILE_EDGE
            }

            GLES30.glDeleteTextures(2, textures, 0)
            GLES30.glDeleteProgram(program)
            return outBitmap
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, eglCtx)
            EGL14.eglTerminate(display)
        }
    }

    private fun buildProgram(vs: String, fs: String): Int {
        val vShader = compileShader(GLES30.GL_VERTEX_SHADER, vs)
        val fShader = compileShader(GLES30.GL_FRAGMENT_SHADER, fs)
        if (vShader == 0 || fShader == 0) return 0
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vShader)
        GLES30.glAttachShader(prog, fShader)
        GLES30.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linkStatus, 0)
        GLES30.glDeleteShader(vShader)
        GLES30.glDeleteShader(fShader)
        if (linkStatus[0] == 0) {
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun applySoftwareFallback(
        source: Bitmap,
        look: ColorScienceLook,
        effect: ArtisticShaderEffect,
        vignette: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cm = ColorMatrix()
        when (look) {
            ColorScienceLook.LEICA_M3, ColorScienceLook.HASSELBLAD_XPAN -> cm.setSaturation(0f)
            ColorScienceLook.LEICA_LV, ColorScienceLook.AI_BOOST -> cm.setSaturation(1.22f)
            ColorScienceLook.LEICA_LA -> cm.setSaturation(0.92f)
            ColorScienceLook.STARLIGHT_TENSEI -> cm.setSaturation(1.14f)
            else -> cm.setSaturation(1.04f)
        }
        if (effect == ArtisticShaderEffect.PAPER_SKETCH) cm.setSaturation(0.15f)
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(source, 0f, 0f, paint)
        if (vignette > 0.02f) {
            val radius = (maxOf(out.width, out.height) * 0.72f).coerceAtLeast(1f)
            val vp = Paint().apply {
                shader = RadialGradient(
                    out.width / 2f,
                    out.height / 2f,
                    radius,
                    intArrayOf(0x00000000, ((vignette * 170f).toInt().coerceIn(0, 210) shl 24)),
                    floatArrayOf(0.5f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, out.width.toFloat(), out.height.toFloat(), vp)
        }
        return out
    }
}
