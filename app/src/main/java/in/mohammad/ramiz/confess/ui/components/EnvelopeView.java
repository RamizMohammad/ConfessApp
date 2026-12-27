package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/** A small letter in the letter box: closed with the seal, on its way without one, open, or only a slip of paper. */
public final class EnvelopeView extends View {

    public static final int SEALED = 0, CLOSED = 1, OPEN = 2, SLIP = 3;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path flap = new Path(), front = new Path();
    private final float dp;
    private int state = CLOSED;

    public EnvelopeView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(1.4f * dp);
        WaxSeal.prepare(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void show(int state) {
        this.state = state;
        paths(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        paths(w, h);
    }

    /** Where the envelope itself begins: the open flap needs room above it. */
    private float top(float h) {
        return state == OPEN ? h * .3f : h * .1f;
    }

    private void paths(float w, float h) {
        float t = top(h), mid = t + (h - t) * .56f;
        flap.reset();
        flap.moveTo(dp, t + dp);
        flap.lineTo(w / 2f, state == OPEN ? 0f : mid);
        flap.lineTo(w - dp, t + dp);
        flap.close();
        front.reset();
        front.moveTo(dp, h - dp);
        front.lineTo(w / 2f, mid - 2 * dp);
        front.lineTo(w - dp, h - dp);
        front.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), t = top(h), r = 4 * dp;
        int paper = PaperTone.paper(getContext());
        if (state == SLIP) {
            c.save();
            c.rotate(-4f, w / 2f, h / 2f);
            fill.setColor(paper);
            c.drawRoundRect(w * .2f, h * .06f, w * .8f, h * .94f, r, r, fill);
            lines(c, w * .3f, h * .3f, w * .7f, h * .17f, 3, paper);
            c.restore();
            return;
        }
        if (state == OPEN) {
            fill.setColor(shade(paper, .3f));
            c.drawPath(flap, fill);
            fill.setColor(shade(paper, .22f));
            c.drawRoundRect(0, t, w, h, r, r, fill);           // its inside
            fill.setColor(ColorUtils.blendARGB(paper, Color.WHITE, .35f));
            c.drawRoundRect(w * .14f, h * .1f, w * .86f, h * .8f, 2 * dp, 2 * dp, fill);
            lines(c, w * .25f, h * .26f, w * .75f, h * .14f, 2, paper);
        }
        fill.setColor(shade(paper, state == OPEN ? .1f : 0f));
        if (state == OPEN) {                                   // the front pocket: open in a V, the letter stands in it
            c.save();
            c.clipRect(0, t + (h - t) * .28f, w, h);
            c.drawRoundRect(0, t, w, h, r, r, fill);
            c.restore();
        } else {
            c.drawRoundRect(0, t, w, h, r, r, fill);
        }
        fill.setColor(shade(paper, state == OPEN ? .04f : .06f));
        c.drawPath(front, fill);
        if (state == OPEN) return;
        fill.setColor(shade(paper, .13f));
        c.drawPath(flap, fill);
        if (state == SEALED) WaxSeal.draw(c, w / 2f, t + (h - t) * .52f, h * .2f, 1f, WaxSeal.WAX);
    }

    private void lines(@NonNull Canvas c, float x, float y, float end, float step, int n, int paper) {
        line.setColor(shade(paper, .32f));
        for (int i = 0; i < n; i++) c.drawLine(x, y + i * step, i == n - 1 ? x + (end - x) * .6f : end, y + i * step, line);
    }

    private static int shade(int paper, float by) {
        return ColorUtils.blendARGB(paper, Color.BLACK, by);
    }
}
