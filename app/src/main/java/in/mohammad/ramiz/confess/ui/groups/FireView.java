package in.mohammad.ramiz.confess.ui.groups;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * One fire, as wide as the view leaves it (it stands on the lower edge, in the middle). {@link #sign}: the small one on a
 * round dark ground that stands for a group in lists; it doesn't move.
 */
public class FireView extends View {

    private final Flicker flicker = new Flicker(this);
    private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG), smoke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] colors = Fire.colors(null), from = colors, to = colors;
    private float burns = 1f, puff = 1f;
    private boolean sign, moves = true, wood = true;
    @Nullable private Shader light;
    @Nullable private ValueAnimator growing, turning, smoking;

    public FireView(@NonNull Context c) {
        this(c, null);
    }

    public FireView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (a != null) {
            TypedArray t = c.obtainStyledAttributes(a, in.mohammad.ramiz.confess.R.styleable.FireView);
            sign = t.getBoolean(in.mohammad.ramiz.confess.R.styleable.FireView_fireSign, false);
            moves = !sign && !t.getBoolean(in.mohammad.ramiz.confess.R.styleable.FireView_fireStill, false);
            wood = t.getBoolean(in.mohammad.ramiz.confess.R.styleable.FireView_fireWood, true);
            t.recycle();
        }
    }

    /** What the group is for. */
    public void setMood(@Nullable String mood, boolean animate) {
        int[] next = Fire.colors(mood);
        if (next == to) return;
        from = colors;
        to = next;
        light = null;
        if (turning != null) turning.cancel();
        if (!animate || !Motion.enabled()) {
            colors = next;
            invalidate();
            return;
        }
        turning = ValueAnimator.ofFloat(0f, 1f);
        turning.setDuration(480);
        turning.addUpdateListener(x -> {
            colors = Fire.between(from, to, (float) x.getAnimatedValue());
            invalidate();
        });
        turning.start();
    }

    /** 0 = only the wood, 1 = the whole fire. */
    public void setBurns(float how, boolean animate) {
        if (growing != null) growing.cancel();
        if (!animate || !Motion.enabled()) {
            burns = how;
            invalidate();
        } else {
            growing = ValueAnimator.ofFloat(burns, how);
            growing.setDuration(how > burns ? 640 : 260);
            growing.setInterpolator(how > burns ? Motion.SPRING : Motion.LEAVE);
            growing.addUpdateListener(x -> {
                burns = Math.max(0f, (float) x.getAnimatedValue());
                invalidate();
            });
            growing.start();
        }
        if (how > 0f) wake(); else flicker.stop();
    }

    /** Somebody sat down: it looks up for a moment. */
    public void flare() {
        if (!Motion.enabled()) return;
        if (growing != null) growing.cancel();
        growing = ValueAnimator.ofFloat(burns, 1.2f, 1f);
        growing.setDuration(720);
        growing.addUpdateListener(x -> {
            burns = (float) x.getAnimatedValue();
            invalidate();
        });
        growing.start();
        wake();
    }

    /** It goes out. */
    public void out() {
        setBurns(0f, true);
        if (!Motion.enabled()) return;
        if (smoking != null) smoking.cancel();
        smoking = ValueAnimator.ofFloat(0f, 1f);
        smoking.setDuration(1800);
        smoking.addUpdateListener(x -> {
            puff = (float) x.getAnimatedValue();
            invalidate();
        });
        smoking.start();
    }

    private void wake() {
        if (moves && burns > 0f) flicker.wake();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight();
        if (sign) {
            if (light == null) {
                light = new RadialGradient(w / 2, h * .7f, w * .62f, ColorUtils.blendARGB(0xFF1D1B24, to[3], .38f),
                        ColorUtils.blendARGB(0xFF1D1B24, to[3], .06f), Shader.TileMode.CLAMP);
            }
            ground.setShader(light);
            c.drawCircle(w / 2, h / 2, Math.min(w, h) / 2, ground);
        }
        float size = sign ? Math.min(w, h) * .52f : Math.min(w, h / 1.1f);
        int s = c.save();
        c.translate((w - size) / 2f, sign ? (h - size * 1.1f) / 2f : h - size * 1.1f);
        Fire.draw(c, size, colors, burns, flicker.turn(), wood);
        if (puff < 1f) smoke(c, size);
        c.restoreToCount(s);
    }

    private void smoke(@NonNull Canvas c, float size) {
        float k = size / 100f, up = 46 * k * puff;
        smoke.setShader(new LinearGradient(0, 10 * k - up, 0, 90 * k - up, new int[]{0x00C8C2D0, 0x6BC8C2D0, 0x00C8C2D0}, null, Shader.TileMode.CLAMP));
        smoke.setAlpha(Math.round(255 * (float) Math.sin(Math.PI * puff)));
        c.drawRoundRect(42 * k, 14 * k - up, 49 * k, 84 * k - up, 4 * k, 4 * k, smoke);
        c.drawRoundRect(54 * k, 34 * k - up * 1.2f, 60 * k, 88 * k - up * 1.2f, 3 * k, 3 * k, smoke);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        light = null;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        wake();
    }

    @Override
    protected void onDetachedFromWindow() {
        flicker.stop();
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) wake(); else flicker.stop();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) wake(); else flicker.stop();
    }
}
