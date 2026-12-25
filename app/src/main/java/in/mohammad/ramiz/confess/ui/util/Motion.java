package in.mohammad.ramiz.confess.ui.util;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.Interpolator;
import android.view.animation.LayoutAnimationController;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import in.mohammad.ramiz.confess.R;

/**
 * The one set of movements the app uses. Everything respects the phone's "remove animations" setting.
 *
 *   speeds   TOUCH 120   a press, a tick, a switch
 *            SMALL 200   leaving, a colour, a chip, a menu
 *            PAGE 320    a screen, a sheet, a tab, a row folding
 *            MOMENT 600  the big moments only, one at a time
 *   curves   arrive()    coming in, moving into place
 *            leave()     going away
 *            spring()    a small overshoot, only for what is under the finger
 *
 * The same values for XML: values/motion.xml and interpolator/{arrive, leave, spring}.xml.
 * Loops (a pulse, a progress sweep) and the story timer keep their own time.
 * Vibration goes with it: {@link in.mohammad.ramiz.confess.core.Haptics}.
 */
public final class Motion {

    public static final long TOUCH = 120, SMALL = 200, PAGE = 320, MOMENT = 600;
    /** Between two rows or cards that come in one after another. */
    public static final long STEP = 40;

    private static final Interpolator ARRIVE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final Interpolator LEAVE = new PathInterpolator(0.3f, 0f, 1f, 1f);
    private static final Interpolator SPRING = new PathInterpolator(0.3f, 1.4f, 0.5f, 1f);

    private Motion() { }

    public static boolean enabled() {
        return ValueAnimator.areAnimatorsEnabled();
    }

    @NonNull
    public static Interpolator arrive() {
        return ARRIVE;
    }

    @NonNull
    public static Interpolator leave() {
        return LEAVE;
    }

    @NonNull
    public static Interpolator spring() {
        return SPRING;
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

    /** Rows that go fade out, then the ones below close the gap; a changed row is redrawn in place. */
    public static void foldRows(@NonNull RecyclerView list) {
        androidx.recyclerview.widget.DefaultItemAnimator a = new androidx.recyclerview.widget.DefaultItemAnimator();
        a.setRemoveDuration(SMALL);
        a.setMoveDuration(PAGE);
        a.setAddDuration(PAGE);
        a.setSupportsChangeAnimations(false);
        list.setItemAnimator(a);
    }

    /** Fade-up the visible children of a column, one after another. */
    public static void enterStack(@NonNull ViewGroup column) {
        if (!enabled()) return;
        int n = 0;
        for (int i = 0; i < column.getChildCount(); i++) {
            View v = column.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE) rise(v, STEP * n++);
        }
    }

    /** Comes up 12 dp into place while it fades in. */
    public static void rise(@NonNull View v, long delay) {
        v.animate().cancel();
        if (!enabled()) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(12 * v.getResources().getDisplayMetrics().density);
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(delay).setDuration(PAGE).setInterpolator(ARRIVE).start();
    }

    /** What was just chosen pops once (a heart, a tick, a picked avatar). */
    public static void pop(@NonNull View v) {
        v.animate().cancel();
        v.setScaleX(1f);
        v.setScaleY(1f);
        if (!enabled()) return;
        v.setScaleX(0.72f);
        v.setScaleY(0.72f);
        v.animate().scaleX(1f).scaleY(1f)
                .setStartDelay(0).setDuration(PAGE).setInterpolator(SPRING).start();
    }

    /** Fade in or out; out ends as {@code gone} (GONE or INVISIBLE). A tap meanwhile still goes through. */
    public static void fade(@NonNull View v, boolean show, int gone) {
        v.animate().cancel();
        if (!enabled()) {
            v.setAlpha(1f);
            v.setVisibility(show ? View.VISIBLE : gone);
            return;
        }
        if (show) {
            if (v.getVisibility() != View.VISIBLE) v.setAlpha(0f);
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setStartDelay(0).setDuration(SMALL).setInterpolator(ARRIVE).start();
        } else {
            v.animate().alpha(0f).setStartDelay(0).setDuration(SMALL).setInterpolator(LEAVE)
                    .withEndAction(() -> {
                        v.setVisibility(gone);
                        v.setAlpha(1f);
                    }).start();
        }
    }
}
