package in.mohammad.ramiz.confess.ui.me;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.time.LocalDate;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The confession graph (Me page and profiles) — GitHub-style: one column per week (Monday on top),
 * one cell per day, deeper the more you confessed, in the owner's GraphStyle (palette + shape).
 * The cells fill the width with as many recent weeks as fit ({@link OnShown} says how many, and how
 * many confessions they hold); tap a day to hear about it.
 * Columns ease in left to right the first time data arrives.
 */
public class ConfessionGraphView extends View {

    public interface OnDayTap {
        void onDay(@NonNull LocalDate day, int count);

        /** The picked day was tapped again: nothing is picked now. */
        default void onCleared() { }
    }

    private final float dp = getResources().getDisplayMetrics().density;
    private final float gap = 4 * dp, wantCell = 16 * dp, maxCell = 22 * dp;
    private final float ringPad = 2.5f * dp;               // room for the tapped day's outline at the edges

    private final Paint cellPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    @NonNull private GraphStyle style = GraphStyle.DEFAULT;

    @Nullable private LocalDate start;
    private int[] days = new int[0];
    private int cols, shown, first;
    private float cell;
    private int selected = -1;
    private float progress = 1f;
    private boolean entered;
    @Nullable private OnDayTap listener;
    @Nullable private OnShown onShown;
    private boolean tell;                                  // new days or a new width: say what's shown

    public ConfessionGraphView(Context c) { this(c, null); }

    public ConfessionGraphView(Context c, @Nullable AttributeSet a) {
        super(c, a);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(1.5f * dp);
        setClickable(true);
    }

    public void setGraphStyle(@NonNull GraphStyle s) {
        if (s.equals(style)) return;
        style = s;
        invalidate();
    }

    @NonNull
    public GraphStyle getGraphStyle() {
        return style;
    }

    public void setOnDayTap(@Nullable OnDayTap l) {
        listener = l;
    }

    /** What fits on this phone: the confessions in the weeks on screen, and how many weeks that is. */
    public interface OnShown {
        void onShown(int confessions, int weeks);
    }

    public void setOnShown(@Nullable OnShown l) {
        onShown = l;
        tell = true;
    }

    /** days[i] = confessions on start + i (start is a Monday). */
    public void setData(@NonNull LocalDate start, @NonNull int[] days) {
        this.start = start;
        this.days = days;
        cols = (days.length + 6) / 7;
        selected = -1;
        tell = true;
        requestLayout();
        invalidate();
        if (!entered && Motion.enabled() && days.length > 0) {
            entered = true;
            ValueAnimator va = ValueAnimator.ofFloat(0f, 1f).setDuration(700);
            va.setInterpolator(new DecelerateInterpolator());
            va.addUpdateListener(a -> { progress = (float) a.getAnimatedValue(); invalidate(); });
            va.start();
        }
    }

    static int level(int n) {
        return n <= 0 ? 0 : n == 1 ? 1 : n == 2 ? 2 : n <= 4 ? 3 : 4;
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        float avail = w - getPaddingLeft() - getPaddingRight() - 2 * ringPad;
        int c = Math.max(1, cols);
        int fits = Math.max(1, Math.min(c, Math.round((avail + gap) / (wantCell + gap))));
        if (fits != shown) tell = true;
        shown = fits;
        cell = Math.min(maxCell, (avail - gap * (shown - 1)) / shown);
        first = c - shown;
        setMeasuredDimension(w, Math.round(getPaddingTop() + 7 * cell + 6 * gap + 2 * ringPad + getPaddingBottom()));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!tell || onShown == null || days.length == 0) return;
        tell = false;
        int n = 0;
        for (int i = Math.max(0, first * 7); i < days.length; i++) n += days[i];
        int total = n, weeks = shown;
        post(() -> { if (onShown != null) onShown.onShown(total, weeks); });   // it sets text: not during layout
    }

    private float colX(int col) {
        // Right-aligned: the newest week sits at the right edge, like GitHub.
        float used = shown * cell + (shown - 1) * gap;
        float right = getWidth() - getPaddingRight() - ringPad;
        return right - used + (col - first) * (cell + gap);
    }

    private float rowY(int row) {
        return getPaddingTop() + ringPad + row * (cell + gap);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (start == null || days.length == 0) return;
        for (int col = first; col < cols; col++) {
            float x = colX(col);
            // Ease-in: each column fades in a little after the one to its left.
            float t = Math.max(0f, Math.min(1f, progress * (shown + 5) - (col - first)));
            for (int row = 0; row < 7; row++) {
                int i = col * 7 + row;
                if (i >= days.length) break;                       // the rest of this week hasn't happened
                float y = rowY(row);
                r.set(x, y, x + cell, y + cell);
                int color = style.color(level(days[i]));
                cellPaint.setColor(color);
                cellPaint.setAlpha(Math.round(((color >>> 24) & 0xFF) * t));
                drawCell(canvas, r, cellPaint, false);
                if (i == selected) {
                    ringPaint.setColor(ContextCompat.getColor(getContext(), R.color.text_primary));
                    ringPaint.setAlpha(Math.round(255 * t));
                    r.inset(-1.5f * dp, -1.5f * dp);
                    drawCell(canvas, r, ringPaint, true);
                }
            }
        }
    }

    /** One cell in the style's shape, filling (or outlining) the box. */
    private void drawCell(@NonNull Canvas c, @NonNull RectF box, @NonNull Paint p, boolean ring) {
        drawShape(c, box, p, style.shape, ring, path);
    }

    /** A cell of {@code shape} in {@code box} — also used by the style sheet's swatches. */
    static void drawShape(@NonNull Canvas c, @NonNull RectF box, @NonNull Paint p, @NonNull GraphStyle.Shape shape,
                          boolean ring, @NonNull Path path) {
        float w = box.width();
        switch (shape) {
            case SQUARE:
                c.drawRoundRect(box, w * 0.08f, w * 0.08f, p);
                break;
            case CIRCLE:
                c.drawOval(box, p);
                break;
            case DIAMOND: {
                float cx = box.centerX(), cy = box.centerY(), h = w / 2f * (ring ? 1.08f : 1.12f);
                path.reset();
                path.moveTo(cx, cy - h);
                path.lineTo(cx + h, cy);
                path.lineTo(cx, cy + h);
                path.lineTo(cx - h, cy);
                path.close();
                c.drawPath(path, p);
                break;
            }
            case HEART: {
                // Two lobes and a point, sized to the box.
                float l = box.left, t = box.top, s = w;
                path.reset();
                path.moveTo(l + s * 0.5f, t + s * 0.92f);
                path.cubicTo(l + s * 0.08f, t + s * 0.62f, l - s * 0.02f, t + s * 0.30f, l + s * 0.18f, t + s * 0.14f);
                path.cubicTo(l + s * 0.32f, t + s * 0.02f, l + s * 0.46f, t + s * 0.08f, l + s * 0.5f, t + s * 0.24f);
                path.cubicTo(l + s * 0.54f, t + s * 0.08f, l + s * 0.68f, t + s * 0.02f, l + s * 0.82f, t + s * 0.14f);
                path.cubicTo(l + s * 1.02f, t + s * 0.30f, l + s * 0.92f, t + s * 0.62f, l + s * 0.5f, t + s * 0.92f);
                path.close();
                c.drawPath(path, p);
                break;
            }
            default:
                c.drawRoundRect(box, w * 0.28f, w * 0.28f, p);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() != MotionEvent.ACTION_UP || start == null) return super.onTouchEvent(e);
        int col = first + (int) Math.floor((e.getX() - colX(first)) / (cell + gap));
        int row = (int) Math.floor((e.getY() - rowY(0)) / (cell + gap));
        if (col < first || col >= cols || row < 0 || row > 6) return true;
        int i = col * 7 + row;
        if (i >= days.length) return true;
        boolean again = i == selected;
        selected = again ? -1 : i;
        invalidate();
        performClick();
        if (listener != null) {
            if (again) listener.onCleared(); else listener.onDay(start.plusDays(i), days[i]);
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
