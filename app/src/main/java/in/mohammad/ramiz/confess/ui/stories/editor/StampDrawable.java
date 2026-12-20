package in.mohammad.ramiz.confess.ui.stories.editor;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * A postage stamp: a paper rectangle with perforated (scalloped) edges and a thin dashed frame inside —
 * the look of every item in the Stamps panel (Confess is letters; stickers are stamps).
 */
public class StampDrawable extends Drawable {

    private final Paint paper = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint frame = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final RectF inner = new RectF();
    private final float density;

    public StampDrawable(@ColorInt int color, float density) {
        this.density = density;
        paper.setColor(color);
        paper.setShadowLayer(2.5f * density, 0, 1.2f * density, 0x40000000);
        frame.setStyle(Paint.Style.STROKE);
        frame.setStrokeWidth(1.1f * density);
        frame.setColor(ColorUtils.setAlphaComponent(ColorUtils.calculateLuminance(color) > 0.5 ? 0xFF1B1A20 : 0xFFEDE6DA, 46));
        frame.setPathEffect(new DashPathEffect(new float[]{3.5f * density, 3f * density}, 0));
    }

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        float inset = 3f * density;                              // room for the shadow
        RectF r = new RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        float hole = 3.2f * density;                             // perforation radius
        Path body = new Path();
        body.addRect(r, Path.Direction.CW);
        Path holes = new Path();
        perforate(holes, r.left, r.top, r.right, r.top, hole);
        perforate(holes, r.left, r.bottom, r.right, r.bottom, hole);
        perforate(holes, r.left, r.top, r.left, r.bottom, hole);
        perforate(holes, r.right, r.top, r.right, r.bottom, hole);
        shape.reset();
        shape.op(body, holes, Path.Op.DIFFERENCE);
        float f = 8f * density;
        inner.set(r.left + f, r.top + f, r.right - f, r.bottom - f);
    }

    /** Evenly spaced half-circle bites along one edge (corners included). */
    private void perforate(@NonNull Path p, float x0, float y0, float x1, float y1, float r) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        int n = Math.max(2, Math.round(len / (r * 3.1f)));
        for (int i = 0; i <= n; i++) {
            float t = (float) i / n;
            p.addCircle(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, r, Path.Direction.CW);
        }
    }

    @Override
    public void draw(@NonNull Canvas c) {
        c.drawPath(shape, paper);
        c.drawRoundRect(inner, 4 * density, 4 * density, frame);
    }

    @Override public void setAlpha(int alpha) { paper.setAlpha(alpha); }
    @Override public void setColorFilter(@Nullable ColorFilter cf) { paper.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
