package in.mohammad.ramiz.confess.ui.stories.editor;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;

/** Any colour: drag along the rainbow (the swatch row covers the usual ones). */
public class HueBar extends View {

    public interface Listener {
        void onColor(@NonNull String hex, boolean done);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float pos = -1f;
    private final Listener listener;

    public HueBar(@NonNull Context c, @NonNull Listener l) {
        super(c);
        listener = l;
        knob.setStyle(Paint.Style.STROKE);
        knob.setColor(Color.WHITE);
        knob.setStrokeWidth(3 * c.getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(28 * getResources().getDisplayMetrics().density));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        int[] colors = new int[13];
        for (int i = 0; i < colors.length; i++) colors[i] = StoryPalette.fromHue(i * 30f);
        paint.setShader(new LinearGradient(h / 2f, 0, w - h / 2f, 0, colors, null, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float h = getHeight(), bar = h * 0.5f;
        r.set(h / 2f, (h - bar) / 2f, getWidth() - h / 2f, (h + bar) / 2f);
        c.drawRoundRect(r, bar / 2, bar / 2, paint);
        if (pos >= 0f) c.drawCircle(r.left + pos * r.width(), h / 2f, h * 0.42f, knob);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float h = getHeight();
        pos = Math.max(0f, Math.min(1f, (e.getX() - h / 2f) / Math.max(1f, getWidth() - h)));
        getParent().requestDisallowInterceptTouchEvent(true);
        invalidate();
        boolean done = e.getActionMasked() == MotionEvent.ACTION_UP;
        listener.onColor(StoryPalette.hex(StoryPalette.fromHue(pos * 360f)), done);
        return true;
    }
}
