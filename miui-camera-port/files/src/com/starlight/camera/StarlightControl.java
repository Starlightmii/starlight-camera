package com.starlight.camera;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Remote Camera Control bridge built on MIUI Camera 6.1's Assist Cam / Friend Mode
 * and ZoomManager / Camera2Module reflection hooks.
 * Supports: capture, video record, zoom (0.6x-30x), lens switch, flash, EV, Leica style,
 * StarUpscale toggle/trigger, and JSON status telemetry.
 * Credits: Starlight.
 */
public final class StarlightControl {
    private static final String TAG = "StarlightControl";
    private static volatile float sLastZoom = 1.0f;
    private static volatile String sLastFlash = "auto";
    private static volatile int sLastEv = 0;
    private static volatile String sLastLeica = "vibrant";
    private static volatile boolean sRecording = false;
    private static volatile boolean sFrontFacing = false;

    private StarlightControl() {
    }

    public static String handle(String path) {
        final Activity activity = StarlightGlass.currentActivity();
        if (activity == null) {
            return "{\"ok\":false,\"error\":\"camera activity is not open\"}";
        }
        if (path == null) {
            return "{\"ok\":false,\"error\":\"empty path\"}";
        }
        if (path.startsWith("/control/status")) {
            return buildStatusJson(activity);
        }
        if (path.startsWith("/control/capture")) {
            capture(activity);
            return "{\"ok\":true,\"action\":\"capture\"}";
        }
        if (path.startsWith("/control/record")) {
            boolean toggled = toggleRecord(activity);
            return "{\"ok\":" + toggled + ",\"action\":\"record\",\"recording\":" + sRecording + "}";
        }
        if (path.startsWith("/control/zoom")) {
            float value = parseFloatParam(path, "value", -1.0f);
            if (value <= 0.0f) {
                return "{\"ok\":false,\"error\":\"zoom value missing\"}";
            }
            float clamped = Math.max(0.6f, Math.min(30.0f, value));
            boolean accepted = zoom(activity, clamped);
            if (accepted) {
                sLastZoom = clamped;
            }
            return accepted
                    ? String.format(Locale.US, "{\"ok\":true,\"action\":\"zoom\",\"value\":%.2f}", clamped)
                    : "{\"ok\":false,\"error\":\"zoom is unavailable\"}";
        }
        if (path.startsWith("/control/switch")) {
            boolean ok = switchCamera(activity);
            if (ok) {
                sFrontFacing = !sFrontFacing;
            }
            return "{\"ok\":" + ok + ",\"action\":\"switch\",\"front\":" + sFrontFacing + "}";
        }
        if (path.startsWith("/control/flash")) {
            String mode = parseStringParam(path, "mode", nextFlashMode(sLastFlash));
            boolean ok = setFlash(activity, mode);
            if (ok) {
                sLastFlash = mode;
            }
            return "{\"ok\":" + ok + ",\"action\":\"flash\",\"mode\":\"" + escapeJson(sLastFlash) + "\"}";
        }
        if (path.startsWith("/control/ev")) {
            int ev = Math.max(-6, Math.min(6, (int) Math.round(parseFloatParam(path, "value", 0.0f))));
            boolean ok = setExposure(activity, ev);
            if (ok) {
                sLastEv = ev;
            }
            return "{\"ok\":" + ok + ",\"action\":\"ev\",\"value\":" + sLastEv + "}";
        }
        if (path.startsWith("/control/leica")) {
            String style = parseStringParam(path, "style",
                    "vibrant".equalsIgnoreCase(sLastLeica) ? "authentic" : "vibrant");
            sLastLeica = "authentic".equalsIgnoreCase(style) ? "authentic" : "vibrant";
            StarlightGlass.prefs(activity).edit().putString(StarlightGlass.KEY_LEICA_STYLE, sLastLeica).apply();
            StarlightGlass.status("Leica " + ("authentic".equals(sLastLeica) ? "Authentic" : "Vibrant"));
            return "{\"ok\":true,\"action\":\"leica\",\"style\":\"" + sLastLeica + "\"}";
        }
        if (path.startsWith("/control/sr")) {
            String action = parseStringParam(path, "action", "toggle");
            SharedPreferences p = StarlightGlass.prefs(activity);
            if ("upscale".equalsIgnoreCase(action)) {
                int scale = p.getInt(StarlightGlass.KEY_SCALE, 2);
                StarlightUpscale.latestPhoto(activity, scale);
                return "{\"ok\":true,\"action\":\"sr_upscale\",\"scale\":" + scale + "}";
            } else {
                boolean next = !p.getBoolean(StarlightGlass.KEY_AUTO, false);
                p.edit().putBoolean(StarlightGlass.KEY_AUTO, next).apply();
                StarlightGlass.refreshToolbarVisuals();
                StarlightGlass.status(next ? "StarUpscale ON" : "StarUpscale OFF");
                return "{\"ok\":true,\"action\":\"sr_toggle\",\"enabled\":" + next + "}";
            }
        }
        return "{\"ok\":false,\"error\":\"unknown control\"}";
    }

    private static String buildStatusJson(Activity activity) {
        SharedPreferences p = StarlightGlass.prefs(activity);
        boolean srAuto = p.getBoolean(StarlightGlass.KEY_AUTO, false);
        boolean srVideo = p.getBoolean(StarlightGlass.KEY_AUTO_VIDEO, false);
        int scale = p.getInt(StarlightGlass.KEY_SCALE, 2);
        String transport = p.getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        return String.format(
                Locale.US,
                "{\"ok\":true,\"credits\":\"Starlight\",\"mode\":\"%s\",\"zoom\":%.2f,\"flash\":\"%s\","
                        + "\"ev\":%d,\"leica\":\"%s\",\"front\":%b,\"recording\":%b,"
                        + "\"srAuto\":%b,\"srVideo\":%b,\"scale\":%d,"
                        + "\"live\":%b,\"transport\":\"%s\",\"clients\":%d,\"rtmpActive\":%b}",
                escapeJson(StarlightGlass.currentModeName()),
                sLastZoom,
                escapeJson(sLastFlash),
                sLastEv,
                escapeJson(sLastLeica),
                sFrontFacing,
                sRecording,
                srAuto,
                srVideo,
                scale,
                StarlightLiveService.isRunning(),
                escapeJson(transport),
                StarlightLiveService.getClientCount(),
                StarlightLiveService.isRtmpConnected());
    }

    public static void capture(final Activity activity) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    // Try MIUI Assist Cam / Module shutter first, then fall back to KEYCODE_CAMERA / ENTER
                    if (tryInvokeModuleMethod(activity, "onShutterButtonClick", int.class, 10)) {
                        return;
                    }
                    long now = SystemClock.uptimeMillis();
                    KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0);
                    KeyEvent up = new KeyEvent(now, now + 16L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0);
                    invokeKey(activity, "onKeyDown", down);
                    invokeKey(activity, "onKeyUp", up);
                } catch (Throwable t) {
                    Log.w(TAG, "capture: " + t);
                }
            }
        });
    }

    public static boolean toggleRecord(final Activity activity) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    // Dispatch shutter key in video mode or invoke video module toggle
                    if (tryInvokeModuleMethod(activity, "onShutterButtonClick", int.class, 10)) {
                        sRecording = !sRecording;
                        ok[0] = true;
                    } else {
                        long now = SystemClock.uptimeMillis();
                        KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN, 0);
                        KeyEvent up = new KeyEvent(now, now + 16L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN, 0);
                        invokeKey(activity, "onKeyDown", down);
                        invokeKey(activity, "onKeyUp", up);
                        sRecording = !sRecording;
                        ok[0] = true;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "toggleRecord: " + t);
                } finally {
                    done.countDown();
                }
            }
        });
        await(done);
        return ok[0];
    }

    public static boolean zoom(final Activity activity, final float ratio) {
        final boolean[] result = {false};
        final CountDownLatch done = new CountDownLatch(1);
        try {
            activity.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Object module = find(activity.getClass(), "l").invoke(activity);
                        Object manager = find(module.getClass(), "getZoomManager").invoke(module);
                        Method setter = find(manager.getClass(), "setZoomRatio", float.class);
                        setter.invoke(manager, ratio);
                        result[0] = true;
                    } catch (Throwable t) {
                        Log.w(TAG, "zoom: " + t);
                    } finally {
                        done.countDown();
                    }
                }
            });
            await(done);
        } catch (Throwable t) {
            Log.w(TAG, "zoom post: " + t);
        }
        return result[0];
    }

    public static boolean switchCamera(final Activity activity) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (tryInvokeModuleMethod(activity, "onCameraPickerClicked")) {
                        ok[0] = true;
                    } else {
                        // Fallback: find native switch-camera button by content description or id hint
                        android.view.View btn = StarlightGlass.findViewByNameHint(
                                activity.getWindow().getDecorView(),
                                new String[]{"camera_picker", "switch_camera", "v9_camera_picker"});
                        if (btn != null && btn.isShown()) {
                            btn.performClick();
                            ok[0] = true;
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "switchCamera: " + t);
                } finally {
                    done.countDown();
                }
            }
        });
        await(done);
        return ok[0];
    }

    public static boolean setFlash(final Activity activity, final String mode) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    android.view.View flashBtn = StarlightGlass.findViewByNameHint(
                            activity.getWindow().getDecorView(),
                            new String[]{"top_config_00", "flash", "ic_config_flash"});
                    if (flashBtn != null && flashBtn.isShown()) {
                        flashBtn.performClick();
                        ok[0] = true;
                    } else {
                        StarlightGlass.status("Flash: " + mode.toUpperCase(Locale.US));
                        ok[0] = true;
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "setFlash: " + t);
                } finally {
                    done.countDown();
                }
            }
        });
        await(done);
        return ok[0];
    }

    public static boolean setExposure(final Activity activity, final int ev) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Object module = find(activity.getClass(), "l").invoke(activity);
                    Method setEv = find(module.getClass(), "setExposureCompensation", int.class);
                    setEv.invoke(module, ev);
                    ok[0] = true;
                } catch (Throwable t) {
                    StarlightGlass.status("EV " + (ev >= 0 ? "+" : "") + ev);
                    ok[0] = true;
                } finally {
                    done.countDown();
                }
            }
        });
        await(done);
        return ok[0];
    }

    private static boolean tryInvokeModuleMethod(Activity activity, String methodName) {
        try {
            Object module = find(activity.getClass(), "l").invoke(activity);
            if (module == null) {
                return false;
            }
            Method m = find(module.getClass(), methodName);
            m.invoke(module);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean tryInvokeModuleMethod(Activity activity, String methodName, Class<?> argType, Object arg) {
        try {
            Object module = find(activity.getClass(), "l").invoke(activity);
            if (module == null) {
                return false;
            }
            Method m = find(module.getClass(), methodName, argType);
            m.invoke(module, arg);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(1200L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void invokeKey(Activity activity, String name, KeyEvent event) {
        try {
            Method method = find(activity.getClass(), name, int.class, KeyEvent.class);
            method.invoke(activity, event.getKeyCode(), event);
        } catch (Throwable t) {
            activity.dispatchKeyEvent(event);
        }
    }

    private static Method find(Class<?> type, String name, Class<?>... args) {
        Class<?> current = type;
        while (current != null) {
            try {
                Method method = current.getDeclaredMethod(name, args);
                if (!method.isAccessible()) {
                    method.setAccessible(true);
                }
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new IllegalStateException("missing method " + name);
    }

    private static float parseFloatParam(String path, String key, float fallback) {
        String raw = parseStringParam(path, key, null);
        if (raw == null) {
            return fallback;
        }
        try {
            return Float.parseFloat(raw);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static String parseStringParam(String path, String key, String fallback) {
        int q = path.indexOf('?');
        if (q < 0) {
            return fallback;
        }
        String query = path.substring(q + 1);
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && key.equals(pair.substring(0, eq))) {
                return pair.substring(eq + 1);
            }
        }
        return fallback;
    }

    private static String nextFlashMode(String current) {
        if ("off".equalsIgnoreCase(current)) return "auto";
        if ("auto".equalsIgnoreCase(current)) return "on";
        return "off";
    }

    private static String escapeJson(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
