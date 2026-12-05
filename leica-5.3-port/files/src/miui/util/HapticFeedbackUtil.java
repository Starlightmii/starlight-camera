package miui.util;

import android.content.Context;
import android.net.Uri;
import android.os.VibrationAttributes;

/**
 * Lightweight ColorOS 17 / AOSP compatibility shim for MIUI's miui.util.HapticFeedbackUtil.
 *
 * Implements every method signature referenced by miuix.util.HapticFeedbackCompat,
 * miuix.view.PlatformConstants, and miuix.view.LinearVibrator in Leica Camera v5.3 AOSP
 * so MIUIX haptic calls never throw NoClassDefFoundError on non-MIUI ROMs.
 *
 * Credits: Starlight.
 */
public class HapticFeedbackUtil {
    public HapticFeedbackUtil(Context context) {
    }

    public HapticFeedbackUtil(Context context, boolean onceOnly) {
    }

    public static boolean isSupportLinearMotorVibrate() {
        return false;
    }

    public static boolean isSupportLinearMotorVibrate(int effectId) {
        return false;
    }

    public boolean isSupportExtHapticFeedback(int effectId) {
        return false;
    }

    public boolean performExtHapticFeedback(int effectId) {
        return false;
    }

    public boolean performExtHapticFeedback(int effectId, boolean always) {
        return false;
    }

    public boolean performExtHapticFeedback(int effectId, int effectId2) {
        return false;
    }

    public boolean performExtHapticFeedback(int effectId, int effectId2, boolean always) {
        return false;
    }

    public boolean performExtHapticFeedback(int effectId, double strength, String reason) {
        return false;
    }

    public boolean performExtHapticFeedback(Uri uri) {
        return false;
    }

    public boolean performExtHapticFeedback(Uri uri, boolean always) {
        return false;
    }

    public boolean performExtHapticFeedback(VibrationAttributes attrs, int effectId) {
        return false;
    }

    public boolean performExtHapticFeedback(VibrationAttributes attrs, int effectId, boolean always) {
        return false;
    }

    public boolean performHapticFeedback(int effectId, boolean always) {
        return false;
    }

    public boolean performHapticFeedback(int effectId, boolean always, int effectId2) {
        return false;
    }

    public boolean performHapticFeedback(int effectId, double strength, String reason) {
        return false;
    }

    public void stop() {
    }

    public void release() {
    }
}
