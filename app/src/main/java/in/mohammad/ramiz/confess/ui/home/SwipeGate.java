package in.mohammad.ramiz.confess.ui.home;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.viewpager2.widget.ViewPager2;

/**
 * Wraps Home's pager. A swipe that starts on something that scrolls sideways itself (the stories
 * tray, a burst slider, the "continue reading" shelf …) belongs to that view: the pager sits that
 * gesture out. Anywhere else, swiping left / right moves between Feed · Books · Me.
 *
 * Decided once per touch (on the finger going down), so no list ever has to know about the pager.
 */
public class SwipeGate extends FrameLayout {

    @Nullable private ViewPager2 pager;
    private boolean swipeOn = true;
    private final int[] loc = new int[2];

    public SwipeGate(@NonNull Context context) {
        super(context);
    }

    public SwipeGate(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void attach(@NonNull ViewPager2 pager) {
        this.pager = pager;
    }

    /** Swiping between tabs at all (off = tabs change only from the bar). */
    public void setSwipeEnabled(boolean on) {
        swipeOn = on;
        if (pager != null) pager.setUserInputEnabled(on);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        ViewPager2 p = pager;
        int action = ev.getActionMasked();
        if (p != null && action == MotionEvent.ACTION_DOWN) {
            p.setUserInputEnabled(swipeOn && sideScroller(this, ev.getRawX(), ev.getRawY()) == null);
        }
        boolean handled = super.dispatchTouchEvent(ev);
        if (p != null && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
            p.setUserInputEnabled(swipeOn);
        }
        return handled;
    }

    /** The front-most view under (x, y) that can scroll horizontally, ignoring the pager itself. */
    @Nullable
    private View sideScroller(@NonNull View v, float x, float y) {
        if (v.getVisibility() != VISIBLE || !contains(v, x, y)) return null;
        boolean pagerPart = v == pager || (pager != null && v.getParent() == pager);
        if (v != this && !pagerPart && (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View hit = sideScroller(g.getChildAt(i), x, y);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private boolean contains(@NonNull View v, float x, float y) {
        v.getLocationOnScreen(loc);
        return x >= loc[0] && x < loc[0] + v.getWidth() && y >= loc[1] && y < loc[1] + v.getHeight();
    }
}
