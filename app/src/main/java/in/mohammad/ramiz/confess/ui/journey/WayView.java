package in.mohammad.ramiz.confess.ui.journey;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.util.Arrays;
import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.ui.components.HomeScene;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The Journey's way through the valley, in front of Home's scene: four stretches, a week each, with a lantern for every
 * day and a house at the end of the week. A lantern is lit when its day is done, today's breathes until it is, and the
 * house has its light on when all seven are. Letty stands at today's.
 *
 * A stretch is as wide as the screen; walking to another week ({@link #go}) only moves them. The ground is drawn once and
 * kept on the GPU, the lanterns lie over it. The drawing is 390 wide and 340 tall, for a status bar of 44 ({@link #setBar}).
 */
public final class WayView extends FrameLayout {

    static final int WEEKS = 4, DAYS = 7;
    /** Where the card below the scene starts, in the drawing. */
    static final float CARD = 314;
    private static final float WIDE = 390, TALL = 340, ALL = WIDE * WEEKS, FIRST = 34, APART = 53.5f;
    private static final long WALK_MS = 900, LIGHT_MS = 500, NEXT_MS = 110, POP_MS = 900, HOP_MS = 700, BREATH_MS = 2400, REST_MS = 30_000;
    private static final Interpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f), SWING = new PathInterpolator(.42f, 0f, .58f, 1f);
    private static final int UNLIT = 0xFF4A3A40, IRON = 0xFF140C12;

    private static final int LATER = 0, MISSED = 1, OPEN = 2, DONE = 3;

    /** Trees: x, width, height. Grass: x, y under the way, lean, height. The same valley every time. */
    private static final float[] TREES, GRASS;

    static {
        Random r = new Random(11);
        float[] t = new float[600];
        int n = 0;
        for (float x = -10; x < ALL + 20 && n < t.length - 3; x += 8 + r.nextFloat() * 13) {
            if (r.nextFloat() > .62f) continue;
            t[n++] = x;
            t[n++] = 5 + r.nextFloat() * 3;
            t[n++] = 15 + r.nextFloat() * 20;
        }
        TREES = Arrays.copyOf(t, n);
        GRASS = new float[190 * 4];
        for (int i = 0; i < GRASS.length; i += 4) {
            GRASS[i] = r.nextFloat() * ALL;
            GRASS[i + 1] = 18 + r.nextFloat() * 26;
            GRASS[i + 2] = (r.nextFloat() - .5f) * 4;
            GRASS[i + 3] = 3 + r.nextFloat() * 5;
        }
    }

    private final Ground[] ground = new Ground[WEEKS];
    private final Lamps[] lamps = new Lamps[WEEKS];
    private final ImageView letty;
    private final Paint foot = new Paint(), head = new Paint();
    private final float dp;
    private final int page;
    /** The valley behind it says how things outside look now. */
    @Nullable private HomeScene sky;

    private float bar = 44, sx = 1, sy = 1;
    /** Which stretch one stands in, between two while walking. */
    private float at;
    private float veil;

    private final int[] states = new int[WEEKS * DAYS];
    private final boolean[] full = new boolean[WEEKS];
    /** How much of each lantern's light is on: they're lit one after the other when the page opens. */
    private final float[] lit = new float[WEEKS * DAYS];
    private int day = 1, popping = -1;
    private boolean known, finished;
    private float pop = 1, breath = .5f;

    @Nullable private ValueAnimator walking, lighting, breathing, hopping;
    private final Runnable rest = this::still;

    public WayView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        page = ContextCompat.getColor(c, R.color.ink);
        setClipChildren(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        Arrays.fill(lit, 1f);
        for (int w = 0; w < WEEKS; w++) addView(ground[w] = new Ground(c, w), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        for (int w = 0; w < WEEKS; w++) addView(lamps[w] = new Lamps(c, w), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        letty = new ImageView(c);
        letty.setVisibility(INVISIBLE);
        addView(letty);
    }

    void setSky(@NonNull HomeScene s) {
        sky = s;
    }

    /** The hour, Super dark or my banner's colours may be others now. */
    void refresh() {
        for (Ground g : ground) g.invalidate();
        for (Lamps l : lamps) l.invalidate();
    }

    /** How tall the status bar is, in pixels. */
    void setBar(int px) {
        float to = px / dp;
        if (to == bar) return;
        bar = to;
        requestLayout();
        refresh();
    }

    /** One unit of the drawing upwards, as in {@link HomeScene}. */
    float unit(int width) {
        return Math.min(width / WIDE, 1.2f * dp);
    }

    /** From the top of this view to a height in the drawing. */
    float down(float y, int width) {
        return (bar - 44) * dp + y * unit(width);
    }

    // ── How the days stand ───────────────────────────────────────────────────

    private static int state(@Nullable String s) {
        return Journey.DONE.equals(s) ? DONE : Journey.OPEN.equals(s) ? OPEN : Journey.MISSED.equals(s) ? MISSED : LATER;
    }

    void set(@NonNull Journey j) {
        Arrays.fill(states, LATER);
        for (Journey.Week w : j.weeks) {
            for (Journey.Task t : w.tasks) if (t.day >= 1 && t.day <= states.length) states[t.day - 1] = state(t.state);
            if (w.week >= 1 && w.week <= WEEKS) full[w.week - 1] = w.bonusEarned;
        }
        finished = j.finished || j.today == null;
        day = finished ? states.length + 1 : Math.max(1, Math.min(states.length, j.today.day));
        known = true;
        letty.setImageResource(finished ? R.drawable.letty_pose_party : R.drawable.letty_pose_wave);
        letty();
        for (Lamps l : lamps) l.invalidate();
        wake();
    }

    /** The lanterns of this week are out until {@link #light}. */
    void putOut(int week) {
        for (int i = 0; i < DAYS; i++) lit[(week - 1) * DAYS + i] = 0f;
        letty.setAlpha(0f);
        lamps[week - 1].invalidate();
    }

    /** One after the other, then Letty is there. */
    void light(int week) {
        long all = NEXT_MS * (DAYS - 1) + LIGHT_MS;
        int first = (week - 1) * DAYS;
        if (lighting != null) lighting.cancel();
        if (!Motion.enabled()) {
            Arrays.fill(lit, 1f);
            letty.setAlpha(1f);
            lamps[week - 1].invalidate();
            return;
        }
        letty.animate().alpha(1f).setStartDelay(300).setDuration(300).start();
        ValueAnimator l = lighting = ValueAnimator.ofFloat(0f, all);
        l.setDuration(all);
        l.setInterpolator(new LinearInterpolator());
        l.addUpdateListener(v -> {
            float ms = (float) v.getAnimatedValue();
            for (int i = 0; i < DAYS; i++) lit[first + i] = part(ms, NEXT_MS * i, LIGHT_MS);
            lamps[week - 1].invalidate();
        });
        l.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                Arrays.fill(lit, 1f);
                lamps[week - 1].invalidate();
            }
        });
        l.start();
    }

    /** Today's is done: its light goes on in front of one's eyes, and Letty hops. Call {@link #set} first. */
    void celebrate() {
        if (!Motion.enabled() || !known || day > states.length) return;
        popping = day - 1;
        int week = popping / DAYS;
        if (hopping != null) hopping.cancel();
        float up = 14 * sy;
        float[] when = {0, .3f, .6f, .8f, 1}, rise = {0, -1, 0, -.28f, 0}, lean = {0, -5, 3, 0, 0};
        ValueAnimator h = hopping = ValueAnimator.ofFloat(0f, POP_MS);
        h.setDuration(POP_MS);
        h.setInterpolator(new LinearInterpolator());
        h.addUpdateListener(v -> {
            float ms = (float) v.getAnimatedValue(), t = Math.min(1f, ms / HOP_MS);
            pop = ms / POP_MS;
            letty.setTranslationY(up * along(when, rise, t));
            letty.setRotation(along(when, lean, t));
            lamps[week].invalidate();
        });
        h.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                pop = 1;
                popping = -1;
                letty.setTranslationY(0);
                letty.setRotation(0);
                lamps[week].invalidate();
            }
        });
        h.start();
    }

    // ── Walking ──────────────────────────────────────────────────────────────

    /** To a week, 1 to 4. */
    void go(int week, boolean animate) {
        float from = at, to = week - 1;
        if (walking != null) walking.cancel();
        if (!animate || !Motion.enabled() || from == to) {
            at = to;
            place();
            wake();
            return;
        }
        ValueAnimator w = walking = ValueAnimator.ofFloat(from, to);
        w.setDuration(WALK_MS);
        w.setInterpolator(MOVE);
        w.addUpdateListener(v -> {
            at = (float) v.getAnimatedValue();
            place();
        });
        w.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                wake();
            }
        });
        w.start();
    }

    private void place() {
        int wide = getWidth();
        for (int w = 0; w < WEEKS; w++) {
            float x = (w - at) * wide;
            boolean seen = Math.abs(w - at) < 1f;
            for (View v : new View[]{ground[w], lamps[w]}) {
                v.setTranslationX(x);
                int show = seen ? VISIBLE : INVISIBLE;
                if (v.getVisibility() != show) v.setVisibility(show);
            }
        }
        letty();
    }

    private void letty() {
        if (!known || getWidth() == 0) return;
        float wide = finished ? 62 : 46, x, y;
        if (finished) {
            x = WIDE * 3 + FIRST + APART * 3;
            y = way(x) - 50;
            x -= 26;
        } else {
            float lamp = lampX(day - 1);
            y = way(lamp) - 36;
            x = lamp + (lamp % WIDE < 300 ? 10 : -56);
        }
        int w = Math.round(wide * sx), h = Math.round(wide * .9f * sx);
        int top = Math.round(down(y, getWidth()));
        LayoutParams lp = (LayoutParams) letty.getLayoutParams();
        if (lp.width != w || lp.height != h || lp.topMargin != top) {
            lp = new LayoutParams(w, h, Gravity.LEFT | Gravity.TOP);
            lp.topMargin = top;
            letty.setLayoutParams(lp);
            letty.setPivotX(w / 2f);
            letty.setPivotY(h * .9f);
        }
        letty.setTranslationX(x * sx - at * getWidth());
        letty.setVisibility(VISIBLE);
    }

    /** The page has gone up over it: 0 = all to be seen … 1 = gone. */
    void setVeil(float much) {
        float to = Math.max(0f, Math.min(1f, much));
        if (to == veil) return;
        veil = to;
        invalidate();
    }

    // ── Today's light breathes ───────────────────────────────────────────────

    private void wake() {
        removeCallbacks(rest);
        boolean waits = known && day <= states.length && states[day - 1] == OPEN && Math.abs((day - 1) / DAYS - at) < 1f;
        if (!waits || !Motion.enabled() || !isAttachedToWindow() || !hasWindowFocus() || !isShown()) {
            still();
            return;
        }
        postDelayed(rest, REST_MS);
        if (breathing != null) return;
        int week = (day - 1) / DAYS;
        breathing = ValueAnimator.ofFloat(0f, 1f);
        breathing.setDuration(BREATH_MS);
        breathing.setRepeatCount(ValueAnimator.INFINITE);
        breathing.setInterpolator(new LinearInterpolator());
        breathing.addUpdateListener(v -> {
            breath = .5f - .5f * (float) Math.cos(2 * Math.PI * (float) v.getAnimatedValue());
            if (veil < 1f) lamps[week].invalidate();
        });
        breathing.start();
    }

    private void still() {
        removeCallbacks(rest);
        if (breathing != null) breathing.cancel();
        breathing = null;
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
        for (ValueAnimator a : new ValueAnimator[]{walking, lighting, hopping}) if (a != null) a.cancel();
        super.onDetachedFromWindow();
    }

    // ── The land ─────────────────────────────────────────────────────────────

    /** How high the way runs there, over all four stretches: it goes on without a step. */
    static float way(float x) {
        return 246 + 17 * (float) Math.sin(2 * Math.PI * (x + 30) / 390) + 5 * (float) Math.sin(2 * Math.PI * x / 195);
    }

    private static float land(float x) {
        return way(x) - 15 - 3 * (float) Math.sin(x / 21);
    }

    private static float lampX(int i) {
        return (i / DAYS) * WIDE + FIRST + APART * (i % DAYS);
    }

    private static float part(float ms, float from, float takes) {
        return Math.max(0f, Math.min(1f, (ms - from) / takes));
    }

    private static float along(float[] when, float[] what, float t) {
        for (int i = 1; i < when.length; i++) {
            if (t > when[i]) continue;
            return what[i - 1] + (what[i] - what[i - 1]) * SWING.getInterpolation((t - when[i - 1]) / (when[i] - when[i - 1]));
        }
        return what[what.length - 1];
    }

    private int dress(int color) {
        return sky == null ? color : sky.dress(color);
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        sx = w / WIDE;
        sy = unit(w);
        super.onMeasure(ws, MeasureSpec.makeMeasureSpec(Math.max(1, Math.round(down(TALL, w))), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        place();
        if (!changed) return;
        float end = b - t;
        foot.setShader(new LinearGradient(0, end - 70 * sy, 0, end, page & 0xFFFFFF, page | 0xFF000000, Shader.TileMode.CLAMP));
        head.setShader(new LinearGradient(0, 0, 0, (bar + 130) * dp, 0x850F0E13, 0x000F0E13, Shader.TileMode.CLAMP));
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        c.drawRect(0, 0, getWidth(), (bar + 130) * dp, head);          // behind the title and the weeks
        super.dispatchDraw(c);
        c.drawRect(0, getHeight() - 70 * sy, getWidth(), getHeight(), foot);
        if (veil > 0f) c.drawColor(ColorUtils.setAlphaComponent(page, Math.round(255 * veil)));
    }

    /** The ground of one week: trees, a house at its end, the way, the grass. */
    private final class Ground extends View {

        private final int week;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path trees = new Path(), hill = new Path(), walk = new Path(), edge = new Path();

        Ground(@NonNull Context c, int week) {
            super(c);
            this.week = week;
            setLayerType(LAYER_TYPE_HARDWARE, null);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            float from = week * WIDE - 12, to = from + WIDE + 24;
            for (int i = 0; i < TREES.length; i += 3) {
                float x = TREES[i], half = TREES[i + 1];
                if (x + half < from || x - half > to) continue;
                float y = land(x) + 3;
                trees.moveTo(x - half, y);
                trees.lineTo(x, y - TREES[i + 2]);
                trees.lineTo(x + half, y);
                trees.close();
            }
            hill.moveTo(from, TALL + 4);
            for (float x = from; x <= to; x += 6) {
                hill.lineTo(x, land(x));
                float y = way(x);
                if (x == from) {
                    walk.moveTo(x, y + 3);
                    edge.moveTo(x, y - 1.2f);
                } else {
                    walk.lineTo(x, y + 3);
                    edge.lineTo(x, y - 1.2f);
                }
            }
            hill.lineTo(to, TALL + 4);
            hill.close();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.translate(0, (bar - 44) * dp);
            c.scale(sx, sy);
            c.translate(-week * WIDE, 0);
            fill.setShader(null);
            int forest = sky == null ? 0xFF3A1F2A : sky.forest();          // trees and grass are of the same hour
            fill.setColor(dress(ColorUtils.blendARGB(forest, 0xFF0F0A10, .5f)));
            c.drawPath(trees, fill);
            // The house at the end of the week before looks in from the left, this week's from the right
            for (int w = Math.max(0, week - 1); w <= week; w++) house(c, houseX(w), houseY(w), 15);
            if (week == WEEKS - 1) house(c, ALL - 62, land(ALL - 62) + 2, 20);
            fill.setColor(0xFF000000);
            fill.setShader(new LinearGradient(0, 205, 0, TALL, new int[]{dress(ColorUtils.blendARGB(0xFF37202B, forest, .6f)), dress(ColorUtils.blendARGB(0xFF1F141D, forest, .18f)), dress(0xFF0F0E13)}, new float[]{0, .5f, 1},
                    Shader.TileMode.CLAMP));
            c.drawPath(hill, fill);
            line.setColor(0xFF000000);
            line.setShader(new LinearGradient(0, 222, 0, 275, dress(0xFF8A5B4A), dress(0xFF543541), Shader.TileMode.CLAMP));
            line.setStrokeWidth(9);
            c.drawPath(walk, line);
            line.setShader(null);
            line.setColor(ColorUtils.setAlphaComponent(dress(0xFFC08A6A), 102));
            line.setStrokeWidth(1);
            c.drawPath(edge, line);
            line.setColor(dress(0xFF5A3A44));
            for (int i = 0; i < GRASS.length; i += 4) {
                float x = GRASS[i];
                if (x < week * WIDE - 8 || x > (week + 1) * WIDE + 8) continue;
                float y = way(x) + GRASS[i + 1];
                c.drawLine(x, y, x + GRASS[i + 2], y - GRASS[i + 3], line);
            }
        }

        private void house(@NonNull Canvas c, float x, float y, float s) {
            float t = s * .62f;
            fill.setColor(dress(0xFF2A1824));
            c.drawRect(x - s / 2, y - t, x + s / 2, y + 8, fill);
            Path roof = new Path();
            roof.moveTo(x - s * .62f, y - t);
            roof.lineTo(x - s * .1f, y - t - s * .46f);
            roof.lineTo(x + s * .62f, y - t);
            roof.close();
            fill.setColor(dress(0xFF1C1019));
            c.drawPath(roof, fill);
        }
    }

    /** Just before the next week begins. */
    private static float houseX(int week) {
        return (week + 1) * WIDE - 9;
    }

    private static float houseY(int week) {
        return land(houseX(week)) + 2;
    }

    /** The lanterns of one week, and the light in its house. */
    private final class Lamps extends View {

        private final int week;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Shader glow = new RadialGradient(0, 0, 1, new int[]{0xD9FFD28A, 0x52F5A650, 0x00F5A650}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP);
        private final Path body = new Path(), glass = new Path(), ring = new Path();

        Lamps(@NonNull Context c, int week) {
            super(c);
            this.week = week;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            body.moveTo(-6.5f, -7);
            body.lineTo(6.5f, -7);
            body.lineTo(4.5f, 7);
            body.lineTo(-4.5f, 7);
            body.close();
            body.moveTo(-8, -7);
            body.lineTo(0, -13.5f);
            body.lineTo(8, -7);
            body.close();
            glass.moveTo(-4.6f, -5);
            glass.lineTo(4.6f, -5);
            glass.lineTo(3.1f, 5);
            glass.lineTo(-3.1f, 5);
            glass.close();
            ring.addArc(-2, -16.5f, 2, -12.5f, 180, 180);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            if (!known) return;
            c.translate(0, (bar - 44) * dp);
            c.scale(sx, sy);
            c.translate(-week * WIDE, 0);
            for (int w = Math.max(0, week - 1); w <= week; w++) if (full[w]) window(c, houseX(w), houseY(w), 15);
            if (week == WEEKS - 1 && full[0] && full[1] && full[2] && full[3]) window(c, ALL - 62, land(ALL - 62) + 2, 20);
            for (int i = week * DAYS; i < (week + 1) * DAYS; i++) lamp(c, i);
        }

        private void light(@NonNull Canvas c, float x, float y, float r, float alpha) {
            if (alpha <= 0f) return;
            c.save();
            c.translate(x, y);
            c.scale(r, r);
            fill.setColor(0xFF000000);
            fill.setShader(glow);
            fill.setAlpha(Math.round(255 * Math.min(1f, alpha)));
            c.drawCircle(0, 0, 1, fill);
            c.restore();
            fill.setShader(null);
        }

        private void window(@NonNull Canvas c, float x, float y, float s) {
            float t = s * .62f;
            light(c, x - s * .12f, y - t * .5f, s * 1.3f, .8f);
            fill.setColor(dress(0xFFFFD890));
            c.drawRect(x - s * .24f, y - t * .74f, x - s * .02f, y - t * .3f, fill);
            c.drawRect(x + s * .14f, y - t * .74f, x + s * .3f, y - t * .3f, fill);
        }

        private void lamp(@NonNull Canvas c, int i) {
            int s = states[i];
            boolean odd = i % 2 == 0, now = i == day - 1;             // day 1, 3, 5 … are a little taller and further back
            float x = lampX(i), y = way(x) + (odd ? -2 : 3), top = y - (odd ? 44 : 38), on = lit[i];
            float there = s == LATER ? .6f : s == MISSED ? .78f : 1f;
            boolean waits = now && s == OPEN;
            float shine = s == DONE ? 1f : waits ? .4f + .45f * breath : s == OPEN ? .07f : 0f, big = 1f;
            if (i == popping) {
                shine = Math.min(1f, pop / .45f);
                big = pop < .45f ? .3f + 1.6f * SWING.getInterpolation(pop / .45f) : 1.9f - .9f * SWING.getInterpolation((pop - .45f) / .55f);
            }
            light(c, x, top, 34 * big, shine * on);
            if (s == DONE) {
                fill.setColor(0xFFFFCB82);
                fill.setAlpha(Math.round(77 * on * (i == popping ? shine : 1f)));
                c.drawOval(x - 19, y - 2.5f, x + 19, y + 6.5f, fill);
            }
            int iron = ColorUtils.setAlphaComponent(dress(IRON), Math.round(255 * there));
            line.setColor(iron);
            line.setStrokeWidth(2.6f);
            c.drawLine(x, y + 1, x, top + 6, line);
            c.drawLine(x - 5, y + 1.5f, x + 5, y + 1.5f, line);
            c.save();
            c.translate(x, top);
            fill.setColor(iron);
            c.drawPath(body, fill);
            line.setStrokeWidth(1.4f);
            c.drawPath(ring, line);
            int pane = s == DONE ? 0xFFFFD890 : waits ? ColorUtils.blendARGB(0xFFB97A3E, 0xFFE8A455, breath) : s == OPEN ? 0xFF6B4A39 : s == MISSED ? 0xFF2A1E26 : UNLIT;
            fill.setColor(ColorUtils.blendARGB(dress(UNLIT), s == DONE || waits ? pane : dress(pane), on));
            fill.setAlpha(Math.round(255 * there));
            c.drawPath(glass, fill);
            c.restore();
        }
    }
}
