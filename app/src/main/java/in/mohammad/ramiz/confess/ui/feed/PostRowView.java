package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;

/**
 * One confession in a list: no card and nothing behind the words. What parts it from the next one is
 * a solid line from edge to edge ({@link #setLine}) and the face alone in its own column on the left.
 */
public class PostRowView extends FrameLayout {

    private final Paint rule = new Paint();
    private final float hair;
    private boolean line = true;

    public PostRowView(@NonNull Context context) {
        this(context, null);
    }

    public PostRowView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        hair = getResources().getDimensionPixelSize(R.dimen.hairline);
        rule.setColor(ContextCompat.getColor(context, R.color.rule));
    }

    /** The line under it (off inside a slider, which draws one for all its pages). */
    public void setLine(boolean on) {
        if (on == line) return;
        line = on;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (line) canvas.drawRect(0, getHeight() - hair, getWidth(), getHeight(), rule);
    }
}
