package com.miui.cameraopt;

import android.content.Context;

/**
 * Lightweight ColorOS 17 / AOSP no-op shim for MIUI CameraOptManager.
 * Prevents ClassNotFoundException / reflection noise when MIUI system camera optimizer
 * JARs are absent on ColorOS 17.
 *
 * Credits: Starlight.
 */
public class CameraOptManager {
    private static volatile CameraOptManager sInstance;

    public CameraOptManager() {
    }

    public CameraOptManager(Context context) {
    }

    public static CameraOptManager getInstance() {
        if (sInstance == null) {
            synchronized (CameraOptManager.class) {
                if (sInstance == null) {
                    sInstance = new CameraOptManager();
                }
            }
        }
        return sInstance;
    }

    public static CameraOptManager getInstance(Context context) {
        return getInstance();
    }

    public void notifyCameraStatus(int status) {
    }

    public void notifyCameraStatus(String packageName, int status) {
    }

    public void boostCamera(int durationMs) {
    }

    public void boostCamera(int scene, int durationMs) {
    }

    public void reclaimMemoryForCamera(int mode) {
    }

    public boolean isSupported() {
        return false;
    }
}
