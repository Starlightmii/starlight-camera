package com.miui.performance;

import android.content.Context;

/**
 * Lightweight ColorOS 17 / AOSP compatibility shim for MIUI's MiuiBooster DeviceLevelUtils.
 *
 * Prevents ClassNotFoundException / NoSuchMethodException in miuix.device.DeviceUtils,
 * miuix.animation.utils.DeviceUtils, and Xiaomi's MiDeviceLevelBridge on non-MIUI ROMs
 * while reporting high-tier hardware capability for Redmi Note 10 Pro / Pro Max (sweetin).
 *
 * Credits: Starlight.
 */
public class DeviceLevelUtils {
    public static final int DEVICE_LEVEL_UNKNOWN = -1;
    public static final int LOW_DEVICE = 0;
    public static final int MIDDLE_DEVICE = 1;
    public static final int HIGH_DEVICE = 2;

    public static final int LOW = LOW_DEVICE;
    public static final int MIDDLE = MIDDLE_DEVICE;
    public static final int HIGH = HIGH_DEVICE;

    public static final int DEVICE_LEVEL_FOR_RAM = 1;
    public static final int DEVICE_LEVEL_FOR_CPU = 2;
    public static final int DEVICE_LEVEL_FOR_GPU = 3;
    public static final int TOTAL_RAM = DEVICE_LEVEL_FOR_RAM;

    public static final boolean IS_MIUI_LITE_VERSION = false;
    public static final boolean IS_MIUI_MIDDLE_VERSION = false;
    public static final boolean IS_MIUI_GO_VERSION = false;
    public static final boolean IS_HIGH_LEVEL = true;

    public DeviceLevelUtils() {
    }

    public DeviceLevelUtils(Context context) {
    }

    public void initDeviceLevel() {
    }

    public int getDeviceLevel() {
        return HIGH_DEVICE;
    }

    public int getDeviceLevel(int version) {
        return HIGH_DEVICE;
    }

    public int getDeviceLevel(int version, int type) {
        return HIGH_DEVICE;
    }

    public int getDeviceLevelForWhole() {
        return HIGH_DEVICE;
    }

    public boolean isSupportPrune() {
        return false;
    }

    public int getMiuiLiteVersion() {
        return 0;
    }
}
