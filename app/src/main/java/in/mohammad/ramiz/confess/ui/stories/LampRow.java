package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Home's stories: lamps hanging on a wire from one side of the screen to the other. The wire stays
 * where it is; the lamps slide along its curve, lag behind the finger and swing until they hang still.
 * Pulling the page down pulls the wire ({@link #setPull}); while Home asks for new confessions they
 * keep swaying ({@link #sway}).
 *
 * Without the rope ({@link #setRope}, the reader's choice) they stand in a straight row, a little higher: no wire, no
 * swinging, and pulling the page only makes their light grow.
 *
 * Each row's first child is the lamp itself: only that is moved and turned, so the list's own
 * animations (someone slides to a new place) never get in the way. When nothing swings, nothing runs.
 */
public class LampRow extends RecyclerView {

    /** From the top of this view to the wire at both ends, and how far it hangs in the middle. */
    private static final float WIRE_DP = 8, HANG_DP = 16;
    /** Without the rope: the lamps stand this much higher, and the row takes this much less. */
    private static final float HIGHER_DP = 10, SHORTER_DP = 14;
    private static final float MOST = 9f;

    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG), shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wire = new Path();
    private final float dp;
    private float hang, turn, speed;
    private long last;
    private boolean swinging, swaying, rope = true;
    /** Without the rope: how much larger the light is while the page is pulled. */
    private float wider = 1f;

    private final Runnable frame = this::step;
    /**
     * Every lamp hangs on the wire in every picture that is drawn, whatever moved it: the list puts people in, takes
     * them out and slides them about without telling this view (that left lamps above and below the wire).
     */
    private final android.view.ViewTreeObserver.OnPreDrawListener hangs = () -> {
        if (rope && isShown()) place();
        return true;
    };

    public LampRow(@NonNull Context c) {
        this(c, null);
    }

    public LampRow(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        hang = HANG_DP * dp;
        dark.setStyle(Paint.Style.STROKE);
        dark.setStrokeWidth(2f * dp);
        dark.setColor(0xFF1A1118);
        shine.setStyle(Paint.Style.STROKE);
        shine.setStrokeWidth(Math.max(1f, .8f * dp));
        shine.setColor(0x80E9B07A);
    }

    /** On a rope, or simply beside each other. */
    public void setRope(boolean on) {
        if (rope == on) return;
        rope = on;
        swinging = false;
        swaying = false;
        turn = 0f;
        speed = 0f;
        wider = 1f;
        removeCallbacks(frame);
        // The rows keep their height: the light and the names go over the edge as before
        MarginLayoutParams lp = (MarginLayoutParams) getLayoutParams();
        lp.topMargin = on ? 0 : Math.round(-HIGHER_DP * dp);
        lp.bottomMargin = on ? 0 : Math.round((HIGHER_DP - SHORTER_DP) * dp);
        setLayoutParams(lp);
        for (int i = 0; i < getChildCount(); i++) dress(getChildAt(i));
        place();
        invalidate();
    }

    @Override
    public void onChildAttachedToWindow(@NonNull View row) {
        super.onChildAttachedToWindow(row);
        dress(row);
    }

    private void dress(@NonNull View row) {
        View cord = row.findViewById(R.id.cord), glow = row.findViewById(R.id.glow);
        if (cord != null) cord.setVisibility(rope ? VISIBLE : GONE);
        if (glow == null) return;
        glow.setScaleX(wider);
        glow.setScaleY(wider);
    }

    /** How far the page is pulled down, in pixels: the wire gives a little more in the middle. */
    public void setPull(float px) {
        if (!rope) {
            float now = 1f + Math.min(.22f, px / dp * .0022f);
            if (now == wider) return;
            wider = now;
            for (int i = 0; i < getChildCount(); i++) dress(getChildAt(i));
            return;
        }
        float to = HANG_DP * dp + px * .16f;
        if (Math.abs(to - hang) < .5f && px != 0f || to == hang) return;
        hang = to;
        shape();
        place();
        invalidate();
    }

    /** One push from the side, in degrees. */
    public void push(float degrees) {
        if (!rope || !Motion.enabled()) return;
        turn = Math.max(-MOST, Math.min(MOST, turn + degrees));
        run();
    }

    /** Keep them moving until told otherwise. */
    public void sway(boolean on) {
        swaying = on && rope && Motion.enabled();
        if (swaying) push(5f);
    }

    // ── The wire ─────────────────────────────────────────────────────────────

    private void shape() {
        float w = getWidth(), y = WIRE_DP * dp;
        wire.rewind();
        wire.moveTo(-12 * dp, y - 1.6f * dp);
        wire.lineTo(0, y);
        wire.quadTo(w / 2f, y + 2 * hang, w, y);
        wire.lineTo(w + 12 * dp, y - 1.6f * dp);
    }

    /** How much lower the wire hangs at {@code x} than at its ends. */
    private float low(float x) {
        if (!rope) return 0f;
        float q = getWidth() == 0 ? 0f : Math.max(0f, Math.min(1f, x / getWidth()));
        return hang * 4f * q * (1f - q);
    }

    private void place() {
        for (int i = 0; i < getChildCount(); i++) {
            View row = getChildAt(i);
            View lamp = row instanceof ViewGroup ? ((ViewGroup) row).getChildAt(0) : null;
            if (lamp == null) continue;
            lamp.setPivotX(row.getWidth() / 2f);
            lamp.setPivotY(WIRE_DP * dp);
            lamp.setTranslationY(low(row.getLeft() + row.getTranslationX() + row.getWidth() / 2f));
            lamp.setRotation(turn);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        shape();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        place();
    }

    @Override
    public void onScrolled(int dx, int dy) {
        super.onScrolled(dx, dy);
        if (dx != 0) push(-dx / dp * .22f);
        place();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        if (rope) {
            c.drawPath(wire, dark);
            c.drawPath(wire, shine);
        }
        super.dispatchDraw(c);
    }

    // ── Swinging ─────────────────────────────────────────────────────────────

    private void run() {
        if (swinging || !isAttachedToWindow()) return;
        swinging = true;
        last = 0;
        postOnAnimation(frame);
    }

    private void step() {
        if (!swinging) return;
        long now = android.os.SystemClock.uptimeMillis();
        float dt = last == 0 ? .008f : Math.min(.032f, (now - last) / 1000f);
        last = now;
        speed += -turn * 198f * dt;                        // a hanging lamp: back and forth about twice a second
        speed *= (float) Math.exp(-4.3f * dt);
        turn = Math.max(-MOST, Math.min(MOST, turn + speed * dt));
        if (Math.abs(turn) < .06f && Math.abs(speed) < 1.5f) {
            if (swaying && hasWindowFocus()) {
                speed = 40f;                               // still waiting for the letters: another small push
            } else {
                turn = 0f;
                speed = 0f;
                swinging = false;
                place();
                return;
            }
        }
        place();
        postOnAnimation(frame);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(hangs);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(hangs);
        swinging = false;
        swaying = false;
        turn = 0f;
        speed = 0f;
        removeCallbacks(frame);
        super.onDetachedFromWindow();
    }
}
