package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The candle Whispers are read by. Its wax can be as tall as the time words last ({@link #setWax}); it
 * is lit with {@link #light} and put out with {@link #snuff}. On its own ({@link #onlyFlame}) the flame
 * is someone writing.
 *
 * The flame moves only while it's worth it: it stands still when another window is on top, when it
 * can't be seen, and after half a minute with nothing happening ({@link #wake} starts it again).
 */
public class CandleView extends View {

    private static final long FLICKER_MS = 2600, REST_AFTER_MS = 30_000;
    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);
    /** One round of the flame: when, how wide, how tall, how it leans. */
    private static final float[][] ROUND = {{0f, 1f, 1f, -1.5f}, {.23f, .96f, 1.06f, 1.5f}, {.48f, 1.03f, .96f, -.5f},
            {.72f, .98f, 1.04f, 2f}, {1f, 1f, 1f, -1.5f}};

    private static final Path FLAME = new Path(), HEART = new Path();

    static {
        FLAME.moveTo(10, 1);
        FLAME.cubicTo(12, 9, 19, 15, 19, 25);
        FLAME.arcTo(new RectF(1, 15.5f, 19, 34.5f), 0, 180);
        FLAME.cubicTo(1, 18, 7, 13, 10, 1);
        FLAME.close();
        HEART.moveTo(10, 15);
        HEART.cubicTo(11.2f, 19, 15, 21.5f, 15, 26.5f);
        HEART.arcTo(new RectF(5, 21, 15, 32), 0, 180);
        HEART.cubicTo(5, 22, 9, 19.5f, 10, 15);
        HEART.close();
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path wax = new Path();
    private final Shader fire = new LinearGradient(0, 0, 0, 38, new int[]{0xFFFFD98E, 0xFFF6A94A, 0xFFDF6E2E},
            new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP);
    private final float dp;
    private boolean alone, burning;
    /** How much of the flame is there, the wax in dp, and where the flicker is. */
    private float lit, tall = 46, turn, smoke = 1f;
    @Nullable private Shader waxLight, plate;
    private float shaded = -1f;
    @Nullable private ValueAnimator flicker, lighting, melting, smoking;
    private final Runnable rest = this::still;

    public CandleView(@NonNull Context c) {
        this(c, null);
    }

    public CandleView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Just the flame, as wide as the view. */
    public void onlyFlame() {
        alone = true;
        burning = true;
        lit = 1f;
        invalidate();
    }

    public boolean isLit() {
        return burning;
    }

    /** Lit already, nothing to see happening. */
    public void setLit(boolean on) {
        stop(lighting);
        lighting = null;
        burning = on;
        lit = on ? 1f : 0f;
        if (on) wake(); else still();
        invalidate();
    }

    /** The flame comes up. */
    public void light() {
        if (burning) return;
        burning = true;
        smoke = 1f;
        grow(1f, 500, Motion.SPRING);
        wake();
    }

    /** It goes out, with a little smoke. */
    public void snuff() {
        if (!burning) return;
        burning = false;
        still();
        grow(0f, 180, Motion.LEAVE);
        if (!Motion.enabled()) return;
        stop(smoking);
        smoking = ValueAnimator.ofFloat(0f, 1f);
        smoking.setDuration(1400);
        smoking.addUpdateListener(x -> {
            smoke = (float) x.getAnimatedValue();
            invalidate();
        });
        smoking.start();
    }

    private void grow(float to, long ms, @NonNull android.view.animation.Interpolator curve) {
        stop(lighting);
        lighting = null;
        if (!Motion.enabled()) {
            lit = to;
            invalidate();
            return;
        }
        lighting = ValueAnimator.ofFloat(lit, to);
        lighting.setDuration(ms);
        lighting.setInterpolator(curve);
        lighting.addUpdateListener(x -> {
            lit = (float) x.getAnimatedValue();
            invalidate();
        });
        lighting.start();
    }

    /** How much wax is left, in dp. */
    public void setWax(float height, boolean animate) {
        stop(melting);
        melting = null;
        if (!animate || !Motion.enabled()) {
            tall = height;
            invalidate();
            return;
        }
        melting = ValueAnimator.ofFloat(tall, height);
        melting.setDuration(500);
        melting.setInterpolator(MOVE);
        melting.addUpdateListener(x -> {
            tall = (float) x.getAnimatedValue();
            invalidate();
        });
        melting.start();
        wake();
    }

    // ── The flame ────────────────────────────────────────────────────────────

    /** Something happened: it moves again for a while. */
    public void wake() {
        removeCallbacks(rest);
        if (!burning || !Motion.enabled() || !isAttachedToWindow() || !hasWindowFocus() || !isShown()) return;
        postDelayed(rest, REST_AFTER_MS);
        if (flicker != null) return;
        flicker = ValueAnimator.ofFloat(0f, 1f);
        flicker.setDuration(FLICKER_MS);
        flicker.setRepeatCount(ValueAnimator.INFINITE);
        flicker.setInterpolator(new LinearInterpolator());
        flicker.addUpdateListener(x -> {
            turn = (float) x.getAnimatedValue();
            invalidate();
        });
        flicker.start();
    }

    private void still() {
        removeCallbacks(rest);
        stop(flicker);
        flicker = null;
    }

    private static void stop(@Nullable ValueAnimator a) {
        if (a != null) a.cancel();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) wake(); else still();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) wake(); else still();
    }

    @Override
    protected void onDetachedFromWindow() {
        still();
        stop(lighting);
        stop(melting);
        stop(smoking);
        smoke = 1f;
        lit = burning ? 1f : 0f;
        super.onDetachedFromWindow();
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (alone) {
            flame(c, w / 2, h, w / 20f);
            return;
        }
        // In the drawing the wax is 26 wide, the plate 48, the flame 20
        float u = w / 48f, x = w / 2, base = h - 7 * u, top = base - tall * dp;
        if (waxLight == null || shaded != top) {
            shaded = top;
            waxLight = new LinearGradient(0, top, 0, base, new int[]{0xFFFFDDA8, 0xFFF4E3C8, 0xFFD9C7AC},
                    new float[]{0f, Math.min(.9f, 16 * u / Math.max(1f, base - top)), 1f}, Shader.TileMode.CLAMP);
        }
        if (plate == null) plate = new LinearGradient(0, h - 9 * u, 0, h, 0xFFC98842, 0xFF8A5424, Shader.TileMode.CLAMP);
        if (smoke < 1f) {
            float s = smoke < .3f ? smoke / .3f : 1f - (smoke - .3f) / .7f, y = top - (8 + 36 * smoke) * dp, long_ = (16 + 40 * smoke) * dp;
            fill.setColor(0xFF000000);
            fill.setShader(new LinearGradient(0, y - long_, 0, y, 0x00DCD6E2, 0x66DCD6E2, Shader.TileMode.CLAMP));
            fill.setAlpha(Math.round(255 * Math.max(0f, s)));
            c.drawRoundRect(x - 3 * dp, y - long_, x + 3 * dp, y, 3 * dp, 3 * dp, fill);
            fill.setShader(null);
        }
        if (lit > 0f) {
            c.save();
            c.scale(lit, lit, x, top);
            flame(c, x, top, u);
            c.restore();
        }
        fill.setColor(0xFF3A2A20);
        c.drawRoundRect(x - u, top - 7 * u, x + u, top + 2 * u, u, u, fill);
        wax.reset();
        float l = x - 13 * u, r = x + 13 * u, a = 7.3f * u, b = 5.2f * u, e = Math.min(3 * u, (base - top) / 2);
        wax.addRoundRect(l, top, r, base, new float[]{a, a, b, b, e, e, e, e}, Path.Direction.CW);
        fill.setColor(0xFF000000);
        fill.setShader(waxLight);
        c.drawPath(wax, fill);
        fill.setShader(null);
        fill.setColor(0xFFFFF1D8);
        c.drawRoundRect(l + 3 * u, top + 5 * u, l + 8 * u, top + 5 * u + Math.min(26 * u, (base - top) * .5f), 2.5f * u, 2.5f * u, fill);
        fill.setColor(0xFF000000);
        fill.setShader(plate);
        c.drawRoundRect(0, h - 9 * u, w, h, 5 * u, 4 * u, fill);
        fill.setShader(null);
    }

    /** The flame standing on {@code x, bottom}; {@code k} is one unit of its 20 by 38 drawing. */
    private void flame(@NonNull Canvas c, float x, float bottom, float k) {
        int i = 0;
        while (i < ROUND.length - 2 && turn > ROUND[i + 1][0]) i++;
        float[] from = ROUND[i], to = ROUND[i + 1];
        float p = Math.max(0f, Math.min(1f, (turn - from[0]) / (to[0] - from[0])));
        p = p * p * (3 - 2 * p);
        c.save();
        c.translate(x - 10 * k, bottom - 38 * k);
        c.scale(k, k, 0, 0);
        c.rotate(from[3] + (to[3] - from[3]) * p, 10, 35);
        c.scale(from[1] + (to[1] - from[1]) * p, from[2] + (to[2] - from[2]) * p, 10, 35);
        fill.setColor(0xFF000000);
        fill.setShader(fire);
        c.drawPath(FLAME, fill);
        fill.setShader(null);
        fill.setColor(0xFFFFF3D2);
        c.drawPath(HEART, fill);
        c.restore();
    }
}
