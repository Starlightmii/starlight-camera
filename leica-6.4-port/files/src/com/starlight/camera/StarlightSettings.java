package com.starlight.camera;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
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
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.util.Locale;

/**
 * Core Camera Settings Integration for Starlight Leica Camera v6.4 HyperOS (ColorOS 17 · sweet/sweetin).
 *
 * Pure Stock UI Architecture:
 * - Zero changes to Xiaomi Leica Camera v6.4's viewfinder, top bar, submenu, shutter, or launcher icon.
 * - Integrates ALL Starlight features cleanly into Core Camera Settings (General & Video tabs):
 *     1. Telemetry HUD (OFF by default, per-metric toggles) & 11-Pack SFX (Stock default)
 *     2. Filters LUT Guard, Beauty Unlock, Smart AI Auto-Naming & AR Props/Stickers (OFF by default)
 *     3. StarUpscale Photo & Video SR (direct Run Now actions + Auto & tuning controls)
 *     4. Camera-Only LAN Live Stream (direct Start/Stop & Copy URL actions + transport/security)
 *     5. sweet / sweetin HAL High-Res Fix & Diagnostics
 *     6. Pro Video tab: 4K60, 1080p120 High-Speed Session, Wide FOV & Bitrate Boost
 *
 * Credits: Starlight.
 */
final class StarlightSettings {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<Object> sLiveTogglePref;
    private static WeakReference<Context> sLivePrefCtx;
    private static WeakReference<Object> sArPropPref;
    private static WeakReference<Object> sArStickerPref;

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
            if (uiCtx == null) return;

            StarlightLogger.init(uiCtx);
            StarlightFilterEngine.init(uiCtx);
            StarlightSounds.init(uiCtx);
            StarlightObjectTagger.init(uiCtx);
            if (invokeFindPreference(screen, "starlight_category_hud_audio") != null) {
                return;
            }

            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> checkCls = Class.forName("androidx.preference.CheckBoxPreference");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            // 1. Telemetry HUD (OFF by default) & 11-Pack Audio (Stock default)
            Object catHud = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_hud_audio", "Starlight \u00b7 Telemetry HUD & Audio");
            addCheckPref(catHud, uiCtx, checkCls, prefCls, StarlightGlass.KEY_STATS_HUD,
                    "Averaged CPU & Adreno GPU HUD",
                    "Off by default \u00b7 Multi-core Avg CPU \u00b0C, BAT \u00b0C, GPU %/MHz, RAM & Battery", false);
            addCheckPref(catHud, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HUD_TEMP,
                    "HUD: Averaged CPU & Battery Temp",
                    "Averages all CPU thermal zones (eliminates single-core spikes)", true);
            addCheckPref(catHud, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HUD_GPU,
                    "HUD: Adreno GPU Load & MHz",
                    "SELinux-safe KernelSU Adreno mirror with FPS fallback", true);
            addCheckPref(catHud, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HUD_RAM,
                    "HUD: CPU % & Free RAM",
                    "Live /proc/stat CPU load delta and free memory", true);
            addCheckPref(catHud, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HUD_BAT,
                    "HUD: Battery % & Charging",
                    "Color-coded battery percentage when HUD is enabled", true);
            addActionPref(catHud, uiCtx, prefCls, "sl_sound_pack",
                    "Shutter & UI Sound Pack (11 Packs)", soundPackSummary(uiCtx),
                    pref -> showSoundPackDialog(dlgCtx, pref));
            addCheckPref(catHud, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UI_SOUNDS,
                    "Interactive UI Button Sounds",
                    "Play selected custom SFX pack on settings taps (off by default)", false);

            // 2. Filters, Beauty, AI Auto-Naming & Optional AR Overlays (OFF by default)
            Object catFilterAr = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_filters_ar", "Starlight \u00b7 Filters, AR & AI Naming");
            addCheckPref(catFilterAr, uiCtx, checkCls, prefCls, StarlightFilterEngine.KEY_BEAUTY_UNLOCK,
                    "Unlock Native Beauty Pipeline",
                    "Enables Portrait & Photo Beauty sliders on sweet / sweetin", true);
            addCheckPref(catFilterAr, uiCtx, checkCls, prefCls, StarlightFilterEngine.KEY_FORCE_GPU_LUT,
                    "Force Starlight GPU 3D-LUT Engine", filterEngineSummary(uiCtx), false);
            if (StarlightFilterEngine.isCrashLatched(uiCtx)) {
                addActionPref(catFilterAr, uiCtx, prefCls, "sl_reset_filter_latch",
                        "Reset Native Filter SDK Latch",
                        "Auto-fallback engaged after native SIGSEGV; tap to retry libMiFilterSDK",
                        pref -> {
                            StarlightFilterEngine.resetNativeCrashLatch(dlgCtx);
                            updatePrefSummary(pref, "Latch cleared \u2014 ARGB_8888 LUT sanitizer armed");
                            StarlightGlass.toast(dlgCtx, "Native Filter SDK latch reset");
                        });
            }
            addCheckPref(catFilterAr, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SMART_NAMING,
                    "Smart AI Object Auto-Naming",
                    "Offline appends _Person, _Dog, _Food, _Sky etc. to saved photos & videos", true);
            addCheckPref(catFilterAr, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AR_ENABLED,
                    "AR Face Props & Stickers Overlay",
                    "Off by default \u00b7 Drag props/stickers on viewfinder & bake into photos", false);
            Object propPref = addActionPref(catFilterAr, uiCtx, prefCls, "sl_ar_prop_picker",
                    "AR Face Prop", arPropSummary(uiCtx),
                    pref -> showArPropDialog(dlgCtx, pref));
            sArPropPref = new WeakReference<>(propPref);
            Object stickerPref = addActionPref(catFilterAr, uiCtx, prefCls, "sl_ar_sticker_picker",
                    "Add AR Emoji Sticker", arStickerSummary(),
                    pref -> showArStickerDialog(dlgCtx, pref));
            sArStickerPref = new WeakReference<>(stickerPref);
            addActionPref(catFilterAr, uiCtx, prefCls, "sl_ar_clear",
                    "Clear Active AR Props & Stickers",
                    "Remove all AR props and emoji stickers from viewfinder",
                    pref -> {
                        StarlightArOverlay.clearAll(dlgCtx);
                        refreshArPrefSummaries(dlgCtx);
                        StarlightGlass.toast(dlgCtx, "Cleared AR props & stickers");
                    });

            // 3. StarUpscale (Direct Run Actions + Auto & Quality Controls)
            Object catUp = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_upscale", "Starlight \u00b7 StarUpscale (Photo & Video SR)");
            addActionPref(catUp, uiCtx, prefCls, "sl_run_photo_sr",
                    "Run StarUpscale on Latest Photo Now",
                    "Immediately enhance your most recent DCIM photo (" + scaleSummary(uiCtx) + ")",
                    pref -> {
                        int scale = Math.max(2, Math.min(4,
                                StarlightGlass.prefs(dlgCtx).getInt(StarlightGlass.KEY_SCALE, 2)));
                        StarlightUpscale.latestPhoto(dlgCtx, scale);
                    });
            addActionPref(catUp, uiCtx, prefCls, "sl_run_video_sr",
                    "Run Video SR on Latest Video Now",
                    "Immediately enhance your most recent DCIM video clip",
                    pref -> StarlightUpscale.latestVideo(dlgCtx));
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO,
                    "Auto StarUpscale (Photo)",
                    "Automatically upscale freshly captured photos in the background", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO_VIDEO,
                    "Auto Video SR",
                    "Automatically run GPU video super-resolution after recording", false);
            addActionPref(catUp, uiCtx, prefCls, "sl_scale_picker",
                    "Upscale Factor", scaleSummary(uiCtx),
                    pref -> showScalePickerDialog(dlgCtx, pref));
            addActionPref(catUp, uiCtx, prefCls, "sl_sharpen_slider",
                    "Edge Sharpen Strength", sharpenSummary(uiCtx),
                    pref -> showSharpenDialog(dlgCtx, pref));
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_COLOR_PROFILE,
                    "Starlight Leica Luma Clarity",
                    "Luminance-only edge clarity & shadow noise gate", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HW_ACCEL,
                    "GPU Hardware Acceleration (EGL)",
                    "Adreno 618 EGL/GLES tiled SR shader with Lanczos3 fallback", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SYS_ACCEL,
                    "System Thread Acceleration",
                    "Boosts upscaling & camera pipeline thread priority", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_LIVE_NOTIF,
                    "Live Upscaling Progress Notification",
                    "Show Android notification progress bar while upscaling", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_POTATO,
                    "Potato Thermal Mode",
                    "Caps 16MP / 2x photo & 0.25 sharpen for cooler runs", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_DELETE_ORIG,
                    "Delete Original After Upscale",
                    "Deletes source only after verified MediaStore save", false);

            // 4. Camera-Only LAN Live Stream (Direct Start/Stop + Copy URL + Config)
            Object catLive = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_live", "Starlight \u00b7 Camera-Only LAN Live Stream");
            Object liveTogglePref = addActionPref(catLive, uiCtx, prefCls, "sl_live_toggle",
                    liveToggleTitle(), liveToggleSummary(uiCtx),
                    pref -> {
                        if (StarlightLiveService.isRunning()) {
                            StarlightLiveService.stop(dlgCtx);
                            StarlightGlass.toast(dlgCtx, "Camera-Only Live Stream stopped");
                        } else {
                            StarlightLiveService.startCameraOnly(dlgCtx);
                        }
                        refreshLiveStatusPref();
                    });
            sLiveTogglePref = new WeakReference<>(liveTogglePref);
            sLivePrefCtx = new WeakReference<>(uiCtx.getApplicationContext());
            addActionPref(catLive, uiCtx, prefCls, "sl_live_copy_url",
                    "Copy Live Stream URL",
                    StarlightLiveService.getUrl(uiCtx) + " (tap to copy)",
                    pref -> {
                        String url = StarlightLiveService.getUrl(dlgCtx);
                        StarlightGlass.copyToClipboard(dlgCtx, url);
                        StarlightGlass.toast(dlgCtx, "Copied: " + url);
                    });
            addActionPref(catLive, uiCtx, prefCls, "sl_live_transport",
                    "Stream Transport", transportSummary(uiCtx),
                    pref -> showTransportDialog(dlgCtx, pref));
            addActionPref(catLive, uiCtx, prefCls, "sl_live_lan_cfg",
                    "Local LAN Server & Login", lanSummary(uiCtx),
                    pref -> showLanConfigDialog(dlgCtx, pref));
            addActionPref(catLive, uiCtx, prefCls, "sl_live_online_cfg",
                    "Online Server (RTMP / HTTP Push)", onlineSummary(uiCtx),
                    pref -> showOnlineConfigDialog(dlgCtx, pref));
            addActionPref(catLive, uiCtx, prefCls, "sl_live_quality",
                    "Stream Quality & Frame Rate", qualitySummary(uiCtx),
                    pref -> showQualityDialog(dlgCtx, pref));
            addCheckPref(catLive, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTH,
                    "Require Login (Basic Auth)",
                    "Protect Camera-Only LAN feed with username & password", false);
            addCheckPref(catLive, uiCtx, checkCls, prefCls, StarlightGlass.KEY_REMOTE_API,
                    "Assist Cam Remote Control API",
                    "Capture, record, zoom 0.6x-30x, flip, flash, EV & SR via browser", true);

            // 5. sweet / sweetin HAL & Diagnostics
            Object catHal = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_hal_diag", "Starlight \u00b7 sweet / sweetin HAL & Diagnostics");
            addCheckPref(catHal, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HIRES_GUARD,
                    "High-Res Non-ZSL HAL Fix (64/108MP)",
                    "Bypasses FeatureZSL SIGSEGV on ColorOS 17 sm6150 HAL", true);
            addActionPref(catHal, uiCtx, prefCls, "sl_device_profile",
                    "Sensor Profile (sweet / sweetin)", deviceSummary(uiCtx),
                    pref -> showDeviceDialog(dlgCtx, pref));
            addActionPref(catHal, uiCtx, prefCls, "sl_open_diagnostics",
                    "Starlight Leica 6.4 Diagnostics",
                    "View HAL, LUT Guard, 120fps HFR, AI Tagger & Live Stream log path",
                    pref -> showDiagnosticsDialog(dlgCtx));
            addActionPref(catHal, uiCtx, prefCls, "sl_credits",
                    "Credits: Starlight (Leica Camera v6.4 \u00b7 ColorOS 17)",
                    "Pure Stock UI Edition \u00b7 Xiaomi Leica v6.4 HyperOS \u00b7 sweet / sweetin",
                    pref -> showCreditsDialog(dlgCtx));

            StarlightLogger.i("SETTINGS", "Injected Starlight Leica v6.4 Core General settings");
        } catch (Throwable t) {
            StarlightLogger.e("SETTINGS", "inject General failed", t);
        }
    }

    static void injectVideoSettings(Object preferenceFragment, Object screen) {
        if (preferenceFragment == null || screen == null) return;
        try {
            Context[] ctxs = resolveContexts(preferenceFragment, screen);
            Context uiCtx = ctxs[0];
            Context dlgCtx = ctxs[1];
            if (uiCtx == null) return;
            if (invokeFindPreference(screen, "starlight_video_tab_category") != null) return;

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
                    "Automatically opens Camera2 High-Speed Session (main lens, EIS off) for true 1080p120", true);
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

            StarlightLogger.i("SETTINGS", "Injected Starlight Leica v6.4 Core Video settings");
        } catch (Throwable t) {
            StarlightLogger.e("SETTINGS", "injectVideoSettings failed", t);
        }
    }

    static void refreshLiveStatusPref() {
        MAIN.post(() -> {
            Object pref = sLiveTogglePref == null ? null : sLiveTogglePref.get();
            Context ctx = sLivePrefCtx == null ? null : sLivePrefCtx.get();
            if (pref == null || ctx == null) return;
            try {
                pref.getClass().getMethod("setTitle", CharSequence.class).invoke(pref, liveToggleTitle());
                pref.getClass().getMethod("setSummary", CharSequence.class).invoke(pref, liveToggleSummary(ctx));
            } catch (Throwable ignored) {
            }
        });
    }

    private static void refreshArPrefSummaries(Context ctx) {
        Object propPref = sArPropPref == null ? null : sArPropPref.get();
        Object stPref = sArStickerPref == null ? null : sArStickerPref.get();
        updatePrefSummary(propPref, arPropSummary(ctx));
        updatePrefSummary(stPref, arStickerSummary());
    }

    private static String liveToggleTitle() {
        return StarlightLiveService.isRunning()
                ? "Stop Camera-Only Live Stream"
                : "Start Camera-Only Live Stream";
    }

    private static String liveToggleSummary(Context ctx) {
        if (StarlightLiveService.isRunning()) {
            int clients = StarlightLiveService.getClientCount();
            return "ON AIR \u00b7 " + StarlightLiveService.getUrl(ctx)
                    + " \u00b7 " + clients + (clients == 1 ? " viewer" : " viewers");
        }
        return "Standby \u00b7 Streams clean camera viewfinder only (zero screen capture)";
    }

    private static String arPropSummary(Context ctx) {
        int prop = StarlightArOverlay.getActiveProp(ctx);
        return StarlightArOverlay.PROP_LABELS[prop];
    }

    private static String arStickerSummary() {
        int c = StarlightArOverlay.stickerCount();
        return c == 0 ? "Tap to add draggable emoji stickers (0 active)"
                : (c + (c == 1 ? " sticker active" : " stickers active") + " \u00b7 Tap to add more");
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
                if (onPositive != null) onPositive.run();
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
        tv.setPadding(StarlightGlass.dp(ctx, 18), StarlightGlass.dp(ctx, 10),
                StarlightGlass.dp(ctx, 18), StarlightGlass.dp(ctx, 10));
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
            row.setPadding(StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 12),
                    StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 12));
            row.setBackground(StarlightTheme.makeOptionRowBg(ctx, checked));

            TextView label = new TextView(ctx);
            label.setText(items[i]);
            label.setTextColor(checked ? 0xFFFFFFFF : pal.textPrimary);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            StarlightTheme.applyFont(label, ctx, checked, false);
            row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView checkMark = new TextView(ctx);
            checkMark.setText(checked ? "\u2713" : "");
            checkMark.setTextColor(highlight);
            checkMark.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.0f);
            StarlightTheme.applyFont(checkMark, ctx, true, false);
            row.addView(checkMark);

            row.setOnClickListener(v -> {
                if (callback != null) callback.onSelect(idx);
                if (holder[0] != null) holder[0].dismiss();
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) rlp.topMargin = StarlightGlass.dp(ctx, 8);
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
        et.setPadding(StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 12),
                StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 12));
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
        if (key != null) pref.getClass().getMethod("setKey", String.class).invoke(pref, key);
        pref.getClass().getMethod("setTitle", CharSequence.class).invoke(pref, title);
        try {
            pref.getClass().getMethod("setPersistent", boolean.class).invoke(pref, false);
        } catch (Throwable ignored) {
        }
        if (summary != null) pref.getClass().getMethod("setSummary", CharSequence.class).invoke(pref, summary);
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
                            StarlightSounds.playUiClick(ctx);
                            if (StarlightGlass.KEY_AR_ENABLED.equals(key)) {
                                StarlightArOverlay.setEnabled(ctx, checked);
                            }
                            StarlightGlass.refreshToolbarVisuals();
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

    private static Object addActionPref(Object category, Context ctx, Class<?> prefCls,
                                        String key, String title, String summary,
                                        final PrefClickAction action) {
        try {
            final Object pref = prefCls.getConstructor(Context.class).newInstance(ctx);
            setPrefMeta(pref, key, title, summary);
            wireActionPref(pref, ctx, title, summary, action);
            category.getClass().getMethod("addPreference", prefCls).invoke(category, pref);
            return pref;
        } catch (Throwable t) {
            StarlightLogger.w("SETTINGS", "addActionPref " + key + ": " + t.getMessage());
            return null;
        }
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
        if ("standard".equalsIgnoreCase(tier)) return "Standard (Stock Leica Bitrate)";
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

    private static void showSoundPackDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Stock Leica HyperOS 6.4 (Default)",
                "Leica M11 (Damped Brass Whisper)",
                "Leica M6 Cloth Curtain (Classic 35mm)",
                "Vintage Film SLR (Mirror Slap + Wind)",
                "Retro Arcade (8-Bit Coin Chiptune)",
                "Sci-Fi HUD (Photonic FM Sweep)",
                "Genshin Live (Celesta Harp Arpeggio)",
                "Pro Mechanical (Full-Frame DSLR)",
                "Sakura Chime (Pentatonic Wind Bell)",
                "Cyber Mecha (Servo Actuator Lock)",
                "Crystal (Diamond Glass Harp)"
        };
        final String[] keys = {
                StarlightSounds.PACK_STOCK,
                StarlightSounds.PACK_LEICA_M11,
                StarlightSounds.PACK_LEICA_M6_FILM,
                StarlightSounds.PACK_VINTAGE_SLR,
                StarlightSounds.PACK_RETRO_ARCADE,
                StarlightSounds.PACK_SCIFI_HUD,
                StarlightSounds.PACK_GENSHIN,
                StarlightSounds.PACK_MECHANICAL,
                StarlightSounds.PACK_SAKURA,
                StarlightSounds.PACK_MECHA,
                StarlightSounds.PACK_CRYSTAL
        };
        String cur = StarlightSounds.activePack(ctx);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equalsIgnoreCase(cur)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Shutter & UI Sound Pack",
                "Tap any pack to apply & audition UI Tap + Shutter Click",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_SOUND_PACK, keys[idx]).apply();
                    StarlightSounds.previewPack(ctx, keys[idx]);
                    updatePrefSummary(pref, soundPackSummary(ctx));
                    StarlightGlass.toast(ctx, "Sound Pack: " + labels[idx]);
                });
    }

    private static void showArPropDialog(final Context ctx, final Object pref) {
        int cur = StarlightArOverlay.getActiveProp(ctx);
        showDarkChoiceDialog(ctx, "AR Face Prop",
                "Rendered cleanly over viewfinder when AR is active; drag to position",
                StarlightArOverlay.PROP_LABELS, cur, idx -> {
                    StarlightArOverlay.setActiveProp(ctx, idx);
                    updatePrefSummary(pref, arPropSummary(ctx));
                    StarlightGlass.toast(ctx, "AR Prop: " + StarlightArOverlay.PROP_LABELS[idx]);
                });
    }

    private static void showArStickerDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "\u2728  Sparkles", "\ud83d\udd25  Fire", "\u2764\ufe0f  Heart", "\u2b50  Star",
                "\ud83d\udcf8  Camera", "\ud83d\ude0e  Cool", "\ud83d\udc51  Crown", "\ud83c\udf38  Sakura",
                "\u26a1  Lightning", "\ud83c\udfac  Cinema"
        };
        showDarkChoiceDialog(ctx, "Add AR Emoji Sticker",
                "Sticker appears on viewfinder when AR is active; drag anywhere before shooting",
                labels, -1, idx -> {
                    StarlightArOverlay.addSticker(ctx, StarlightArOverlay.EMOJI_PALETTE[idx]);
                    updatePrefSummary(pref, arStickerSummary());
                    StarlightGlass.toast(ctx, "Added sticker " + StarlightArOverlay.EMOJI_PALETTE[idx]);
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
                    StarlightStatsHud.refresh(ctx);
                    updatePrefSummary(pref, maxFpsSummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showBitrateTierDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Standard (Stock Leica Bitrate)",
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
                "Local LAN Only (Camera-Only MJPEG + Control API)",
                "Online Server Push (RTMP / HTTP Relay)",
                "Dual (Local LAN + Online Relay)"
        };
        final String[] vals = {"lan", "online", "dual"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        int checked = "online".equalsIgnoreCase(cur) ? 1 : ("dual".equalsIgnoreCase(cur) ? 2 : 0);
        showDarkChoiceDialog(ctx, "Live Stream Transport",
                "Select how Camera-Only Live Stream broadcasts",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_STREAM_TRANSPORT, vals[idx]).apply();
                    updatePrefSummary(pref, transportSummary(ctx));
                    refreshLiveStatusPref();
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
                        port = Integer.parseInt(portEt.getText().toString().trim());
                    } catch (Throwable ignored) {
                    }
                    port = Math.max(1024, Math.min(65535, port));
                    String user = userEt.getText().toString().trim();
                    if (user.isEmpty()) user = "starlight";
                    String pass = passEt.getText().toString();
                    sp.edit()
                            .putInt(StarlightGlass.KEY_PORT, port)
                            .putString(StarlightGlass.KEY_USER, user)
                            .putString(StarlightGlass.KEY_PASS, pass)
                            .apply();
                    updatePrefSummary(pref, lanSummary(ctx));
                    refreshLiveStatusPref();
                }, "Cancel");
    }

    private static void showOnlineConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences sp = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(makeFieldLabel(ctx, "RTMP / HTTP Endpoint URL"));
        final EditText urlEt = makeDarkInput(ctx, "rtmp://... or https://...",
                sp.getString(StarlightGlass.KEY_ONLINE_URL, ""), InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flp.topMargin = StarlightGlass.dp(ctx, 4);
        flp.bottomMargin = StarlightGlass.dp(ctx, 10);
        box.addView(urlEt, flp);

        box.addView(makeFieldLabel(ctx, "Stream Key (Optional)"));
        final EditText keyEt = makeDarkInput(ctx, "Stream key",
                sp.getString(StarlightGlass.KEY_ONLINE_KEY, ""), InputType.TYPE_CLASS_TEXT);
        box.addView(keyEt, flp);

        showDarkCardDialog(ctx, "Online RTMP / HTTP Push",
                "Push Camera-Only feed to a remote RTMP or HTTP relay",
                box, "Save", () -> {
                    sp.edit()
                            .putString(StarlightGlass.KEY_ONLINE_URL, urlEt.getText().toString().trim())
                            .putString(StarlightGlass.KEY_ONLINE_KEY, keyEt.getText().toString().trim())
                            .apply();
                    updatePrefSummary(pref, onlineSummary(ctx));
                }, "Cancel");
    }

    private static void showQualityDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "540p \u00b7 15 FPS (Low Bandwidth)",
                "720p \u00b7 15 FPS (Balanced \u00b7 Recommended)",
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
        showDarkChoiceDialog(ctx, "Stream Quality & FPS",
                "Camera-Only MJPEG encoder resolution and frame rate",
                labels, checked, idx -> {
                    int fps = vals[idx].endsWith("24") ? 24 : 15;
                    StarlightGlass.prefs(ctx).edit()
                            .putString(StarlightGlass.KEY_STREAM_QUALITY, vals[idx])
                            .putInt(StarlightGlass.KEY_STREAM_FPS, fps)
                            .apply();
                    updatePrefSummary(pref, qualitySummary(ctx));
                    StarlightSounds.playUiClick(ctx);
                });
    }

    private static void showDiagnosticsDialog(Context ctx) {
        File logFile = StarlightLogger.getLogFile();
        String path = logFile != null ? logFile.getAbsolutePath() : "Not initialized";
        String body = "Edition: Xiaomi Leica Camera v6.4 HyperOS (Pure Stock UI)\n"
                + "Target: sweet / sweetin \u00b7 ColorOS 17 / Android 17\n"
                + "Stats HUD: " + (StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_STATS_HUD, false) ? "ON" : "OFF (hidden)") + "\n"
                + "AR Overlay: " + StarlightArOverlay.activeSummary(ctx) + "\n"
                + "Audio Pack: " + StarlightSounds.packLabel(StarlightSounds.activePack(ctx)) + "\n"
                + "GPU 3D-LUT Fallback: " + (StarlightFilterEngine.isGpuFallbackActive(ctx) ? "ACTIVE" : "Armed (Native ARGB_8888 Sanitizer)") + "\n"
                + "1080p Max FPS: " + StarlightGlass.getTarget1080pMaxFps(ctx) + "fps\n"
                + "Camera-Only Live: " + (StarlightLiveService.isRunning() ? StarlightLiveService.getUrl(ctx) : "Standby") + "\n"
                + "Log Path:\n" + path;
        TextView tv = new TextView(ctx);
        tv.setText(body);
        tv.setTextColor(StarlightTheme.palette(ctx).textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        StarlightTheme.applyFont(tv, ctx, false, false);
        showDarkCardDialog(ctx, "Starlight Leica 6.4 Diagnostics",
                "All Android 17 stability guards & settings status",
                tv, "Copy Log Path", () -> {
                    StarlightGlass.copyToClipboard(ctx, path);
                    StarlightGlass.toast(ctx, "Log path copied");
                }, "Close");
    }

    private static void showCreditsDialog(Context ctx) {
        String body = "Xiaomi Leica Camera v6.4 HyperOS \u00b7 Pure Stock UI Port\n"
                + "Target: Redmi Note 10 Pro / Pro Max (sweet / sweetin)\n"
                + "OS: ColorOS 17 / Android 17\n\n"
                + "100% authentic Leica v6.4 UI & stock launcher icon preserved.\n"
                + "All Starlight enhancements integrated cleanly into Core Camera Settings.\n\n"
                + "Credits: Starlight.";
        TextView tv = new TextView(ctx);
        tv.setText(body);
        tv.setTextColor(StarlightTheme.palette(ctx).textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.0f);
        StarlightTheme.applyFont(tv, ctx, false, false);
        showDarkCardDialog(ctx, "Credits: Starlight",
                "Leica Camera v6.4 HyperOS Port",
                tv, "OK", null, null);
    }
}
