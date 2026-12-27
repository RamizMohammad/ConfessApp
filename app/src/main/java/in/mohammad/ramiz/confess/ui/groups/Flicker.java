package in.mohammad.ramiz.confess.ui.groups;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ui.util.Motion;

/** Turns a view's fires: only while they can be seen in a window that has the focus, and for a minute without a touch. */
final class Flicker {

    private static final long ROUND_MS = 2600, REST_AFTER_MS = 60_000;

    private final View v;
    private final Runnable rest = this::stop;
    @Nullable private ValueAnimator a;
    private float turn;

    Flicker(@NonNull View v) {
        this.v = v;
    }

    float turn() { return turn; }

    void wake() {
        v.removeCallbacks(rest);
        if (!Motion.enabled() || !v.isAttachedToWindow() || !v.hasWindowFocus() || !v.isShown()) return;
        v.postDelayed(rest, REST_AFTER_MS);
        if (a != null) return;
        a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ROUND_MS);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.setInterpolator(new LinearInterpolator());
        float from = turn;
        a.addUpdateListener(x -> {
            turn = (from + (float) x.getAnimatedValue()) % 1f;
            v.invalidate();
        });
        a.start();
    }

    void stop() {
        v.removeCallbacks(rest);
        if (a != null) a.cancel();
        a = null;
    }
}
