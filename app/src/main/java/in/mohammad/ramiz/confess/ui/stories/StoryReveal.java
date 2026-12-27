package in.mohammad.ramiz.confess.ui.stories;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A page seen through a circle that opens from a point, and closes into one. A point is centre x, centre y
 * and, if it starts bigger than nothing (a button), its radius. Stories and ui.nav.Unfold use it.
 */
public final class StoryReveal {

    static final Interpolator ARRIVE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final Interpolator GO_BACK = new PathInterpolator(0.3f, 0f, 0.3f, 1f);

    private final View page;
    private float x, y, radius, corner;
    private boolean circle;
    @Nullable private ValueAnimator run;

    public StoryReveal(@NonNull View page) {
        this.page = page;
        page.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                if (circle) {
                    o.setRoundRect(Math.round(x - radius), Math.round(y - radius),
                            Math.round(x + radius), Math.round(y + radius), radius);
                } else {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner);
                }
            }
        });
    }

    public void open(@NonNull float[] from, long ms, @NonNull Runnable done) {
        open(from, ms, ARRIVE, done);
    }

    public void open(@NonNull float[] from, long ms, @NonNull Interpolator curve, @NonNull Runnable done) {
        go(from, start(from), reach(from), ms, curve, () -> {
            circle = false;
            page.setClipToOutline(false);
            done.run();
        });
    }

    /** From wherever it is now (all open, half open, being dragged). */
    public void close(@NonNull float[] to, long ms, @NonNull Runnable done) {
        float full = reach(to);
        go(to, circle ? Math.min(radius, full) : full, start(to), ms, GO_BACK, () -> {
            page.setVisibility(View.INVISIBLE);
            done.run();
        });
        page.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(ms).setInterpolator(GO_BACK).start();
    }

    /** Rounded corners while it's being pulled down; 0 = none. */
    void round(float px) {
        if (circle) return;
        corner = px;
        page.setClipToOutline(px > 0);
        page.invalidateOutline();
    }

    private void go(@NonNull float[] at, float from, float to, long ms, @NonNull Interpolator curve, @NonNull Runnable done) {
        if (run != null) run.cancel();
        x = at[0];
        y = at[1];
        circle = true;
        set(from);
        page.setClipToOutline(true);
        run = ValueAnimator.ofFloat(from, to);
        run.setDuration(ms);
        run.setInterpolator(curve);
        run.addUpdateListener(a -> set((float) a.getAnimatedValue()));
        run.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator a) {
                if (!cancelled) done.run();
            }
        });
        run.start();
    }

    private void set(float r) {
        radius = Math.max(1f, r);
        page.invalidateOutline();
    }

    private static float start(@NonNull float[] at) {
        return at.length > 2 ? at[2] : 1f;
    }

    /** As far as the furthest corner. */
    private float reach(@NonNull float[] at) {
        float dx = Math.max(at[0], page.getWidth() - at[0]), dy = Math.max(at[1], page.getHeight() - at[1]);
        return (float) Math.hypot(dx, dy);
    }

    void stop() {
        if (run != null) run.cancel();
    }
}
