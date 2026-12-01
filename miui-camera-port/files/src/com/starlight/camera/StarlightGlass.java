package com.starlight.camera;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Native MIUI Camera 6.1 + ColorOS 17 "Living Flow" Liquid Soft Glass integration.
 *
 * ZERO floating viewfinder rails:
 * - Photo & picture modes: compact Star (✦) StarUpscale button anchored in the top bar
 *   directly beside the Leica effects indicator (Tap = ON/OFF, Hold = upscale last photo).
 * - Video modes: compact SR toggle injected inside the native Video submenu
 *   (Tap = ON/OFF, Hold = enhance last recorded video).
 * - Live Stream mode: repurposed from MIUI Assist Cam / Friend mode inside the Modes drawer
 *   with a native top broadcast pill (no floating popup dialogs).
 * - Main Camera Settings: all Starlight SR, Liquid Glass, Live Stream (LAN + Online),
 *   and sweet/sweetin options injected directly into MIUI Camera's Main Settings screen.
 *
 * Credits: Starlight.
 */
public final class StarlightGlass {
    private static final String TAG = "StarlightGlass";
    public static final String PREFS = "starlight_glass";

    // Unified Starlight Preferences (controlled from Main Camera Settings)
    public static final String KEY_AUTO = "auto_upscale";
    public static final String KEY_AUTO_VIDEO = "auto_upscale_video";
    public static final String KEY_SCALE = "upscale_scale";
    public static final String KEY_SHARPEN = "upscale_sharpen";
    public static final String KEY_POTATO = "potato_mode";
    public static final String KEY_HW_ACCEL = "hw_accel";
    public static final String KEY_DELETE_ORIG = "delete_original";
    public static final String KEY_COLOR_PROFILE = "starlight_color_profile";

    public static final String KEY_GLASS = "glass_intensity";
    public static final String KEY_COUNTER_GLOW = "luminous_counter_glow";
    public static final String KEY_SPRING_MOTION = "fluid_spring_motion";

    public static final String KEY_STREAM_TRANSPORT = "live_transport"; // lan | online | dual
    public static final String KEY_PORT = "live_port";
    public static final String KEY_AUTH = "live_auth";
    public static final String KEY_USER = "live_user";
    public static final String KEY_PASS = "live_pass";
    public static final String KEY_ONLINE_URL = "live_online_url";
    public static final String KEY_ONLINE_KEY = "live_online_key";
    public static final String KEY_STREAM_QUALITY = "live_quality";
    public static final String KEY_STREAM_FPS = "live_fps";
    public static final String KEY_REMOTE_API = "live_remote_api";

    public static final String KEY_LEICA_STYLE = "leica_style";
    public static final String KEY_DEVICE_PROFILE = "device_profile";
    public static final String KEY_VIDEO_FOV = "video_fov_align";

    // MIUI Camera 6.1 mode IDs (standard Capture/Video/Friend-AssistCam)
    public static final int MODE_CAPTURE = 163;
    public static final int MODE_VIDEO = 162;
    public static final int MODE_PORTRAIT = 171;
    public static final int MODE_NIGHT = 173;
    public static final int MODE_ULTRA_PIXEL = 175;
    public static final int MODE_SUPER_MOON = 188;
    public static final int MODE_MOVIE = 211;
    public static final int MODE_PRO = 167;
    public static final int MODE_STREET = 225;
    public static final int MODE_ASSIST_CAM_FRIEND = 226;

    private static final int REQ_LIVE = 0x5A17;
    private static final int ACCENT_CYAN = 0xFF7CE0FF;
    private static final int ACCENT_LEICA = 0xFFE53935;
    private static final int TEXT = 0xFFF2F7FC;
    private static final int TEXT_DIM = 0xB39CB0C4;

    private static WeakReference<Activity> sActivity;
    private static Context sAppContext;
    private static Handler sMain;
    private static TextView sPhotoStarButton;
    private static TextView sVideoSrButton;
    private static LinearLayout sLiveModeBar;
    private static TextView sLiveModeStatus;
    private static TextView sLiveToggleButton;
    private static TextView sStatusPill;
    private static View sProgressTrack;
    private static View sProgressFill;
    private static Runnable sHideStatus;
    private static ContentObserver sPhotoObserver;
    private static ContentObserver sVideoObserver;
    private static boolean sObserversRegistered;
    private static Runnable sAutoPhotoRunnable;
    private static Runnable sAutoVideoRunnable;
    private static volatile int sCurrentModeId = MODE_CAPTURE;
    private static final List<GlassDrawable> sActiveGlassDrawables = new ArrayList<>();

    private StarlightGlass() {
    }

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Activity currentActivity() {
        return sActivity == null ? null : sActivity.get();
    }

    static String currentModeName() {
        if (isLiveMode(sCurrentModeId)) return "Live Stream";
        if (isVideoMode(sCurrentModeId)) return "Video";
        if (sCurrentModeId == MODE_PORTRAIT) return "Portrait";
        if (sCurrentModeId == MODE_NIGHT) return "Night";
        if (sCurrentModeId == MODE_ULTRA_PIXEL) return "Ultra HD";
        if (sCurrentModeId == MODE_SUPER_MOON) return "Supermoon";
        return "Photo";
    }

    public static void install(Activity activity) {
        if (activity == null || !"com.android.camera.Camera".equals(activity.getClass().getName())) {
            return;
        }
        sActivity = new WeakReference<>(activity);
        sAppContext = activity.getApplicationContext();
        sMain = new Handler(Looper.getMainLooper());
        registerMediaObservers(sAppContext);
        activity.getWindow().getDecorView().post(new Runnable() {
            @Override
            public void run() {
                Activity current = currentActivity();
                if (current != null && !current.isFinishing()) {
                    attachNativeControls(current);
                    applyModeVisibility(sCurrentModeId);
                }
            }
        });
    }

    /**
     * Hooked from ActivityBase.onDestroy to cleanly release MediaStore observers and view refs.
     */
    public static void onDestroy(Activity activity) {
        if (activity == null) {
            return;
        }
        Activity current = currentActivity();
        if (current != null && current != activity) {
            return;
        }
        unregisterMediaObservers(sAppContext);
        sActiveGlassDrawables.clear();
        sPhotoStarButton = null;
        sVideoSrButton = null;
        sLiveModeBar = null;
        sLiveModeStatus = null;
        sLiveToggleButton = null;
        sStatusPill = null;
        sProgressTrack = null;
        sProgressFill = null;
        sActivity = null;
    }

    /**
     * Hooked when MIUI Camera switches modes (Photo, Video, Portrait, Assist Cam/Friend, etc.).
     */
    public static void onModeChanged(final Activity activity, final int modeId) {
        sCurrentModeId = modeId;
        if (sMain == null) {
            return;
        }
        sMain.post(new Runnable() {
            @Override
            public void run() {
                Activity act = activity != null ? activity : currentActivity();
                if (act != null && !act.isFinishing()) {
                    attachNativeControls(act);
                    applyModeVisibility(modeId);
                    if (isLiveMode(modeId)) {
                        status("Starlight Live mode · Assist Cam API ready");
                    }
                }
            }
        });
    }

    /**
     * Direct entry point invoked when MIUI Camera's repurposed Assist Cam / Friend mode is selected.
     */
    public static void openLiveMode(Activity activity) {
        onModeChanged(activity, MODE_ASSIST_CAM_FRIEND);
    }

    /**
     * Fixed onActivityResult: properly reports permission denial even when Intent data is null.
     */
    public static void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_LIVE) {
            return;
        }
        Activity activity = currentActivity();
        if (activity == null) {
            return;
        }
        if (resultCode == Activity.RESULT_OK && data != null) {
            StarlightLiveService.start(activity, resultCode, data);
            status("Live stream starting...");
            refreshLiveHud();
        } else {
            status("Screen capture permission denied");
            toast(activity, "Screen capture permission denied");
        }
    }

    /**
     * Injects complete Starlight settings directly into MIUI Camera's Main Settings
     * PreferenceFragment (CameraCommonPreferenceFragment / CameraPreferenceFragment) using
     * MIUI Camera's native androidx.preference.CheckBoxPreference & Preference classes.
     */
    public static void injectMainSettings(Object preferenceFragment) {
        if (preferenceFragment == null) {
            return;
        }
        try {
            Object screen = null;
            try {
                screen = preferenceFragment.getClass().getMethod("getPreferenceScreen").invoke(preferenceFragment);
            } catch (Throwable ignored) {
            }
            if (screen == null) {
                java.lang.reflect.Field f = findField(preferenceFragment.getClass(), "q");
                if (f != null) {
                    screen = f.get(preferenceFragment);
                }
            }
            injectMainSettings(preferenceFragment, screen);
        } catch (Throwable t) {
            Log.w(TAG, "injectMainSettings(1): " + t.getMessage());
        }
    }

    public static void injectMainSettings(Object preferenceFragment, Object screen) {
        if (preferenceFragment == null || screen == null) {
            return;
        }
        try {
            Context ctx = null;
            try {
                ctx = (Context) preferenceFragment.getClass().getMethod("requireActivity").invoke(preferenceFragment);
            } catch (Throwable ignored) {
            }
            if (ctx == null) {
                try {
                    ctx = (Context) preferenceFragment.getClass().getMethod("getContext").invoke(preferenceFragment);
                } catch (Throwable ignored) {
                }
            }
            if (ctx == null) {
                return;
            }
            if (invokeFindPreference(screen, "starlight_category_upscale") != null) {
                return;
            }
            final Context hostCtx = ctx;
            Class<?> catCls = Class.forName("androidx.preference.PreferenceCategory");
            Class<?> checkCls = Class.forName("androidx.preference.CheckBoxPreference");
            Class<?> prefCls = Class.forName("androidx.preference.Preference");

            // 1. StarUpscale & Colour Science Category
            Object catUp = createCategory(screen, catCls, prefCls, hostCtx,
                    "starlight_category_upscale", "Starlight \u00b7 StarUpscale & Colour");
            addCheckPref(catUp, hostCtx, checkCls, prefCls, KEY_AUTO,
                    "Auto StarUpscale (Photo)", "Deterministic 2x-4x GPU/Lanczos3 photo SR", false);
            addCheckPref(catUp, hostCtx, checkCls, prefCls, KEY_AUTO_VIDEO,
                    "Auto Video SR", "2-pass GL hardware MediaCodec video enhancement", false);
            addActionPref(catUp, hostCtx, prefCls, "sl_scale_picker",
                    "Upscale Factor", scaleSummary(hostCtx), pref -> showScalePickerDialog(hostCtx, pref));
            addActionPref(catUp, hostCtx, prefCls, "sl_sharpen_slider",
                    "Edge Sharpen Strength", sharpenSummary(hostCtx), pref -> showSharpenDialog(hostCtx, pref));
            addCheckPref(catUp, hostCtx, checkCls, prefCls, KEY_COLOR_PROFILE,
                    "Starlight Colour Science", "Tensei colour matrix + calibrated edge unsharp", true);
            addCheckPref(catUp, hostCtx, checkCls, prefCls, KEY_HW_ACCEL,
                    "Hardware GPU Acceleration", "EGL/GLES tiled readback with Lanczos3 fallback", true);
            addCheckPref(catUp, hostCtx, checkCls, prefCls, KEY_POTATO,
                    "Potato Thermal Mode", "Caps 16MP / 2x photo & 0.25 sharpen for cooler runs", false);
            addCheckPref(catUp, hostCtx, checkCls, prefCls, KEY_DELETE_ORIG,
                    "Delete Original After Upscale", "Deletes source only after verified MediaStore save", false);

            // 2. ColorOS 17 Living Flow Liquid Glass Category
            Object catGlass = createCategory(screen, catCls, prefCls, hostCtx,
                    "starlight_category_glass", "Starlight \u00b7 ColorOS 17 Liquid Glass");
            addActionPref(catGlass, hostCtx, prefCls, "sl_glass_intensity",
                    "Liquid Glass Intensity", glassSummary(hostCtx), pref -> showGlassIntensityDialog(hostCtx, pref));
            addCheckPref(catGlass, hostCtx, checkCls, prefCls, KEY_COUNTER_GLOW,
                    "Luminous Counter Glow", "Touch-reactive specular halo on glass buttons", true);
            addCheckPref(catGlass, hostCtx, checkCls, prefCls, KEY_SPRING_MOTION,
                    "Fluid Spring Motion", "ColorOS 17 damped elastic overshoot animations", true);

            // 3. Assist Cam -> Live Stream & Remote API Category
            Object catLive = createCategory(screen, catCls, prefCls, hostCtx,
                    "starlight_category_live", "Starlight \u00b7 Live Stream & Assist Cam API");
            addActionPref(catLive, hostCtx, prefCls, "sl_live_transport",
                    "Stream Transport", transportSummary(hostCtx), pref -> showTransportDialog(hostCtx, pref));
            addActionPref(catLive, hostCtx, prefCls, "sl_live_lan_cfg",
                    "Local LAN Server & Login", lanSummary(hostCtx), pref -> showLanConfigDialog(hostCtx, pref));
            addActionPref(catLive, hostCtx, prefCls, "sl_live_online_cfg",
                    "Online Server (RTMP / HTTP Push)", onlineSummary(hostCtx), pref -> showOnlineConfigDialog(hostCtx, pref));
            addActionPref(catLive, hostCtx, prefCls, "sl_live_quality",
                    "Stream Quality & Frame Rate", qualitySummary(hostCtx), pref -> showQualityDialog(hostCtx, pref));
            addCheckPref(catLive, hostCtx, checkCls, prefCls, KEY_AUTH,
                    "Require Login (Basic Auth)", "Protect LAN stream with username & password", false);
            addCheckPref(catLive, hostCtx, checkCls, prefCls, KEY_REMOTE_API,
                    "Assist Cam Remote Control API", "Capture, record, zoom 0.6x-30x, flip, flash, EV & SR", true);

            // 4. Device Tuning, Diagnostics & Credits
            Object catDev = createCategory(screen, catCls, prefCls, hostCtx,
                    "starlight_category_device", "Starlight \u00b7 sweet/sweetin & About");
            addActionPref(catDev, hostCtx, prefCls, "sl_device_profile",
                    "Sensor Profile (sweet / sweetin)", deviceSummary(hostCtx), pref -> showDeviceDialog(hostCtx, pref));
            addCheckPref(catDev, hostCtx, checkCls, prefCls, KEY_VIDEO_FOV,
                    "Video 1x FOV Alignment", "Aligns video 1x crop & stabilization with Oplus HAL", true);
            addActionPref(catDev, hostCtx, prefCls, "sl_open_diagnostics",
                    "MiuiCameraDebug Diagnostics", "View logs, copy/export report, run self-test", pref -> openDiagnostics(hostCtx));
            addActionPref(catDev, hostCtx, prefCls, "sl_credits",
                    "Starlight MIUI Camera 6.1 \u00b7 ColorOS 17",
                    "Credits: Starlight \u00b7 compat18 \u00b7 " + StarlightLiveService.getUrl(hostCtx),
                    pref -> {
                        copyToClipboard(hostCtx, StarlightLiveService.getUrl(hostCtx));
                        toast(hostCtx, "Copied Live URL \u00b7 Credits: Starlight");
                    });
        } catch (Throwable t) {
            Log.w(TAG, "injectMainSettings(2): " + t.getMessage());
        }
    }

    private interface PrefClickAction {
        void onClick(Object pref);
    }

    private static java.lang.reflect.Field findField(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null) {
            try {
                java.lang.reflect.Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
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
                    .invoke(cb, prefs(ctx).getBoolean(key, defVal));
            Class<?> listenerCls = Class.forName("androidx.preference.Preference$OnPreferenceChangeListener");
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                    listenerCls.getClassLoader(),
                    new Class<?>[]{listenerCls},
                    (p, method, args) -> {
                        if ("onPreferenceChange".equals(method.getName()) && args != null && args.length >= 2) {
                            boolean checked = Boolean.TRUE.equals(args[1]);
                            prefs(ctx).edit().putBoolean(key, checked).apply();
                            applyGlassIntensity(ctx);
                            refreshToolbarVisuals();
                            refreshLiveHud();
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
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                    clickCls.getClassLoader(),
                    new Class<?>[]{clickCls},
                    (p, method, args) -> {
                        if ("onPreferenceClick".equals(method.getName())) {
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
        int sc = Math.max(2, Math.min(4, prefs(ctx).getInt(KEY_SCALE, 2)));
        return sc + "x deterministic GPU/Lanczos3 upscale (max " + (sc >= 3 ? "40 MP" : "24 MP") + ")";
    }

    private static String sharpenSummary(Context ctx) {
        float sh = prefs(ctx).getFloat(KEY_SHARPEN, 0.45f);
        return String.format(Locale.US, "%.2f calibrated edge-gated unsharp (default 0.45)", sh);
    }

    private static String glassSummary(Context ctx) {
        int pct = Math.round(prefs(ctx).getFloat(KEY_GLASS, 0.85f) * 100f);
        return pct + "% ColorOS 17 Living Flow translucency";
    }

    private static String transportSummary(Context ctx) {
        String tr = prefs(ctx).getString(KEY_STREAM_TRANSPORT, "lan");
        if ("online".equalsIgnoreCase(tr)) return "Online Server Only (RTMP / HTTP Push)";
        if ("dual".equalsIgnoreCase(tr)) return "Dual Mode (Local LAN + Online Relay)";
        return "Local LAN Only (" + StarlightLiveService.getUrl(ctx) + ")";
    }

    private static String lanSummary(Context ctx) {
        SharedPreferences p = prefs(ctx);
        int port = p.getInt(KEY_PORT, 8080);
        boolean auth = p.getBoolean(KEY_AUTH, false);
        String user = p.getString(KEY_USER, "starlight");
        return "http://" + StarlightLiveService.localIp() + ":" + port + "/ \u00b7 "
                + (auth ? ("Auth: " + user) : "Open access (no password)");
    }

    private static String onlineSummary(Context ctx) {
        String url = prefs(ctx).getString(KEY_ONLINE_URL, "").trim();
        return url.isEmpty() ? "Tap to set RTMP / HTTP push URL & stream key" : url;
    }

    private static String qualitySummary(Context ctx) {
        SharedPreferences p = prefs(ctx);
        return p.getString(KEY_STREAM_QUALITY, "720p") + " \u00b7 " + p.getInt(KEY_STREAM_FPS, 15) + " FPS";
    }

    private static String deviceSummary(Context ctx) {
        String dev = prefs(ctx).getString(KEY_DEVICE_PROFILE, "auto");
        if ("sweet".equalsIgnoreCase(dev)) return "sweet \u00b7 64 MP UltraPixel profile";
        if ("sweetin".equalsIgnoreCase(dev)) return "sweetin \u00b7 108 MP UltraPixel profile";
        return "Auto detect (sweet 64 MP / sweetin 108 MP)";
    }

    private static void showScalePickerDialog(final Context ctx, final Object pref) {
        final String[] labels = {"2x (24 MP cap)", "3x (40 MP cap)", "4x (40 MP cap)"};
        final int[] vals = {2, 3, 4};
        int cur = Math.max(2, Math.min(4, prefs(ctx).getInt(KEY_SCALE, 2))) - 2;
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("StarUpscale Factor")
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    prefs(ctx).edit().putInt(KEY_SCALE, vals[which]).apply();
                    updatePrefSummary(pref, scaleSummary(ctx));
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showSharpenDialog(final Context ctx, final Object pref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 20), dp(ctx, 14), dp(ctx, 20), dp(ctx, 8));
        final float initial = prefs(ctx).getFloat(KEY_SHARPEN, 0.45f);
        final TextView label = new TextView(ctx);
        label.setText(String.format(Locale.US, "Sharpen: %.2f (recommended 0.45)", initial));
        box.addView(label);
        final android.widget.SeekBar bar = new android.widget.SeekBar(ctx);
        bar.setMax(90); // 0.10 .. 1.00
        bar.setProgress(Math.max(0, Math.min(90, Math.round((initial - 0.10f) * 100f))));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) {
                label.setText(String.format(Locale.US, "Sharpen: %.2f (recommended 0.45)", 0.10f + p / 100f));
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        box.addView(bar);
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("Edge Sharpen Strength")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    float val = 0.10f + bar.getProgress() / 100f;
                    prefs(ctx).edit().putFloat(KEY_SHARPEN, val).apply();
                    updatePrefSummary(pref, sharpenSummary(ctx));
                })
                .setNeutralButton("Reset 0.45", (d, w) -> {
                    prefs(ctx).edit().putFloat(KEY_SHARPEN, 0.45f).apply();
                    updatePrefSummary(pref, sharpenSummary(ctx));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showGlassIntensityDialog(final Context ctx, final Object pref) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 20), dp(ctx, 14), dp(ctx, 20), dp(ctx, 8));
        final float initial = prefs(ctx).getFloat(KEY_GLASS, 0.85f);
        final TextView label = new TextView(ctx);
        label.setText("Liquid Glass Intensity: " + Math.round(initial * 100f) + "%");
        box.addView(label);
        final android.widget.SeekBar bar = new android.widget.SeekBar(ctx);
        bar.setMax(85); // 35% .. 120%
        bar.setProgress(Math.max(0, Math.min(85, Math.round(initial * 100f) - 35)));
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar sb, int p, boolean u) {
                label.setText("Liquid Glass Intensity: " + (35 + p) + "%");
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        box.addView(bar);
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("ColorOS 17 Liquid Glass")
                .setView(box)
                .setPositiveButton("Apply", (d, w) -> {
                    float val = (35 + bar.getProgress()) / 100f;
                    prefs(ctx).edit().putFloat(KEY_GLASS, val).apply();
                    applyGlassIntensity(ctx);
                    updatePrefSummary(pref, glassSummary(ctx));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showTransportDialog(final Context ctx, final Object pref) {
        final String[] labels = {"Local LAN Only", "Online Server (RTMP/HTTP)", "Dual (LAN + Online)"};
        final String[] vals = {"lan", "online", "dual"};
        String cur = prefs(ctx).getString(KEY_STREAM_TRANSPORT, "lan");
        int idx = "online".equalsIgnoreCase(cur) ? 1 : ("dual".equalsIgnoreCase(cur) ? 2 : 0);
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("Live Stream Transport")
                .setSingleChoiceItems(labels, idx, (d, which) -> {
                    prefs(ctx).edit().putString(KEY_STREAM_TRANSPORT, vals[which]).apply();
                    updatePrefSummary(pref, transportSummary(ctx));
                    refreshLiveHud();
                    d.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showLanConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences p = prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 20), dp(ctx, 12), dp(ctx, 20), dp(ctx, 8));
        final android.widget.EditText portEd = new android.widget.EditText(ctx);
        portEd.setHint("Port (1024-65535, default 8080)");
        portEd.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        portEd.setText(String.valueOf(p.getInt(KEY_PORT, 8080)));
        final android.widget.EditText userEd = new android.widget.EditText(ctx);
        userEd.setHint("Username (optional)");
        userEd.setText(p.getString(KEY_USER, "starlight"));
        final android.widget.EditText passEd = new android.widget.EditText(ctx);
        passEd.setHint("Password (leave blank for open access)");
        passEd.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passEd.setText(p.getString(KEY_PASS, ""));
        box.addView(portEd);
        box.addView(userEd);
        box.addView(passEd);
        new android.app.AlertDialog.Builder(ctx)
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
                    prefs(ctx).edit()
                            .putInt(KEY_PORT, port)
                            .putString(KEY_USER, user.isEmpty() ? "starlight" : user)
                            .putString(KEY_PASS, pass)
                            .putBoolean(KEY_AUTH, !pass.isEmpty())
                            .apply();
                    updatePrefSummary(pref, lanSummary(ctx));
                    refreshLiveHud();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showOnlineConfigDialog(final Context ctx, final Object pref) {
        SharedPreferences p = prefs(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(ctx, 20), dp(ctx, 12), dp(ctx, 20), dp(ctx, 8));
        final android.widget.EditText urlEd = new android.widget.EditText(ctx);
        urlEd.setHint("rtmp://a.rtmp.youtube.com/live2 or https://...");
        urlEd.setText(p.getString(KEY_ONLINE_URL, ""));
        final android.widget.EditText keyEd = new android.widget.EditText(ctx);
        keyEd.setHint("Stream Key (optional)");
        keyEd.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyEd.setText(p.getString(KEY_ONLINE_KEY, ""));
        box.addView(urlEd);
        box.addView(keyEd);
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("Online Server (RTMP / HTTP Push)")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    prefs(ctx).edit()
                            .putString(KEY_ONLINE_URL, urlEd.getText().toString().trim())
                            .putString(KEY_ONLINE_KEY, keyEd.getText().toString().trim())
                            .apply();
                    updatePrefSummary(pref, onlineSummary(ctx));
                    refreshLiveHud();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showQualityDialog(final Context ctx, final Object pref) {
        final String[] labels = {"480p \u00b7 12 FPS (Low Bandwidth)", "720p \u00b7 15 FPS (Balanced)",
                "720p \u00b7 24 FPS (Smooth)", "1080p \u00b7 24 FPS (High Detail)"};
        final String[] quals = {"480p", "720p", "720p", "1080p"};
        final int[] fpsVals = {12, 15, 24, 24};
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("Live Stream Quality")
                .setItems(labels, (d, which) -> {
                    prefs(ctx).edit()
                            .putString(KEY_STREAM_QUALITY, quals[which])
                            .putInt(KEY_STREAM_FPS, fpsVals[which])
                            .apply();
                    updatePrefSummary(pref, qualitySummary(ctx));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static void showDeviceDialog(final Context ctx, final Object pref) {
        final String[] labels = {"Auto (sweet / sweetin)", "sweet (Redmi Note 10 Pro \u00b7 64 MP)",
                "sweetin (Redmi Note 10 Pro Max \u00b7 108 MP)"};
        final String[] vals = {"auto", "sweet", "sweetin"};
        String cur = prefs(ctx).getString(KEY_DEVICE_PROFILE, "auto");
        int idx = "sweet".equalsIgnoreCase(cur) ? 1 : ("sweetin".equalsIgnoreCase(cur) ? 2 : 0);
        new android.app.AlertDialog.Builder(ctx)
                .setTitle("Device Sensor Profile")
                .setSingleChoiceItems(labels, idx, (d, which) -> {
                    prefs(ctx).edit().putString(KEY_DEVICE_PROFILE, vals[which]).apply();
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
            toast(ctx, "MiuiCameraDebug: " + t.getMessage());
        }
    }

    public static void applyGlassIntensity(Context context) {
        if (context == null) {
            return;
        }
        final float intensity = prefs(context).getFloat(KEY_GLASS, 0.85f);
        if (sMain != null) {
            sMain.post(() -> {
                for (GlassDrawable drawable : sActiveGlassDrawables) {
                    if (drawable != null) {
                        drawable.setIntensity(intensity);
                    }
                }
            });
        }
    }

    public static void refreshToolbarVisuals() {
        if (sMain == null) {
            return;
        }
        sMain.post(() -> {
            Context ctx = sAppContext;
            if (ctx == null) {
                return;
            }
            SharedPreferences p = prefs(ctx);
            if (sPhotoStarButton != null) {
                boolean active = p.getBoolean(KEY_AUTO, false);
                styleNativeTopChip(ctx, sPhotoStarButton, active, "\u2726");
            }
            if (sVideoSrButton != null) {
                boolean active = p.getBoolean(KEY_AUTO_VIDEO, false);
                styleNativeTopChip(ctx, sVideoSrButton, active, "SR");
            }
        });
    }

    public static void refreshLiveHud() {
        if (sMain == null) {
            return;
        }
        sMain.post(() -> {
            Context ctx = sAppContext;
            if (ctx == null || sLiveModeStatus == null || sLiveToggleButton == null) {
                return;
            }
            boolean live = StarlightLiveService.isRunning();
            int viewers = StarlightLiveService.getClientCount();
            if (live) {
                sLiveModeStatus.setText("LIVE · " + StarlightLiveService.getUrl(ctx)
                        + " · " + viewers + " viewer" + (viewers == 1 ? "" : "s"));
                sLiveToggleButton.setText("STOP");
                sLiveToggleButton.setTextColor(0xFFFFFFFF);
                sLiveToggleButton.setBackground(makeGlassBg(ctx, dp(ctx, 16), 0xE6E53935, 0xCCB71C1C, 0xFF8A80));
            } else {
                String mode = prefs(ctx).getString(KEY_STREAM_TRANSPORT, "lan").toUpperCase(Locale.US);
                sLiveModeStatus.setText("Assist Cam Live (" + mode + ") · Tap GO LIVE");
                sLiveToggleButton.setText("GO LIVE");
                sLiveToggleButton.setTextColor(0xFF06131C);
                sLiveToggleButton.setBackground(makeGlassBg(ctx, dp(ctx, 16), 0xE87CE0FF, 0xD04FB6E8, 0x7CE0FF));
            }
        });
    }

    public static void progress(final boolean running, final int percent) {
        if (sMain == null) {
            return;
        }
        sMain.post(() -> {
            if (sProgressTrack == null || sProgressFill == null) {
                return;
            }
            if (!running) {
                sProgressTrack.setVisibility(View.GONE);
                return;
            }
            sProgressTrack.setVisibility(View.VISIBLE);
            int clamped = Math.max(8, Math.min(100, percent));
            ViewGroup.LayoutParams lp = sProgressFill.getLayoutParams();
            int totalW = sProgressTrack.getWidth();
            if (totalW > 0) {
                lp.width = (int) (totalW * (clamped / 100f));
                sProgressFill.setLayoutParams(lp);
            }
        });
    }

    public static void status(final String text) {
        Handler handler = sMain;
        if (handler == null) {
            Log.i(TAG, text);
            return;
        }
        handler.post(() -> {
            if (sStatusPill == null) {
                Log.i(TAG, text);
                return;
            }
            if (sHideStatus != null) {
                sMain.removeCallbacks(sHideStatus);
            }
            sStatusPill.setText(text);
            sStatusPill.setVisibility(View.VISIBLE);
            sStatusPill.animate().alpha(1.0f).setDuration(180).start();
            sHideStatus = () -> {
                if (sStatusPill != null) {
                    sStatusPill.animate().alpha(0.0f).setDuration(240).withEndAction(() -> {
                        if (sStatusPill != null) {
                            sStatusPill.setVisibility(View.GONE);
                        }
                    }).start();
                }
            };
            sMain.postDelayed(sHideStatus, 3600L);
        });
    }

    private static void registerMediaObservers(Context context) {
        if (context == null || sObserversRegistered) {
            return;
        }
        try {
            sPhotoObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (sAppContext == null || !prefs(sAppContext).getBoolean(KEY_AUTO, false)) {
                        return;
                    }
                    final Context app = sAppContext;
                    if (sMain != null) {
                        if (sAutoPhotoRunnable != null) {
                            sMain.removeCallbacks(sAutoPhotoRunnable);
                        }
                        sAutoPhotoRunnable = () -> StarlightUpscale.autoPhoto(app);
                        sMain.postDelayed(sAutoPhotoRunnable, 2200L);
                    }
                }
            };
            sVideoObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (sAppContext == null || !prefs(sAppContext).getBoolean(KEY_AUTO_VIDEO, false)) {
                        return;
                    }
                    final Context app = sAppContext;
                    if (sMain != null) {
                        if (sAutoVideoRunnable != null) {
                            sMain.removeCallbacks(sAutoVideoRunnable);
                        }
                        sAutoVideoRunnable = () -> StarlightUpscale.autoVideo(app);
                        sMain.postDelayed(sAutoVideoRunnable, 2600L);
                    }
                }
            };
            context.getContentResolver().registerContentObserver(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, sPhotoObserver);
            context.getContentResolver().registerContentObserver(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, sVideoObserver);
            sObserversRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "media observers: " + t);
        }
    }

    private static void unregisterMediaObservers(Context context) {
        if (context == null || !sObserversRegistered) {
            return;
        }
        try {
            if (sPhotoObserver != null) {
                context.getContentResolver().unregisterContentObserver(sPhotoObserver);
            }
            if (sVideoObserver != null) {
                context.getContentResolver().unregisterContentObserver(sVideoObserver);
            }
        } catch (Throwable ignored) {
        }
        sObserversRegistered = false;
    }

    /**
     * Attaches ONLY native-aligned toolbar controls (NO floating left-side rail!):
     * 1. Top-bar Star (✦) icon positioned right next to MIUI Camera's Leica effects badge (Photo modes only).
     * 2. Video submenu SR pill anchored inside the Video top/extra menu row (Video modes only).
     * 3. Native Live Stream HUD strip when Assist Cam / Live Stream mode is active.
     * 4. Non-blocking slim top status pill & SR progress hairline.
     */
    private static void attachNativeControls(final Activity activity) {
        try {
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content == null) {
                content = (ViewGroup) activity.getWindow().getDecorView();
            }
            if (content.findViewWithTag("starlight_native_host") != null) {
                refreshToolbarVisuals();
                refreshLiveHud();
                return;
            }

            FrameLayout host = new FrameLayout(activity);
            host.setTag("starlight_native_host");
            host.setClickable(false);
            host.setFocusable(false);
            host.setClipChildren(false);
            host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

            int topInset = statusBarHeight(activity) + dp(activity, 8);

            // 1. Photo-mode Star (✦) button anchored cleanly in the top bar next to Leica badge
            TextView starBtn = makeNativeToolbarButton(activity, "\u2726", 17.0f, 38, 38);
            starBtn.setTag("starlight_top_star_btn");
            starBtn.setContentDescription("StarUpscale toggle (hold to upscale last photo)");
            styleNativeTopChip(activity, starBtn, prefs(activity).getBoolean(KEY_AUTO, false), "\u2726");
            starBtn.setOnClickListener(v -> {
                haptic(v);
                boolean next = !prefs(activity).getBoolean(KEY_AUTO, false);
                prefs(activity).edit().putBoolean(KEY_AUTO, next).apply();
                styleNativeTopChip(activity, starBtn, next, "\u2726");
                int sc = Math.max(2, Math.min(4, prefs(activity).getInt(KEY_SCALE, 2)));
                status(next ? ("StarUpscale ON (" + sc + "x)") : "StarUpscale OFF");
            });
            starBtn.setOnLongClickListener(v -> {
                haptic(v);
                int sc = Math.max(2, Math.min(4, prefs(activity).getInt(KEY_SCALE, 2)));
                StarlightUpscale.latestPhoto(activity, sc);
                return true;
            });

            // Try anchoring into MIUI Camera's native top bar right beside Leica badge first
            ViewGroup nativeTopBar = findNativeContainer(content,
                    new String[]{"top_config", "top_bar", "leica", "cv_lens"});
            if (nativeTopBar instanceof LinearLayout) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38));
                lp.gravity = Gravity.CENTER_VERTICAL;
                lp.leftMargin = dp(activity, 6);
                lp.rightMargin = dp(activity, 6);
                nativeTopBar.addView(starBtn, Math.max(0, nativeTopBar.getChildCount() - 1), lp);
            } else {
                // Clean top-bar fallback aligned beside Leica top-right slot (never floating in viewfinder)
                FrameLayout.LayoutParams starLp = new FrameLayout.LayoutParams(
                        dp(activity, 38), dp(activity, 38), Gravity.TOP | Gravity.END);
                starLp.topMargin = topInset;
                starLp.rightMargin = dp(activity, 64);
                host.addView(starBtn, starLp);
            }
            sPhotoStarButton = starBtn;

            // 2. Video-mode SR toggle pill anchored inside the Video submenu strip
            TextView videoSr = makeNativeToolbarButton(activity, "SR", 11.5f, 44, 34);
            videoSr.setTag("starlight_video_sr_btn");
            videoSr.setContentDescription("Video SR toggle (hold to enhance last video)");
            styleNativeTopChip(activity, videoSr, prefs(activity).getBoolean(KEY_AUTO_VIDEO, false), "SR");
            videoSr.setOnClickListener(v -> {
                haptic(v);
                if (prefs(activity).getBoolean(KEY_POTATO, false)) {
                    status("Potato mode disables Auto Video SR");
                    return;
                }
                boolean next = !prefs(activity).getBoolean(KEY_AUTO_VIDEO, false);
                prefs(activity).edit().putBoolean(KEY_AUTO_VIDEO, next).apply();
                styleNativeTopChip(activity, videoSr, next, "SR");
                status(next ? "Video SR ON" : "Video SR OFF");
            });
            videoSr.setOnLongClickListener(v -> {
                haptic(v);
                StarlightUpscale.latestVideo(activity);
                return true;
            });

            ViewGroup videoSubmenu = findNativeContainer(content,
                    new String[]{"top_config_extra", "video_submenu", "top_alert"});
            if (videoSubmenu instanceof LinearLayout) {
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(dp(activity, 44), dp(activity, 34));
                vLp.gravity = Gravity.CENTER_VERTICAL;
                vLp.leftMargin = dp(activity, 8);
                videoSubmenu.addView(videoSr, vLp);
            } else {
                FrameLayout.LayoutParams vLp = new FrameLayout.LayoutParams(
                        dp(activity, 44), dp(activity, 34), Gravity.TOP | Gravity.END);
                vLp.topMargin = topInset + dp(activity, 46);
                vLp.rightMargin = dp(activity, 16);
                host.addView(videoSr, vLp);
            }
            sVideoSrButton = videoSr;

            // 3. Native Live Stream mode top studio pill (shown ONLY when Assist Cam -> Live Stream mode is active)
            LinearLayout liveBar = new LinearLayout(activity);
            liveBar.setOrientation(LinearLayout.HORIZONTAL);
            liveBar.setGravity(Gravity.CENTER_VERTICAL);
            liveBar.setPadding(dp(activity, 12), dp(activity, 7), dp(activity, 8), dp(activity, 7));
            liveBar.setBackground(makeGlassBg(activity, dp(activity, 22), 0xDC101B29, 0xCC070E17, 0x7CE0FF));
            liveBar.setElevation(dp(activity, 6));
            liveBar.setVisibility(View.GONE);

            View liveDot = new View(activity);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(ACCENT_LEICA);
            liveDot.setBackground(dotBg);
            LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(activity, 8), dp(activity, 8));
            dotLp.rightMargin = dp(activity, 8);
            liveBar.addView(liveDot, dotLp);

            TextView liveStatus = new TextView(activity);
            liveStatus.setTextColor(TEXT);
            liveStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
            liveStatus.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            liveStatus.setSingleLine(true);
            liveStatus.setOnClickListener(v -> {
                copyToClipboard(activity, StarlightLiveService.getUrl(activity));
                status("Copied live URL");
            });
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            stLp.rightMargin = dp(activity, 8);
            liveBar.addView(liveStatus, stLp);

            TextView liveBtn = makeNativeToolbarButton(activity, "GO LIVE", 10.5f, 70, 32);
            liveBtn.setOnClickListener(v -> {
                haptic(v);
                if (StarlightLiveService.isRunning()) {
                    StarlightLiveService.stop(activity);
                    status("Live stream stopped");
                    refreshLiveHud();
                } else {
                    requestScreenCapture(activity);
                }
            });
            liveBar.addView(liveBtn, new LinearLayout.LayoutParams(dp(activity, 70), dp(activity, 32)));

            FrameLayout.LayoutParams liveBarLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
            liveBarLp.topMargin = topInset + dp(activity, 48);
            liveBarLp.leftMargin = dp(activity, 14);
            liveBarLp.rightMargin = dp(activity, 14);
            host.addView(liveBar, liveBarLp);
            sLiveModeBar = liveBar;
            sLiveModeStatus = liveStatus;
            sLiveToggleButton = liveBtn;

            // 4. Slim non-blocking luminous status pill & progress hairline
            TextView pill = new TextView(activity);
            pill.setTextColor(TEXT);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
            pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(activity, 14), dp(activity, 7), dp(activity, 14), dp(activity, 7));
            pill.setBackground(makeGlassBg(activity, dp(activity, 18), 0xD9101C2A, 0xC0081018, 0x7CE0FF));
            pill.setVisibility(View.GONE);
            pill.setAlpha(0.0f);
            pill.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            pillLp.topMargin = topInset + dp(activity, 52);
            host.addView(pill, pillLp);
            sStatusPill = pill;

            FrameLayout track = new FrameLayout(activity);
            track.setBackgroundColor(0x33FFFFFF);
            track.setVisibility(View.GONE);
            View fill = new View(activity);
            fill.setBackgroundColor(ACCENT_CYAN);
            track.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
            FrameLayout.LayoutParams trackLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 3), Gravity.TOP);
            trackLp.topMargin = statusBarHeight(activity);
            host.addView(track, trackLp);
            sProgressTrack = track;
            sProgressFill = fill;

            content.addView(host, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            refreshToolbarVisuals();
            refreshLiveHud();
        } catch (Throwable t) {
            Log.e(TAG, "attachNativeControls", t);
        }
    }

    private static void applyModeVisibility(int modeId) {
        boolean photo = isPhotoLikeMode(modeId);
        boolean video = isVideoMode(modeId);
        boolean live = isLiveMode(modeId);
        if (sPhotoStarButton != null) {
            sPhotoStarButton.setVisibility(photo ? View.VISIBLE : View.GONE);
        }
        if (sVideoSrButton != null) {
            sVideoSrButton.setVisibility(video ? View.VISIBLE : View.GONE);
        }
        if (sLiveModeBar != null) {
            sLiveModeBar.setVisibility(live ? View.VISIBLE : View.GONE);
        }
    }

    private static boolean isPhotoLikeMode(int modeId) {
        return !isVideoMode(modeId) && !isLiveMode(modeId);
    }

    private static boolean isVideoMode(int modeId) {
        return modeId == MODE_VIDEO
                || modeId == 169 // FastMotion / Time-lapse
                || modeId == 172 // SlowMotion
                || modeId == 180 // Pro Video
                || modeId == 204 // Dual Video
                || modeId == 209 // Vlog
                || modeId == MODE_MOVIE
                || modeId == 214; // Pro Rec / Cinemaster
    }

    private static boolean isLiveMode(int modeId) {
        return modeId == MODE_ASSIST_CAM_FRIEND;
    }

    private static void styleNativeTopChip(Context context, TextView view, boolean active, String label) {
        view.setText(label);
        if (active) {
            view.setTextColor(0xFF06131C);
            view.setBackground(makeGlassBg(context, dp(context, 19), 0xEB7CE0FF, 0xD94FB6E8, 0x7CE0FF));
        } else {
            view.setTextColor(TEXT);
            view.setBackground(makeGlassBg(context, dp(context, 19), 0xB8141E2B, 0x990A101A, 0x7CE0FF));
        }
    }

    private static TextView makeNativeToolbarButton(final Activity activity, String text, float sizeSp,
                                                    int minWidthDp, int minHeightDp) {
        final TextView view = new TextView(activity);
        view.setText(text);
        view.setTextColor(TEXT);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setMinWidth(dp(activity, minWidthDp));
        view.setMinHeight(dp(activity, minHeightDp));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                boolean spring = prefs(activity).getBoolean(KEY_SPRING_MOTION, true);
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    if (spring) {
                        v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(80)
                                .setInterpolator(new DecelerateInterpolator()).start();
                    }
                    triggerCounterGlow(v, event.getX(), event.getY());
                } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    if (spring) {
                        v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(220)
                                .setInterpolator(new OvershootInterpolator(1.6f)).start();
                    }
                }
                return false;
            }
        });
        return view;
    }

    private static void triggerCounterGlow(View view, float x, float y) {
        Context ctx = view.getContext();
        if (ctx != null && !prefs(ctx).getBoolean(KEY_COUNTER_GLOW, true)) {
            return;
        }
        Drawable bg = view.getBackground();
        GlassDrawable glass = null;
        if (bg instanceof GlassDrawable) {
            glass = (GlassDrawable) bg;
        } else if (bg instanceof RippleDrawable && ((RippleDrawable) bg).getNumberOfLayers() > 0) {
            Drawable content = ((RippleDrawable) bg).getDrawable(0);
            if (content instanceof GlassDrawable) {
                glass = (GlassDrawable) content;
            }
        }
        if (glass == null || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return;
        }
        final GlassDrawable target = glass;
        final float nx = x / view.getWidth();
        final float ny = y / view.getHeight();
        ValueAnimator anim = ValueAnimator.ofFloat(1.0f, 0.0f);
        anim.setDuration(320L);
        anim.addUpdateListener(a -> target.setCounterGlow((Float) a.getAnimatedValue(), nx, ny));
        anim.start();
    }

    private static Drawable makeGlassBg(Context context, float radiusPx, int topColor, int bottomColor, int accentRgb) {
        GlassDrawable glass = new GlassDrawable(radiusPx, topColor, bottomColor, 0x3DFFFFFF, 0x36FFFFFF);
        glass.setAccentGlowRgb(accentRgb);
        glass.setIntensity(prefs(context).getFloat(KEY_GLASS, 0.85f));
        sActiveGlassDrawables.add(glass);
        return new RippleDrawable(ColorStateList.valueOf(0x337CE0FF), glass, null);
    }

    static View findViewByNameHint(View root, String[] hints) {
        if (root == null || hints == null) {
            return null;
        }
        if (matchesHint(root, hints)) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findViewByNameHint(group.getChildAt(i), hints);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static ViewGroup findNativeContainer(View root, String[] hints) {
        View found = findViewByNameHint(root, hints);
        if (found instanceof ViewGroup) {
            return (ViewGroup) found;
        }
        if (found != null && found.getParent() instanceof ViewGroup) {
            return (ViewGroup) found.getParent();
        }
        return null;
    }

    private static boolean matchesHint(View view, String[] hints) {
        String idName = "";
        int id = view.getId();
        if (id != View.NO_ID && view.getResources() != null) {
            try {
                idName = view.getResources().getResourceEntryName(id).toLowerCase(Locale.US);
            } catch (Throwable ignored) {
            }
        }
        CharSequence cd = view.getContentDescription();
        String cdStr = cd == null ? "" : cd.toString().toLowerCase(Locale.US);
        for (String h : hints) {
            if (idName.contains(h) || cdStr.contains(h)) {
                return true;
            }
        }
        return false;
    }

    private static void requestScreenCapture(Activity activity) {
        try {
            MediaProjectionManager manager = (MediaProjectionManager) activity.getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if (manager == null) {
                toast(activity, "MediaProjection unavailable");
                return;
            }
            status("Approve screen capture to start Live Stream");
            activity.startActivityForResult(manager.createScreenCaptureIntent(), REQ_LIVE);
        } catch (Throwable t) {
            Log.e(TAG, "requestScreenCapture", t);
            toast(activity, "Could not start screen capture");
        }
    }

    private static void copyToClipboard(Context context, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Starlight Live URL", text));
            }
        } catch (Throwable ignored) {
        }
    }

    private static int statusBarHeight(Context context) {
        int resId = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resId > 0 ? context.getResources().getDimensionPixelSize(resId) : dp(context, 30);
    }

    private static void haptic(View view) {
        try {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        } catch (Throwable ignored) {
        }
    }

    private static void toast(Context context, String text) {
        try {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
