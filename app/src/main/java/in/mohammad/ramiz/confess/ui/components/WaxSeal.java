package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.R;

/**
 * The Confess wax seal. It is the sun in {@link DuskView}, and it closes the card of someone who
 * put a password on it: pressed on ({@link #press}), and broken when they come back ({@link #crack}).
 */
public class WaxSeal extends View {

    /** Light, wax and edge: high in the sky, and on a card. */
    public static final int[] SUN = {0xFFFCE0AE, 0xFFF0A858, 0xFFC9762F}, WAX = {0xFFFFE3B0, 0xFFEE9F4B, 0xFFB9621F};
    private static final int STAMP = 0xFF5A2A12;
    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG), LINE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path EDGE = new Path();

    static {
        LINE.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 72; i++) {
            double an = Math.PI * 2 * i / 72, r = 1 + .042 * Math.sin(an * 9 + .6) + .02 * Math.sin(an * 4);
            float x = (float) (r * Math.cos(an)), y = (float) (r * Math.sin(an));
            if (i == 0) EDGE.moveTo(x, y); else EDGE.lineTo(x, y);
        }
        EDGE.close();
    }

    /** One seal, its middle at {@code x, y}. Main thread only (one set of paints). */
    static void draw(@NonNull Canvas c, float x, float y, float r, float alpha, @NonNull int[] tone) {
        if (alpha <= 0f || r <= 0f) return;
        int a = Math.round(255 * Math.min(1f, alpha));
        c.save();
        c.translate(x, y);
        c.scale(r, r, 0, 0);
        FILL.setColor(STAMP);
        FILL.setShader(new RadialGradient(-.35f, -.43f, 1.85f, new int[]{BannerScenes.alphaOf(tone[0], a),
                BannerScenes.alphaOf(tone[1], a), BannerScenes.alphaOf(tone[2], a)}, new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
        c.drawPath(EDGE, FILL);
        FILL.setShader(null);
        LINE.setStrokeWidth(.035f);
        LINE.setColor(BannerScenes.alphaOf(tone[0], Math.round(a * .75f)));
        c.drawCircle(0, 0, .78f, LINE);
        if (BannerScenes.letterC != null) {
            float z = .0045f;
            c.scale(z, z, 0, 0);
            c.translate(-96, -105);
            FILL.setColor(BannerScenes.alphaOf(STAMP, a));
            c.drawPath(BannerScenes.letterC, FILL);
        }
        c.restore();
    }

    /** The Confess letter, needed before the first seal is drawn. */
    static void prepare(@NonNull Context c) {
        if (BannerScenes.letterC == null) BannerScenes.letterC = BannerScenes.outline(c.getString(R.string.path_logo_c));
    }

    /** Down onto the paper, and falling off it. */
    private static final PathInterpolator DOWN = new PathInterpolator(.3f, 0f, .2f, 1f), FALL = new PathInterpolator(.4f, 0f, .8f, .6f);

    private final Path left = new Path(), right = new Path();
    @Nullable private ValueAnimator run;
    /** 0 up in the air, 1 on the paper; then 0 whole, 1 in two pieces and gone. */
    private float on = 1f, broken;

    public WaxSeal(@NonNull Context c) {
        this(c, null);
    }

    public WaxSeal(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        prepare(c);
    }

    public void set(boolean there) {
        stop();
        on = there ? 1f : 0f;
        broken = 0f;
        invalidate();
    }

    /** Pressed onto the paper; {@code touched} when it lands. */
    public void press(@NonNull Runnable touched) {
        stop();
        broken = 0f;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            set(true);
            touched.run();
            return;
        }
        play(340, DOWN, v -> on = v, touched);
    }

    /** Broken in two; {@code open} once the pieces are gone. */
    public void crack(@NonNull Runnable open) {
        stop();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            set(false);
            open.run();
            return;
        }
        play(550, FALL, v -> broken = v, open);
    }

    private interface Step {
        void at(float v);
    }

    private void play(long ms, @NonNull PathInterpolator curve, @NonNull Step step, @NonNull Runnable end) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ms);
        a.setInterpolator(curve);
        a.addUpdateListener(x -> {
            step.at((float) x.getAnimatedValue());
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(@NonNull android.animation.Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(@NonNull android.animation.Animator x) {
                if (!cancelled) end.run();
            }
        });
        run = a;
        a.start();
    }

    private void stop() {
        if (run != null) run.cancel();
        run = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        // Where it breaks: a jagged line down the middle (in seals, from its own middle).
        float[] x = {.16f, -.12f, .16f, -.2f, 0f}, y = {-1.4f, -.4f, .04f, .52f, 1.4f};
        left.reset();
        right.reset();
        left.moveTo(-1.6f, -1.4f);
        right.moveTo(1.6f, -1.4f);
        for (int i = 0; i < x.length; i++) {
            left.lineTo(x[i], y[i]);
            right.lineTo(x[i], y[i]);
        }
        left.lineTo(-1.6f, 1.4f);
        right.lineTo(1.6f, 1.4f);
        left.close();
        right.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (on <= 0f || broken >= 1f) return;
        float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy) * .9f;
        int[] tone = WAX;
        if (broken <= 0f) {
            float s = 2.1f - 1.1f * on;
            c.save();
            c.translate(cx, cy);
            c.rotate(-8 - 16 * (1f - on));
            c.scale(s, s, 0, 0);
            draw(c, 0, 0, r, Math.min(1f, on * 2.8f), tone);
            c.restore();
            return;
        }
        float gone = 1f - Math.max(0f, (broken - .45f) / .55f);
        piece(c, left, cx - 22 * r / 24 * broken, cy + 70 * r / 24 * broken, -8 - 50 * broken, r, gone, tone);
        piece(c, right, cx + 26 * r / 24 * broken, cy + 78 * r / 24 * broken, -8 + 44 * broken, r, gone, tone);
    }

    private void piece(@NonNull Canvas c, @NonNull Path half, float x, float y, float turn, float r, float alpha, @NonNull int[] tone) {
        c.save();
        c.translate(x, y);
        c.rotate(turn);
        c.save();
        c.scale(r, r, 0, 0);
        c.clipPath(half);
        c.scale(1 / r, 1 / r, 0, 0);
        draw(c, 0, 0, r, alpha, tone);
        c.restore();
        c.restore();
    }
}
