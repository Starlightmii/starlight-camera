package com.starlight.camera;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import java.util.Locale;

/**
 * Starlight UI Theme Engine & Leica Badge Renderer for MIUI Camera 6.1 (Compat20).
 *
 * Confirmed User Themes:
 *  - liquid_glass (Default): ColorOS 17 "Living Flow" translucent frosted obsidian glass,
 *    dual-stop luminous cyan-white refraction rims, specular sheen & Counter Glow.
 *  - miui_default: Clean native Xiaomi MIUI dark matte styling.
 *  - leica_dark: Deep matte Leica carbon with crimson dot & champagne-gold hairline rim.
 *
 * Also skins MIUI Camera's real live viewfinder chrome (zoom capsule, top-bar chevron pill,
 * bottom submenu tray, mode selector strip) AND renders crisp Leica Vibrant (LV) /
 * Leica Authentic (LA) vector badges to permanently replace the 83-byte white square stubs.
 *
 * Credits: Starlight.
 */
public final class StarlightTheme {
    public static final String THEME_LIQUID_GLASS = "liquid_glass";
    public static final String THEME_MIUI_DEFAULT = "miui_default";
    public static final String THEME_LEICA_DARK = "leica_dark";

    private static final int ID_TOP_MENU_CARD = 0x7f0b07ee;
    private static final int ID_TOP_MENU_SHAPE_BG = 0x7f0b07ef;
    private static final int ID_TOP_BAR_CONTAINER = 0x7f0b07e6;

    private StarlightTheme() {
    }

    public static String activeTheme(Context ctx) {
        if (ctx == null) {
            return THEME_LIQUID_GLASS;
        }
        String t = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_UI_THEME, THEME_LIQUID_GLASS);
        if (THEME_MIUI_DEFAULT.equalsIgnoreCase(t)) return THEME_MIUI_DEFAULT;
        if (THEME_LEICA_DARK.equalsIgnoreCase(t)) return THEME_LEICA_DARK;
        return THEME_LIQUID_GLASS;
    }

    public static String themeLabel(String theme) {
        if (THEME_MIUI_DEFAULT.equalsIgnoreCase(theme)) return "MIUI Default (Native Dark)";
        if (THEME_LEICA_DARK.equalsIgnoreCase(theme)) return "Leica Dark (Carbon & Gold)";
        return "ColorOS 17 Liquid Glass (Default)";
    }

    public static int accentColor(Context ctx) {
        String t = activeTheme(ctx);
        if (THEME_LEICA_DARK.equals(t)) return 0xFFE52421;
        if (THEME_MIUI_DEFAULT.equals(t)) return 0xFF2D8CFF;
        return 0xFF7CE0FF;
    }

    public static int accentRgb(Context ctx) {
        return accentColor(ctx) & 0x00FFFFFF;
    }

    public static Drawable makePillBg(Context ctx, float radiusPx, boolean active) {
        String t = activeTheme(ctx);
        if (THEME_MIUI_DEFAULT.equals(t)) {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(radiusPx);
            gd.setColor(active ? 0xFF2D8CFF : 0xCC18191D);
            gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), active ? 0x8063B3FF : 0x26FFFFFF);
            return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), gd, null);
        }
        if (THEME_LEICA_DARK.equals(t)) {
            if (active) {
                return StarlightGlass.makeGlassBg(ctx, radiusPx, 0xEBE52421, 0xD9A81513, 0xFFD666);
            }
            return StarlightGlass.makeGlassBg(ctx, radiusPx, 0xDC131419, 0xCC090A0D, 0xFFD666);
        }
        // ColorOS 17 Liquid Glass (Default)
        if (active) {
            return StarlightGlass.makeGlassBg(ctx, radiusPx, 0xEE7CE0FF, 0xD93FAEE6, 0x7CE0FF);
        }
        return StarlightGlass.makeGlassBg(ctx, radiusPx, 0xC8142235, 0xB009121F, 0x7CE0FF);
    }

    public static Drawable makeDialogBg(Context ctx) {
        String t = activeTheme(ctx);
        float r = StarlightGlass.dp(ctx, 22);
        if (THEME_MIUI_DEFAULT.equals(t)) {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(r);
            gd.setColor(0xFF1A1B1F);
            gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), 0x28FFFFFF);
            return gd;
        }
        if (THEME_LEICA_DARK.equals(t)) {
            return StarlightGlass.makeGlassBg(ctx, r, 0xF514151B, 0xF00B0C10, 0xFFD666);
        }
        return StarlightGlass.makeGlassBg(ctx, r, 0xF2141E2E, 0xEC0B111B, 0x7CE0FF);
    }

    public static Drawable makeInputBg(Context ctx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(StarlightGlass.dp(ctx, 12));
        String t = activeTheme(ctx);
        if (THEME_LEICA_DARK.equals(t)) {
            gd.setColor(0xFF1E2028);
            gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), 0x40FFD666);
        } else if (THEME_MIUI_DEFAULT.equals(t)) {
            gd.setColor(0xFF26282E);
            gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), 0x33FFFFFF);
        } else {
            gd.setColor(0xFF1D283A);
            gd.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), 0x557CE0FF);
        }
        return gd;
    }

    /**
     * Skins MIUI Camera's real native viewfinder chrome (zoom capsule, submenu tray,
     * top chevron pill) according to the active theme so Liquid Glass & Leica Dark
     * are genuinely visible across the live camera UI.
     */
    public static void applyToCameraChrome(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) {
                return;
            }
            String theme = activeTheme(activity);
            boolean isGlass = THEME_LIQUID_GLASS.equals(theme);
            boolean isLeica = THEME_LEICA_DARK.equals(theme);

            // 1. Style pulled-down submenu tray card (0x7f0b07ee / 0x7f0b07ef)
            View topMenuCard = decor.findViewById(ID_TOP_MENU_CARD);
            if (topMenuCard != null) {
                if (isGlass) {
                    topMenuCard.setBackground(StarlightGlass.makeGlassBg(
                            activity, StarlightGlass.dp(activity, 20), 0xC8101C2D, 0xB508101B, 0x7CE0FF));
                } else if (isLeica) {
                    topMenuCard.setBackground(StarlightGlass.makeGlassBg(
                            activity, StarlightGlass.dp(activity, 20), 0xE614151B, 0xDC0A0B0F, 0xFFD666));
                } else {
                    topMenuCard.setBackground(null);
                }
            }
            View shapeBg = decor.findViewById(ID_TOP_MENU_SHAPE_BG);
            if (shapeBg != null) {
                shapeBg.setAlpha((isGlass || isLeica) ? 0.18f : 1.0f);
            }

            // 2. Style native zoom ratio toggle bar & top chevron pill by resource entry name
            skinKnownChromeRecursive(activity, (ViewGroup) decor, theme, 0);
        } catch (Throwable t) {
            StarlightLogger.w("THEME", "applyToCameraChrome: " + t.getMessage());
        }
    }

    private static void skinKnownChromeRecursive(Activity activity, ViewGroup group, String theme, int depth) {
        if (depth > 11 || group == null) {
            return;
        }
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == null) {
                continue;
            }
            int id = child.getId();
            if (id != View.NO_ID && id != ID_TOP_BAR_CONTAINER) {
                String name = safeResName(child);
                if (name != null) {
                    if (name.contains("zoom_ratio_toggle") || name.contains("dual_camera_zoom")
                            || name.contains("zoom_map") || name.contains("zoom_index")) {
                        applyChromePillStyle(activity, child, theme, 24);
                    } else if (name.contains("top_tip_layout") || name.contains("top_config_expand")) {
                        applyChromePillStyle(activity, child, theme, 18);
                    } else if (name.contains("mode_select_layout") || name.contains("bottom_action_snap")) {
                        if (THEME_LIQUID_GLASS.equals(theme)) {
                            child.setBackground(StarlightGlass.makeGlassBg(
                                    activity, StarlightGlass.dp(activity, 22), 0x66101D30, 0x44080F1A, 0x7CE0FF));
                        } else if (THEME_LEICA_DARK.equals(theme)) {
                            child.setBackground(StarlightGlass.makeGlassBg(
                                    activity, StarlightGlass.dp(activity, 22), 0x80121318, 0x6608090C, 0xFFD666));
                        } else {
                            child.setBackground(null);
                        }
                    }
                }
            }
            if (child instanceof ViewGroup) {
                skinKnownChromeRecursive(activity, (ViewGroup) child, theme, depth + 1);
            }
        }
    }

    private static void applyChromePillStyle(Activity activity, View target, String theme, int radiusDp) {
        if (THEME_LIQUID_GLASS.equals(theme)) {
            target.setBackground(StarlightGlass.makeGlassBg(
                    activity, StarlightGlass.dp(activity, radiusDp), 0xB8112034, 0x9C08111E, 0x7CE0FF));
        } else if (THEME_LEICA_DARK.equals(theme)) {
            target.setBackground(StarlightGlass.makeGlassBg(
                    activity, StarlightGlass.dp(activity, radiusDp), 0xD814151A, 0xCC0A0B0E, 0xFFD666));
        } else {
            target.setBackground(null);
        }
    }

    private static String safeResName(View v) {
        try {
            if (v.getResources() != null) {
                return v.getResources().getResourceEntryName(v.getId()).toLowerCase(Locale.US);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Crisp custom Leica badge replacing Xiaomi's 83-byte solid white placeholder WebPs
     * (ic_west_coast_princess / ic_west_coast_queen / ic_cvtype_item_1_top_mm / ic_cvtype_item_2_top_mm).
     */
    public static Drawable createLeicaBadgeDrawable(boolean authentic) {
        return new LeicaBadgeDrawable(authentic);
    }

    private static final class LeicaBadgeDrawable extends Drawable {
        private final boolean authentic;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        LeicaBadgeDrawable(boolean authentic) {
            this.authentic = authentic;
            bgPaint.setStyle(Paint.Style.FILL);
            bgPaint.setColor(authentic ? 0xCC121318 : 0xCC151E2B);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setColor(authentic ? 0xCCE52421 : 0xCCFFD666);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(0xFFE52421);
            textPaint.setColor(0xFFF6F8FC);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        }

        @Override
        public void draw(Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float w = b.width();
            float h = b.height();
            if (w <= 0f || h <= 0f) {
                return;
            }
            float pad = Math.min(w, h) * 0.14f;
            float size = Math.min(w, h) - pad * 2f;
            float left = b.centerX() - size * 0.5f;
            float top = b.centerY() - size * 0.5f;
            box.set(left, top, left + size, top + size);
            float radius = size * 0.28f;

            canvas.drawRoundRect(box, radius, radius, bgPaint);
            ringPaint.setStrokeWidth(Math.max(1.8f, size * 0.055f));
            canvas.drawRoundRect(box, radius, radius, ringPaint);

            // Signature Leica crimson micro-dot at top-right inside badge
            float dotR = Math.max(2.2f, size * 0.085f);
            canvas.drawCircle(box.right - dotR * 2.1f, box.top + dotR * 2.1f, dotR, dotPaint);

            // Crisp LV (Vibrant) / LA (Authentic) typography
            textPaint.setTextSize(size * 0.42f);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float ty = box.centerY() - (fm.ascent + fm.descent) * 0.5f + size * 0.03f;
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
            textPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
