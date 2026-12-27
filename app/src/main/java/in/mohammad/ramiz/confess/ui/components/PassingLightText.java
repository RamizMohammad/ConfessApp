package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;

import in.mohammad.ramiz.confess.ui.util.Motion;

/** Text that candlelight can pass through while someone is writing ({@link #setPassing}). */
public class PassingLightText extends AppCompatTextView {

    private final Matrix at = new Matrix();
    @Nullable private Shader light;
    @Nullable private ValueAnimator run;
    private boolean passing;
    private float lit;

    public PassingLightText(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
    }

    public void setPassing(boolean on) {
        if (on == passing) return;
        passing = on;
        if (on) {
            lit = Math.max(1f, getPaint().measureText("mmmmmmmm"));
            light = new LinearGradient(0, 0, lit, 0, new int[]{0xFFB47A3C, 0xFFB47A3C, 0xFFFFE3B4, 0xFFB47A3C, 0xFFB47A3C},
                    new float[]{0f, .3f, .5f, .7f, 1f}, Shader.TileMode.CLAMP);
        }
        getPaint().setShader(on ? light : null);
        start();
        invalidate();
    }

    private void start() {
        if (run != null) run.cancel();
        run = null;
        if (!passing || !Motion.enabled() || !isAttachedToWindow() || !hasWindowFocus() || !isShown()) return;
        run = ValueAnimator.ofFloat(-1f, 1.2f);
        run.setDuration(1500);
        run.setRepeatCount(ValueAnimator.INFINITE);
        run.setInterpolator(new LinearInterpolator());
        run.addUpdateListener(x -> {
            if (light == null) return;
            at.setTranslate((float) x.getAnimatedValue() * lit, 0);
            light.setLocalMatrix(at);
            invalidate();
        });
        run.start();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        start();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (run != null) run.cancel();
        run = null;
        super.onDetachedFromWindow();
    }
}
