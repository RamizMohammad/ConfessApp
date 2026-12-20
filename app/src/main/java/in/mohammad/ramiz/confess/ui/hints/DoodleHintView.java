package in.mohammad.ramiz.confess.ui.hints;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import in.mohammad.ramiz.confess.R;

/**
 * One hint over the real screen: the page dims except a clean cut-out around the new thing, a thin
 * amber ring traces itself around it with a soft pulse, and a slim arrow draws from a small card
 * (title in Newsreader italic, a line in Manrope, "1 of 3 · Next") to the ring. For a gesture
 * (swipe right) there's no cut-out: a ring rides a slim arrow across, again and again.
 * A tap anywhere moves on; "Skip" ends them all.
 */
@SuppressLint("ViewConstructor")
final class DoodleHintView extends View {

    interface Listener {
        void onNext();
        void onSkip();
    }

    private final float dp;
    private final int muted;
    private final Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tip = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cardEdge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint finger = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint metaPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint actionPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint skipPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    private final Path hole = new Path();
    private final Path ring = new Path();
    private final Path arrow = new Path();
    private final Path head = new Path();
    private final Path seg = new Path();
    private final Path cut = new Path();
    private final RectF target = new RectF();
    private final RectF pulseBox = new RectF();
    private final RectF card = new RectF();
    private final RectF skipBox = new RectF();
    private final float[] pos = new float[2];
    private float ringR;
    private boolean round;

    @Nullable private StaticLayout title, body;
    private String counter = "", action = "";
    private final String skip, next, done;
    private boolean gesture;
    private float cardSlide;
    @NonNull private final Listener listener;

    private float fade, ringP, arrowP, cardP, pulse, swipe;
    @Nullable private ValueAnimator intro, loop;

    DoodleHintView(@NonNull Context c, @NonNull Listener listener) {
        super(c);
        this.listener = listener;
        dp = getResources().getDisplayMetrics().density;
        float sp = getResources().getDisplayMetrics().scaledDensity;
        int amber = ContextCompat.getColor(c, R.color.amber);
        muted = ContextCompat.getColor(c, R.color.text_muted);
        Typeface serif = ResourcesCompat.getFont(c, R.font.newsreader_italic);
        Typeface sans = ResourcesCompat.getFont(c, R.font.manrope_medium);
        Typeface sansBold = ResourcesCompat.getFont(c, R.font.manrope_bold);

        scrim.setColor(Color.BLACK);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeWidth(1.75f * dp);
        line.setColor(amber);
        line.setShadowLayer(5f * dp, 0f, 0f, (amber & 0x00FFFFFF) | 0x80000000);
        halo.setStyle(Paint.Style.STROKE);
        halo.setStrokeWidth(1.25f * dp);
        halo.setColor(amber);
        tip.setStyle(Paint.Style.FILL);
        tip.setColor(amber);
        cardFill.setColor(ContextCompat.getColor(c, R.color.surface_raised));
        cardFill.setShadowLayer(18f * dp, 0f, 6f * dp, 0x99000000);
        cardEdge.setStyle(Paint.Style.STROKE);
        cardEdge.setStrokeWidth(Math.max(1f, dp));
        cardEdge.setColor(amber);
        finger.setColor(0xFFF5EFE6);

        titlePaint.setTypeface(serif);
        titlePaint.setTextSize(22f * sp);
        titlePaint.setColor(ContextCompat.getColor(c, R.color.text_primary));
        bodyPaint.setTypeface(sans);
        bodyPaint.setTextSize(14f * sp);
        bodyPaint.setColor(ContextCompat.getColor(c, R.color.text_secondary));
        metaPaint.setTypeface(sans);
        metaPaint.setTextSize(12f * sp);
        metaPaint.setColor(muted);
        actionPaint.setTypeface(sansBold);
        actionPaint.setTextSize(13.5f * sp);
        actionPaint.setColor(amber);
        skipPaint.setTypeface(sansBold);
        skipPaint.setTextSize(13.5f * sp);
        skipPaint.setColor(0xCCF5EFE6);

        skip = c.getString(R.string.hint_skip);
        next = c.getString(R.string.hint_next);
        done = c.getString(R.string.hint_done);
        setLayerType(LAYER_TYPE_HARDWARE, null);
        setClickable(true);
        setFocusable(true);
    }

    /**
     * Show a hint. {@code where}: the thing in this view's coordinates (null = the swipe gesture).
     * {@code words}: "Title\nOne line about it".
     */
    void show(@Nullable RectF where, boolean round, @NonNull CharSequence words, int index, int count) {
        if (getWidth() == 0) {
            post(() -> show(where, round, words, index, count));
            return;
        }
        this.gesture = where == null;
        this.round = round;
        counter = count > 1 ? getContext().getString(R.string.hint_counter, index + 1, count) : "";
        action = index + 1 >= count ? done : next;
        setContentDescription(words);

        String all = words.toString();
        int nl = all.indexOf('\n');
        String t = nl >= 0 ? all.substring(0, nl) : all;
        String bd = nl >= 0 ? all.substring(nl + 1) : "";
        float w = getWidth(), h = getHeight();
        float pad = 18 * dp;
        int cw = Math.round(Math.min(w - 32 * dp, 300 * dp));
        int inner = Math.round(cw - 2 * pad);
        title = StaticLayout.Builder.obtain(t, 0, t.length(), titlePaint, inner)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
        body = bd.isEmpty() ? null : StaticLayout.Builder.obtain(bd, 0, bd.length(), bodyPaint, inner)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f * dp, 1f).build();
        float ch = pad + title.getHeight() + (body != null ? 6 * dp + body.getHeight() : 0)
                + 16 * dp + (-metaPaint.ascent() + metaPaint.descent()) + pad;

        hole.reset();
        ring.reset();
        arrow.reset();
        head.reset();

        if (gesture) {
            float y = h * 0.5f;
            float x0 = 28 * dp, x1 = Math.min(w * 0.68f, x0 + 240 * dp);
            arrow.moveTo(x0, y);
            arrow.cubicTo(x0 + (x1 - x0) * 0.35f, y - 10 * dp, x0 + (x1 - x0) * 0.7f, y - 10 * dp, x1, y);
            arrowHead(x1, y, (float) Math.atan2(10 * dp, (x1 - x0) * 0.3f));
            float left = (w - cw) / 2f;
            card.set(left, y - 56 * dp - ch, left + cw, y - 56 * dp);
            cardSlide = 10 * dp;
        } else {
            float p = 8 * dp;
            target.set(where.left - p, where.top - p, where.right + p, where.bottom + p);
            if (round) {
                float r = Math.max(target.width(), target.height()) / 2f;
                target.set(target.centerX() - r, target.centerY() - r, target.centerX() + r, target.centerY() + r);
                ringR = r;
                hole.addCircle(target.centerX(), target.centerY(), r, Path.Direction.CW);
                ring.addCircle(target.centerX(), target.centerY(), r + 3 * dp, Path.Direction.CW);
            } else {
                ringR = Math.min(20 * dp, Math.min(target.width(), target.height()) / 2f);
                hole.addRoundRect(target, ringR, ringR, Path.Direction.CW);
                RectF o = new RectF(target);
                o.inset(-3 * dp, -3 * dp);
                ring.addRoundRect(o, ringR + 3 * dp, ringR + 3 * dp, Path.Direction.CW);
            }

            // The card goes where there's more room, close to the thing
            boolean below = target.centerY() < h * 0.5f;
            float gap = 56 * dp;
            float left = Math.max(16 * dp, Math.min(w - cw - 16 * dp, target.centerX() - cw / 2f));
            float top = below ? target.bottom + gap : target.top - gap - ch;
            top = Math.max(64 * dp, Math.min(h - ch - 64 * dp, top));
            card.set(left, top, left + cw, top + ch);
            cardSlide = below ? 10 * dp : -10 * dp;

            // A slim arrow from the card's edge to the ring, with a gentle bend
            float sx = Math.max(card.left + 28 * dp, Math.min(card.right - 28 * dp, target.centerX()));
            float sy = below ? card.top - 6 * dp : card.bottom + 6 * dp;
            float ex = target.centerX();
            float ey = below ? target.bottom + 9 * dp : target.top - 9 * dp;
            float bend = (sx <= ex ? -1f : 1f) * Math.min(28 * dp, Math.abs(ey - sy) * 0.5f);
            if (Math.abs(sx - ex) < 4 * dp) bend = 18 * dp;
            float c1x = sx + bend, c1y = sy + (ey - sy) * 0.4f;
            arrow.moveTo(sx, sy);
            arrow.quadTo(c1x, c1y, ex, ey);
            arrowHead(ex, ey, (float) Math.atan2(ey - c1y, ex - c1x));
        }
        start();
    }

    /** A small filled tip. */
    private void arrowHead(float x, float y, float angle) {
        float len = 8.5f * dp, wide = 0.48f;
        head.moveTo(x, y);
        head.lineTo(x - (float) Math.cos(angle - wide) * len, y - (float) Math.sin(angle - wide) * len);
        head.lineTo(x - (float) Math.cos(angle + wide) * len, y - (float) Math.sin(angle + wide) * len);
        head.close();
    }

    private void start() {
        stopAnims();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            fade = ringP = arrowP = cardP = 1f;
            invalidate();
            return;
        }
        float from = fade;
        ringP = arrowP = cardP = 0f;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(900);
        a.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        a.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue();
            fade = Math.min(1f, from + t * 2.5f);
            ringP = Math.min(1f, t / 0.55f);
            cardP = Math.max(0f, Math.min(1f, (t - 0.15f) / 0.45f));
            arrowP = Math.max(0f, Math.min(1f, (t - 0.4f) / 0.6f));
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (intro == x) loop();
            }
        });
        intro = a;
        a.start();
    }

    /** After it's drawn: a soft pulse round the ring, or the swipe moving across. */
    private void loop() {
        ValueAnimator l = ValueAnimator.ofFloat(0f, 1f);
        l.setDuration(gesture ? 1600 : 1800);
        l.setRepeatCount(ValueAnimator.INFINITE);
        l.setInterpolator(new DecelerateInterpolator());
        l.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue();
            if (gesture) swipe = t; else pulse = t;
            invalidate();
        });
        loop = l;
        l.start();
    }

    private void stopAnims() {
        if (intro != null) {
            ValueAnimator d = intro;
            intro = null;
            d.cancel();
        }
        if (loop != null) {
            loop.cancel();
            loop = null;
        }
        pulse = swipe = 0f;
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnims();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float w = getWidth(), h = getHeight();
        scrim.setAlpha(Math.round(0xB8 * fade));
        if (!hole.isEmpty()) {
            cut.reset();
            cut.addRect(0, 0, w, h, Path.Direction.CW);
            cut.op(hole, Path.Op.DIFFERENCE);
            c.drawPath(cut, scrim);
        } else {
            c.drawRect(0, 0, w, h, scrim);
        }

        // The ring, tracing itself; then a soft pulse widening out of it
        if (!ring.isEmpty()) {
            partial(c, ring, ringP);
            if (pulse > 0f) {
                float grow = 2 * dp + pulse * 12 * dp;
                halo.setAlpha(Math.round(0x8C * (1f - pulse)));
                if (round) {
                    c.drawCircle(target.centerX(), target.centerY(), ringR + 3 * dp + grow, halo);
                } else {
                    pulseBox.set(target);
                    pulseBox.inset(-3 * dp - grow, -3 * dp - grow);
                    float r = ringR + 3 * dp + grow;
                    c.drawRoundRect(pulseBox, r, r, halo);
                }
            }
        }

        // The arrow
        if (gesture) {
            float t = swipe > 0f ? swipe : arrowP;
            float drawn = Math.min(1f, t * 1.25f);
            partial(c, arrow, drawn);
            float gone = Math.max(0f, 1f - Math.max(0f, t - 0.8f) / 0.2f);
            if (drawn >= 1f) {
                tip.setAlpha(Math.round(255 * gone));
                c.drawPath(head, tip);
            }
            PathMeasure pm = new PathMeasure(arrow, false);
            pm.getPosTan(pm.getLength() * drawn, pos, null);
            float fa = gone * fade;
            finger.setAlpha(Math.round(0x40 * fa));
            c.drawCircle(pos[0], pos[1], 16 * dp, finger);
            finger.setAlpha(Math.round(0xE6 * fa));
            c.drawCircle(pos[0], pos[1], 7 * dp, finger);
        } else if (arrowP > 0f) {
            partial(c, arrow, arrowP);
            if (arrowP >= 1f) {
                tip.setAlpha(255);
                c.drawPath(head, tip);
            }
        }

        // The card
        if (cardP > 0f && title != null) {
            c.save();
            c.translate(0f, cardSlide * (1f - cardP));
            int a = Math.round(255 * cardP);
            cardFill.setAlpha(a);
            cardEdge.setAlpha(Math.round(0x47 * cardP));
            float r = 20 * dp;
            c.drawRoundRect(card, r, r, cardFill);
            c.drawRoundRect(card, r, r, cardEdge);
            float pad = 18 * dp;
            c.translate(card.left + pad, card.top + pad);
            titlePaint.setAlpha(a);
            title.draw(c);
            float y = title.getHeight();
            if (body != null) {
                c.translate(0f, y + 6 * dp);
                bodyPaint.setAlpha(a);
                body.draw(c);
                y = body.getHeight();
            }
            c.translate(0f, y + 16 * dp);
            float base = -metaPaint.ascent();
            metaPaint.setAlpha(a);
            if (!counter.isEmpty()) c.drawText(counter, 0f, base, metaPaint);
            actionPaint.setAlpha(a);
            float aw = actionPaint.measureText(action);
            c.drawText(action, card.width() - 2 * pad - aw, base, actionPaint);
            c.restore();
        }

        // Skip, top right
        float sw = skipPaint.measureText(skip);
        float sy = 56 * dp;
        skipBox.set(w - sw - 44 * dp, sy - 30 * dp, w - 4 * dp, sy + 14 * dp);
        skipPaint.setAlpha(Math.round(0xCC * fade));
        c.drawText(skip, w - sw - 24 * dp, sy, skipPaint);
    }

    private void partial(@NonNull Canvas c, @NonNull Path p, float progress) {
        if (progress <= 0f) return;
        if (progress >= 1f) {
            c.drawPath(p, line);
            return;
        }
        PathMeasure pm = new PathMeasure(p, false);
        seg.reset();
        pm.getSegment(0f, pm.getLength() * progress, seg, true);
        c.drawPath(seg, line);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            if (skipBox.contains(e.getX(), e.getY())) listener.onSkip();
            else listener.onNext();
        }
        return true;                                                    // the screen below waits
    }

    @Override
    public boolean performClick() {
        super.performClick();
        listener.onNext();
        return true;
    }
}
