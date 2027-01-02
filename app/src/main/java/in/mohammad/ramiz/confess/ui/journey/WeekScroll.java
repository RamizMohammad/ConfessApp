package in.mohammad.ramiz.confess.ui.journey;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

/**
 * The Journey's page over the valley. It fades away under the names of the weeks, and a finger moving sideways over it
 * goes to the next week or the one before.
 */
public final class WeekScroll extends NestedScrollView {

    /** +1 = the next week, -1 = the one before. */
    interface OnWeek {
        void go(int by);
    }

    private static final float FAR = 50;

    private final float dp;
    @Nullable private OnWeek onWeek;
    private float downX, downY;
    /** This touch has turned the week already: nothing else comes of it. */
    private boolean turned, upright;

    public WeekScroll(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(Math.round(22 * dp));
        setVerticalScrollBarEnabled(false);
    }

    void setOnWeek(@NonNull OnWeek l) {
        onWeek = l;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                turned = upright = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (turned) return true;
                float x = e.getX() - downX, y = Math.abs(e.getY() - downY);
                if (y > 16 * dp && y > Math.abs(x)) upright = true;       // it's being scrolled
                if (upright || onWeek == null || Math.abs(x) < FAR * dp || Math.abs(x) < 2 * y) break;
                turned = true;
                MotionEvent off = MotionEvent.obtain(e);
                off.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(off);                        // no row is tapped by it
                off.recycle();
                boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
                onWeek.go(x < 0 != rtl ? 1 : -1);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (turned) return true;
                break;
            default:
                if (turned) return true;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    protected float getBottomFadingEdgeStrength() {
        return 0f;
    }
}
