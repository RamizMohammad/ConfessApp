package in.mohammad.ramiz.confess.core;

import android.content.Context;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;

/**
 * The three vibrations, one meaning each (minSdk 31, so VibratorManager is always available):
 *   tick    choosing: a tab, a switch, a heart, a mood
 *   click   finishing: published, day done, request accepted
 *   reject  stopped or deleted: a wrong password, flagged words, something removed
 */
public final class Haptics {

    private Haptics() { }

    /** Choosing: a light tick. */
    public static void tick(Context context) {
        play(context, VibrationEffect.EFFECT_TICK);
    }

    /** Finishing: a slightly firmer click. */
    public static void click(Context context) {
        play(context, VibrationEffect.EFFECT_CLICK);
    }

    /** Stopped or deleted: a double tick. */
    public static void reject(Context context) {
        play(context, VibrationEffect.EFFECT_DOUBLE_CLICK);
    }

    private static void play(Context context, int effect) {
        if (context == null) return;
        VibratorManager vm = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
        if (vm == null) return;
        Vibrator vibrator = vm.getDefaultVibrator();
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createPredefined(effect));
        }
    }
}
