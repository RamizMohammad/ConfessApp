package in.mohammad.ramiz.confess.ui.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.view.animation.LayoutAnimationController;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.recyclerview.widget.RecyclerView;

import in.mohammad.ramiz.confess.R;

/**
 * Subtle, shared motion. Everything respects the system "remove animations" setting.
 *   enterList   — rows fade up a little, staggered, the first time a list fills
 *   enterStack  — the same for the children of a column (e.g. the Me cards)
 *   rowUp       — one row of a list comes up into its place
 *   rise        — the lines of a dialog or a sheet, right after its card starts to come up
 */
public final class Motion {

    /** Coming in: fast, then a soft landing. */
    public static final Interpolator ARRIVE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    /** A page going back the way it came. */
    public static final Interpolator BACK = new PathInterpolator(0.3f, 0f, 0.15f, 1f);
    /** Going away. */
    public static final Interpolator LEAVE = new PathInterpolator(0.3f, 0f, 1f, 1f);
    /** A small thing answering a touch: a hair past, then back. */
    public static final Interpolator SPRING = new PathInterpolator(0.3f, 1.35f, 0.5f, 1f);

    private Motion() { }

    public static boolean enabled() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    /** Run once, right after a list's first data is in. */
    public static void enterList(@NonNull RecyclerView list) {
        if (!enabled()) return;
        LayoutAnimationController c = AnimationUtils.loadLayoutAnimation(list.getContext(), R.anim.layout_enter);
        list.setLayoutAnimation(c);
        list.setLayoutAnimationListener(new Animation.AnimationListener() {
            @Override public void onAnimationStart(Animation a) { }
            @Override public void onAnimationRepeat(Animation a) { }
            @Override public void onAnimationEnd(Animation a) {
                list.setLayoutAnimation(null);               // only the first fill animates
                list.setLayoutAnimationListener(null);
            }
        });
        list.scheduleLayoutAnimation();
    }

    /**
     * One row of a list comes up into its place. Never {@code row.animate()} for this: a list's own item
     * animator cancels that whenever the list changes, and the row stays pushed down or invisible, also
     * for the next confession it is used for. This one always ends where it should: finished, stopped,
     * or taken off the screen half-way.
     */
    public static void rowUp(@NonNull View row, float from, long after, long ms) {
        row.setTranslationY(from);
        row.setAlpha(0f);
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(row,
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, from, 0f), PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f));
        a.setStartDelay(after);
        a.setDuration(ms);
        a.setInterpolator(ARRIVE);
        View.OnAttachStateChangeListener gone = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View v) { }
            @Override public void onViewDetachedFromWindow(@NonNull View v) {
                a.cancel();
            }
        };
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {      // also after a cancel
                row.removeOnAttachStateChangeListener(gone);
                row.setTranslationY(0f);
                row.setAlpha(1f);
            }
        });
        row.addOnAttachStateChangeListener(gone);
        a.start();
    }

    /** Fade-up the visible children of a column, 40 ms apart. */
    public static void enterStack(@NonNull ViewGroup column) {
        if (!enabled()) return;
        float dy = 12 * column.getResources().getDisplayMetrics().density;
        int n = 0;
        for (int i = 0; i < column.getChildCount(); i++) {
            View v = column.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            v.setAlpha(0f);
            v.setTranslationY(dy);
            v.animate().alpha(1f).translationY(0f)
                    .setStartDelay(40L * n++)
                    .setDuration(280)
                    .setInterpolator(new FastOutSlowInInterpolator())
                    .start();
        }
    }

    /** The visible lines of a dialog or sheet, 40 ms apart. Leaves each one at the alpha it had. */
    public static void rise(@NonNull ViewGroup column) {
        if (!enabled()) return;
        float dy = 16 * column.getResources().getDisplayMetrics().density;
        int n = 0;
        for (int i = 0; i < column.getChildCount() && n < 8; i++) {
            View v = column.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            float alpha = v.getAlpha();
            v.setAlpha(0f);
            v.setTranslationY(dy);
            v.animate().alpha(alpha).translationY(0f).setStartDelay(40L + 40L * n++).setDuration(320)
                    .setInterpolator(ARRIVE).start();
        }
    }

    /** Only moved, not faded: for content whose own code may be changing its alpha. */
    public static void settle(@NonNull ViewGroup column) {
        if (!enabled()) return;
        float dp = column.getResources().getDisplayMetrics().density;
        int n = 0;
        for (int i = 0; i < column.getChildCount() && n < 6; i++) {
            View v = column.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE || v.getTranslationY() != 0f) continue;
            v.setTranslationY((10 + 8 * n++) * dp);
            v.animate().translationY(0f).setDuration(420).setInterpolator(ARRIVE).start();
        }
    }
}
