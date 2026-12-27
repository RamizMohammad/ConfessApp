package in.mohammad.ramiz.confess.ui.groups;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The valley at night: every fire is an open group. The hills are painted once into a picture; only the fires and the
 * light on the ground are drawn again. {@link #hop}: the light goes from fire to fire, slower and slower.
 */
public class ValleyView extends View {

    public interface Picked {
        /** @param last it stays here (while hopping it only passes the others) */
        void fire(@NonNull Groups.Card g, boolean last);
    }

    /** Where the fires stand (in a picture of 390 by 520) and how big they are. The best place comes first. */
    private static final float[][] SPOTS = {{192, 398, 42}, {326, 424, 36}, {58, 404, 34}, {346, 322, 25}, {120, 312, 25}, {238, 300, 21},
            {62, 248, 17}, {306, 240, 17}, {168, 232, 14}};
    private static final long[] HOPS = {150, 160, 175, 200, 240, 310, 410};

    private final Flicker flicker = new Flicker(this);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Groups.Card> fires = new ArrayList<>();
    private final Shader[] lights = new Shader[SPOTS.length];
    @Nullable private Bitmap hills;
    @Nullable private Picked picked;
    @Nullable private ValueAnimator walk, come;
    private int at = -1;
    private boolean hopping;
    private float here = 1f, k = 1f;
    /** Where the light on the ground is. */
    private float x, y;

    public ValleyView(@NonNull Context c) {
        this(c, null);
    }

    public ValleyView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(0xCCFFF0D6);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);          // the card under it says which one it is
    }

    public void onPicked(@Nullable Picked p) { picked = p; }

    /** The first ones that have a place. */
    public void show(@NonNull List<Groups.Card> groups) {
        fires.clear();
        for (int i = 0; i < Math.min(SPOTS.length, groups.size()); i++) fires.add(groups.get(i));
        light();
        at = -1;
        if (come != null) come.cancel();
        if (Motion.enabled()) {
            come = ValueAnimator.ofFloat(0f, 1f);
            come.setDuration(700);
            come.setInterpolator(Motion.ARRIVE);
            come.addUpdateListener(v -> {
                here = (float) v.getAnimatedValue();
                invalidate();
            });
            here = 0f;
            come.start();
        }
        flicker.wake();
        invalidate();
    }

    /** For a picture: they simply stand there; null leaves a place empty. */
    void stand(@NonNull List<Groups.Card> groups) {
        fires.clear();
        fires.addAll(groups);
        light();
        here = 1f;
        at = -1;
    }

    private void light() {
        for (int i = 0; i < fires.size(); i++) {
            float s = SPOTS[i][2];
            if (fires.get(i) == null) continue;
            lights[i] = GlowView.shader(SPOTS[i][0] * k, (SPOTS[i][1] - s * .5f) * k, s * 2.1f * k, Fire.colors(fires.get(i).mood)[3], .46f);
        }
    }

    public void pick(@NonNull Groups.Card g, boolean animate) {
        go(indexOf(g), true, animate ? 220 : 0);
    }

    private int indexOf(@NonNull Groups.Card g) {
        for (int i = 0; i < fires.size(); i++) if (fires.get(i).id.equals(g.id)) return i;
        return -1;
    }

    /** Off to {@code g}, past a few others. One that has no place yet takes the best one. */
    public void hop(@NonNull Groups.Card g) {
        int end = indexOf(g);
        if (end < 0) {
            end = 0;
            if (fires.isEmpty()) fires.add(g); else fires.set(0, g);
            light();
        }
        if (!Motion.enabled() || fires.size() < 3) {
            go(end, true, 220);
            return;
        }
        List<Integer> way = new ArrayList<>();
        Random r = new Random();
        int last = at;
        for (int i = 0; i < HOPS.length - 1; i++) {
            int n;
            do n = r.nextInt(fires.size()); while (n == last || i == HOPS.length - 2 && n == end);
            way.add(n);
            last = n;
        }
        way.add(end);
        step(way, 0);
    }

    private void step(@NonNull List<Integer> way, int i) {
        boolean last = i == way.size() - 1;
        hopping = !last;
        go(way.get(i), last, Math.round(HOPS[i] * .8f));
        if (!last) postDelayed(() -> {
            if (isAttachedToWindow() && way.get(i + 1) < fires.size()) step(way, i + 1);
            else hopping = false;
        }, HOPS[i]);
    }

    private void go(int to, boolean last, long ms) {
        if (to < 0 || to >= fires.size()) return;
        float fx = at < 0 ? SPOTS[to][0] : x, fy = at < 0 ? SPOTS[to][1] : y;
        at = to;
        if (walk != null) walk.cancel();
        if (ms == 0 || !Motion.enabled()) {
            x = SPOTS[to][0];
            y = SPOTS[to][1];
        } else {
            walk = ValueAnimator.ofFloat(0f, 1f);
            walk.setDuration(ms);
            walk.setInterpolator(Motion.BACK);
            walk.addUpdateListener(v -> {
                float p = (float) v.getAnimatedValue();
                x = fx + (SPOTS[to][0] - fx) * p;
                y = fy + (SPOTS[to][1] - fy) * p;
                invalidate();
            });
            walk.start();
        }
        flicker.wake();
        invalidate();
        if (picked != null) picked.fire(fires.get(to), last);
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        if (picked == null || fires.isEmpty() || hopping) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) return near(e) >= 0;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            int i = near(e);
            if (i >= 0) {
                in.mohammad.ramiz.confess.core.Haptics.tick(getContext());
                go(i, true, 220);
            }
            performClick();
        }
        return true;
    }

    @Override
    public boolean performClick() { return super.performClick(); }

    private int near(@NonNull MotionEvent e) {
        int best = -1;
        float least = 44 * k;
        for (int i = 0; i < fires.size(); i++) {
            float d = (float) Math.hypot(e.getX() - SPOTS[i][0] * k, e.getY() - (SPOTS[i][1] - SPOTS[i][2] * .4f) * k);
            if (d < least) {
                least = d;
                best = i;
            }
        }
        return best;
    }

    /** As high as the picture is at this width, unless the layout says how high. */
    @Override
    protected void onMeasure(int w, int h) {
        int wide = MeasureSpec.getSize(w);
        setMeasuredDimension(wide, MeasureSpec.getMode(h) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(h) : Math.round(wide * 520f / 390f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        if (w == 0 || h == 0) return;
        k = w / 390f;
        ring.setStrokeWidth(2 * k);
        light();
        if (w != ow || h != oh) paintHills(w, h);
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (hills != null) c.drawBitmap(hills, 0, 0, null);
        // Far ones first
        for (int i = fires.size() - 1; i >= 0; i--) {
            if (fires.get(i) == null) continue;
            float[] s = SPOTS[i];
            float up = Math.max(0f, Math.min(1f, here * 1.6f - i * .06f)), size = s[2] * k * (i == at ? 1.22f : 1f);
            paint.setShader(lights[i]);
            paint.setAlpha(Math.round(255 * up * (i == at ? 1f : .74f)));
            c.drawCircle(s[0] * k, (s[1] - s[2] * .5f) * k, s[2] * 2.1f * k, paint);
            int all = c.save();
            c.translate(s[0] * k - size / 2f, s[1] * k - size * 1.02f);
            Fire.draw(c, size, Fire.colors(fires.get(i).mood), up, (flicker.turn() + i * .37f) % 1f, true);
            c.restoreToCount(all);
        }
        if (at >= 0) c.drawOval((x - 26) * k, (y - 11) * k, (x + 26) * k, (y + 11) * k, ring);
    }

    private void paintHills(int w, int h) {
        int page = androidx.core.content.ContextCompat.getColor(getContext(), in.mohammad.ramiz.confess.R.color.ink);        // it ends in the page
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 520 * k, new int[]{0xFF0F0E13, 0xFF1A1730, 0xFF4A3F72}, new float[]{0f, .22f, .44f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Random r = new Random(5);
        for (int i = 0; i < 46; i++) {
            p.setColor(0xFFFFF4DE);
            p.setAlpha(Math.round(255 * (.3f + r.nextFloat() * .6f)));
            c.drawCircle(r.nextFloat() * w, (float) Math.pow(r.nextFloat(), 1.2) * 190 * k, (.5f + r.nextFloat() * .8f) * k, p);
        }
        int[][] col = {{0xFF3B3464, 0xFF241F42}, {0xFF2C274E, 0xFF1A1730}, {0xFF1D1A33, 0xFF0F0E13}};
        float[] base = {196, 252, 336}, amp = {30, 24, 20};
        for (int i = 0; i < 3; i++) {
            Path hill = new Path();
            hill.moveTo(0, h);
            float a1 = r.nextFloat() * 6, a2 = r.nextFloat() * 6;
            for (int s = 0; s <= 60; s++) {
                float t = s / 60f;
                float yy = base[i] + amp[i] * (float) Math.sin(t * 5.2 + a1) + amp[i] * .42f * (float) Math.sin(t * 13 + a2) + amp[i] * .12f * (float) Math.sin(t * 41 + a1);
                hill.lineTo(t * w, yy * k);
            }
            hill.lineTo(w, h);
            hill.close();
            p.setAlpha(255);
            p.setShader(new LinearGradient(0, (base[i] - amp[i]) * k, 0, (base[i] + 170) * k, col[i][0], col[i][1], Shader.TileMode.CLAMP));
            c.drawPath(hill, p);
        }
        p.setShader(new LinearGradient(0, h - 150 * k, 0, h, page & 0xFFFFFF, page, Shader.TileMode.CLAMP));
        c.drawRect(0, h - 150 * k, w, h, p);
        hills = b;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        flicker.wake();
    }

    @Override
    protected void onDetachedFromWindow() {
        flicker.stop();
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) flicker.wake(); else flicker.stop();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) flicker.wake(); else flicker.stop();
    }
}
