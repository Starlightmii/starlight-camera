package com.starlight.camera;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Starlight Customizable System Status Overlay (HUD) for Xiaomi Leica Camera v6.4 (ColorOS 17).
 *
 * Every individual metric can be toggled on/off independently from Settings -> System Status Overlay:
 *  - Averaged Multi-Core CPU Temp (trims single-core thermal spikes)
 *  - Battery / Skin Temp
 *  - CPU Load %
 *  - Adreno GPU Load % & MHz (reads SELinux-safe KernelSU mirror or kgsl sysfs)
 *  - Free RAM (GB)
 *  - Battery % & Charging indicator
 *  - Live UI / Preview FPS (Choreographer)
 *
 * Credits: Starlight.
 */
final class StarlightStatsHud {
    private static final String[] KSU_GPU_STAT_PATHS = {
            "/dev/starlight_gpu_stat",
            "/data/local/tmp/starlight_gpu_stat"
    };
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static ScheduledExecutorService sExec;
    private static ScheduledFuture<?> sTask;
    private static TextView sHudView;
    private static volatile boolean sVisible;
    private static volatile Context sAppCtx;
    private static final List<String> sCpuThermalPaths = new ArrayList<>();
    private static volatile boolean sThermalPathsScanned = false;

    private static long sPrevCpuTotal = 0L;
    private static long sPrevCpuIdle = 0L;
    private static volatile int sLastCpuPct = -1;

    private static final AtomicInteger sFrameCount = new AtomicInteger(0);
    private static volatile long sLastFpsSampleNs = 0L;
    private static volatile int sMeasuredUiFps = 60;
    private static volatile boolean sChoreographerActive = false;

    private static final Choreographer.FrameCallback FRAME_CB = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!sVisible || !sChoreographerActive) {
                return;
            }
            int frames = sFrameCount.incrementAndGet();
            long prev = sLastFpsSampleNs;
            if (prev == 0L) {
                sLastFpsSampleNs = frameTimeNanos;
            } else {
                long deltaNs = frameTimeNanos - prev;
                if (deltaNs >= 1_000_000_000L) {
                    sMeasuredUiFps = Math.max(1, Math.min(120, (int) Math.round((frames * 1_000_000_000.0) / deltaNs)));
                    sFrameCount.set(0);
                    sLastFpsSampleNs = frameTimeNanos;
                }
            }
            try {
                Choreographer.getInstance().postFrameCallback(this);
            } catch (Throwable ignored) {
            }
        }
    };

    private StarlightStatsHud() {
    }

    static TextView createView(Activity activity) {
        TextView tv = new TextView(activity);
        tv.setTag("starlight_stats_hud");
        tv.setTextColor(StarlightTheme.palette(activity).textPrimary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.0f);
        StarlightTheme.applyFont(tv, activity, true, true);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(
                StarlightGlass.dp(activity, 10),
                StarlightGlass.dp(activity, 3),
                StarlightGlass.dp(activity, 10),
                StarlightGlass.dp(activity, 3));
        tv.setBackground(StarlightTheme.makePillBg(activity, StarlightGlass.dp(activity, 14), false));
        tv.setElevation(StarlightGlass.dp(activity, 4));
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

    static void ensureAttached(Activity activity, FrameLayout host, int topMarginPx) {
        if (activity == null || host == null) return;
        boolean enabled = StarlightGlass.prefs(activity).getBoolean(StarlightGlass.KEY_STATS_HUD, false);
        if (!enabled) {
            if (sHudView != null) {
                sHudView.setVisibility(View.GONE);
            }
            return;
        }
        if (sHudView == null || sHudView.getParent() != host) {
            if (sHudView != null && sHudView.getParent() instanceof android.view.ViewGroup) {
                ((android.view.ViewGroup) sHudView.getParent()).removeView(sHudView);
            }
            host.addView(createView(activity), createLayoutParams(activity, topMarginPx));
        } else {
            updateTopMargin(topMarginPx);
        }
    }

    static void refresh(Context context) {
        if (context == null) {
            return;
        }
        sAppCtx = context.getApplicationContext();
        boolean enabled = StarlightGlass.prefs(sAppCtx).getBoolean(StarlightGlass.KEY_STATS_HUD, false);
        sVisible = enabled;
        MAIN.post(() -> {
            if (enabled && sHudView == null) {
                Activity act = StarlightGlass.currentActivity();
                if (act != null && !act.isFinishing()) {
                    View raw = act.findViewById(android.R.id.content);
                    if (raw instanceof FrameLayout) {
                        int top = StarlightGlass.getStatusBarTop(act);
                        ensureAttached(act, (FrameLayout) raw, top);
                    }
                }
            }
            if (sHudView != null) {
                sHudView.setBackground(StarlightTheme.makePillBg(sAppCtx, StarlightGlass.dp(sAppCtx, 14), false));
                StarlightTheme.applyFont(sHudView, sAppCtx, true, true);
                sHudView.setVisibility(enabled ? View.VISIBLE : View.GONE);
            }
            if (enabled) {
                startChoreographer();
            } else {
                stopChoreographer();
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
        MAIN.post(StarlightStatsHud::stopChoreographer);
    }

    static void destroy() {
        stopSampler();
        MAIN.post(StarlightStatsHud::stopChoreographer);
        sHudView = null;
    }

    private static void startChoreographer() {
        if (sChoreographerActive) return;
        sChoreographerActive = true;
        sFrameCount.set(0);
        sLastFpsSampleNs = 0L;
        try {
            Choreographer.getInstance().postFrameCallback(FRAME_CB);
        } catch (Throwable ignored) {
        }
    }

    private static void stopChoreographer() {
        sChoreographerActive = false;
        try {
            Choreographer.getInstance().removeFrameCallback(FRAME_CB);
        } catch (Throwable ignored) {
        }
    }

    private static synchronized void startSampler() {
        if (sTask != null && !sTask.isCancelled()) return;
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
        if (ctx == null || !sVisible) return;
        try {
            SharedPreferences p = StarlightGlass.prefs(ctx);
            boolean showCpuTemp = p.getBoolean(StarlightGlass.KEY_HUD_CPU_TEMP, true);
            boolean showBatTemp = p.getBoolean(StarlightGlass.KEY_HUD_BAT_TEMP, true);
            boolean showCpuPct = p.getBoolean(StarlightGlass.KEY_HUD_CPU_PCT, true);
            boolean showGpu = p.getBoolean(StarlightGlass.KEY_HUD_GPU, true);
            boolean showRam = p.getBoolean(StarlightGlass.KEY_HUD_RAM, true);
            boolean showBat = p.getBoolean(StarlightGlass.KEY_HUD_BAT, true);
            boolean showFps = p.getBoolean(StarlightGlass.KEY_HUD_FPS, false);

            BatterySnapshot bat = (showCpuTemp || showBatTemp || showBat) ? readBattery(ctx) : new BatterySnapshot(100, false, 33f);
            float avgCpuC = showCpuTemp ? readAveragedCpuThermalC(bat.tempC) : 33f;
            int cpuPct = showCpuPct ? readCpuUsagePct() : -1;
            String gpuStats = showGpu ? readGpuStats() : null;
            String ram = showRam ? readRamSummary(ctx) : null;

            StarlightTheme.Palette pal = StarlightTheme.palette(ctx);
            int dotColor = StarlightLiveService.isRunning() ? 0xFFFF453A : StarlightTheme.highlightColor(ctx);
            int tempColor = avgCpuC >= 49.0f ? 0xFFFF6B6B : (avgCpuC >= 42.0f ? 0xFFF59E0B : pal.textPrimary);
            int batTempColor = bat.tempC >= 43.0f ? 0xFFFF6B6B : (bat.tempC >= 39.0f ? 0xFFF59E0B : pal.textPrimary);
            int batColor = bat.charging ? 0xFF34D399
                    : (bat.level <= 10 ? 0xFFFF6B6B : (bat.level <= 20 ? 0xFFF59E0B : pal.textPrimary));

            SpannableStringBuilder ssb = new SpannableStringBuilder();
            appendColored(ssb, "\u25cf ", dotColor);
            boolean needSep = false;

            if (showCpuTemp) {
                appendColored(ssb, String.format(Locale.US, "CPU %.1f\u00b0C", avgCpuC), tempColor);
                needSep = true;
            }
            if (showBatTemp && bat.tempC > 10f && bat.tempC < 75f) {
                if (needSep) appendColored(ssb, " \u00b7 ", pal.textSecondary);
                appendColored(ssb, String.format(Locale.US, "BAT %.1f\u00b0C", bat.tempC), batTempColor);
                needSep = true;
            }
            if (showCpuPct) {
                if (needSep) appendColored(ssb, " \u00b7 ", pal.textSecondary);
                String cpuLabel = cpuPct >= 0 ? ("CPU " + cpuPct + "%") : "CPU --";
                appendColored(ssb, cpuLabel, pal.textPrimary);
                needSep = true;
            }
            if (showGpu && gpuStats != null) {
                if (needSep) appendColored(ssb, " \u00b7 ", pal.textSecondary);
                appendColored(ssb, gpuStats, pal.textPrimary);
                needSep = true;
            }
            if (showRam && ram != null) {
                if (needSep) appendColored(ssb, " \u00b7 ", pal.textSecondary);
                appendColored(ssb, ram, pal.textPrimary);
                needSep = true;
            }
            if (showBat) {
                if (needSep) appendColored(ssb, " \u00b7 ", pal.textSecondary);
                String batLabel = (bat.charging ? "\u26a1" : "") + bat.level + "%";
                appendColored(ssb, batLabel, batColor);
                needSep = true;
            }
            if (showFps) {
                if (needSep) appendColored(ssb, " \u00b7 ", pal.textSecondary);
                appendColored(ssb, sMeasuredUiFps + "FPS", pal.tempCool);
                needSep = true;
            }
            if (!needSep) {
                appendColored(ssb, "HUD Active (pick items in Settings)", pal.textSecondary);
            }

            MAIN.post(() -> {
                TextView tv = sHudView;
                if (tv != null && sVisible) {
                    tv.setText(ssb);
                    if (tv.getVisibility() != View.VISIBLE) {
                        tv.setVisibility(View.VISIBLE);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void appendColored(SpannableStringBuilder ssb, String text, int color) {
        int start = ssb.length();
        ssb.append(text);
        ssb.setSpan(new ForegroundColorSpan(color), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static final class BatterySnapshot {
        final int level;
        final boolean charging;
        final float tempC;

        BatterySnapshot(int level, boolean charging, float tempC) {
            this.level = level;
            this.charging = charging;
            this.tempC = tempC;
        }
    }

    private static BatterySnapshot readBattery(Context ctx) {
        try {
            Intent intent = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int tenthsTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL;
                int pct = (level >= 0 && scale > 0) ? Math.max(0, Math.min(100, (level * 100) / scale)) : 100;
                float temp = tenthsTemp > 0 ? (tenthsTemp / 10.0f) : -1f;
                return new BatterySnapshot(pct, charging, temp);
            }
        } catch (Throwable ignored) {
        }
        return new BatterySnapshot(100, false, 33.0f);
    }

    private static float readAveragedCpuThermalC(float batteryFallbackC) {
        if (!sThermalPathsScanned) {
            scanCpuThermalZones();
        }
        List<Float> samples = new ArrayList<>();
        synchronized (sCpuThermalPaths) {
            for (String path : sCpuThermalPaths) {
                float v = readThermalFile(path);
                if (v >= 15.0f && v <= 85.0f) {
                    samples.add(v);
                }
            }
        }
        if (!samples.isEmpty()) {
            Collections.sort(samples);
            int start = samples.size() >= 5 ? 1 : 0;
            int end = samples.size() >= 4 ? samples.size() - 1 : samples.size();
            float sum = 0f;
            int count = 0;
            for (int i = start; i < end; i++) {
                sum += samples.get(i);
                count++;
            }
            if (count > 0) return sum / count;
        }
        return (batteryFallbackC > 10f && batteryFallbackC < 80f) ? batteryFallbackC : 34.0f;
    }

    private static synchronized void scanCpuThermalZones() {
        if (sThermalPathsScanned) return;
        sThermalPathsScanned = true;
        sCpuThermalPaths.clear();
        try {
            File dir = new File("/sys/class/thermal");
            File[] zones = dir.listFiles();
            if (zones == null) return;
            List<String> fallbackZones = new ArrayList<>();
            for (File z : zones) {
                if (!z.getName().startsWith("thermal_zone")) continue;
                String type = readSmallText(new File(z, "type"));
                String tempPath = new File(z, "temp").getAbsolutePath();
                float val = readThermalFile(tempPath);
                if (val < 15f || val > 85f) continue;
                String lower = type == null ? "" : type.toLowerCase(Locale.US);
                if (lower.contains("cpu") || lower.contains("cluster") || lower.contains("tsens")
                        || lower.contains("soc") || lower.contains("skin")) {
                    sCpuThermalPaths.add(tempPath);
                } else if (!lower.contains("bat") && !lower.contains("chg") && !lower.contains("usb")) {
                    fallbackZones.add(tempPath);
                }
            }
            if (sCpuThermalPaths.isEmpty()) {
                sCpuThermalPaths.addAll(fallbackZones);
            }
        } catch (Throwable ignored) {
        }
    }

    private static int readCpuUsagePct() {
        String line = readSmallText(new File("/proc/stat"));
        if (line != null && line.startsWith("cpu ")) {
            try {
                String[] toks = line.trim().split("\\s+");
                if (toks.length >= 5) {
                    long user = Long.parseLong(toks[1]);
                    long nice = Long.parseLong(toks[2]);
                    long sys = Long.parseLong(toks[3]);
                    long idle = Long.parseLong(toks[4]);
                    long iowait = toks.length > 5 ? Long.parseLong(toks[5]) : 0L;
                    long irq = toks.length > 6 ? Long.parseLong(toks[6]) : 0L;
                    long softirq = toks.length > 7 ? Long.parseLong(toks[7]) : 0L;
                    long total = user + nice + sys + idle + iowait + irq + softirq;
                    long idleAll = idle + iowait;
                    if (sPrevCpuTotal > 0L && total > sPrevCpuTotal) {
                        long dTotal = total - sPrevCpuTotal;
                        long dIdle = Math.max(0L, idleAll - sPrevCpuIdle);
                        sLastCpuPct = (int) Math.max(0L, Math.min(100L, ((dTotal - dIdle) * 100L) / dTotal));
                    }
                    sPrevCpuTotal = total;
                    sPrevCpuIdle = idleAll;
                    return sLastCpuPct;
                }
            } catch (Throwable ignored) {
            }
        }
        // Android 17 SELinux blocks /proc/stat for untrusted/priv camera apps; fall back to
        // KernelSU active-only mirrored cpu=<pct> token in /dev/starlight_gpu_stat.
        for (String path : KSU_GPU_STAT_PATHS) {
            File ksuStat = new File(path);
            if (ksuStat.exists() && ksuStat.canRead()) {
                long ageMs = Math.abs(System.currentTimeMillis() - ksuStat.lastModified());
                if (ageMs < 20_000L) {
                    int mirrored = parseMirroredCpuPct(readSmallText(ksuStat));
                    if (mirrored >= 0) {
                        sLastCpuPct = mirrored;
                        return sLastCpuPct;
                    }
                }
            }
        }
        return sLastCpuPct;
    }

    static int parseMirroredCpuPct(String raw) {
        if (raw == null || raw.isEmpty()) return -1;
        try {
            String[] toks = raw.trim().split("\\s+");
            for (String tok : toks) {
                if (tok.startsWith("cpu=")) {
                    int v = Integer.parseInt(tok.substring(4));
                    if (v >= 0 && v <= 100) return v;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static String readGpuStats() {
        int busyPct = -1;
        int freqMhz = -1;

        for (String path : KSU_GPU_STAT_PATHS) {
            File ksuStat = new File(path);
            if (ksuStat.exists() && ksuStat.canRead()) {
                long ageMs = Math.abs(System.currentTimeMillis() - ksuStat.lastModified());
                if (ageMs < 20_000L) {
                    String raw = readSmallText(ksuStat);
                    if (raw != null && !raw.isEmpty()) {
                        try {
                            String[] toks = raw.trim().split("\\s+");
                            for (String tok : toks) {
                                if (tok.startsWith("busy=")) {
                                    int v = Integer.parseInt(tok.substring(5));
                                    if (v >= 0) busyPct = Math.min(100, v);
                                } else if (tok.startsWith("freq=")) {
                                    long v = Long.parseLong(tok.substring(5));
                                    freqMhz = v > 1_000_000L ? (int) (v / 1_000_000L) : (int) v;
                                }
                            }
                            // Also accept legacy plain "<busy> <clkHz>" format
                            if (busyPct < 0 && freqMhz <= 0 && toks.length >= 2) {
                                int b = Integer.parseInt(toks[0]);
                                long clk = Long.parseLong(toks[1]);
                                if (b >= 0) busyPct = Math.min(100, b);
                                if (clk > 1_000_000L) freqMhz = (int) (clk / 1_000_000L);
                                else if (clk > 50L) freqMhz = (int) clk;
                            }
                        } catch (Throwable ignored) {
                        }
                        if (busyPct >= 0 || freqMhz > 0) break;
                    }
                }
            }
        }

        if (busyPct < 0) {
            String pctRaw = readSmallText(new File("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"));
            if (pctRaw != null) {
                try {
                    busyPct = Math.max(0, Math.min(100, Integer.parseInt(pctRaw.replace("%", "").trim())));
                } catch (Throwable ignored) {
                }
            }
        }
        if (busyPct < 0) {
            String busyRaw = readSmallText(new File("/sys/class/kgsl/kgsl-3d0/gpubusy"));
            if (busyRaw != null) {
                try {
                    String[] parts = busyRaw.trim().split("\\s+");
                    if (parts.length >= 2) {
                        long b = Long.parseLong(parts[0]);
                        long tot = Long.parseLong(parts[1]);
                        if (tot > 0) busyPct = (int) Math.max(0, Math.min(100, (b * 100L) / tot));
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        if (freqMhz <= 0) {
            String[] freqPaths = {
                    "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq",
                    "/sys/class/kgsl/kgsl-3d0/gpuclk",
                    "/sys/class/kgsl/kgsl-3d0/clock_mhz"
            };
            for (String fp : freqPaths) {
                String fRaw = readSmallText(new File(fp));
                if (fRaw != null) {
                    try {
                        long hz = Long.parseLong(fRaw.trim());
                        if (hz > 1_000_000L) freqMhz = (int) (hz / 1_000_000L);
                        else if (hz > 100L) freqMhz = (int) hz;
                        if (freqMhz > 0) break;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }

        if (busyPct >= 0 && freqMhz > 0) return String.format(Locale.US, "GPU %d%% %dMHz", busyPct, freqMhz);
        if (busyPct >= 0) return String.format(Locale.US, "GPU %d%%", busyPct);
        if (freqMhz > 0) return String.format(Locale.US, "GPU %dMHz", freqMhz);
        return "GPU --";
    }

    private static String readRamSummary(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                long freeMb = mi.availMem / (1024L * 1024L);
                return String.format(Locale.US, "RAM %.1fG", freeMb / 1024f);
            }
        } catch (Throwable ignored) {
        }
        return "RAM --";
    }

    private static float readThermalFile(String path) {
        String raw = readSmallText(new File(path));
        if (raw == null || raw.isEmpty()) return -1f;
        try {
            float v = Float.parseFloat(raw.trim());
            if (v > 1000f) return v / 1000.0f;
            if (v > 120f) return v / 10.0f;
            return v;
        } catch (Throwable ignored) {
            return -1f;
        }
    }

    private static String readSmallText(File file) {
        if (!file.exists() || !file.canRead()) return null;
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            return br.readLine();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
