package in.mohammad.ramiz.confess.ui.stories.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Instagram's size slider: a thin wedge on the left edge (wide at the top = big), drag the knob up and
 * down. Reads on light and dark stories (white with a soft shadow).
 */
public class VerticalSlider extends View {

    public interface Listener {
        void onValue(float value);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wedge = new Path();
    private final float d;
    private float min = 0f, max = 1f, value = 0.5f;
    @Nullable private Listener listener;

    public VerticalSlider(@NonNull Context c) {
        this(c, null);
    }

    public VerticalSlider(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        d = c.getResources().getDisplayMetrics().density;
        setLayerType(LAYER_TYPE_SOFTWARE, null);                 // the shadows
        track.setColor(0xB3FFFFFF);
        track.setShadowLayer(3 * d, 0, 1 * d, 0x55000000);
        knob.setColor(0xFFFFFFFF);
        knob.setShadowLayer(4 * d, 0, 1 * d, 0x66000000);
    }

    public void setRange(float min, float max) {
        this.min = min;
        this.max = max;
        invalidate();
    }

    public void setValue(float v) {
        value = Math.max(min, Math.min(max, v));
        invalidate();
    }

    public float getValue() {
        return value;
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    private float pad() {
        return 14 * d;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float cx = w / 2f, top = pad(), bottom = h - pad();
        wedge.reset();
        wedge.moveTo(cx - 6 * d, top);
        wedge.lineTo(cx + 6 * d, top);
        wedge.lineTo(cx + 1.5f * d, bottom);
        wedge.lineTo(cx - 1.5f * d, bottom);
        wedge.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        c.drawPath(wedge, track);
        float f = (value - min) / Math.max(1e-6f, max - min);
        float y = getHeight() - pad() - f * (getHeight() - 2 * pad());
        c.drawCircle(getWidth() / 2f, y, 11 * d, knob);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        float f = 1f - (e.getY() - pad()) / Math.max(1f, getHeight() - 2 * pad());
        f = Math.max(0f, Math.min(1f, f));
        value = min + f * (max - min);
        invalidate();
        if (listener != null) listener.onValue(value);
        return true;
    }
}
