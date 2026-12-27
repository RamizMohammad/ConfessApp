package in.mohammad.ramiz.confess.ui.components;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The light comes on: warm light grows out of the seal until it fills the screen, and Home is behind
 * it. One circle and one gradient, only scaled.
 */
public class LightView extends View {

    private static final PathInterpolator GROW = new PathInterpolator(.45f, 0f, .3f, 1f);

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable private ValueAnimator run;
    private float x, y, reach, p;

    public LightView(@NonNull Context c) {
        this(c, null);
    }

    public LightView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(true);                                  // nothing under it can be tapped on the way in
        fill.setShader(new RadialGradient(0, 0, 1f, new int[]{0xFFF7CB8C, 0xFFE9A257, 0xFFC9793C, 0x00C9793C},
                new float[]{0f, .47f, .72f, 1f}, Shader.TileMode.CLAMP));
    }

    /** Out of {@code cx, cy} (this view's pixels); {@code filled} when nothing but light is left. */
    public void from(float cx, float cy, long ms, @NonNull Runnable filled) {
        if (run != null) return;
        x = cx;
        y = cy;
        setVisibility(VISIBLE);
        if (!ValueAnimator.areAnimatorsEnabled()) {
            filled.run();
            return;
        }
        View all = getRootView();
        float w = Math.max(getWidth(), all.getWidth()), h = Math.max(getHeight(), all.getHeight());
        reach = (float) Math.hypot(Math.max(cx, w - cx), Math.max(cy, h - cy)) / .66f;
        run = ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(ms);
        run.setInterpolator(GROW);
        run.addUpdateListener(a -> {
            p = (float) a.getAnimatedValue();
            invalidate();
        });
        run.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(@NonNull Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(@NonNull Animator a) {
                if (!cancelled) filled.run();
            }
        });
        run.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (run != null) run.cancel();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (p <= 0f) return;
        float r = reach * (.02f + .98f * p);
        c.save();
        c.translate(x, y);
        c.scale(r, r, 0, 0);
        fill.setAlpha(Math.round(255 * Math.min(1f, p * 5f)));
        c.drawCircle(0, 0, 1f, fill);
        c.restore();
    }
}
