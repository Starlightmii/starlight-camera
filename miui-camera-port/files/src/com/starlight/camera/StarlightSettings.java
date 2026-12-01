package com.starlight.camera;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.util.Log;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.lang.reflect.Proxy;
import java.util.Locale;

/**
 * Native MIUI Main Camera Settings injector for Starlight MIUI Camera 6.1 (Compat19).
 * Uses PreferenceScreen.getContext() so every injected row inherits MIUI's exact Settings theme
 * and never triggers missing-attribute crashes.
 * Credits: Starlight.
 */
final class StarlightSettings {
    private static final String TAG = "StarlightSettings";

    private interface PrefClickAction {
        void onClick(Object pref);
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
            StarlightSounds.init(prefCtx);
            if (invokeFindPreference(screen, "starlight_category_upscale") != null) {
                return;
            }

            final Context uiCtx = prefCtx;
            final Context dlgCtx = dialogCtx;
            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> checkCls = Class.forName("androidx.preference.CheckBoxPreference");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            // 1. StarUpscale, GPU & System Acceleration
            Object catUp = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_upscale", "Starlight \u00b7 StarUpscale & GPU");
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO,
                    "Auto StarUpscale (Photo)", "Deterministic 2x-4x GPU/Lanczos3 photo SR", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_AUTO_VIDEO,
                    "Auto Video SR", "2-pass GL hardware MediaCodec video enhancement", false);
            addActionPref(catUp, uiCtx, prefCls, "sl_scale_picker",
                    "Upscale Factor", scaleSummary(uiCtx), pref -> showScalePickerDialog(dlgCtx, pref));
            addActionPref(catUp, uiCtx, prefCls, "sl_sharpen_slider",
                    "Edge Sharpen Strength", sharpenSummary(uiCtx), pref -> showSharpenDialog(dlgCtx, pref));
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_HW_ACCEL,
                    "GPU Hardware Acceleration (EGL)", "Adreno 618 EGL/GLES tiled SR shader with Lanczos3 fallback", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SYS_ACCEL,
                    "System Thread Acceleration", "Boosts upscaling & camera pipeline thread priority", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_LIVE_NOTIF,
                    "Live Upscaling Notification", "Shows live Android progress bar + glass ring while processing", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_COLOR_PROFILE,
                    "Starlight Colour Science", "Tensei colour matrix + calibrated edge unsharp", true);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_POTATO,
                    "Potato Thermal Mode", "Caps 16MP / 2x photo & 0.25 sharpen for cooler runs", false);
            addCheckPref(catUp, uiCtx, checkCls, prefCls, StarlightGlass.KEY_DELETE_ORIG,
                    "Delete Original After Upscale", "Deletes source only after verified MediaStore save", false);

            // 2. ColorOS 17 Liquid Glass, Stats HUD & Anime Sounds
            Object catGlass = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_glass", "Starlight \u00b7 ColorOS 17 Glass, HUD & Anime Audio");
            addActionPref(catGlass, uiCtx, prefCls, "sl_sound_pack",
                    "Anime UI & Shutter Sound Pack", soundPackSummary(uiCtx), pref -> showSoundPackDialog(dlgCtx, pref));
            addCheckPref(catGlass, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UI_SOUNDS,
                    "Anime UI Button Sounds", "Play crisp anime chimes on Starlight glass taps", true);
            addCheckPref(catGlass, uiCtx, checkCls, prefCls, StarlightGlass.KEY_STATS_HUD,
                    "System Stats HUD (GCam Style)", "Live CPU thermal \u00b0C, RAM, GPU/EGL state, mode & FPS pill", true);
            addActionPref(catGlass, uiCtx, prefCls, "sl_glass_intensity",
                    "Liquid Glass Intensity", glassSummary(uiCtx), pref -> showGlassIntensityDialog(dlgCtx, pref));
            addCheckPref(catGlass, uiCtx, checkCls, prefCls, StarlightGlass.KEY_COUNTER_GLOW,
                    "Luminous Counter Glow", "Touch-reactive specular refraction halo on glass buttons", true);
            addCheckPref(catGlass, uiCtx, checkCls, prefCls, StarlightGlass.KEY_SPRING_MOTION,
                    "Fluid Spring Motion", "ColorOS 17 damped elastic overshoot animations", true);

            // 3. sweet / sweetin Video FPS & Hardware Unlocks
            Object catVideo = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_video_unlock", "Starlight \u00b7 sweet / sweetin Video & Hardware");
            addCheckPref(catVideo, uiCtx, checkCls, prefCls, StarlightGlass.KEY_UNLOCK_4K60,
                    "Unlock 4K 60fps Video", "Enables 4K UHD 60fps in Video quality picker (sm6150 HAL)", true);
            addActionPref(catVideo, uiCtx, prefCls, "sl_1080p_max_fps",
                    "1080p Max FPS / High-Speed Target", maxFpsSummary(uiCtx), pref -> showMaxFpsDialog(dlgCtx, pref));
            addActionPref(catVideo, uiCtx, prefCls, "sl_device_profile",
                    "Sensor Profile (sweet / sweetin)", deviceSummary(uiCtx), pref -> showDeviceDialog(dlgCtx, pref));
            addCheckPref(catVideo, uiCtx, checkCls, prefCls, StarlightGlass.KEY_VIDEO_FOV,
                    "Video 1x FOV Alignment", "Aligns video 1x crop & stabilization with Oplus HAL", true);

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

            // 5. Diagnostics & Credits
            Object catDev = createCategory(screen, catCls, prefCls, uiCtx,
                    "starlight_category_device", "Starlight \u00b7 Diagnostics & Credits");
            addActionPref(catDev, uiCtx, prefCls, "sl_open_diagnostics",
                    "MiuiCameraDebug Diagnostics", "View logs, copy/export report, run self-test", pref -> openDiagnostics(dlgCtx));
            addActionPref(catDev, uiCtx, prefCls, "sl_credits",
                    "Starlight MIUI Camera 6.1 \u00b7 ColorOS 17",
                    "Credits: Starlight \u00b7 compat19 (vc 1502307085) \u00b7 " + StarlightLiveService.getUrl(uiCtx),
                    pref -> {
                        StarlightGlass.copyToClipboard(dlgCtx, StarlightLiveService.getUrl(uiCtx));
                        StarlightGlass.toast(dlgCtx, "Copied Live URL \u00b7 Credits: Starlight");
                    });
        } catch (Throwable t) {
            Log.w(TAG, "inject failed: " + t.getMessage());
        }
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
            Log.w(TAG, "addCheckPref " + key + ": " + t.getMessage());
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
            Log.w(TAG, "addActionPref " + key + ": " + t.getMessage());
        }
    }

    private static String scaleSummary(Context ctx) {
        int sc = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2)));
        return sc + "x deterministic GPU/Lanczos3 upscale (max " + (sc >= 3 ? "40 MP" : "24 MP") + ")";
    }

    private static String sharpenSummary(Context ctx) {
        float sh = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        return String.format(Locale.US, "%.2f calibrated edge-gated unsharp (default 0.45)", sh);
    }

    private static String soundPackSummary(Context ctx) {
        return StarlightSounds.packLabel(StarlightSounds.activePack(ctx)) + " \u00b7 Tap to change & preview";
    }

    private static String glassSummary(Context ctx) {
        int pct = Math.round(StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_GLASS, 0.85f) * 100f);
        return pct + "% ColorOS 17 Living Flow translucency";
    }

    private static String maxFpsSummary(Context ctx) {
        int fps = StarlightGlass.getTarget1080pMaxFps(ctx);
        if (fps >= 156) return "156fps+ Extreme HAL Push (1080p120 + HFR ceiling)";
        if (fps >= 120) return "120fps High-Speed (Spectra 350 native 1080p120)";
        return "60fps Standard High-FPS (1080p60)";
    }

    private static String transportSummary(Context ctx) {
        String tr = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        if ("online".equalsIgnoreCase(tr)) return "Online Server Only (RTMP / HTTP Push)";
        if ("dual".equalsIgnoreCase(tr)) return "Dual Mode (Local LAN + Online Relay)";
        return "Local LAN Only (" + StarlightLiveService.getUrl(ctx) + ")";
    }

    private static String lanSummary(Context ctx) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        int port = p.getInt(StarlightGlass.KEY_PORT, 8080);
        boolean auth = p.getBoolean(StarlightGlass.KEY_AUTH, false);
        String user = p.getString(StarlightGlass.KEY_USER, "starlight");
        return "http://" + StarlightLiveService.localIp() + ":" + port + "/ \u00b7 "
                + (auth ? ("Auth: " + user) : "Open access (no password)");
    }

    private static String onlineSummary(Context ctx) {
        String url = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_ONLINE_URL, "").trim();
        return url.isEmpty() ? "Tap to set RTMP / HTTP push URL & stream key" : url;
    }

    private static String qualitySummary(Context ctx) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        return p.getString(StarlightGlass.KEY_STREAM_QUALITY, "720p") + " \u00b7 "
                + p.getInt(StarlightGlass.KEY_STREAM_FPS, 15) + " FPS";
    }

    private static String deviceSummary(Context ctx) {
        String dev = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
        if ("sweet".equalsIgnoreCase(dev)) return "sweet \u00b7 108 MP HM2 (Snapdragon 732G)";
        if ("sweetin".equalsIgnoreCase(dev)) return "sweetin \u00b7 64 MP GW3 / 108 MP Pro Max";
        return "Auto detect (sweet 108 MP / sweetin 64 MP)";
    }

    private static void showSoundPackDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Sakura Chime (Anime Wind Bell)",
                "Cyber Mecha (Anime HUD Servo)",
                "Crystal (ColorOS Glass Harp)",
                "Stock MIUI Camera"
        };
        final String[] vals = {
                StarlightSounds.PACK_SAKURA,
                StarlightSounds.PACK_MECHA,
                StarlightSounds.PACK_CRYSTAL,
                StarlightSounds.PACK_STOCK
        };
        String cur = StarlightSounds.activePack(ctx);
        int idx = 0;
        for (int i = 0; i < vals.length; i++) {
            if (vals[i].equalsIgnoreCase(cur)) {
                idx = i;
                break;
            }
        }
        new AlertDialog.Builder(ctx)
                .setTitle("Anime UI & Shutter Sound Pack")
                .setSingleChoiceItems(labels, idx, (d, which) -> {
                    String chosen = vals[which];
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_SOUND_PACK, chosen).apply();
                    updatePrefSummary(pref, soundPackSummary(ctx));
                    StarlightSounds.previewPack(ctx, chosen);
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showMaxFpsDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "60 FPS (Stable 1080p60)",
                "120 FPS (Spectra 350 1080p120 HFR)",
                "156+ FPS (Extreme HAL Push · 120/240fps unlock)"
        };
        final int[] vals = {60, 120, 156};
        int cur = StarlightGlass.getTarget1080pMaxFps(ctx);
        int idx = cur >= 156 ? 2 : (cur >= 120 ? 1 : 0);
        new AlertDialog.Builder(ctx)
                .setTitle("1080p Max FPS Target (sweet / sweetin)")
                .setSingleChoiceItems(labels, idx, (d, which) -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_MAX_1080P_FPS, vals[which]).apply();
                    updatePrefSummary(pref, maxFpsSummary(ctx));
                    StarlightStatsHud.refresh(ctx);
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showScalePickerDialog(final Context ctx, final Object pref) {
        final String[] labels = {"2x (24 MP cap)", "3x (40 MP cap)", "4x (40 MP cap)"};
        final int[] vals = {2, 3, 4};
        int cur = Math.max(2, Math.min(4, StarlightGlass.prefs(ctx).getInt(StarlightGlass.KEY_SCALE, 2))) - 2;
        new AlertDialog.Builder(ctx)
                .setTitle("StarUpscale Factor")
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    StarlightGlass.prefs(ctx).edit().putInt(StarlightGlass.KEY_SCALE, vals[which]).apply();
                    updatePrefSummary(pref, scaleSummary(ctx));
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showSharpenDialog(final Context ctx, final Object pref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 8));
        final float initial = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_SHARPEN, 0.45f);
        final TextView label = new TextView(ctx);
        label.setText(String.format(Locale.US, "Sharpen: %.2f (recommended 0.45)", initial));
        box.addView(label);
        final SeekBar bar = new SeekBar(ctx);
        bar.setMax(90);
        bar.setProgress(Math.max(0, Math.min(90, Math.round((initial - 0.10f) * 100f))));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                label.setText(String.format(Locale.US, "Sharpen: %.2f (recommended 0.45)", 0.10f + p / 100f));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(bar);
        new AlertDialog.Builder(ctx)
                .setTitle("Edge Sharpen Strength")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    float val = 0.10f + bar.getProgress() / 100f;
                    StarlightGlass.prefs(ctx).edit().putFloat(StarlightGlass.KEY_SHARPEN, val).apply();
                    updatePrefSummary(pref, sharpenSummary(ctx));
                })
                .setNeutralButton("Reset 0.45", (d, w) -> {
                    StarlightGlass.prefs(ctx).edit().putFloat(StarlightGlass.KEY_SHARPEN, 0.45f).apply();
                    updatePrefSummary(pref, sharpenSummary(ctx));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showGlassIntensityDialog(final Context ctx, final Object pref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 14), StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 8));
        final float initial = StarlightGlass.prefs(ctx).getFloat(StarlightGlass.KEY_GLASS, 0.85f);
        final TextView label = new TextView(ctx);
        label.setText("Liquid Glass Intensity: " + Math.round(initial * 100f) + "%");
        box.addView(label);
        final SeekBar bar = new SeekBar(ctx);
        bar.setMax(85);
        bar.setProgress(Math.max(0, Math.min(85, Math.round(initial * 100f) - 35)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean u) {
                label.setText("Liquid Glass Intensity: " + (35 + p) + "%");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        box.addView(bar);
        new AlertDialog.Builder(ctx)
                .setTitle("ColorOS 17 Liquid Glass")
                .setView(box)
                .setPositiveButton("Apply", (d, w) -> {
                    float val = (35 + bar.getProgress()) / 100f;
                    StarlightGlass.prefs(ctx).edit().putFloat(StarlightGlass.KEY_GLASS, val).apply();
                    StarlightGlass.applyGlassIntensity(ctx);
                    updatePrefSummary(pref, glassSummary(ctx));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showTransportDialog(final Context ctx, final Object pref) {
        final String[] labels = {"Local LAN Only", "Online Server (RTMP/HTTP)", "Dual (LAN + Online)"};
        final String[] vals = {"lan", "online", "dual"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        int idx = "online".equalsIgnoreCase(cur) ? 1 : ("dual".equalsIgnoreCase(cur) ? 2 : 0);
        new AlertDialog.Builder(ctx)
                .setTitle("Live Stream Transport")
                .setSingleChoiceItems(labels, idx, (d, which) -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_STREAM_TRANSPORT, vals[which]).apply();
                    updatePrefSummary(pref, transportSummary(ctx));
                    StarlightGlass.refreshLiveHud();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showLanConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 12), StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 8));
        final EditText portEd = new EditText(ctx);
        portEd.setHint("Port (1024-65535, default 8080)");
        portEd.setInputType(InputType.TYPE_CLASS_NUMBER);
        portEd.setText(String.valueOf(p.getInt(StarlightGlass.KEY_PORT, 8080)));
        final EditText userEd = new EditText(ctx);
        userEd.setHint("Username (optional)");
        userEd.setText(p.getString(StarlightGlass.KEY_USER, "starlight"));
        final EditText passEd = new EditText(ctx);
        passEd.setHint("Password (leave blank for open access)");
        passEd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passEd.setText(p.getString(StarlightGlass.KEY_PASS, ""));
        box.addView(portEd);
        box.addView(userEd);
        box.addView(passEd);
        new AlertDialog.Builder(ctx)
                .setTitle("Local LAN Server & Security")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    int port = 8080;
                    try {
                        port = Math.max(1024, Math.min(65535, Integer.parseInt(portEd.getText().toString().trim())));
                    } catch (Throwable ignored) {
                    }
                    String user = userEd.getText().toString().trim();
                    String pass = passEd.getText().toString();
                    StarlightGlass.prefs(ctx).edit()
                            .putInt(StarlightGlass.KEY_PORT, port)
                            .putString(StarlightGlass.KEY_USER, user.isEmpty() ? "starlight" : user)
                            .putString(StarlightGlass.KEY_PASS, pass)
                            .putBoolean(StarlightGlass.KEY_AUTH, !pass.isEmpty())
                            .apply();
                    updatePrefSummary(pref, lanSummary(ctx));
                    StarlightGlass.refreshLiveHud();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showOnlineConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences p = StarlightGlass.prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 12), StarlightGlass.dp(ctx, 20), StarlightGlass.dp(ctx, 8));
        final EditText urlEd = new EditText(ctx);
        urlEd.setHint("rtmp://a.rtmp.youtube.com/live2 or https://...");
        urlEd.setText(p.getString(StarlightGlass.KEY_ONLINE_URL, ""));
        final EditText keyEd = new EditText(ctx);
        keyEd.setHint("Stream Key (optional)");
        keyEd.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyEd.setText(p.getString(StarlightGlass.KEY_ONLINE_KEY, ""));
        box.addView(urlEd);
        box.addView(keyEd);
        new AlertDialog.Builder(ctx)
                .setTitle("Online Server (RTMP / HTTP Push)")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    StarlightGlass.prefs(ctx).edit()
                            .putString(StarlightGlass.KEY_ONLINE_URL, urlEd.getText().toString().trim())
                            .putString(StarlightGlass.KEY_ONLINE_KEY, keyEd.getText().toString().trim())
                            .apply();
                    updatePrefSummary(pref, onlineSummary(ctx));
                    StarlightGlass.refreshLiveHud();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showQualityDialog(final Context ctx, final Object pref) {
        final String[] labels = {"480p \u00b7 12 FPS (Low Bandwidth)", "720p \u00b7 15 FPS (Balanced)",
                "720p \u00b7 24 FPS (Smooth)", "1080p \u00b7 24 FPS (High Detail)"};
        final String[] quals = {"480p", "720p", "720p", "1080p"};
        final int[] fpsVals = {12, 15, 24, 24};
        new AlertDialog.Builder(ctx)
                .setTitle("Live Stream Quality")
                .setItems(labels, (d, which) -> {
                    StarlightGlass.prefs(ctx).edit()
                            .putString(StarlightGlass.KEY_STREAM_QUALITY, quals[which])
                            .putInt(StarlightGlass.KEY_STREAM_FPS, fpsVals[which])
                            .apply();
                    updatePrefSummary(pref, qualitySummary(ctx));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showDeviceDialog(final Context ctx, final Object pref) {
        final String[] labels = {
                "Auto (sweet / sweetin)",
                "sweet (Redmi Note 10 Pro \u00b7 108 MP HM2)",
                "sweetin (Redmi Note 10 Pro India \u00b7 64 MP GW3)"
        };
        final String[] vals = {"auto", "sweet", "sweetin"};
        String cur = StarlightGlass.prefs(ctx).getString(StarlightGlass.KEY_DEVICE_PROFILE, "auto");
        int idx = "sweet".equalsIgnoreCase(cur) ? 1 : ("sweetin".equalsIgnoreCase(cur) ? 2 : 0);
        new AlertDialog.Builder(ctx)
                .setTitle("Device Sensor Profile")
                .setSingleChoiceItems(labels, idx, (d, which) -> {
                    StarlightGlass.prefs(ctx).edit().putString(StarlightGlass.KEY_DEVICE_PROFILE, vals[which]).apply();
                    updatePrefSummary(pref, deviceSummary(ctx));
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void openDiagnostics(Context ctx) {
        try {
            Class<?> diag = Class.forName("com.starlight.camera.debug.CameraDiagnostics");
            diag.getMethod("showDialog", Context.class).invoke(null, ctx);
        } catch (Throwable t) {
            StarlightGlass.toast(ctx, "MiuiCameraDebug: " + t.getMessage());
        }
    }
}
