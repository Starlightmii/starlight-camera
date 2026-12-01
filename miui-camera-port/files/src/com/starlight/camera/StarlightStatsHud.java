package com.starlight.camera;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Starlight GCam-style System Stats HUD for MIUI Camera 6.1 (ColorOS 17 sweet/sweetin).
 * Displays live CPU/Thermal °C, Free/Total RAM, GPU EGL acceleration status, and active
 * mode/FPS/SR telemetry inside a translucent ColorOS 17 Liquid Glass pill.
 * Zero main-thread disk I/O: all sysfs reads run on a single background sampler while active.
 * Credits: Starlight.
 */
final class StarlightStatsHud {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static ScheduledExecutorService sExec;
    private static ScheduledFuture<?> sTask;
    private static TextView sHudView;
    private static volatile boolean sVisible;
    private static volatile Context sAppCtx;
    private static String sCachedThermalPath;

    private StarlightStatsHud() {
    }

    static TextView createView(Activity activity) {
        TextView tv = new TextView(activity);
        tv.setTag("starlight_stats_hud");
        tv.setTextColor(0xFFEAF5FF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.8f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        try {
            tv.setFontFeatureSettings("tnum");
        } catch (Throwable ignored) {
        }
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setSingleLine(true);
        tv.setPadding(
                StarlightGlass.dp(activity, 10),
                StarlightGlass.dp(activity, 4),
                StarlightGlass.dp(activity, 10),
                StarlightGlass.dp(activity, 4));
        tv.setBackground(StarlightGlass.makeGlassBg(
                activity, StarlightGlass.dp(activity, 12), 0xB80E1826, 0x9908101A, 0x7CE0FF));
        tv.setElevation(StarlightGlass.dp(activity, 3));
        tv.setVisibility(View.GONE);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sHudView = tv;
        sAppCtx = activity.getApplicationContext();
        return tv;
    }

    static FrameLayout.LayoutParams createLayoutParams(Activity activity, int topMarginPx) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        lp.topMargin = topMarginPx;
        lp.leftMargin = StarlightGlass.dp(activity, 12);
        return lp;
    }

    static void updateTopMargin(int topMarginPx) {
        TextView view = sHudView;
        if (view != null && view.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
            if (lp.topMargin != topMarginPx) {
                lp.topMargin = topMarginPx;
                view.setLayoutParams(lp);
            }
        }
    }

    static void refresh(Context context) {
        if (context == null) {
            return;
        }
        sAppCtx = context.getApplicationContext();
        boolean enabled = StarlightGlass.prefs(sAppCtx).getBoolean(StarlightGlass.KEY_STATS_HUD, true);
        sVisible = enabled;
        MAIN.post(() -> {
            if (sHudView != null) {
                sHudView.setVisibility(enabled ? View.VISIBLE : View.GONE);
            }
        });
        if (enabled) {
            startSampler();
        } else {
            stopSampler();
        }
    }

    static void pause() {
        stopSampler();
    }

    static void destroy() {
        stopSampler();
        sHudView = null;
    }

    private static synchronized void startSampler() {
        if (sTask != null && !sTask.isCancelled()) {
            return;
        }
        if (sExec == null || sExec.isShutdown()) {
            sExec = Executors.newSingleThreadScheduledExecutor();
        }
        sTask = sExec.scheduleAtFixedRate(StarlightStatsHud::sampleAndRender, 0L, 1200L, TimeUnit.MILLISECONDS);
    }

    private static synchronized void stopSampler() {
        if (sTask != null) {
            sTask.cancel(false);
            sTask = null;
        }
    }

    private static void sampleAndRender() {
        Context ctx = sAppCtx;
        if (ctx == null || !sVisible) {
            return;
        }
        try {
            float tempC = readThermalC(ctx);
            String ram = readRamSummary(ctx);
            SharedPreferences p = StarlightGlass.prefs(ctx);
            boolean gpu = p.getBoolean(StarlightGlass.KEY_HW_ACCEL, true);
            boolean accel = p.getBoolean(StarlightGlass.KEY_SYS_ACCEL, true);
            boolean autoSr = p.getBoolean(StarlightGlass.KEY_AUTO, false);
            int scale = Math.max(2, Math.min(4, p.getInt(StarlightGlass.KEY_SCALE, 2)));

            String mode = StarlightGlass.currentModeName().toUpperCase(Locale.US);
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US, "%.1f\u00b0C", tempC));
            sb.append(" \u00b7 ").append(ram);
            sb.append(" \u00b7 ").append(gpu ? "GPU" : "CPU");
            if (accel) {
                sb.append("+");
            }
            sb.append(" \u00b7 ").append(mode);
            if ("VIDEO".equals(mode)) {
                int maxFps = StarlightGlass.getTarget1080pMaxFps(ctx);
                sb.append(StarlightGlass.is4k60Unlocked(ctx) ? " 4K60/" + maxFps + "F" : " " + maxFps + "F");
            } else if (autoSr) {
                sb.append(" SR").append(scale).append("x");
            }
            final String line = sb.toString();
            final int textColor = tempC >= 45.0f ? 0xFFFF8A80
                    : (tempC >= 40.5f ? 0xFFFFD180 : 0xFFEAF5FF);

            MAIN.post(() -> {
                TextView tv = sHudView;
                if (tv != null && sVisible) {
                    tv.setText(line);
                    tv.setTextColor(textColor);
                    if (tv.getVisibility() != View.VISIBLE) {
                        tv.setVisibility(View.VISIBLE);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static String readRamSummary(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long freeMb = mi.availMem / (1024L * 1024L);
                long totalMb = Math.max(1L, mi.totalMem / (1024L * 1024L));
                return String.format(Locale.US, "RAM %.1f/%.0fG", freeMb / 1024f, totalMb / 1024f);
            }
        } catch (Throwable ignored) {
        }
        return "RAM --";
    }

    private static float readThermalC(Context ctx) {
        if (sCachedThermalPath != null) {
            float v = readThermalFile(sCachedThermalPath);
            if (v > 10f && v < 95f) {
                return v;
            }
        }
        // Scan Qualcomm sm6150 / ColorOS thermal zones for CPU/SoC or skin temp
        try {
            File dir = new File("/sys/class/thermal");
            File[] zones = dir.listFiles();
            if (zones != null) {
                String fallbackPath = null;
                for (File z : zones) {
                    if (!z.getName().startsWith("thermal_zone")) {
                        continue;
                    }
                    String type = readSmallText(new File(z, "type"));
                    String tempPath = new File(z, "temp").getAbsolutePath();
                    float val = readThermalFile(tempPath);
                    if (val <= 15f || val >= 95f) {
                        continue;
                    }
                    String lower = type == null ? "" : type.toLowerCase(Locale.US);
                    if (lower.contains("cpu") || lower.contains("soc") || lower.contains("tsens")) {
                        sCachedThermalPath = tempPath;
                        return val;
                    }
                    if (fallbackPath == null) {
                        fallbackPath = tempPath;
                    }
                }
                if (fallbackPath != null) {
                    sCachedThermalPath = fallbackPath;
                    return readThermalFile(fallbackPath);
                }
            }
        } catch (Throwable ignored) {
        }
        // Guaranteed fallback: Android battery temperature (always accessible without root)
        try {
            Intent intent = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 320);
                return tenths / 10.0f;
            }
        } catch (Throwable ignored) {
        }
        return 34.0f;
    }

    private static float readThermalFile(String path) {
        String raw = readSmallText(new File(path));
        if (raw == null || raw.isEmpty()) {
            return -1f;
        }
        try {
            float v = Float.parseFloat(raw.trim());
            if (v > 1000f) {
                return v / 1000.0f;
            }
            if (v > 120f) {
                return v / 10.0f;
            }
            return v;
        } catch (Throwable ignored) {
            return -1f;
        }
    }

    private static String readSmallText(File file) {
        if (!file.exists() || !file.canRead()) {
            return null;
        }
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            return br.readLine();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
