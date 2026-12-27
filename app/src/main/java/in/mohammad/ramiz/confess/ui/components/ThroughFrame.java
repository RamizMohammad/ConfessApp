package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** Drawn over a page, but fingers go through it to whatever is under: scrolling can begin anywhere. */
public class ThroughFrame extends FrameLayout {

    public ThroughFrame(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        return false;
    }
}
