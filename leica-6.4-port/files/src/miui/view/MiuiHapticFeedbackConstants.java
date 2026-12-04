package miui.view;

/**
 * Compatibility shim for Xiaomi/HyperOS {@code miui.view.MiuiHapticFeedbackConstants}.
 *
 * <p>On non-MIUI ROMs (e.g. ColorOS / OxygenOS), {@code miuix.view.HapticCompat} reflects on
 * {@code miui.view.MiuiHapticFeedbackConstants} and {@code miui.util.HapticFeedbackUtil} during
 * camera UI initialization, logging {@link ClassNotFoundException} when the MIUI framework JAR is
 * absent. Bundling these standard Xiaomi constant values inside the Leica v6.4 DEX eliminates the
 * missing-class failures cleanly with zero native dependencies.
 */
public class MiuiHapticFeedbackConstants {

    public static final int FLAG_MIUI_HAPTIC_VERSION = 2;

    public static final int FLAG_MIUI_HAPTIC = 0x10000000;
    public static final int FLAG_MIUI_HAPTIC_VIRTUAL_RELEASE = 0x10000000;
    public static final int FLAG_MIUI_HAPTIC_TAP_NORMAL = 0x10000001;
    public static final int FLAG_MIUI_HAPTIC_TAP_LIGHT = 0x10000002;
    public static final int FLAG_MIUI_HAPTIC_FLICK = 0x10000003;
    public static final int FLAG_MIUI_HAPTIC_SWITCH = 0x10000004;
    public static final int FLAG_MIUI_HAPTIC_MESH_HEAVY = 0x10000005;
    public static final int FLAG_MIUI_HAPTIC_MESH_NORMAL = 0x10000006;
    public static final int FLAG_MIUI_HAPTIC_MESH_LIGHT = 0x10000007;
    public static final int FLAG_MIUI_HAPTIC_LONG_PRESS = 0x10000008;
    public static final int FLAG_MIUI_HAPTIC_POPUP_NORMAL = 0x10000009;
    public static final int FLAG_MIUI_HAPTIC_POPUP_LIGHT = 0x1000000A;
    public static final int FLAG_MIUI_HAPTIC_PICK_UP = 0x1000000B;
    public static final int FLAG_MIUI_HAPTIC_SCROLL_EDGE = 0x1000000C;
    public static final int FLAG_MIUI_HAPTIC_TRIGGER_DRAWER = 0x1000000D;
    public static final int FLAG_MIUI_HAPTIC_FLICK_LIGHT = 0x1000000E;
    public static final int FLAG_MIUI_HAPTIC_HOLD = 0x1000000F;

    public static final int FLAG_MIUI_HAPTIC_BOUNDARY_SPATIAL = 0x10000010;
    public static final int FLAG_MIUI_HAPTIC_BOUNDARY_TIME = 0x10000011;
    public static final int FLAG_MIUI_HAPTIC_BUTTON_LARGE = 0x10000012;
    public static final int FLAG_MIUI_HAPTIC_BUTTON_MIDDLE = 0x10000013;
    public static final int FLAG_MIUI_HAPTIC_BUTTON_SMALL = 0x10000014;
    public static final int FLAG_MIUI_HAPTIC_GEAR_LIGHT = 0x10000015;
    public static final int FLAG_MIUI_HAPTIC_GEAR_HEAVY = 0x10000016;
    public static final int FLAG_MIUI_HAPTIC_KEYBOARD = 0x10000017;
    public static final int FLAG_MIUI_HAPTIC_ALERT = 0x10000018;
    public static final int FLAG_MIUI_HAPTIC_ZAXIS_SWITCH = 0x10000019;
    public static final int FLAG_MIUI_HAPTIC_INFINITE_WAVE = 0x1000001A;
    public static final int FLAG_MIUI_HAPTIC_DRAG_NORMAL = 0x1000001B;
    public static final int FLAG_MIUI_HAPTIC_DRAG_LIGHT = 0x1000001C;

    public static final int FLAG_MIUI_HAPTIC_TAP_NORMAL_ID = 0;
    public static final int FLAG_MIUI_HAPTIC_TAP_LIGHT_ID = 1;
    public static final int FLAG_MIUI_HAPTIC_FLICK_ID = 2;
    public static final int FLAG_MIUI_HAPTIC_SWITCH_ID = 3;
    public static final int FLAG_MIUI_HAPTIC_MESH_HEAVY_ID = 4;
    public static final int FLAG_MIUI_HAPTIC_MESH_NORMAL_ID = 5;
    public static final int FLAG_MIUI_HAPTIC_MESH_LIGHT_ID = 6;
    public static final int FLAG_MIUI_HAPTIC_LONG_PRESS_ID = 7;
    public static final int FLAG_MIUI_HAPTIC_POPUP_NORMAL_ID = 8;
    public static final int FLAG_MIUI_HAPTIC_POPUP_LIGHT_ID = 9;
    public static final int FLAG_MIUI_HAPTIC_PICK_UP_ID = 10;
    public static final int FLAG_MIUI_HAPTIC_SCROLL_EDGE_ID = 11;
    public static final int FLAG_MIUI_HAPTIC_TRIGGER_DRAWER_ID = 12;
    public static final int FLAG_MIUI_HAPTIC_FLICK_LIGHT_ID = 13;
    public static final int FLAG_MIUI_HAPTIC_HOLD_ID = 14;

    public static final String FLAG_MIUI_HAPTIC_VERSION_2 = "2.0";

    private MiuiHapticFeedbackConstants() {
        // Constants holder
    }
}
