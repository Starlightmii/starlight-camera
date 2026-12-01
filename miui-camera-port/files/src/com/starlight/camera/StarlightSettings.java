package com.starlight.camera;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.lang.reflect.Proxy;
import java.util.Locale;

/**
 * Native MIUI Dark Main Camera Settings injector for Starlight MIUI Camera 6.1 (Compat20).
 *
 * Fixes Compat19 white-dialog mismatch:
 * - Every modal picker, slider, text editor, and Credits popup uses a custom native dark
 *   MIUI / ColorOS 17 Liquid Glass rounded card (#161B26 / #1A1B1F) with crisp dark rounded
 *   EditText fields (#222A3B), readable #F5F8FF text, #93A3BC hints, and theme-matched accents.
 * - Adds UI Theme Switcher (Liquid Glass default / MIUI Default / Leica Dark),
 *   6 Sound Packs (Genshin Live, Pro Mechanical, Sakura, Mecha, Crystal, Stock),
 *   4K60 & High-Res Non-ZSL Crash Guards, True 1080p60/120 HFR, Video 1x FOV,
 *   and dedicated Starlight Credits & Port Info.
 *
 * Credits: Starlight.
 */
final class StarlightSettings {
    private static final int TEXT_PRIMARY = 0xFFF4F8FF;
    private static final int TEXT_SECONDARY = 0xFF96A5BE;

    private interface PrefClickAction {
        void onClick(Object pref);
    }

    private interface ChoiceCallback {
        void onSelect(int index);
    }

    private StarlightSettings() {
    }

    static void inject(Object preferenceFragment, Object screen) {
        if (preferenceFragment == null || screen == null) {
            return;
        }
        try {
            Context prefCtx = null;
            try {
                prefCtx = (Context) screen.getClass().getMethod("getContext").invoke(screen);
            } catch (Throwable ignored) {
            }
            Context dialogCtx = null;
            try {
                dialogCtx = (Context) preferenceFragment.getClass().getMethod("requireActivity").invoke(preferenceFragment);
            } catch (Throwable ignored) {
            }
            if (dialogCtx == null) {
                try {
                    dialogCtx = (Context) preferenceFragment.getClass().getMethod("getContext").invoke(preferenceFragment);
                } catch (Throwable ignored) {
                }
            }
            if (prefCtx == null) {
                prefCtx = dialogCtx;
            }
            if (prefCtx == null) {
                return;
            }
            if (dialogCtx == null) {
                dialogCtx = prefCtx;
            }
            StarlightLogger.init(prefCtx);
            StarlightSounds.init(prefCtx);
            if (invokeFindPreference(screen, "starlight_category_theme") != null) {
                return;
            }

            final Context uiCtx = prefCtx;
            final Context dlgCtx = dialogCtx;
            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> checkCls = Class.forName("androidx.preference.CheckBoxPreference");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            // 1. Theme, Liquid Glass, Stats HUD & Audio
            Object catTheme = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_theme", "Starlight \u00b7 Theme, Glass, HUD & Audio");
            addActionPref(catTheme, uiCtx, prefCls, "sl_ui_theme",
                    "Camera UI Theme", themeSummary(uiCtx), pref -> showThemeDialog(dlgCtx, pref));
            addActionPref(catTheme, uiCtx, prefCls, "sl_sound_pack",
                    "UI & Shutter Sound Pack", soundPackSummary(uiCtx), pref -> showSoundPackDialog(dlgCtx, pref));
            addCheckPref(catTheme, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UI_SOUNDS,
                    "Interactive UI Button Sounds", "Play selected pack chimes on camera taps & dialogs", true);
            addCheckPref(catTheme, uiCtx, checkCls, prefCls, StarlightGlass.KEY_STATS_HUD,
                    "System Stats HUD (Top Bezel)", "Live SoC \u00b0C, Adreno GPU % & MHz, RAM, Mode & FPS above chevron", true);
            addActionPref(catTheme, uiCtx, prefCls, "sl_glass_intensity",
                    "Liquid Glass Intensity", glassSummary(uiCtx), pref -> showGlassIntensityDialog(dlgCtx, pref));
            addCheckPref(catTheme, uiCtx, checkCls, prefCls, StarlightGlass.KEY_COUNTER_GLOW,
                    "Luminous Counter Glow", "Touch-reactive specular refraction halo on glass buttons", true);
            addCheckPref(catTheme, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SPRING_MOTION,
                    "Fluid Spring Motion", "ColorOS 17 damped elastic overshoot animations", true);

            // 2. StarUpscale, GPU & Colour Science
            Object catUp = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_upscale", "Starlight \u00b7 StarUpscale, GPU & Colour Science");
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO,
                    "Auto StarUpscale (Photo)", "Deterministic 2x-4x Adreno GPU / Lanczos3 photo SR", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO_VIDEO,
                    "Auto Video SR", "2-pass GPU MediaCodec video super-resolution", false);
            addActionPref(catUp, uiCtx, prefCls, "sl_scale_picker",
                    "Upscale Factor", scaleSummary(uiCtx), pref -> showScalePickerDialog(dlgCtx, pref));
            addActionPref(catUp, uiCtx, prefCls, "sl_sharpen_slider",
                    "Edge Sharpen Strength", sharpenSummary(uiCtx), pref -> showSharpenDialog(dlgCtx, pref));
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_COLOR_PROFILE,
                    "Starlight Leica Colour Science", "Balanced Leica tone curve, chroma denoise & micro-contrast", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HW_ACCEL,
                    "GPU Hardware Acceleration (EGL)", "Adreno 618 EGL/GLES tiled SR shader with Lanczos3 fallback", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SYS_ACCEL,
                    "System Thread Acceleration", "Boosts upscaling & camera pipeline thread priority", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_LIVE_NOTIF,
                    "Live Upscaling Notification & Ring", "Live Android progress bar + glass ring while processing", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_POTATO,
                    "Potato Thermal Mode", "Caps 16MP / 2x photo & 0.25 sharpen for cooler runs", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_DELETE_ORIG,
                    "Delete Original After Upscale", "Deletes source only after verified MediaStore save", false);

            // 3. sweet / sweetin Video FPS, FOV & High-Res HAL
            Object catVideo = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_video_unlock", "Starlight \u00b7 sweet / sweetin HAL, Video & High-Res");
            addCheckPref(catVideo, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HIRES_GUARD,
                    "High-Res Non-ZSL HAL Fix (64/108MP)", "Bypasses FeatureZSL SIGSEGV on ColorOS 17 sm6150 HAL", true);
            addCheckPref(catVideo, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UNLOCK_4K60,
                    "Unlock 4K 60fps Video", "Enables 4K UHD 60fps with CamX tuning & auto crash guard", true);
            addCheckPref(catVideo, uiCtx, checkCls, prefCls, StarlightGlass.KEY_4K60_GUARD,
                    "4K60 / Video HAL Crash Guard", "Sanitizes incompatible vendor opModes & falls back cleanly", true);
            addActionPref(catVideo, uiCtx, prefCls, "sl_1080p_max_fps",
                    "1080p High-FPS Target", maxFpsSummary(uiCtx), pref -> showMaxFpsDialog(dlgCtx, pref));
            addCheckPref(catVideo, uiCtx, checkCls, prefCls, StarlightGlass.KEY_VIDEO_FOV,
                    "Video 1x Wide FOV Alignment", "Disables forced EIS crop so Video 1x matches Photo wide FOV", true);
            addActionPref(catVideo, uiCtx, prefCls, "sl_device_profile",
                    "Sensor Profile (sweet / sweetin)", deviceSummary(uiCtx), pref -> showDeviceDialog(dlgCtx, pref));

            // 4. Assist Cam -> Live Stream & Remote API
            Object catLive = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_live", "Starlight \u00b7 Live Stream & Assist Cam API");
            addActionPref(catLive, uiCtx, prefCls, "sl_live_transport",
                    "Stream Transport", transportSummary(uiCtx), pref -> showTransportDialog(dlgCtx, pref));
            addActionPref(catLive, uiCtx, prefCls, "sl_live_lan_cfg",
                    "Local LAN Server & Login", lanSummary(uiCtx), pref -> showLanConfigDialog(dlgCtx, pref));
            addActionPref(catLive, uiCtx, prefCls, "sl_live_online_cfg",
                    "Online Server (RTMP / HTTP Push)", onlineSummary(uiCtx), pref -> showOnlineConfigDialog(dlgCtx, pref));
            addActionPref(catLive, uiCtx, prefCls, "sl_live_quality",
                    "Stream Quality & Frame Rate", qualitySummary(uiCtx), pref -> showQualityDialog(dlgCtx, pref));
            addCheckPref(catLive, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTH,
                    "Require Login (Basic Auth)", "Protect LAN stream with username & password", false);
            addCheckPref(catLive, uiCtx, checkCls, prefCls, StarlightGlass.KEY_REMOTE_API,
                    "Assist Cam Remote Control API", "Capture, record, zoom 0.6x-30x, flip, flash, EV & SR", true);

            // 5. Diagnostics & Starlight Credits
            Object catDev = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_device", "Starlight \u00b7 Diagnostics & Credits");
            addActionPref(catDev, uiCtx, prefCls, "sl_open_diagnostics",
                    "MiuiCameraDebug Live Logs", "View HAL, Video FPS, Mode & Crash telemetry", pref -> openDiagnostics(dlgCtx));
            addActionPref(catDev, uiCtx, prefCls, "sl_credits",
                    "Credits: Starlight (Compat20 · ColorOS 17)",
                    "MIUI Camera 6.1.000360.0 · vc 1502307086 · sweet / sweetin · Tap for details",
                    pref -> showCreditsDialog(dlgCtx));

            StarlightLogger.i("SETTINGS", "Injected Starlight Compat20 native dark settings");
        } catch (Throwable t) {
            StarlightLogger.e("SETTINGS", "inject failed", t);
        }
    }

    // -------------------------------------------------------------------------
    // Native Dark MIUI / Liquid Glass Dialog Builders (Zero White-on-White!)
    // -------------------------------------------------------------------------

    private static AlertDialog showDarkCardDialog(Context ctx, String title, String subtitle,
                                                  View content, String positiveText, Runnable onPositive,
                                                  String negativeText) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = StarlightGlass.dp(ctx, 20);
        int padV = StarlightGlass.dp(ctx, 18);
        root.setPadding(padH, padV, padH, padV);
        root.setBackground(StarlightTheme.makeDialogBg(ctx));

        TextView titleView = new TextView(ctx);
        titleView.setText(title);
        titleView.setTextColor(TEXT_PRIMARY);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        titleView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        root.addView(titleView);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subView = new TextView(ctx);
            subView.setText(subtitle);
            subView.setTextColor(TEXT_SECONDARY);
            subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = StarlightGlass.dp(ctx, 4);
            root.addView(subView, slp);
        }

        if (content != null) {
            ScrollView scroll = new ScrollView(ctx);
            scroll.addView(content);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.topMargin = StarlightGlass.dp(ctx, 14);
            root.addView(scroll, clp);
        }

        LinearLayout btnBar = new LinearLayout(ctx);
        btnBar.setOrientation(LinearLayout.HORIZONTAL);
        btnBar.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = StarlightGlass.dp(ctx, 16);
        root.addView(btnBar, blp);

        final AlertDialog dialog = new AlertDialog.Builder(ctx, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setView(root)
                .create();

        if (negativeText != null) {
            TextView negBtn = makeDialogActionBtn(ctx, negativeText, false);
            negBtn.setOnClickListener(v -> {
                StarlightSounds.playUiClick(ctx);
                dialog.dismiss();
            });
            btnBar.addView(negBtn);
        }

        if (positiveText != null) {
            TextView posBtn = makeDialogActionBtn(ctx, positiveText, true);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            plp.leftMargin = StarlightGlass.dp(ctx, 10);
            posBtn.setOnClickListener(v -> {
                StarlightSounds.playUiClick(ctx);
                if (onPositive != null) {
                    onPositive.run();
                }
                dialog.dismiss();
            });
            btnBar.addView(posBtn, plp);
        }

        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        return dialog;
    }

    private static TextView makeDialogActionBtn(Context ctx, String text, boolean primary) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(
                StarlightGlass.dp(ctx, 16),
                StarlightGlass.dp(ctx, 10),
                StarlightGlass.dp(ctx, 16),
                StarlightGlass.dp(ctx, 10));
        if (primary) {
            int accent = StarlightTheme.accentColor(ctx);
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(StarlightGlass.dp(ctx, 14));
            gd.setColor(accent);
            tv.setBackground(gd);
            tv.setTextColor(accent == 0xFF7CE0FF ? 0xFF06131E : 0xFFFFFFFF);
        } else {
            GradientDrawable gd = new GradientDrawable();
            gd.setCornerRadius(StarlightGlass.dp(ctx, 14));
            gd.setColor(0x22FFFFFF);
            tv.setBackground(gd);
            tv.setTextColor(TEXT_PRIMARY);
        }
        return tv;
    }

    private static void showDarkChoiceDialog(Context ctx, String title, String subtitle,
                                             String[] items, int selectedIdx, ChoiceCallback callback) {
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] holder = new AlertDialog[1];
        int accent = StarlightTheme.accentColor(ctx);

        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean checked = (i == selectedIdx);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(
                    StarlightGlass.dp(ctx, 14),
                    StarlightGlass.dp(ctx, 12),
                    StarlightGlass.dp(ctx, 14),
                    StarlightGlass.dp(ctx, 12));

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setCornerRadius(StarlightGlass.dp(ctx, 14));
            rowBg.setColor(checked ? 0x267CE0FF : 0x12FFFFFF);
            rowBg.setStroke(Math.max(1, StarlightGlass.dp(ctx, 1)), checked ? accent : 0x1AFFFFFF);
            row.setBackground(rowBg);

            TextView label = new TextView(ctx);
            label.setText(items[i]);
            label.setTextColor(checked ? 0xFFFFFFFF : TEXT_PRIMARY);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            label.setTypeface(Typeface.create("sans-serif-medium", checked ? Typeface.BOLD : Typeface.NORMAL));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            row.addView(label, llp);

            TextView checkMark = new TextView(ctx);
            checkMark.setText(checked ? "\u2713" : "");
            checkMark.setTextColor(accent);
            checkMark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.0f);
            checkMark.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(checkMark);

            row.setOnClickListener(v -> {
                if (callback != null) {
                    callback.onSelect(idx);
                }
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rlp.topMargin = StarlightGlass.dp(ctx, 8);
            }
            list.addView(row, rlp);
        }

        holder[0] = showDarkCardDialog(ctx, title, subtitle, list, null, null, "Cancel");
    }

    private static EditText makeDarkInput(Context ctx, String hint, String value, int inputType) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setText(value);
        et.setInputType(inputType);
        et.setTextColor(TEXT_PRIMARY);
        et.setHintTextColor(0xFF7F90AA);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        et.setBackground(StarlightTheme.makeInputBg(ctx));
        et.setPadding(
                StarlightGlass.dp(ctx, 14),
                StarlightGlass.dp(ctx, 12),
                StarlightGlass.dp(ctx, 14),
                StarlightGlass.dp(ctx, 12));
        return et;
    }

    private static TextView makeFieldLabel(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return tv;
    }

    // -------------------------------------------------------------------------
    // Preference Injection Helpers
    // -------------------------------------------------------------------------

    private static Object createCategory(Object screen, Class<?> catCls, Class<?> prefCls,
                                         Context ctx, String key, String title) throws Exception {
        Object category = catCls.getConstructor(Context.class).newInstance(ctx);
        setPrefMeta(category, key, title, null);
        try {
            category.getClass().getMethod("setOrderingAsAdded", boolean.class).invoke(category, true);
        } catch (Throwable ignored) {
        }
        screen.getClass().getMethod("addPreference", prefCls).invoke(screen, category);
        return category;
    }

    private static Object invokeFindPreference(Object screen, String key) {
        try {
            return screen.getClass().getMethod("findPreference", CharSequence.class).invoke(screen, key);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void setPrefMeta(Object pref, String key, String title, String summary) throws Exception {
        pref.getClass().getMethod("setKey", String.class).invoke(pref, key);
        pref.getClass().getMethod("setTitle", CharSequence.class).invoke(pref, title);
        try {
            pref.getClass().getMethod("setPersistent", boolean.class).invoke(pref, false);
        } catch (Throwable ignored) {
        }
        if (summary != null) {
            pref.getClass().getMethod("setSummary", CharSequence.class).invoke(pref, summary);
        }
    }

    private static void updatePrefSummary(Object pref, String summary) {
        try {
            pref.getClass().getMethod("setSummary", CharSequence.class).invoke(pref, summary);
        } catch (Throwable ignored) {
        }
    }

    private static void addCheckPref(Object category, final Context ctx, Class<?> checkCls,
                                     Class<?> prefCls, final String key, String title,
                                     String summary, boolean defVal) {
        try {
            Object cb = checkCls.getConstructor(Context.class).newInstance(ctx);
            setPrefMeta(cb, "sl_" + key, title, summary);
            cb.getClass().getMethod("setChecked", boolean.class)
                    .invoke(cb, StarlightGlass.prefs(ctx).getBoolean(key, defVal));
            Class<?> listenerCls = Class.forName("androidx.preference.Preference$OnPreferenceChangeListener");
            Object proxy = Proxy.newProxyInstance(
                    listenerCls.getClassLoader(),
                    new Class<?>[]{listenerCls},
                    (p, method, args) -> {
                        if ("onPreferenceChange".equals(method.getName()) && args != null && args.length >= 2) {
                            boolean checked = Boolean.TRUE.equals(args[1]);
                            StarlightGlass.prefs(ctx).edit().putBoolean(key, checked).apply();
                            StarlightLogger.i("SETTINGS", key + "=" + checked);
                            StarlightSounds.playUiClick(ctx);
                            StarlightGlass.applyGlassIntensity(ctx);
                            StarlightGlass.refreshToolbarVisuals();
                            StarlightGlass.refreshLiveHud();
                            StarlightStatsHud.refresh(ctx);
                            return true;
                        }
                        return true;
                    });
            cb.getClass().getMethod("setOnPreferenceChangeListener", listenerCls).invoke(cb, proxy);
            category.getClass().getMethod("addPreference", prefCls).invoke(category, cb);
        } catch (Throwable t) {
            StarlightLogger.w("SETTINGS", "addCheckPref " + key + ": " + t.getMessage());
        }
    }

    private static void addActionPref(Object category, Context ctx, Class<?> prefCls,
                                      String key, String title, String summary,
                                      final PrefClickAction action) {
        try {
            final Object pref = prefCls.getConstructor(Context.class).newInstance(ctx);
            setPrefMeta(pref, key, title, summary);
            Class<?> clickCls = Class.forName("androidx.preference.Preference$OnPreferenceClickListener");
            Object proxy = Proxy.newProxyInstance(
                    clickCls.getClassLoader(),
                    new Class<?>[]{clickCls},
                    (p, method, args) -> {
                        if ("onPreferenceClick".equals(method.getName())) {
                            StarlightSounds.playUiClick(ctx);
                            action.onClick(pref);
                            return true;
                        }
                        return false;
                    });
            pref.getClass().getMethod("setOnPreferenceClickListener", clickCls).invoke(pref, proxy);
            category.getClass().getMethod("addPreference", prefCls).invoke(category, pref);
        } catch (Throwable t) {
            StarlightLogger.w("SETTINGS", "addActionPref " + key + ": " + t.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // Summary Formatters
    // -------------------------------------------------------------------------

    private static String themeSummary(Context ctx) {
        return StarlightTheme.themeLabel(StarlightTheme.activeTheme(ctx));
    }

    private static String soundPackSummary(Context ctx) {
        return StarlightSounds.packLabel(StarlightSounds.activePack(ctx));
    }

    private static String scaleSummary(Context ctx) {
        int scale = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2)));
        return scale + "x Deterministic Super-Resolution";
    }

    private static String sharpenSummary(Context ctx) {
        float s = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        return String.format(Locale.US, "%.2f (calibrated natural edge detail)", s);
    }

    private static String glassSummary(Context ctx) {
        int pct = Math.round(StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_GLASS, 0.85f) * 100f);
        return pct + "% ColorOS 17 Liquid Soft Glass";
    }

    private static String maxFpsSummary(Context ctx) {
        int fps = StarlightGlass.getTarget1080pMaxFps(ctx);
        if (fps >= 156) return "156+ FPS (HAL Push · true 60/120fps AE + MediaRecorder)";
        if (fps >= 120) return "120 FPS (Spectra 350 1080p120 HFR)";
        return "60 FPS (Stable 1080p60)";
    }

    private static String deviceSummary(Context ctx) {
        String p = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
        if ("sweet".equalsIgnoreCase(p)) return "sweet (108 MP HM2 · Global / Pro Max)";
        if ("sweetin".equalsIgnoreCase(p)) return "sweetin (64/108 MP · India)";
        return "Auto detect (sweet / sweetin · sm6150)";
    }

    private static String transportSummary(Context ctx) {
        String t = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        if ("online".equalsIgnoreCase(t)) return "Online Server Push (RTMP / HTTP)";
        if ("dual".equalsIgnoreCase(t)) return "Dual (Local LAN + Online Relay)";
        return "Local LAN Only (" + StarlightLiveService.getUrl(ctx) + ")";
    }

    private static String lanSummary(Context ctx) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        boolean auth = p.getBoolean(StarlightGlass.KEY_AUTH, false);
        String user = p.getString(StarlightGlass.KEY_USER, "starlight");
        return StarlightLiveService.getUrl(ctx) + " \u00b7 " + (auth ? "Login: " + user : "Open LAN");
    }

    private static String onlineSummary(Context ctx) {
        String url = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_ONLINE_URL, "");
        return (url == null || url.trim().isEmpty()) ? "Not configured (tap to set RTMP/HTTP URL)" : url.trim();
    }

    private static String qualitySummary(Context ctx) {
        String q = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_QUALITY, "720p15");
        if ("1080p24".equals(q)) return "1080p \u00b7 24 FPS (High Clarity)";
        if ("720p24".equals(q)) return "720p \u00b7 24 FPS (Smooth LAN)";
        if ("540p15".equals(q)) return "540p \u00b7 15 FPS (Low Bandwidth)";
        return "720p \u00b7 15 FPS";
    }

    // -------------------------------------------------------------------------
    // Native Dark Interactive Dialogs
    // -------------------------------------------------------------------------

    private static void showThemeDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "ColorOS 17 Liquid Glass (Default)",
                "MIUI Default (Native Dark)",
                "Leica Dark (Carbon & Gold)"
        };
        final String[] keys = {
                StarlightTheme.THEME_LIQUID_GLASS,
                StarlightTheme.THEME_MIUI_DEFAULT,
                StarlightTheme.THEME_LEICA_DARK
        };
        String current = StarlightTheme.activeTheme(ctx);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(current)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Camera UI Theme",
                "Skins viewfinder pills, zoom bar, submenu tray, HUD & dialogs",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_UI_THEME, keys[idx]).apply();
                    StarlightLogger.i("THEME", "Selected theme=" + keys[idx]);
                    StarlightSounds.playUiClick(ctx);
                    StarlightGlass.applyGlassIntensity(ctx);
                    StarlightGlass.refreshToolbarVisuals();
                    StarlightStatsHud.refreshTheme(ctx);
                    updatePrefSummary(pref, themeSummary(ctx));
                    StarlightGlass.toast(ctx, "Theme: " + labels[idx]);
                });
    }

    private static void showSoundPackDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Genshin Live (Kamera & Dialog)",
                "Pro Mechanical (Leica / DSLR)",
                "Sakura Chime (Anime Bell)",
                "Cyber Mecha (Anime HUD)",
                "Crystal (Glass Harp)",
                "Stock MIUI Camera"
        };
        final String[] keys = {
                StarlightSounds.PACK_GENSHIN,
                StarlightSounds.PACK_MECHANICAL,
                StarlightSounds.PACK_SAKURA,
                StarlightSounds.PACK_MECHA,
                StarlightSounds.PACK_CRYSTAL,
                StarlightSounds.PACK_STOCK
        };
        String cur = StarlightSounds.activePack(ctx);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equalsIgnoreCase(cur)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "UI & Shutter Sound Pack",
                "Tap any pack to apply & preview immediately",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_SOUND_PACK, keys[idx]).apply();
                    StarlightSounds.previewPack(ctx, keys[idx]);
                    updatePrefSummary(pref, soundPackSummary(ctx));
                    StarlightGlass.toast(ctx, "Sound Pack: " + labels[idx]);
                });
    }

    private static void showScalePickerDialog(final Context ctx, final Object pref) {
        final String[] items = {
                "2x (Fast & Clean · Recommended)",
                "3x (High Detail · Balanced)",
                "4x (Ultra Resolution · Heavy)"
        };
        int cur = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2)));
        showDarkChoiceDialog(ctx, "StarUpscale Factor",
                "Select deterministic GPU/Lanczos3 scale multiplier",
                items, cur - 2, idx -> {
                    int val = idx + 2;
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_SCALE, val).apply();
                    updatePrefSummary(pref, scaleSummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showSharpenDialog(final Context ctx, final Object pref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        final TextView valueLabel = new TextView(ctx);
        float cur = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        valueLabel.setText(String.format(Locale.US, "Strength: %.2f (0.45 recommended)", cur));
        valueLabel.setTextColor(TEXT_PRIMARY);
        valueLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        box.addView(valueLabel);

        final SeekBar bar = new SeekBar(ctx);
        bar.setMax(90);
        bar.setProgress(Math.max(0, Math.min(90, Math.round((cur - 0.10f) * 100f))));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                valueLabel.setText(String.format(Locale.US, "Strength: %.2f", 0.10f + p / 100f));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = StarlightGlass.dp(ctx, 12);
        box.addView(bar, slp);

        showDarkCardDialog(ctx, "Edge Sharpen Strength",
                "Calibrated micro-contrast without white halo artifacts",
                box, "Save", () -> {
                    float v = 0.10f + bar.getProgress() / 100f;
                    StarlightGlass.prefs(ctx).edit().putFloat(StarlightGlass.KEY_SHARPEN, v).apply();
                    updatePrefSummary(pref, sharpenSummary(ctx));
                }, "Cancel");
    }

    private static void showGlassIntensityDialog(final Context ctx, final Object pref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        final TextView valueLabel = new TextView(ctx);
        float cur = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_GLASS, 0.85f);
        valueLabel.setText("Intensity: " + Math.round(cur * 100f) + "%");
        valueLabel.setTextColor(TEXT_PRIMARY);
        valueLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        box.addView(valueLabel);

        final SeekBar bar = new SeekBar(ctx);
        bar.setMax(85);
        bar.setProgress(Math.max(0, Math.min(85, Math.round((cur - 0.35f) * 100f))));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                valueLabel.setText("Intensity: " + (35 + p) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = StarlightGlass.dp(ctx, 12);
        box.addView(bar, slp);

        showDarkCardDialog(ctx, "Liquid Glass Intensity",
                "Adjusts ColorOS 17 frosted translucency & specular rim",
                box, "Apply", () -> {
                    float v = (35 + bar.getProgress()) / 100f;
                    StarlightGlass.prefs(ctx).edit().putFloat(StarlightGlass.KEY_GLASS, v).apply();
                    StarlightGlass.applyGlassIntensity(ctx);
                    updatePrefSummary(pref, glassSummary(ctx));
                }, "Cancel");
    }

    private static void showMaxFpsDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "60 FPS (Stable 1080p60)",
                "120 FPS (Spectra 350 1080p120 HFR)",
                "156+ FPS (Extreme HAL Push · 120fps+ unlock)"
        };
        final int[] values = {60, 120, 156};
        int cur = StarlightGlass.getTarget1080pMaxFps(ctx);
        int checked = cur >= 156 ? 2 : (cur >= 120 ? 1 : 0);
        showDarkChoiceDialog(ctx, "1080p High-FPS Target",
                "Overrides Camera2 AE FPS range & MediaRecorder frame rate",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_MAX_1080P_FPS, values[idx]).apply();
                    StarlightLogger.i("VIDEO", "Max 1080p FPS target set to " + values[idx]);
                    StarlightStatsHud.refresh(ctx);
                    updatePrefSummary(pref, maxFpsSummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showDeviceDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Auto detect (sweet / sweetin · sm6150)",
                "sweet (108 MP HM2 · Global / Pro Max)",
                "sweetin (64/108 MP · India)"
        };
        final String[] vals = {"auto", "sweet", "sweetin"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
        int checked = "sweet".equalsIgnoreCase(cur) ? 1 : ("sweetin".equalsIgnoreCase(cur) ? 2 : 0);
        showDarkChoiceDialog(ctx, "Hardware Sensor Profile",
                "Snapdragon 732G (SM7150) multi-lens tuning",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_DEVICE_PROFILE, vals[idx]).apply();
                    updatePrefSummary(pref, deviceSummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showTransportDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Local LAN Only (Browser MJPEG + Control API)",
                "Online Server Push (RTMP / HTTP Relay)",
                "Dual (Local LAN + Online Relay)"
        };
        final String[] vals = {"lan", "online", "dual"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        int checked = "online".equalsIgnoreCase(cur) ? 1 : ("dual".equalsIgnoreCase(cur) ? 2 : 0);
        showDarkChoiceDialog(ctx, "Live Stream Transport",
                "Select how Assist Cam / Live Stream broadcasts",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_STREAM_TRANSPORT, vals[idx]).apply();
                    updatePrefSummary(pref, transportSummary(ctx));
                    StarlightGlass.refreshLiveHud();
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showLanConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences sp = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(makeFieldLabel(ctx, "LAN Server Port"));
        final EditText portEt = makeDarkInput(ctx, "8080",
                String.valueOf(sp.getInt(StarlightGlass.KEY_PORT, 8080)), InputType.TYPE_CLASS_NUMBER);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.topMargin = StarlightGlass.dp(ctx, 4);
        flp.bottomMargin = StarlightGlass.dp(ctx, 10);
        box.addView(portEt, flp);

        box.addView(makeFieldLabel(ctx, "Username (for Basic Auth)"));
        final EditText userEt = makeDarkInput(ctx, "starlight",
                sp.getString(StarlightGlass.KEY_USER, "starlight"), InputType.TYPE_CLASS_TEXT);
        box.addView(userEt, flp);

        box.addView(makeFieldLabel(ctx, "Password (leave blank for open LAN)"));
        final EditText passEt = makeDarkInput(ctx, "Optional password",
                sp.getString(StarlightGlass.KEY_PASS, ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(passEt, flp);

        showDarkCardDialog(ctx, "Local LAN Server & Security",
                "URL: " + StarlightLiveService.getUrl(ctx),
                box, "Save", () -> {
                    int port = 8080;
                    try {
                        port = Math.max(1024, Math.min(65535, Integer.parseInt(portEt.getText().toString().trim())));
                    } catch (Throwable ignored) {
                    }
                    String user = userEt.getText().toString().trim();
                    if (user.isEmpty()) user = "starlight";
                    String pass = passEt.getText().toString();
                    sp.edit()
                            .putInt(StarlightGlass.KEY_PORT, port)
                            .putString(StarlightGlass.KEY_USER, user)
                            .putString(StarlightGlass.KEY_PASS, pass)
                            .putBoolean(StarlightGlass.KEY_AUTH, !pass.isEmpty())
                            .apply();
                    updatePrefSummary(pref, lanSummary(ctx));
                    StarlightGlass.refreshLiveHud();
                    StarlightGlass.toast(ctx, "LAN server saved (port " + port + ")");
                }, "Cancel");
    }

    private static void showOnlineConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences sp = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.topMargin = StarlightGlass.dp(ctx, 4);
        flp.bottomMargin = StarlightGlass.dp(ctx, 10);

        box.addView(makeFieldLabel(ctx, "RTMP / HTTP Push Endpoint"));
        final EditText urlEt = makeDarkInput(ctx, "https://your-relay.example/ingest",
                sp.getString(StarlightGlass.KEY_ONLINE_URL, ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(urlEt, flp);

        box.addView(makeFieldLabel(ctx, "Stream Key / Bearer Token"));
        final EditText keyEt = makeDarkInput(ctx, "Optional stream key",
                sp.getString(StarlightGlass.KEY_ONLINE_KEY, ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(keyEt, flp);

        showDarkCardDialog(ctx, "Online Stream Server",
                "For remote viewing outside your Wi-Fi network",
                box, "Save", () -> {
                    sp.edit()
                            .putString(StarlightGlass.KEY_ONLINE_URL, urlEt.getText().toString().trim())
                            .putString(StarlightGlass.KEY_ONLINE_KEY, keyEt.getText().toString().trim())
                            .apply();
                    updatePrefSummary(pref, onlineSummary(ctx));
                    StarlightGlass.toast(ctx, "Online endpoint saved");
                }, "Cancel");
    }

    private static void showQualityDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "540p \u00b7 15 FPS (Low Bandwidth)",
                "720p \u00b7 15 FPS (Balanced)",
                "720p \u00b7 24 FPS (Smooth LAN)",
                "1080p \u00b7 24 FPS (High Clarity)"
        };
        final String[] vals = {"540p15", "720p15", "720p24", "1080p24"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_QUALITY, "720p15");
        int checked = 1;
        for (int i = 0; i < vals.length; i++) {
            if (vals[i].equals(cur)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Live Stream Quality",
                "Higher resolution uses more Wi-Fi bandwidth",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_STREAM_QUALITY, vals[idx]).apply();
                    updatePrefSummary(pref, qualitySummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showCreditsDialog(final Context ctx) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView body = new TextView(ctx);
        body.setText(
                "Port & Engineering: Starlight\n"
                + "Build: MIUI Camera 6.1.000360.0 · Compat20 (vc 1502307086)\n"
                + "Target: Redmi Note 10 Pro / Pro Max (sweet / sweetin · SM7150)\n"
                + "ROM: ColorOS 17 (Android 17 / SDK 37)\n\n"
                + "Highlights:\n"
                + "\u2022 ColorOS 17 Liquid Glass, MIUI Default & Leica Dark themes\n"
                + "\u2022 Genshin Live & Pro Mechanical synthesized audio engine\n"
                + "\u2022 Non-ZSL High-Res (64/108MP) & 4K60 HAL Crash Guard\n"
                + "\u2022 True 1080p60/120 HFR + Video 1x Wide FOV Alignment\n"
                + "\u2022 Adreno 618 GPU StarUpscale & Live Submenu Video SR\n"
                + "\u2022 Live Stream URL: " + StarlightLiveService.getUrl(ctx));
        body.setTextColor(TEXT_PRIMARY);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        body.setLineSpacing(StarlightGlass.dp(ctx, 3), 1.0f);
        box.addView(body);

        showDarkCardDialog(ctx, "Starlight MIUI Camera 6.1",
                "Credits: Starlight",
                box, "Copy Live URL", () -> {
                    StarlightGlass.copyToClipboard(ctx, StarlightLiveService.getUrl(ctx));
                    StarlightGlass.toast(ctx, "Copied Live URL \u00b7 Credits: Starlight");
                }, "Close");
    }

    private static void openDiagnostics(Context ctx) {
        try {
            Class<?> diag = Class.forName("com.starlight.camera.debug.CameraDiagnostics");
            diag.getMethod("showDialog", Context.class).invoke(null, ctx);
        } catch (Throwable t) {
            StarlightGlass.toast(ctx, "Diagnostics log: Android/data/com.android.camera/files/logs/starlight-camera.log");
        }
    }
}
