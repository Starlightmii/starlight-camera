package com.starlight.camera;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

/**
 * ColorOS 17 "Living Flow" soft liquid glass drawable with dynamic intensity,
 * specular top-edge sheen, hairline luminous rim, and touch-reactive Counter Glow.
 * Credits: Starlight.
 */
final class GlassDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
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
        stroke.setStrokeWidth(1.25f);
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

        fill.setShader(new LinearGradient(0.0f, rect.top, 0.0f, rect.bottom, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, fill);

        // Soft top-edge specular liquid acrylic reflection
        int sheenAlpha = clampAlpha((int) (Color.alpha(sheenColor) * (0.65f + 0.35f * intensity)));
        sheen.setShader(new LinearGradient(
                0.0f, rect.top,
                0.0f, rect.top + rect.height() * 0.54f,
                Color.argb(sheenAlpha, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, sheen);

        // Touch-reactive Luminous Counter Glow
        if (counterGlowAlpha > 0.01f) {
            float cx = rect.left + rect.width() * counterGlowX;
            float cy = rect.top + rect.height() * counterGlowY;
            float glowRadius = Math.max(rect.width(), rect.height()) * 0.72f;
            int cAlpha = clampAlpha((int) (96 * counterGlowAlpha));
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

        // Luminous gradient hairline rim (brighter top, icy cyan bottom)
        int rimTop = Color.argb(
                clampAlpha((int) (Color.alpha(strokeColor) * (0.7f + 0.3f * intensity))),
                Color.red(strokeColor), Color.green(strokeColor), Color.blue(strokeColor));
        int rimBottom = Color.argb(
                clampAlpha((int) (Color.alpha(strokeColor) * 0.45f)),
                (accentGlowRgb >> 16) & 0xFF,
                (accentGlowRgb >> 8) & 0xFF,
                accentGlowRgb & 0xFF);
        stroke.setShader(new LinearGradient(0.0f, rect.top, 0.0f, rect.bottom, rimTop, rimBottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, stroke);

        // Subtle soft inner depth halo
        float inset = Math.max(1.2f, r * 0.11f);
        if (rect.width() > inset * 2.5f && rect.height() > inset * 2.5f) {
            glow.setStrokeWidth(Math.max(1.0f, r * 0.04f));
            glow.setColor(Color.argb(
                    clampAlpha((int) (24 * intensity)),
                    (accentGlowRgb >> 16) & 0xFF,
                    (accentGlowRgb >> 8) & 0xFF,
                    accentGlowRgb & 0xFF));
            insetRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            canvas.drawRoundRect(insetRect, Math.max(0f, r - inset), Math.max(0f, r - inset), glow);
        }
    }

    private static int clampAlpha(int alpha) {
        return Math.max(0, Math.min(255, alpha));
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        sheen.setAlpha(alpha);
        stroke.setAlpha(alpha);
        glow.setAlpha(alpha);
        counterGlow.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        sheen.setColorFilter(colorFilter);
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
