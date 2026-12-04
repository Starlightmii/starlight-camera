package com.miui.performance;

/**
 * MIUI Framework Shim for com.miui.performance.DeviceLevelUtils on ColorOS 17 (sweet / sweetin).
 *
 * Prevents ClassNotFoundException inside Xiaomi Leica Camera v6.4's DeviceUtils static initializer
 * and reports high device tier so performance-gated camera modes stay unlocked.
 *
 * Credits: Starlight.
 */
public final class DeviceLevelUtils {
    public static final int DEVICE_LEVEL_LOW = 0;
    public static final int DEVICE_LEVEL_MID = 1;
    public static final int DEVICE_LEVEL_HIGH = 2;
    public static final int DEV_STANDARD_VERSION = 1;
    public static final int CPU = 1;
    public static final int GPU = 2;
    public static final int RAM = 3;
    public static final int TOTAL_RAM = 3;

    private DeviceLevelUtils() {
    }

    public static void initDeviceLevel() {
    }

    public static int getDeviceLevel() {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getDeviceLevel(int type) {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getDeviceLevel(int version, int type) {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getDeviceLevelForWhole() {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getDeviceLevelForCPU() {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getDeviceLevelForGPU() {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getDeviceLevelForRAM() {
        return DEVICE_LEVEL_HIGH;
    }

    public static int getTotalRam() {
        long maxMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L);
        return maxMb > 0 ? 8 : 6;
    }

    public static boolean isMiuiLiteVersion() {
        return false;
    }

    public static boolean isMiuiLiteV2() {
        return false;
    }

    public static boolean isMiuiMiddle() {
        return false;
    }

    public static boolean isSupportPrune() {
        return false;
    }
}
