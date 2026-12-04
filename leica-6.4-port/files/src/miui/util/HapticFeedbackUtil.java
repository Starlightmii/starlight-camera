package miui.util;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * MIUI Framework Shim for miui.util.HapticFeedbackUtil on ColorOS 17 (sweet / sweetin).
 *
 * Translates MIUI linear-motor haptic calls safely to standard Android VibrationEffect calls
 * without throwing ClassNotFoundException.
 *
 * Credits: Starlight.
 */
public class HapticFeedbackUtil {
    private final Context mContext;

    public HapticFeedbackUtil(Context context) {
        this.mContext = context == null ? null : context.getApplicationContext();
    }

    public HapticFeedbackUtil(Context context, boolean once) {
        this(context);
    }

    public static boolean isSupportLinearMotorVibrate() {
        return true;
    }

    public static boolean isSupportLinearMotorVibrate(int effectId) {
        return true;
    }

    public static boolean isSupportV2HapticFeedback() {
        return true;
    }

    public boolean isSupportMotorEffect(int effectId) {
        return true;
    }

    public boolean performHapticFeedback(int effectId, boolean always) {
        return tick();
    }

    public boolean performHapticFeedback(int effectId, boolean always, int priority) {
        return tick();
    }

    public boolean performHapticFeedback(int effectId, int intensity, boolean always) {
        return tick();
    }

    public boolean performHapticFeedback(int effectId, double intensity, String reason) {
        return tick();
    }

    public boolean performHapticFeedback(String key, boolean always) {
        return tick();
    }

    public boolean performHapticFeedback(String key, boolean always, int priority) {
        return tick();
    }

    public boolean performExtHapticFeedback(int effectId) {
        return tick();
    }

    public boolean performExtHapticFeedback(int effectId, boolean always) {
        return tick();
    }

    public boolean performExtHapticFeedback(int effectId, double intensity, String reason) {
        return tick();
    }

    public void stop() {
    }

    public void release() {
    }

    private boolean tick() {
        if (mContext == null) return false;
        try {
            Vibrator v = (Vibrator) mContext.getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return false;
            if (Build.VERSION.SDK_INT >= 29) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK));
            } else if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(10L, VibrationEffect.DEFAULT_AMPLITUDE));
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
