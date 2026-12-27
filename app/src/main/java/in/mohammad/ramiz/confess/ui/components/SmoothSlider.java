package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Bundle;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * One smooth line from 0 to 1 with a round knob: no steps, no marks. The line fills up to the knob, or shows
 * colours of its own ({@link #setColors}: what the slider changes). Touch it anywhere; the knob comes to the finger.
 */
public final class SmoothSlider extends View {

    public interface Listener {
        /** While it moves; {@code done}: the finger has let go. */
        void onValue(float value, boolean done);
    }

    private static final float KNOB = 14, RING = 3, LINE = 4;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int amber, rest;
    @Nullable private int[] colors;
    @Nullable private Shader shader;
    @Nullable private Listener listener;
    @Nullable private ValueAnimator growing;
    private float value, grown = 1f;

    public SmoothSlider(@NonNull Context c) {
        this(c, null);
    }

    public SmoothSlider(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        amber = ContextCompat.getColor(c, R.color.amber);
        rest = 0x1FFFFFFF;
        setFocusable(true);
        setClickable(true);
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    /** The line shows these, from one end to the other. */
    public void setColors(int... along) {
        colors = along;
        shader = null;
        invalidate();
    }

    public void setValue(float v) {
        value = Math.max(0f, Math.min(1f, v));
        invalidate();
    }

    private void move(float v, boolean done) {
        v = Math.max(0f, Math.min(1f, v));
        if (v != value && (v == 0f || v == 1f)) Haptics.tick(getContext());
        boolean moved = v != value;
        value = v;
        invalidate();
        if (listener != null && (moved || done)) listener.onValue(v, done);
    }

    // ── The finger ───────────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        if (!isEnabled()) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                grow(1.14f);
                move(at(e.getX()), false);
                return true;
            case MotionEvent.ACTION_MOVE:
                move(at(e.getX()), false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                grow(1f);
                move(value, true);
                return true;
            default:
                return true;
        }
    }

    private float at(float x) {
        float end = (KNOB + RING) * dp, v = (x - end) / Math.max(1f, getWidth() - 2 * end);
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL ? 1f - v : v;
    }

    private void grow(float to) {
        if (growing != null) growing.cancel();
        growing = null;
        if (!Motion.enabled()) {
            grown = to;
            invalidate();
            return;
        }
        growing = ValueAnimator.ofFloat(grown, to);
        growing.setDuration(200);
        growing.setInterpolator(Motion.SPRING);
        growing.addUpdateListener(a -> {
            grown = (float) a.getAnimatedValue();
            invalidate();
        });
        growing.start();
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent e) {
        boolean back = key == KeyEvent.KEYCODE_DPAD_LEFT, on = key == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!isEnabled() || !back && !on) return super.onKeyDown(key, e);
        step(on == (getLayoutDirection() != LAYOUT_DIRECTION_RTL));
        return true;
    }

    private void step(boolean up) {
        move(value + (up ? .1f : -.1f), true);
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
    }

    // ── TalkBack ─────────────────────────────────────────────────────────────

    @Override
    public CharSequence getAccessibilityClassName() {
        return SeekBar.class.getName();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, value * 100));
        if (!isEnabled()) return;
        if (value < 1f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (value > 0f) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable Bundle with) {
        if (isEnabled()) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                step(action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                return true;
            }
            if (action == AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId() && with != null) {
                move(with.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value * 100) / 100f, true);
                return true;
            }
        }
        return super.performAccessibilityAction(action, with);
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(getDefaultSize(getSuggestedMinimumWidth(), w), resolveSize(Math.round(44 * dp), h));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        shader = null;
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), y = getHeight() / 2f, end = (KNOB + RING) * dp, l = LINE * dp;
        c.save();
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) c.scale(-1f, 1f, w / 2f, 0f);
        float x = end + value * (w - 2 * end);
        if (colors != null) {
            if (shader == null) shader = new LinearGradient(0, 0, w, 0, colors, null, Shader.TileMode.CLAMP);
            fill.setColor(0x24FFFFFF);
            c.drawRoundRect(2 * dp, y - l - dp, w - 2 * dp, y + l + dp, l + dp, l + dp, fill);
            fill.setColor(0xFF000000);
            fill.setShader(shader);
            c.drawRoundRect(3 * dp, y - l, w - 3 * dp, y + l, l, l, fill);
            fill.setShader(null);
        } else {
            fill.setColor(rest);
            c.drawRoundRect(3 * dp, y - l, w - 3 * dp, y + l, l, l, fill);
            fill.setColor(amber);
            c.drawRoundRect(3 * dp, y - l, x, y + l, l, l, fill);
        }
        fill.setColor(amber);
        c.drawCircle(x, y, (KNOB + RING) * dp * grown, fill);
        fill.setColor(0xFFFFF6E8);
        c.drawCircle(x, y, KNOB * dp * grown, fill);
        c.restore();
    }
}
