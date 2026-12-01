package com.starlight.camera;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.TextView;
import java.util.Locale;

/**
 * Starlight Opaque Pro Camera Theme & Typography Engine for MIUI Camera 6.1 (Compat21).
 *
 * Liquid Glass has been completely removed to guarantee pure viewfinder clarity and
 * zero dialog text bleed-through. Ships 4 high-contrast opaque themes + 3 switchable fonts:
 *
 * Themes:
 *  - pitch_black (Default): Pure #000000 OLED black with crisp white pills & Leica crimson accent
 *  - leica_red            : Deep anodized #08080A black with iconic #CE1126 Leica M Red accents
 *  - hyperos_matte        : Clean Xiaomi HyperOS matte graphite (#101216) with camera gold (#F5A623)
 *  - hasselblad_amber     : Medium-format charcoal (#0C0D10) with Hasselblad shutter amber (#F59E0B)
 *
 * Fonts:
 *  - leica_condensed (Default): Precision condensed rangefinder sans-serif
 *  - modern_sans              : Clean native HyperOS / MIUI geometric sans-serif
 *  - tech_mono                : Crisp monospace for exposure & telemetry readouts
 *
 * Also renders crisp Leica Vibrant (LV) / Leica Authentic (LA) badges immune to MIUI's
 * solid-white PorterDuff tint so the top-right white square never appears again.
 *
 * Credits: Starlight.
 */
public final class StarlightTheme {
    public static final String THEME_PITCH_BLACK = "pitch_black";
    public static final String THEME_LEICA_RED = "leica_red";
    public static final String THEME_HYPEROS_MATTE = "hyperos_matte";
    public static final String THEME_HASSELBLAD_AMBER = "hasselblad_amber";

    public static final String FONT_LEICA_CONDENSED = "leica_condensed";
    public static final String FONT_MODERN_SANS = "modern_sans";
    public static final String FONT_TECH_MONO = "tech_mono";

    public static final class Palette {
        public final int bg;
        public final int surface;
        public final int elevated;
        public final int border;
        public final int primary;
        public final int accent;
        public final int onPrimary;
        public final int textPrimary;
        public final int textSecondary;

        Palette(int bg, int surface, int elevated, int border, int primary,
                int accent, int onPrimary, int textPrimary, int textSecondary) {
            this.bg = bg;
            this.surface = surface;
            this.elevated = elevated;
            this.border = border;
            this.primary = primary;
            this.accent = accent;
            this.onPrimary = onPrimary;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
        }
    }

    private static final Palette PAL_PITCH_BLACK = new Palette(
            0xFF000000, 0xFF0B0B0D, 0xFF151519, 0xFF28282E,
            0xFFFFFFFF, 0xFFD92B2B, 0xFF000000, 0xFFF5F5F7, 0xFF8E8E93);

    private static final Palette PAL_LEICA_RED = new Palette(
            0xFF08080A, 0xFF131317, 0xFF1C1C22, 0xFF3E1F24,
            0xFFCE1126, 0xFFF3F4F6, 0xFFFFFFFF, 0xFFF8F8FA, 0xFF9A9AA2);

    private static final Palette PAL_HYPEROS_MATTE = new Palette(
            0xFF101216, 0xFF1B1E24, 0xFF242831, 0xFF323844,
            0xFFF5A623, 0xFF3B82F6, 0xFF0B0D11, 0xFFF4F6FA, 0xFF9CA3AF);

    private static final Palette PAL_HASSELBLAD_AMBER = new Palette(
            0xFF0C0D10, 0xFF16181D, 0xFF20232B, 0xFF3E3522,
            0xFFF59E0B, 0xFFFDE68A, 0xFF0A0A0C, 0xFFF8FAFC, 0xFF94A3B8);

    private StarlightTheme() {
    }

    public static String activeTheme(Context ctx) {
        if (ctx == null) {
            return THEME_PITCH_BLACK;
        }
        String t = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_UI_THEME, THEME_PITCH_BLACK);
        if (THEME_LEICA_RED.equalsIgnoreCase(t)) return THEME_LEICA_RED;
        if (THEME_HYPEROS_MATTE.equalsIgnoreCase(t)) return THEME_HYPEROS_MATTE;
        if (THEME_HASSELBLAD_AMBER.equalsIgnoreCase(t)) return THEME_HASSELBLAD_AMBER;
        // Migrate legacy Compat20 liquid_glass / miui_default / leica_dark seamlessly
        if ("leica_dark".equalsIgnoreCase(t)) return THEME_LEICA_RED;
        if ("miui_default".equalsIgnoreCase(t)) return THEME_HYPEROS_MATTE;
        return THEME_PITCH_BLACK;
    }

    public static Palette palette(Context ctx) {
        String t = activeTheme(ctx);
        if (THEME_LEICA_RED.equals(t)) return PAL_LEICA_RED;
        if (THEME_HYPEROS_MATTE.equals(t)) return PAL_HYPEROS_MATTE;
        if (THEME_HASSELBLAD_AMBER.equals(t)) return PAL_HASSELBLAD_AMBER;
        return PAL_PITCH_BLACK;
    }

    public static String themeLabel(String theme) {
        if (THEME_LEICA_RED.equalsIgnoreCase(theme)) return "Leica M Red (Crimson & Graphite)";
        if (THEME_HYPEROS_MATTE.equalsIgnoreCase(theme)) return "HyperOS Matte (Graphite & Gold)";
        if (THEME_HASSELBLAD_AMBER.equalsIgnoreCase(theme)) return "Hasselblad Amber (Slate & Amber)";
        return "Pitch Black OLED (Pure #000000)";
    }

    public static String activeFont(Context ctx) {
        if (ctx == null) {
            return FONT_LEICA_CONDENSED;
        }
        String f = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_UI_FONT, FONT_LEICA_CONDENSED);
        if (FONT_MODERN_SANS.equalsIgnoreCase(f)) return FONT_MODERN_SANS;
        if (FONT_TECH_MONO.equalsIgnoreCase(f)) return FONT_TECH_MONO;
        return FONT_LEICA_CONDENSED;
    }

    public static String fontLabel(String font) {
        if (FONT_MODERN_SANS.equalsIgnoreCase(font)) return "Modern Sans (Clean HyperOS)";
        if (FONT_TECH_MONO.equalsIgnoreCase(font)) return "Tech Mono (Precision Telemetry)";
        return "Leica Condensed (Rangefinder)";
    }

    public static Typeface typeface(Context ctx, boolean bold) {
        String f = activeFont(ctx);
        int style = bold ? Typeface.BOLD : Typeface.NORMAL;
        if (FONT_TECH_MONO.equals(f)) {
            return Typeface.create(Typeface.MONOSPACE, style);
        }
        if (FONT_MODERN_SANS.equals(f)) {
            return Typeface.create("sans-serif-medium", style);
        }
        return Typeface.create("sans-serif-condensed", style);
    }

    public static void applyFont(TextView tv, Context ctx, boolean bold, boolean tracked) {
        if (tv == null) {
            return;
        }
        tv.setTypeface(typeface(ctx, bold));
        try {
            String f = activeFont(ctx);
            if (tracked) {
                tv.setLetterSpacing(FONT_TECH_MONO.equals(f) ? 0.04f : (FONT_LEICA_CONDENSED.equals(f) ? 0.06f : 0.02f));
            } else {
                tv.setLetterSpacing(0.0f);
            }
            tv.setFontFeatureSettings("tnum");
        } catch (Throwable ignored) {
        }
    }

    public static int accentColor(Context ctx) {
        return palette(ctx).primary;
    }

    public static int highlightColor(Context ctx) {
        Palette p = palette(ctx);
        return THEME_PITCH_BLACK.equals(activeTheme(ctx)) ? p.accent : p.primary;
    }

    public static Drawable makePillBg(Context ctx, float radiusPx, boolean active) {
        Palette p = palette(ctx);
        int strokePx = Math.max(1, StarlightGlass.dp(ctx, 1));
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        if (active) {
            gd.setColor(p.primary);
            gd.setStroke(strokePx, THEME_PITCH_BLACK.equals(activeTheme(ctx)) ? p.accent : p.primary);
        } else {
            gd.setColor(p.surface);
            gd.setStroke(strokePx, p.border);
        }
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), gd, null);
    }

    public static Drawable makeCardBg(Context ctx, float radiusPx) {
        Palette p = palette(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(p.bg);
        gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), p.border);
        return gd;
    }

    public static Drawable makeSurfacePillBg(Context ctx, float radiusPx, int customStrokeColor) {
        Palette p = palette(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(p.elevated);
        gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), customStrokeColor != 0 ? customStrokeColor : p.border);
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), gd, null);
    }

    public static Drawable makeDangerPillBg(Context ctx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(0xFFCE1126);
        gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), 0xFFFF5252);
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), gd, null);
    }

    /**
     * 100% Opaque Native Dark Dialog Card (Zero bleed-through of Settings text underneath).
     */
    public static Drawable makeDialogBg(Context ctx) {
        Palette p = palette(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(StarlightGlass.dp(ctx, 22));
        gd.setColor(p.bg);
        gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), p.border);
        return gd;
    }

    /**
     * 100% Opaque Option Row Pill inside Settings choice dialogs.
     */
    public static Drawable makeOptionRowBg(Context ctx, boolean selected) {
        Palette p = palette(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(StarlightGlass.dp(ctx, 16));
        gd.setColor(selected ? p.elevated : p.surface);
        int borderCol = selected ? highlightColor(ctx) : p.border;
        int strokePx = Math.max(1, StarlightGlass.dp(ctx, selected ? 2 : 1));
        gd.setStroke(strokePx, borderCol);
        return new RippleDrawable(ColorStateList.valueOf(0x28FFFFFF), gd, null);
    }

    public static Drawable makeInputBg(Context ctx) {
        Palette p = palette(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(StarlightGlass.dp(ctx, 14));
        gd.setColor(p.elevated);
        gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), p.border);
        return gd;
    }

    /**
     * Compat21 guarantees ZERO full-screen translucent overlays on MIUI Camera's live viewfinder.
     * Only clears any accidental legacy background tint on the pulled-down submenu card.
     */
    public static void applyToCameraChrome(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (decor == null) {
                return;
            }
            View topMenuCard = decor.findViewById(0x7f0b07ee);
            if (topMenuCard != null) {
                topMenuCard.setBackground(null);
            }
            View shapeBg = decor.findViewById(0x7f0b07ef);
            if (shapeBg != null) {
                shapeBg.setAlpha(1.0f);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Crisp custom Leica badge replacing Xiaomi's 83-byte solid white placeholder WebPs.
     * Deliberately ignores setColorFilter() so MIUI's white PorterDuffColorFilter(SRC_IN)
     * in StrikethroughImageViewHolder / ExtraAdapter can NEVER turn it into a white square!
     */
    public static Drawable createLeicaBadgeDrawable(boolean authentic) {
        return createLeicaBadgeDrawable(null, authentic);
    }

    public static Drawable createLeicaBadgeDrawable(Context ctx, boolean authentic) {
        return new LeicaBadgeDrawable(ctx, authentic);
    }

    public static final class LeicaBadgeDrawable extends Drawable {
        private final boolean authentic;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        LeicaBadgeDrawable(Context ctx, boolean authentic) {
            this.authentic = authentic;
            Palette pal = palette(ctx);
            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor(0xFF0A0A0C);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setColor(authentic ? 0xFFCE1126 : (THEME_PITCH_BLACK.equals(activeTheme(ctx)) ? 0xFFE5E7EB : pal.primary));
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(0xFFCE1126);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(typeface(ctx, true));
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float pad = Math.min(w, h) * 0.12f;
            float size = Math.min(w, h) - pad * 2f;
            float left = b.centerX() - size * 0.5f;
            float top = b.centerY() - size * 0.5f;
            box.set(left, top, left + size, top + size);
            float radius = size * 0.30f;

            canvas.drawRoundRect(box, radius, radius, bgPaint);
            ringPaint.setStrokeWidth(Math.max(2.0f, size * 0.06f));
            canvas.drawRoundRect(box, radius, radius, ringPaint);

            // Signature Leica red dot at top-right corner
            float dotR = Math.max(2.2f, size * 0.09f);
            canvas.drawCircle(box.right - dotR * 2.0f, box.top + dotR * 2.0f, dotR, dotPaint);

            // Crisp LV (Vibrant) / LA (Authentic) typography
            textPaint.setTextSize(size * 0.43f);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float ty = box.centerY() - (fm.ascent + fm.descent) * 0.5f + size * 0.02f;
            canvas.drawText(authentic ? "LA" : "LV", box.centerX(), ty, textPaint);
        }

        @Override
        public int getIntrinsicWidth() {
            return 84;
        }

        @Override
        public int getIntrinsicHeight() {
            return 84;
        }

        @Override
        public void setAlpha(int alpha) {
            bgPaint.setAlpha(alpha);
            ringPaint.setAlpha(alpha);
            dotPaint.setAlpha(alpha);
            textPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            // Deliberately ignored: MIUI top-bar view holders apply solid-white SRC_IN tint
            // which previously caused the top-right solid white square bug.
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
