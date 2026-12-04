package com.starlight.camera;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * High-quality Super-Resolution & Image Geometry Engine for Xiaomi Leica Camera v6.4 HyperOS
 * on Snapdragon 732G / Adreno 618 (sweet / sweetin).
 *
 * - GPU path: Adreno 618 tiled EGL14/GLES20 offscreen FBO renderer (2048x2048 tiles with 8px overlap)
 *   running a 16-tap Catmull-Rom bicubic kernel + luma-only Contrast-Adaptive Sharpening (CAS).
 * - CPU path: Multi-step banded separable Lanczos-3 resampler with normalized DC-unity weights and
 *   up to 3x OOM cap-halving retries so high-megapixel shots never fail with OutOfMemoryError.
 * - Binary TIFF/EXIF IFD0 0x0112 orientation parser (Little-Endian II + Big-Endian MM + JPEG APP1)
 *   for RAW/DNG and non-standard EXIF streams where Android ExifInterface returns ORIENTATION_UNDEFINED.
 *
 * Credits: Starlight.
 */
public final class StarlightSR {
    private static final int GPU_TILE_SIZE = 2048;
    private static final int GPU_TILE_OVERLAP = 8;
    private static final int MAX_OOM_RETRIES = 3;
    private static final int MAX_TIFF_HEADER_BYTES = 65536;

    private static final String VERTEX_SHADER =
            "attribute vec2 aPos;\n"
                    + "attribute vec2 aTex;\n"
                    + "varying vec2 vTex;\n"
                    + "void main() {\n"
                    + "  vTex = aTex;\n"
                    + "  gl_Position = vec4(aPos, 0.0, 1.0);\n"
                    + "}\n";

    // 16-tap Catmull-Rom bicubic filter + luma-only CAS sharpening
    private static final String FRAGMENT_SHADER =
            "precision highp float;\n"
                    + "uniform sampler2D uTex;\n"
                    + "uniform vec2 uTexSize;\n"
                    + "uniform vec2 uInvTexSize;\n"
                    + "uniform float uSharpen;\n"
                    + "varying vec2 vTex;\n"
                    + "vec4 cubicWeights(float x) {\n"
                    + "  float x2 = x * x;\n"
                    + "  float x3 = x2 * x;\n"
                    + "  return vec4(\n"
                    + "    -0.5 * x3 + x2 - 0.5 * x,\n"
                    + "     1.5 * x3 - 2.5 * x2 + 1.0,\n"
                    + "    -1.5 * x3 + 2.0 * x2 + 0.5 * x,\n"
                    + "     0.5 * x3 - 0.5 * x2\n"
                    + "  );\n"
                    + "}\n"
                    + "vec3 sampleBicubic(vec2 uv) {\n"
                    + "  vec2 coord = uv * uTexSize - 0.5;\n"
                    + "  vec2 f = fract(coord);\n"
                    + "  vec2 base = (floor(coord) + 0.5) * uInvTexSize;\n"
                    + "  vec4 wx = cubicWeights(f.x);\n"
                    + "  vec4 wy = cubicWeights(f.y);\n"
                    + "  vec3 sum = vec3(0.0);\n"
                    + "  for (int j = -1; j <= 2; j++) {\n"
                    + "    float wj = (j == -1) ? wy.x : ((j == 0) ? wy.y : ((j == 1) ? wy.z : wy.w));\n"
                    + "    vec3 row = vec3(0.0);\n"
                    + "    for (int i = -1; i <= 2; i++) {\n"
                    + "      float wi = (i == -1) ? wx.x : ((i == 0) ? wx.y : ((i == 1) ? wx.z : wx.w));\n"
                    + "      vec2 p = clamp(base + vec2(float(i), float(j)) * uInvTexSize, vec2(0.0), vec2(1.0));\n"
                    + "      row += texture2D(uTex, p).rgb * wi;\n"
                    + "    }\n"
                    + "    sum += row * wj;\n"
                    + "  }\n"
                    + "  return clamp(sum, 0.0, 1.0);\n"
                    + "}\n"
                    + "float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }\n"
                    + "void main() {\n"
                    + "  vec3 c = sampleBicubic(vTex);\n"
                    + "  if (uSharpen > 0.02) {\n"
                    + "    vec2 stepUv = uInvTexSize * 0.5;\n"
                    + "    float lC = luma(c);\n"
                    + "    float lN = luma(texture2D(uTex, clamp(vTex + vec2(0.0, -stepUv.y), 0.0, 1.0)).rgb);\n"
                    + "    float lS = luma(texture2D(uTex, clamp(vTex + vec2(0.0,  stepUv.y), 0.0, 1.0)).rgb);\n"
                    + "    float lW = luma(texture2D(uTex, clamp(vTex + vec2(-stepUv.x, 0.0), 0.0, 1.0)).rgb);\n"
                    + "    float lE = luma(texture2D(uTex, clamp(vTex + vec2( stepUv.x, 0.0), 0.0, 1.0)).rgb);\n"
                    + "    float mn = min(lC, min(min(lN, lS), min(lW, lE)));\n"
                    + "    float mx = max(lC, max(max(lN, lS), max(lW, lE)));\n"
                    + "    float amp = sqrt(clamp(min(mn, 1.0 - mx) / max(mx, 0.0001), 0.0, 1.0));\n"
                    + "    float avg = (lN + lS + lW + lE) * 0.25;\n"
                    + "    float delta = clamp((lC - avg) * uSharpen * amp * 1.4, -0.14, 0.14);\n"
                    + "    c = clamp(c + vec3(delta), 0.0, 1.0);\n"
                    + "  }\n"
                    + "  gl_FragColor = vec4(c, 1.0);\n"
                    + "}\n";

    private StarlightSR() {
    }

    /**
     * Primary entry point invoked by StarlightUpscale.
     * Attempts tiled Adreno GPU Catmull-Rom + CAS when {@code useGpu} is true, falling back
     * transparently to multi-step banded Lanczos-3 CPU upscaling with OOM cap-halving retries.
     */
    public static Bitmap upscaleBitmap(Context ctx, Bitmap source, int scale,
                                       long maxOutputPixels, boolean useGpu, float sharpen) {
        if (source == null || source.isRecycled()) return null;
        int factor = Math.max(2, Math.min(4, scale));
        long capPixels = Math.max(4_000_000L, maxOutputPixels);
        float clampedSharpen = Float.isNaN(sharpen) ? 0.45f : Math.max(0f, Math.min(1f, sharpen));

        for (int attempt = 0; attempt < MAX_OOM_RETRIES; attempt++) {
            int[] dim = computeTargetSize(source.getWidth(), source.getHeight(), factor, capPixels);
            int targetW = dim[0];
            int targetH = dim[1];
            if (targetW <= source.getWidth() && targetH <= source.getHeight()) {
                return source;
            }
            if (useGpu) {
                try {
                    Bitmap gpuOut = upscaleGpuTiled(source, targetW, targetH, clampedSharpen);
                    if (gpuOut != null) {
                        StarlightLogger.i("SR", "GPU tiled Catmull-Rom+CAS ok "
                                + source.getWidth() + "x" + source.getHeight()
                                + " -> " + targetW + "x" + targetH);
                        return gpuOut;
                    }
                } catch (OutOfMemoryError oom) {
                    StarlightLogger.w("SR", "GPU upscale OOM at cap=" + capPixels + ", halving cap");
                    capPixels = Math.max(4_000_000L, capPixels / 2L);
                    System.gc();
                    continue;
                } catch (Throwable t) {
                    StarlightLogger.w("SR", "GPU tiled SR unavailable (" + t.getMessage() + "); using CPU Lanczos-3");
                }
            }
            try {
                Bitmap cpuOut = upscaleCpuLanczos3(source, targetW, targetH);
                if (cpuOut != null) {
                    StarlightLogger.i("SR", "CPU Lanczos-3 ok "
                            + source.getWidth() + "x" + source.getHeight()
                            + " -> " + targetW + "x" + targetH);
                    return cpuOut;
                }
            } catch (OutOfMemoryError oom) {
                StarlightLogger.w("SR", "CPU Lanczos-3 OOM at cap=" + capPixels + ", halving cap");
                capPixels = Math.max(4_000_000L, capPixels / 2L);
                System.gc();
            } catch (Throwable t) {
                StarlightLogger.w("SR", "CPU Lanczos-3 failed: " + t.getMessage());
                break;
            }
        }
        return null;
    }

    /**
     * Pure CPU Lanczos-3 fallback entry point for callers with GPU acceleration disabled.
     */
    public static Bitmap upscaleCpuFallback(Bitmap source, int scale, long maxOutputPixels) {
        return upscaleBitmap(null, source, scale, maxOutputPixels, false, 0f);
    }

    /**
     * Computes clamped output dimensions preserving aspect ratio within {@code maxOutputPixels}.
     */
    public static int[] computeTargetSize(int srcW, int srcH, int scale, long maxOutputPixels) {
        if (srcW <= 0 || srcH <= 0) return new int[]{0, 0};
        int factor = Math.max(1, Math.min(4, scale));
        long desiredPixels = ((long) srcW * factor) * ((long) srcH * factor);
        double ratio = 1.0d;
        if (maxOutputPixels > 0L && desiredPixels > maxOutputPixels) {
            ratio = Math.sqrt(maxOutputPixels / (double) desiredPixels);
        }
        int dstW = Math.max(srcW, (int) Math.round(srcW * factor * ratio));
        int dstH = Math.max(srcH, (int) Math.round(srcH * factor * ratio));
        return new int[]{dstW, dstH};
    }

    /**
     * Exact Lanczos-3 kernel: sinc(x) * sinc(x/3) for |x| < 3, 1 at 0, 0 outside (-3, 3).
     */
    public static double lanczos3(double x) {
        if (x == 0.0d) return 1.0d;
        double ax = Math.abs(x);
        if (ax >= 3.0d) return 0.0d;
        double piX = Math.PI * ax;
        double piX3 = piX / 3.0d;
        return (Math.sin(piX) / piX) * (Math.sin(piX3) / piX3);
    }

    /**
     * Resamples a single ARGB_8888 scanline from {@code srcW} to {@code dstW} using a normalized
     * Lanczos-3 kernel (DC gain strictly 1.0, symmetric taps).
     */
    public static int[] resampleRowLanczos3(int[] srcRow, int srcW, int dstW) {
        if (srcRow == null || srcW <= 0 || dstW <= 0) return new int[0];
        if (srcW == dstW) {
            int[] copy = new int[dstW];
            System.arraycopy(srcRow, 0, copy, 0, Math.min(srcRow.length, dstW));
            return copy;
        }
        int[] out = new int[dstW];
        double scale = (double) srcW / (double) dstW;
        double filterScale = Math.max(1.0d, scale);
        double radius = 3.0d * filterScale;
        double[] weights = new double[(int) Math.ceil(radius * 2.0d) + 3];

        for (int dx = 0; dx < dstW; dx++) {
            double center = (dx + 0.5d) * scale - 0.5d;
            int left = (int) Math.floor(center - radius);
            int right = (int) Math.ceil(center + radius);
            int count = right - left + 1;
            if (count > weights.length) {
                weights = new double[count];
            }
            double wSum = 0.0d;
            for (int i = 0; i < count; i++) {
                double w = lanczos3(((left + i) - center) / filterScale);
                weights[i] = w;
                wSum += w;
            }
            if (Math.abs(wSum) < 1e-9d) wSum = 1.0d;

            double aAcc = 0.0d;
            double rAcc = 0.0d;
            double gAcc = 0.0d;
            double bAcc = 0.0d;
            for (int i = 0; i < count; i++) {
                double wn = weights[i] / wSum;
                int sx = clampIndex(left + i, srcW - 1);
                int px = srcRow[sx];
                aAcc += ((px >>> 24) & 0xFF) * wn;
                rAcc += ((px >>> 16) & 0xFF) * wn;
                gAcc += ((px >>> 8) & 0xFF) * wn;
                bAcc += (px & 0xFF) * wn;
            }
            out[dx] = (clampByte(aAcc) << 24)
                    | (clampByte(rAcc) << 16)
                    | (clampByte(gAcc) << 8)
                    | clampByte(bAcc);
        }
        return out;
    }

    /**
     * Multi-step banded separable Lanczos-3 CPU upscaler.
     * Steps by <= 2x per stage so 4x scaling avoids excessive ringing and keeps working RAM bounded.
     */
    static Bitmap upscaleCpuLanczos3(Bitmap source, int targetW, int targetH) {
        Bitmap current = source;
        boolean ownsCurrent = false;
        try {
            while (current.getWidth() < targetW || current.getHeight() < targetH) {
                int nextW = Math.min(targetW, current.getWidth() * 2);
                int nextH = Math.min(targetH, current.getHeight() * 2);
                Bitmap step = resampleBitmapLanczos3(current, nextW, nextH);
                if (ownsCurrent && current != source && !current.isRecycled()) {
                    current.recycle();
                }
                current = step;
                ownsCurrent = true;
                if (current == null) return null;
            }
            return current;
        } catch (Throwable t) {
            if (ownsCurrent && current != null && current != source && !current.isRecycled()) {
                current.recycle();
            }
            throw t;
        }
    }

    private static Bitmap resampleBitmapLanczos3(Bitmap src, int dstW, int dstH) {
        final int srcW = src.getWidth();
        final int srcH = src.getHeight();
        Bitmap dst = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888);

        // Precompute horizontal tap tables once for the entire image
        final double scaleX = (double) srcW / (double) dstW;
        final double filterScaleX = Math.max(1.0d, scaleX);
        final double radiusX = 3.0d * filterScaleX;
        final int maxTapsX = (int) Math.ceil(radiusX * 2.0d) + 2;
        final int[] xStart = new int[dstW];
        final int[] xCount = new int[dstW];
        final float[] xWeights = new float[dstW * maxTapsX];

        for (int dx = 0; dx < dstW; dx++) {
            double center = (dx + 0.5d) * scaleX - 0.5d;
            int left = (int) Math.floor(center - radiusX);
            int right = (int) Math.ceil(center + radiusX);
            int cnt = Math.min(maxTapsX, Math.max(1, right - left + 1));
            xStart[dx] = left;
            xCount[dx] = cnt;
            double wSum = 0.0d;
            int base = dx * maxTapsX;
            for (int i = 0; i < cnt; i++) {
                double w = lanczos3(((left + i) - center) / filterScaleX);
                xWeights[base + i] = (float) w;
                wSum += w;
            }
            float invSum = (float) (Math.abs(wSum) < 1e-9d ? 1.0d : (1.0d / wSum));
            for (int i = 0; i < cnt; i++) {
                xWeights[base + i] *= invSum;
            }
        }

        // Banded vertical pass: keep a rolling ring buffer of horizontally-resampled source rows
        final double scaleY = (double) srcH / (double) dstH;
        final double filterScaleY = Math.max(1.0d, scaleY);
        final double radiusY = 3.0d * filterScaleY;
        final int ringSize = Math.max(12, (int) Math.ceil(radiusY * 2.0d) + 4);
        final int[][] hCache = new int[ringSize][dstW];
        final int[] hCacheRowIdx = new int[ringSize];
        for (int i = 0; i < ringSize; i++) hCacheRowIdx[i] = -1;

        final int[] srcRowBuf = new int[srcW];
        final int[] outRowBuf = new int[dstW];
        final double[] yWeights = new double[ringSize];

        for (int dy = 0; dy < dstH; dy++) {
            double centerY = (dy + 0.5d) * scaleY - 0.5d;
            int top = (int) Math.floor(centerY - radiusY);
            int bottom = (int) Math.ceil(centerY + radiusY);
            int tapCount = Math.min(ringSize, Math.max(1, bottom - top + 1));

            double wSumY = 0.0d;
            for (int k = 0; k < tapCount; k++) {
                double w = lanczos3(((top + k) - centerY) / filterScaleY);
                yWeights[k] = w;
                wSumY += w;
            }
            double invSumY = Math.abs(wSumY) < 1e-9d ? 1.0d : (1.0d / wSumY);

            // Ensure all required horizontally-resampled source rows are in the ring buffer
            for (int k = 0; k < tapCount; k++) {
                int sy = clampIndex(top + k, srcH - 1);
                int slot = sy % ringSize;
                if (hCacheRowIdx[slot] != sy) {
                    src.getPixels(srcRowBuf, 0, srcW, 0, sy, srcW, 1);
                    resampleHorizontalWithTable(srcRowBuf, srcW, hCache[slot], dstW,
                            xStart, xCount, xWeights, maxTapsX);
                    hCacheRowIdx[slot] = sy;
                }
            }

            // Combine vertical taps into destination row
            for (int dx = 0; dx < dstW; dx++) {
                double aAcc = 0.0d;
                double rAcc = 0.0d;
                double gAcc = 0.0d;
                double bAcc = 0.0d;
                for (int k = 0; k < tapCount; k++) {
                    double wn = yWeights[k] * invSumY;
                    int sy = clampIndex(top + k, srcH - 1);
                    int px = hCache[sy % ringSize][dx];
                    aAcc += ((px >>> 24) & 0xFF) * wn;
                    rAcc += ((px >>> 16) & 0xFF) * wn;
                    gAcc += ((px >>> 8) & 0xFF) * wn;
                    bAcc += (px & 0xFF) * wn;
                }
                outRowBuf[dx] = (clampByte(aAcc) << 24)
                        | (clampByte(rAcc) << 16)
                        | (clampByte(gAcc) << 8)
                        | clampByte(bAcc);
            }
            dst.setPixels(outRowBuf, 0, dstW, 0, dy, dstW, 1);
        }
        return dst;
    }

    private static void resampleHorizontalWithTable(int[] srcRow, int srcW, int[] dstRow, int dstW,
                                                    int[] xStart, int[] xCount, float[] xWeights, int maxTaps) {
        int maxSrc = srcW - 1;
        for (int dx = 0; dx < dstW; dx++) {
            int left = xStart[dx];
            int cnt = xCount[dx];
            int base = dx * maxTaps;
            float aAcc = 0f;
            float rAcc = 0f;
            float gAcc = 0f;
            float bAcc = 0f;
            for (int i = 0; i < cnt; i++) {
                float w = xWeights[base + i];
                int sx = clampIndex(left + i, maxSrc);
                int px = srcRow[sx];
                aAcc += ((px >>> 24) & 0xFF) * w;
                rAcc += ((px >>> 16) & 0xFF) * w;
                gAcc += ((px >>> 8) & 0xFF) * w;
                bAcc += (px & 0xFF) * w;
            }
            dstRow[dx] = (clampByte(aAcc) << 24)
                    | (clampByte(rAcc) << 16)
                    | (clampByte(gAcc) << 8)
                    | clampByte(bAcc);
        }
    }

    /**
     * Adreno 618 tiled EGL14/GLES20 offscreen Catmull-Rom + luma-only CAS renderer.
     * Splits destination into <= 2048x2048 tiles and uploads overlapping source crops so even
     * 108MP or 4x outputs stay strictly within GPU texture and memory limits.
     */
    private static Bitmap upscaleGpuTiled(Bitmap source, int dstW, int dstH, float sharpen) {
        EGLDisplay display = EGL14.EGL_NO_DISPLAY;
        EGLContext eglContext = EGL14.EGL_NO_CONTEXT;
        EGLSurface eglSurface = EGL14.EGL_NO_SURFACE;
        int program = 0;
        int[] fbo = new int[1];
        int[] fboTex = new int[1];
        int[] srcTex = new int[1];
        Bitmap result = null;
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (display == EGL14.EGL_NO_DISPLAY) return null;
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null;

            int[] configAttribs = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                    || numConfigs[0] <= 0) {
                return null;
            }
            int[] ctxAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            eglContext = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttribs, 0);
            if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) return null;

            int[] pbufferAttribs = {EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE};
            eglSurface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttribs, 0);
            if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) return null;
            if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return null;

            int[] maxTex = new int[1];
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTex, 0);
            int safeTile = Math.min(GPU_TILE_SIZE, Math.max(512, maxTex[0] / 2));

            program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER);
            if (program == 0) return null;

            GLES20.glGenFramebuffers(1, fbo, 0);
            GLES20.glGenTextures(1, fboTex, 0);
            GLES20.glGenTextures(1, srcTex, 0);

            int aPos = GLES20.glGetAttribLocation(program, "aPos");
            int aTex = GLES20.glGetAttribLocation(program, "aTex");
            int uTex = GLES20.glGetUniformLocation(program, "uTex");
            int uTexSize = GLES20.glGetUniformLocation(program, "uTexSize");
            int uInvTexSize = GLES20.glGetUniformLocation(program, "uInvTexSize");
            int uSharpen = GLES20.glGetUniformLocation(program, "uSharpen");

            FloatBuffer posBuf = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            posBuf.put(new float[]{-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f}).position(0);
            FloatBuffer texBuf = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();

            result = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888);
            int srcW = source.getWidth();
            int srcH = source.getHeight();
            int[] rowPixels = new int[safeTile];

            for (int ty = 0; ty < dstH; ty += safeTile) {
                int tileH = Math.min(safeTile, dstH - ty);
                for (int tx = 0; tx < dstW; tx += safeTile) {
                    int tileW = Math.min(safeTile, dstW - tx);

                    double sx0f = ((double) tx / dstW) * srcW;
                    double sy0f = ((double) ty / dstH) * srcH;
                    double sx1f = ((double) (tx + tileW) / dstW) * srcW;
                    double sy1f = ((double) (ty + tileH) / dstH) * srcH;

                    int cropX = Math.max(0, (int) Math.floor(sx0f) - GPU_TILE_OVERLAP);
                    int cropY = Math.max(0, (int) Math.floor(sy0f) - GPU_TILE_OVERLAP);
                    int cropR = Math.min(srcW, (int) Math.ceil(sx1f) + GPU_TILE_OVERLAP);
                    int cropB = Math.min(srcH, (int) Math.ceil(sy1f) + GPU_TILE_OVERLAP);
                    int cropW = Math.max(1, cropR - cropX);
                    int cropH = Math.max(1, cropB - cropY);

                    Bitmap crop = Bitmap.createBitmap(source, cropX, cropY, cropW, cropH);
                    try {
                        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, srcTex[0]);
                        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, crop, 0);
                    } finally {
                        if (crop != source && !crop.isRecycled()) crop.recycle();
                    }

                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTex[0]);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, tileW, tileH, 0,
                            GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);

                    GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo[0]);
                    GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0,
                            GLES20.GL_TEXTURE_2D, fboTex[0], 0);
                    if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                        result.recycle();
                        return null;
                    }

                    float u0 = (float) ((sx0f - cropX) / cropW);
                    float v0 = (float) ((sy0f - cropY) / cropH);
                    float u1 = (float) ((sx1f - cropX) / cropW);
                    float v1 = (float) ((sy1f - cropY) / cropH);
                    texBuf.clear();
                    texBuf.put(new float[]{u0, v0, u1, v0, u0, v1, u1, v1}).position(0);

                    GLES20.glViewport(0, 0, tileW, tileH);
                    GLES20.glUseProgram(program);
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, srcTex[0]);
                    GLES20.glUniform1i(uTex, 0);
                    GLES20.glUniform2f(uTexSize, cropW, cropH);
                    GLES20.glUniform2f(uInvTexSize, 1f / cropW, 1f / cropH);
                    GLES20.glUniform1f(uSharpen, sharpen);

                    GLES20.glEnableVertexAttribArray(aPos);
                    GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, posBuf);
                    GLES20.glEnableVertexAttribArray(aTex);
                    GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texBuf);
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
                    GLES20.glDisableVertexAttribArray(aPos);
                    GLES20.glDisableVertexAttribArray(aTex);
                    GLES20.glFinish();

                    ByteBuffer readBuf = ByteBuffer.allocateDirect(tileW * tileH * 4).order(ByteOrder.nativeOrder());
                    GLES20.glReadPixels(0, 0, tileW, tileH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, readBuf);
                    byte[] rgba = new byte[tileW * 4];
                    for (int row = 0; row < tileH; row++) {
                        readBuf.position(row * tileW * 4);
                        readBuf.get(rgba, 0, tileW * 4);
                        for (int col = 0; col < tileW; col++) {
                            int idx = col * 4;
                            int r = rgba[idx] & 0xFF;
                            int g = rgba[idx + 1] & 0xFF;
                            int b = rgba[idx + 2] & 0xFF;
                            int a = rgba[idx + 3] & 0xFF;
                            rowPixels[col] = (a << 24) | (r << 16) | (g << 8) | b;
                        }
                        result.setPixels(rowPixels, 0, tileW, tx, ty + row, tileW, 1);
                    }
                }
            }
            return result;
        } catch (OutOfMemoryError oom) {
            if (result != null && !result.isRecycled()) result.recycle();
            throw oom;
        } finally {
            try {
                if (fbo[0] != 0) GLES20.glDeleteFramebuffers(1, fbo, 0);
                if (fboTex[0] != 0) GLES20.glDeleteTextures(1, fboTex, 0);
                if (srcTex[0] != 0) GLES20.glDeleteTextures(1, srcTex, 0);
                if (program != 0) GLES20.glDeleteProgram(program);
            } catch (Throwable ignored) {
            }
            try {
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface);
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext);
                    EGL14.eglTerminate(display);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static int buildProgram(String vsSrc, String fsSrc) {
        int vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSrc);
        if (vs == 0) return 0;
        int fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSrc);
        if (fs == 0) {
            GLES20.glDeleteShader(vs);
            return 0;
        }
        int prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, vs);
        GLES20.glAttachShader(prog, fs);
        GLES20.glLinkProgram(prog);
        int[] linked = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linked, 0);
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        if (linked[0] == 0) {
            GLES20.glDeleteProgram(prog);
            return 0;
        }
        return prog;
    }

    private static int compileShader(int type, String src) {
        int shader = GLES20.glCreateShader(type);
        if (shader == 0) return 0;
        GLES20.glShaderSource(shader, src);
        GLES20.glCompileShader(shader);
        int[] status = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
        if (status[0] == 0) {
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    /**
     * Reads up to 64 KB from an InputStream and extracts EXIF/TIFF IFD0 tag 0x0112 (Orientation).
     * Supports raw Little-Endian ("II") and Big-Endian ("MM") TIFF/DNG streams as well as JPEG APP1.
     *
     * @return orientation 1..8, or 0 (ORIENTATION_UNDEFINED) if absent or malformed.
     */
    public static int parseTiffOrientation(InputStream is) {
        if (is == null) return 0;
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(8192);
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while (total < MAX_TIFF_HEADER_BYTES
                    && (n = is.read(buf, 0, Math.min(buf.length, MAX_TIFF_HEADER_BYTES - total))) > 0) {
                bos.write(buf, 0, n);
                total += n;
            }
            return parseTiffOrientation(bos.toByteArray());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    /**
     * Parses TIFF IFD0 tag 0x0112 (Orientation) from a byte array containing either a raw TIFF/DNG
     * header ("II" / "MM") or a JPEG stream containing an APP1 "Exif\0\0" segment.
     */
    public static int parseTiffOrientation(byte[] data) {
        if (data == null || data.length < 14) return 0;
        int tiffStart = 0;

        // If JPEG SOI (0xFF 0xD8), locate APP1 (0xFF 0xE1) with "Exif\0\0"
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8) {
            int pos = 2;
            tiffStart = -1;
            while (pos + 4 <= data.length) {
                while (pos < data.length && (data[pos] & 0xFF) == 0xFF) {
                    pos++;
                }
                if (pos >= data.length) break;
                int marker = data[pos++] & 0xFF;
                if (marker == 0xDA || marker == 0xD9) break; // SOS / EOI
                if (pos + 2 > data.length) break;
                int segLen = ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
                if (segLen < 2 || pos + segLen > data.length) break;
                if (marker == 0xE1 && segLen >= 16
                        && data[pos + 2] == 'E' && data[pos + 3] == 'x'
                        && data[pos + 4] == 'i' && data[pos + 5] == 'f'
                        && data[pos + 6] == 0 && data[pos + 7] == 0) {
                    tiffStart = pos + 8;
                    break;
                }
                pos += segLen;
            }
            if (tiffStart < 0 || tiffStart + 14 > data.length) return 0;
        }

        boolean littleEndian;
        if (data[tiffStart] == 'I' && data[tiffStart + 1] == 'I') {
            littleEndian = true;
        } else if (data[tiffStart] == 'M' && data[tiffStart + 1] == 'M') {
            littleEndian = false;
        } else {
            return 0;
        }

        int magic = readU16(data, tiffStart + 2, littleEndian);
        if (magic != 42) return 0;

        long ifdOffset = readU32(data, tiffStart + 4, littleEndian);
        if (ifdOffset < 8 || tiffStart + ifdOffset + 2 > data.length) return 0;

        int ifdPos = (int) (tiffStart + ifdOffset);
        int entryCount = Math.min(256, readU16(data, ifdPos, littleEndian));
        int cursor = ifdPos + 2;
        for (int i = 0; i < entryCount; i++) {
            if (cursor + 12 > data.length) break;
            int tag = readU16(data, cursor, littleEndian);
            if (tag == 0x0112) {
                int type = readU16(data, cursor + 2, littleEndian);
                int val;
                if (type == 3) { // SHORT (2 bytes stored at start of 4-byte value field)
                    val = readU16(data, cursor + 8, littleEndian);
                } else {
                    val = (int) readU32(data, cursor + 8, littleEndian);
                }
                return (val >= 1 && val <= 8) ? val : 0;
            }
            cursor += 12;
        }
        return 0;
    }

    private static int readU16(byte[] data, int off, boolean le) {
        if (le) {
            return (data[off] & 0xFF) | ((data[off + 1] & 0xFF) << 8);
        }
        return ((data[off] & 0xFF) << 8) | (data[off + 1] & 0xFF);
    }

    private static long readU32(byte[] data, int off, boolean le) {
        if (le) {
            return (data[off] & 0xFFL)
                    | ((data[off + 1] & 0xFFL) << 8)
                    | ((data[off + 2] & 0xFFL) << 16)
                    | ((data[off + 3] & 0xFFL) << 24);
        }
        return ((data[off] & 0xFFL) << 24)
                | ((data[off + 1] & 0xFFL) << 16)
                | ((data[off + 2] & 0xFFL) << 8)
                | (data[off + 3] & 0xFFL);
    }

    private static int clampIndex(int idx, int max) {
        return idx < 0 ? 0 : (idx > max ? max : idx);
    }

    private static int clampByte(double v) {
        int iv = (int) Math.round(v);
        return iv < 0 ? 0 : (iv > 255 ? 255 : iv);
    }
}
