package com.miui.performance;

/**
 * MIUI Framework Shim for com.miui.performance.ComputilityLevelUtils on ColorOS 17 (sweet / sweetin).
 *
 * Eliminates ComputilityLevel ClassNotFoundException so Leica v6.4 keeps full shooting modes enabled.
 *
 * Credits: Starlight.
 */
public final class ComputilityLevelUtils {
    public static final int COMPUTILITY_LEVEL_LOW = 0;
    public static final int COMPUTILITY_LEVEL_MID = 1;
    public static final int COMPUTILITY_LEVEL_HIGH = 2;

    private ComputilityLevelUtils() {
    }

    public static int getComputilityLevel() {
        return COMPUTILITY_LEVEL_HIGH;
    }

    public static int getComputilityLevel(int version) {
        return COMPUTILITY_LEVEL_HIGH;
    }

    public static boolean isSupportComputility() {
        return true;
    }
}
