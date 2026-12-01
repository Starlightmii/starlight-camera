package com.starlight.camera;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * ColorOS 17 "Living Flow" soft liquid glass drawable with layered specular refraction,
 * adaptive translucency intensity, dual-stop luminous rim, touch-reactive Counter Glow,
 * and Android 12-17 RenderEffect surface frost helper.
 * Credits: Starlight.
 */
final class GlassDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint frostTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bottomRefract = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint counterGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF insetRect = new RectF();

    private final float radius;
    private final int topColor;
    private final int bottomColor;
    private final int strokeColor;
    private final int sheenColor;
    private float intensity = 0.85f;
    private float counterGlowAlpha = 0.0f;
    private float counterGlowX = 0.5f;
    private float counterGlowY = 0.5f;
    private int accentGlowRgb = 0x7CE0FF;

    GlassDrawable(float radius, int topColor, int bottomColor, int strokeColor, int sheenColor) {
        this.radius = radius;
        this.topColor = topColor;
        this.bottomColor = bottomColor;
        this.strokeColor = strokeColor;
        this.sheenColor = sheenColor;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.45f);
        glow.setStyle(Paint.Style.STROKE);
    }

    void setIntensity(float value) {
        intensity = Math.max(0.35f, Math.min(1.25f, value));
        invalidateSelf();
    }

    float getIntensity() {
        return intensity;
    }

    void setAccentGlowRgb(int rgb) {
        this.accentGlowRgb = rgb & 0x00FFFFFF;
        invalidateSelf();
    }

    /**
     * Triggers ColorOS 17 Luminous Counter Glow dispersion around normalized touch coordinates.
     */
    void setCounterGlow(float alpha, float normX, float normY) {
        this.counterGlowAlpha = Math.max(0.0f, Math.min(1.0f, alpha));
        this.counterGlowX = Math.max(0.0f, Math.min(1.0f, normX));
        this.counterGlowY = Math.max(0.0f, Math.min(1.0f, normY));
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        rect.set(getBounds());
        if (rect.width() <= 0f || rect.height() <= 0f) {
            return;
        }
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) * 0.5f);

        int aTop = clampAlpha((int) (Color.alpha(topColor) * intensity));
        int aBottom = clampAlpha((int) (Color.alpha(bottomColor) * intensity));
        int top = Color.argb(aTop, Color.red(topColor), Color.green(topColor), Color.blue(topColor));
        int bottom = Color.argb(aBottom, Color.red(bottomColor), Color.green(bottomColor), Color.blue(bottomColor));

        // 1. Deep smoked translucent obsidian base
        fill.setShader(new LinearGradient(0.0f, rect.top, 0.0f, rect.bottom, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, fill);

        // 2. Subtle frosted liquid dispersion gradient across diagonal axis
        int tintA = clampAlpha((int) (26 * intensity));
        int tintStart = Color.argb(
                tintA,
                (accentGlowRgb >> 16) & 0xFF,
                (accentGlowRgb >> 8) & 0xFF,
                accentGlowRgb & 0xFF);
        frostTint.setShader(new LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                tintStart, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, frostTint);

        // 3. ColorOS 17 top-edge specular liquid acrylic reflection
        int sheenAlpha = clampAlpha((int) (Color.alpha(sheenColor) * (0.72f + 0.35f * intensity)));
        sheen.setShader(new LinearGradient(
                0.0f, rect.top,
                0.0f, rect.top + rect.height() * 0.50f,
                Color.argb(sheenAlpha, 245, 251, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, sheen);

        // 4. Lower optical edge bounce (refraction lift at bottom 28%)
        int bounceA = clampAlpha((int) (22 * intensity));
        bottomRefract.setShader(new LinearGradient(
                0.0f, rect.bottom,
                0.0f, rect.bottom - rect.height() * 0.28f,
                Color.argb(bounceA, (accentGlowRgb >> 16) & 0xFF, (accentGlowRgb >> 8) & 0xFF, accentGlowRgb & 0xFF),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, bottomRefract);

        // 5. Touch-reactive Luminous Counter Glow
        if (counterGlowAlpha > 0.01f) {
            float cx = rect.left + rect.width() * counterGlowX;
            float cy = rect.top + rect.height() * counterGlowY;
            float glowRadius = Math.max(rect.width(), rect.height()) * 0.78f;
            int cAlpha = clampAlpha((int) (112 * counterGlowAlpha));
            int glowColor = Color.argb(
                    cAlpha,
                    (accentGlowRgb >> 16) & 0xFF,
                    (accentGlowRgb >> 8) & 0xFF,
                    accentGlowRgb & 0xFF);
            counterGlow.setShader(new RadialGradient(
                    cx, cy, Math.max(1f, glowRadius),
                    glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, r, r, counterGlow);
        }

        // 6. Hairline luminous specular rim (crisp frost top -> starlight cyan bottom)
        int rimTop = Color.argb(
                clampAlpha((int) (Color.alpha(strokeColor) * (0.85f + 0.30f * intensity))),
                Color.red(strokeColor), Color.green(strokeColor), Color.blue(strokeColor));
        int rimBottom = Color.argb(
                clampAlpha((int) (Color.alpha(strokeColor) * 0.52f)),
                (accentGlowRgb >> 16) & 0xFF,
                (accentGlowRgb >> 8) & 0xFF,
                accentGlowRgb & 0xFF);
        stroke.setShader(new LinearGradient(0.0f, rect.top, 0.0f, rect.bottom, rimTop, rimBottom, Shader.TileMode.CLAMP));
        insetRect.set(rect.left + 0.75f, rect.top + 0.75f, rect.right - 0.75f, rect.bottom - 0.75f);
        canvas.drawRoundRect(insetRect, Math.max(0f, r - 0.75f), Math.max(0f, r - 0.75f), stroke);

        // 7. Inner depth halo
        float inset = Math.max(1.6f, r * 0.12f);
        if (rect.width() > inset * 2.5f && rect.height() > inset * 2.5f) {
            glow.setStrokeWidth(Math.max(1.0f, r * 0.04f));
            glow.setColor(Color.argb(
                    clampAlpha((int) (26 * intensity)),
                    (accentGlowRgb >> 16) & 0xFF,
                    (accentGlowRgb >> 8) & 0xFF,
                    accentGlowRgb & 0xFF));
            insetRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(insetRect, Math.max(0f, r - inset), Math.max(0f, r - inset), glow);
        }
    }

    /**
     * Applies Android 12-17 RenderEffect blur strictly to a dedicated background frost layer
     * (never directly to text containers so labels stay razor sharp).
     */
    static void applyBackdropFrost(View frostLayer, float blurRadiusPx) {
        if (frostLayer == null || Build.VERSION.SDK_INT < 31) {
            return;
        }
        try {
            if (blurRadiusPx > 0.5f) {
                frostLayer.setRenderEffect(RenderEffect.createBlurEffect(
                        blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP));
            } else {
                frostLayer.setRenderEffect(null);
            }
        } catch (Throwable ignored) {
        }
    }

    private static int clampAlpha(int alpha) {
        return Math.max(0, Math.min(255, alpha));
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        frostTint.setAlpha(alpha);
        sheen.setAlpha(alpha);
        bottomRefract.setAlpha(alpha);
        stroke.setAlpha(alpha);
        glow.setAlpha(alpha);
        counterGlow.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        frostTint.setColorFilter(colorFilter);
        sheen.setColorFilter(colorFilter);
        bottomRefract.setColorFilter(colorFilter);
        stroke.setColorFilter(colorFilter);
        glow.setColorFilter(colorFilter);
        counterGlow.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }

    static ViewOutlineProvider outline(final float radiusDp, final float density) {
        return new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusDp * density);
            }
        };
    }
}
