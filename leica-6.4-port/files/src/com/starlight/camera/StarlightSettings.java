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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Clean Nested Submenu Settings Architecture for Starlight Leica Camera v6.4 (ColorOS 17).
 *
 * Pure Stock UI Design:
 * - Zero changes to Xiaomi Leica Camera v6.4's viewfinder, theme, shutter, or launcher icon.
 * - General Settings displays 5 crisp submenu rows (never a cluttered flat list of 25+ toggles):
 *     1. Live Stream & Assist Cam  (Camera-only start/stop, watch URL, Assist Cam remote API)
 *     2. Photo Upscaling           (Auto post-capture photo-only upscaling, Save Copy vs Replace)
 *     3. System Status Overlay     (Master HUD switch + per-metric CPU/GPU/RAM/Battery/FPS toggles)
 *     4. Shutter & UI Sounds       (Pro acoustic camera sound packs + interactive UI tap sounds)
 *     5. Performance & HAL Engine  (GPU Accel On/Off, System Accel On/Off, Beauty/LUT Fix, Diagnostics)
 * - Video Settings tab adds focused Max FPS (4K60, 1080p120, 720p240) & HAL Crash Guard rows.
 *
 * Credits: Starlight.
 */
final class StarlightSettings {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static WeakReference<Context> sPrefCtx;
    private static WeakReference<Object> sLiveMenuPref;
    private static WeakReference<Object> sUpscaleMenuPref;
    private static WeakReference<Object> sHudMenuPref;
    private static WeakReference<Object> sSoundMenuPref;
    private static WeakReference<Object> sPerfMenuPref;

    private interface PrefClickAction {
        void onClick(Object pref);
    }

    private interface ChoiceCallback {
        void onSelect(int index);
    }

    private interface ToggleCallback {
        void onToggle(boolean checked);
    }

    private StarlightSettings() {
    }

    static void inject(Object preferenceFragment, Object screen) {
        if (preferenceFragment == null || screen == null) return;
        try {
            Context[] ctxs = resolveContexts(preferenceFragment, screen);
            Context uiCtx = ctxs[0];
            Context dlgCtx = ctxs[1];
            if (uiCtx == null) return;

            StarlightLogger.init(uiCtx);
            StarlightFeatureCompat.init(uiCtx);
            StarlightFilterEngine.init(uiCtx);
            StarlightSounds.init(uiCtx);
            if (invokeFindPreference(screen, "starlight_category_hub") != null) {
                refreshAllSummaries();
                return;
            }

            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            sPrefCtx = new WeakReference<>(uiCtx.getApplicationContext());
            Object hub = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_hub", "Starlight \u00b7 Leica v6.4");

            Object livePref = addActionPref(hub, uiCtx, prefCls, "sl_submenu_live",
                    "Live Stream & Assist Cam", liveMenuSummary(uiCtx),
                    pref -> showLiveStreamSubmenu(dlgCtx));
            sLiveMenuPref = new WeakReference<>(livePref);

            Object upPref = addActionPref(hub, uiCtx, prefCls, "sl_submenu_upscale",
                    "Photo Upscaling (Auto Post-Capture)", upscaleMenuSummary(uiCtx),
                    pref -> showPhotoUpscaleSubmenu(dlgCtx));
            sUpscaleMenuPref = new WeakReference<>(upPref);

            Object hudPref = addActionPref(hub, uiCtx, prefCls, "sl_submenu_hud",
                    "System Status Overlay (HUD)", hudMenuSummary(uiCtx),
                    pref -> showStatsHudSubmenu(dlgCtx));
            sHudMenuPref = new WeakReference<>(hudPref);

            Object sndPref = addActionPref(hub, uiCtx, prefCls, "sl_submenu_sounds",
                    "Shutter & UI Sounds", soundMenuSummary(uiCtx),
                    pref -> showSoundsSubmenu(dlgCtx));
            sSoundMenuPref = new WeakReference<>(sndPref);

            Object perfPref = addActionPref(hub, uiCtx, prefCls, "sl_submenu_perf",
                    "Performance, GPU & HAL Engine", perfMenuSummary(uiCtx),
                    pref -> showPerformanceSubmenu(dlgCtx));
            sPerfMenuPref = new WeakReference<>(perfPref);

            StarlightLogger.i("SETTINGS", "Injected Starlight Leica v6.4 nested submenu hub");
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
                    "starlight_video_tab_category", "Starlight \u00b7 Pro Video & Max FPS");
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UNLOCK_4K60,
                    "4K Max FPS (Unlock 4K 60fps)",
                    "Enables 4K UHD 60fps output with CamX tuning & HAL crash guard", true);
            addActionPref(catVid, uiCtx, prefCls, "sl_vid_1080p_max_fps",
                    "1080p Max FPS Output", max1080pFpsSummary(uiCtx),
                    pref -> showMax1080pFpsDialog(dlgCtx, pref));
            addActionPref(catVid, uiCtx, prefCls, "sl_vid_720p_max_fps",
                    "720p Max FPS Output", max720pFpsSummary(uiCtx),
                    pref -> showMax720pFpsDialog(dlgCtx, pref));
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_VIDEO_120_HIGHSPEED,
                    "Auto High-Speed Session (>60fps)",
                    "Opens Camera2 High-Speed Session automatically on main lens for 1080p120 / 720p240", true);
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_VIDEO_FOV,
                    "Video 1x Wide FOV Alignment",
                    "Disables forced EIS crop so Video 1x matches Photo wide field-of-view", true);
            addActionPref(catVid, uiCtx, prefCls, "sl_vid_bitrate_tier",
                    "Video Bitrate Boost Tier", bitrateTierSummary(uiCtx),
                    pref -> showBitrateTierDialog(dlgCtx, pref));
            addCheckPref(catVid, uiCtx, checkCls, prefCls, StarlightGlass.KEY_4K60_GUARD,
                    "4K60 / Slow-Mo / Movie 24fps Crash Guard",
                    "Keeps safe op-mode 0x9005 (blocks 0x9002 SAT crash) & isolates Movie 24fps", true);

            StarlightLogger.i("SETTINGS", "Injected Starlight Leica v6.4 Core Video settings");
        } catch (Throwable t) {
            StarlightLogger.e("SETTINGS", "injectVideoSettings failed", t);
        }
    }

    static void refreshAllSummaries() {
        MAIN.post(() -> {
            Context ctx = sPrefCtx == null ? null : sPrefCtx.get();
            if (ctx == null) return;
            updatePrefSummary(sLiveMenuPref == null ? null : sLiveMenuPref.get(), liveMenuSummary(ctx));
            updatePrefSummary(sUpscaleMenuPref == null ? null : sUpscaleMenuPref.get(), upscaleMenuSummary(ctx));
            updatePrefSummary(sHudMenuPref == null ? null : sHudMenuPref.get(), hudMenuSummary(ctx));
            updatePrefSummary(sSoundMenuPref == null ? null : sSoundMenuPref.get(), soundMenuSummary(ctx));
            updatePrefSummary(sPerfMenuPref == null ? null : sPerfMenuPref.get(), perfMenuSummary(ctx));
        });
    }

    static void refreshLiveStatusPref() {
        refreshAllSummaries();
    }

    // ======================== Parent Submenu Live Summaries ========================

    private static String liveMenuSummary(Context ctx) {
        if (StarlightLiveService.isRunning()) {
            int clients = StarlightLiveService.getClientCount();
            return "ON AIR \u00b7 " + StarlightLiveService.getUrl(ctx)
                    + " \u00b7 " + clients + (clients == 1 ? " viewer" : " viewers");
        }
        return "Standby \u00b7 Start Camera-Only watch server & Assist Cam control";
    }

    private static String upscaleMenuSummary(Context ctx) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        boolean on = p.getBoolean(StarlightGlass.KEY_AUTO, false);
        if (!on) return "OFF \u00b7 Post-capture photo upscaling (waits for stock finish)";
        int scale = Math.max(2, Math.min(4, p.getInt(StarlightGlass.KEY_SCALE, 2)));
        boolean replace = p.getBoolean(StarlightGlass.KEY_DELETE_ORIG, false);
        return "ON \u00b7 " + scale + "x Auto \u00b7 " + (replace ? "Replace Original" : "Save Copy");
    }

    private static String hudMenuSummary(Context ctx) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        if (!p.getBoolean(StarlightGlass.KEY_STATS_HUD, false)) {
            return "OFF \u00b7 Customize CPU, GPU, RAM, Temp, Battery & FPS items";
        }
        List<String> items = new ArrayList<>();
        if (p.getBoolean(StarlightGlass.KEY_HUD_CPU_TEMP, true)) items.add("CPU\u00b0C");
        if (p.getBoolean(StarlightGlass.KEY_HUD_BAT_TEMP, true)) items.add("BAT\u00b0C");
        if (p.getBoolean(StarlightGlass.KEY_HUD_CPU_PCT, true)) items.add("CPU%");
        if (p.getBoolean(StarlightGlass.KEY_HUD_GPU, true)) items.add("GPU");
        if (p.getBoolean(StarlightGlass.KEY_HUD_RAM, true)) items.add("RAM");
        if (p.getBoolean(StarlightGlass.KEY_HUD_BAT, true)) items.add("BAT%");
        if (p.getBoolean(StarlightGlass.KEY_HUD_FPS, false)) items.add("FPS");
        if (items.isEmpty()) return "ON \u00b7 Tap to pick overlay items";
        StringBuilder sb = new StringBuilder("ON \u00b7 ");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(" + ");
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    private static String soundMenuSummary(Context ctx) {
        String pack = StarlightSounds.packLabel(StarlightSounds.activePack(ctx));
        boolean ui = StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_UI_SOUNDS, false);
        return pack + (ui ? " \u00b7 UI Sounds ON" : "");
    }

    private static String perfMenuSummary(Context ctx) {
        boolean gpu = StarlightGlass.isGpuAccelEnabled(ctx);
        boolean sys = StarlightGlass.isSysAccelEnabled(ctx);
        boolean lutFallback = StarlightFilterEngine.isGpuFallbackActive(ctx);
        return "GPU " + (gpu ? "ON" : "OFF")
                + " \u00b7 Sys Accel " + (sys ? "ON" : "OFF")
                + (lutFallback ? " \u00b7 GPU LUT Active" : " \u00b7 Beauty & LUT Guard");
    }

    // ======================== 1. Live Stream & Assist Cam Submenu ========================

    private static void showLiveStreamSubmenu(final Context ctx) {
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] holder = new AlertDialog[1];

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                boolean running = StarlightLiveService.isRunning();
                addSubmenuActionRow(ctx, list,
                        running ? "Stop Camera-Only Live Stream" : "Start Camera-Only Live Stream",
                        running
                                ? ("ON AIR \u00b7 " + StarlightLiveService.getUrl(ctx)
                                        + " \u00b7 " + StarlightLiveService.getClientCount() + " viewer(s)")
                                : "Streams clean camera viewfinder only (zero screen capture)",
                        running,
                        () -> {
                            if (StarlightLiveService.isRunning()) {
                                StarlightLiveService.stop(ctx);
                                StarlightGlass.toast(ctx, "Live Stream stopped");
                            } else {
                                StarlightLiveService.startCameraOnly(ctx);
                            }
                            refreshAllSummaries();
                            this.run();
                        });

                addSubmenuActionRow(ctx, list,
                        "Copy Watch Server URL",
                        StarlightLiveService.getUrl(ctx) + " (open on any browser on same Wi-Fi)",
                        false,
                        () -> {
                            String url = StarlightLiveService.getUrl(ctx);
                            StarlightGlass.copyToClipboard(ctx, url);
                            StarlightGlass.toast(ctx, "Copied: " + url);
                        });

                addSubmenuToggleRow(ctx, list,
                        "Assist Cam Remote Control",
                        "Let connected browser control capture, record, zoom, flip, flash & EV",
                        StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_REMOTE_API, true),
                        checked -> {
                            StarlightGlass.prefs(ctx).edit().putBoolean(StarlightGlass.KEY_REMOTE_API, checked).apply();
                            StarlightLiveService.syncLiveSettings(ctx);
                            refreshAllSummaries();
                        });

                addSubmenuActionRow(ctx, list,
                        "Stream Transport",
                        transportSummary(ctx),
                        false,
                        () -> showTransportDialog(ctx, this));

                addSubmenuActionRow(ctx, list,
                        "Local Watch Server Port & Login",
                        lanSummary(ctx),
                        false,
                        () -> showLanConfigDialog(ctx, this));

                addSubmenuToggleRow(ctx, list,
                        "Require Login (Basic Auth)",
                        "Protect watch server & Assist Cam controls with username/password",
                        StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_AUTH, false),
                        checked -> {
                            StarlightGlass.prefs(ctx).edit().putBoolean(StarlightGlass.KEY_AUTH, checked).apply();
                            StarlightLiveService.syncLiveSettings(ctx);
                            this.run();
                        });

                addSubmenuActionRow(ctx, list,
                        "Online Relay Server (HTTP / HTTPS Push)",
                        onlineSummary(ctx),
                        false,
                        () -> showOnlineConfigDialog(ctx, this));

                addSubmenuActionRow(ctx, list,
                        "Stream Quality & Frame Rate",
                        qualitySummary(ctx),
                        false,
                        () -> showQualityDialog(ctx, this));
            }
        };
        rebuild.run();
        holder[0] = showDarkCardDialog(ctx, "Live Stream & Assist Cam",
                "Camera-only watch server controlled exclusively from Camera Settings",
                list, null, null, "Done");
    }

    // ======================== 2. Photo Upscaling Submenu ========================

    private static void showPhotoUpscaleSubmenu(final Context ctx) {
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                SharedPreferences p = StarlightGlass.prefs(ctx);
                addSubmenuToggleRow(ctx, list,
                        "Auto Photo Upscaling (Post-Capture)",
                        "Waits for stock camera capture to finish, then upscales automatically",
                        p.getBoolean(StarlightGlass.KEY_AUTO, false),
                        checked -> {
                            p.edit().putBoolean(StarlightGlass.KEY_AUTO, checked).apply();
                            refreshAllSummaries();
                        });

                addSubmenuActionRow(ctx, list,
                        "Upscale Factor",
                        scaleSummary(ctx),
                        false,
                        () -> showScalePickerDialog(ctx, this));

                addSubmenuActionRow(ctx, list,
                        "Edge Sharpen Strength",
                        sharpenSummary(ctx),
                        false,
                        () -> showSharpenDialog(ctx, this));

                addSubmenuToggleRow(ctx, list,
                        "Leica Luma Clarity & Denoise",
                        "Luminance-only detail enhancement without color noise",
                        p.getBoolean(StarlightGlass.KEY_COLOR_PROFILE, true),
                        checked -> p.edit().putBoolean(StarlightGlass.KEY_COLOR_PROFILE, checked).apply());

                addSubmenuToggleRow(ctx, list,
                        "Replace Original Photo",
                        "OFF = keep original & save Upscaled_ copy (default) \u00b7 ON = delete original after save",
                        p.getBoolean(StarlightGlass.KEY_DELETE_ORIG, false),
                        checked -> {
                            p.edit().putBoolean(StarlightGlass.KEY_DELETE_ORIG, checked).apply();
                            refreshAllSummaries();
                        });

                addSubmenuToggleRow(ctx, list,
                        "Thermal Cap Mode",
                        "Limits output to 16MP / 2x & 0.25 sharpen for cooler long shoots",
                        p.getBoolean(StarlightGlass.KEY_POTATO, false),
                        checked -> p.edit().putBoolean(StarlightGlass.KEY_POTATO, checked).apply());

                addSubmenuToggleRow(ctx, list,
                        "Progress Notification",
                        "Show non-intrusive Android notification bar while upscaling runs",
                        p.getBoolean(StarlightGlass.KEY_LIVE_NOTIF, true),
                        checked -> p.edit().putBoolean(StarlightGlass.KEY_LIVE_NOTIF, checked).apply());
            }
        };
        rebuild.run();
        showDarkCardDialog(ctx, "Photo Upscaling",
                "Automatic post-capture photo upscaling (no viewfinder button, photo only)",
                list, null, null, "Done");
    }

    // ======================== 3. System Status Overlay (HUD) Submenu ========================

    private static void showStatsHudSubmenu(final Context ctx) {
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        SharedPreferences p = StarlightGlass.prefs(ctx);

        addSubmenuToggleRow(ctx, list,
                "Enable System Status Overlay",
                "Top-bezel live telemetry pill over viewfinder (OFF by default)",
                p.getBoolean(StarlightGlass.KEY_STATS_HUD, false),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_STATS_HUD, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "Averaged Multi-Core CPU Temp",
                "Smoothed CPU cluster temperature (\u00b0C, outlier spikes trimmed)",
                p.getBoolean(StarlightGlass.KEY_HUD_CPU_TEMP, true),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_CPU_TEMP, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "Battery / Skin Temp",
                "Real-time battery & chassis thermal reading (\u00b0C)",
                p.getBoolean(StarlightGlass.KEY_HUD_BAT_TEMP, true),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_BAT_TEMP, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "CPU Load %",
                "Live /proc/stat CPU utilization percentage",
                p.getBoolean(StarlightGlass.KEY_HUD_CPU_PCT, true),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_CPU_PCT, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "Adreno GPU Load % & MHz",
                "Reads SELinux-safe KSU GPU stat mirror or kgsl sysfs",
                p.getBoolean(StarlightGlass.KEY_HUD_GPU, true),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_GPU, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "Free RAM (GB)",
                "Available system memory reported by ActivityManager",
                p.getBoolean(StarlightGlass.KEY_HUD_RAM, true),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_RAM, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "Battery % & Charging",
                "Color-coded battery level with charging bolt indicator",
                p.getBoolean(StarlightGlass.KEY_HUD_BAT, true),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_BAT, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        addSubmenuToggleRow(ctx, list,
                "Live UI / Preview FPS",
                "Real-time Choreographer frame pacing readout",
                p.getBoolean(StarlightGlass.KEY_HUD_FPS, false),
                checked -> {
                    p.edit().putBoolean(StarlightGlass.KEY_HUD_FPS, checked).apply();
                    StarlightStatsHud.refresh(ctx);
                    refreshAllSummaries();
                });

        showDarkCardDialog(ctx, "System Status Overlay (HUD)",
                "Pick any combination of system telemetry items to display",
                list, null, null, "Done");
    }

    // ======================== 4. Shutter & UI Sounds Submenu ========================

    private static void showSoundsSubmenu(final Context ctx) {
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                addSubmenuActionRow(ctx, list,
                        "Active Camera Sound Pack",
                        StarlightSounds.packLabel(StarlightSounds.activePack(ctx)),
                        true,
                        () -> showSoundPackDialog(ctx, this));

                addSubmenuActionRow(ctx, list,
                        "Audition Current Pack (UI + Shutter)",
                        "Play a live preview of the selected shutter & UI click",
                        false,
                        () -> {
                            String cur = StarlightSounds.activePack(ctx);
                            if (StarlightSounds.PACK_STOCK.equals(cur)) {
                                StarlightGlass.toast(ctx, "Stock Leica HyperOS 6.4 sound active");
                            } else {
                                StarlightSounds.previewPack(ctx, cur);
                            }
                        });

                addSubmenuToggleRow(ctx, list,
                        "Interactive UI Button Sounds",
                        "Play crisp tactile click on Starlight submenu actions",
                        StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_UI_SOUNDS, false),
                        checked -> {
                            StarlightGlass.prefs(ctx).edit().putBoolean(StarlightGlass.KEY_UI_SOUNDS, checked).apply();
                            if (checked) StarlightSounds.playUiClick(ctx);
                            refreshAllSummaries();
                        });
            }
        };
        rebuild.run();
        showDarkCardDialog(ctx, "Shutter & UI Sounds",
                "Pro acoustic rangefinder, leaf-shutter & studio sound packs",
                list, null, null, "Done");
    }

    // ======================== 5. Performance, GPU & HAL Engine Submenu ========================

    private static void showPerformanceSubmenu(final Context ctx) {
        final LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);

        Runnable rebuild = new Runnable() {
            @Override
            public void run() {
                list.removeAllViews();
                SharedPreferences p = StarlightGlass.prefs(ctx);

                addSubmenuToggleRow(ctx, list,
                        "GPU Hardware Acceleration (Adreno EGL)",
                        "Uses Adreno EGL/GLES acceleration for upscaling & LUT processing",
                        p.getBoolean(StarlightGlass.KEY_HW_ACCEL, true),
                        checked -> {
                            p.edit().putBoolean(StarlightGlass.KEY_HW_ACCEL, checked).apply();
                            refreshAllSummaries();
                        });

                addSubmenuToggleRow(ctx, list,
                        "System Thread & Pipeline Acceleration",
                        "Boosts camera & post-processing thread priority on sm6150",
                        p.getBoolean(StarlightGlass.KEY_SYS_ACCEL, true),
                        checked -> {
                            p.edit().putBoolean(StarlightGlass.KEY_SYS_ACCEL, checked).apply();
                            StarlightGlass.applySystemAccelerationPolicy(ctx);
                            refreshAllSummaries();
                        });

                addSubmenuToggleRow(ctx, list,
                        "Unlock Native Beauty Pipeline",
                        "Keeps Portrait & Photo Beauty sliders unlocked on ColorOS 17 sweet/sweetin",
                        p.getBoolean(StarlightFilterEngine.KEY_BEAUTY_UNLOCK, true),
                        checked -> p.edit().putBoolean(StarlightFilterEngine.KEY_BEAUTY_UNLOCK, checked).apply());

                addSubmenuToggleRow(ctx, list,
                        "Force Starlight GPU 3D-LUT Engine",
                        filterEngineSummary(ctx),
                        p.getBoolean(StarlightFilterEngine.KEY_FORCE_GPU_LUT, false),
                        checked -> {
                            p.edit().putBoolean(StarlightFilterEngine.KEY_FORCE_GPU_LUT, checked).apply();
                            refreshAllSummaries();
                        });

                if (StarlightFilterEngine.isCrashLatched(ctx)) {
                    addSubmenuActionRow(ctx, list,
                            "Reset Native Filter SDK Crash Latch",
                            "Auto-fallback engaged after native fault; tap to retry libMiFilterSDK",
                            true,
                            () -> {
                                StarlightFilterEngine.resetNativeCrashLatch(ctx);
                                StarlightGlass.toast(ctx, "Native Filter SDK latch reset");
                                refreshAllSummaries();
                                this.run();
                            });
                }

                addSubmenuToggleRow(ctx, list,
                        "High-Res Non-ZSL HAL Fix (64/108MP)",
                        "Bypasses FeatureZSL SIGSEGV on ColorOS 17 sm6150 HAL",
                        p.getBoolean(StarlightGlass.KEY_HIRES_GUARD, true),
                        checked -> p.edit().putBoolean(StarlightGlass.KEY_HIRES_GUARD, checked).apply());

                addSubmenuToggleRow(ctx, list,
                        "Experimental MIVI Modes (Moon / Clone / Vlog)",
                        StarlightFeatureCompat.hasMiviVendorLibs()
                                ? "MIUI MIVI libs detected — unlocked automatically"
                                : "Guarded OFF on stock V14 HAL to prevent crashes (reopen camera to apply)",
                        p.getBoolean(StarlightGlass.KEY_EXPERIMENTAL_MIVI_MODES, false),
                        checked -> {
                            p.edit().putBoolean(StarlightGlass.KEY_EXPERIMENTAL_MIVI_MODES, checked).apply();
                            StarlightGlass.toast(ctx, checked
                                    ? "Experimental MIVI modes unlocked (reopen camera)"
                                    : "MIVI modes guarded (reopen camera)");
                        });

                addSubmenuActionRow(ctx, list,
                        "Sensor Profile (sweet / sweetin)",
                        deviceSummary(ctx),
                        false,
                        () -> showDeviceDialog(ctx, this));

                addSubmenuActionRow(ctx, list,
                        "ColorOS 17 Compatibility Diagnostics",
                        "Lenses: " + StarlightFeatureCompat.getCameraTotalNum()
                                + " \u00b7 FeatureParser: " + miui.util.FeatureParser.getLoadedSource(),
                        false,
                        () -> showDiagnosticsDialog(ctx));

                addSubmenuActionRow(ctx, list,
                        "Credits: Starlight (Leica v6.4)",
                        "Pure Stock UI Edition \u00b7 ColorOS 17 \u00b7 sweet / sweetin",
                        false,
                        () -> showCreditsDialog(ctx));
            }
        };
        rebuild.run();
        showDarkCardDialog(ctx, "Performance, GPU & HAL Engine",
                "Hardware acceleration, Beauty/Filter stability & ColorOS 17 HAL controls",
                list, null, null, "Done");
    }

    // ======================== Submenu Row Builders ========================

    private static void addSubmenuToggleRow(final Context ctx, LinearLayout parent,
                                            String title, String subtitle,
                                            boolean initialValue, final ToggleCallback cb) {
        final boolean[] state = {initialValue};
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);

        final LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 11),
                StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 11));
        row.setBackground(StarlightTheme.makeOptionRowBg(ctx, state[0]));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(pal.textPrimary);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        StarlightTheme.applyFont(tvTitle, ctx, true, false);
        textCol.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextColor(pal.textSecondary);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            StarlightTheme.applyFont(tvSub, ctx, false, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = StarlightGlass.dp(ctx, 2);
            textCol.addView(tvSub, slp);
        }

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        tlp.rightMargin = StarlightGlass.dp(ctx, 10);
        row.addView(textCol, tlp);

        final TextView badge = new TextView(ctx);
        badge.setText(state[0] ? "ON" : "OFF");
        badge.setTextColor(state[0] ? pal.onPrimary : pal.textSecondary);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        StarlightTheme.applyFont(badge, ctx, true, true);
        badge.setGravity(Gravity.CENTER);
        badge.setPadding(StarlightGlass.dp(ctx, 10), StarlightGlass.dp(ctx, 4),
                StarlightGlass.dp(ctx, 10), StarlightGlass.dp(ctx, 4));
        badge.setBackground(StarlightTheme.makePillBg(ctx, StarlightGlass.dp(ctx, 10), state[0]));
        row.addView(badge);

        row.setOnClickListener(v -> {
            state[0] = !state[0];
            row.setBackground(StarlightTheme.makeOptionRowBg(ctx, state[0]));
            badge.setText(state[0] ? "ON" : "OFF");
            badge.setTextColor(state[0] ? pal.onPrimary : pal.textSecondary);
            badge.setBackground(StarlightTheme.makePillBg(ctx, StarlightGlass.dp(ctx, 10), state[0]));
            StarlightSounds.playUiClick(ctx);
            if (cb != null) cb.onToggle(state[0]);
        });

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) rlp.topMargin = StarlightGlass.dp(ctx, 8);
        parent.addView(row, rlp);
    }

    private static void addSubmenuActionRow(final Context ctx, LinearLayout parent,
                                            String title, String subtitle, boolean highlight,
                                            final Runnable action) {
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 11),
                StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 11));
        row.setBackground(StarlightTheme.makeOptionRowBg(ctx, highlight));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(pal.textPrimary);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        StarlightTheme.applyFont(tvTitle, ctx, true, false);
        textCol.addView(tvTitle);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextColor(pal.textSecondary);
            tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            StarlightTheme.applyFont(tvSub, ctx, false, false);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = StarlightGlass.dp(ctx, 2);
            textCol.addView(tvSub, slp);
        }

        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView arrow = new TextView(ctx);
        arrow.setText("\u203a");
        arrow.setTextColor(highlight ? StarlightTheme.highlightColor(ctx) : pal.textSecondary);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18.0f);
        StarlightTheme.applyFont(arrow, ctx, true, false);
        row.addView(arrow);

        row.setOnClickListener(v -> {
            StarlightSounds.playUiClick(ctx);
            if (action != null) action.run();
        });

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) rlp.topMargin = StarlightGlass.dp(ctx, 8);
        parent.addView(row, rlp);
    }

    // ======================== Pickers & Sub-Dialogs ========================

    private static void showSoundPackDialog(final Context ctx, final Runnable onChanged) {
        String cur = StarlightSounds.activePack(ctx);
        int checked = 0;
        for (int i = 0; i < StarlightSounds.PACK_KEYS.length; i++) {
            if (StarlightSounds.PACK_KEYS[i].equalsIgnoreCase(cur)) {
                checked = i;
                break;
            }
        }
        showDarkChoiceDialog(ctx, "Shutter & UI Sound Pack",
                "Tap any pack to apply & audition UI Tap + Shutter Click",
                StarlightSounds.PACK_LABELS, checked, idx -> {
                    String key = StarlightSounds.PACK_KEYS[idx];
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_SOUND_PACK, key).apply();
                    StarlightSounds.previewPack(ctx, key);
                    refreshAllSummaries();
                    if (onChanged != null) onChanged.run();
                    StarlightGlass.toast(ctx, "Sound Pack: " + StarlightSounds.PACK_LABELS[idx]);
                });
    }

    private static void showScalePickerDialog(final Context ctx, final Runnable onChanged) {
        final String[] items = {
                "2x (Fast & Clean \u00b7 Recommended)",
                "3x (High Detail \u00b7 Balanced)",
                "4x (Ultra Resolution \u00b7 Heavy)"
        };
        int cur = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2)));
        showDarkChoiceDialog(ctx, "Photo Upscale Factor",
                "Select post-capture scale multiplier",
                items, cur - 2, idx -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_SCALE, idx + 2).apply();
                    refreshAllSummaries();
                    if (onChanged != null) onChanged.run();
                });
    }

    private static void showSharpenDialog(final Context ctx, final Runnable onChanged) {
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
                    if (onChanged != null) onChanged.run();
                }, "Cancel");
    }

    private static void showMax1080pFpsDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "60 FPS (Stock 1080p60 Regular Session)",
                "90 FPS (Smooth High-FPS Push)",
                "120 FPS (Auto High-Speed Session \u00b7 Recommended)"
        };
        final int[] values = {60, 90, 120};
        int cur = StarlightGlass.getTarget1080pMaxFps(ctx);
        int checked = cur >= 120 ? 2 : (cur >= 90 ? 1 : 0);
        showDarkChoiceDialog(ctx, "1080p Max FPS Output",
                "Unlocks beyond stock 60fps on main rear camera via High-Speed Session",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_MAX_1080P_FPS, values[idx]).apply();
                    updatePrefSummary(pref, max1080pFpsSummary(ctx));
                });
    }

    private static void showMax720pFpsDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "60 FPS (Standard 720p60)",
                "120 FPS (High-Speed 720p120)",
                "240 FPS (Max Hardware 720p240 High-Speed)"
        };
        final int[] values = {60, 120, 240};
        int cur = StarlightGlass.getTarget720pMaxFps(ctx);
        int checked = cur >= 240 ? 2 : (cur >= 120 ? 1 : 0);
        showDarkChoiceDialog(ctx, "720p Max FPS Output",
                "Select maximum frame rate target for 720p video recording",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_MAX_720P_FPS, values[idx]).apply();
                    updatePrefSummary(pref, max720pFpsSummary(ctx));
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
            if (vals[i].equalsIgnoreCase(cur)) checked = i;
        }
        showDarkChoiceDialog(ctx, "Video Bitrate Boost Tier",
                "Controls MediaRecorder video encoding floor for 4K / 1080p / 720p",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_VIDEO_BITRATE_TIER, vals[idx]).apply();
                    updatePrefSummary(pref, bitrateTierSummary(ctx));
                });
    }

    private static void showDeviceDialog(final Context ctx, final Runnable onChanged) {
        final String[] labels = {
                "Auto detect (sweet / sweetin \u00b7 sm6150)",
                "sweet (108 MP HM2 \u00b7 Global / Pro Max)",
                "sweetin (64/108 MP \u00b7 India)"
        };
        final String[] vals = {"auto", "sweet", "sweetin"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
        int checked = "sweet".equalsIgnoreCase(cur) ? 1 : ("sweetin".equalsIgnoreCase(cur) ? 2 : 0);
        showDarkChoiceDialog(ctx, "Sensor Profile",
                "Matches Redmi Note 10 Pro / Pro Max sensor calibration",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_DEVICE_PROFILE, vals[idx]).apply();
                    if (onChanged != null) onChanged.run();
                });
    }

    private static void showTransportDialog(final Context ctx, final Runnable onChanged) {
        final String[] labels = {
                "Local LAN Watch Server Only (Recommended)",
                "Online Relay Server (HTTP / HTTPS Push)",
                "Dual (Local LAN + Online Relay)"
        };
        final String[] vals = {"lan", "online", "dual"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        int checked = "online".equalsIgnoreCase(cur) ? 1 : ("dual".equalsIgnoreCase(cur) ? 2 : 0);
        showDarkChoiceDialog(ctx, "Stream Transport",
                "Choose where Camera-Only live frames are broadcast",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_STREAM_TRANSPORT, vals[idx]).apply();
                    if (onChanged != null) onChanged.run();
                });
    }

    private static void showLanConfigDialog(final Context ctx, final Runnable onChanged) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(makeFieldLabel(ctx, "LAN Port (1024-65535)"));
        final EditText portEt = makeDarkInput(ctx, "8080",
                String.valueOf(p.getInt(StarlightGlass.KEY_PORT, 8080)), InputType.TYPE_CLASS_NUMBER);
        box.addView(portEt);

        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.topMargin = StarlightGlass.dp(ctx, 10);

        TextView uLbl = makeFieldLabel(ctx, "Basic Auth Username");
        box.addView(uLbl, sp);
        final EditText userEt = makeDarkInput(ctx, "starlight",
                p.getString(StarlightGlass.KEY_USER, "starlight"), InputType.TYPE_CLASS_TEXT);
        box.addView(userEt);

        TextView pLbl = makeFieldLabel(ctx, "Basic Auth Password");
        box.addView(pLbl, sp);
        final EditText passEt = makeDarkInput(ctx, "password",
                p.getString(StarlightGlass.KEY_PASS, ""),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(passEt);

        showDarkCardDialog(ctx, "Local Watch Server & Login",
                "Watch URL: " + StarlightLiveService.getUrl(ctx),
                box, "Save", () -> {
                    int port = 8080;
                    try {
                        port = Math.max(1024, Math.min(65535, Integer.parseInt(portEt.getText().toString().trim())));
                    } catch (Throwable ignored) {
                    }
                    p.edit()
                            .putInt(StarlightGlass.KEY_PORT, port)
                            .putString(StarlightGlass.KEY_USER, userEt.getText().toString().trim())
                            .putString(StarlightGlass.KEY_PASS, passEt.getText().toString())
                            .apply();
                    StarlightLiveService.syncLiveSettings(ctx);
                    refreshAllSummaries();
                    if (onChanged != null) onChanged.run();
                }, "Cancel");
    }

    private static void showOnlineConfigDialog(final Context ctx, final Runnable onChanged) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);

        box.addView(makeFieldLabel(ctx, "HTTP / HTTPS JPEG Push URL"));
        final EditText urlEt = makeDarkInput(ctx, "https://your-server/ingest",
                p.getString(StarlightGlass.KEY_ONLINE_URL, ""), InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(urlEt);

        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.topMargin = StarlightGlass.dp(ctx, 10);
        box.addView(makeFieldLabel(ctx, "Stream Key (Optional)"), sp);
        final EditText keyEt = makeDarkInput(ctx, "X-Stream-Key",
                p.getString(StarlightGlass.KEY_ONLINE_KEY, ""), InputType.TYPE_CLASS_TEXT);
        box.addView(keyEt);

        showDarkCardDialog(ctx, "Online Relay Server",
                "Optional remote HTTP/HTTPS JPEG push relay when Online or Dual transport is selected",
                box, "Save", () -> {
                    String entered = urlEt.getText().toString().trim();
                    if (!entered.isEmpty() && !StarlightLiveService.isValidOnlineRelayUrl(entered)) {
                        StarlightGlass.toast(ctx, "Use an http:// or https:// JPEG push URL");
                    }
                    p.edit()
                            .putString(StarlightGlass.KEY_ONLINE_URL, entered)
                            .putString(StarlightGlass.KEY_ONLINE_KEY, keyEt.getText().toString().trim())
                            .apply();
                    StarlightLiveService.syncLiveSettings(ctx);
                    if (onChanged != null) onChanged.run();
                }, "Cancel");
    }

    private static void showQualityDialog(final Context ctx, final Runnable onChanged) {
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
            if (vals[i].equalsIgnoreCase(cur)) checked = i;
        }
        showDarkChoiceDialog(ctx, "Stream Quality & Frame Rate",
                "Controls MJPEG watch server resolution and frame pacing",
                labels, checked, idx -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_STREAM_QUALITY, vals[idx]).apply();
                    if (onChanged != null) onChanged.run();
                });
    }

    private static void showDiagnosticsDialog(final Context ctx) {
        File logFile = StarlightLogger.getLogFile();
        String path = logFile == null ? "unavailable" : logFile.getAbsolutePath();
        String body = "Base: Xiaomi Leica Camera v6.4 HyperOS (Pure Stock UI)\n"
                + "Target: Redmi Note 10 Pro / Pro Max (sweet / sweetin \u00b7 ColorOS 17)\n"
                + "Detected Cameras: " + StarlightFeatureCompat.getCameraTotalNum()
                + " (" + StarlightFeatureCompat.getDetectedCameraSummary() + ")\n"
                + "MIUI Feature XML: " + StarlightFeatureCompat.getDeviceFeaturesStatus() + "\n"
                + "GPU Accel: " + (StarlightGlass.isGpuAccelEnabled(ctx) ? "ON" : "OFF")
                + " \u00b7 Sys Accel: " + (StarlightGlass.isSysAccelEnabled(ctx) ? "ON" : "OFF") + "\n"
                + "Filter LUT Engine: " + (StarlightFilterEngine.isGpuFallbackActive(ctx) ? "GPU 3D-LUT Active" : "Native ARGB_8888 Guarded") + "\n"
                + "Video Targets: 4K" + (StarlightGlass.is4k60Unlocked(ctx) ? "60" : "30")
                + " / 1080p" + StarlightGlass.getTarget1080pMaxFps(ctx)
                + " / 720p" + StarlightGlass.getTarget720pMaxFps(ctx) + "\n"
                + "HAL Telemetry: " + StarlightHalGuard.getTelemetrySummary() + "\n"
                + "Compat Bypasses: " + StarlightFeatureCompat.getBypassTelemetrySummary() + "\n"
                + "Log File: " + path;

        TextView tv = new TextView(ctx);
        tv.setText(body);
        tv.setTextColor(StarlightTheme.palette(ctx).textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        StarlightTheme.applyFont(tv, ctx, false, false);
        showDarkCardDialog(ctx, "Starlight Leica 6.4 Diagnostics",
                "Live ColorOS 17 HAL, FeatureLoader & Sensor status",
                tv, "Copy Log Path", () -> {
                    StarlightGlass.copyToClipboard(ctx, path);
                    StarlightGlass.toast(ctx, "Copied log path");
                }, "Close");
    }

    private static void showCreditsDialog(final Context ctx) {
        TextView tv = new TextView(ctx);
        tv.setText("Starlight Leica Camera v6.4 HyperOS Port\n"
                + "ColorOS 17 / Android 17 \u00b7 Redmi Note 10 Pro / Pro Max (sweet / sweetin)\n\n"
                + "100% Pure Stock Leica UI & Themes with full ColorOS 17 mode restoration, "
                + "aux lens mapping, Beauty & Filter fixes, 720p/1080p/4K high-FPS video, "
                + "customizable System Status HUD, post-capture Photo Upscaling, pro shutter "
                + "sound packs, and Camera-Only Live Stream & Assist Cam watch server.\n\n"
                + "Credits: Starlight");
        tv.setTextColor(StarlightTheme.palette(ctx).textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.0f);
        StarlightTheme.applyFont(tv, ctx, false, false);
        showDarkCardDialog(ctx, "Credits: Starlight",
                "Starlight Leica Camera v6.4 \u00b7 ColorOS 17",
                tv, null, null, "Close");
    }

    // ======================== Formatting Helpers ========================

    private static String filterEngineSummary(Context ctx) {
        if (StarlightFilterEngine.isCrashLatched(ctx)) {
            return "Active (auto-engaged after Android 17 libMiFilterSDK fault)";
        }
        return "Bypass native libMiFilterSDK & apply Starlight 3D-LUT directly";
    }

    private static String scaleSummary(Context ctx) {
        int scale = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2)));
        return scale + "x Post-Capture Super-Resolution";
    }

    private static String sharpenSummary(Context ctx) {
        float s = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        return String.format(Locale.US, "%.2f (luma-only natural edge detail)", s);
    }

    private static String max1080pFpsSummary(Context ctx) {
        int fps = StarlightGlass.getTarget1080pMaxFps(ctx);
        if (fps >= 120) return "120 FPS (Auto High-Speed Session \u00b7 Main Lens)";
        if (fps >= 90) return "90 FPS (High-FPS Push)";
        return "60 FPS (Stock 1080p60 Regular Session)";
    }

    private static String max720pFpsSummary(Context ctx) {
        int fps = StarlightGlass.getTarget720pMaxFps(ctx);
        if (fps >= 240) return "240 FPS (Max Hardware 720p240 High-Speed)";
        if (fps >= 120) return "120 FPS (High-Speed 720p120)";
        return "60 FPS (Standard 720p60)";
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
        if ("online".equalsIgnoreCase(t)) return "Online Relay Server (HTTP / HTTPS Push)";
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
        return (url == null || url.trim().isEmpty()) ? "Not configured (tap to set URL)" : url.trim();
    }

    private static String qualitySummary(Context ctx) {
        String q = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_QUALITY, "720p15");
        if ("1080p24".equals(q)) return "1080p \u00b7 24 FPS (High Clarity)";
        if ("720p24".equals(q)) return "720p \u00b7 24 FPS (Smooth LAN)";
        if ("540p15".equals(q)) return "540p \u00b7 15 FPS (Low Bandwidth)";
        return "720p \u00b7 15 FPS (Balanced)";
    }

    // ======================== Native Dark Dialog & Preference Plumbing ========================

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
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f);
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
                            StarlightGlass.refreshToolbarVisuals();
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
}
