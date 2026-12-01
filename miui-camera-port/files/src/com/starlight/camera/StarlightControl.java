package com.starlight.camera;

import android.app.Activity;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class StarlightControl {
    private static final String TAG = "StarlightControl";

    private StarlightControl() {
    }

    public static String handle(String path) {
        final Activity activity = StarlightGlass.currentActivity();
        if (activity == null) {
            return "{\"ok\":false,\"error\":\"camera activity is not open\"}";
        }
        if (path.startsWith("/control/capture")) {
            capture(activity);
            return "{\"ok\":true,\"action\":\"capture\"}";
        }
        if (path.startsWith("/control/zoom")) {
            float value = zoomValue(path);
            if (value <= 0.0f) {
                return "{\"ok\":false,\"error\":\"zoom value missing\"}";
            }
            boolean accepted = zoom(activity, value);
            return accepted
                    ? "{\"ok\":true,\"action\":\"zoom\",\"value\":" + value + "}"
                    : "{\"ok\":false,\"error\":\"zoom is unavailable\"}";
        }
        return "{\"ok\":false,\"error\":\"unknown control\"}";
    }

    public static void capture(final Activity activity) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    long now = SystemClock.uptimeMillis();
                    KeyEvent down = new KeyEvent(now, now, KeyEvent.ACTION_DOWN,
                            KeyEvent.KEYCODE_ENTER, 0);
                    KeyEvent up = new KeyEvent(now, now + 16L, KeyEvent.ACTION_UP,
                            KeyEvent.KEYCODE_ENTER, 0);
                    invokeKey(activity, "onKeyDown", down);
                    invokeKey(activity, "onKeyUp", up);
                } catch (Throwable t) {
                    Log.w(TAG, "capture: " + t);
                }
            }
        });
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
            done.await(1200L, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            Log.w(TAG, "zoom post: " + t);
        }
        return result[0];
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

    private static float zoomValue(String path) {
        int at = path.indexOf("value=");
        if (at < 0) {
            return 0.0f;
        }
        String raw = path.substring(at + 6);
        int end = raw.indexOf('&');
        if (end >= 0) {
            raw = raw.substring(0, end);
        }
        try {
            float value = Float.parseFloat(raw);
            if (value < 1.0f) {
                value = 1.0f;
            }
            if (value > 30.0f) {
                value = 30.0f;
            }
            return value;
        } catch (Throwable t) {
            return 0.0f;
        }
    }
}
