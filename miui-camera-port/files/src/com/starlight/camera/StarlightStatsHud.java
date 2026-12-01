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
 * Starlight GCam-style System Stats HUD for MIUI Camera 6.1 (Compat20 · ColorOS 17).
 *
 * - Relocated CENTERED ABOVE the top-bar chevron (`v`) inside the black top header bezel
 *   so it NEVER covers the viewfinder or Pro Mode histogram.
 * - Samples REAL live Adreno 618 GPU load % & clock MHz from kgsl-3d0 sysfs alongside
 *   SoC/Battery thermal °C, Free/Total RAM, and live negotiated Mode/FPS/SR telemetry.
 * - Dynamically matches the active UI Theme (Liquid Glass / MIUI Default / Leica Dark).
 *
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
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.2f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        try {
            tv.setFontFeatureSettings("tnum");
        } catch (Throwable ignored) {
        }
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(
                StarlightGlass.dp(activity, 9),
                StarlightGlass.dp(activity, 2),
                StarlightGlass.dp(activity, 9),
                StarlightGlass.dp(activity, 2));
        tv.setBackground(StarlightTheme.makePillBg(activity, StarlightGlass.dp(activity, 11), false));
        tv.setElevation(StarlightGlass.dp(activity, 4));
        tv.setVisibility(View.GONE);
        tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        sHudView = tv;
        sAppCtx = activity.getApplicationContext();
        return tv;
    }

    /**
     * Anchors the HUD pill CENTERED horizontally ABOVE the top-bar down-arrow (`v`)
     * right inside the black status-bar/top-bezel margin — never touching viewfinder elements.
     */
    static FrameLayout.LayoutParams createLayoutParams(Activity activity, int topMarginPx) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Math.max(StarlightGlass.dp(activity, 2), topMarginPx);
        return lp;
    }

    static void updateTopMargin(int topMarginPx) {
        TextView view = sHudView;
        if (view != null && view.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
            int safeTop = Math.max(4, topMarginPx);
            if (lp.topMargin != safeTop || lp.gravity != (Gravity.TOP | Gravity.CENTER_HORIZONTAL)) {
                lp.topMargin = safeTop;
                lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
                lp.leftMargin = 0;
                view.setLayoutParams(lp);
            }
        }
    }

    static void refreshTheme(Context context) {
        final Context ctx = context != null ? context : sAppCtx;
        if (ctx == null) {
            return;
        }
        MAIN.post(() -> {
            TextView tv = sHudView;
            if (tv != null) {
                tv.setBackground(StarlightTheme.makePillBg(ctx, StarlightGlass.dp(ctx, 11), false));
            }
        });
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
                sHudView.setBackground(StarlightTheme.makePillBg(sAppCtx, StarlightGlass.dp(sAppCtx, 11), false));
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
            String gpuStats = readGpuStats(ctx);
            SharedPreferences p = StarlightGlass.prefs(ctx);
            boolean autoSr = p.getBoolean(StarlightGlass.KEY_AUTO, false);
            int scale = Math.max(2, Math.min(4, p.getInt(StarlightGlass.KEY_SCALE, 2)));

            String mode = StarlightGlass.currentModeName().toUpperCase(Locale.US);
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US, "%.1f\u00b0C", tempC));
            sb.append(" \u00b7 ").append(gpuStats);
            sb.append(" \u00b7 ").append(ram);
            sb.append(" \u00b7 ").append(mode);
            if ("VIDEO".equals(mode)) {
                sb.append(" ").append(StarlightHalGuard.getNegotiatedFps()).append("F");
            } else if (autoSr) {
                sb.append(" SR").append(scale).append("x");
            }
            final String line = sb.toString();
            final int textColor = tempC >= 52.0f ? 0xFFFF8A80
                    : (tempC >= 44.0f ? 0xFFFFD180 : 0xFFEAF5FF);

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

    /**
     * Reads real Adreno 618 (sm6150 / kgsl-3d0) GPU utilization % and frequency MHz.
     * Falls back cleanly to active EGL/Accel label if SELinux blocks kgsl sysfs.
     */
    private static String readGpuStats(Context ctx) {
        int busyPct = -1;
        int freqMhz = -1;

        // 1. Direct Qualcomm Adreno gpu_busy_percentage (e.g. "34 %")
        String pctRaw = readSmallText(new File("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"));
        if (pctRaw != null) {
            try {
                String digits = pctRaw.replace("%", "").trim();
                busyPct = Math.max(0, Math.min(100, Integer.parseInt(digits)));
            } catch (Throwable ignored) {
            }
        }
        // 2. Fallback: kgsl gpubusy ("busy total")
        if (busyPct < 0) {
            String busyRaw = readSmallText(new File("/sys/class/kgsl/kgsl-3d0/gpubusy"));
            if (busyRaw != null) {
                try {
                    String[] parts = busyRaw.trim().split("\\s+");
                    if (parts.length >= 2) {
                        long b = Long.parseLong(parts[0]);
                        long tot = Long.parseLong(parts[1]);
                        if (tot > 0) {
                            busyPct = (int) Math.max(0, Math.min(100, (b * 100L) / tot));
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        // 3. Adreno clock MHz
        String[] freqPaths = {
                "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq",
                "/sys/class/kgsl/kgsl-3d0/gpuclk"
        };
        for (String fp : freqPaths) {
            String fRaw = readSmallText(new File(fp));
            if (fRaw != null) {
                try {
                    long hz = Long.parseLong(fRaw.trim());
                    if (hz > 1_000_000L) {
                        freqMhz = (int) (hz / 1_000_000L);
                    } else if (hz > 100L) {
                        freqMhz = (int) hz;
                    }
                    if (freqMhz > 0) {
                        break;
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        if (busyPct >= 0 && freqMhz > 0) {
            return String.format(Locale.US, "GPU %d%% %dMHz", busyPct, freqMhz);
        }
        if (busyPct >= 0) {
            return String.format(Locale.US, "GPU %d%%", busyPct);
        }
        if (freqMhz > 0) {
            return String.format(Locale.US, "GPU %dMHz", freqMhz);
        }
        boolean hw = StarlightGlass.prefs(ctx).getBoolean(StarlightGlass.KEY_HW_ACCEL, true);
        return hw ? "GPU EGL" : "CPU SR";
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
                    if (lower.contains("cpu") || lower.contains("soc") || lower.contains("tsens")
                            || lower.contains("gpuss")) {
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
