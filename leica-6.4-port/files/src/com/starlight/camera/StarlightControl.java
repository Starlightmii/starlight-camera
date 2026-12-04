package com.starlight.camera;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Remote Camera Control bridge for Xiaomi Leica Camera v6.4 HyperOS (ColorOS 17).
 * Uses dynamic active-Module resolution (zero hardcoded 6.1 ProGuard method names!).
 * Supports both /control/* and /api/* endpoints: capture, record, zoom, flip, flash, EV, Leica, SR & JSON status.
 * Credits: Starlight.
 */
public final class StarlightControl {
    private static final String TAG = "StarlightControl";
    private static volatile WeakReference<Object> sActiveModule;
    private static volatile float sLastZoom = 1.0f;
    private static volatile String sLastFlash = "auto";
    private static volatile int sLastEv = 0;
    private static volatile String sLastLeica = "vibrant";
    private static volatile boolean sRecording = false;
    private static volatile boolean sFrontFacing = false;

    private StarlightControl() {
    }

    static void setActiveModule(Object module) {
        if (module != null) {
            sActiveModule = new WeakReference<>(module);
        }
    }

    public static String handle(String rawPath) {
        final Activity activity = StarlightGlass.currentActivity();
        if (activity == null) {
            return "{\"ok\":false,\"error\":\"camera activity is not open\"}";
        }
        if (rawPath == null) {
            return "{\"ok\":false,\"error\":\"empty path\"}";
        }
        String path = rawPath.startsWith("/api/") ? ("/control/" + rawPath.substring(5)) : rawPath;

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
        return "{\"ok\":false,\"error\":\"unknown control\"}";
    }

    private static String buildStatusJson(Activity activity) {
        SharedPreferences p = StarlightGlass.prefs(activity);
        String transport = p.getString(StarlightGlass.KEY_STREAM_TRANSPORT, "lan");
        String lastCamId = StarlightHalGuard.getLastCameraId();
        boolean isFront = (lastCamId != null && !lastCamId.isEmpty())
                ? "1".equals(lastCamId)
                : sFrontFacing;
        return String.format(
                Locale.US,
                "{\"ok\":true,\"base\":\"Leica6.4\",\"credits\":\"Starlight\",\"mode\":\"%s\",\"zoom\":%.2f,\"flash\":\"%s\","
                        + "\"ev\":%d,\"leica\":\"%s\",\"front\":%b,\"recording\":%b,"
                        + "\"cameraOnlyStream\":true,"
                        + "\"live\":%b,\"transport\":\"%s\",\"clients\":%d,\"rtmpActive\":%b}",
                escapeJson(StarlightGlass.currentModeName()),
                sLastZoom,
                escapeJson(sLastFlash),
                sLastEv,
                escapeJson(sLastLeica),
                isFront,
                sRecording,
                StarlightLiveService.isRunning(),
                escapeJson(transport),
                StarlightLiveService.getClientCount(),
                StarlightLiveService.isOnlineRelayConnected());
    }

    public static void capture(final Activity activity) {
        activity.runOnUiThread(() -> {
            try {
                if (tryInvokeModuleMethod(activity, "onShutterButtonClick", int.class, 10)) {
                    return;
                }
                android.view.View shutterBtn = StarlightGlass.findViewByNameHint(
                        activity.getWindow().getDecorView(),
                        new String[]{"v9_shutter_button_internal", "shutter_button", "camera_shutter"});
                if (shutterBtn != null && shutterBtn.isShown()) {
                    shutterBtn.performClick();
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
        });
    }

    public static boolean toggleRecord(final Activity activity) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(() -> {
            try {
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
        });
        await(done);
        return ok[0];
    }

    public static boolean zoom(final Activity activity, final float ratio) {
        final boolean[] result = {false};
        final CountDownLatch done = new CountDownLatch(1);
        try {
            activity.runOnUiThread(() -> {
                try {
                    Object module = resolveActiveModule(activity);
                    if (module != null) {
                        Method getZoom = findMethodOrNull(module.getClass(), "getZoomManager");
                        if (getZoom != null) {
                            Object manager = getZoom.invoke(module);
                            if (manager != null) {
                                Method setter = findMethodOrNull(manager.getClass(), "setZoomRatio", float.class);
                                if (setter != null) {
                                    setter.invoke(manager, ratio);
                                    result[0] = true;
                                }
                            }
                        }
                    }
                    if (!result[0] && activity.getWindow() != null) {
                        android.view.View zoomToggle = StarlightGlass.findViewByNameHint(
                                activity.getWindow().getDecorView(),
                                new String[]{"zoom_ratio_toggle_button", "zoom_ratio_item"});
                        if (zoomToggle != null && zoomToggle.isShown()) {
                            zoomToggle.performClick();
                            result[0] = true;
                        }
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "zoom: " + t);
                } finally {
                    done.countDown();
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
        activity.runOnUiThread(() -> {
            try {
                if (tryInvokeModuleMethod(activity, "onCameraPickerClicked")) {
                    ok[0] = true;
                } else {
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
        });
        await(done);
        return ok[0];
    }

    public static boolean setFlash(final Activity activity, final String mode) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(() -> {
            try {
                android.view.View flashBtn = StarlightGlass.findViewByNameHint(
                        activity.getWindow().getDecorView(),
                        new String[]{"top_config_00", "flash", "ic_config_flash"});
                if (flashBtn != null && flashBtn.isShown()) {
                    flashBtn.performClick();
                    ok[0] = true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "setFlash: " + t);
            } finally {
                done.countDown();
            }
        });
        await(done);
        return ok[0];
    }

    public static boolean setExposure(final Activity activity, final int ev) {
        final boolean[] ok = {false};
        final CountDownLatch done = new CountDownLatch(1);
        activity.runOnUiThread(() -> {
            try {
                Object module = resolveActiveModule(activity);
                if (module != null) {
                    Method setEv = findMethodOrNull(module.getClass(), "setExposureCompensation", int.class);
                    if (setEv != null) {
                        setEv.invoke(module, ev);
                        ok[0] = true;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "setExposure: " + t);
            } finally {
                done.countDown();
            }
        });
        await(done);
        return ok[0];
    }

    private static Object resolveActiveModule(Activity activity) {
        Object cached = sActiveModule == null ? null : sActiveModule.get();
        if (cached != null) {
            return cached;
        }
        if (activity == null) {
            return null;
        }
        for (String name : new String[]{"getCurrentModule", "getModule", "l", "k", "m"}) {
            try {
                Method m = findMethodOrNull(activity.getClass(), name);
                if (m != null) {
                    Object res = m.invoke(activity);
                    if (res != null && res.getClass().getName().contains("Module")) {
                        sActiveModule = new WeakReference<>(res);
                        return res;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            Class<?> cur = activity.getClass();
            while (cur != null && cur != Object.class) {
                for (Method m : cur.getDeclaredMethods()) {
                    if (m.getParameterTypes().length == 0
                            && m.getReturnType().getName().contains("Module")) {
                        m.setAccessible(true);
                        Object res = m.invoke(activity);
                        if (res != null) {
                            sActiveModule = new WeakReference<>(res);
                            return res;
                        }
                    }
                }
                cur = cur.getSuperclass();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean tryInvokeModuleMethod(Activity activity, String methodName) {
        try {
            Object module = resolveActiveModule(activity);
            if (module == null) return false;
            Method m = findMethod(module.getClass(), methodName);
            m.invoke(module);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean tryInvokeModuleMethod(Activity activity, String methodName, Class<?> argType, Object arg) {
        try {
            Object module = resolveActiveModule(activity);
            if (module == null) return false;
            Method m = findMethod(module.getClass(), methodName, argType);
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
            Method method = findMethod(activity.getClass(), name, int.class, KeyEvent.class);
            method.invoke(activity, event.getKeyCode(), event);
        } catch (Throwable t) {
            activity.dispatchKeyEvent(event);
        }
    }

    private static Method findMethodOrNull(Class<?> type, String name, Class<?>... args) {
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
        return null;
    }

    private static Method findMethod(Class<?> type, String name, Class<?>... args) {
        Method m = findMethodOrNull(type, name, args);
        if (m == null) {
            throw new IllegalStateException("missing method " + name);
        }
        return m;
    }

    private static float parseFloatParam(String path, String key, float fallback) {
        String raw = parseStringParam(path, key, null);
        if (raw == null) return fallback;
        try {
            return Float.parseFloat(raw);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static String parseStringParam(String path, String key, String fallback) {
        int q = path.indexOf('?');
        if (q < 0) return fallback;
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
