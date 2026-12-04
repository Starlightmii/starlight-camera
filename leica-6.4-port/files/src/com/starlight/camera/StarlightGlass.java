package com.starlight.camera;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.provider.MediaStore;
import android.util.Log;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

/**
 * Pure Stock-UI Starlight Runtime Orchestrator for Xiaomi Leica Camera v6.4 HyperOS (ColorOS 17).
 *
 * - Leaves Xiaomi Leica Camera v6.4's viewfinder, top bar, submenu, shutter, themes, and icon 100% untouched.
 * - Integrates all Starlight features cleanly into nested submenus inside Core Camera Settings.
 * - Optional System Status Overlay (HUD) stays OFF until explicitly enabled from Settings.
 * - Photo-only post-capture upscaling waits for stock capture processing to complete before running.
 * - Tracks BaseModule for Camera-Only LAN Live Stream & Assist Cam browser remote control.
 *
 * Credits: Starlight.
 */
public final class StarlightGlass {
    private static final String TAG = "StarlightLeica64";
    public static final String PREFS = "starlight_leica64_prefs";

    // Photo Upscaling (Post-Capture Auto Only — no video upscaling, no manual recent-pic upscale)
    public static final String KEY_AUTO = "auto_upscale";
    public static final String KEY_SCALE = "upscale_scale";
    public static final String KEY_SHARPEN = "upscale_sharpen";
    public static final String KEY_POTATO = "potato_mode";
    public static final String KEY_HW_ACCEL = "hw_accel";
    public static final String KEY_SYS_ACCEL = "sys_accel";
    public static final String KEY_LIVE_NOTIF = "live_upscale_notif";
    public static final String KEY_DELETE_ORIG = "delete_original";
    public static final String KEY_COLOR_PROFILE = "starlight_color_profile";
    public static final String KEY_LEICA_STYLE = "starlight_leica_style";

    // System Status Overlay (HUD) — Master + Granular Per-Metric Switches
    public static final String KEY_STATS_HUD = "system_stats_hud";
    public static final String KEY_HUD_CPU_TEMP = "hud_show_cpu_temp";
    public static final String KEY_HUD_BAT_TEMP = "hud_show_bat_temp";
    public static final String KEY_HUD_CPU_PCT = "hud_show_cpu_pct";
    public static final String KEY_HUD_GPU = "hud_show_gpu";
    public static final String KEY_HUD_RAM = "hud_show_ram";
    public static final String KEY_HUD_BAT = "hud_show_bat";
    public static final String KEY_HUD_FPS = "hud_show_fps";

    // Shutter & UI Audio
    public static final String KEY_SOUND_PACK = "anime_sound_pack";
    public static final String KEY_UI_SOUNDS = "anime_ui_sounds";

    // Pro Video Max FPS (720p / 1080p / 4K) & HAL Guards
    public static final String KEY_UNLOCK_4K60 = "unlock_4k60";
    public static final String KEY_MAX_1080P_FPS = "max_1080p_fps";
    public static final String KEY_MAX_720P_FPS = "max_720p_fps";
    public static final String KEY_VIDEO_120_HIGHSPEED = "video_120_highspeed_auto";
    public static final String KEY_VIDEO_BITRATE_TIER = "video_bitrate_tier";
    public static final String KEY_DEVICE_PROFILE = "device_profile";
    public static final String KEY_VIDEO_FOV = "video_fov_align";
    public static final String KEY_HIRES_GUARD = "hires_non_zsl_guard";
    public static final String KEY_4K60_GUARD = "video_4k60_crash_guard";
    public static final String KEY_EXPERIMENTAL_MIVI_MODES = "experimental_mivi_modes";

    // Camera-Only Live Stream & Assist Cam Server (controllable ONLY from Settings submenu)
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

    // Xiaomi Leica Camera Mode IDs
    public static final int MODE_FUN = 161;
    public static final int MODE_CAPTURE = 163;
    public static final int MODE_VIDEO = 162;
    public static final int MODE_PRO = 167;
    public static final int MODE_FAST_MOTION = 169;
    public static final int MODE_PORTRAIT = 171;
    public static final int MODE_SLOW_MOTION = 172;
    public static final int MODE_NIGHT = 173;
    public static final int MODE_LIVE = 174;
    public static final int MODE_ULTRA_PIXEL = 175;
    public static final int MODE_VV = 179;
    public static final int MODE_PRO_VIDEO = 180;
    public static final int MODE_MI_LIVE = 183;
    public static final int MODE_DOCUMENT = 186;
    public static final int MODE_SUPER_MOON = 188;
    public static final int MODE_DUAL_VIDEO = 204;
    public static final int MODE_LONG_EXPOSURE = 205;
    public static final int MODE_MOVIE = 211;
    public static final int MODE_VLOG_PRO = 219;
    public static final int MODE_ASSIST_CAM_FRIEND = 226;
    public static final int MODE_MOVIE_ALT = 227;

    private static WeakReference<Activity> sActivity;
    private static Context sAppContext;
    private static Handler sMain;
    private static ContentObserver sPhotoObserver;
    private static boolean sObserversRegistered;
    private static Runnable sAutoPhotoRunnable;
    private static volatile int sCurrentModeId = MODE_CAPTURE;

    // Shutter Freeze Watchdog (prevents Night / Ultra HD permanent shutter lock-up)
    private static WeakReference<View> sLastSnapView;
    private static Runnable sShutterWatchdogRunnable;
    private static volatile boolean sWatchdogRestoring = false;

    private StarlightGlass() {
    }

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Activity currentActivity() {
        return sActivity == null ? null : sActivity.get();
    }

    static Context appContext() {
        return sAppContext;
    }

    public static int getCurrentModeId() {
        return sCurrentModeId;
    }

    static String currentModeName() {
        if (sCurrentModeId == MODE_MOVIE || sCurrentModeId == MODE_MOVIE_ALT) return "Movie";
        if (sCurrentModeId == MODE_SLOW_MOTION) return "Slow-Mo";
        if (sCurrentModeId == MODE_PRO_VIDEO) return "Pro Video";
        if (sCurrentModeId == MODE_FUN || sCurrentModeId == MODE_LIVE || sCurrentModeId == MODE_MI_LIVE) return "Short Video";
        if (sCurrentModeId == MODE_VV || sCurrentModeId == MODE_VLOG_PRO) return "Vlog";
        if (isVideoMode(sCurrentModeId)) return "Video";
        if (sCurrentModeId == MODE_PORTRAIT) return "Portrait";
        if (sCurrentModeId == MODE_NIGHT) return "Night";
        if (sCurrentModeId == MODE_PRO) return "Pro";
        if (sCurrentModeId == MODE_ULTRA_PIXEL) return "Ultra HD";
        if (sCurrentModeId == MODE_DOCUMENT) return "Document";
        if (sCurrentModeId == MODE_LONG_EXPOSURE) return "Long Exp";
        if (sCurrentModeId == MODE_SUPER_MOON) return "Supermoon";
        return "Photo";
    }

    public static boolean is4k60Unlocked() {
        return is4k60Unlocked(sAppContext);
    }

    static boolean is4k60Unlocked(Context ctx) {
        return ctx == null || prefs(ctx).getBoolean(KEY_UNLOCK_4K60, true);
    }

    public static boolean isHighFpsUnlocked() {
        return getTarget1080pMaxFps(sAppContext) > 60 || getTarget720pMaxFps(sAppContext) > 60;
    }

    static int getTarget1080pMaxFps(Context ctx) {
        if (ctx == null) return 120;
        return prefs(ctx).getInt(KEY_MAX_1080P_FPS, 120);
    }

    static int getTarget720pMaxFps(Context ctx) {
        if (ctx == null) return 240;
        return prefs(ctx).getInt(KEY_MAX_720P_FPS, 240);
    }

    static boolean isGpuAccelEnabled(Context ctx) {
        return ctx == null || prefs(ctx).getBoolean(KEY_HW_ACCEL, true);
    }

    static boolean isSysAccelEnabled(Context ctx) {
        return ctx == null || prefs(ctx).getBoolean(KEY_SYS_ACCEL, true);
    }

    static void applySystemAccelerationPolicy(Context ctx) {
        if (ctx == null) return;
        try {
            if (isSysAccelEnabled(ctx)) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
            } else {
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT);
            }
        } catch (Throwable ignored) {
        }
    }

    static View findViewByNameHint(View root, String[] hints) {
        if (root == null || hints == null || hints.length == 0) return null;
        Context ctx = root.getContext();
        if (ctx != null) {
            android.content.res.Resources res = ctx.getResources();
            String pkg = ctx.getPackageName();
            for (String hint : hints) {
                if (hint == null || hint.isEmpty()) continue;
                try {
                    int id = res.getIdentifier(hint, "id", pkg);
                    if (id != 0) {
                        View exact = root.findViewById(id);
                        if (exact != null) return exact;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return findViewByEntrySubstring(root, hints);
    }

    private static View findViewByEntrySubstring(View v, String[] hints) {
        if (v == null) return null;
        int id = v.getId();
        if (id != View.NO_ID && id > 0) {
            try {
                String entry = v.getResources().getResourceEntryName(id);
                if (entry != null) {
                    String lower = entry.toLowerCase(java.util.Locale.US);
                    for (String hint : hints) {
                        if (hint != null && lower.contains(hint.toLowerCase(java.util.Locale.US))) {
                            return v;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup vg = (android.view.ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findViewByEntrySubstring(vg.getChildAt(i), hints);
                if (found != null) return found;
            }
        }
        return null;
    }

    public static void install(Activity activity) {
        if (activity == null || !isCameraActivity(activity)) {
            return;
        }
        try {
            sActivity = new WeakReference<>(activity);
            sAppContext = activity.getApplicationContext();
            sMain = new Handler(Looper.getMainLooper());
            StarlightLogger.init(sAppContext);
            StarlightFeatureCompat.init(sAppContext);
            StarlightFilterEngine.init(sAppContext);
            StarlightHalGuard.init(sAppContext);
            StarlightSounds.init(sAppContext);
            applySystemAccelerationPolicy(sAppContext);
            registerMediaObservers(sAppContext);
            StarlightLogger.i("LIFECYCLE", "Leica64.install (pure stock UI) cams="
                    + StarlightFeatureCompat.getCameraTotalNum()
                    + " sound=" + StarlightSounds.activePack(sAppContext)
                    + " hud=" + prefs(sAppContext).getBoolean(KEY_STATS_HUD, false)
                    + " gpuAccel=" + isGpuAccelEnabled(sAppContext)
                    + " sysAccel=" + isSysAccelEnabled(sAppContext));
            if (activity.getWindow() != null && activity.getWindow().getDecorView() != null) {
                activity.getWindow().getDecorView().post(() -> {
                    try {
                        Activity current = currentActivity();
                        if (current != null && !current.isFinishing()) {
                            syncOptionalOverlays(current);
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "syncOptionalOverlays(install): " + t.getMessage());
                    }
                });
            }
        } catch (Throwable t) {
            Log.w(TAG, "install: " + t.getMessage());
        }
    }

    private static boolean isCameraActivity(Activity activity) {
        String name = activity.getClass().getName();
        return "com.android.camera.Camera".equals(name) || name.endsWith(".Camera");
    }

    public static void onResume(Activity activity) {
        if (activity == null || !isCameraActivity(activity)) {
            return;
        }
        try {
            sActivity = new WeakReference<>(activity);
            sAppContext = activity.getApplicationContext();
            if (sMain == null) sMain = new Handler(Looper.getMainLooper());
            StarlightLogger.init(sAppContext);
            StarlightFeatureCompat.init(sAppContext);
            StarlightFilterEngine.init(sAppContext);
            StarlightHalGuard.init(sAppContext);
            StarlightSounds.init(sAppContext);
            applySystemAccelerationPolicy(sAppContext);
            sMain.post(() -> {
                try {
                    syncOptionalOverlays(activity);
                } catch (Throwable t) {
                    Log.w(TAG, "syncOptionalOverlays(resume): " + t.getMessage());
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "onResume: " + t.getMessage());
        }
    }

    public static void onPause(Activity activity) {
        try {
            StarlightStatsHud.pause();
        } catch (Throwable ignored) {
        }
    }

    public static void onDestroy(Activity activity) {
        if (activity == null) return;
        try {
            Activity current = currentActivity();
            if (current != null && current != activity) return;
            if (activity.isFinishing() && StarlightLiveService.isRunning()) {
                StarlightLiveService.stop(sAppContext != null ? sAppContext : activity);
            }
            unregisterMediaObservers(sAppContext);
            StarlightStatsHud.destroy();
            StarlightProgressUi.destroy();
            StarlightControl.setActiveModule(null);
            sActivity = null;
        } catch (Throwable ignored) {
        }
    }

    public static void onActivityResult(int requestCode, int resultCode, Intent data) {
        // Pure Camera-Only live stream uses PixelCopy/TextureView directly — no MediaProjection needed.
    }

    public static void onModuleActive(Object module, Activity activity, int modeId) {
        if (module != null) {
            StarlightControl.setActiveModule(module);
        }
        onModeChanged(activity, modeId);
    }

    public static void onModeChanged(final Activity activity, final int modeId) {
        sCurrentModeId = modeId;
        StarlightLogger.i("MODE", "Switched to modeId=" + modeId + " (" + currentModeName() + ")");
        if (sMain != null) {
            if (sShutterWatchdogRunnable != null) {
                sMain.removeCallbacks(sShutterWatchdogRunnable);
            }
            sMain.post(() -> {
                Activity act = activity != null ? activity : currentActivity();
                if (act != null && !act.isFinishing()) {
                    syncOptionalOverlays(act);
                }
            });
        }
    }

    /**
     * Hooked from CameraSnapView.setClickEnable(Z)V: if the shutter button stays disabled
     * after capture (e.g., Night mode or Ultra HD waiting on a missing MIVI callback),
     * automatically restores clickability so the camera never freezes permanently.
     */
    public static void onShutterClickStateChanged(final View snapView, final boolean enabled) {
        if (snapView == null || sWatchdogRestoring) return;
        sLastSnapView = new WeakReference<>(snapView);
        if (sMain == null) {
            sMain = new Handler(Looper.getMainLooper());
        }
        if (sShutterWatchdogRunnable != null) {
            sMain.removeCallbacks(sShutterWatchdogRunnable);
            sShutterWatchdogRunnable = null;
        }
        if (enabled) {
            return;
        }
        // Longer grace window for Night / Long Exposure multi-frame capture; fast 1.8s recovery for Photo/Ultra HD
        final long timeoutMs = (sCurrentModeId == MODE_LONG_EXPOSURE) ? 5500L
                : (sCurrentModeId == MODE_NIGHT ? 2800L : 1800L);
        sShutterWatchdogRunnable = () -> {
            View v = sLastSnapView == null ? null : sLastSnapView.get();
            if (v == null || !v.isAttachedToWindow()) return;
            try {
                sWatchdogRestoring = true;
                v.setClickable(true);
                v.setEnabled(true);
                try {
                    v.getClass().getMethod("setClickEnable", boolean.class).invoke(v, Boolean.TRUE);
                } catch (Throwable ignored) {
                }
                StarlightLogger.w("SHUTTER", "Recovered stuck disabled shutter after "
                        + timeoutMs + "ms in mode=" + currentModeName() + " (" + sCurrentModeId + ")");
            } catch (Throwable ignored) {
            } finally {
                sWatchdogRestoring = false;
            }
        };
        sMain.postDelayed(sShutterWatchdogRunnable, timeoutMs);
    }

    public static void injectMainSettings(Object preferenceFragment) {
        if (preferenceFragment == null) return;
        try {
            Object screen = extractPreferenceScreen(preferenceFragment);
            StarlightSettings.inject(preferenceFragment, screen);
        } catch (Throwable t) {
            Log.w(TAG, "injectMainSettings(1): " + t.getMessage());
        }
    }

    public static void injectMainSettings(Object preferenceFragment, Object screen) {
        if (screen == null && preferenceFragment != null) {
            screen = extractPreferenceScreen(preferenceFragment);
        }
        StarlightSettings.inject(preferenceFragment, screen);
    }

    public static void injectVideoSettings(Object preferenceFragment) {
        if (preferenceFragment == null) return;
        try {
            Object screen = extractPreferenceScreen(preferenceFragment);
            StarlightSettings.injectVideoSettings(preferenceFragment, screen);
        } catch (Throwable t) {
            Log.w(TAG, "injectVideoSettings(1): " + t.getMessage());
        }
    }

    public static void injectVideoSettings(Object preferenceFragment, Object screen) {
        if (screen == null && preferenceFragment != null) {
            screen = extractPreferenceScreen(preferenceFragment);
        }
        StarlightSettings.injectVideoSettings(preferenceFragment, screen);
    }

    private static Object extractPreferenceScreen(Object preferenceFragment) {
        try {
            Object s = preferenceFragment.getClass().getMethod("getPreferenceScreen").invoke(preferenceFragment);
            if (s != null) return s;
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cur = preferenceFragment.getClass();
            while (cur != null && cur != Object.class) {
                for (Field f : cur.getDeclaredFields()) {
                    if (f.getType().getName().endsWith("PreferenceScreen")) {
                        f.setAccessible(true);
                        Object v = f.get(preferenceFragment);
                        if (v != null) return v;
                    }
                }
                cur = cur.getSuperclass();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Lazy-mounts ONLY the optional System Status Overlay (HUD) when explicitly toggled ON in Settings.
     * When OFF (default), zero extra views are added to the camera hierarchy.
     */
    static void syncOptionalOverlays(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        View raw = activity.findViewById(android.R.id.content);
        if (raw instanceof FrameLayout) {
            FrameLayout host = (FrameLayout) raw;
            StarlightStatsHud.ensureAttached(activity, host, getStatusBarTop(activity));
        }
        StarlightStatsHud.refresh(activity);
    }

    static int getStatusBarTop(Context ctx) {
        int statusBarH = dp(ctx, 28);
        try {
            int resId = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) {
                int px = ctx.getResources().getDimensionPixelSize(resId);
                if (px > 0) statusBarH = px;
            }
        } catch (Throwable ignored) {
        }
        int cutoutTop = 0;
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try {
                Activity act = (ctx instanceof Activity) ? (Activity) ctx : currentActivity();
                if (act != null && act.getWindow() != null && act.getWindow().getDecorView() != null) {
                    android.view.WindowInsets insets = act.getWindow().getDecorView().getRootWindowInsets();
                    if (insets != null && insets.getDisplayCutout() != null) {
                        cutoutTop = insets.getDisplayCutout().getSafeInsetTop();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return Math.max(statusBarH, cutoutTop) + dp(ctx, 4);
    }

    public static void refreshToolbarVisuals() {
        Context ctx = sAppContext;
        if (ctx != null) {
            StarlightStatsHud.refresh(ctx);
            applySystemAccelerationPolicy(ctx);
        }
    }

    public static void refreshLiveHud() {
        StarlightSettings.refreshAllSummaries();
    }

    public static void progress(final boolean running, final int percent) {
        // Pure stock UI mode: progress is shown via Android live notification in StarlightProgressUi.
    }

    public static void status(final String text) {
        if (text == null || text.isEmpty()) return;
        Log.i(TAG, text);
        if (sAppContext != null) {
            toast(sAppContext, text);
        }
    }

    private static void registerMediaObservers(Context context) {
        if (context == null || sObserversRegistered) return;
        try {
            sPhotoObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (sAppContext == null) return;
                    final Context app = sAppContext;
                    final boolean autoUpscale = prefs(app).getBoolean(KEY_AUTO, false);
                    final boolean standaloneLut = !autoUpscale
                            && StarlightFilterEngine.isGpuFallbackActive(app)
                            && StarlightFilterEngine.hasActiveLut();
                    if (!autoUpscale && !standaloneLut) return;
                    if (sMain != null) {
                        if (sAutoPhotoRunnable != null) sMain.removeCallbacks(sAutoPhotoRunnable);
                        // Wait so Xiaomi's stock multi-frame processing & MediaStore write finish first
                        sAutoPhotoRunnable = autoUpscale
                                ? () -> StarlightUpscale.autoPhoto(app)
                                : () -> StarlightUpscale.applyStandaloneFallbackLut(app);
                        sMain.postDelayed(sAutoPhotoRunnable, 1600L);
                    }
                }
            };
            context.getContentResolver().registerContentObserver(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, sPhotoObserver);
            sObserversRegistered = true;
        } catch (Throwable t) {
            Log.w(TAG, "registerMediaObservers: " + t.getMessage());
        }
    }

    private static void unregisterMediaObservers(Context context) {
        if (context == null || !sObserversRegistered) return;
        try {
            if (sPhotoObserver != null) {
                context.getContentResolver().unregisterContentObserver(sPhotoObserver);
            }
        } catch (Throwable ignored) {
        }
        sObserversRegistered = false;
    }

    private static boolean isVideoMode(int modeId) {
        return modeId == MODE_VIDEO || modeId == MODE_PRO_VIDEO
                || modeId == MODE_FAST_MOTION || modeId == MODE_SLOW_MOTION
                || modeId == MODE_DUAL_VIDEO || modeId == MODE_MOVIE || modeId == MODE_MOVIE_ALT
                || modeId == MODE_FUN || modeId == MODE_LIVE || modeId == MODE_MI_LIVE
                || modeId == MODE_VV || modeId == MODE_VLOG_PRO;
    }

    static int dp(Context context, int value) {
        if (context == null) return value * 3;
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, context.getResources().getDisplayMetrics()));
    }

    static void toast(final Context context, final String text) {
        if (context == null || text == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }

    static void copyToClipboard(Context context, String text) {
        if (context == null || text == null) return;
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Starlight Live URL", text));
            }
        } catch (Throwable ignored) {
        }
    }
}
