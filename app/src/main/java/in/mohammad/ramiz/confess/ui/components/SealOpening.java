package in.mohammad.ramiz.confess.ui.components;

import android.app.Activity;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.function.BooleanSupplier;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * What happens to the splash's seal. The launcher hands over where the finished picture stands ({@link #hand}), and
 * the page it opens draws exactly that over itself on its very first frame ({@link #take}): the dark, the seal, the
 * name. So nothing empty ever shows between the two screens. Once the page under it is drawn, it moves:
 *
 *   {@link #home}  a circle of light opens out of the seal with the page inside, and the seal falls into the dock
 *   {@link #card}  the dark lifts, and the seal lands on their card (unlock)
 *   {@link #sun}   the dark lifts, and the seal rises and becomes the evening sun (welcome, a slow start)
 *   {@link #lift}  the dark lifts and the seal goes (at night, where there is no sun)
 *
 * The finger goes through it: Home can be read while it's still opening.
 */
public final class SealOpening extends View {

    /** Where something lands: its middle on this page (px), its width (px) and how far it's turned. */
    private static final class Place {
        final float x, y, wide, turn;

        Place(float x, float y, float wide, float turn) {
            this.x = x;
            this.y = y;
            this.wide = wide;
            this.turn = turn;
        }
    }

    /** splash_seal.xml, 240 wide: the seal's middle and width, the name's place, and the light behind them. */
    private static final float ART = 240, SEAL_X = 120, SEAL_Y = 104, SEAL = 84, NAME_X = 72, NAME_Y = 161, NAME = 96, GLOW = 64;
    /** Android draws a splash picture this much bigger than the view that holds it (it treats it as an icon's front layer). */
    private static final float DRAWN = 1.5f;
    /** The wax's edge, out of the middle of a drawing one wide. */
    private static final float EDGE = .46f;
    /** The seal dips, then the page opens, and the seal is on its way. */
    private static final long DIP = 130, OPEN = 900, FALL = 620, LAND = 640, RISE = 820, LIFT = 620;
    /** Not for a page that comes much later. */
    private static final long GOOD_FOR = 10_000;

    /** From the launcher: the picture's left, top and one of its units (window px), and the dark behind it. */
    @Nullable private static float[] handed;
    private static int handedInk;
    private static long handedAt;

    private final float left, top, unit, dp;
    private final int ink;
    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG), light = new Paint(Paint.ANTI_ALIAS_FLAG),
            rim = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path around = new Path();
    private final RectF spot = new RectF();
    private final int[] at = new int[2];
    private final Bitmap wax;
    /** What the seal turns into on its way: the one on the card, or the sun. */
    @Nullable private Bitmap other;
    @Nullable private final Drawable name;

    /** Now: the seal's middle, width and turn (px on this view), how much of the other one it is, and if it's there. */
    private float x, y, wide, turn, turned, sealed = 1f;
    private float named = 1f, nameDown, inked = 1f, glowing = 1f, rimmed;
    /** The circle the page shows through, 0 = none yet. */
    private float hole;

    private int frames;
    private long since;
    @Nullable private ValueAnimator run;
    @Nullable private Runnable finish;

    // ── From the launcher ────────────────────────────────────────────────────

    /** The splash stands finished: {@code icon} is the system's view that holds the picture, {@code screen} the one around it. */
    public static void hand(@NonNull View screen, @NonNull View icon) {
        int[] on = new int[2];
        icon.getLocationInWindow(on);
        float wide = icon.getWidth() * DRAWN;
        handed = new float[]{on[0] + icon.getWidth() / 2f - wide / 2f, on[1] + icon.getHeight() / 2f - wide / 2f, wide / ART};
        handedInk = screen.getBackground() instanceof ColorDrawable ? ((ColorDrawable) screen.getBackground()).getColor()
                : ContextCompat.getColor(screen.getContext(), R.color.ink);
        handedAt = SystemClock.uptimeMillis();
    }

    /** The splash's picture over this page, if the launcher has just handed one over. */
    @Nullable
    public static SealOpening take(@NonNull Activity a) {
        float[] h = handed;
        handed = null;
        if (h == null || h[2] <= 0f || SystemClock.uptimeMillis() - handedAt > GOOD_FOR || !Motion.enabled()) return null;
        SealOpening o = new SealOpening(a, h, handedInk);
        a.addContentView(o, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return o;
    }

    private SealOpening(@NonNull Context c, @NonNull float[] h, int ink) {
        super(c);
        left = h[0];
        top = h[1];
        unit = h[2];
        this.ink = ink;
        dp = getResources().getDisplayMetrics().density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        around.setFillType(Path.FillType.EVEN_ODD);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(76 * dp);
        int px = Math.max(1, Math.round(SEAL * unit));
        wax = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Drawable seal = ContextCompat.getDrawable(c, R.drawable.seal);
        if (seal != null) {
            seal.setBounds(0, 0, px, px);
            seal.draw(new Canvas(wax));
        }
        name = ContextCompat.getDrawable(c, R.drawable.logo_wordmark);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        getLocationInWindow(at);
        if (run != null) return;
        x = startX();
        y = startY();
        wide = SEAL * unit;
    }

    private float startX() {
        return left - at[0] + SEAL_X * unit;
    }

    private float startY() {
        return top - at[1] + SEAL_Y * unit;
    }

    // ── What it does then ────────────────────────────────────────────────────

    /**
     * Into Home. {@code page} is what shows in the circle, {@code seat} the seal in the dock (already in its place,
     * only not to be seen yet), {@code landed} when it's there, {@code done} when nothing of this is left.
     */
    public void home(@NonNull ViewGroup page, @NonNull View seat, @NonNull Runnable landed, @NonNull Runnable done) {
        boolean[] there = {false};
        finish = () -> {
            page.setScaleX(1f);
            page.setScaleY(1f);
            page.resetPivot();
            if (!there[0]) landed.run();
            done.run();
        };
        whenDrawn(null, null, () -> {
            float x0 = startX(), y0 = startY(), from = wide;
            Place to = seat(page, seat);
            float far = (float) Math.hypot(Math.max(x0, getWidth() - x0), Math.max(y0, getHeight() - y0));
            page.setPivotX(x0);
            page.setPivotY(y0);
            play(DIP + OPEN, ms -> {
                dip(ms);
                float p = part(ms - DIP, OPEN), q = 1f - (float) Math.pow(1f - p, 2.4);
                if (p > 0f) {
                    hole = 40 * dp + (far + 40 * dp) * q * (float) Math.pow(p, .45);
                    rimmed = Math.max(0f, 1f - p * 1.15f);
                    glowing = 1f - p;
                    float s = 1.05f - .05f * q;
                    page.setScaleX(s);
                    page.setScaleY(s);
                }
                float f = part(ms - DIP, FALL);
                if (f > 0f) fly(x0, y0, from * .93f, to, ease(f), 26 * dp);
                if (f >= 1f && !there[0]) {
                    there[0] = true;
                    sealed = 0f;
                    landed.run();
                }
            });
        });
    }

    /**
     * Onto the card of someone with a password. It waits (not for long) until the card is {@code ready}; {@code seat}
     * is where the seal belongs on it, {@code turn} how it lies there. {@code landed}: draw that one from now on.
     */
    public void card(@NonNull View seat, float turn, @NonNull BooleanSupplier ready, @NonNull Runnable landed, @NonNull Runnable done) {
        finish = () -> {
            landed.run();
            done.run();
        };
        whenDrawn(ready, null, () -> {
            Matrix m = new Matrix();
            seat.transformMatrixToGlobal(m);
            float[] mid = {seat.getWidth() / 2f, seat.getHeight() / 2f};
            m.mapPoints(mid);
            int[] here = new int[2];
            getLocationOnScreen(here);
            float r = m.mapRadius(Math.min(seat.getWidth(), seat.getHeight()) / 2f * .9f);
            if (!room(seat)) {                               // a small screen has no card
                away();
                return;
            }
            rise(new Place(mid[0] - here[0], mid[1] - here[1], r / EDGE, turn), WaxSeal.WAX, LAND, 40 * dp, false);
        });
    }

    private static boolean room(@NonNull View seat) {
        View p = seat.getParent() instanceof View ? (View) seat.getParent() : null;
        if (p == null || seat.getWidth() == 0 || !p.isShown()) return false;
        for (; p != null; p = p.getParent() instanceof View ? (View) p.getParent() : null) if (p.getAlpha() <= 0f) return false;
        return true;
    }

    /** Up into the evening, as its sun. {@code drawn}: this picture is on screen, whatever was over it may go. */
    public void sun(@NonNull DuskView dusk, @NonNull DuskView.Look look, @Nullable Runnable drawn, @NonNull Runnable done) {
        dusk.sunComing(true);
        finish = () -> {
            dusk.sunComing(false);
            done.run();
        };
        whenDrawn(null, drawn, () -> {
            float[] s = dusk.sunAt(look);
            int[] under = new int[2];
            dusk.getLocationInWindow(under);
            rise(new Place(s[0] + under[0] - at[0], s[1] + under[1] - at[1], s[2] / EDGE, 0f), WaxSeal.SUN, RISE, 96 * dp, true);
        });
    }

    /** Only the dark goes, and the seal with it. */
    public void lift(@NonNull Runnable done) {
        finish = done;
        whenDrawn(null, null, this::away);
    }

    /** There at once (another screen covers this one). */
    public void stop() {
        if (run != null) {
            run.end();
            return;
        }
        end();
    }

    private void away() {
        float from = wide;
        play(LIFT, ms -> {
            dip(ms);
            float p = part(ms, LIFT);
            inked = 1f - ease(p);
            glowing = inked;
            sealed = 1f - part(ms - DIP, 260);
            if (ms > DIP) wide = from * (.93f - .1f * part(ms - DIP, 260));
        });
    }

    /** The dark lifts while the seal goes to {@code to}, and turns into the one that is drawn there. */
    private void rise(@NonNull Place to, @NonNull int[] tone, long takes, float up, boolean warm) {
        float x0 = startX(), y0 = startY(), from = wide;
        int px = Math.max(1, Math.round(to.wide));
        other = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        WaxSeal.prepare(getContext());
        WaxSeal.draw(new Canvas(other), px / 2f, px / 2f, px * EDGE, 1f, tone);
        play(DIP + takes, ms -> {
            dip(ms);
            inked = 1f - ease(part(ms - DIP, LIFT));
            glowing = warm ? 1f - part(ms - DIP, takes) : inked;
            float q = ease(part(ms - DIP, takes));
            if (ms > DIP) fly(x0, y0, from * .93f, to, q, up);
            turned = part(q - .3f, .6f);
        });
    }

    /** The name goes, and the seal gives a little before it leaves. */
    private void dip(float ms) {
        float p = part(ms, DIP);
        named = 1f - p;
        nameDown = 6 * dp * p;
        if (ms <= DIP) wide = SEAL * unit * (1f - .07f * ease(p));
    }

    private void fly(float x0, float y0, float w0, @NonNull Place to, float q, float up) {
        float a = 1f - q;
        x = a * a * x0 + 2 * a * q * (x0 + to.x) / 2f + q * q * to.x;
        y = a * a * y0 + 2 * a * q * (Math.min(y0, to.y) - up) + q * q * to.y;
        wide = w0 + (to.wide - w0) * q;
        turn = to.turn * q;
    }

    /** Where a view inside this page stands when nothing on the way to it is scaled or moved. */
    @NonNull
    private Place seat(@NonNull ViewGroup page, @NonNull View seat) {
        android.graphics.Rect r = new android.graphics.Rect(0, 0, seat.getWidth(), seat.getHeight());
        page.offsetDescendantRectToMyCoords(seat, r);
        return new Place(r.exactCenterX() + page.getLeft() - getLeft(), r.exactCenterY() + page.getTop() - getTop(), r.width(), 0f);
    }

    // ── Time ─────────────────────────────────────────────────────────────────

    private interface Step {
        void at(float ms);
    }

    /** The first frames of a page are its heavy ones: it stands still until they are over. */
    private void whenDrawn(@Nullable BooleanSupplier ready, @Nullable Runnable drawn, @NonNull Runnable go) {
        if (since == 0) since = SystemClock.uptimeMillis();
        postOnAnimation(() -> {
            if (finish == null) return;                      // stopped meanwhile
            boolean wait = getWidth() == 0 || ready != null && !ready.getAsBoolean() && SystemClock.uptimeMillis() - since < 400;
            if (frames++ < 2 || wait) {
                whenDrawn(ready, drawn, go);
                return;
            }
            if (drawn != null) drawn.run();
            go.run();
        });
    }

    private void play(long takes, @NonNull Step step) {
        ValueAnimator a = ValueAnimator.ofFloat(0f, takes);
        a.setDuration(takes);
        a.setInterpolator(null);
        a.addUpdateListener(v -> {
            step.at((float) v.getAnimatedValue());
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator v) {
                end();
            }
        });
        run = a;
        a.start();
    }

    private void end() {
        Runnable f = finish;
        finish = null;
        if (f == null) return;
        f.run();
        setVisibility(GONE);
        post(() -> {                                         // not while its parent is drawing or going through its children
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        });
    }

    private static float part(float a, float of) {
        return Math.max(0f, Math.min(1f, a / of));
    }

    private static float ease(float p) {
        return p < .5f ? 4 * p * p * p : 1 - (float) Math.pow(-2 * p + 2, 3) / 2;
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float x0 = startX(), y0 = startY(), glow = GLOW * unit;
        dark.setColor(ink);
        if (hole > 0f) {
            around.reset();
            around.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            around.addCircle(x0, y0, hole, Path.Direction.CW);
            c.drawPath(around, dark);
        } else if (inked > 0f) {
            dark.setAlpha(Math.round(255 * inked));
            c.drawRect(0, 0, getWidth(), getHeight(), dark);
        }
        if (glowing > 0f && hole < glow) {
            if (light.getShader() == null) light.setShader(new RadialGradient(x0, y0, glow,
                    new int[]{0x73E8A04C, 0x38E8A04C, 0x00E8A04C}, new float[]{0f, .62f, 1f}, Shader.TileMode.CLAMP));
            light.setAlpha(Math.round(255 * glowing));
            if (hole > 0f) {
                around.reset();
                around.addCircle(x0, y0, glow, Path.Direction.CW);
                around.addCircle(x0, y0, hole, Path.Direction.CW);
                c.drawPath(around, light);
            } else {
                c.drawCircle(x0, y0, glow, light);
            }
        }
        if (rimmed > 0f && hole > 0f) {                      // warm light on the edge of the circle
            float half = 38 * dp, out = hole + half;
            rim.setShader(new RadialGradient(x0, y0, out, new int[]{0x00FFC470, 0x8CFFC470, 0x00FFC470},
                    new float[]{Math.max(0f, (hole - half) / out), hole / out, 1f}, Shader.TileMode.CLAMP));
            rim.setAlpha(Math.round(255 * rimmed));
            c.drawCircle(x0, y0, hole, rim);
        }
        if (named > 0f && name != null) {
            int l = Math.round(left - at[0] + NAME_X * unit), t = Math.round(top - at[1] + NAME_Y * unit);
            name.setBounds(l, t, l + Math.round(NAME * unit), t + Math.round(NAME * unit * 59 / 338));
            name.setAlpha(Math.round(255 * named));
            c.save();
            c.translate(0, nameDown);
            name.draw(c);
            c.restore();
        }
        if (sealed > 0f && wide > 0f) {
            c.save();
            c.translate(x, y);
            c.rotate(turn);
            spot.set(-wide / 2, -wide / 2, wide / 2, wide / 2);
            picture.setAlpha(Math.round(255 * sealed));
            if (turned < 1f || other == null) c.drawBitmap(wax, null, spot, picture);
            if (other != null && turned > 0f) {
                picture.setAlpha(Math.round(255 * sealed * turned));
                c.drawBitmap(other, null, spot, picture);
            }
            c.restore();
        }
    }
}
