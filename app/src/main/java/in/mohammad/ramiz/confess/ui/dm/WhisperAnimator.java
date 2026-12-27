package in.mohammad.ramiz.confess.ui.dm;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.view.View;
import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * How words come into a chat: mine leave the box I wrote them in and settle in their place, theirs open
 * where the flame was. Everything else (rows making room, rows leaving) is the list's usual movement,
 * a little quicker. However it ends, a row is left where the list put it.
 */
public final class WhisperAnimator extends DefaultItemAnimator {

    /** A row that knows how it comes in. */
    public interface Comes {
        int USUAL = 0, FROM_BOX = 1, FROM_FLAME = 2, FLAME = 3;

        int comes();
    }

    private final Map<RecyclerView.ViewHolder, Animator> coming = new HashMap<>();

    public WhisperAnimator() {
        setSupportsChangeAnimations(false);
        setMoveDuration(300);
        setRemoveDuration(120);
        setAddDuration(200);
    }

    @Override
    public boolean animateAdd(RecyclerView.ViewHolder h) {
        int how = h instanceof Comes ? ((Comes) h).comes() : Comes.USUAL;
        if (how == Comes.USUAL || !Motion.enabled()) return super.animateAdd(h);
        endAnimation(h);
        View v = h.itemView;
        float dp = v.getResources().getDisplayMetrics().density;
        boolean box = how == Comes.FROM_BOX;
        float x = box ? -62 * dp : 0f, y = (box ? 74 : 20) * dp, s = box ? .98f : .84f;
        Interpolator curve = box ? Motion.ARRIVE : Motion.SPRING;
        v.setPivotX(box ? v.getWidth() : 16 * dp);
        v.setPivotY(v.getHeight());
        v.setTranslationX(x);
        v.setTranslationY(y);
        v.setScaleX(s);
        v.setScaleY(s);
        v.setAlpha(box ? 1f : 0f);
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(v, PropertyValuesHolder.ofFloat(View.TRANSLATION_X, x, 0f),
                PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, y, 0f), PropertyValuesHolder.ofFloat(View.SCALE_X, s, 1f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, s, 1f), PropertyValuesHolder.ofFloat(View.ALPHA, box ? 1f : 0f, 1f));
        a.setDuration(box ? 420 : 340);
        a.setInterpolator(curve);
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {          // also after a cancel
                v.setTranslationX(0f);
                v.setTranslationY(0f);
                v.setScaleX(1f);
                v.setScaleY(1f);
                v.setAlpha(1f);
                if (coming.remove(h) == null) return;
                dispatchAddFinished(h);
                if (!isRunning()) dispatchAnimationsFinished();
            }
        });
        coming.put(h, a);
        dispatchAddStarting(h);
        a.start();
        return false;
    }

    @Override
    public void endAnimation(@NonNull RecyclerView.ViewHolder h) {
        Animator a = coming.get(h);
        if (a != null) a.end();
        super.endAnimation(h);
    }

    @Override
    public void endAnimations() {
        for (Animator a : new ArrayList<>(coming.values())) a.end();
        super.endAnimations();
    }

    @Override
    public boolean isRunning() {
        return !coming.isEmpty() || super.isRunning();
    }
}
