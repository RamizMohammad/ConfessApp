package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import in.mohammad.ramiz.confess.R;

/**
 * Pull-to-refresh with Confess's own loader. Everything about the gesture stays SwipeRefreshLayout's
 * (nested scrolling, the feed's collapsing header, offsets, listeners) — only the look changes:
 *
 *   pulling     a raised ink disc with Letty's envelope mark slides down; an amber ring fills around
 *               it as you pull, and Letty tilts a little with it; at the release point the ring closes
 *   refreshing  the ring becomes a spinning amber arc, and Letty sways gently until it's done
 *
 * The stock spinner is kept but made invisible: its position and scale drive the drawing, so the
 * loader moves exactly as the platform one would. Still with the phone's animations off.
 * Drop-in: use it in XML wherever SwipeRefreshLayout was; colour calls are ignored (the loader is
 * always amber).
 */
public class ConfessRefreshLayout extends SwipeRefreshLayout {

    @Nullable private ImageView spinner;
    @Nullable private final Drawable mark;
    private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ring = new RectF();
    private final float dp;
    private int lastTop = Integer.MIN_VALUE;
    private long spinStart;

    private final ViewTreeObserver.OnPreDrawListener follow = () -> {
        ImageView s = spinner;
        if (s != null && (s.getTop() != lastTop || isRefreshing())) {
            lastTop = s.getTop();
            invalidate();
        }
        return true;
    };

    public ConfessRefreshLayout(@NonNull Context context) {
        this(context, null);
    }

    public ConfessRefreshLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        mark = ContextCompat.getDrawable(context, R.drawable.logo_letty);
        int amber = ContextCompat.getColor(context, R.color.amber);
        disc.setColor(ContextCompat.getColor(context, R.color.surface_raised));
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, dp));
        edge.setColor(0x24FFFFFF);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(2.5f * dp);
        track.setColor((amber & 0x00FFFFFF) | 0x2E000000);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(2.5f * dp);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arc.setColor(amber);
        glow.setColor((amber & 0x00FFFFFF) | 0x26000000);
        hideStockSpinner();
        setWillNotDraw(false);
    }

    /** Keep the platform spinner for its motion, but draw nothing of it. */
    private void hideStockSpinner() {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c instanceof ImageView) {
                spinner = (ImageView) c;
                break;
            }
        }
        if (spinner == null) return;
        spinner.setImageDrawable(null);
        // Not null: SwipeRefreshLayout sets this background's alpha on every reset (setColorViewAlpha).
        spinner.setBackground(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        spinner.setElevation(0f);
        super.setColorSchemeColors(Color.TRANSPARENT);
    }

    // The loader is always Confess amber: colour calls from screens are no-ops.
    @Override public void setColorSchemeColors(int... colors) { }
    @Override public void setColorSchemeResources(int... colorResIds) { }
    @Override public void setProgressBackgroundColorSchemeColor(int color) { }
    @Override public void setProgressBackgroundColorSchemeResource(int colorRes) { }

    @Override
    public void setRefreshing(boolean refreshing) {
        if (refreshing && !isRefreshing()) spinStart = SystemClock.uptimeMillis();
        super.setRefreshing(refreshing);
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(follow);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(follow);
        super.onDetachedFromWindow();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        ImageView s = spinner;
        if (s == null || s.getVisibility() != VISIBLE) return;
        float start = getProgressViewStartOffset(), end = getProgressViewEndOffset();
        float pull = end == start ? 1f : (s.getTop() - start) / (end - start);       // 0 hidden … 1 release point (more = overpull)
        if (pull <= 0.01f && !isRefreshing()) return;
        boolean refreshing = isRefreshing();
        float scale = Math.max(0f, Math.min(1f, s.getScaleX()));
        if (scale <= 0.01f) return;

        float cx = getWidth() / 2f;
        float cy = s.getTop() + s.getHeight() / 2f;
        float r = 20f * dp;
        canvas.save();
        canvas.scale(scale, scale, cx, cy);

        canvas.drawCircle(cx, cy, r + 7f * dp, glow);                 // soft amber halo
        canvas.drawCircle(cx, cy, r, disc);
        canvas.drawCircle(cx, cy, r - edge.getStrokeWidth() / 2f, edge);

        // Letty: tilts with the pull, sways while refreshing.
        boolean moving = ValueAnimator.areAnimatorsEnabled();
        long t = SystemClock.uptimeMillis() - spinStart;
        float tilt = refreshing ? (moving ? (float) Math.sin(t / 220.0) * 9f : 0f)
                : Math.min(1f, pull) * -12f;
        if (mark != null) {
            int half = Math.round(11f * dp);
            mark.setBounds(Math.round(cx) - half, Math.round(cy) - half, Math.round(cx) + half, Math.round(cy) + half);
            canvas.save();
            canvas.rotate(tilt, cx, cy);
            mark.draw(canvas);
            canvas.restore();
        }

        // The ring: fills while pulling, spins while refreshing.
        float rr = r + 3.5f * dp;
        ring.set(cx - rr, cy - rr, cx + rr, cy + rr);
        canvas.drawOval(ring, track);
        if (refreshing) {
            float head = moving ? (t % 900L) / 900f * 360f : 0f;
            float sweep = moving ? 70f + 50f * (float) Math.sin(t / 300.0) : 300f;
            canvas.drawArc(ring, head - 90f, sweep, false, arc);
        } else {
            canvas.drawArc(ring, -90f, Math.min(1f, pull) * 360f, false, arc);
        }
        canvas.restore();

        if (refreshing && moving) postInvalidateOnAnimation();
    }
}
