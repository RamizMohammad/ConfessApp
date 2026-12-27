package in.mohammad.ramiz.confess.ui.components;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;

/**
 * "Hold to delete forever": it fills with brick red while you hold, with a tick at every quarter,
 * and only acts when it's full. Let go early and it empties again. TalkBack's double tap (a click)
 * acts straight away, since holding isn't possible there.
 */
public final class HoldButton extends AppCompatTextView {

    private static final long HOLD_MS = 1400;

    private final Paint quiet = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path round = new Path();
    private float full;                                   // 0 … 1
    private int quarter;
    @Nullable private ValueAnimator run;
    @Nullable private Runnable onHeld;

    public HoldButton(@NonNull Context ctx, @Nullable AttributeSet attrs) {
        super(ctx, attrs);
        int brick = ContextCompat.getColor(ctx, R.color.brick_top);
        quiet.setColor(ColorUtils.setAlphaComponent(brick, 52));
        fill.setColor(brick);
        edge.setColor(brick);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(1.5f * getResources().getDisplayMetrics().density);
        setClickable(true);
        setFocusable(true);
    }

    public void onHeld(@Nullable Runnable r) {
        onHeld = r;
    }

    /** Empty again (it didn't work out). */
    public void reset() {
        moveTo(0f, 220);
    }

    @Override
    public void setEnabled(boolean on) {
        super.setEnabled(on);
        setAlpha(on ? 1f : 0.45f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        round.reset();
        round.addRoundRect(0, 0, w, h, h / 2f, h / 2f, Path.Direction.CW);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight(), half = edge.getStrokeWidth() / 2f;
        c.drawPath(round, quiet);
        if (full > 0f) {
            c.save();
            c.clipRect(0, 0, w * full, h);
            c.drawPath(round, fill);
            c.restore();
        }
        c.drawRoundRect(half, half, w - half, h - half, h / 2f, h / 2f, edge);
        super.onDraw(c);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || !isClickable()) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                Haptics.tick(getContext());
                quarter = 0;
                moveTo(1f, Math.round(HOLD_MS * (1f - full)));
                return true;
            case MotionEvent.ACTION_MOVE:
                if (full < 1f && (e.getX() < -20 || e.getY() < -20 || e.getX() > getWidth() + 20 || e.getY() > getHeight() + 20)) reset();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (full < 1f) reset();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        full = 1f;
        invalidate();
        held();
        return true;
    }

    private void held() {
        Haptics.click(getContext());
        if (onHeld != null) onHeld.run();
    }

    private void moveTo(float to, long ms) {
        if (run != null) run.cancel();
        ValueAnimator a = ValueAnimator.ofFloat(full, to);
        a.setDuration(Math.max(1, ms));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> {
            full = (float) x.getAnimatedValue();
            int q = (int) (full * 4);
            if (to == 1f && q > quarter && q < 4) {
                quarter = q;
                Haptics.tick(getContext());
            }
            invalidate();
        });
        if (to == 1f) {
            a.addListener(new AnimatorListenerAdapter() {
                private boolean stopped;
                @Override public void onAnimationCancel(@NonNull Animator x) { stopped = true; }
                @Override public void onAnimationEnd(@NonNull Animator x) {
                    if (stopped) return;
                    full = 1f;
                    held();
                }
            });
        }
        run = a;
        a.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (run != null) run.cancel();
        super.onDetachedFromWindow();
    }
}
