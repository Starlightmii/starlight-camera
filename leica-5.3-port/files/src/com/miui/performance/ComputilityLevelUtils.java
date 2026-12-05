package com.miui.performance;

import android.content.Context;

/**
 * Lightweight ColorOS 17 / AOSP compatibility shim for MIUI ComputilityLevelUtils.
 * Reports high compute tier so MiuiCamera does not degrade animation or capture pipelines.
 *
 * Credits: Starlight.
 */
public class ComputilityLevelUtils {
    public static final int LEVEL_UNKNOWN = -1;
    public static final int LEVEL_LOW = 1;
    public static final int LEVEL_MIDDLE = 2;
    public static final int LEVEL_HIGH = 3;

    public ComputilityLevelUtils() {
    }

    public ComputilityLevelUtils(Context context) {
    }

    public static int getComputilityLevel() {
        return LEVEL_HIGH;
    }

    public static int getComputilityLevel(Context context) {
        return LEVEL_HIGH;
    }

    public static int getDeviceComputilityLevel() {
        return LEVEL_HIGH;
    }

    public int getLevel() {
        return LEVEL_HIGH;
    }
}
