package in.mohammad.ramiz.confess.ui.avatar;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.PowerManager;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;

/**
 * The person of an avatar without the circle and the backdrop, big enough to stand in a scene (the avatar
 * studio). The picture is drawn off the main thread and the last one stays until the next is ready. The
 * person blinks now and then, and looks around while a finger drags on them.
 */
public class AvatarFigureView extends View {

    /** Bigger than the art itself (720) there is nothing more to see. */
    private static final int MAX_PX = 960;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint sides = new Paint();
    private final RectF box = new RectF();

    @Nullable private AvatarSpec wanted, shown;
    @Nullable private String wantedKey, shownKey;
    @Nullable private Bitmap open, closed;

    private boolean blinking;
    private final Runnable blinkStart = () -> blink(true);
    private final Runnable blinkEnd = () -> blink(false);

    private boolean turning;
    private float turnX, turnY, downX, downY;
    @Nullable private ValueAnimator back;

    public AvatarFigureView(@NonNull Context c) {
        this(c, null);
    }

    public AvatarFigureView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        sides.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    public void setAvatar(@NonNull AvatarSpec spec) {
        // Only the person counts: another backdrop is the same picture
        wanted = spec.with(Part.BACKDROP, 0).with(Part.PATTERN, 0).with(Part.MOTION, 0);
        load();
    }

    private int px() {
        return Math.min(MAX_PX, Math.min(getWidth(), getHeight()));
    }

    private void load() {
        int px = px();
        if (wanted == null || px <= 0) return;
        AvatarSpec spec = wanted;
        String key = spec.encode() + "@" + px;
        if (key.equals(wantedKey)) return;
        wantedKey = key;
        AvatarRenderer.load(spec, px, () -> {
            if (!key.equals(wantedKey)) return;
            shown = spec;
            shownKey = key;
            open = AvatarRenderer.layer(spec, px, AvatarRenderer.FIGURE);
            closed = null;
            blinking = false;
            invalidate();
            if (!AvatarRenderer.blinks(spec) || !lively()) return;
            AvatarRenderer.load(spec, px, () -> {
                if (!key.equals(shownKey)) return;
                closed = AvatarRenderer.layer(spec, px, AvatarRenderer.FIGURE_BLINK);
                nextBlink();
            }, AvatarRenderer.FIGURE_BLINK);
        }, AvatarRenderer.FIGURE);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        // Wide clothes end at the edge of the art: they fade out there instead of stopping dead
        if (w > 0) sides.setShader(new LinearGradient(0, 0, w, 0, new int[]{0x00000000, 0xFF000000, 0xFF000000, 0x00000000},
                new float[]{0f, 0.05f, 0.95f, 1f}, Shader.TileMode.CLAMP));
        load();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (open == null || shown == null) return;
        int w = getWidth(), h = getHeight();
        int save = c.saveLayer(0, 0, w, h, null);
        if (turning) {
            int inner = c.save();
            c.scale(w / 100f, h / 100f);
            AvatarRenderer.person(c, shown, px(), false, turnX, turnY);
            c.restoreToCount(inner);
        } else {
            box.set(0, 0, w, h);
            c.drawBitmap(blinking && closed != null ? closed : open, null, box, paint);
        }
        c.drawRect(0, 0, w, h, sides);
        c.restoreToCount(save);
    }

    // ── Blinking ─────────────────────────────────────────────────────────────

    /** Still when the phone's animations are off or battery saver is on. */
    private boolean lively() {
        if (!ValueAnimator.areAnimatorsEnabled()) return false;
        PowerManager pm = getContext().getSystemService(PowerManager.class);
        return pm == null || !pm.isPowerSaveMode();
    }

    private void nextBlink() {
        removeCallbacks(blinkStart);
        if (closed != null && isAttachedToWindow() && isShown()) postDelayed(blinkStart, 2200L + (long) (Math.random() * 3600));
    }

    private void blink(boolean on) {
        if (closed == null) return;
        blinking = on;
        invalidate();
        if (on) postDelayed(blinkEnd, 120L); else nextBlink();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) nextBlink(); else removeCallbacks(blinkStart);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(blinkStart);
        removeCallbacks(blinkEnd);
        blinking = turning = false;
        if (back != null) back.cancel();
        super.onDetachedFromWindow();
    }

    // ── Looking around ───────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")              // clicks still go through performClick
    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        if (shown == null) return super.onTouchEvent(e);
        float half = getWidth() / 2f;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                super.onTouchEvent(e);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!turning && Math.hypot(e.getX() - downX, e.getY() - downY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                    if (back != null) back.cancel();
                    turning = true;
                    setPressed(false);
                    cancelLongPress();
                }
                if (!turning) return super.onTouchEvent(e);
                turnX = limit((e.getX() - downX) / half);
                turnY = limit((e.getY() - downY) / half) * 0.6f;
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!turning) return super.onTouchEvent(e);
                MotionEvent cancel = MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);                  // a turn is not a tap
                cancel.recycle();
                faceForward();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private static float limit(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }

    private void faceForward() {
        float fromX = turnX, fromY = turnY;
        ValueAnimator a = ValueAnimator.ofFloat(1f, 0f).setDuration(420);
        a.setInterpolator(new OvershootInterpolator(1.4f));
        a.addUpdateListener(v -> {
            float k = (float) v.getAnimatedValue();
            turnX = fromX * k;
            turnY = fromY * k;
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull android.animation.Animator animation) {
                if (back != animation) return;
                back = null;
                turning = false;
                turnX = turnY = 0f;
                invalidate();
            }
        });
        back = a;
        a.start();
    }
}
