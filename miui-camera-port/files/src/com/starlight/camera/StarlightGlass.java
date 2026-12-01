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
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * Native MIUI Camera 6.1 (Compat21) Opaque Pro Theme Runtime, Dedicated Live Stream Studio,
 * Smart Object Auto-Naming Trigger, Top-Bar Leica Badge Binder & Video SR Submenu Anchor.
 *
 * Compat21 Guarantees:
 * - Zero Liquid Glass / translucent viewfinder haze: 4 opaque themes + 3 switchable fonts.
 * - bindTopBarIcon(): permanently kills the top-right solid white square across all MIUI
 *   ViewHolders (StrikethroughImageViewHolder, ExtraTopBarImageViewHolder, LabelItemViewMM, ExtraAdapter).
 * - Dedicated Live Stream Studio (0xe2): sticky full-featured broadcast header + bottom control deck
 *   over the live viewfinder with URL copy, Quality/FPS pills, Flip/Flash/SR, GO LIVE/STOP & EXIT.
 * - Video SR positioned cleanly BELOW FragmentTopMenu's RecyclerView (0x7f0b07f5) / ShapeBackGroundView
 *   (0x7f0b07ef) using measured layout offsets — never covering top-row icons or floating on viewfinder.
 * - Smart AI Object Auto-Naming hooked into MediaStore captures (Photo & Video) even when Auto SR is OFF.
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
    public static final int MODE_PORTRAIT = 171;
    public static final int MODE_NIGHT = 173;
    public static final int MODE_ULTRA_PIXEL = 175;
    public static final int MODE_SUPER_MOON = 188;
    public static final int MODE_MOVIE = 211;
    public static final int MODE_ASSIST_CAM_FRIEND = 226;

    private static final int REQ_LIVE = 0x5A17;
    private static final int ACCENT_LEICA_RED = 0xFFCE1126;

    private static WeakReference<Activity> sActivity;
    private static Context sAppContext;
    private static Handler sMain;
    private static TextView sPhotoStarButton;
    private static LinearLayout sVideoSubmenuRow;
    private static TextView sVideoSrLabel;
    private static TextView sVideoSrButton;

    // Dedicated Live Stream Studio Views
    private static LinearLayout sLiveStudioTopBar;
    private static View sLiveStudioDot;
    private static TextView sLiveStudioState;
    private static TextView sLiveStudioTransportBadge;
    private static TextView sLiveStudioViewers;
    private static TextView sLiveStudioExitBtn;

    private static LinearLayout sLiveStudioDeck;
    private static TextView sLiveDeckUrl;
    private static TextView sLiveDeckCopyBtn;
    private static TextView sLiveDeckQualityBtn;
    private static TextView sLiveDeckFpsBtn;
    private static TextView sLiveDeckFlipBtn;
    private static TextView sLiveDeckFlashBtn;
    private static TextView sLiveDeckSrBtn;
    private static TextView sLiveDeckToggleBtn;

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
        if (isVideoMode(sCurrentModeId)) return "Video";
        if (sCurrentModeId == MODE_PORTRAIT) return "Portrait";
        if (sCurrentModeId == MODE_NIGHT) return "Night";
        if (sCurrentModeId == MODE_PRO) return "Pro";
        if (sCurrentModeId == MODE_ULTRA_PIXEL) return "Ultra HD";
        if (sCurrentModeId == MODE_SUPER_MOON) return "Supermoon";
        return "Photo";
    }

    /**
     * Hooked from StrikethroughImageViewHolder, ExtraTopBarImageViewHolder, LabelItemViewMM, and
     * ExtraAdapter in place of LottieAnimationView.setImageResource(int).
     * Intercepts Xiaomi's 83-byte solid-white Leica placeholder WebPs, clears MIUI's white SRC_IN
     * color filter, and binds our tint-immune LV/LA LeicaBadgeDrawable.
     */
    public static void bindTopBarIcon(ImageView view, int resId) {
        if (view == null) {
            return;
        }
        Drawable leica = interceptLeicaDrawable(view.getResources(), resId);
        if (leica != null) {
            view.clearColorFilter();
            try {
                view.setImageTintList(null);
            } catch (Throwable ignored) {
            }
            view.setImageDrawable(leica);
            return;
        }
        view.setImageResource(resId);
    }

    /**
     * Hooked right at the entry of ge/a;->c(Resources, int, Theme) BEFORE AssetManager/ResourcesCompat
     * loads Xiaomi's 83-byte solid-white placeholder WebPs for the top-right Leica style icon.
     */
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

    /**
     * Safe fallback called from patched ge/a.smali whenever obfu_res/ AssetManager.open() throws
     * FileNotFoundException.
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
        StarlightObjectTagger.init(sAppContext);
        registerMediaObservers(sAppContext);
        StarlightLogger.i("LIFECYCLE", "Camera.install compat21 theme=" + StarlightTheme.activeTheme(sAppContext)
                + " font=" + StarlightTheme.activeFont(sAppContext)
                + " sound=" + StarlightSounds.activePack(sAppContext));
        activity.getWindow().getDecorView().post(() -> {
            Activity current = currentActivity();
            if (current != null && !current.isFinishing()) {
                attachNativeControls(current);
                applyModeVisibility(getCurrentModeId());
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
        StarlightObjectTagger.init(sAppContext);
        StarlightStatsHud.refresh(sAppContext);
        StarlightLogger.i("LIFECYCLE", "Camera.onResume mode=" + getCurrentModeId() + "(" + currentModeName() + ")");
        if (sMain != null) {
            sMain.post(() -> {
                alignPhotoStarToNativeTopBar(activity);
                applyModeVisibility(getCurrentModeId());
                StarlightTheme.applyToCameraChrome(activity);
                refreshToolbarVisuals();
                refreshLiveHud();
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
        sPhotoStarButton = null;
        sVideoSubmenuRow = null;
        sVideoSrLabel = null;
        sVideoSrButton = null;
        sLiveStudioTopBar = null;
        sLiveStudioDot = null;
        sLiveStudioState = null;
        sLiveStudioTransportBadge = null;
        sLiveStudioViewers = null;
        sLiveStudioExitBtn = null;
        sLiveStudioDeck = null;
        sLiveDeckUrl = null;
        sLiveDeckCopyBtn = null;
        sLiveDeckQualityBtn = null;
        sLiveDeckFpsBtn = null;
        sLiveDeckFlipBtn = null;
        sLiveDeckFlashBtn = null;
        sLiveDeckSrBtn = null;
        sLiveDeckToggleBtn = null;
        sStatusPill = null;
        sProgressTrack = null;
        sProgressFill = null;
        sLastTopMenuContainer = null;
        sLastTopMenuFragment = null;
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
            // MIUI's FriendModule / More-Modes launcher briefly fires a fallback mode callback right after
            // tapping Live Stream; keep the dedicated Live Studio open unless user explicitly leaves!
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
                alignPhotoStarToNativeTopBar(act);
                applyModeVisibility(getCurrentModeId());
                updateVideoSubmenuSr(act, false);
                StarlightTheme.applyToCameraChrome(act);
                StarlightStatsHud.refresh(act);
                refreshLiveHud();
                if (sLiveStudioActive) {
                    status("Starlight Live Studio Ready");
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
            updateVideoSubmenuSr(act, showing);
            if (showing) {
                StarlightTheme.applyToCameraChrome(act);
            }
        });
    }

    public static void openLiveMode(Activity activity) {
        StarlightLogger.i("LIVE", "openLiveMode invoked -> launching dedicated Live Studio");
        sLiveStudioActive = true;
        sLiveStudioEnteredAt = SystemClock.uptimeMillis();
        onModeChanged(activity, MODE_ASSIST_CAM_FRIEND);
    }

    private static void exitLiveStudio(Activity activity) {
        StarlightLogger.i("LIVE", "Exiting Live Stream Studio -> returning to Photo mode");
        sLiveStudioActive = false;
        sCurrentModeId = MODE_CAPTURE;
        if (sMain != null) {
            sMain.post(() -> {
                applyModeVisibility(MODE_CAPTURE);
                StarlightStatsHud.refresh(activity);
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
            StarlightLiveService.start(activity, resultCode, data);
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

    private static int readIntField(Object target, String fieldName, int fallback) {
        if (target == null) {
            return fallback;
        }
        try {
            java.lang.reflect.Field f = findField(target.getClass(), fieldName);
            if (f != null) {
                return f.getInt(target);
            }
        } catch (Throwable ignored) {
        }
        return fallback;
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

    /**
     * Kept as a no-op alias for legacy callers; simply refreshes the active opaque theme & typography.
     */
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

            if (sPhotoStarButton != null) {
                boolean active = p.getBoolean(KEY_AUTO, false);
                styleNativeTopChip(ctx, sPhotoStarButton, active, "\u2726");
            }
            if (sVideoSrButton != null) {
                boolean active = p.getBoolean(KEY_AUTO_VIDEO, false);
                styleNativeTopChip(ctx, sVideoSrButton, active, active ? "SR ON" : "SR OFF");
            }
            if (sVideoSrLabel != null) {
                sVideoSrLabel.setTextColor(pal.textPrimary);
                StarlightTheme.applyFont(sVideoSrLabel, ctx, true, true);
            }
            if (sVideoSubmenuRow != null) {
                sVideoSubmenuRow.setBackground(StarlightTheme.makeCardBg(ctx, dp(ctx, 16)));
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
            if (sLiveStudioTransportBadge != null) {
                sLiveStudioTransportBadge.setText(transport);
                sLiveStudioTransportBadge.setTextColor(pal.textPrimary);
                sLiveStudioTransportBadge.setBackground(StarlightTheme.makeSurfacePillBg(ctx, dp(ctx, 10), pal.border));
                StarlightTheme.applyFont(sLiveStudioTransportBadge, ctx, true, true);
            }
            if (sLiveStudioViewers != null) {
                sLiveStudioViewers.setText(viewers + (viewers == 1 ? " VIEWER" : " VIEWERS"));
                sLiveStudioViewers.setTextColor(pal.textSecondary);
                StarlightTheme.applyFont(sLiveStudioViewers, ctx, false, true);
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

            String q = p.getString(KEY_STREAM_QUALITY, "720p15");
            String resTag = q.startsWith("1080") ? "1080P" : (q.startsWith("540") || q.startsWith("480") ? "540P" : "720P");
            int fps = p.getInt(KEY_STREAM_FPS, q.endsWith("24") ? 24 : 15);
            if (sLiveDeckQualityBtn != null) {
                sLiveDeckQualityBtn.setText(resTag);
                styleDeckQuickPill(ctx, sLiveDeckQualityBtn, false);
            }
            if (sLiveDeckFpsBtn != null) {
                sLiveDeckFpsBtn.setText(fps + " FPS");
                styleDeckQuickPill(ctx, sLiveDeckFpsBtn, false);
            }
            if (sLiveDeckFlipBtn != null) {
                styleDeckQuickPill(ctx, sLiveDeckFlipBtn, false);
            }
            if (sLiveDeckFlashBtn != null) {
                styleDeckQuickPill(ctx, sLiveDeckFlashBtn, false);
            }
            if (sLiveDeckSrBtn != null) {
                boolean srOn = p.getBoolean(KEY_AUTO, false);
                sLiveDeckSrBtn.setText(srOn ? "\u2726 SR ON" : "\u2726 SR");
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
                                // Run slightly after smart-naming starts so both see finalized IS_PENDING=0 media cleanly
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
            int navBottom = navigationBarHeight(activity);

            // 1. Photo-only StarUpscale (✦) pill aligned dynamically to MainTopBarLayout centerY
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

            View nativeTopBar = activity.findViewById(ID_MAIN_TOP_BAR_LAYOUT);
            if (nativeTopBar != null) {
                nativeTopBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) ->
                        alignPhotoStarToNativeTopBar(activity));
            }
            alignPhotoStarToNativeTopBar(activity);

            // 2. Live System Stats HUD centered ABOVE the top-bar chevron (v)
            TextView hudView = StarlightStatsHud.createView(activity);
            int hudTop = Math.max(dp(activity, 4), statusBarHeight(activity) - dp(activity, 2));
            host.addView(hudView, StarlightStatsHud.createLayoutParams(activity, hudTop));

            // 3. Opaque Pro Processing Ring Capsule
            LinearLayout progressCapsule = StarlightProgressUi.createOverlayView(activity);
            host.addView(progressCapsule, StarlightProgressUi.createLayoutParams(activity, topInset + dp(activity, 56)));

            // 4. Dedicated Live Stream Studio Environment (Header + Bottom Control Deck)
            buildLiveStudioViews(activity, host, statusBarHeight(activity), navBottom);

            // 5. Slim opaque status pill & top hairline progress indicator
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

            refreshToolbarVisuals();
            refreshLiveHud();
        } catch (Throwable t) {
            Log.e(TAG, "attachNativeControls", t);
        }
    }

    private static void buildLiveStudioViews(final Activity activity, FrameLayout host,
                                             int statusBarH, int navBarH) {
        // --- A. Top Studio Broadcast Header (covers Photo top bar cleanly while in Live Studio) ---
        LinearLayout topBar = new LinearLayout(activity);
        topBar.setTag("starlight_live_studio_header");
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 10), dp(activity, 10));
        topBar.setBackground(StarlightTheme.makeCardBg(activity, dp(activity, 18)));
        topBar.setElevation(dp(activity, 10));
        topBar.setClickable(true);
        topBar.setVisibility(View.GONE);

        View dot = new View(activity);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(activity, 9), dp(activity, 9));
        dotLp.rightMargin = dp(activity, 8);
        topBar.addView(dot, dotLp);

        TextView stateTv = new TextView(activity);
        stateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.0f);
        stateTv.setSingleLine(true);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.rightMargin = dp(activity, 8);
        topBar.addView(stateTv, stLp);

        TextView transportBadge = new TextView(activity);
        transportBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.0f);
        transportBadge.setPadding(dp(activity, 8), dp(activity, 3), dp(activity, 8), dp(activity, 3));
        transportBadge.setSingleLine(true);
        transportBadge.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            SharedPreferences p = prefs(activity);
            String cur = p.getString(KEY_STREAM_TRANSPORT, "lan");
            String next = "lan".equalsIgnoreCase(cur) ? "dual" : ("dual".equalsIgnoreCase(cur) ? "online" : "lan");
            p.edit().putString(KEY_STREAM_TRANSPORT, next).apply();
            refreshLiveHud();
            status("Live Transport: " + next.toUpperCase(Locale.US));
        });
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.rightMargin = dp(activity, 8);
        topBar.addView(transportBadge, tbLp);

        TextView viewersTv = new TextView(activity);
        viewersTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.8f);
        viewersTv.setSingleLine(true);
        LinearLayout.LayoutParams vwLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        topBar.addView(viewersTv, vwLp);

        TextView exitBtn = makeNativeToolbarButton(activity, "EXIT", 10.5f, 52, 30);
        exitBtn.setPadding(dp(activity, 10), dp(activity, 5), dp(activity, 10), dp(activity, 5));
        exitBtn.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            exitLiveStudio(activity);
        });
        topBar.addView(exitBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(activity, 30)));

        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        topLp.topMargin = statusBarH + dp(activity, 24);
        topLp.leftMargin = dp(activity, 12);
        topLp.rightMargin = dp(activity, 12);
        host.addView(topBar, topLp);

        sLiveStudioTopBar = topBar;
        sLiveStudioDot = dot;
        sLiveStudioState = stateTv;
        sLiveStudioTransportBadge = transportBadge;
        sLiveStudioViewers = viewersTv;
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
        urlTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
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

        TextView copyBtn = makeNativeToolbarButton(activity, "COPY", 10.5f, 54, 28);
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

        // Deck Row 2: Quick Studio Pill Bar (Quality | FPS | Flip | Flash | SR)
        LinearLayout quickRow = new LinearLayout(activity);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams qRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qRowLp.topMargin = dp(activity, 10);

        TextView qualBtn = makeDeckPill(activity, "720P", v -> {
            SharedPreferences p = prefs(activity);
            String cur = p.getString(KEY_STREAM_QUALITY, "720p15");
            String next = cur.startsWith("540") ? "720p24" : (cur.startsWith("720") ? "1080p24" : "540p15");
            p.edit().putString(KEY_STREAM_QUALITY, next).apply();
            refreshLiveHud();
            status("Stream Resolution: " + next.toUpperCase(Locale.US));
        });
        TextView fpsBtn = makeDeckPill(activity, "15 FPS", v -> {
            SharedPreferences p = prefs(activity);
            int cur = p.getInt(KEY_STREAM_FPS, 15);
            int next = cur <= 15 ? 24 : (cur <= 24 ? 30 : 15);
            p.edit().putInt(KEY_STREAM_FPS, next).apply();
            refreshLiveHud();
            status("Stream Frame Rate: " + next + " FPS");
        });
        TextView flipBtn = makeDeckPill(activity, "FLIP", v -> {
            StarlightControl.switchCamera(activity);
            status("Switched Lens");
        });
        TextView flashBtn = makeDeckPill(activity, "FLASH", v -> {
            StarlightControl.setFlash(activity, "toggle");
        });
        TextView srBtn = makeDeckPill(activity, "\u2726 SR", v -> {
            SharedPreferences p = prefs(activity);
            boolean next = !p.getBoolean(KEY_AUTO, false);
            p.edit().putBoolean(KEY_AUTO, next).apply();
            refreshToolbarVisuals();
            status(next ? "StarUpscale ON" : "StarUpscale OFF");
        });

        TextView[] pills = {qualBtn, fpsBtn, flipBtn, flashBtn, srBtn};
        for (int i = 0; i < pills.length; i++) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, dp(activity, 34), 1.0f);
            if (i > 0) {
                plp.leftMargin = dp(activity, 6);
            }
            quickRow.addView(pills[i], plp);
        }
        deck.addView(quickRow, qRowLp);

        // Deck Row 3: Prominent Primary GO LIVE / STOP pill button
        TextView toggleBtn = makeNativeToolbarButton(activity, "\u25cf  GO LIVE", 13.0f, 120, 44);
        toggleBtn.setOnClickListener(v -> {
            haptic(v);
            StarlightSounds.playUiClick(activity);
            if (StarlightLiveService.isRunning()) {
                StarlightLiveService.stop(activity);
                status("Live broadcast stopped");
                refreshLiveHud();
            } else {
                requestScreenCapture(activity);
            }
        });
        LinearLayout.LayoutParams tgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 44));
        tgLp.topMargin = dp(activity, 12);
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
        sLiveDeckQualityBtn = qualBtn;
        sLiveDeckFpsBtn = fpsBtn;
        sLiveDeckFlipBtn = flipBtn;
        sLiveDeckFlashBtn = flashBtn;
        sLiveDeckSrBtn = srBtn;
        sLiveDeckToggleBtn = toggleBtn;
    }

    private static TextView makeDeckPill(final Activity activity, String label, View.OnClickListener listener) {
        TextView tv = makeNativeToolbarButton(activity, label, 10.2f, 44, 34);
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

    /**
     * Dynamically aligns Star (✦) to the exact vertical center of MIUI's MainTopBarLayout (0x7f0b07e6)
     * and keeps HUD centered above the top-bar chevron.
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
     * Positions the Video SR control cleanly RIGHT BELOW FragmentTopMenu's RecyclerView (0x7f0b07f5)
     * / ShapeBackGroundView (0x7f0b07ef) inside FragmentTopMenu's card container (0x7f0b07ee),
     * so it NEVER covers top-row icons or floats on the live viewfinder!
     */
    private static void updateVideoSubmenuSr(final Activity activity, boolean showing) {
        boolean shouldShow = showing && isVideoMode(sCurrentModeId) && !sLiveStudioActive;
        ViewGroup container = extractTopMenuContainer(
                sLastTopMenuFragment == null ? null : sLastTopMenuFragment.get(), activity);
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
            StarlightTheme.Palette pal = StarlightTheme.palette(activity);
            LinearLayout row = new LinearLayout(activity);
            row.setTag("starlight_video_submenu_sr_row");
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(activity, 14), dp(activity, 10), dp(activity, 12), dp(activity, 10));
            row.setBackground(StarlightTheme.makeCardBg(activity, dp(activity, 16)));
            row.setElevation(dp(activity, 8));

            TextView label = new TextView(activity);
            label.setText("\u2726 VIDEO SR \u00b7 ADRENO GPU");
            label.setTextColor(pal.textPrimary);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.8f);
            StarlightTheme.applyFont(label, activity, true, true);
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            row.addView(label, lblLp);

            TextView srBtn = makeNativeToolbarButton(activity, "SR OFF", 11.0f, 70, 32);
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
            row.addView(srBtn, new LinearLayout.LayoutParams(dp(activity, 74), dp(activity, 32)));

            int anchorTop = computeVideoSubmenuAnchorTop(activity, container);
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
            sVideoSubmenuRow = row;
            sVideoSrLabel = label;
            sVideoSrButton = srBtn;

            // Watch RecyclerView layout changes so Video SR snaps right below MIUI's submenu tiles
            View rv = container.findViewById(ID_TOP_MENU_RECYCLER);
            if (rv != null && !"starlight_rv_watched".equals(rv.getTag())) {
                rv.setTag("starlight_rv_watched");
                rv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) ->
                        repositionVideoSubmenuRow(activity, container));
            }
            StarlightLogger.i("UI", "Injected Video SR below FragmentTopMenu RecyclerView topMargin=" + anchorTop);
        }
        repositionVideoSubmenuRow(activity, container);
        sVideoSubmenuRow.setVisibility(View.VISIBLE);
        sVideoSubmenuRow.bringToFront();
        refreshToolbarVisuals();
    }

    private static void repositionVideoSubmenuRow(Activity activity, ViewGroup container) {
        if (sVideoSubmenuRow == null || container == null) {
            return;
        }
        int anchorTop = computeVideoSubmenuAnchorTop(activity, container);
        ViewGroup.LayoutParams lp = sVideoSubmenuRow.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            if (mlp.topMargin != anchorTop) {
                mlp.topMargin = anchorTop;
                sVideoSubmenuRow.setLayoutParams(mlp);
            }
        }
    }

    private static int computeVideoSubmenuAnchorTop(Activity activity, ViewGroup container) {
        int pad = dp(activity, 10);
        int anchor = 0;

        View rv = container.findViewById(ID_TOP_MENU_RECYCLER);
        if (rv == null) {
            rv = activity.findViewById(ID_TOP_MENU_RECYCLER);
        }
        if (rv != null && rv.getHeight() > 0) {
            int[] cLoc = new int[2];
            int[] rLoc = new int[2];
            container.getLocationInWindow(cLoc);
            rv.getLocationInWindow(rLoc);
            int relBottom = (rLoc[1] - cLoc[1]) + rv.getHeight();
            if (relBottom > dp(activity, 60)) {
                anchor = Math.max(anchor, relBottom + pad);
            }
        }

        View shape = container.findViewById(ID_TOP_MENU_SHAPE_BG);
        if (shape != null && shape.getHeight() > 0 && anchor == 0) {
            int[] cLoc = new int[2];
            int[] sLoc = new int[2];
            container.getLocationInWindow(cLoc);
            shape.getLocationInWindow(sLoc);
            int relBottom = (sLoc[1] - cLoc[1]) + shape.getHeight();
            if (relBottom > dp(activity, 60)) {
                anchor = relBottom + pad;
            }
        }

        if (anchor == 0) {
            Object frag = sLastTopMenuFragment == null ? null : sLastTopMenuFragment.get();
            int r0 = readIntField(frag, "r0", 0);
            int o0 = readIntField(frag, "o0", 0);
            int n0 = readIntField(frag, "n0", 0);
            int measured = r0 + Math.max(o0, n0);
            if (measured > dp(activity, 80)) {
                anchor = measured + pad;
            }
        }

        if (anchor < statusBarHeight(activity) + dp(activity, 118)) {
            anchor = statusBarHeight(activity) + dp(activity, 148);
        }
        return anchor;
    }

    private static void applyModeVisibility(int modeId) {
        boolean live = sLiveStudioActive || isLiveMode(modeId);
        boolean showStar = !live && isStarUpscalePhotoMode(modeId);
        if (sPhotoStarButton != null) {
            sPhotoStarButton.setVisibility(showStar ? View.VISIBLE : View.GONE);
        }
        if (sLiveStudioTopBar != null) {
            sLiveStudioTopBar.setVisibility(live ? View.VISIBLE : View.GONE);
        }
        if (sLiveStudioDeck != null) {
            sLiveStudioDeck.setVisibility(live ? View.VISIBLE : View.GONE);
        }
        if (sVideoSubmenuRow != null && (live || !isVideoMode(modeId) || !sTopMenuOpen)) {
            sVideoSubmenuRow.setVisibility(View.GONE);
        }
    }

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
