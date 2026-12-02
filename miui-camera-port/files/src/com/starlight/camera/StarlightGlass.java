package com.starlight.camera;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Native MIUI Camera 6.1 (Compat22) Full-Skin Runtime, Submenu-Docked StarUpscale/Video SR,
 * Dual-Layer LV/LA Leica Badge Enforcer, Shutter Watchdog & Native-Integrated Live Stream Studio.
 *
 * Compat22 Fixes & Enhancements:
 * - Floating top-bar ✦ button removed completely (zero Photo Flash bar overlap).
 * - Unified Submenu Strip inside FragmentTopMenu anchored cleanly ABOVE the bottom submenu tiles
 *   (zero overlap with Flash bar or bottom Record/Shutter button), switching dynamically between
 *   StarUpscale (Photo/Portrait/Night/Pro) and Video SR (Video/Pro Video/Movie/Slow-Mo).
 * - Dual-layer CV_TYPE white-square killer: intercepts resource bind AND enforces LV/LA badge on
 *   MainTopBarLayout StrikethroughImageView instances (canceling Lottie playback & white tint).
 * - Shutter Watchdog: monitors CameraSnapView.setClickEnable(false) and auto-recovers stuck
 *   disabled shutter states after 1.8s when idle so photos never fail to click.
 * - Native-Integrated Live Stream Studio: hides conflicting MIUI Photo chrome while active and
 *   restores it cleanly on EXIT, with live broadcast timer, quick zoom, bitrate, mic & quick settings.
 * - Hooks Settings -> Video (CameraCamcorderPreferenceFragment) in addition to Settings -> General.
 *
 * Credits: Starlight.
 */
public final class StarlightGlass {
    private static final String TAG = "StarlightGlass";
    public static final String PREFS = "starlight_glass";

    // Unified Starlight Preferences
    public static final String KEY_AUTO = "auto_upscale";
    public static final String KEY_AUTO_VIDEO = "auto_upscale_video";
    public static final String KEY_SCALE = "upscale_scale";
    public static final String KEY_SHARPEN = "upscale_sharpen";
    public static final String KEY_POTATO = "potato_mode";
    public static final String KEY_HW_ACCEL = "hw_accel";
    public static final String KEY_SYS_ACCEL = "sys_accel";
    public static final String KEY_LIVE_NOTIF = "live_upscale_notif";
    public static final String KEY_DELETE_ORIG = "delete_original";
    public static final String KEY_COLOR_PROFILE = "starlight_color_profile";
    public static final String KEY_LEICA_STYLE = "starlight_leica_style";
    public static final String KEY_SMART_NAMING = "smart_object_naming";

    public static final String KEY_UI_THEME = "starlight_ui_theme";
    public static final String KEY_UI_FONT = "starlight_ui_font";
    public static final String KEY_STATS_HUD = "system_stats_hud";

    public static final String KEY_SOUND_PACK = "anime_sound_pack";
    public static final String KEY_UI_SOUNDS = "anime_ui_sounds";

    public static final String KEY_UNLOCK_4K60 = "unlock_4k60";
    public static final String KEY_MAX_1080P_FPS = "max_1080p_fps";
    public static final String KEY_VIDEO_120_HIGHSPEED = "video_120_highspeed_auto";
    public static final String KEY_VIDEO_BITRATE_TIER = "video_bitrate_tier";
    public static final String KEY_DEVICE_PROFILE = "device_profile";
    public static final String KEY_VIDEO_FOV = "video_fov_align";
    public static final String KEY_HIRES_GUARD = "hires_non_zsl_guard";
    public static final String KEY_4K60_GUARD = "video_4k60_crash_guard";

    public static final String KEY_STREAM_TRANSPORT = "live_transport"; // lan | online | dual
    public static final String KEY_PORT = "live_port";
    public static final String KEY_AUTH = "live_auth";
    public static final String KEY_USER = "live_user";
    public static final String KEY_PASS = "live_pass";
    public static final String KEY_ONLINE_URL = "live_online_url";
    public static final String KEY_ONLINE_KEY = "live_online_key";
    public static final String KEY_STREAM_QUALITY = "live_quality";
    public static final String KEY_STREAM_FPS = "live_fps";
    public static final String KEY_STREAM_BITRATE = "live_bitrate";
    public static final String KEY_STREAM_MIC = "live_mic_enabled";
    public static final String KEY_REMOTE_API = "live_remote_api";

    // Verified MIUI Camera 6.1 resource IDs
    private static final int ID_MAIN_TOP_BAR_LAYOUT = 0x7f0b07e6;
    private static final int ID_TOP_MENU_CARD = 0x7f0b07ee;
    private static final int ID_TOP_MENU_SHAPE_BG = 0x7f0b07ef;
    private static final int ID_TOP_MENU_RECYCLER = 0x7f0b07f5;
    private static final int ID_TOP_MENU_CONTAINER = 0x7f0b07f6;

    // Known 83-byte solid-white stub Leica/West Coast drawables in MIUI 6.1 APK
    private static final int ID_CVTYPE_VIBRANT_TOP = 0x7f080433;
    private static final int ID_CVTYPE_AUTH_TOP = 0x7f080435;
    private static final int ID_WEST_COAST_MIN = 0x7f0806c7;
    private static final int ID_WEST_COAST_MAX = 0x7f0806ca;

    // MIUI Camera 6.1 mode IDs
    public static final int MODE_CAPTURE = 163;
    public static final int MODE_VIDEO = 162;
    public static final int MODE_PRO = 167;
    public static final int MODE_FAST_MOTION = 169;
    public static final int MODE_PORTRAIT = 171;
    public static final int MODE_SLOW_MOTION = 172;
    public static final int MODE_NIGHT = 173;
    public static final int MODE_ULTRA_PIXEL = 175;
    public static final int MODE_PRO_VIDEO = 180;
    public static final int MODE_DOCUMENT = 186;
    public static final int MODE_SUPER_MOON = 188;
    public static final int MODE_DUAL_VIDEO = 204;
    public static final int MODE_LONG_EXPOSURE = 205;
    public static final int MODE_MOVIE = 211;
    public static final int MODE_ASSIST_CAM_FRIEND = 226;
    public static final int MODE_MOVIE_ALT = 227;

    private static final int REQ_LIVE = 0x5A17;
    private static final int ACCENT_LEICA_RED = 0xFFCE1126;

    private static WeakReference<Activity> sActivity;
    private static Context sAppContext;
    private static Handler sMain;

    // Unified Submenu Strip (Photo StarUpscale OR Video SR, docked inside FragmentTopMenu)
    private static LinearLayout sSubmenuSrRow;
    private static TextView sSubmenuSrLabel;
    private static TextView sSubmenuSrButton;

    // Native-Integrated Live Stream Studio Views
    private static LinearLayout sLiveStudioTopBar;
    private static View sLiveStudioDot;
    private static TextView sLiveStudioState;
    private static TextView sLiveStudioTimer;
    private static TextView sLiveStudioTransportBadge;
    private static TextView sLiveStudioViewers;
    private static TextView sLiveStudioCfgBtn;
    private static TextView sLiveStudioExitBtn;

    private static LinearLayout sLiveStudioDeck;
    private static TextView sLiveDeckUrl;
    private static TextView sLiveDeckCopyBtn;
    private static TextView[] sLiveZoomBtns;
    private static TextView sLiveDeckFlipBtn;
    private static TextView sLiveDeckFlashBtn;
    private static TextView sLiveDeckQualityBtn;
    private static TextView sLiveDeckFpsBtn;
    private static TextView sLiveDeckBitrateBtn;
    private static TextView sLiveDeckMicBtn;
    private static TextView sLiveDeckSrBtn;
    private static TextView sLiveDeckToggleBtn;
    private static volatile long sLiveStartedUptimeMs = 0L;
    private static Runnable sLiveTimerTicker;

    // Snapshot of hidden MIUI native chrome containers while Live Stream Studio is active
    private static final Map<WeakReference<View>, Integer> sHiddenNativeChrome = new HashMap<>();

    // Shutter Watchdog state (fixes intermittent photo shutter lock-up)
    private static WeakReference<View> sLastSnapView;
    private static Runnable sShutterWatchdogRunnable;
    private static volatile boolean sWatchdogRestoring = false;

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
    private static volatile boolean sTopMenuOpen = false;
    private static volatile boolean sLiveStudioActive = false;
    private static volatile long sLiveStudioEnteredAt = 0L;
    private static volatile float sLiveActiveZoom = 1.0f;
    private static WeakReference<ViewGroup> sLastTopMenuContainer;
    private static WeakReference<Object> sLastTopMenuFragment;

    private StarlightGlass() {
    }

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Activity currentActivity() {
        return sActivity == null ? null : sActivity.get();
    }

    public static int getCurrentModeId() {
        return sLiveStudioActive ? MODE_ASSIST_CAM_FRIEND : sCurrentModeId;
    }

    static String currentModeName() {
        if (sLiveStudioActive || isLiveMode(sCurrentModeId)) return "Live Stream";
        if (sCurrentModeId == MODE_MOVIE || sCurrentModeId == MODE_MOVIE_ALT) return "Movie";
        if (sCurrentModeId == MODE_SLOW_MOTION) return "Slow-Mo";
        if (sCurrentModeId == MODE_PRO_VIDEO) return "Pro Video";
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

    /**
     * Hooked from StrikethroughImageViewHolder, ExtraTopBarImageViewHolder, LabelItemViewMM, and
     * ExtraAdapter in place of LottieAnimationView.setImageResource(int).
     */
    public static void bindTopBarIcon(ImageView view, int resId) {
        if (view == null) {
            return;
        }
        Drawable leica = interceptLeicaDrawable(view.getResources(), resId);
        if (leica != null) {
            boolean authentic = (resId == ID_CVTYPE_AUTH_TOP || resId == 0x7f0806c8 || resId == 0x7f0806ca);
            forceLeicaBadgeOnView(view, authentic, leica);
            return;
        }
        view.setImageResource(resId);
        // Secondary guard: if contentDescription already says Leica Vibrant/Authentic, replace white placeholder!
        CharSequence cd = view.getContentDescription();
        if (cd != null) {
            String lower = cd.toString().toLowerCase(Locale.US);
            if (lower.contains("leica") || lower.contains("vibrant") || lower.contains("authentic")) {
                forceLeicaBadgeOnView(view, lower.contains("authentic") || lower.contains("classic"));
            }
        }
    }

    /**
     * Dual-layer white-square eliminator for StrikethroughImageView / LottieAnimationView CV_TYPE icons.
     * Cancels Lottie animation playback, clears PorterDuff SRC_IN white tint, and binds tint-immune LV/LA badge.
     */
    public static void forceLeicaBadgeOnView(ImageView view, boolean authentic) {
        forceLeicaBadgeOnView(view, authentic, StarlightTheme.createLeicaBadgeDrawable(sAppContext, authentic));
    }

    private static void forceLeicaBadgeOnView(ImageView view, boolean authentic, Drawable badge) {
        if (view == null) {
            return;
        }
        try {
            // Stop LottieAnimationView / StrikethroughImageView composition playback if present
            Method cancel = view.getClass().getMethod("cancelAnimation");
            cancel.invoke(view);
        } catch (Throwable ignored) {
        }
        try {
            view.clearColorFilter();
            view.setColorFilter((android.graphics.ColorFilter) null);
            view.setImageTintList(null);
            view.setBackground(null);
        } catch (Throwable ignored) {
        }
        if (!(view.getDrawable() instanceof StarlightTheme.LeicaBadgeDrawable) || badge != null) {
            view.setImageDrawable(badge != null ? badge : StarlightTheme.createLeicaBadgeDrawable(sAppContext, authentic));
        }
    }

    /**
     * Scans MIUI's MainTopBarLayout (0x7f0b07e6) on layout/mode changes to guarantee that no
     * StrikethroughImageView carrying Leica Vibrant/Authentic (CV_TYPE) ever reverts to a white square.
     */
    private static void enforceTopBarLeicaBadge(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            View topBar = activity.findViewById(ID_MAIN_TOP_BAR_LAYOUT);
            if (topBar instanceof ViewGroup) {
                scanTopBarForLeica((ViewGroup) topBar);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void scanTopBarForLeica(ViewGroup group) {
        int n = group.getChildCount();
        for (int i = 0; i < n; i++) {
            View child = group.getChildAt(i);
            if (child instanceof ImageView) {
                CharSequence cd = child.getContentDescription();
                if (cd != null) {
                    String lower = cd.toString().toLowerCase(Locale.US);
                    if (lower.contains("leica") || lower.contains("vibrant") || lower.contains("authentic")) {
                        boolean authentic = lower.contains("authentic") || lower.contains("classic");
                        forceLeicaBadgeOnView((ImageView) child, authentic);
                    }
                }
            } else if (child instanceof ViewGroup) {
                scanTopBarForLeica((ViewGroup) child);
            }
        }
    }

    /**
     * Shutter Watchdog hooked from CameraSnapView.setClickEnable(boolean).
     * Prevents intermittent unresponsive photo shutter clicks after mode/submenu/Settings transitions.
     */
    public static void onShutterClickStateChanged(final View snapView, boolean enabled) {
        if (snapView == null) {
            return;
        }
        sLastSnapView = new WeakReference<>(snapView);
        if (sMain == null || sWatchdogRestoring) {
            return;
        }
        if (sShutterWatchdogRunnable != null) {
            sMain.removeCallbacks(sShutterWatchdogRunnable);
            sShutterWatchdogRunnable = null;
        }
        if (!enabled) {
            sShutterWatchdogRunnable = () -> {
                View target = sLastSnapView == null ? null : sLastSnapView.get();
                if (target == null || !target.isAttachedToWindow() || !target.isShown()) {
                    return;
                }
                if (sLiveStudioActive) {
                    return;
                }
                // Auto-unstick CameraSnapView if MIUI left clicks disabled for > 1.8s
                try {
                    sWatchdogRestoring = true;
                    target.setEnabled(true);
                    target.setClickable(true);
                    try {
                        Method setClickEnable = target.getClass().getMethod("setClickEnable", boolean.class);
                        setClickEnable.invoke(target, true);
                    } catch (Throwable ignored) {
                    }
                    StarlightLogger.i("SHUTTER", "Watchdog auto-restored idle CameraSnapView click enable");
                } catch (Throwable ignored) {
                } finally {
                    sWatchdogRestoring = false;
                }
            };
            sMain.postDelayed(sShutterWatchdogRunnable, 1800L);
        }
    }

    private static void nudgeShutterReady() {
        View target = sLastSnapView == null ? null : sLastSnapView.get();
        if (target == null || !target.isAttachedToWindow() || sLiveStudioActive) {
            return;
        }
        try {
            sWatchdogRestoring = true;
            target.setEnabled(true);
            target.setClickable(true);
            try {
                Method m = target.getClass().getMethod("setClickEnable", boolean.class);
                m.invoke(target, true);
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        } finally {
            sWatchdogRestoring = false;
        }
    }

    public static Drawable interceptLeicaDrawable(Resources res, int resId) {
        if (resId == 0) {
            return null;
        }
        if (resId == ID_CVTYPE_VIBRANT_TOP) {
            return StarlightTheme.createLeicaBadgeDrawable(sAppContext, false);
        }
        if (resId == ID_CVTYPE_AUTH_TOP) {
            return StarlightTheme.createLeicaBadgeDrawable(sAppContext, true);
        }
        if (resId >= ID_WEST_COAST_MIN && resId <= ID_WEST_COAST_MAX) {
            boolean authentic = (resId == 0x7f0806c8 || resId == 0x7f0806ca);
            return StarlightTheme.createLeicaBadgeDrawable(sAppContext, authentic);
        }
        if (res != null) {
            try {
                String entry = res.getResourceEntryName(resId);
                if (entry != null) {
                    String lower = entry.toLowerCase(Locale.US);
                    if (lower.contains("west_coast") || lower.contains("ic_cvtype_item_1_top")
                            || lower.contains("ic_cvtype_item_2_top")) {
                        boolean authentic = lower.contains("queen") || lower.contains("item_2")
                                || lower.contains("classic") || lower.contains("auth");
                        return StarlightTheme.createLeicaBadgeDrawable(sAppContext, authentic);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static Drawable safeFallbackDrawable(Resources res, int resId, Resources.Theme theme) {
        Drawable leica = interceptLeicaDrawable(res, resId);
        if (leica != null) {
            return leica;
        }
        if (res != null && resId != 0) {
            try {
                Drawable d = res.getDrawable(resId, theme);
                if (d != null) {
                    return d;
                }
            } catch (Throwable t) {
                StarlightLogger.w("OBFU", "safeFallbackDrawable(0x"
                        + Integer.toHexString(resId) + "): " + t.getMessage());
            }
        }
        return new ColorDrawable(Color.TRANSPARENT);
    }

    public static boolean is4k60Unlocked() {
        return is4k60Unlocked(sAppContext);
    }

    static boolean is4k60Unlocked(Context ctx) {
        return ctx == null || prefs(ctx).getBoolean(KEY_UNLOCK_4K60, true);
    }

    public static boolean isHighFpsUnlocked() {
        return getTarget1080pMaxFps(sAppContext) >= 120;
    }

    static int getTarget1080pMaxFps(Context ctx) {
        if (ctx == null) {
            return 120;
        }
        return prefs(ctx).getInt(KEY_MAX_1080P_FPS, 120);
    }

    public static void install(Activity activity) {
        if (activity == null || !"com.android.camera.Camera".equals(activity.getClass().getName())) {
            return;
        }
        sActivity = new WeakReference<>(activity);
        sAppContext = activity.getApplicationContext();
        sMain = new Handler(Looper.getMainLooper());
        StarlightLogger.init(sAppContext);
        StarlightFilterEngine.init(sAppContext);
        StarlightHalGuard.init(sAppContext);
        StarlightSounds.init(sAppContext);
        StarlightObjectTagger.init(sAppContext);
        registerMediaObservers(sAppContext);
        StarlightLogger.i("LIFECYCLE", "Camera.install compat22 theme=" + StarlightTheme.activeTheme(sAppContext)
                + " font=" + StarlightTheme.activeFont(sAppContext)
                + " sound=" + StarlightSounds.activePack(sAppContext)
                + " gpuLutFallback=" + StarlightFilterEngine.isGpuFallbackActive(sAppContext));
        activity.getWindow().getDecorView().post(() -> {
            Activity current = currentActivity();
            if (current != null && !current.isFinishing()) {
                attachNativeControls(current);
                applyModeVisibility(getCurrentModeId());
                StarlightTheme.applyToCameraChrome(current);
                enforceTopBarLeicaBadge(current);
                StarlightStatsHud.refresh(current);
            }
        });
    }

    public static void onResume(Activity activity) {
        if (activity == null || !"com.android.camera.Camera".equals(activity.getClass().getName())) {
            return;
        }
        sActivity = new WeakReference<>(activity);
        sAppContext = activity.getApplicationContext();
        StarlightLogger.init(sAppContext);
        StarlightFilterEngine.init(sAppContext);
        StarlightHalGuard.init(sAppContext);
        StarlightSounds.init(sAppContext);
        StarlightObjectTagger.init(sAppContext);
        StarlightStatsHud.refresh(sAppContext);
        StarlightLogger.i("LIFECYCLE", "Camera.onResume mode=" + getCurrentModeId() + "(" + currentModeName() + ")");
        if (sMain != null) {
            sMain.post(() -> {
                alignHudAndProgressToTopBar(activity);
                applyModeVisibility(getCurrentModeId());
                StarlightTheme.applyToCameraChrome(activity);
                enforceTopBarLeicaBadge(activity);
                refreshToolbarVisuals();
                refreshLiveHud();
                sMain.postDelayed(StarlightGlass::nudgeShutterReady, 350L);
            });
        }
    }

    public static void onPause(Activity activity) {
        StarlightStatsHud.pause();
        stopLiveTimerTicker();
    }

    public static void onDestroy(Activity activity) {
        if (activity == null) {
            return;
        }
        Activity current = currentActivity();
        if (current != null && current != activity) {
            return;
        }
        stopLiveTimerTicker();
        restoreNativeChromeAfterLive();
        unregisterMediaObservers(sAppContext);
        StarlightStatsHud.destroy();
        StarlightProgressUi.destroy();
        sSubmenuSrRow = null;
        sSubmenuSrLabel = null;
        sSubmenuSrButton = null;
        sLiveStudioTopBar = null;
        sLiveStudioDot = null;
        sLiveStudioState = null;
        sLiveStudioTimer = null;
        sLiveStudioTransportBadge = null;
        sLiveStudioViewers = null;
        sLiveStudioCfgBtn = null;
        sLiveStudioExitBtn = null;
        sLiveStudioDeck = null;
        sLiveDeckUrl = null;
        sLiveDeckCopyBtn = null;
        sLiveZoomBtns = null;
        sLiveDeckFlipBtn = null;
        sLiveDeckFlashBtn = null;
        sLiveDeckQualityBtn = null;
        sLiveDeckFpsBtn = null;
        sLiveDeckBitrateBtn = null;
        sLiveDeckMicBtn = null;
        sLiveDeckSrBtn = null;
        sLiveDeckToggleBtn = null;
        sStatusPill = null;
        sProgressTrack = null;
        sProgressFill = null;
        sLastTopMenuContainer = null;
        sLastTopMenuFragment = null;
        sLastSnapView = null;
        sTopMenuOpen = false;
        sLiveStudioActive = false;
        sActivity = null;
    }

    public static void onModeChanged(final Activity activity, final int modeId) {
        long sinceLiveEnter = SystemClock.uptimeMillis() - sLiveStudioEnteredAt;
        if (isLiveMode(modeId)) {
            sLiveStudioActive = true;
            sLiveStudioEnteredAt = SystemClock.uptimeMillis();
        } else if (sLiveStudioActive && sinceLiveEnter < 2200L) {
            StarlightLogger.i("LIVE", "Ignoring transient mode bounce to " + modeId + " while Live Studio initializes");
            return;
        } else {
            sLiveStudioActive = false;
        }

        sCurrentModeId = modeId;
        sTopMenuOpen = false;
        StarlightLogger.i("MODE", "Switched to modeId=" + modeId + " (" + currentModeName() + ")");
        if (sMain == null) {
            return;
        }
        sMain.post(() -> {
            Activity act = activity != null ? activity : currentActivity();
            if (act != null && !act.isFinishing()) {
                attachNativeControls(act);
                alignHudAndProgressToTopBar(act);
                applyModeVisibility(getCurrentModeId());
                updateSubmenuStarlightStrip(act, false);
                StarlightTheme.applyToCameraChrome(act);
                enforceTopBarLeicaBadge(act);
                StarlightStatsHud.refresh(act);
                refreshLiveHud();
                if (sLiveStudioActive) {
                    status("Starlight Live Studio Ready");
                } else {
                    sMain.postDelayed(StarlightGlass::nudgeShutterReady, 300L);
                }
            }
        });
    }

    /**
     * Hooked from FragmentTopMenu (show(), refreshTopMenu(), ii() = open; dismiss() = closed).
     */
    public static void onTopMenuChanged(final Object fragmentTopMenu, final boolean showing) {
        sTopMenuOpen = showing;
        if (fragmentTopMenu != null) {
            sLastTopMenuFragment = new WeakReference<>(fragmentTopMenu);
        }
        StarlightLogger.i("UI", "FragmentTopMenu showing=" + showing + " mode=" + sCurrentModeId);
        if (sMain == null) {
            return;
        }
        sMain.post(() -> {
            Activity act = currentActivity();
            if (act == null || act.isFinishing()) {
                return;
            }
            ViewGroup menuContainer = extractTopMenuContainer(fragmentTopMenu, act);
            if (menuContainer != null) {
                sLastTopMenuContainer = new WeakReference<>(menuContainer);
            }
            updateSubmenuStarlightStrip(act, showing);
            if (showing) {
                StarlightTheme.applyToCameraChrome(act);
            } else {
                sMain.postDelayed(StarlightGlass::nudgeShutterReady, 220L);
            }
        });
    }

    public static void openLiveMode(Activity activity) {
        StarlightLogger.i("LIVE", "openLiveMode invoked -> launching native-integrated Live Studio");
        sLiveStudioActive = true;
        sLiveStudioEnteredAt = SystemClock.uptimeMillis();
        onModeChanged(activity, MODE_ASSIST_CAM_FRIEND);
    }

    private static void exitLiveStudio(Activity activity) {
        StarlightLogger.i("LIVE", "Exiting Live Stream Studio -> restoring native camera chrome");
        sLiveStudioActive = false;
        sCurrentModeId = MODE_CAPTURE;
        stopLiveTimerTicker();
        if (sMain != null) {
            sMain.post(() -> {
                restoreNativeChromeAfterLive();
                applyModeVisibility(MODE_CAPTURE);
                if (activity != null && !activity.isFinishing()) {
                    StarlightTheme.applyToCameraChrome(activity);
                    enforceTopBarLeicaBadge(activity);
                    StarlightStatsHud.refresh(activity);
                }
                nudgeShutterReady();
                status(StarlightLiveService.isRunning()
                        ? "Live Studio minimized (Stream stays active)"
                        : "Exited Live Stream Studio");
            });
        }
    }

    public static void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_LIVE) {
            return;
        }
        Activity activity = currentActivity();
        if (activity == null) {
            return;
        }
        if (resultCode == Activity.RESULT_OK && data != null) {
            sLiveStartedUptimeMs = SystemClock.uptimeMillis();
            StarlightLiveService.start(activity, resultCode, data);
            startLiveTimerTicker();
            status("Live broadcast starting...");
            refreshLiveHud();
        } else {
            status("Screen capture permission denied");
            toast(activity, "Screen capture permission denied");
        }
    }

    public static void injectMainSettings(Object preferenceFragment) {
        if (preferenceFragment == null) {
            return;
        }
        try {
            Object screen = extractPreferenceScreen(preferenceFragment);
            StarlightSettings.inject(preferenceFragment, screen);
        } catch (Throwable t) {
            Log.w(TAG, "injectMainSettings(1): " + t.getMessage());
        }
    }

    public static void injectMainSettings(Object preferenceFragment, Object screen) {
        StarlightSettings.inject(preferenceFragment, screen);
    }

    /**
     * Hooked from CameraCamcorderPreferenceFragment (Settings -> Video tab).
     */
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
            java.lang.reflect.Field f = findField(preferenceFragment.getClass(), "q");
            if (f != null) return f.get(preferenceFragment);
        } catch (Throwable ignored) {
        }
        return null;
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

    private static ViewGroup extractTopMenuContainer(Object fragmentTopMenu, Activity act) {
        if (fragmentTopMenu != null) {
            for (String fieldName : new String[]{"p", "q"}) {
                try {
                    java.lang.reflect.Field f = findField(fragmentTopMenu.getClass(), fieldName);
                    if (f != null) {
                        Object v = f.get(fragmentTopMenu);
                        if (v instanceof ViewGroup) {
                            return (ViewGroup) v;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (act != null) {
            View card = act.findViewById(ID_TOP_MENU_CARD);
            if (card instanceof ViewGroup) {
                return (ViewGroup) card;
            }
            View found = act.findViewById(ID_TOP_MENU_CONTAINER);
            if (found instanceof ViewGroup) {
                return (ViewGroup) found;
            }
        }
        return sLastTopMenuContainer == null ? null : sLastTopMenuContainer.get();
    }

    public static void applyGlassIntensity(Context context) {
        refreshToolbarVisuals();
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
            StarlightTheme.Palette pal = StarlightTheme.palette(ctx);

            boolean videoMode = isVideoMode(sCurrentModeId);
            if (sSubmenuSrLabel != null) {
                sSubmenuSrLabel.setText(videoMode
                        ? "\u2726 VIDEO SR \u00b7 ADRENO GPU"
                        : "\u2726 STARUPSCALE \u00b7 ADRENO GPU");
                sSubmenuSrLabel.setTextColor(pal.textPrimary);
                StarlightTheme.applyFont(sSubmenuSrLabel, ctx, true, true);
            }
            if (sSubmenuSrButton != null) {
                boolean active = videoMode
                        ? p.getBoolean(KEY_AUTO_VIDEO, false)
                        : p.getBoolean(KEY_AUTO, false);
                styleNativeTopChip(ctx, sSubmenuSrButton, active, active ? "SR ON" : "SR OFF");
            }
            if (sSubmenuSrRow != null) {
                sSubmenuSrRow.setBackground(StarlightTheme.makeCardBg(ctx, dp(ctx, 16)));
            }
            if (sStatusPill != null) {
                sStatusPill.setTextColor(pal.textPrimary);
                sStatusPill.setBackground(StarlightTheme.makeCardBg(ctx, dp(ctx, 18)));
                StarlightTheme.applyFont(sStatusPill, ctx, true, true);
            }
            if (sProgressFill != null) {
                sProgressFill.setBackgroundColor(StarlightTheme.highlightColor(ctx));
            }
            refreshLiveHud();
            StarlightProgressUi.refreshTheme(ctx);
            Activity act = currentActivity();
            if (act != null && !act.isFinishing()) {
                StarlightTheme.applyToCameraChrome(act);
                enforceTopBarLeicaBadge(act);
                StarlightStatsHud.refreshTheme(act);
            }
        });
    }

    public static void refreshLiveHud() {
        if (sMain == null) {
            return;
        }
        sMain.post(() -> {
            Context ctx = sAppContext;
            if (ctx == null || sLiveStudioTopBar == null || sLiveStudioDeck == null) {
                return;
            }
            StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
            SharedPreferences p = prefs(ctx);
            boolean live = StarlightLiveService.isRunning();
            int viewers = StarlightLiveService.getClientCount();
            String transport = p.getString(KEY_STREAM_TRANSPORT, "lan").toUpperCase(Locale.US);

            sLiveStudioTopBar.setBackground(StarlightTheme.makeCardBg(ctx, dp(ctx, 18)));
            sLiveStudioDeck.setBackground(StarlightTheme.makeCardBg(ctx, dp(ctx, 22)));

            if (sLiveStudioDot != null) {
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(live ? ACCENT_LEICA_RED : 0xFF6B7280);
                sLiveStudioDot.setBackground(dotBg);
            }
            if (sLiveStudioState != null) {
                sLiveStudioState.setText(live ? "ON AIR" : "STANDBY");
                sLiveStudioState.setTextColor(live ? 0xFFFF5252 : pal.textPrimary);
                StarlightTheme.applyFont(sLiveStudioState, ctx, true, true);
            }
            if (sLiveStudioTimer != null) {
                if (live && sLiveStartedUptimeMs > 0L) {
                    long sec = Math.max(0L, (SystemClock.uptimeMillis() - sLiveStartedUptimeMs) / 1000L);
                    sLiveStudioTimer.setText(String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L));
                    sLiveStudioTimer.setVisibility(View.VISIBLE);
                } else {
                    sLiveStudioTimer.setText("00:00");
                    sLiveStudioTimer.setVisibility(View.GONE);
                }
                sLiveStudioTimer.setTextColor(pal.textPrimary);
                StarlightTheme.applyFont(sLiveStudioTimer, ctx, true, true);
            }
            if (sLiveStudioTransportBadge != null) {
                sLiveStudioTransportBadge.setText(transport);
                sLiveStudioTransportBadge.setTextColor(pal.textPrimary);
                sLiveStudioTransportBadge.setBackground(StarlightTheme.makeSurfacePillBg(ctx, dp(ctx, 10), pal.border));
                StarlightTheme.applyFont(sLiveStudioTransportBadge, ctx, true, true);
            }
            if (sLiveStudioViewers != null) {
                sLiveStudioViewers.setText(viewers + (viewers == 1 ? " LIVE" : " LIVE"));
                sLiveStudioViewers.setTextColor(pal.textSecondary);
                StarlightTheme.applyFont(sLiveStudioViewers, ctx, false, true);
            }
            if (sLiveStudioCfgBtn != null) {
                sLiveStudioCfgBtn.setTextColor(pal.textPrimary);
                sLiveStudioCfgBtn.setBackground(StarlightTheme.makeSurfacePillBg(ctx, dp(ctx, 12), pal.border));
                StarlightTheme.applyFont(sLiveStudioCfgBtn, ctx, true, true);
            }
            if (sLiveStudioExitBtn != null) {
                sLiveStudioExitBtn.setTextColor(pal.textPrimary);
                sLiveStudioExitBtn.setBackground(StarlightTheme.makeSurfacePillBg(ctx, dp(ctx, 12), pal.border));
                StarlightTheme.applyFont(sLiveStudioExitBtn, ctx, true, true);
            }

            if (sLiveDeckUrl != null) {
                String url = "online".equalsIgnoreCase(transport)
                        ? p.getString(KEY_ONLINE_URL, "")
                        : StarlightLiveService.getUrl(ctx);
                if (url == null || url.trim().isEmpty()) {
                    url = StarlightLiveService.getUrl(ctx);
                }
                sLiveDeckUrl.setText(url);
                sLiveDeckUrl.setTextColor(pal.textPrimary);
                StarlightTheme.applyFont(sLiveDeckUrl, ctx, false, false);
            }
            if (sLiveDeckCopyBtn != null) {
                sLiveDeckCopyBtn.setTextColor(pal.textPrimary);
                sLiveDeckCopyBtn.setBackground(StarlightTheme.makeSurfacePillBg(ctx, dp(ctx, 12), pal.border));
                StarlightTheme.applyFont(sLiveDeckCopyBtn, ctx, true, true);
            }

            if (sLiveZoomBtns != null) {
                float[] zooms = {0.6f, 1.0f, 2.0f, 3.0f};
                for (int i = 0; i < sLiveZoomBtns.length && i < zooms.length; i++) {
                    boolean active = Math.abs(sLiveActiveZoom - zooms[i]) < 0.15f;
                    styleDeckQuickPill(ctx, sLiveZoomBtns[i], active);
                }
            }
            if (sLiveDeckFlipBtn != null) {
                styleDeckQuickPill(ctx, sLiveDeckFlipBtn, false);
            }
            if (sLiveDeckFlashBtn != null) {
                styleDeckQuickPill(ctx, sLiveDeckFlashBtn, false);
            }

            String q = p.getString(KEY_STREAM_QUALITY, "720p15");
            String resTag = q.startsWith("1080") ? "1080P" : (q.startsWith("540") || q.startsWith("480") ? "540P" : "720P");
            int fps = p.getInt(KEY_STREAM_FPS, q.endsWith("24") ? 24 : 15);
            String br = p.getString(KEY_STREAM_BITRATE, "4M");
            boolean micOn = p.getBoolean(KEY_STREAM_MIC, true);

            if (sLiveDeckQualityBtn != null) {
                sLiveDeckQualityBtn.setText(resTag);
                styleDeckQuickPill(ctx, sLiveDeckQualityBtn, false);
            }
            if (sLiveDeckFpsBtn != null) {
                sLiveDeckFpsBtn.setText(fps + "F");
                styleDeckQuickPill(ctx, sLiveDeckFpsBtn, false);
            }
            if (sLiveDeckBitrateBtn != null) {
                sLiveDeckBitrateBtn.setText(br);
                styleDeckQuickPill(ctx, sLiveDeckBitrateBtn, false);
            }
            if (sLiveDeckMicBtn != null) {
                sLiveDeckMicBtn.setText(micOn ? "MIC ON" : "MUTED");
                styleDeckQuickPill(ctx, sLiveDeckMicBtn, micOn);
            }
            if (sLiveDeckSrBtn != null) {
                boolean srOn = p.getBoolean(KEY_AUTO, false);
                sLiveDeckSrBtn.setText(srOn ? "\u2726 SR" : "\u2726 SR");
                styleDeckQuickPill(ctx, sLiveDeckSrBtn, srOn);
            }
            if (sLiveDeckToggleBtn != null) {
                if (live) {
                    sLiveDeckToggleBtn.setText("\u25a0  STOP LIVE BROADCAST");
                    sLiveDeckToggleBtn.setTextColor(0xFFFFFFFF);
                    sLiveDeckToggleBtn.setBackground(StarlightTheme.makeDangerPillBg(ctx, dp(ctx, 16)));
                } else {
                    sLiveDeckToggleBtn.setText("\u25cf  GO LIVE");
                    sLiveDeckToggleBtn.setTextColor(pal.onPrimary);
                    sLiveDeckToggleBtn.setBackground(StarlightTheme.makePillBg(ctx, dp(ctx, 16), true));
                }
                StarlightTheme.applyFont(sLiveDeckToggleBtn, ctx, true, true);
            }
        });
    }

    private static void startLiveTimerTicker() {
        stopLiveTimerTicker();
        if (sMain == null) return;
        sLiveTimerTicker = new Runnable() {
            @Override
            public void run() {
                if (!StarlightLiveService.isRunning() || !sLiveStudioActive) {
                    return;
                }
                refreshLiveHud();
                if (sMain != null) {
                    sMain.postDelayed(this, 1000L);
                }
            }
        };
        sMain.postDelayed(sLiveTimerTicker, 1000L);
    }

    private static void stopLiveTimerTicker() {
        if (sMain != null && sLiveTimerTicker != null) {
            sMain.removeCallbacks(sLiveTimerTicker);
            sLiveTimerTicker = null;
        }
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
            sStatusPill.animate().alpha(1.0f).setDuration(160).start();
            sHideStatus = () -> {
                if (sStatusPill != null) {
                    sStatusPill.animate().alpha(0.0f).setDuration(220).withEndAction(() -> {
                        if (sStatusPill != null) {
                            sStatusPill.setVisibility(View.GONE);
                        }
                    }).start();
                }
            };
            sMain.postDelayed(sHideStatus, 3200L);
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
                    if (sAppContext == null) {
                        return;
                    }
                    final Context app = sAppContext;
                    final boolean doAutoSr = prefs(app).getBoolean(KEY_AUTO, false);
                    final boolean doSmartName = StarlightObjectTagger.isEnabled(app);
                    if (!doAutoSr && !doSmartName) {
                        return;
                    }
                    if (sMain != null) {
                        if (sAutoPhotoRunnable != null) {
                            sMain.removeCallbacks(sAutoPhotoRunnable);
                        }
                        sAutoPhotoRunnable = () -> {
                            if (doSmartName) {
                                StarlightObjectTagger.tagLatestPhotoAsync(app);
                            }
                            if (doAutoSr) {
                                sMain.postDelayed(() -> StarlightUpscale.autoPhoto(app), doSmartName ? 600L : 0L);
                            }
                        };
                        sMain.postDelayed(sAutoPhotoRunnable, 1900L);
                    }
                }
            };
            sVideoObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    if (sAppContext == null) {
                        return;
                    }
                    final Context app = sAppContext;
                    final boolean doAutoVideo = prefs(app).getBoolean(KEY_AUTO_VIDEO, false);
                    final boolean doSmartName = StarlightObjectTagger.isEnabled(app);
                    if (!doAutoVideo && !doSmartName) {
                        return;
                    }
                    if (sMain != null) {
                        if (sAutoVideoRunnable != null) {
                            sMain.removeCallbacks(sAutoVideoRunnable);
                        }
                        sAutoVideoRunnable = () -> {
                            if (doSmartName) {
                                StarlightObjectTagger.tagLatestVideoAsync(app);
                            }
                            if (doAutoVideo) {
                                sMain.postDelayed(() -> StarlightUpscale.autoVideo(app), doSmartName ? 700L : 0L);
                            }
                        };
                        sMain.postDelayed(sAutoVideoRunnable, 2400L);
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

    private static void attachNativeControls(final Activity activity) {
        try {
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content == null) {
                content = (ViewGroup) activity.getWindow().getDecorView();
            }
            if (content.findViewWithTag("starlight_native_host") != null) {
                alignHudAndProgressToTopBar(activity);
                enforceTopBarLeicaBadge(activity);
                refreshToolbarVisuals();
                refreshLiveHud();
                return;
            }

            FrameLayout host = new FrameLayout(activity);
            host.setTag("starlight_native_host");
            host.setClickable(false);
            host.setFocusable(false);

            int topInset = statusBarHeight(activity) + dp(activity, 20);
            int navBottom = navigationBarHeight(activity);

            // Watch MainTopBarLayout layout passes for HUD alignment & Leica LV/LA badge enforcement
            View nativeTopBar = activity.findViewById(ID_MAIN_TOP_BAR_LAYOUT);
            if (nativeTopBar != null) {
                nativeTopBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
                    alignHudAndProgressToTopBar(activity);
                    enforceTopBarLeicaBadge(activity);
                });
            }

            // 1. Redesigned System Stats HUD (SoC °C · Adreno GPU · RAM · Battery %) centered above chevron
            TextView hudView = StarlightStatsHud.createView(activity);
            int hudTop = Math.max(dp(activity, 4), statusBarHeight(activity) - dp(activity, 2));
            host.addView(hudView, StarlightStatsHud.createLayoutParams(activity, hudTop));

            // 2. Opaque Pro Processing Ring Capsule
            LinearLayout progressCapsule = StarlightProgressUi.createOverlayView(activity);
            host.addView(progressCapsule, StarlightProgressUi.createLayoutParams(activity, topInset + dp(activity, 56)));

            // 3. Native-Integrated Live Stream Studio Environment (Header + Expanded Broadcast Deck)
            buildLiveStudioViews(activity, host, statusBarHeight(activity), navBottom);

            // 4. Slim opaque status pill & top hairline progress indicator
            StarlightTheme.Palette pal = StarlightTheme.palette(activity);
            TextView pill = new TextView(activity);
            pill.setTextColor(pal.textPrimary);
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            StarlightTheme.applyFont(pill, activity, true, true);
            pill.setGravity(Gravity.CENTER);
            pill.setPadding(dp(activity, 14), dp(activity, 7), dp(activity, 14), dp(activity, 7));
            pill.setBackground(StarlightTheme.makeCardBg(activity, dp(activity, 18)));
            pill.setElevation(dp(activity, 6));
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
            track.setBackgroundColor(0x40FFFFFF);
            track.setVisibility(View.GONE);
            View fill = new View(activity);
            fill.setBackgroundColor(StarlightTheme.highlightColor(activity));
            track.addView(fill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
            FrameLayout.LayoutParams trackLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 3), Gravity.TOP);
            trackLp.topMargin = statusBarHeight(activity);
            host.addView(track, trackLp);
            sProgressTrack = track;
            sProgressFill = fill;

            content.addView(host, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            alignHudAndProgressToTopBar(activity);
            refreshToolbarVisuals();
            refreshLiveHud();
        } catch (Throwable t) {
            Log.e(TAG, "attachNativeControls", t);
        }
    }

    private static void buildLiveStudioViews(final Activity activity, FrameLayout host,
                                             int statusBarH, int navBarH) {
        // --- A. Top Broadcast Header ---
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setTag("starlight_live_studio_header");
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 8), dp(activity, 8));
        topBar.setBackground(StarlightTheme.makeCardBg(activity, dp(activity, 18)));
        topBar.setElevation(dp(activity, 10));
        topBar.setClickable(true);
        topBar.setVisibility(View.GONE);

        View dot = new View(activity);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(activity, 9), dp(activity, 9));
        dotLp.rightMargin = dp(activity, 7);
        topBar.addView(dot, dotLp);

        TextView stateTv = new TextView(activity);
        stateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        stateTv.setSingleLine(true);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.rightMargin = dp(activity, 6);
        topBar.addView(stateTv, stLp);

        TextView timerTv = new TextView(activity);
        timerTv.setText("00:00");
        timerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.0f);
        timerTv.setSingleLine(true);
        timerTv.setVisibility(View.GONE);
        LinearLayout.LayoutParams tmLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tmLp.rightMargin = dp(activity, 6);
        topBar.addView(timerTv, tmLp);

        TextView transportBadge = makeNativeToolbarButton(activity, "LAN", 10.0f, 44, 28);
        transportBadge.setPadding(dp(activity, 8), dp(activity, 3), dp(activity, 8), dp(activity, 3));
        transportBadge.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            SharedPreferences p = prefs(activity);
            String cur = p.getString(KEY_STREAM_TRANSPORT, "lan");
            String next = "lan".equalsIgnoreCase(cur) ? "online" : ("online".equalsIgnoreCase(cur) ? "dual" : "lan");
            p.edit().putString(KEY_STREAM_TRANSPORT, next).apply();
            refreshLiveHud();
            status("Broadcast Transport: " + next.toUpperCase(Locale.US));
        });
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 28));
        trLp.rightMargin = dp(activity, 6);
        topBar.addView(transportBadge, trLp);

        TextView viewersTv = new TextView(activity);
        viewersTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.2f);
        viewersTv.setSingleLine(true);
        LinearLayout.LayoutParams vwLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        topBar.addView(viewersTv, vwLp);

        TextView cfgBtn = makeNativeToolbarButton(activity, "\u2699", 13.5f, 34, 30);
        cfgBtn.setContentDescription("Live Stream Studio Settings");
        cfgBtn.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            StarlightSettings.showLiveStudioQuickSettings(activity);
        });
        LinearLayout.LayoutParams cfgLp = new LinearLayout.LayoutParams(dp(activity, 34), dp(activity, 30));
        cfgLp.rightMargin = dp(activity, 6);
        topBar.addView(cfgBtn, cfgLp);

        TextView exitBtn = makeNativeToolbarButton(activity, "EXIT", 10.2f, 48, 30);
        exitBtn.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
        exitBtn.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            exitLiveStudio(activity);
        });
        topBar.addView(exitBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 30)));

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        topLp.topMargin = statusBarH + dp(activity, 26);
        topLp.leftMargin = dp(activity, 12);
        topLp.rightMargin = dp(activity, 12);
        host.addView(topBar, topLp);

        sLiveStudioTopBar = topBar;
        sLiveStudioDot = dot;
        sLiveStudioState = stateTv;
        sLiveStudioTimer = timerTv;
        sLiveStudioTransportBadge = transportBadge;
        sLiveStudioViewers = viewersTv;
        sLiveStudioCfgBtn = cfgBtn;
        sLiveStudioExitBtn = exitBtn;

        // --- B. Bottom Dedicated Live Stream Control Deck ---
        LinearLayout deck = new LinearLayout(activity);
        deck.setTag("starlight_live_studio_deck");
        deck.setOrientation(LinearLayout.VERTICAL);
        deck.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 14));
        deck.setBackground(StarlightTheme.makeCardBg(activity, dp(activity, 22)));
        deck.setElevation(dp(activity, 12));
        deck.setClickable(true);
        deck.setVisibility(View.GONE);

        // Deck Row 1: Stream URL + One-tap COPY
        LinearLayout urlRow = new LinearLayout(activity);
        urlRow.setOrientation(LinearLayout.HORIZONTAL);
        urlRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView urlTv = new TextView(activity);
        urlTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
        urlTv.setSingleLine(true);
        urlTv.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            copyToClipboard(activity, urlTv.getText().toString());
            status("Copied Live Stream URL");
        });
        LinearLayout.LayoutParams urlLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        urlLp.rightMargin = dp(activity, 8);
        urlRow.addView(urlTv, urlLp);

        TextView copyBtn = makeNativeToolbarButton(activity, "COPY", 10.2f, 52, 28);
        copyBtn.setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4));
        copyBtn.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            copyToClipboard(activity, urlTv.getText().toString());
            status("Copied Live Stream URL");
        });
        urlRow.addView(copyBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 28)));
        deck.addView(urlRow);

        // Deck Row 2: Quick Optical Zoom (0.6x | 1x | 2x | 3x) + Lens Flip + Flash
        LinearLayout lensRow = new LinearLayout(activity);
        lensRow.setOrientation(LinearLayout.HORIZONTAL);
        lensRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lRowLp.topMargin = dp(activity, 10);

        final float[] zoomSteps = {0.6f, 1.0f, 2.0f, 3.0f};
        final String[] zoomLabels = {"0.6x", "1x", "2x", "3x"};
        sLiveZoomBtns = new TextView[zoomSteps.length];
        for (int i = 0; i < zoomSteps.length; i++) {
            final float z = zoomSteps[i];
            TextView zBtn = makeDeckPill(activity, zoomLabels[i], v -> {
                sLiveActiveZoom = z;
                StarlightControl.zoom(activity, z);
                refreshLiveHud();
            });
            sLiveZoomBtns[i] = zBtn;
            LinearLayout.LayoutParams zlp = new LinearLayout.LayoutParams(0, dp(activity, 32), 1.0f);
            if (i > 0) zlp.leftMargin = dp(activity, 5);
            lensRow.addView(zBtn, zlp);
        }
        TextView flipBtn = makeDeckPill(activity, "FLIP", v -> {
            StarlightControl.switchCamera(activity);
            status("Switched Lens");
        });
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, dp(activity, 32), 1.15f);
        flp.leftMargin = dp(activity, 5);
        lensRow.addView(flipBtn, flp);

        TextView flashBtn = makeDeckPill(activity, "FLASH", v -> StarlightControl.setFlash(activity, "toggle"));
        LinearLayout.LayoutParams fshLp = new LinearLayout.LayoutParams(0, dp(activity, 32), 1.15f);
        fshLp.leftMargin = dp(activity, 5);
        lensRow.addView(flashBtn, fshLp);
        deck.addView(lensRow, lRowLp);

        // Deck Row 3: Stream Controls (Quality | FPS | Bitrate | Mic | SR)
        LinearLayout quickRow = new LinearLayout(activity);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams qRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qRowLp.topMargin = dp(activity, 8);

        TextView qualBtn = makeDeckPill(activity, "720P", v -> {
            SharedPreferences p = prefs(activity);
            String cur = p.getString(KEY_STREAM_QUALITY, "720p15");
            String next = cur.startsWith("540") ? "720p24" : (cur.startsWith("720") ? "1080p24" : "540p15");
            p.edit().putString(KEY_STREAM_QUALITY, next).apply();
            refreshLiveHud();
            status("Stream Resolution: " + next.toUpperCase(Locale.US));
        });
        TextView fpsBtn = makeDeckPill(activity, "15F", v -> {
            SharedPreferences p = prefs(activity);
            int cur = p.getInt(KEY_STREAM_FPS, 15);
            int next = cur <= 15 ? 24 : (cur <= 24 ? 30 : 15);
            p.edit().putInt(KEY_STREAM_FPS, next).apply();
            refreshLiveHud();
            status("Stream Frame Rate: " + next + " FPS");
        });
        TextView brBtn = makeDeckPill(activity, "4M", v -> {
            SharedPreferences p = prefs(activity);
            String cur = p.getString(KEY_STREAM_BITRATE, "4M");
            String next = "2M".equals(cur) ? "4M" : ("4M".equals(cur) ? "8M" : "2M");
            p.edit().putString(KEY_STREAM_BITRATE, next).apply();
            refreshLiveHud();
            status("Stream Bitrate: " + next + "bps");
        });
        TextView micBtn = makeDeckPill(activity, "MIC ON", v -> {
            SharedPreferences p = prefs(activity);
            boolean next = !p.getBoolean(KEY_STREAM_MIC, true);
            p.edit().putBoolean(KEY_STREAM_MIC, next).apply();
            refreshLiveHud();
            status(next ? "Broadcast Audio ON" : "Broadcast Audio MUTED");
        });
        TextView srBtn = makeDeckPill(activity, "\u2726 SR", v -> {
            SharedPreferences p = prefs(activity);
            boolean next = !p.getBoolean(KEY_AUTO, false);
            p.edit().putBoolean(KEY_AUTO, next).apply();
            refreshToolbarVisuals();
            status(next ? "StarUpscale ON" : "StarUpscale OFF");
        });

        TextView[] pills = {qualBtn, fpsBtn, brBtn, micBtn, srBtn};
        for (int i = 0; i < pills.length; i++) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(activity, 34), 1.0f);
            if (i > 0) plp.leftMargin = dp(activity, 5);
            quickRow.addView(pills[i], plp);
        }
        deck.addView(quickRow, qRowLp);

        // Deck Row 4: Prominent Primary GO LIVE / STOP pill button (48dp touch target)
        TextView toggleBtn = makeNativeToolbarButton(activity, "\u25cf  GO LIVE", 13.0f, 120, 48);
        toggleBtn.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            if (StarlightLiveService.isRunning()) {
                StarlightLiveService.stop(activity);
                sLiveStartedUptimeMs = 0L;
                stopLiveTimerTicker();
                status("Live broadcast stopped");
                refreshLiveHud();
            } else {
                requestScreenCapture(activity);
            }
        });
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 48));
        tgLp.topMargin = dp(activity, 10);
        deck.addView(toggleBtn, tgLp);

        FrameLayout.LayoutParams deckLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        deckLp.bottomMargin = Math.max(dp(activity, 14), navBarH + dp(activity, 10));
        deckLp.leftMargin = dp(activity, 12);
        deckLp.rightMargin = dp(activity, 12);
        host.addView(deck, deckLp);

        sLiveStudioDeck = deck;
        sLiveDeckUrl = urlTv;
        sLiveDeckCopyBtn = copyBtn;
        sLiveDeckFlipBtn = flipBtn;
        sLiveDeckFlashBtn = flashBtn;
        sLiveDeckQualityBtn = qualBtn;
        sLiveDeckFpsBtn = fpsBtn;
        sLiveDeckBitrateBtn = brBtn;
        sLiveDeckMicBtn = micBtn;
        sLiveDeckSrBtn = srBtn;
        sLiveDeckToggleBtn = toggleBtn;
    }

    private static void hideConflictingNativeChromeForLive(Activity activity) {
        if (activity == null) return;
        try {
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            if (decor == null) return;
            hideChromeRecursive(decor, 0);
        } catch (Throwable ignored) {
        }
    }

    private static void hideChromeRecursive(View view, int depth) {
        if (view == null || depth > 10) return;
        if (view instanceof SurfaceView || view instanceof TextureView) return;
        Object tag = view.getTag();
        if (tag instanceof String && ((String) tag).startsWith("starlight_")) return;

        int id = view.getId();
        String idName = "";
        if (id != View.NO_ID && view.getResources() != null) {
            try {
                idName = view.getResources().getResourceEntryName(id).toLowerCase(Locale.US);
            } catch (Throwable ignored) {
            }
        }
        boolean isConflictingChrome = (id == ID_MAIN_TOP_BAR_LAYOUT)
                || idName.equals("main_top_bar_layout")
                || idName.equals("bottom_action")
                || idName.equals("mode_select_layout")
                || idName.equals("camera_mode_list")
                || idName.equals("v9_bottom_parent_horizontal")
                || idName.equals("bottom_popup_tips")
                || idName.equals("dual_camera_zoom_tip_layout")
                || idName.contains("zoom_ratio_toggle");

        if (isConflictingChrome && view.getVisibility() == View.VISIBLE) {
            sHiddenNativeChrome.put(new WeakReference<>(view), View.VISIBLE);
            view.setVisibility(View.INVISIBLE);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                hideChromeRecursive(vg.getChildAt(i), depth + 1);
            }
        }
    }

    private static void restoreNativeChromeAfterLive() {
        if (sHiddenNativeChrome.isEmpty()) return;
        try {
            for (Map.Entry<WeakReference<View>, Integer> entry : sHiddenNativeChrome.entrySet()) {
                View v = entry.getKey().get();
                if (v != null) {
                    v.setVisibility(entry.getValue());
                }
            }
        } catch (Throwable ignored) {
        } finally {
            sHiddenNativeChrome.clear();
        }
    }

    private static TextView makeDeckPill(final Activity activity, String label, View.OnClickListener listener) {
        TextView tv = makeNativeToolbarButton(activity, label, 10.0f, 40, 32);
        tv.setSingleLine(true);
        tv.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            listener.onClick(v);
        });
        return tv;
    }

    private static void styleDeckQuickPill(Context ctx, TextView tv, boolean active) {
        StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
        tv.setTextColor(active ? pal.onPrimary : pal.textPrimary);
        tv.setBackground(active
                ? StarlightTheme.makePillBg(ctx, dp(ctx, 12), true)
                : StarlightTheme.makeSurfacePillBg(ctx, dp(ctx, 12), pal.border));
        StarlightTheme.applyFont(tv, ctx, true, true);
    }

    private static void alignHudAndProgressToTopBar(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            View topBar = activity.findViewById(ID_MAIN_TOP_BAR_LAYOUT);
            View content = activity.findViewById(android.R.id.content);
            if (topBar == null || topBar.getHeight() <= 0 || content == null) {
                return;
            }
            int[] barLoc = new int[2];
            int[] contentLoc = new int[2];
            topBar.getLocationInWindow(barLoc);
            content.getLocationInWindow(contentLoc);
            int relTop = barLoc[1] - contentLoc[1];
            int barH = topBar.getHeight();

            int hudAboveChevron = Math.max(dp(activity, 4),
                    Math.min(statusBarHeight(activity) + dp(activity, 2), relTop - dp(activity, 16)));
            if (hudAboveChevron < dp(activity, 4)) {
                hudAboveChevron = dp(activity, 4);
            }
            StarlightStatsHud.updateTopMargin(hudAboveChevron);
            int belowBar = relTop + barH + dp(activity, 8);
            StarlightProgressUi.updateTopMargin(belowBar);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Unified Zero-Overlap Submenu Strip inside FragmentTopMenu:
     * Shows StarUpscale (Photo/Portrait/Night/Pro) OR Video SR (Video/Pro Video/Movie/Slow-Mo)
     * anchored CLEANLY ABOVE MIUI 6.1's bottom-anchored submenu RecyclerView (so it NEVER overlaps
     * the Flash bar at top OR the red Record/Shutter button at bottom!).
     */
    private static void updateSubmenuStarlightStrip(final Activity activity, boolean showing) {
        boolean supportedMode = isVideoMode(sCurrentModeId) || isPhotoSrMode(sCurrentModeId);
        boolean shouldShow = showing && supportedMode && !sLiveStudioActive;
        ViewGroup container = extractTopMenuContainer(
                sLastTopMenuFragment == null ? null : sLastTopMenuFragment.get(), activity);
        if (!shouldShow) {
            if (sSubmenuSrRow != null) {
                sSubmenuSrRow.setVisibility(View.GONE);
            }
            return;
        }
        if (container == null) {
            return;
        }
        if (sSubmenuSrRow == null || sSubmenuSrRow.getParent() != container) {
            if (sSubmenuSrRow != null && sSubmenuSrRow.getParent() instanceof ViewGroup) {
                ((ViewGroup) sSubmenuSrRow.getParent()).removeView(sSubmenuSrRow);
            }
            StarlightTheme.Palette pal = StarlightTheme.palette(activity);
            LinearLayout row = new LinearLayout(activity);
            row.setTag("starlight_submenu_sr_row");
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 10), dp(activity, 8));
            row.setBackground(StarlightTheme.makeCardBg(activity, dp(activity, 16)));
            row.setElevation(dp(activity, 8));
            row.setClickable(true);

            TextView label = new TextView(activity);
            label.setTextColor(pal.textPrimary);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.4f);
            StarlightTheme.applyFont(label, activity, true, true);
            row.addView(label, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView srBtn = makeNativeToolbarButton(activity, "SR OFF", 10.8f, 74, 32);
            srBtn.setTag("starlight_submenu_sr_btn");
            srBtn.setContentDescription("Toggle Starlight Super-Resolution (hold to upscale last capture)");
            srBtn.setOnClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
                boolean video = isVideoMode(sCurrentModeId);
                if (video) {
                    if (prefs(activity).getBoolean(KEY_POTATO, false)) {
                        status("Potato mode disables Auto Video SR");
                        return;
                    }
                    boolean next = !prefs(activity).getBoolean(KEY_AUTO_VIDEO, false);
                    prefs(activity).edit().putBoolean(KEY_AUTO_VIDEO, next).apply();
                    StarlightLogger.i("VIDEO", "Video SR toggled -> " + next);
                    status(next ? "Video SR ON (GPU)" : "Video SR OFF");
                } else {
                    boolean next = !prefs(activity).getBoolean(KEY_AUTO, false);
                    prefs(activity).edit().putBoolean(KEY_AUTO, next).apply();
                    StarlightLogger.i("UPSCALE", "Photo StarUpscale toggled -> " + next);
                    status(next ? "StarUpscale ON (GPU)" : "StarUpscale OFF");
                }
                refreshToolbarVisuals();
            });
            srBtn.setOnLongClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
                if (isVideoMode(sCurrentModeId)) {
                    StarlightUpscale.latestVideo(activity);
                } else {
                    int scale = prefs(activity).getInt(KEY_SCALE, 2);
                    StarlightUpscale.latestPhoto(activity, scale);
                }
                return true;
            });
            row.addView(srBtn, new LinearLayout.LayoutParams(dp(activity, 76), dp(activity, 32)));

            int anchorTop = computeSubmenuStripAnchorTop(activity, container);
            ViewGroup.LayoutParams rowLp;
            if (container instanceof FrameLayout) {
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
                flp.leftMargin = dp(activity, 16);
                flp.rightMargin = dp(activity, 16);
                flp.topMargin = anchorTop;
                rowLp = flp;
            } else {
                ViewGroup.MarginLayoutParams mlp = new ViewGroup.MarginLayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.leftMargin = dp(activity, 16);
                mlp.rightMargin = dp(activity, 16);
                mlp.topMargin = anchorTop;
                rowLp = mlp;
            }
            container.addView(row, rowLp);
            row.bringToFront();
            sSubmenuSrRow = row;
            sSubmenuSrLabel = label;
            sSubmenuSrButton = srBtn;

            View rv = container.findViewById(ID_TOP_MENU_RECYCLER);
            if (rv != null && !"starlight_rv_watched".equals(rv.getTag())) {
                rv.setTag("starlight_rv_watched");
                rv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) ->
                        repositionSubmenuStrip(activity, container));
            }
            StarlightLogger.i("UI", "Docked Starlight submenu strip cleanly at topMargin=" + anchorTop);
        }
        repositionSubmenuStrip(activity, container);
        sSubmenuSrRow.setVisibility(View.VISIBLE);
        sSubmenuSrRow.bringToFront();
        refreshToolbarVisuals();
    }

    private static void repositionSubmenuStrip(Activity activity, ViewGroup container) {
        if (sSubmenuSrRow == null || container == null) {
            return;
        }
        int anchorTop = computeSubmenuStripAnchorTop(activity, container);
        ViewGroup.LayoutParams lp = sSubmenuSrRow.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            if (mlp.topMargin != anchorTop) {
                mlp.topMargin = anchorTop;
                sSubmenuSrRow.setLayoutParams(mlp);
            }
        }
    }

    private static int computeSubmenuStripAnchorTop(Activity activity, ViewGroup container) {
        int pad = dp(activity, 10);
        int stripH = dp(activity, 50);
        int screenH = activity.getResources().getDisplayMetrics().heightPixels;
        int safeTopMin = statusBarHeight(activity) + dp(activity, 86);

        View rv = container.findViewById(ID_TOP_MENU_RECYCLER);
        if (rv == null) {
            rv = activity.findViewById(ID_TOP_MENU_RECYCLER);
        }
        if (rv != null && rv.getHeight() > 0) {
            int[] cLoc = new int[2];
            int[] rLoc = new int[2];
            container.getLocationInWindow(cLoc);
            rv.getLocationInWindow(rLoc);
            int relTop = rLoc[1] - cLoc[1];
            int relBottom = relTop + rv.getHeight();
            // MIUI 6.1 bottom-anchored submenu sheet (rLoc[1] > screenH / 3): place cleanly ABOVE rv
            // so it NEVER covers the bottom Record/Shutter button!
            if (rLoc[1] > screenH / 3) {
                return Math.max(safeTopMin, relTop - stripH - pad);
            }
            // Top-anchored submenu sheet: place cleanly BELOW rv
            return Math.max(safeTopMin, relBottom + pad);
        }

        View shape = container.findViewById(ID_TOP_MENU_SHAPE_BG);
        if (shape != null && shape.getHeight() > 0) {
            int[] cLoc = new int[2];
            int[] sLoc = new int[2];
            container.getLocationInWindow(cLoc);
            shape.getLocationInWindow(sLoc);
            int relTop = sLoc[1] - cLoc[1];
            if (sLoc[1] > screenH / 3) {
                return Math.max(safeTopMin, relTop - stripH - pad);
            }
            return Math.max(safeTopMin, relTop + shape.getHeight() + pad);
        }
        return statusBarHeight(activity) + dp(activity, 136);
    }

    private static void applyModeVisibility(int modeId) {
        boolean live = sLiveStudioActive || isLiveMode(modeId);
        Activity act = currentActivity();
        if (live) {
            hideConflictingNativeChromeForLive(act);
        } else {
            restoreNativeChromeAfterLive();
        }
        if (sLiveStudioTopBar != null) {
            sLiveStudioTopBar.setVisibility(live ? View.VISIBLE : View.GONE);
        }
        if (sLiveStudioDeck != null) {
            sLiveStudioDeck.setVisibility(live ? View.VISIBLE : View.GONE);
        }
        if (sSubmenuSrRow != null && (live || !sTopMenuOpen)) {
            sSubmenuSrRow.setVisibility(View.GONE);
        }
    }

    private static boolean isPhotoSrMode(int modeId) {
        return modeId == MODE_CAPTURE
                || modeId == MODE_PORTRAIT
                || modeId == MODE_NIGHT
                || modeId == MODE_PRO
                || modeId == MODE_ULTRA_PIXEL
                || modeId == MODE_DOCUMENT;
    }

    private static boolean isVideoMode(int modeId) {
        return modeId == MODE_VIDEO
                || modeId == MODE_FAST_MOTION
                || modeId == MODE_SLOW_MOTION
                || modeId == MODE_PRO_VIDEO
                || modeId == MODE_DUAL_VIDEO
                || modeId == 209 // Vlog
                || modeId == MODE_MOVIE
                || modeId == MODE_MOVIE_ALT
                || modeId == 214; // Cinemaster
    }

    private static boolean isLiveMode(int modeId) {
        return modeId == MODE_ASSIST_CAM_FRIEND;
    }

    private static void styleNativeTopChip(Context context, TextView view, boolean active, String label) {
        StarlightTheme.Palette pal = StarlightTheme.palette(context);
        view.setText(label);
        view.setTextColor(active ? pal.onPrimary : pal.textPrimary);
        view.setBackground(StarlightTheme.makePillBg(context, dp(context, 18), active));
        StarlightTheme.applyFont(view, context, true, true);
    }

    private static TextView makeNativeToolbarButton(final Activity activity, String text, float sizeSp,
                                                    int minWidthDp, int minHeightDp) {
        final TextView view = new TextView(activity);
        view.setText(text);
        view.setTextColor(StarlightTheme.palette(activity).textPrimary);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        StarlightTheme.applyFont(view, activity, true, true);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setMinWidth(dp(activity, minWidthDp));
        view.setMinHeight(dp(activity, minHeightDp));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(70)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                v.animate().scaleX(1.0f).scaleY(1.0f).setDuration(140)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
            return false;
        });
        return view;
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
            status("Approve screen capture to start Live Broadcast");
            activity.startActivityForResult(manager.createScreenCaptureIntent(), REQ_LIVE);
        } catch (Throwable t) {
            Log.e(TAG, "requestScreenCapture", t);
            toast(activity, "Could not start screen capture");
        }
    }

    static void copyToClipboard(Context context, String text) {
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

    private static int navigationBarHeight(Context context) {
        int resId = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return resId > 0 ? context.getResources().getDimensionPixelSize(resId) : dp(context, 24);
    }

    private static void haptic(View view) {
        try {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        } catch (Throwable ignored) {
        }
    }

    static void toast(Context context, String text) {
        try {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
