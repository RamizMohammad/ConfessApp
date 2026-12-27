package in.mohammad.ramiz.confess.ui.dm;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import in.mohammad.ramiz.confess.ui.util.Motion;

/** The few sparks that go up from words that have burned away. Draws nothing the rest of the time. */
public final class EmberView extends View {

    private static final int EACH = 6;

    /** Where a spark starts, how far it drifts, when it starts (0 to 1) and its size, in dp. */
    private static final class Ember {
        float x, y, drift, rise, from, size;
    }

    private final List<Ember> embers = new ArrayList<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random random = new Random();
    private final float dp;
    @Nullable private ValueAnimator run;
    private float at;

    public EmberView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** From along the lower edge of something {@code width} px wide (this view's own pixels). */
    public void from(float left, float bottom, float width) {
        if (!Motion.enabled()) return;
        for (int i = 0; i < EACH; i++) {
            Ember e = new Ember();
            e.x = left + width * (.12f + .76f * i / (EACH - 1f));
            e.y = bottom - 14 * dp;
            e.drift = (random.nextFloat() * 26 - 10) * dp;
            e.rise = (58 + 24 * random.nextFloat()) * dp;
            e.from = random.nextFloat() * .2f;
            e.size = 1.2f + .7f * random.nextFloat();
            embers.add(e);
        }
        if (run != null) return;
        run = ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(1050);
        run.setInterpolator(new DecelerateInterpolator(1.2f));
        run.addUpdateListener(x -> {
            at = (float) x.getAnimatedValue();
            invalidate();
        });
        run.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                run = null;
                embers.clear();
                invalidate();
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
        for (Ember e : embers) {
            float p = (at - e.from) / (1f - e.from);
            if (p <= 0f || p >= 1f) continue;
            float show = p < .2f ? p / .2f : 1f - (p - .2f) / .8f;
            fill.setColor(0xFFFFC46B);
            fill.setAlpha(Math.round(255 * show));
            c.drawCircle(e.x + e.drift * p, e.y - e.rise * p, e.size * dp * (1f - .55f * p), fill);
        }
    }
}
