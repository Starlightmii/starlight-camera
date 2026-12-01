package com.starlight.camera;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Native MIUI Camera 6.1 (Compat19) + ColorOS 17 "Living Flow" Liquid Soft Glass Runtime.
 *
 * Key Compat19 guarantees:
 * - safeFallbackDrawable(): eliminates ge.a.d obfu_res FileNotFoundException crash & white-square Leica icon.
 * - Star (✦) button: vertically centered via live MainTopBarLayout (0x7f0b07e6) coordinates,
 *   visible STRICTLY in Photo (163), Portrait (171), and Night (173) — zero Pro JPG overlap.
 * - Video SR toggle: injected STRICTLY inside FragmentTopMenu.q (0x7f0b07f6) pulled-down Video submenu,
 *   never floating on top of the live video viewfinder.
 * - Live Stream mode (0xe2): visible in More Modes drawer, launches native studio header.
 * - System Stats HUD + Live Upscaling Progress Ring & Android Notification + 4 Anime Sound Packs.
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

    public static final String KEY_UI_THEME = "starlight_ui_theme";
    public static final String KEY_GLASS = "glass_intensity";
    public static final String KEY_COUNTER_GLOW = "luminous_counter_glow";
    public static final String KEY_SPRING_MOTION = "fluid_spring_motion";
    public static final String KEY_STATS_HUD = "system_stats_hud";

    public static final String KEY_SOUND_PACK = "anime_sound_pack";
    public static final String KEY_UI_SOUNDS = "anime_ui_sounds";

    public static final String KEY_UNLOCK_4K60 = "unlock_4k60";
    public static final String KEY_MAX_1080P_FPS = "max_1080p_fps";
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
    public static final String KEY_REMOTE_API = "live_remote_api";

    // Verified MIUI Camera 6.1 resource IDs (from MainTopBar.smali & FragmentTopMenu.smali)
    private static final int ID_MAIN_TOP_BAR_LAYOUT = 0x7f0b07e6;
    private static final int ID_TOP_MENU_CARD = 0x7f0b07ee;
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
    public static final int MODE_PORTRAIT = 171;
    public static final int MODE_NIGHT = 173;
    public static final int MODE_ULTRA_PIXEL = 175;
    public static final int MODE_SUPER_MOON = 188;
    public static final int MODE_MOVIE = 211;
    public static final int MODE_ASSIST_CAM_FRIEND = 226;

    private static final int REQ_LIVE = 0x5A17;
    private static final int ACCENT_CYAN = 0xFF7CE0FF;
    private static final int ACCENT_LEICA = 0xFFE53935;
    private static final int TEXT = 0xFFF2F7FC;

    private static WeakReference<Activity> sActivity;
    private static Context sAppContext;
    private static Handler sMain;
    private static TextView sPhotoStarButton;
    private static LinearLayout sVideoSubmenuRow;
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
    private static volatile boolean sTopMenuOpen = false;
    private static WeakReference<ViewGroup> sLastTopMenuContainer;
    private static final List<GlassDrawable> sActiveGlassDrawables = new ArrayList<>();

    private StarlightGlass() {
    }

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Activity currentActivity() {
        return sActivity == null ? null : sActivity.get();
    }

    public static int getCurrentModeId() {
        return sCurrentModeId;
    }

    static String currentModeName() {
        if (isLiveMode(sCurrentModeId)) return "Live Stream";
        if (isVideoMode(sCurrentModeId)) return "Video";
        if (sCurrentModeId == MODE_PORTRAIT) return "Portrait";
        if (sCurrentModeId == MODE_NIGHT) return "Night";
        if (sCurrentModeId == MODE_PRO) return "Pro";
        if (sCurrentModeId == MODE_ULTRA_PIXEL) return "Ultra HD";
        if (sCurrentModeId == MODE_SUPER_MOON) return "Supermoon";
        return "Photo";
    }

    /**
     * Hooked right at the entry of ge/a;->c(Resources, int, Theme) BEFORE AssetManager/ResourcesCompat
     * loads Xiaomi's 83-byte solid-white placeholder WebPs for the top-right Leica style icon.
     * Returns a crisp LV (Vibrant) / LA (Authentic) vector badge, or null to let normal loading proceed.
     */
    public static Drawable interceptLeicaDrawable(Resources res, int resId) {
        if (resId == 0) {
            return null;
        }
        if (resId == ID_CVTYPE_VIBRANT_TOP) {
            return StarlightTheme.createLeicaBadgeDrawable(false);
        }
        if (resId == ID_CVTYPE_AUTH_TOP) {
            return StarlightTheme.createLeicaBadgeDrawable(true);
        }
        if (resId >= ID_WEST_COAST_MIN && resId <= ID_WEST_COAST_MAX) {
            boolean authentic = (resId == 0x7f0806c8 || resId == 0x7f0806ca);
            return StarlightTheme.createLeicaBadgeDrawable(authentic);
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
                        return StarlightTheme.createLeicaBadgeDrawable(authentic);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /**
     * Safe fallback called from patched ge/a.smali whenever obfu_res/ AssetManager.open() throws
     * FileNotFoundException (e.g. obfu_res/res/drawable/ic_west_coast_princess.webp).
     * Returns custom LV/LA badge for Leica placeholders, or loads the unobfuscated Android drawable.
     */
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

    /**
     * Queried from patched d1/u0.smali (ComponentConfigVideoQuality) to unlock 4K 60fps.
     */
    public static boolean is4k60Unlocked() {
        return is4k60Unlocked(sAppContext);
    }

    static boolean is4k60Unlocked(Context ctx) {
        return ctx == null || prefs(ctx).getBoolean(KEY_UNLOCK_4K60, true);
    }

    /**
     * Queried from patched d1/u0.smali to unlock 1080p 120fps / high-speed FPS push.
     */
    public static boolean isHighFpsUnlocked() {
        return getTarget1080pMaxFps(sAppContext) >= 120;
    }

    static int getTarget1080pMaxFps(Context ctx) {
        if (ctx == null) {
            return 156;
        }
        return prefs(ctx).getInt(KEY_MAX_1080P_FPS, 156);
    }

    public static void install(Activity activity) {
        if (activity == null || !"com.android.camera.Camera".equals(activity.getClass().getName())) {
            return;
        }
        sActivity = new WeakReference<>(activity);
        sAppContext = activity.getApplicationContext();
        sMain = new Handler(Looper.getMainLooper());
        StarlightLogger.init(sAppContext);
        StarlightHalGuard.init(sAppContext);
        StarlightSounds.init(sAppContext);
        registerMediaObservers(sAppContext);
        StarlightLogger.i("LIFECYCLE", "Camera.install compat20 theme=" + StarlightTheme.activeTheme(sAppContext)
                + " sound=" + StarlightSounds.activePack(sAppContext));
        activity.getWindow().getDecorView().post(() -> {
            Activity current = currentActivity();
            if (current != null && !current.isFinishing()) {
                attachNativeControls(current);
                applyModeVisibility(sCurrentModeId);
                StarlightTheme.applyToCameraChrome(current);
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
        StarlightHalGuard.init(sAppContext);
        StarlightSounds.init(sAppContext);
        StarlightStatsHud.refresh(sAppContext);
        StarlightLogger.i("LIFECYCLE", "Camera.onResume mode=" + sCurrentModeId + "(" + currentModeName() + ")");
        if (sMain != null) {
            sMain.post(() -> {
                alignPhotoStarToNativeTopBar(activity);
                applyModeVisibility(sCurrentModeId);
                StarlightTheme.applyToCameraChrome(activity);
                refreshToolbarVisuals();
            });
        }
    }

    public static void onPause(Activity activity) {
        StarlightStatsHud.pause();
    }

    public static void onDestroy(Activity activity) {
        if (activity == null) {
            return;
        }
        Activity current = currentActivity();
        if (current != null && current != activity) {
            return;
        }
        unregisterMediaObservers(sAppContext);
        StarlightStatsHud.destroy();
        StarlightProgressUi.destroy();
        sActiveGlassDrawables.clear();
        sPhotoStarButton = null;
        sVideoSubmenuRow = null;
        sVideoSrButton = null;
        sLiveModeBar = null;
        sLiveModeStatus = null;
        sLiveToggleButton = null;
        sStatusPill = null;
        sProgressTrack = null;
        sProgressFill = null;
        sLastTopMenuContainer = null;
        sTopMenuOpen = false;
        sActivity = null;
    }

    public static void onModeChanged(final Activity activity, final int modeId) {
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
                alignPhotoStarToNativeTopBar(act);
                applyModeVisibility(modeId);
                updateVideoSubmenuSr(act, false);
                StarlightTheme.applyToCameraChrome(act);
                StarlightStatsHud.refresh(act);
                if (isLiveMode(modeId)) {
                    status("Starlight Live Stream \u00b7 LAN + Online Ready");
                }
            }
        });
    }

    /**
     * Hooked from FragmentTopMenu (show(), refreshTopMenu(), ii() = open; dismiss() = closed).
     * Ensures the Video SR toggle renders cleanly inside the pulled-down Video submenu tray
     * ([Macro | ShootSteady | Teleprompter | Settings]) and NEVER floats over the video viewfinder.
     */
    public static void onTopMenuChanged(final Object fragmentTopMenu, final boolean showing) {
        sTopMenuOpen = showing;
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
            updateVideoSubmenuSr(act, showing);
            if (showing) {
                StarlightTheme.applyToCameraChrome(act);
            }
        });
    }

    public static void openLiveMode(Activity activity) {
        StarlightLogger.i("LIVE", "openLiveMode invoked (FriendModule/Wizard bypassed cleanly)");
        onModeChanged(activity, MODE_ASSIST_CAM_FRIEND);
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
            StarlightLiveService.start(activity, resultCode, data);
            status("Live stream starting...");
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
            StarlightSettings.inject(preferenceFragment, screen);
        } catch (Throwable t) {
            Log.w(TAG, "injectMainSettings(1): " + t.getMessage());
        }
    }

    public static void injectMainSettings(Object preferenceFragment, Object screen) {
        StarlightSettings.inject(preferenceFragment, screen);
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
                Activity act = currentActivity();
                if (act != null && !act.isFinishing()) {
                    StarlightTheme.applyToCameraChrome(act);
                    StarlightStatsHud.refreshTheme(act);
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
                styleNativeTopChip(ctx, sVideoSrButton, active, active ? "SR ON" : "SR OFF");
            }
            if (sVideoSubmenuRow != null) {
                sVideoSubmenuRow.setBackground(StarlightTheme.makePillBg(ctx, dp(ctx, 16), false));
            }
            Activity act = currentActivity();
            if (act != null && !act.isFinishing()) {
                StarlightTheme.applyToCameraChrome(act);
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
            if (ctx == null || sLiveModeStatus == null || sLiveToggleButton == null) {
                return;
            }
            boolean live = StarlightLiveService.isRunning();
            int viewers = StarlightLiveService.getClientCount();
            if (live) {
                sLiveModeStatus.setText("LIVE \u00b7 " + StarlightLiveService.getUrl(ctx)
                        + " \u00b7 " + viewers + " viewer" + (viewers == 1 ? "" : "s"));
                sLiveToggleButton.setText("STOP");
                sLiveToggleButton.setTextColor(0xFFFFFFFF);
                sLiveToggleButton.setBackground(makeGlassBg(ctx, dp(ctx, 16), 0xE6E53935, 0xCCB71C1C, 0xFF8A80));
            } else {
                String mode = prefs(ctx).getString(KEY_STREAM_TRANSPORT, "lan").toUpperCase(Locale.US);
                sLiveModeStatus.setText("Live Stream (" + mode + ") \u00b7 Tap GO LIVE");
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
            sMain.postDelayed(sHideStatus, 3400L);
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

    private static void attachNativeControls(final Activity activity) {
        try {
            ViewGroup content = activity.findViewById(android.R.id.content);
            if (content == null) {
                content = (ViewGroup) activity.getWindow().getDecorView();
            }
            if (content.findViewWithTag("starlight_native_host") != null) {
                alignPhotoStarToNativeTopBar(activity);
                refreshToolbarVisuals();
                refreshLiveHud();
                return;
            }

            FrameLayout host = new FrameLayout(activity);
            host.setTag("starlight_native_host");
            host.setClickable(false);
            host.setFocusable(false);

            int topInset = statusBarHeight(activity) + dp(activity, 20);

            // 1. Photo-only StarUpscale (✦) chip aligned dynamically to MainTopBarLayout centerY
            TextView starBtn = makeNativeToolbarButton(activity, "\u2726", 15.5f, 34, 34);
            starBtn.setTag("starlight_photo_star_btn");
            starBtn.setContentDescription("StarUpscale photo toggle (hold to upscale last photo)");
            styleNativeTopChip(activity, starBtn, prefs(activity).getBoolean(KEY_AUTO, false), "\u2726");
            starBtn.setOnClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
                boolean next = !prefs(activity).getBoolean(KEY_AUTO, false);
                prefs(activity).edit().putBoolean(KEY_AUTO, next).apply();
                styleNativeTopChip(activity, starBtn, next, "\u2726");
                StarlightStatsHud.refresh(activity);
                status(next ? "StarUpscale ON (GPU)" : "StarUpscale OFF");
            });
            starBtn.setOnLongClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
                int scale = prefs(activity).getInt(KEY_SCALE, 2);
                StarlightUpscale.latestPhoto(activity, scale);
                return true;
            });

            FrameLayout.LayoutParams starLp = new FrameLayout.LayoutParams(
                    dp(activity, 34), dp(activity, 34), Gravity.TOP | Gravity.END);
            starLp.topMargin = topInset;
            starLp.rightMargin = dp(activity, 68);
            host.addView(starBtn, starLp);
            sPhotoStarButton = starBtn;

            // Attach live layout observer onto MIUI's real MainTopBarLayout (0x7f0b07e6)
            View nativeTopBar = activity.findViewById(ID_MAIN_TOP_BAR_LAYOUT);
            if (nativeTopBar != null) {
                nativeTopBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) ->
                        alignPhotoStarToNativeTopBar(activity));
            }
            alignPhotoStarToNativeTopBar(activity);

            // 2. Live System Stats HUD centered ABOVE the top-bar chevron (v) in top black bezel
            TextView hudView = StarlightStatsHud.createView(activity);
            int hudTop = Math.max(dp(activity, 4), statusBarHeight(activity) - dp(activity, 2));
            host.addView(hudView, StarlightStatsHud.createLayoutParams(activity, hudTop));

            // 3. On-screen ColorOS 17 Liquid Glass Processing Ring Capsule
            LinearLayout progressCapsule = StarlightProgressUi.createOverlayView(activity);
            host.addView(progressCapsule, StarlightProgressUi.createLayoutParams(activity, topInset + dp(activity, 56)));

            // 4. Native Live Stream mode top studio pill (shown ONLY in Live Stream mode 0xe2)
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
                StarlightSounds.playUiClick(activity);
                copyToClipboard(activity, StarlightLiveService.getUrl(activity));
                status("Copied live URL");
            });
            LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            stLp.rightMargin = dp(activity, 8);
            liveBar.addView(liveStatus, stLp);

            TextView liveBtn = makeNativeToolbarButton(activity, "GO LIVE", 10.5f, 70, 32);
            liveBtn.setOnClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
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
            liveBarLp.topMargin = topInset + dp(activity, 50);
            liveBarLp.leftMargin = dp(activity, 14);
            liveBarLp.rightMargin = dp(activity, 14);
            host.addView(liveBar, liveBarLp);
            sLiveModeBar = liveBar;
            sLiveModeStatus = liveStatus;
            sLiveToggleButton = liveBtn;

            // 5. Slim non-blocking status pill & top hairline progress indicator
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

    /**
     * Dynamically aligns Star (✦) to the exact vertical center of MIUI's MainTopBarLayout (0x7f0b07e6)
     * and keeps HUD / processing capsule cleanly below the top bar.
     */
    private static void alignPhotoStarToNativeTopBar(Activity activity) {
        if (activity == null || sPhotoStarButton == null) {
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
            int btnH = dp(activity, 34);
            int centeredTop = Math.max(statusBarHeight(activity), relTop + (barH - btnH) / 2);

            if (sPhotoStarButton.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sPhotoStarButton.getLayoutParams();
                if (lp.topMargin != centeredTop) {
                    lp.topMargin = centeredTop;
                    sPhotoStarButton.setLayoutParams(lp);
                }
            }
            // Keep System Stats HUD strictly ABOVE the top-bar chevron (`v`) inside the black bezel
            // so it NEVER covers Pro Mode histogram or any viewfinder controls!
            int hudAboveChevron = Math.max(dp(activity, 4), Math.min(statusBarHeight(activity) + dp(activity, 2), relTop - dp(activity, 16)));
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
     * Injects & toggles the Video SR control STRICTLY inside FragmentTopMenu's visible tray
     * (0x7f0b07ee / 0x7f0b07f6) when Video mode's pulled-down submenu is open.
     * Anchored cleanly above [Macro | ShootSteady | Teleprompter | Settings] — ZERO viewfinder overlap!
     */
    private static void updateVideoSubmenuSr(final Activity activity, boolean showing) {
        boolean shouldShow = showing && isVideoMode(sCurrentModeId);
        ViewGroup container = extractTopMenuContainer(null, activity);
        if (!shouldShow) {
            if (sVideoSubmenuRow != null) {
                sVideoSubmenuRow.setVisibility(View.GONE);
            }
            return;
        }
        if (container == null) {
            StarlightLogger.w("UI", "Video submenu container not found yet");
            return;
        }
        if (sVideoSubmenuRow == null || sVideoSubmenuRow.getParent() != container) {
            if (sVideoSubmenuRow != null && sVideoSubmenuRow.getParent() instanceof ViewGroup) {
                ((ViewGroup) sVideoSubmenuRow.getParent()).removeView(sVideoSubmenuRow);
            }
            LinearLayout row = new LinearLayout(activity);
            row.setTag("starlight_video_submenu_sr_row");
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 12), dp(activity, 8));
            row.setBackground(StarlightTheme.makePillBg(activity, dp(activity, 16), false));
            row.setElevation(dp(activity, 8));

            TextView label = new TextView(activity);
            label.setText("\u2726 Video SR \u00b7 Adreno GPU");
            label.setTextColor(TEXT);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            row.addView(label, lblLp);

            TextView srBtn = makeNativeToolbarButton(activity, "SR OFF", 11.0f, 68, 32);
            srBtn.setTag("starlight_video_sr_btn");
            srBtn.setContentDescription("Video SR toggle (hold to enhance last recorded video)");
            boolean active = prefs(activity).getBoolean(KEY_AUTO_VIDEO, false);
            styleNativeTopChip(activity, srBtn, active, active ? "SR ON" : "SR OFF");
            srBtn.setOnClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
                if (prefs(activity).getBoolean(KEY_POTATO, false)) {
                    status("Potato mode disables Auto Video SR");
                    return;
                }
                boolean next = !prefs(activity).getBoolean(KEY_AUTO_VIDEO, false);
                prefs(activity).edit().putBoolean(KEY_AUTO_VIDEO, next).apply();
                styleNativeTopChip(activity, srBtn, next, next ? "SR ON" : "SR OFF");
                StarlightLogger.i("VIDEO", "Video SR toggled -> " + next);
                status(next ? "Video SR ON (GPU)" : "Video SR OFF");
            });
            srBtn.setOnLongClickListener(v -> {
                haptic(v);
                StarlightSounds.playUiClick(activity);
                StarlightUpscale.latestVideo(activity);
                return true;
            });
            row.addView(srBtn, new LinearLayout.LayoutParams(dp(activity, 72), dp(activity, 32)));

            ViewGroup.LayoutParams rowLp;
            if (container instanceof FrameLayout) {
                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
                flp.leftMargin = dp(activity, 14);
                flp.rightMargin = dp(activity, 14);
                flp.topMargin = dp(activity, 6);
                rowLp = flp;
            } else if (container instanceof LinearLayout) {
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                llp.leftMargin = dp(activity, 14);
                llp.rightMargin = dp(activity, 14);
                llp.topMargin = dp(activity, 6);
                llp.bottomMargin = dp(activity, 6);
                rowLp = llp;
            } else {
                ViewGroup.MarginLayoutParams mlp = new ViewGroup.MarginLayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.leftMargin = dp(activity, 14);
                mlp.rightMargin = dp(activity, 14);
                mlp.topMargin = dp(activity, 6);
                rowLp = mlp;
            }
            container.addView(row, rowLp);
            row.bringToFront();
            sVideoSubmenuRow = row;
            sVideoSrButton = srBtn;
            StarlightLogger.i("UI", "Injected Video SR row into FragmentTopMenu container="
                    + Integer.toHexString(container.getId()));
        }
        sVideoSubmenuRow.setVisibility(View.VISIBLE);
        sVideoSubmenuRow.bringToFront();
        refreshToolbarVisuals();
    }

    private static void applyModeVisibility(int modeId) {
        boolean showStar = isStarUpscalePhotoMode(modeId);
        boolean live = isLiveMode(modeId);
        if (sPhotoStarButton != null) {
            sPhotoStarButton.setVisibility(showStar ? View.VISIBLE : View.GONE);
        }
        if (sLiveModeBar != null) {
            sLiveModeBar.setVisibility(live ? View.VISIBLE : View.GONE);
        }
        if (sVideoSubmenuRow != null && (!isVideoMode(modeId) || !sTopMenuOpen)) {
            sVideoSubmenuRow.setVisibility(View.GONE);
        }
    }

    /**
     * Confirmed user choice: Star (✦) ONLY appears in Photo (163), Portrait (171), and Night (173).
     * Never appears in Pro (167), Fastshot/Street, Document, Video, or Live Stream!
     */
    private static boolean isStarUpscalePhotoMode(int modeId) {
        return modeId == MODE_CAPTURE
                || modeId == MODE_PORTRAIT
                || modeId == MODE_NIGHT;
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
        String theme = StarlightTheme.activeTheme(context);
        if (active) {
            boolean darkOnActive = StarlightTheme.THEME_LIQUID_GLASS.equals(theme);
            view.setTextColor(darkOnActive ? 0xFF06131C : 0xFFFFFFFF);
            view.setBackground(StarlightTheme.makePillBg(context, dp(context, 18), true));
        } else {
            view.setTextColor(TEXT);
            view.setBackground(StarlightTheme.makePillBg(context, dp(context, 18), false));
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
        view.setOnTouchListener((v, event) -> {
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

    static Drawable makeGlassBg(Context context, float radiusPx, int topColor, int bottomColor, int accentRgb) {
        GlassDrawable glass = new GlassDrawable(radiusPx, topColor, bottomColor, 0x45FFFFFF, 0x3DFFFFFF);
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
