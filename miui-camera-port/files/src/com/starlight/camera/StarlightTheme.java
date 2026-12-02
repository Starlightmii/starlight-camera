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
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.Locale;

/**
 * Starlight Full-Camera Chrome Skinning, Opaque Theme & Typography Engine for MIUI Camera 6.1 (Compat22).
 *
 * Compat22 Upgrade:
 *  - Switching between Pitch Black OLED, Leica M Red, HyperOS Matte, and Hasselblad Amber now
 *    VISIBLY transforms the live MIUI Camera interface in real time (zero restart required):
 *      * CameraSnapView (shutter button): crisp themed halo ring + optical index tick
 *      * Active mode strip labels & zoom capsule: themed accent color + switchable typography
 *      * Non-preview opaque bezels, FragmentTopMenu drawer, Stats HUD, Live Studio & Settings
 *  - Strictly skips SurfaceView/TextureView preview bounds so the viewfinder stays 100% unobstructed.
 *  - Dual-layer tint-immune LV/LA LeicaBadgeDrawable kills the top-right solid white square forever.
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
        public final int shutterRing;
        public final int onPrimary;
        public final int textPrimary;
        public final int textSecondary;

        Palette(int bg, int surface, int elevated, int border, int primary,
                int accent, int shutterRing, int onPrimary, int textPrimary, int textSecondary) {
            this.bg = bg;
            this.surface = surface;
            this.elevated = elevated;
            this.border = border;
            this.primary = primary;
            this.accent = accent;
            this.shutterRing = shutterRing;
            this.onPrimary = onPrimary;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
        }
    }

    private static final Palette PAL_PITCH_BLACK = new Palette(
            0xFF000000, 0xFF0B0B0D, 0xFF151519, 0xFF2C2C33,
            0xFFFFFFFF, 0xFFD92B2B, 0xFFFFFFFF, 0xFF000000, 0xFFF5F5F7, 0xFF8E8E93);

    private static final Palette PAL_LEICA_RED = new Palette(
            0xFF08080A, 0xFF141114, 0xFF1E171B, 0xFF5A1E28,
            0xFFCE1126, 0xFFFF3B4E, 0xFFCE1126, 0xFFFFFFFF, 0xFFF8F8FA, 0xFFA29CA4);

    private static final Palette PAL_HYPEROS_MATTE = new Palette(
            0xFF111318, 0xFF1C2028, 0xFF262B36, 0xFF394152,
            0xFFF5A623, 0xFF3B82F6, 0xFFF5A623, 0xFF0B0D11, 0xFFF4F6FA, 0xFF9CA3AF);

    private static final Palette PAL_HASSELBLAD_AMBER = new Palette(
            0xFF0C0D10, 0xFF17181E, 0xFF232229, 0xFF52401E,
            0xFFF59E0B, 0xFFFBBF24, 0xFFF59E0B, 0xFF0A0A0C, 0xFFF8FAFC, 0xFF9AA3B2);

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
        if (THEME_LEICA_RED.equalsIgnoreCase(theme)) return "Leica M Red (Crimson Ring & Graphite)";
        if (THEME_HYPEROS_MATTE.equalsIgnoreCase(theme)) return "HyperOS Matte (Graphite & Xiaomi Gold)";
        if (THEME_HASSELBLAD_AMBER.equalsIgnoreCase(theme)) return "Hasselblad Amber (Slate & Orange Shutter)";
        return "Pitch Black OLED (Pure #000000 & Crimson)";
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

    public static Drawable makeDialogBg(Context ctx) {
        Palette p = palette(ctx);
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(StarlightGlass.dp(ctx, 22));
        gd.setColor(p.bg);
        gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), p.border);
        return gd;
    }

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
     * Full-Camera Chrome Skinning (Compat22):
     * Visibly applies the active opaque theme & switchable font across MIUI Camera's live chrome
     * (shutter halo ring, mode selector typography & active highlight, zoom capsule accents,
     * opaque non-viewfinder bezels, submenu panel) while guaranteeing ZERO haze on the viewfinder.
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
            Palette pal = palette(activity);
            String theme = activeTheme(activity);
            int highlight = highlightColor(activity);
            int accentStroke = THEME_PITCH_BLACK.equals(theme) ? 0xFF2C2C33 : pal.border;

            // Keep window backdrop crisp & opaque for active theme
            try {
                activity.getWindow().setNavigationBarColor(pal.bg);
                activity.getWindow().setStatusBarColor(pal.bg);
            } catch (Throwable ignored) {
            }

            // Skin pulled-down submenu container cleanly without blocking viewfinder
            View topMenuCard = decor.findViewById(0x7f0b07ee);
            if (topMenuCard != null) {
                topMenuCard.setBackground(null);
            }
            View shapeBg = decor.findViewById(0x7f0b07ef);
            if (shapeBg != null) {
                shapeBg.setAlpha(1.0f);
                if (!THEME_PITCH_BLACK.equals(theme)) {
                    GradientDrawable sheetBg = new GradientDrawable();
                    sheetBg.setColor(pal.surface);
                    sheetBg.setCornerRadius(StarlightGlass.dp(activity, 20));
                    sheetBg.setStroke(Math.max(1, StarlightGlass.dp(activity, 1)), accentStroke);
                    shapeBg.setBackground(sheetBg);
                } else {
                    shapeBg.setBackground(null);
                }
            }

            // Traverse MIUI camera chrome widgets safely (skipping SurfaceView / TextureView / GL preview)
            skinChromeTree(activity, decor, pal, theme, highlight, 0);
        } catch (Throwable ignored) {
        }
    }

    private static void skinChromeTree(Activity act, View view, Palette pal, String theme, int highlight, int depth) {
        if (view == null || depth > 14) {
            return;
        }
        if (view instanceof SurfaceView || view instanceof TextureView) {
            return;
        }
        String cls = view.getClass().getName();
        if (cls.contains("GLSurface") || cls.contains("Preview") || cls.contains("FaceView")
                || cls.contains("FocusView")) {
            return;
        }
        Object tag = view.getTag();
        if (tag instanceof String && ((String) tag).startsWith("starlight_")) {
            return;
        }

        String idName = "";
        int id = view.getId();
        if (id != View.NO_ID && view.getResources() != null) {
            try {
                idName = view.getResources().getResourceEntryName(id).toLowerCase(Locale.US);
            } catch (Throwable ignored) {
            }
        }

        // 1. CameraSnapView (Primary Shutter Button) — apply unmistakable themed halo ring!
        if (cls.endsWith("CameraSnapView") || idName.contains("v9_shutter_button")) {
            try {
                view.setForeground(new ShutterHaloDrawable(act, pal, theme));
            } catch (Throwable ignored) {
            }
            return;
        }

        // 2. Dual-layer white-square guard on any StrikethroughImageView carrying Leica CV_TYPE metadata
        if (view instanceof ImageView && (cls.contains("StrikethroughImageView") || cls.contains("TopBar"))) {
            CharSequence cd = view.getContentDescription();
            if (cd != null) {
                String lower = cd.toString().toLowerCase(Locale.US);
                if (lower.contains("leica") || lower.contains("vibrant") || lower.contains("authentic")) {
                    boolean authentic = lower.contains("authentic") || lower.contains("classic");
                    StarlightGlass.forceLeicaBadgeOnView((ImageView) view, authentic);
                    return;
                }
            }
        }

        // 3. Opaque camera bezel containers (never viewfinder)
        if (idName.equals("bottom_action") || idName.equals("v9_bottom_parent_horizontal")
                || idName.equals("mode_select_layout") || idName.equals("camera_mode_list")) {
            if (!THEME_PITCH_BLACK.equals(theme)) {
                GradientDrawable bezel = new GradientDrawable();
                bezel.setColor(pal.bg);
                bezel.setStroke(Math.max(1, StarlightGlass.dp(act, 1)), pal.border);
                view.setBackground(bezel);
            } else {
                view.setBackgroundColor(0xFF000000);
            }
        }

        // 4. Zoom capsule / ratio toggle accent
        if (cls.contains("ZoomRatioToggleView") || idName.contains("zoom_ratio_toggle")) {
            if (!THEME_PITCH_BLACK.equals(theme)) {
                GradientDrawable pill = new GradientDrawable();
                pill.setColor(0xD9000000 | (pal.surface & 0x00FFFFFF));
                pill.setCornerRadius(StarlightGlass.dp(act, 20));
                pill.setStroke(Math.max(1, StarlightGlass.dp(act, 1)), pal.primary);
                view.setBackground(pill);
            }
        }

        // 5. Mode selector labels & zoom text — apply active switchable font & accent on selected item
        if (view instanceof TextView) {
            TextView tv = (TextView) view;
            if (idName.contains("mode_select_item") || idName.contains("mode_name")
                    || idName.contains("zoom") || idName.contains("top_config")
                    || cls.contains("AdaptiveTextView") || cls.contains("ScrollTextview")) {
                boolean selected = tv.isSelected() || tv.isActivated();
                applyFont(tv, act, selected, selected);
                if (selected && !THEME_PITCH_BLACK.equals(theme)) {
                    tv.setTextColor(highlight);
                }
            }
        }

        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            int n = vg.getChildCount();
            for (int i = 0; i < n; i++) {
                skinChromeTree(act, vg.getChildAt(i), pal, theme, highlight, depth + 1);
            }
        }
    }

    /**
     * Crisp non-intercepting outer precision halo ring rendered cleanly on MIUI's CameraSnapView
     * so every theme (Pitch Black OLED, Leica M Red, HyperOS Matte, Hasselblad Amber) gives the
     * live camera shutter button an unmistakable flagship signature.
     */
    private static final class ShutterHaloDrawable extends Drawable {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean showDot;
        private final float strokePx;

        ShutterHaloDrawable(Context ctx, Palette pal, String theme) {
            this.strokePx = Math.max(3f, StarlightGlass.dp(ctx, THEME_PITCH_BLACK.equals(theme) ? 2 : 3));
            this.showDot = !THEME_HYPEROS_MATTE.equals(theme);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeWidth(strokePx);
            ringPaint.setColor(THEME_PITCH_BLACK.equals(theme) ? 0x66FFFFFF : pal.shutterRing);

            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(THEME_PITCH_BLACK.equals(theme) ? 0xFFD92B2B : pal.accent);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float size = Math.min(b.width(), b.height());
            if (size <= 16f) {
                return;
            }
            float cx = b.centerX();
            float cy = b.centerY();
            float r = (size * 0.44f) - strokePx * 0.5f;
            canvas.drawCircle(cx, cy, r, ringPaint);
            if (showDot) {
                float dotR = Math.max(3f, size * 0.032f);
                canvas.drawCircle(cx, cy - r, dotR, dotPaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            ringPaint.setAlpha(alpha);
            dotPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            // Ignored to preserve crisp theme ring color
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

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

            float dotR = Math.max(2.2f, size * 0.09f);
            canvas.drawCircle(box.right - dotR * 2.0f, box.top + dotR * 2.0f, dotR, dotPaint);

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
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
