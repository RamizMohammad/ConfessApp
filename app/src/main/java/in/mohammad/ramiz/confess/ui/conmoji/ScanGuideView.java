package in.mohammad.ramiz.confess.ui.conmoji;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;

/** Selfie overlay: darkens everything outside an oval; a ring around it fills up while the face is held still. */
public class ScanGuideView extends View {

    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint done = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path hole = new Path();
    private final RectF oval = new RectF();
    private final RectF ring = new RectF();
    private float progress, drawn;
    private boolean faceOk;
    private final float dp;

    public ScanGuideView(Context c) { this(c, null); }

    public ScanGuideView(Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        shade.setColor(Color.argb(200, 10, 9, 14));
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(5 * dp);
        track.setStrokeCap(Paint.Cap.ROUND);
        done.set(track);
        done.setColor(ContextCompat.getColor(c, R.color.amber));
    }

    /** 0–1; the ring glides to it. */
    public void setProgress(float value) {
        progress = Math.max(0f, Math.min(1f, value));
        invalidate();
    }

    public void setFaceOk(boolean ok) {
        if (ok == faceOk) return;
        faceOk = ok;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float rx = Math.min(w * 0.37f, h * 0.26f), ry = rx * 1.3f;
        float cx = w / 2f, cy = h * 0.42f;
        oval.set(cx - rx, cy - ry, cx + rx, cy + ry);
        float pad = 10 * dp;
        ring.set(oval.left - pad, oval.top - pad, oval.right + pad, oval.bottom + pad);
        hole.reset();
        hole.setFillType(Path.FillType.EVEN_ODD);
        hole.addRect(0, 0, w, h, Path.Direction.CW);
        hole.addOval(oval, Path.Direction.CW);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        c.drawPath(hole, shade);
        track.setColor(faceOk ? Color.argb(120, 232, 160, 76) : Color.argb(70, 255, 255, 255));
        c.drawOval(ring, track);
        if (Math.abs(progress - drawn) > 0.002f) {
            drawn += (progress - drawn) * 0.22f;
            postInvalidateOnAnimation();
        } else {
            drawn = progress;
        }
        if (drawn > 0.005f) c.drawArc(ring, -90f, 360f * drawn, false, done);
    }
}
