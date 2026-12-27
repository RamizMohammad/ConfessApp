package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The whole-screen frame of a {@link Pop}: hears a finger pulling the card down. */
public final class PopFrame extends FrameLayout {

    interface Pull {
        boolean allowed();

        /** @param dy how far down, in px */
        void pulled(float dy);

        void letGo(float dy, float velocityY);
    }

    @Nullable private Pull pull;
    @Nullable private View card;
    @Nullable private VelocityTracker speed;
    private final int slop;
    private final Rect hit = new Rect();
    private float downX, downY, from;
    private boolean onCard, pulling;

    public PopFrame(@NonNull Context ctx, @Nullable AttributeSet attrs) {
        super(ctx, attrs);
        slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
    }

    void listen(@NonNull View card, @NonNull Pull pull) {
        this.card = card;
        this.pull = pull;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (pull == null || card == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                pulling = false;
                onCard = inside(card, downX, downY) && pull.allowed();
                break;
            case MotionEvent.ACTION_MOVE:
                float dy = e.getRawY() - downY;
                if (onCard && dy > slop && dy > 1.2f * Math.abs(e.getRawX() - downX)
                        && pull.allowed() && !scrolledUnder(card, downX, downY)) {
                    pulling = true;
                    from = e.getRawY();
                    speed = VelocityTracker.obtain();
                    return true;
                }
                break;
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!pulling || pull == null) return super.onTouchEvent(e);
        if (speed != null) speed.addMovement(e);
        float dy = Math.max(0f, e.getRawY() - from);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                pull.pulled(dy);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float v = 0f;
                if (speed != null) {
                    speed.computeCurrentVelocity(1000);
                    v = speed.getYVelocity();
                    speed.recycle();
                    speed = null;
                }
                pulling = false;
                pull.letGo(e.getActionMasked() == MotionEvent.ACTION_CANCEL ? 0f : dy, v);
                break;
            default:
                break;
        }
        return true;
    }

    private boolean inside(@NonNull View v, float x, float y) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        hit.set(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        return hit.contains((int) x, (int) y);
    }

    /** A list under the finger that isn't at its top: the finger scrolls that first. */
    private boolean scrolledUnder(@NonNull View v, float x, float y) {
        if (v.getVisibility() != VISIBLE || !inside(v, x, y)) return false;
        if (v.canScrollVertically(-1)) return true;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) if (scrolledUnder(g.getChildAt(i), x, y)) return true;
        }
        return false;
    }
}
