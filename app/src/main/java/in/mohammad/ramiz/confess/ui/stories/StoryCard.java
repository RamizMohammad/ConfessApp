package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The story under the finger. Taps belong to the stickers on it, but a swipe that begins on one (a shared
 * confession fills half the screen) is still a swipe: to the sides for another person, down to close.
 */
public class StoryCard extends FrameLayout {

    /** A swipe was taken over from a sticker; it began at this point of the screen. */
    public interface Grab {
        void onGrab(float rawX, float rawY);
    }

    private final int slop;
    private float x, y;
    @Nullable private Grab grab;

    public StoryCard(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
    }

    public void setOnGrab(@Nullable Grab g) {
        grab = g;
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x = e.getRawX();
                y = e.getRawY();
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = Math.abs(e.getRawX() - x), dy = e.getRawY() - y;
                if (dx <= slop && dy <= slop) return false;
                if (grab != null) grab.onGrab(x, y);
                return true;
            }
            default:
                return false;
        }
    }
}
