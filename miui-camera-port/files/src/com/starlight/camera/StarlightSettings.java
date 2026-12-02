package com.starlight.camera;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.lang.reflect.Proxy;
import java.util.Locale;

/**
 * 100% Opaque Native Dark Settings Injector for Starlight MIUI Camera 6.1 (Compat22).
 *
 * Compat22 Upgrades:
 * - Deduplicates Diagnostics in Settings -> General (wires existing pref_starlight_debug_logs in-place
 *   instead of creating a duplicate debug logs row).
 * - Injects a dedicated Pro Video & 1080p 120fps section directly into Settings -> Video
 *   (CameraCamcorderPreferenceFragment): Unlock 4K60, 1080p High-FPS Target, Auto 120fps High-Speed
 *   Session, Video 1x Wide FOV Alignment, Auto Video SR, Bitrate Boost Tier, and HAL Crash Guard.
 * - Adds Filters (GPU 3D-LUT Engine & native crash-latch reset) and Beauty Unlock controls.
 * - Exposes showLiveStudioQuickSettings(ctx) for direct stream configuration inside Live Stream Studio.
 *
 * Credits: Starlight.
 */
final class StarlightSettings {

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
            Context[] ctxs = resolveContexts(preferenceFragment, screen);
            Context uiCtx = ctxs[0];
            Context dlgCtx = ctxs[1];
            if (uiCtx == null) {
                return;
            }
            StarlightLogger.init(uiCtx);
            StarlightFilterEngine.init(uiCtx);
            StarlightSounds.init(uiCtx);
            StarlightObjectTagger.init(uiCtx);
            if (invokeFindPreference(screen, "starlight_category_theme") != null) {
                return;
            }

            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> checkCls = Class.forName("androidx.preference.CheckBoxPreference");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            // 1. Pro Theme, Typography, HUD & Audio
            Object catTheme = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_theme", "Starlight \u00b7 Full Camera Skin, Fonts, HUD & Audio");
            addActionPref(catTheme, uiCtx, prefCls, "sl_ui_theme",
                    "Camera UI Theme (Full Live Skin)", themeSummary(uiCtx), pref -> showThemeDialog(dlgCtx, pref));
            addActionPref(catTheme, uiCtx, prefCls, "sl_ui_font",
                    "Interface Typography", fontSummary(uiCtx), pref -> showFontDialog(dlgCtx, pref));
            addActionPref(catTheme, uiCtx, prefCls, "sl_sound_pack",
                    "UI & Shutter Sound Pack (10 Distinct Packs)", soundPackSummary(uiCtx),
                    pref -> showSoundPackDialog(dlgCtx, pref));
            addCheckPref(catTheme, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UI_SOUNDS,
                    "Interactive UI Button Sounds", "Play selected SFX pack on camera taps & dialogs", true);
            addCheckPref(catTheme, uiCtx, checkCls, prefCls, StarlightGlass.KEY_STATS_HUD,
                    "System Stats HUD (Top Bezel)", "Live SoC \u00b0C, Adreno GPU % & MHz, RAM & Battery %", true);

            // 2. Filters, Beauty, AI Auto-Naming & StarUpscale
            Object catUp = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_upscale", "Starlight \u00b7 Filters, Beauty, AI Naming & StarUpscale");
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightFilterEngine.KEY_BEAUTY_UNLOCK,
                    "Unlock Native Beauty Pipeline", "Enables Portrait & Photo Beauty sliders on sweet / sweetin", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightFilterEngine.KEY_FORCE_GPU_LUT,
                    "Force Starlight GPU 3D-LUT Engine", filterEngineSummary(uiCtx), false);
            if (StarlightFilterEngine.isCrashLatched(uiCtx)) {
                addActionPref(catUp, uiCtx, prefCls, "sl_reset_filter_latch",
                        "Reset Native Filter SDK Latch",
                        "Auto-fallback engaged after native SIGSEGV; tap to retry native libMiFilterSDK",
                        pref -> {
                            StarlightFilterEngine.resetNativeCrashLatch(dlgCtx);
                            updatePrefSummary(pref, "Latch cleared — native ARGB_8888 LUT sanitizer armed");
                            StarlightGlass.toast(dlgCtx, "Native Filter SDK latch reset");
                        });
            }
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SMART_NAMING,
                    "Smart AI Object Auto-Naming", "Offline appends _Person, _Dog, _Food, _Sky etc. to photos & videos", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO,
                    "Auto StarUpscale (Photo)", "Single-pass 2x-4x Adreno GPU / Lanczos3 SR (also in submenu)", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO_VIDEO,
                    "Auto Video SR", "2-pass GPU MediaCodec video super-resolution (also in submenu)", false);
            addActionPref(catUp, uiCtx, prefCls, "sl_scale_picker",
                    "Upscale Factor", scaleSummary(uiCtx), pref -> showScalePickerDialog(dlgCtx, pref));
            addActionPref(catUp, uiCtx, prefCls, "sl_sharpen_slider",
                    "Edge Sharpen Strength", sharpenSummary(uiCtx), pref -> showSharpenDialog(dlgCtx, pref));
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_COLOR_PROFILE,
                    "Starlight Leica Luma Clarity", "Luminance-only edge clarity & shadow noise gate", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HW_ACCEL,
                    "GPU Hardware Acceleration (EGL)", "Adreno 618 EGL/GLES tiled SR shader with Lanczos3 fallback", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SYS_ACCEL,
                    "System Thread Acceleration", "Boosts upscaling & camera pipeline thread priority", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_LIVE_NOTIF,
                    "Live Upscaling Notification & Ring", "Live Android progress bar + opaque ring while processing", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_POTATO,
                    "Potato Thermal Mode", "Caps 16MP / 2x photo & 0.25 sharpen for cooler runs", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_DELETE_ORIG,
                    "Delete Original After Upscale", "Deletes source only after verified MediaStore save", false);

            // 3. sweet / sweetin HAL & Sensor Profile
            Object catHal = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_video_unlock", "Starlight \u00b7 sweet / sweetin HAL & High-Res");
            addCheckPref(catHal, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HIRES_GUARD,
                    "High-Res Non-ZSL HAL Fix (64/108MP)", "Bypasses FeatureZSL SIGSEGV on ColorOS 17 sm6150 HAL", true);
            addActionPref(catHal, uiCtx, prefCls, "sl_device_profile",
                    "Sensor Profile (sweet / sweetin)", deviceSummary(uiCtx), pref -> showDeviceDialog(dlgCtx, pref));

            // 4. Live Stream Studio & Remote API
            Object catLive = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_live", "Starlight \u00b7 Live Stream Studio & Remote API");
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

            // 5. Diagnostics (DEDUPLICATED!) & Starlight Credits
            Object catDev = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_device", "Starlight \u00b7 Diagnostics & Credits");

            Object existingDebugPref = invokeFindPreference(screen, "pref_starlight_debug_logs");
            if (existingDebugPref != null) {
                wireActionPref(existingDebugPref, uiCtx,
                        "MiuiCameraDebug Live Logs",
                        "View HAL, Filters, Beauty, 120fps HFR, AI Tagger & Crash logs",
                        pref -> openDiagnostics(dlgCtx));
            } else {
                addActionPref(catDev, uiCtx, prefCls, "sl_open_diagnostics",
                        "MiuiCameraDebug Live Logs",
                        "View HAL, Filters, Beauty, 120fps HFR, AI Tagger & Crash logs",
                        pref -> openDiagnostics(dlgCtx));
            }
            addActionPref(catDev, uiCtx, prefCls, "sl_credits",
                    "Credits: Starlight (Compat22 \u00b7 ColorOS 17)",
                    "MIUI Camera 6.1.000360.0 \u00b7 vc 1502307088 \u00b7 sweet / sweetin \u00b7 Tap for details",
                    pref -> showCreditsDialog(dlgCtx));

            StarlightLogger.i("SETTINGS", "Injected Starlight Compat22 General settings (debug logs deduplicated="
                    + (existingDebugPref != null) + ")");
        } catch (Throwable t) {
            StarlightLogger.e("SETTINGS", "inject General failed", t);
        }
    }

    /**
     * Injects Starlight Pro Video, 4K60, 1080p 120fps High-Speed & Bitrate options directly into
     * Settings -> Video (CameraCamcorderPreferenceFragment).
     */
    static void injectVideoSettings(Object preferenceFragment, Object screen) {
        if (preferenceFragment == null || screen == null) {
            return;
        }
        try {
            Context[] ctxs = resolveContexts(preferenceFragment, screen);
            Context uiCtx = ctxs[0];
            Context dlgCtx = ctxs[1];
            if (uiCtx == null) {
                return;
            }
            if (invokeFindPreference(screen, "starlight_video_tab_category") != null) {
                return;
            }
            StarlightLogger.init(uiCtx);
            StarlightSounds.init(uiCtx);

            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> checkCls = Class.forName("androidx.preference.CheckBoxPreference");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            Object catVid = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_video_tab_category", "Starlight \u00b7 Pro Video, 4K60 & 1080p 120fps");
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UNLOCK_4K60,
                    "Unlock 4K 60fps Video",
                    "Enables 4K UHD 60fps recording with CamX tuning & HAL crash guard", true);
            addActionPref(catVid, uiCtx, prefCls, "sl_vid_1080p_max_fps",
                    "1080p High-FPS Target", maxFpsSummary(uiCtx),
                    pref -> showMaxFpsDialog(dlgCtx, pref));
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_VIDEO_120_HIGHSPEED,
                    "Auto 120fps High-Speed Session",
                    "Automatically opens Camera2 High-Speed Session (main lens, EIS off) for true 1080p 120fps", true);
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_VIDEO_FOV,
                    "Video 1x Wide FOV Alignment",
                    "Disables forced EIS crop so Video 1x matches Photo wide field-of-view", true);
            addActionPref(catVid, uiCtx, prefCls, "sl_vid_bitrate_tier",
                    "Video Bitrate Boost Tier", bitrateTierSummary(uiCtx),
                    pref -> showBitrateTierDialog(dlgCtx, pref));
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO_VIDEO,
                    "Auto Video SR (Adreno GPU)",
                    "2-pass GPU MediaCodec video super-resolution after recording", false);
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_4K60_GUARD,
                    "4K60 / Slow-Mo HAL Crash Guard",
                    "Sanitizes incompatible vendor opModes & isolates Movie mode at 24fps", true);

            StarlightLogger.i("SETTINGS", "Injected Starlight Compat22 Video tab controls");
        } catch (Throwable t) {
            StarlightLogger.e("SETTINGS", "injectVideoSettings failed", t);
        }
    }

    /**
     * Quick Stream Settings menu launched directly from the Live Stream Studio header gear button.
     */
    static void showLiveStudioQuickSettings(final Context ctx) {
        final String[] items = {
                "Stream Transport: " + transportSummary(ctx),
                "Local LAN Server & Login: " + lanSummary(ctx),
                "Online RTMP / HTTP Server: " + onlineSummary(ctx),
                "Stream Quality & FPS: " + qualitySummary(ctx)
        };
        showDarkChoiceDialog(ctx, "Live Stream Studio Settings",
                "Configure broadcast transport, server credentials & quality",
                items, -1, idx -> {
                    if (idx == 0) showTransportDialog(ctx, null);
                    else if (idx == 1) showLanConfigDialog(ctx, null);
                    else if (idx == 2) showOnlineConfigDialog(ctx, null);
                    else if (idx == 3) showQualityDialog(ctx, null);
                });
    }

    private static Context[] resolveContexts(Object preferenceFragment, Object screen) {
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
        if (prefCtx == null) prefCtx = dialogCtx;
        if (dialogCtx == null) dialogCtx = prefCtx;
        return new Context[]{prefCtx, dialogCtx};
    }

    // -------------------------------------------------------------------------
    // 100% Opaque Native Dark Dialog Builders
    // -------------------------------------------------------------------------

    private static AlertDialog showDarkCardDialog(Context ctx, String title, String subtitle,
                                                  View content, String positiveText, Runnable onPositive,
                                                  String negativeText) {
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int padH = StarlightGlass.dp(ctx, 20);
        int padV = StarlightGlass.dp(ctx, 18);
        root.setPadding(padH, padV, padH, padV);
        root.setBackground(StarlightTheme.makeDialogBg(ctx));

        TextView titleView = new TextView(ctx);
        titleView.setText(title);
        titleView.setTextColor(pal.textPrimary);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f);
        StarlightTheme.applyFont(titleView, ctx, true, true);
        root.addView(titleView);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subView = new TextView(ctx);
            subView.setText(subtitle);
            subView.setTextColor(pal.textSecondary);
            subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
            StarlightTheme.applyFont(subView, ctx, false, false);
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
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.76f);
        }
        return dialog;
    }

    private static TextView makeDialogActionBtn(Context ctx, String text, boolean primary) {
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        StarlightTheme.applyFont(tv, ctx, true, true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(
                StarlightGlass.dp(ctx, 18),
                StarlightGlass.dp(ctx, 10),
                StarlightGlass.dp(ctx, 18),
                StarlightGlass.dp(ctx, 10));
        if (primary) {
            tv.setBackground(StarlightTheme.makePillBg(ctx, StarlightGlass.dp(ctx, 14), true));
            tv.setTextColor(pal.onPrimary);
        } else {
            tv.setBackground(StarlightTheme.makeSurfacePillBg(ctx, StarlightGlass.dp(ctx, 14), pal.border));
            tv.setTextColor(pal.textPrimary);
        }
        return tv;
    }

    private static void showDarkChoiceDialog(Context ctx, String title, String subtitle,
                                             String[] items, int selectedIdx, ChoiceCallback callback) {
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        int highlight = StarlightTheme.highlightColor(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] holder = new AlertDialog[1];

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
            row.setBackground(StarlightTheme.makeOptionRowBg(ctx, checked));

            TextView label = new TextView(ctx);
            label.setText(items[i]);
            label.setTextColor(checked ? 0xFFFFFFFF : pal.textPrimary);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            StarlightTheme.applyFont(label, ctx, checked, false);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            row.addView(label, llp);

            TextView checkMark = new TextView(ctx);
            checkMark.setText(checked ? "\u2713" : "");
            checkMark.setTextColor(highlight);
            checkMark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.0f);
            StarlightTheme.applyFont(checkMark, ctx, true, false);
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
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setText(value);
        et.setInputType(inputType);
        et.setTextColor(pal.textPrimary);
        et.setHintTextColor(pal.textSecondary);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        StarlightTheme.applyFont(et, ctx, false, false);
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
        tv.setTextColor(StarlightTheme.palette(ctx).textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
        StarlightTheme.applyFont(tv, ctx, true, true);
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
        if (key != null) {
            pref.getClass().getMethod("setKey", String.class).invoke(pref, key);
        }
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
        if (pref == null) return;
        try {
            pref.getClass().getMethod("setSummary", CharSequence.class).invoke(pref, summary);
        } catch (Throwable ignored) {
        }
    }

    private static void wireActionPref(Object pref, Context ctx, String title, String summary,
                                       final PrefClickAction action) {
        try {
            setPrefMeta(pref, null, title, summary);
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
        } catch (Throwable t) {
            StarlightLogger.w("SETTINGS", "wireActionPref: " + t.getMessage());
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
            wireActionPref(pref, ctx, title, summary, action);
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

    private static String fontSummary(Context ctx) {
        return StarlightTheme.fontLabel(StarlightTheme.activeFont(ctx));
    }

    private static String soundPackSummary(Context ctx) {
        return StarlightSounds.packLabel(StarlightSounds.activePack(ctx));
    }

    private static String filterEngineSummary(Context ctx) {
        if (StarlightFilterEngine.isCrashLatched(ctx)) {
            return "Active (auto-engaged after Android 17 libMiFilterSDK fault)";
        }
        return "Bypass native libMiFilterSDK & apply Starlight 3D-LUT Engine directly";
    }

    private static String scaleSummary(Context ctx) {
        int scale = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2)));
        return scale + "x Deterministic Super-Resolution";
    }

    private static String sharpenSummary(Context ctx) {
        float s = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        return String.format(Locale.US, "%.2f (luma-only natural edge detail)", s);
    }

    private static String maxFpsSummary(Context ctx) {
        int fps = StarlightGlass.getTarget1080pMaxFps(ctx);
        if (fps >= 156) return "156+ FPS (HAL Push \u00b7 true 60/120fps High-Speed HFR)";
        if (fps >= 120) return "120 FPS (Auto High-Speed Session \u00b7 Main Lens)";
        return "60 FPS (Stable 1080p60 Regular Session)";
    }

    private static String bitrateTierSummary(Context ctx) {
        String tier = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_VIDEO_BITRATE_TIER, "high_55m");
        if ("cinema_100m".equalsIgnoreCase(tier)) return "Cinema 100 Mbps (Maximum Detail)";
        if ("pro_80m".equalsIgnoreCase(tier)) return "Pro 80 Mbps (High-Motion HFR)";
        if ("standard".equalsIgnoreCase(tier)) return "Standard (Stock MIUI Bitrate)";
        return "High 55/80 Mbps (Balanced Pro \u00b7 Recommended)";
    }

    private static String deviceSummary(Context ctx) {
        String p = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
        if ("sweet".equalsIgnoreCase(p)) return "sweet (108 MP HM2 \u00b7 Global / Pro Max)";
        if ("sweetin".equalsIgnoreCase(p)) return "sweetin (64/108 MP \u00b7 India)";
        return "Auto detect (sweet / sweetin \u00b7 sm6150)";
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
    // Opaque Pro Interactive Dialogs
    // -------------------------------------------------------------------------

    private static void showThemeDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Pitch Black OLED (Pure #000000 & Crimson Ring)",
                "Leica M Red (Crimson Shutter Ring & Graphite)",
                "HyperOS Matte (Graphite & Xiaomi Gold Ring)",
                "Hasselblad Amber (Slate & Amber Orange Shutter)"
        };
        final String[] keys = {
                StarlightTheme.THEME_PITCH_BLACK,
                StarlightTheme.THEME_LEICA_RED,
                StarlightTheme.THEME_HYPEROS_MATTE,
                StarlightTheme.THEME_HASSELBLAD_AMBER
        };
        String current = StarlightTheme.activeTheme(ctx);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(current)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Camera UI Theme (Full Live Skin)",
                "Re-skins shutter ring, mode strip, zoom capsule, bezels & HUD live",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_UI_THEME, keys[idx]).apply();
                    StarlightLogger.i("THEME", "Selected theme=" + keys[idx]);
                    StarlightSounds.playUiClick(ctx);
                    StarlightGlass.refreshToolbarVisuals();
                    StarlightStatsHud.refreshTheme(ctx);
                    updatePrefSummary(pref, themeSummary(ctx));
                    StarlightGlass.toast(ctx, "Theme: " + labels[idx]);
                });
    }

    private static void showFontDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Leica Condensed (Rangefinder \u00b7 Default)",
                "Modern Sans (Clean HyperOS)",
                "Tech Mono (Precision Telemetry)"
        };
        final String[] keys = {
                StarlightTheme.FONT_LEICA_CONDENSED,
                StarlightTheme.FONT_MODERN_SANS,
                StarlightTheme.FONT_TECH_MONO
        };
        String current = StarlightTheme.activeFont(ctx);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(current)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Interface Typography",
                "Applies across mode strip, zoom readout, HUD, Live Studio & dialogs",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_UI_FONT, keys[idx]).apply();
                    StarlightLogger.i("THEME", "Selected font=" + keys[idx]);
                    StarlightSounds.playUiClick(ctx);
                    StarlightGlass.refreshToolbarVisuals();
                    StarlightStatsHud.refreshTheme(ctx);
                    updatePrefSummary(pref, fontSummary(ctx));
                    StarlightGlass.toast(ctx, "Font: " + labels[idx]);
                });
    }

    private static void showSoundPackDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Leica M11 (Damped Brass Whisper)",
                "Vintage Film SLR (Mirror Slap + Film Wind)",
                "Retro Arcade (8-Bit Coin Chiptune)",
                "Sci-Fi HUD (Photonic FM Sweep)",
                "Genshin Live (Celesta Harp Arpeggio)",
                "Pro Mechanical (Full-Frame DSLR)",
                "Sakura Chime (Pentatonic Wind Bell)",
                "Cyber Mecha (Servo Actuator Lock)",
                "Crystal (Diamond Glass Harp)",
                "Stock MIUI Camera"
        };
        final String[] keys = {
                StarlightSounds.PACK_LEICA_M11,
                StarlightSounds.PACK_VINTAGE_SLR,
                StarlightSounds.PACK_RETRO_ARCADE,
                StarlightSounds.PACK_SCIFI_HUD,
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
                "Tap any pack to apply & audition UI Tap + Shutter Click",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_SOUND_PACK, keys[idx]).apply();
                    StarlightSounds.previewPack(ctx, keys[idx]);
                    updatePrefSummary(pref, soundPackSummary(ctx));
                    StarlightGlass.toast(ctx, "Sound Pack: " + labels[idx]);
                });
    }

    private static void showScalePickerDialog(final Context ctx, final Object pref) {
        final String[] items = {
                "2x (Fast & Clean \u00b7 Recommended)",
                "3x (High Detail \u00b7 Balanced)",
                "4x (Ultra Resolution \u00b7 Heavy)"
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
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        final TextView valueLabel = new TextView(ctx);
        float cur = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        valueLabel.setText(String.format(Locale.US, "Strength: %.2f (0.45 recommended)", cur));
        valueLabel.setTextColor(pal.textPrimary);
        valueLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.0f);
        StarlightTheme.applyFont(valueLabel, ctx, true, false);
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
                "Luminance-only edge clarity without color noise amplification",
                box, "Save", () -> {
                    float v = 0.10f + bar.getProgress() / 100f;
                    StarlightGlass.prefs(ctx).edit().putFloat(StarlightGlass.KEY_SHARPEN, v).apply();
                    updatePrefSummary(pref, sharpenSummary(ctx));
                }, "Cancel");
    }

    private static void showMaxFpsDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "60 FPS (Stable 1080p60 Regular Session)",
                "120 FPS (Auto High-Speed Session \u00b7 Recommended)",
                "156+ FPS (Extreme HAL Push \u00b7 120fps+ unlock)"
        };
        final int[] values = {60, 120, 156};
        int cur = StarlightGlass.getTarget1080pMaxFps(ctx);
        int checked = cur >= 156 ? 2 : (cur >= 120 ? 1 : 0);
        showDarkChoiceDialog(ctx, "1080p High-FPS Target",
                "Controls true 1080p 60/120fps High-Speed Video on main rear lens",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_MAX_1080P_FPS, values[idx]).apply();
                    StarlightLogger.i("VIDEO", "Max 1080p FPS target set to " + values[idx]);
                    StarlightStatsHud.refresh(ctx);
                    updatePrefSummary(pref, maxFpsSummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showBitrateTierDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Standard (Stock MIUI Bitrate)",
                "High 55/80 Mbps (Balanced Pro \u00b7 Recommended)",
                "Pro 80 Mbps (High-Motion HFR)",
                "Cinema 100 Mbps (Maximum Detail)"
        };
        final String[] vals = {"standard", "high_55m", "pro_80m", "cinema_100m"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_VIDEO_BITRATE_TIER, "high_55m");
        int checked = 1;
        for (int i = 0; i < vals.length; i++) {
            if (vals[i].equalsIgnoreCase(cur)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Video Bitrate Boost Tier",
                "Applies to MediaRecorder encoding bitrate in Video & Pro Video",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_VIDEO_BITRATE_TIER, vals[idx]).apply();
                    updatePrefSummary(pref, bitrateTierSummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showDeviceDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Auto detect (sweet / sweetin \u00b7 sm6150)",
                "sweet (108 MP HM2 \u00b7 Global / Pro Max)",
                "sweetin (64/108 MP \u00b7 India)"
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
                "Select how Starlight Live Studio broadcasts",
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
                    StarlightGlass.refreshLiveHud();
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
        final int[] fpsVals = {15, 15, 24, 24};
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
                    StarlightGlass.prefs(ctx).edit()
                            .putString(StarlightGlass.KEY_STREAM_QUALITY, vals[idx])
                            .putInt(StarlightGlass.KEY_STREAM_FPS, fpsVals[idx])
                            .apply();
                    updatePrefSummary(pref, qualitySummary(ctx));
                    StarlightGlass.refreshLiveHud();
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showCreditsDialog(final Context ctx) {
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView body = new TextView(ctx);
        body.setText(
                "Build: MIUI Camera 6.1.000360.0 (Compat22 \u00b7 vc 1502307088)\n"
                        + "Target: Redmi Note 10 Pro / Pro Max (sweet / sweetin \u00b7 ColorOS 17)\n"
                        + "Features: Android 17 Filters Crash Fix + GPU LUT Fallback, Native Beauty Unlock, "
                        + "Full Live Camera Skinning (4 Opaque Themes + 3 Fonts), 10 Distinct SFX Packs, "
                        + "True 1080p 120fps High-Speed Video, Movie Mode 24fps Fix, Submenu StarUpscale & Video SR, "
                        + "Native-Integrated Live Stream Studio, Battery + Real Adreno GPU HUD & Precision Leica Icon.\n"
                        + "Stock ColorOS Camera (com.oplus.camera) remains untouched.\n\n"
                        + "Credits: Starlight");
        body.setTextColor(pal.textPrimary);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.6f);
        StarlightTheme.applyFont(body, ctx, false, false);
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
