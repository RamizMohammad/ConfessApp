package in.mohammad.ramiz.confess.ui.components;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;

/**
 * Letting go: the paper card someone wrote on folds into an envelope, the flap closes, the wax seal
 * lands. Then it waits, floating, for the server, and only flies away when their words are really out
 * ({@link #fly}). If they aren't, everything runs backwards and the card is where it was
 * ({@link #giveBack}): no words are ever lost in it.
 *
 * Joining uses it too: the card of who they are here goes in, and it stays there, closed, until the
 * light comes out of its seal ({@link #done}).
 *
 * All of it is one drawing at a moment in time ({@link Art#frame}), so it can stop or turn around at
 * any point. It covers the whole writing page and takes its touches while it plays.
 */
public class LettingGoView extends View {

    /** The closing, in ms at normal speed; and when the seal touches the paper. */
    private static final float CLOSED = 2050f, SEALED = 1860f;

    @Nullable private Art art;
    @Nullable private ValueAnimator run, wait;
    private float t, bob, fly, speed = 1f;
    private boolean closed, sealFelt, stays;
    /** The seal that was pressed: its middle and radius on this screen, and what it looks like (null = wax lands from above). */
    @Nullable private float[] pressed;
    @Nullable private android.graphics.Bitmap stamp;
    @Nullable private Runnable onSeal, onGone, onWaiting;

    public LettingGoView(@NonNull Context c) {
        this(c, null);
    }

    public LettingGoView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        if (BannerScenes.letterC == null) BannerScenes.letterC = BannerScenes.outline(c.getString(R.string.path_logo_c));
        setClickable(true);
    }

    /** The next envelope is closed with this seal: it leaves its place and flies onto the flap. Call it before {@link #take}. */
    public void with(@NonNull View seal) {
        int[] me = new int[2], it = new int[2];
        getLocationInWindow(me);
        seal.getLocationInWindow(it);
        pressed = new float[]{it[0] - me[0] + seal.getWidth() / 2f, it[1] - me[1] + seal.getHeight() / 2f, seal.getWidth() / 2f};
        android.graphics.drawable.Drawable d = ContextCompat.getDrawable(getContext(), R.drawable.seal);
        int px = Math.max(1, Math.round(seal.getWidth() * 1.25f));
        stamp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888);
        if (d == null) return;
        d.setBounds(0, 0, px, px);
        d.draw(new Canvas(stamp));
    }

    /**
     * Take {@code card} (a view on the same screen) and close the envelope over it.
     *
     * @param brisk     shorter: they've already seen it today
     * @param sealed    the seal has just landed
     * @param waiting   it has been closed for a moment and still waits for an answer
     */
    public void take(@NonNull View card, boolean brisk, @NonNull Runnable sealed, @NonNull Runnable waiting) {
        stop();
        int[] me = new int[2], it = new int[2];
        getLocationInWindow(me);
        card.getLocationInWindow(it);
        Art a = new Art(getWidth(), getHeight(), getResources().getDisplayMetrics().density);
        a.paper = ContextCompat.getColor(getContext(), R.color.paper);
        a.wax = ContextCompat.getColor(getContext(), R.color.amber);
        a.cardL = it[0] - me[0];
        a.cardT = it[1] - me[1];
        a.cardW = Math.max(1, card.getWidth());
        a.cardH = Math.max(1, Math.min(card.getHeight(), getHeight() - a.cardT));
        a.card = new RenderNode("letting-go");               // recorded, not a bitmap: a GIF on it may live on the GPU
        a.card.setPosition(0, 0, card.getWidth(), Math.max(1, Math.round(a.cardH)));
        RecordingCanvas rc = a.card.beginRecording();
        try {
            card.draw(rc);
        } finally {
            a.card.endRecording();
        }
        a.pressed = pressed;
        a.stamp = stamp;
        art = a;
        t = bob = fly = 0f;
        closed = sealFelt = stays = false;
        speed = brisk ? 1.6f : 1f;
        onSeal = sealed;
        onWaiting = waiting;
        onGone = null;
        setVisibility(VISIBLE);
        play(CLOSED, () -> {
            closed = true;
            if (onGone == null) floatAndWait();
            else if (stays) rest();
            else leave();
        });
    }

    /** Their words are out: fly away once it's closed, then {@code gone}. */
    public void fly(@NonNull Runnable gone) {
        onGone = gone;
        if (closed) leave();
    }

    /** Their words are in, and it stays where it is: {@code then} once it's closed. */
    public void done(@NonNull Runnable then) {
        stays = true;
        onGone = then;
        if (closed) rest();
    }

    /** Middle of the seal in this view's pixels, once something has been taken. */
    @NonNull
    public float[] sealAt() {
        Art a = art;
        return a == null ? new float[]{getWidth() / 2f, getHeight() * .6f} : new float[]{a.cx, a.by + a.fh * .93f + bob * 4 * a.dp};
    }

    private void rest() {
        onWaiting = null;
        if (wait != null) wait.cancel();
        Runnable then = onGone;
        onGone = null;
        if (then != null) then.run();
    }

    /** They aren't: open again and put the card back where it was, then {@code back}. */
    public void giveBack(@NonNull Runnable back) {
        onGone = onWaiting = null;
        if (wait != null) wait.cancel();
        closed = false;
        bob = 0f;
        speed = 1.9f;
        play(0f, () -> {
            setVisibility(INVISIBLE);
            art = null;
            back.run();
        });
    }

    private void play(float to, @NonNull Runnable done) {
        if (run != null) {
            run.removeAllListeners();
            run.cancel();
        }
        run = ValueAnimator.ofFloat(t, to);
        run.setDuration(Math.max(1, Math.round(Math.abs(to - t) / speed)));
        run.setInterpolator(new LinearInterpolator());       // every part has its own curve (Art)
        run.addUpdateListener(x -> {
            t = (float) x.getAnimatedValue();
            if (to > 0 && t >= SEALED && !sealFelt) {
                sealFelt = true;
                if (onSeal != null) onSeal.run();
            }
            invalidate();
        });
        run.addListener(end(done));
        run.start();
    }

    private void floatAndWait() {
        long from = android.os.SystemClock.uptimeMillis();
        wait = ValueAnimator.ofFloat(0f, 1f);
        wait.setDuration(2600);
        wait.setRepeatCount(ValueAnimator.INFINITE);
        wait.setInterpolator(new LinearInterpolator());
        wait.addUpdateListener(x -> {
            bob = (float) Math.sin(Math.PI * 2 * (float) x.getAnimatedValue());
            if (onWaiting != null && android.os.SystemClock.uptimeMillis() - from > 700) {
                Runnable w = onWaiting;
                onWaiting = null;
                w.run();
            }
            invalidate();
        });
        wait.start();
    }

    private void leave() {
        onWaiting = null;
        float bobFrom = bob;
        if (wait != null) wait.cancel();
        run = ValueAnimator.ofFloat(0f, 1f);
        run.setDuration(560);
        run.setInterpolator(new LinearInterpolator());
        run.addUpdateListener(x -> {
            fly = (float) x.getAnimatedValue();
            bob = bobFrom * (1f - fly);
            invalidate();
        });
        run.addListener(end(() -> {
            Runnable g = onGone;
            onGone = null;
            if (g != null) g.run();
        }));
        run.start();
    }

    @NonNull
    private static AnimatorListenerAdapter end(@NonNull Runnable done) {
        return new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator a) {
                if (!cancelled) done.run();
            }
        };
    }

    private void stop() {
        if (run != null) run.cancel();
        if (wait != null) wait.cancel();
        run = wait = null;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (art != null) art.frame(c, t, bob, fly);
    }

    /** The drawing. Sizes follow the screen; the envelope is drawn around its own middle. */
    private static final class Art {
        /** Where the paper card was, and how tall it was. */
        float cardL, cardT, cardW, cardH;
        RenderNode card;
        @Nullable float[] pressed;
        @Nullable android.graphics.Bitmap stamp;
        private final android.graphics.RectF spot = new android.graphics.RectF();
        private final Paint picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final float dp, cx, ew, eh, by, fh, sr;
        int paper = 0xFFEDE6DA, ink = 0xFF1B1A20, wax = 0xFFE8A04C, dusk = 0xFF6A4524;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Art(int w, int h, float dp) {
            this.dp = dp;
            cx = w / 2f;
            ew = Math.min(w * 0.6f, 280 * dp);
            eh = ew * 0.69f;
            by = h * 0.46f;
            fh = eh * 0.68f;
            sr = ew * 0.115f;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
        }

        /** One picture of it: {@code t} in milliseconds of the closing, then waiting and flying away. */
        void frame(Canvas c, float t, float bob, float fly) {
            float rise = out(seg(t, 0, 420)), away = smooth(seg(t, 420, 1160)), shut = smooth(seg(t, 1080, 1460));
            float f = (float) Math.pow(fly, 1.8), show = rise * (1f - seg(fly, 0.7f, 1f));
            float half = by + eh / 2, up = f * (half + eh * 0.3f);
            float y = half + (1f - rise) * 60 * dp + bob * 4 * dp - up;
            float open = (float) Math.cos(Math.PI * shut);          // 1: standing open behind the letter, -1: closed over it
            c.save();
            c.translate(cx, y);
            c.rotate(-9 * f);
            c.scale(1f - 0.62f * f, 1f - 0.62f * f, 0, 0);
            shadow(c, show * (1f - seg(fly, 0f, 0.35f)));
            inside(c, show);
            if (open > 0) flap(c, -open, show);
            c.restore();
            if (away < 1f && card != null) letter(c, t, away);
            c.save();
            c.translate(cx, y);
            c.rotate(-9 * f);
            c.scale(1f - 0.62f * f, 1f - 0.62f * f, 0, 0);
            pocket(c, show);
            if (open <= 0) flap(c, -open, show);
            if (pressed == null || stamp == null) seal(c, seg(t, 1700, 1960), show);
            else if (t >= 1820) stamped(c, 0, -eh / 2 + fh * 0.93f, sr / .46f / .94f, 0, seg(t, 1820, 1980), show);
            c.restore();
            if (pressed != null && stamp != null && t < 1820) carried(c, seg(t, 1120, 1820), y - eh / 2 + fh * 0.93f);
        }

        /** The seal on its way from where it was pressed: up over the envelope, and down onto the flap. */
        private void carried(Canvas c, float p, float toY) {
            float q = smooth(p), a = 1f - q, wide = sr / .46f / .94f, from = pressed[2] * 2;
            float over = Math.min(pressed[1], toY) - 72 * dp, up = (float) Math.sin(Math.PI * q);
            float x = a * a * pressed[0] + 2 * a * q * (pressed[0] + cx) / 2f + q * q * cx;
            float at = a * a * pressed[1] + 2 * a * q * over + q * q * toY;
            stamped(c, x, at, (from + (wide - from) * q) * (1f + .3f * up), -12 * up, 0f, 1f);
        }

        private void stamped(Canvas c, float x, float y, float wide, float turn, float press, float alpha) {
            if (alpha <= 0f) return;
            float s = wide / 2f * (1f - .09f * (float) Math.sin(Math.PI * press));
            c.save();
            c.translate(x, y);
            c.rotate(turn);
            spot.set(-s, -s, s, s);
            picture.setAlpha(Math.round(255 * alpha));
            c.drawBitmap(stamp, null, spot, picture);
            c.restore();
        }

        /** The card: lifts a little, folds shorter, then slides down into the pocket. */
        private void letter(Canvas c, float t, float away) {
            float s1 = ew * 0.86f / cardW, room = Math.max(cardW * 0.3f, by - cardT - 30 * dp);
            float first = cardH + (Math.min(cardH, room) - cardH) * smooth(seg(t, 40, 460));
            float tall = first + (Math.min(first, eh * 0.8f / s1) - first) * smooth(seg(t, 420, 860));
            float s = 1f + (s1 - 1f) * smooth(seg(t, 420, 980));
            float top = cardT - 14 * dp * out(seg(t, 0, 420)), end = by + eh * 0.12f;
            // Over the envelope first, then down into it
            float over = by - tall * s * 0.72f - 6 * dp, y = top + (over - top) * smooth(seg(t, 420, 820));
            y = y + (end - y) * smooth(seg(t, 760, 1160));
            float x = cardL + cardW / 2, r = 20 * dp;
            x = x + (cx - x) * away;
            c.save();
            c.translate(x, y);
            c.scale(s, s, 0, 0);
            path.reset();
            path.addRoundRect(-cardW / 2, 0, cardW / 2, tall, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(path);
            c.save();
            c.translate(-cardW / 2, 0);
            if (c.isHardwareAccelerated() && card.hasDisplayList()) c.drawRenderNode(card); else c.drawColor(paper);
            c.restore();
            float fold = Math.min(1f, (cardH - tall) / (24 * dp));
            if (fold > 0) {                                      // the lower part is folded back: a soft crease
                shade(new LinearGradient(0, tall - 34 * dp, 0, tall, BannerScenes.alphaOf(ink, 0), BannerScenes.alphaOf(ink, Math.round(46 * fold)), Shader.TileMode.CLAMP));
                c.drawRect(-cardW / 2, tall - 34 * dp, cardW / 2, tall, fill);
                fill.setShader(null);
            }
            c.restore();
            c.restore();
        }

        private void shadow(Canvas c, float show) {
            shade(new RadialGradient(0, 0, ew * 0.56f, new int[]{BannerScenes.alphaOf(0xFF000000, Math.round(120 * show)), BannerScenes.alphaOf(0xFF000000, Math.round(60 * show)), BannerScenes.alphaOf(0xFF000000, 0)},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.save();
            c.translate(0, eh * 0.52f);
            c.scale(1f, 0.16f, 0, 0);
            c.drawCircle(0, 0, ew * 0.56f, fill);
            c.restore();
            fill.setShader(null);
        }

        /** The inside, seen while it's open. */
        private void inside(Canvas c, float show) {
            shade(new LinearGradient(0, -eh / 2, 0, eh / 2, a1(BannerScenes.mix(paper, dusk, 0.42f), show), a1(BannerScenes.mix(paper, dusk, 0.24f), show), Shader.TileMode.CLAMP));
            c.drawRoundRect(-ew / 2, -eh / 2, ew / 2, eh / 2, 14 * dp, 14 * dp, fill);
            fill.setShader(null);
        }

        /** The front of the envelope: two sides, and the bottom folded up over them. */
        private void pocket(Canvas c, float show) {
            float l = -ew / 2, r = ew / 2, t = -eh / 2, b = eh / 2, m = eh * 0.08f, q = 14 * dp;
            int light = BannerScenes.mix(paper, 0xFFFFFFFF, 0.3f), low = BannerScenes.mix(paper, dusk, 0.14f);
            shade(new LinearGradient(0, t, 0, b, a1(light, show), a1(low, show), Shader.TileMode.CLAMP));
            path.reset();
            path.moveTo(l, t + q * 0.4f);
            path.lineTo(0, m);
            path.lineTo(r, t + q * 0.4f);
            path.lineTo(r, b - q);
            path.quadTo(r, b, r - q, b);
            path.lineTo(l + q, b);
            path.quadTo(l, b, l, b - q);
            path.close();
            c.drawPath(path, fill);
            shade(new LinearGradient(0, 0, 0, b, a1(BannerScenes.mix(light, paper, 0.4f), show), a1(BannerScenes.mix(low, dusk, 0.06f), show), Shader.TileMode.CLAMP));
            path.reset();
            path.moveTo(l + q * 0.35f, b - q * 0.35f);
            path.lineTo(-ew * 0.05f, -eh * 0.005f);
            path.quadTo(0, -eh * 0.045f, ew * 0.05f, -eh * 0.005f);
            path.lineTo(r - q * 0.35f, b - q * 0.35f);
            path.quadTo(r - q * 0.5f, b, r - q, b);
            path.lineTo(l + q, b);
            path.quadTo(l + q * 0.5f, b, l + q * 0.35f, b - q * 0.35f);
            path.close();
            c.drawPath(path, fill);
            fill.setShader(null);
            line.setStrokeWidth(1.2f * dp);
            line.setColor(a1(BannerScenes.mix(paper, dusk, 0.36f), show * 0.75f));
            c.drawLine(l + q * 0.35f, b - q * 0.35f, -ew * 0.05f, -eh * 0.005f, line);
            c.drawLine(r - q * 0.35f, b - q * 0.35f, ew * 0.05f, -eh * 0.005f, line);
        }

        /** The flap on its hinge. {@code s}: -1 standing open, 0 edge-on, 1 lying closed. */
        private void flap(Canvas c, float s, float show) {
            float l = -ew / 2, r = ew / 2, t = -eh / 2, tip = t + fh * s, q = 14 * dp;
            float edge = 1f - Math.abs(s);
            int near = BannerScenes.mix(BannerScenes.mix(paper, 0xFFFFFFFF, s > 0 ? 0.42f : 0.1f), dusk, 0.18f * edge + (s < 0 ? 0.08f : 0f)), far = BannerScenes.mix(near, dusk, s > 0 ? 0.07f : 0.1f);
            if (s > 0) {                                         // its shadow on the front
                fill.setColor(BannerScenes.alphaOf(ink, Math.round(26 * show * s)));
                triangle(l, r, t, tip + 5 * dp * s, q, s);
                c.drawPath(path, fill);
            }
            shade(new LinearGradient(0, t, 0, tip, a1(near, show), a1(far, show), Shader.TileMode.CLAMP));
            triangle(l, r, t, tip, q, s);
            c.drawPath(path, fill);
            fill.setShader(null);
            if (s > 0) {
                line.setStrokeWidth(1.2f * dp);
                line.setColor(a1(BannerScenes.mix(paper, dusk, 0.3f), show * 0.6f * s));
                c.drawLine(l + q * 0.2f, t + q * 0.7f * s, -ew * 0.055f, t + (tip - t) * 0.9f, line);
                c.drawLine(r - q * 0.2f, t + q * 0.7f * s, ew * 0.055f, t + (tip - t) * 0.9f, line);
            }
        }

        private void triangle(float l, float r, float t, float tip, float q, float s) {
            path.reset();
            path.moveTo(l + q, t);
            path.quadTo(l, t, l, t + q * 0.6f * s);
            path.lineTo(-ew * 0.055f, t + (tip - t) * 0.9f);
            path.quadTo(0, t + (tip - t) * 1.03f, ew * 0.055f, t + (tip - t) * 0.9f);
            path.lineTo(r, t + q * 0.6f * s);
            path.quadTo(r, t, r - q, t);
            path.close();
        }

        /** The wax lands: large and tilted, then pressed flat. */
        private void seal(Canvas c, float p, float show) {
            if (p <= 0) return;
            float land = p < 0.62f ? out(p / 0.62f) : 1f, press = p < 0.62f ? 0f : (float) Math.sin(Math.PI * (p - 0.62f) / 0.38f);
            float s = 1.75f - 0.75f * land - 0.07f * press, alpha = Math.min(1f, p * 3f) * show;
            c.save();
            c.translate(0, -eh / 2 + fh * 0.93f);
            c.rotate(-18 * (1f - land));
            c.scale(s, s, 0, 0);
            fill.setColor(BannerScenes.alphaOf(ink, Math.round(60 * alpha * land)));
            c.drawCircle(0, 2.4f * dp, sr * 1.02f, fill);
            path.reset();
            for (int i = 0; i <= 72; i++) {
                float an = (float) (Math.PI * 2 * i / 72), rr = sr * (1f + 0.045f * (float) Math.sin(an * 9 + 0.6f) + 0.02f * (float) Math.sin(an * 4));
                if (i == 0) path.moveTo(rr * (float) Math.cos(an), rr * (float) Math.sin(an));
                else path.lineTo(rr * (float) Math.cos(an), rr * (float) Math.sin(an));
            }
            path.close();
            shade(new RadialGradient(-sr * 0.35f, -sr * 0.4f, sr * 1.7f, new int[]{a1(BannerScenes.lighten(wax, 0.35f), alpha), a1(wax, alpha), a1(BannerScenes.mix(wax, 0xFF7A3A10, 0.5f), alpha)},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            fill.setShader(null);
            line.setStrokeWidth(sr * 0.045f);
            line.setColor(a1(BannerScenes.lighten(wax, 0.45f), alpha * 0.75f));
            c.drawCircle(0, 0, sr * 0.78f, line);
            if (BannerScenes.letterC != null) {
                float z = sr * 0.0047f;
                c.translate(-96 * z, -105 * z);
                c.scale(z, z, 0, 0);
                fill.setColor(a1(ink, alpha));
                c.drawPath(BannerScenes.letterC, fill);
            }
            c.restore();
        }

        /** Paint with a gradient. (A see-through colour left on the paint would fade the gradient too.) */
        private void shade(Shader s) {
            fill.setColor(0xFF000000);
            fill.setShader(s);
        }

        private int a1(int col, float alpha) {
            return BannerScenes.alphaOf(col, Math.round(255 * alpha));
        }

        private float seg(float t, float from, float to) {
            return Math.max(0f, Math.min(1f, (t - from) / (to - from)));
        }

        private float out(float x) {
            return 1f - (1f - x) * (1f - x) * (1f - x);
        }

        private float smooth(float x) {
            return x * x * (3f - 2f * x);
        }
    }
}
