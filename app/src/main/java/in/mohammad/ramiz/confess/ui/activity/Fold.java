package in.mohammad.ramiz.confess.ui.activity;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** A part of a row opens or folds away in its place; the rows below follow. However it ends, it's open or gone. */
final class Fold {

    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);

    private Fold() { }

    static void set(@NonNull View v, boolean open) {
        stop(v);
        v.setAlpha(1f);
        height(v, ViewGroup.LayoutParams.WRAP_CONTENT);
        v.setVisibility(open ? View.VISIBLE : View.GONE);
    }

    static void to(@NonNull View v, boolean open, long ms) {
        View parent = (View) v.getParent();
        if (!Motion.enabled() || parent == null || parent.getWidth() == 0 || (v.getVisibility() == View.VISIBLE) == open && v.getTag(R.id.fold) == null) {
            set(v, open);
            return;
        }
        int from = v.getVisibility() == View.VISIBLE ? v.getHeight() : 0;
        stop(v);
        height(v, ViewGroup.LayoutParams.WRAP_CONTENT);
        v.setVisibility(View.VISIBLE);
        int wide = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
        v.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int to = open ? v.getMeasuredHeight() : 0, whole = Math.max(1, Math.max(from, to));
        height(v, from);
        v.setAlpha(from / (float) whole);
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(ms);
        a.setInterpolator(MOVE);
        a.addUpdateListener(x -> {
            int h = (int) x.getAnimatedValue();
            height(v, h);
            v.setAlpha(h / (float) whole);
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean stopped;

            @Override public void onAnimationCancel(@NonNull Animator x) {
                stopped = true;
            }

            @Override public void onAnimationEnd(@NonNull Animator x) {
                if (!stopped) set(v, open);
            }
        });
        v.setTag(R.id.fold, a);
        a.start();
    }

    private static void stop(@NonNull View v) {
        Object a = v.getTag(R.id.fold);
        v.setTag(R.id.fold, null);
        if (a instanceof ValueAnimator) ((ValueAnimator) a).cancel();
    }

    private static void height(@NonNull View v, int h) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height == h) return;
        lp.height = h;
        v.setLayoutParams(lp);
    }
}
