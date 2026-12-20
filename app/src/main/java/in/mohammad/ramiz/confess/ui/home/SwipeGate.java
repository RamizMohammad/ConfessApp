package in.mohammad.ramiz.confess.ui.home;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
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
 *
 * On the first page (the feed) a swipe to the right has nowhere to go, so it pulls out the side
 * drawer instead — unless it began on something that can still scroll that way itself.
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

    @Nullable private SideDrawer drawer;
    private boolean drawerWatch, drawerDrag;
    private float downX, downY, dragFrom;
    @Nullable private VelocityTracker velocity;

    /** A rightward swipe on the first page pulls this out. */
    public void attachDrawer(@Nullable SideDrawer drawer) {
        this.drawer = drawer;
    }

    /** Pass an event on to the drawer while it follows the finger; true = we took it. */
    private boolean drawerTouch(@NonNull MotionEvent ev) {
        SideDrawer d = drawer;
        ViewPager2 p = pager;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            drawerDrag = false;
            downX = ev.getX();
            downY = ev.getY();
            View under = sideScroller(this, ev.getRawX(), ev.getRawY());
            drawerWatch = d != null && p != null && !d.isOpen() && p.getCurrentItem() == 0
                    && (under == null || !under.canScrollHorizontally(-1));
            if (velocity != null) velocity.recycle();
            velocity = drawerWatch ? VelocityTracker.obtain() : null;
        }
        if (!drawerWatch || d == null) return false;
        if (velocity != null) velocity.addMovement(ev);
        float dx = ev.getX() - downX, dy = ev.getY() - downY;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        if (!drawerDrag) {
            if (action == MotionEvent.ACTION_MOVE) {
                if (dx > slop && dx > Math.abs(dy) * 1.5f) {
                    drawerDrag = true;
                    dragFrom = ev.getX();
                    MotionEvent cancel = MotionEvent.obtain(ev);      // the page lets go of this finger
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    d.beginDrag();
                    d.dragTo(0f);
                    return true;
                }
                if (dx < -slop || Math.abs(dy) > slop) drawerWatch = false;   // a scroll or a page swipe
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) drawerWatch = false;
            return false;
        }
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                d.dragTo(ev.getX() - dragFrom);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float vx = 0f;
                if (velocity != null) {
                    velocity.computeCurrentVelocity(1000);
                    vx = velocity.getXVelocity();
                    velocity.recycle();
                    velocity = null;
                }
                d.release(action == MotionEvent.ACTION_CANCEL ? 0f : vx);
                drawerDrag = false;
                drawerWatch = false;
                break;
            default:
                break;
        }
        return true;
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
        if (drawerTouch(ev)) {
            if (p != null && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                p.setUserInputEnabled(swipeOn);
            }
            return true;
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
