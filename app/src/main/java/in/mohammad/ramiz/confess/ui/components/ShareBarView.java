package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** A thin round bar that is part full: ember to amber when it's mine, quiet grey otherwise (poll results). */
public class ShareBarView extends View {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float share;
    private boolean mine;
    @Nullable private ValueAnimator anim;

    public ShareBarView(@NonNull Context context) {
        this(context, null);
    }

    public ShareBarView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        track.setColor(ContextCompat.getColor(context, R.color.hairline));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** 0 … 1 full; from empty when {@code animate}, after {@code delay} ms. */
    public void setShare(float to, boolean mine, boolean animate, long delay) {
        if (anim != null) anim.cancel();
        anim = null;
        this.mine = mine;
        float t = Math.max(0f, Math.min(1f, to));
        shade(t);
        if (!animate || !Motion.enabled()) {
            share = t;
            invalidate();
            return;
        }
        share = 0f;
        invalidate();
        anim = ValueAnimator.ofFloat(0f, t);
        anim.setStartDelay(delay);
        anim.setDuration(Motion.MOMENT);
        anim.setInterpolator(Motion.arrive());
        anim.addUpdateListener(a -> {
            share = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    /** The gradient runs over the full part, so its light end is always at the tip. */
    private void shade(float t) {
        float w = Math.max(1f, getWidth() * Math.max(t, .02f));
        fill.setShader(new LinearGradient(0, 0, w, 0,
                ContextCompat.getColor(getContext(), mine ? R.color.ember : R.color.bar_low),
                ContextCompat.getColor(getContext(), mine ? R.color.amber_light : R.color.bar_high), Shader.TileMode.CLAMP));
        aim = t;
    }

    private float aim;

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        shade(aim);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        float w = getWidth(), h = getHeight(), c = h / 2f;
        r.set(0, 0, w, h);
        canvas.drawRoundRect(r, c, c, track);
        if (share <= 0f) return;
        r.set(0, 0, Math.max(h, w * share), h);
        canvas.drawRoundRect(r, c, c, fill);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.end();               // a list row that scrolled away: keep the result
        super.onDetachedFromWindow();
    }
}
