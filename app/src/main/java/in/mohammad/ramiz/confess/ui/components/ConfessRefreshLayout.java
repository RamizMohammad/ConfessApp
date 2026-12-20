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
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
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
 * Pull and release feel — a spring, no vibration: the list follows the finger, but every extra bit
 * of pull moves it less (the resistance builds the whole way, like stretching a spring); the loader
 * rides in the gap it opens. A label reads "Pull to refresh" → "Release to refresh" (amber), and the
 * disc pops once when the release point is reached. While refreshing the list rests a little lowered,
 * and springs back up with a small bounce when it's done. Let go too early and it glides back.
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
    private final Paint gapGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgeLine = new Paint();
    private int gapGlowW = -1;
    private float gapGlowCy = Float.NaN;
    private final float dp;
    private int lastTop = Integer.MIN_VALUE;
    private long spinStart;

    // Pull and release
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int amberColor, quietColor;
    @Nullable private View content;
    private boolean dragging, armed, wasRefreshing;
    /**
     * While a pull is in progress the list is only DRAWN lower (this shift), never moved: it's the
     * view under the finger, and moving it mid-drag shifts the touch inside it, so it reads the finger
     * as going back up and fights the pull (the jitter). On release the shift becomes a real
     * translation at the same spot, so taps line up while it refreshes and springs back.
     */
    private float drawShift;
    private boolean pullGesture;
    /** The disc's pop at the release point (1 = at rest). */
    private float pop = 1f;
    @Nullable private ValueAnimator popAnim, settle;

    private final ViewTreeObserver.OnPreDrawListener follow = () -> {
        ImageView s = spinner;
        if (s != null && (s.getTop() != lastTop || isRefreshing())) {
            lastTop = s.getTop();
            invalidate();
        }
        followContent();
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
        amberColor = amber;
        edgeLine.setColor(amber);
        quietColor = ContextCompat.getColor(context, R.color.text_secondary);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(12f * getResources().getDisplayMetrics().scaledDensity);
        label.setLetterSpacing(0.04f);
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
        boolean was = isRefreshing();
        if (refreshing && !was) spinStart = SystemClock.uptimeMillis();
        super.setRefreshing(refreshing);
        if (was && !refreshing) springBack();                  // done: the list springs up
        invalidate();
    }

    // ── Pull and release ─────────────────────────────────────────────────

    /** The scrolling child (the list): everything but the hidden spinner. */
    @Nullable
    private View content() {
        if (content == null) {
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c != spinner) {
                    content = c;
                    break;
                }
            }
        }
        return content;
    }

    /** How far the loader has come down: 0 hidden … 1 the release point (more = overpull). */
    private float pull() {
        ImageView s = spinner;
        if (s == null) return 0f;
        float start = getProgressViewStartOffset(), end = getProgressViewEndOffset();
        return end == start ? 0f : Math.max(0f, (s.getTop() - start) / (end - start));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                dragging = true;
                armed = false;
                if (settle != null) settle.cancel();
                View c = content();
                pullGesture = !isRefreshing();
                // A new pull starts from rest: settle any glide first, before the touch reaches the list
                if (pullGesture && c != null && c.getTranslationY() != 0f) c.setTranslationY(0f);
                drawShift = 0f;
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                dragging = false;
                View c = content();
                if (pullGesture && c != null && drawShift != 0f) {      // hand the drawn shift to the view
                    c.setTranslationY(drawShift);
                    drawShift = 0f;
                    invalidate();
                }
                pullGesture = false;
                break;
            }
            default:
        }
        return super.dispatchTouchEvent(e);
    }

    /** The spring: how far the list sits for a pull of {@code raw} px (ever less per extra px). */
    private float spring(float raw) {
        float limit = 190f * dp;                                   // it never goes past this
        float range = Math.max(1f, getProgressViewEndOffset() - getProgressViewStartOffset());
        // Plus room for whatever covers our top edge (status bar, camera cutout), eased in with the
        // pull, so at the release point the loader sits fully below the notch.
        return limit * (1f - (float) Math.exp(-raw * 1.35f / limit)) + covered() * Math.min(1f, raw / range);
    }

    /** The gap while refreshing: what the spring gives at the release point. */
    private float restGap() {
        return spring(getProgressViewEndOffset() - getProgressViewStartOffset());
    }

    private final int[] onScreen = new int[2];

    /** How much of our top edge sits under the status bar or a camera cutout (0 when we start below). */
    private float covered() {
        android.view.WindowInsets wi = getRootWindowInsets();
        if (wi == null) return 0f;
        int top = wi.getInsets(android.view.WindowInsets.Type.systemBars()
                | android.view.WindowInsets.Type.displayCutout()).top;
        if (top <= 0) return 0f;
        getLocationOnScreen(onScreen);
        float y = onScreen[1] - getTranslationY();
        return Math.max(0f, top - y);
    }

    /** Keep the list on its spring; pop the disc once per pull when the release point is reached. */
    private void followContent() {
        View c = content();
        ImageView s = spinner;
        if (c == null || s == null) return;
        boolean refreshing = isRefreshing();
        wasRefreshing = refreshing;
        if (settle != null && settle.isRunning()) return;          // springing back on its own
        float p = pull();
        if (dragging && !refreshing && p >= 1f && !armed) {        // once per pull (reset on the next touch)
            armed = true;
            popDisc();
        }
        float raw = Math.max(0f, s.getTop() - getProgressViewStartOffset());
        float y = refreshing ? restGap() : spring(raw);
        if (!refreshing && !dragging && p <= 0.01f) y = 0f;
        if (dragging && pullGesture) {
            // Mid-pull: draw the list lower, don't move it (see drawShift)
            if (Math.abs(drawShift - y) > 0.5f) {
                drawShift = y;
                invalidate();
            }
        } else if (Math.abs(c.getTranslationY() - y) > 0.5f) {
            c.setTranslationY(y);
        }
    }

    private void popDisc() {
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        if (popAnim != null) popAnim.cancel();
        popAnim = ValueAnimator.ofFloat(1f, 1.18f, 1f);
        popAnim.setDuration(260);
        popAnim.setInterpolator(new OvershootInterpolator(2f));
        popAnim.addUpdateListener(a -> {
            pop = (float) a.getAnimatedValue();
            invalidate();
        });
        popAnim.start();
    }

    /** Refresh done: the list springs back up with a small bounce. */
    private void springBack() {
        View c = content();
        if (c == null) return;
        if (settle != null) settle.cancel();
        float from = c.getTranslationY();
        if (from == 0f) return;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            c.setTranslationY(0f);
            return;
        }
        settle = ValueAnimator.ofFloat(from, 0f);
        settle.setDuration(460);
        settle.setInterpolator(new OvershootInterpolator(1.1f));
        settle.addUpdateListener(a -> c.setTranslationY((float) a.getAnimatedValue()));
        settle.start();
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
    protected boolean drawChild(@NonNull Canvas canvas, @NonNull View child, long drawingTime) {
        if (child != content || drawShift == 0f) return super.drawChild(canvas, child, drawingTime);
        canvas.save();
        canvas.translate(0f, drawShift);
        boolean more = super.drawChild(canvas, child, drawingTime);
        canvas.restore();
        return more;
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
        float r = 20f * dp;
        View list = content();
        float gap = list != null ? list.getTranslationY() + drawShift : 0f;
        float cy = list != null ? gap - (r + 38f * dp) : s.getTop() + s.getHeight() / 2f;   // label just above the list
        float cover = covered();
        cy = Math.max(cy, cover + r + 10f * dp);                      // never under the notch / status bar

        // The gap the pull opens: an amber glow from the lamp (the loader) instead of plain black
        if (gap > 1f) {
            float strength = refreshing ? 1f : Math.min(1f, pull);
            int a = Math.round(0x47 * strength * scale);
            if (a > 0) {
                if (gapGlowW != getWidth() || Math.abs(gapGlowCy - cy) > 0.5f) {
                    gapGlowW = getWidth();
                    gapGlowCy = cy;
                    gapGlow.setShader(new android.graphics.RadialGradient(cx, cy, Math.max(getWidth() * 0.75f, 1f),
                            new int[]{amberColor | 0xFF000000, (amberColor & 0x00FFFFFF) | 0x55000000, amberColor & 0x00FFFFFF},
                            new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                }
                gapGlow.setAlpha(a);
                canvas.drawRect(0f, 0f, getWidth(), gap, gapGlow);
                edgeLine.setAlpha(Math.round(0x40 * strength));      // a soft amber lip on the list's edge
                canvas.drawRect(0f, gap - Math.max(1f, dp), getWidth(), gap, edgeLine);
            }
        }

        // The label under the disc: pull → release → refreshing
        String say = refreshing ? getContext().getString(R.string.refresh_refreshing)
                : pull >= 1f ? getContext().getString(R.string.refresh_release)
                : getContext().getString(R.string.refresh_pull);
        label.setColor(refreshing || pull >= 1f ? amberColor : quietColor);
        label.setAlpha(Math.round(255 * Math.min(1f, refreshing ? 1f : Math.max(0f, (pull - 0.25f) / 0.5f)) * scale));
        canvas.drawText(say, cx, cy + r + 22f * dp, label);

        canvas.save();
        canvas.scale(scale * pop, scale * pop, cx, cy);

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
