package com.starlight.camera;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;

final class GlassDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float radius;
    private final int topColor;
    private final int bottomColor;
    private final int strokeColor;
    private final int sheenColor;
    private float intensity = 1.0f;

    GlassDrawable(float radius, int topColor, int bottomColor, int strokeColor, int sheenColor) {
        this.radius = radius;
        this.topColor = topColor;
        this.bottomColor = bottomColor;
        this.strokeColor = strokeColor;
        this.sheenColor = sheenColor;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.2f);
        glow.setStyle(Paint.Style.STROKE);
    }

    void setIntensity(float value) {
        intensity = Math.max(0.35f, Math.min(1.25f, value));
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        rect.set(getBounds());
        float r = Math.min(radius, Math.min(rect.width(), rect.height()) * 0.5f);
        int aTop = Color.alpha(topColor);
        int aBottom = Color.alpha(bottomColor);
        int top = Color.argb((int) (aTop * intensity), Color.red(topColor), Color.green(topColor), Color.blue(topColor));
        int bottom = Color.argb((int) (aBottom * intensity), Color.red(bottomColor), Color.green(bottomColor), Color.blue(bottomColor));
        fill.setShader(new LinearGradient(0.0f, rect.top, 0.0f, rect.bottom, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, fill);

        sheen.setShader(new LinearGradient(0.0f, rect.top, 0.0f, rect.top + rect.height() * 0.58f,
                Color.argb((int) (Color.alpha(sheenColor) * intensity), 255, 255, 255),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, r, r, sheen);

        stroke.setColor(strokeColor);
        canvas.drawRoundRect(rect, r, r, stroke);

        float inset = Math.max(1.0f, r * 0.12f);
        glow.setStrokeWidth(Math.max(1.0f, r * 0.045f));
        glow.setColor(Color.argb(26, 125, 220, 255));
        canvas.drawRoundRect(new RectF(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset), r - inset, r - inset, glow);
    }

    @Override
    public void setAlpha(int alpha) {
        fill.setAlpha(alpha);
        sheen.setAlpha(alpha);
        stroke.setAlpha(alpha);
        glow.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        fill.setColorFilter(colorFilter);
        sheen.setColorFilter(colorFilter);
        stroke.setColorFilter(colorFilter);
        glow.setColorFilter(colorFilter);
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
