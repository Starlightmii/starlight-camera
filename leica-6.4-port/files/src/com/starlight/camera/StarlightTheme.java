package com.starlight.camera;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.TextView;

/**
 * Native Dark Leica Monochrome Dialog & Pill Palette Helper for Starlight Settings (Leica v6.4).
 *
 * Strictly zero camera viewfinder skinning or chrome mutation — Leica Camera v6.4's native UI
 * remains 100% untouched. This helper styles only Starlight's Settings dialogs and optional HUD pill.
 *
 * Credits: Starlight.
 */
final class StarlightTheme {
    static final class Palette {
        final int surface = 0xE6141518;
        final int dialogBg = 0xFF141518;
        final int pillBg = 0xCC181A1F;
        final int inputBg = 0xFF1E2127;
        final int border = 0x38FFFFFF;
        final int accent = 0xFFCE1126;
        final int onPrimary = 0xFFFFFFFF;
        final int textPrimary = 0xFFF5F6F8;
        final int textSecondary = 0xFF9BA1AA;
        final int tempCool = 0xFF67E8F9;
        final int tempWarm = 0xFFFBBF24;
        final int tempHot = 0xFFF87171;
    }

    private static final Palette LEICA_DARK = new Palette();

    private StarlightTheme() {
    }

    static Palette palette(Context ctx) {
        return LEICA_DARK;
    }

    static int highlightColor(Context ctx) {
        return LEICA_DARK.accent;
    }

    static Typeface typeface(Context ctx, boolean bold) {
        return Typeface.create("sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    static void applyFont(TextView tv, Context ctx, boolean bold, boolean condensed) {
        if (tv == null) return;
        Typeface base = condensed
                ? Typeface.create("sans-serif-condensed", bold ? Typeface.BOLD : Typeface.NORMAL)
                : Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTypeface(base, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    static Drawable makeDialogBg(Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(StarlightGlass.dp(ctx, 20));
        d.setColor(LEICA_DARK.dialogBg);
        d.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), LEICA_DARK.border);
        return d;
    }

    static Drawable makeCardBg(Context ctx, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radiusPx);
        d.setColor(LEICA_DARK.surface);
        d.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), LEICA_DARK.border);
        return d;
    }

    static Drawable makePillBg(Context ctx, int radiusPx, boolean primary) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radiusPx);
        d.setColor(primary ? LEICA_DARK.accent : LEICA_DARK.pillBg);
        d.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), primary ? 0x66FFFFFF : LEICA_DARK.border);
        return d;
    }

    static Drawable makeSurfacePillBg(Context ctx, int radiusPx, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(radiusPx);
        d.setColor(LEICA_DARK.inputBg);
        d.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), strokeColor);
        return d;
    }

    static Drawable makeOptionRowBg(Context ctx, boolean checked) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(StarlightGlass.dp(ctx, 12));
        d.setColor(checked ? 0x30CE1126 : 0xFF1C1E24);
        d.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), checked ? LEICA_DARK.accent : 0x24FFFFFF);
        return d;
    }

    static Drawable makeInputBg(Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(StarlightGlass.dp(ctx, 12));
        d.setColor(LEICA_DARK.inputBg);
        d.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), LEICA_DARK.border);
        return d;
    }
}
