package in.mohammad.ramiz.confess.ui.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Keeps the rows of a plate in step with a list: a row that isn't in it any more slides away and the ones below close
 * up, a new one opens its own place. The others stay the views they are.
 */
final class Rows<T> {

    interface Look<T> {
        @NonNull View make(@NonNull ViewGroup in);

        void bind(@NonNull View row, @NonNull T t);
    }

    private static final long MS = 360;
    private static final Interpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);
    /** More than these at once simply change. */
    private static final int MOST_MOVING = 4;

    private final LinearLayout plate;
    private final Function<T, String> name;
    private final Look<T> look;
    private final Map<String, View> rows = new LinkedHashMap<>();

    Rows(@NonNull LinearLayout plate, @NonNull Function<T, String> name, @NonNull Look<T> look) {
        this.plate = plate;
        this.name = name;
        this.look = look;
    }

    @Nullable
    View row(@NonNull T t) {
        return rows.get(name.apply(t));
    }

    void set(@NonNull List<T> list, boolean animate) {
        Map<String, T> want = new LinkedHashMap<>();
        for (T t : list) want.put(name.apply(t), t);
        List<String> gone = new ArrayList<>(), stay = new ArrayList<>(), order = new ArrayList<>();
        for (String k : rows.keySet()) (want.containsKey(k) ? stay : gone).add(k);
        for (String k : want.keySet()) if (rows.containsKey(k)) order.add(k);
        int fresh = want.size() - order.size();
        boolean moves = animate && Motion.enabled() && plate.isShown() && gone.size() <= MOST_MOVING && fresh <= MOST_MOVING && stay.equals(order);
        if (!stay.equals(order)) {                                 // another order: start over with the same views
            for (String k : stay) plate.removeView(rows.get(k));
        }
        for (String k : gone) leave(rows.remove(k), moves);
        Map<String, View> now = new LinkedHashMap<>();
        Set<View> there = new HashSet<>();
        for (int i = 0; i < plate.getChildCount(); i++) there.add(plate.getChildAt(i));
        View before = null;
        for (Map.Entry<String, T> e : want.entrySet()) {
            View v = rows.get(e.getKey());
            boolean isNew = v == null;
            if (isNew) v = look.make(plate);
            look.bind(v, e.getValue());
            if (!there.contains(v)) {
                plate.addView(v, before == null ? 0 : plate.indexOfChild(before) + 1,
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (isNew && moves) come(v);
            }
            now.put(e.getKey(), v);
            before = v;
        }
        rows.clear();
        rows.putAll(now);
    }

    private void leave(@NonNull View v, boolean moves) {
        if (!moves || v.getHeight() == 0) {
            plate.removeView(v);
            return;
        }
        int tall = v.getHeight();
        v.setEnabled(false);
        v.animate().alpha(0f).translationX(40 * v.getResources().getDisplayMetrics().density).setDuration(220).setInterpolator(Motion.LEAVE).start();
        size(v, tall, 0, () -> plate.removeView(v));
    }

    private void come(@NonNull View v) {
        int wide = View.MeasureSpec.makeMeasureSpec(plate.getWidth(), View.MeasureSpec.EXACTLY);
        v.measure(wide, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int tall = v.getMeasuredHeight();
        v.setAlpha(0f);
        v.getLayoutParams().height = 0;
        v.animate().alpha(1f).setStartDelay(120).setDuration(260).start();
        size(v, 0, tall, () -> {
            v.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
            v.requestLayout();
        });
    }

    private static void size(@NonNull View v, int from, int to, @NonNull Runnable then) {
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(MS);
        a.setInterpolator(MOVE);
        a.addUpdateListener(x -> {
            v.getLayoutParams().height = (int) x.getAnimatedValue();
            v.requestLayout();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                then.run();
            }
        });
        a.start();
    }
}
