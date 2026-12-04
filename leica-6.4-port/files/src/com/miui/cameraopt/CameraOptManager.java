package com.miui.cameraopt;

import android.content.Context;

/**
 * MIUI Framework Shim for com.miui.cameraopt.CameraOptManager on ColorOS 17 (sweet / sweetin).
 *
 * Prevents ClassNotFoundException and non-MIUI booster lookup failures from gating camera features.
 *
 * Credits: Starlight.
 */
public final class CameraOptManager {
    private static final CameraOptManager INSTANCE = new CameraOptManager();

    private CameraOptManager() {
    }

    public static CameraOptManager getInstance() {
        return INSTANCE;
    }

    public static void init(Context context) {
    }

    public static void boostCameraByThreshold(long threshold) {
    }

    public static void notifyCameraState(String state) {
    }

    public static void notifyCameraMode(int mode) {
    }

    public static void onCameraOpen(int cameraId) {
    }

    public static void onCameraClose(int cameraId) {
    }

    public Object callMethod(String methodName, Object... args) {
        return null;
    }

    public boolean isSupported() {
        return false;
    }
}
