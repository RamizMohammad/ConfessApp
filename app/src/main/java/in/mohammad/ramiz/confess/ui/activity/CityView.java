package in.mohammad.ramiz.confess.ui.activity;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.lang.ref.WeakReference;
import java.util.function.IntConsumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * My city at night, over the notifications. Every new one is a window with the light on and the person
 * standing in it; once seen, the curtains close. Letty sits on a roof and falls asleep when all is seen.
 *
 * The city is one picture; only the windows, their light and Letty are drawn here, and nothing runs while
 * they stand still (the windows breathe only while the page is loading).
 */
public final class CityView extends FrameLayout {

    /** How many windows somebody can stand in, and where they are in the picture (390 wide, 300 high). */
    public static final int WINDOWS = 6;
    private static final float[][] SPOT = {{174, 182}, {244, 142}, {26, 210}, {312, 190}, {104, 226}, {244, 200}};
    private static final float WIDE = 390, HIGH = 300;
    private static final int DARK = 0xFF150E1A, CLOSED = 0xFFC98842, FRAME = 0xFF120B16, SILL = 0xFF4A3038, FOLD = 0xFF8A5444, FOLD2 = 0xFF7A4638,
            SKY = 0xFF110E19, WAKING = 0xFF6A4632;
    private static final PathInterpolator DRAW = new PathInterpolator(.4f, 0f, .2f, 1f);

    private static final int OFF = 0, LIT = 1, SEEN = 2;

    @NonNull private static WeakReference<Bitmap> kept = new WeakReference<>(null);

    private final class Window {
        final int at;
        final AuraAvatarView face;
        final View touch;
        int state = OFF, colour = CLOSED;
        /** The light in the room, the curtains (.16 open, 1 closed), the light on the wall. */
        float room, shut = .16f, glow;
        /** 1 normally, .38 while the filter is about something else. */
        float bright = 1f;
        @Nullable Shader light;
        @Nullable ValueAnimator run, dimming;

        Window(int at) {
            this.at = at;
            face = new AuraAvatarView(getContext());
            face.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            face.setAlpha(0f);
            touch = new View(getContext());
            touch.setVisibility(GONE);
            touch.setOnClickListener(v -> {
                if (tapped != null) tapped.accept(at);
            });
        }

        void paintIn(int c) {
            colour = c;
            light = new RadialGradient(17, 19, 50, new int[]{c, ColorUtils.setAlphaComponent(c, 0)}, new float[]{0f, .68f}, Shader.TileMode.CLAMP);
        }

        void stop() {
            if (run != null) run.cancel();
            run = null;
        }
    }

    private final Window[] windows = new Window[WINDOWS];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final ImageView letty, other;
    private final Bitmap city;
    private final int ink;
    @Nullable private Shader end;
    @Nullable private IntConsumer tapped;
    @Nullable private ValueAnimator breathing;
    private boolean breathe;
    private float breath;
    @DrawableRes private int pose;
    /** Pixels in one unit of the picture, and the sky added over it for a tall status bar. */
    private float u;
    private int sky;

    public CityView(@NonNull Context c) {
        this(c, null);
    }

    public CityView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setWillNotDraw(false);
        setClipChildren(false);
        ink = ContextCompat.getColor(c, R.color.ink);
        Bitmap b = kept.get();
        if (b == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            b = BitmapFactory.decodeResource(getResources(), R.drawable.notif_city, o);
            kept = new WeakReference<>(b);
        }
        city = b;
        for (int i = 0; i < WINDOWS; i++) {
            windows[i] = new Window(i);
            addView(windows[i].face, new LayoutParams(1, 1));
            addView(windows[i].touch, new LayoutParams(1, 1));
        }
        letty = roof();
        other = roof();
        other.setAlpha(0f);
        pose = R.drawable.letty_pose_wave;
        letty.setImageResource(pose);
    }

    private ImageView roof() {
        ImageView v = new ImageView(getContext());
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(v, new LayoutParams(1, 1));
        return v;
    }

    // ── What it shows ─────────────────────────────────────────────────────────

    public void onTap(@Nullable IntConsumer tapped) {
        this.tapped = tapped;
    }

    /** More sky over the city, in pixels. */
    public void setSky(int px) {
        if (px == sky) return;
        sky = px;
        requestLayout();
    }

    /** Somebody new: their window lights up, and they step into it. */
    public void light(int i, @Nullable String avatar, int colour, @NonNull CharSequence who, long after, boolean animate) {
        Window w = windows[i];
        w.stop();
        w.state = LIT;
        w.paintIn(colour);
        w.face.setAvatar(avatar);
        w.touch.setVisibility(VISIBLE);
        w.touch.setContentDescription(who);
        w.shut = .16f;
        if (!animate || !Motion.enabled()) {
            w.room = 1f;
            w.glow = .5f;
            w.face.setAlpha(1f);
            w.face.setTranslationY(0f);
            invalidate();
            return;
        }
        w.room = w.glow = 0f;
        w.face.setAlpha(0f);
        play(w, 720, after, ms -> {
            w.room = part(ms, 0, 350);
            w.glow = .5f * Motion.ARRIVE.getInterpolation(part(ms, 0, 700));
            w.face.setAlpha(part(ms, 140, 250));
            w.face.setTranslationY(16 * u * (1f - Motion.SPRING.getInterpolation(part(ms, 140, 500))));
        });
    }

    /** Seen: the curtains close, and only a little light comes through. */
    public void close(int i, long after, boolean animate) {
        Window w = windows[i];
        if (w.state == SEEN) return;
        w.stop();
        boolean dark = w.state == OFF;
        w.state = SEEN;
        if (dark) w.paintIn(CLOSED);
        if (!animate || !Motion.enabled()) {
            w.room = w.shut = 1f;
            w.glow = .12f;
            w.face.setAlpha(0f);
            invalidate();
            return;
        }
        float glow = w.glow, shut = w.shut;
        w.room = 1f;
        play(w, 620, after, ms -> {
            w.shut = shut + (1f - shut) * DRAW.getInterpolation(part(ms, 0, 550));
            w.glow = glow + (.12f - glow) * part(ms, 0, 500);
            w.face.setAlpha(1f - part(ms, 400, 200));
        });
    }

    /** Nobody lives here now. */
    public void off(int i) {
        Window w = windows[i];
        w.stop();
        w.state = OFF;
        w.room = w.glow = 0f;
        w.shut = .16f;
        w.face.setAlpha(0f);
        w.touch.setVisibility(GONE);
        invalidate();
    }

    /** The filter is about somebody else: this one goes dim. */
    public void dim(int i, boolean dim) {
        Window w = windows[i];
        float to = dim ? .38f : 1f;
        if (w.dimming != null) w.dimming.cancel();
        if (w.bright == to) return;
        if (!Motion.enabled() || !isAttachedToWindow()) {
            w.bright = to;
            invalidate();
            return;
        }
        w.dimming = ValueAnimator.ofFloat(w.bright, to);
        w.dimming.setDuration(300);
        w.dimming.addUpdateListener(x -> {
            w.bright = (float) x.getAnimatedValue();
            invalidate();
        });
        w.dimming.start();
    }

    /** Loading: a light goes on and off behind the windows. */
    public void breathe(boolean on) {
        breathe = on;
        if (!on) {
            breath = 0f;
            invalidate();
        }
        wake();
    }

    /** No internet: the city is dark. */
    public void cut(boolean out) {
        if (!out) {
            picture.setColorFilter(null);
        } else {
            ColorMatrix m = new ColorMatrix(), dark = new ColorMatrix();
            m.setSaturation(.5f);
            dark.setScale(.42f, .42f, .42f, 1f);
            m.postConcat(dark);
            picture.setColorFilter(new ColorMatrixColorFilter(m));
        }
        invalidate();
    }

    /** How Letty sits on her roof: one of her poses. */
    public void letty(@DrawableRes int now) {
        if (now == pose) return;
        pose = now;
        letty.animate().cancel();
        other.animate().cancel();
        if (!Motion.enabled() || !isAttachedToWindow()) {
            letty.setImageResource(now);
            letty.setAlpha(1f);
            other.setAlpha(0f);
            return;
        }
        other.setImageDrawable(letty.getDrawable());
        other.setAlpha(1f);
        letty.setImageResource(now);
        letty.setAlpha(0f);
        letty.animate().alpha(1f).setDuration(400).start();
        other.animate().alpha(0f).setDuration(400).start();
    }

    /** She saw it too: a little hop. */
    public void hop() {
        if (!Motion.enabled()) return;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(900);
        a.addUpdateListener(x -> {
            float p = (float) x.getAnimatedValue(), fade = 1f - p;
            letty.setPivotX(letty.getWidth() / 2f);
            letty.setPivotY(letty.getHeight());
            letty.setRotation((float) Math.sin(p * Math.PI * 4) * -8 * fade);
            letty.setTranslationY((float) -Math.abs(Math.sin(p * Math.PI * 2)) * 3 * u * fade);
        });
        a.start();
    }

    /** The middle of a window, in this view's pixels. */
    @NonNull
    public float[] middle(int i) {
        return new float[]{(SPOT[i][0] + 17) * u, sky + (SPOT[i][1] + 18) * u};
    }

    // ── Moving ────────────────────────────────────────────────────────────────

    private interface Step {
        void at(float ms);
    }

    private static float part(float ms, float from, float takes) {
        return Math.max(0f, Math.min(1f, (ms - from) / takes));
    }

    private void play(@NonNull Window w, long ms, long after, @NonNull Step step) {
        step.at(0);
        invalidate();
        ValueAnimator a = ValueAnimator.ofFloat(0f, ms);
        a.setDuration(ms);
        a.setStartDelay(after);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(x -> {
            step.at((float) x.getAnimatedValue());
            invalidate();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationCancel(@NonNull Animator x) {      // left half-way: as if it had ended
                step.at(ms);
                invalidate();
            }
        });
        w.run = a;
        a.start();
    }

    private void wake() {
        boolean go = breathe && Motion.enabled() && isAttachedToWindow() && hasWindowFocus() && isShown();
        if (!go) {
            if (breathing != null) breathing.cancel();
            breathing = null;
            return;
        }
        if (breathing != null) return;
        breathing = ValueAnimator.ofFloat(0f, 1f);
        breathing.setDuration(1600);
        breathing.setRepeatCount(ValueAnimator.INFINITE);
        breathing.setInterpolator(new LinearInterpolator());
        breathing.addUpdateListener(x -> {
            breath = (float) x.getAnimatedValue();
            invalidate();
        });
        breathing.start();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        wake();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        wake();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (breathing != null) breathing.cancel();
        breathing = null;
        for (Window w : windows) {
            w.stop();
            if (w.dimming != null) w.dimming.end();
        }
        super.onDetachedFromWindow();
    }

    // ── Laying out and drawing ────────────────────────────────────────────────

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        u = w / WIDE;
        setMeasuredDimension(w, sky + Math.round(HIGH * u));
        int face = MeasureSpec.makeMeasureSpec(Math.round(28 * u), MeasureSpec.EXACTLY);
        for (Window x : windows) {
            x.face.measure(face, face);
            x.touch.measure(MeasureSpec.makeMeasureSpec(Math.round(50 * u), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(54 * u), MeasureSpec.EXACTLY));
        }
        for (View l : new View[]{letty, other}) {
            l.measure(MeasureSpec.makeMeasureSpec(Math.round(44 * u), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.round(40 * u), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < WINDOWS; i++) {
            put(windows[i].face, SPOT[i][0] + 3, SPOT[i][1] + 9);
            put(windows[i].touch, SPOT[i][0] - 8, SPOT[i][1] - 8);
        }
        put(letty, 333, 132);
        put(other, 333, 132);
    }

    private void put(@NonNull View v, float x, float y) {
        int l = Math.round(x * u), t = sky + Math.round(y * u);
        v.layout(l, t, l + v.getMeasuredWidth(), t + v.getMeasuredHeight());
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        end = new LinearGradient(0, HIGH - 70, 0, HIGH, ColorUtils.setAlphaComponent(ink, 0), ink, Shader.TileMode.CLAMP);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        if (u == 0) return;
        fill.setShader(null);
        if (sky > 0) {
            fill.setColor(SKY);
            c.drawRect(0, 0, getWidth(), sky + 1, fill);
        }
        box.set(0, sky, getWidth(), sky + HIGH * u);
        if (city != null) c.drawBitmap(city, null, box, picture);
        long now = getDrawingTime();
        for (Window w : windows) window(c, w, now);
        c.save();
        c.translate(0, sky);
        c.scale(u, u, 0, 0);
        fill.setColor(0xFF000000);
        fill.setShader(end);
        c.drawRect(0, HIGH - 70, WIDE, HIGH + 1, fill);
        fill.setShader(null);
        c.restore();
        drawChild(c, other, now);
        drawChild(c, letty, now);
    }

    private void window(@NonNull Canvas c, @NonNull Window w, long now) {
        float x = SPOT[w.at][0], y = SPOT[w.at][1];
        c.save();
        c.translate(x * u, sky + y * u);
        c.scale(u, u, 0, 0);
        if (w.glow > 0f && w.light != null) {
            fill.setColor(0xFF000000);
            fill.setShader(w.light);
            fill.setAlpha(Math.round(255 * w.glow * w.bright));
            c.drawCircle(17, 19, 50, fill);
            fill.setShader(null);
        }
        int room = w.state == OFF ? ColorUtils.blendARGB(DARK, WAKING, breathe ? pulse(w.at) : 0f)
                : ColorUtils.blendARGB(DARK, w.state == SEEN ? ColorUtils.blendARGB(w.colour, CLOSED, w.shut) : w.colour, w.room);
        fill.setColor(FRAME);
        c.drawRoundRect(-2.5f, -2.5f, 36.5f, 38.5f, 7, 7, fill);
        fill.setColor(room);
        c.drawRoundRect(0, 0, 34, 36, 4, 4, fill);
        c.restore();

        if (w.face.getAlpha() > 0f) {
            c.save();
            c.clipRect(x * u, sky + y * u, (x + 34) * u, sky + (y + 36) * u);
            drawChild(c, w.face, now);
            c.restore();
        }

        c.save();
        c.translate(x * u, sky + y * u);
        c.scale(u, u, 0, 0);
        int cloth = w.state == OFF ? 90 : 255;
        for (int side = 0; side < 2; side++) {
            float wide = 18 * w.shut;
            for (int k = 0; k < 6; k++) {                     // folds, narrower while it's drawn aside
                float a = wide * k / 6, b = wide * (k + 1) / 6;
                fill.setColor(ColorUtils.setAlphaComponent((k & 1) == 0 ? FOLD : FOLD2, cloth));
                if (side == 0) c.drawRect(a, 0, b, 36, fill);
                else c.drawRect(34 - b, 0, 34 - a, 36, fill);
            }
        }
        fill.setColor(SILL);
        c.drawRoundRect(-4, 37, 38, 41, 1, 1, fill);
        if (w.bright < 1f) {
            fill.setColor(ColorUtils.setAlphaComponent(0xFF0F0B14, Math.round(255 * (1f - w.bright))));
            c.drawRoundRect(-4, -2.5f, 38, 41, 5, 5, fill);
        }
        c.restore();
    }

    private float pulse(int i) {
        return .5f - .5f * (float) Math.cos(2 * Math.PI * (breath + ((i & 1) == 0 ? 0f : .31f)));
    }
}
