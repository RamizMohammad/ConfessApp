package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The light at the top of a page: a lamp in a dark room. Each place has its own two pools of light
 * (Home: ember and plum · Whispers: plum and blue · Books: green and ember …), so you can tell where
 * you are before reading a word. Put it first in the page, behind everything:
 *
 *   &lt;…PageLightView android:layout_width="match_parent" android:layout_height="420dp" app:pageLight="home" /&gt;
 *
 * While writing, {@link #setMood} moves the light to the chosen mood's colour and {@link #setWarmth}
 * lets the lamp come up as words are added. Drawn only when something changes; live themes recolour
 * the lamp, and Super dark dims it so the page stays black.
 */
public class PageLightView extends View {

    public static final int HOME = 0, WHISPERS = 1, BOOKS = 2, WRITE = 3, ME = 4, QUIET = 5,
            WARNING = 6, DAY = 7, LISTEN = 8, DUSK = 9;

    /** One pool: colour, strength, and its centre as a part of the width and height. */
    private static final class Pool {
        @ColorRes final int color;
        final float alpha, x, y;

        Pool(@ColorRes int color, float alpha, float x, float y) {
            this.color = color;
            this.alpha = alpha;
            this.x = x;
            this.y = y;
        }
    }

    private static final Pool[][] PLACES = {
            /* home     */ {new Pool(R.color.light_ember, .30f, .12f, -.12f), new Pool(R.color.light_plum, .34f, 1.04f, -.08f)},
            /* whispers */ {new Pool(R.color.light_plum, .50f, .92f, -.10f), new Pool(R.color.mood_listen, .32f, 0f, -.06f)},
            /* books    */ {new Pool(R.color.mood_advice, .42f, .96f, -.10f), new Pool(R.color.light_ember, .22f, .04f, -.10f)},
            /* write    */ {new Pool(R.color.light_plum, .26f, 1f, -.10f)},
            /* me       */ {new Pool(R.color.light_plum, .30f, .90f, -.10f), new Pool(R.color.light_ember, .16f, .06f, -.10f)},
            /* quiet    */ {new Pool(R.color.mood_listen, .24f, .84f, -.14f)},
            /* warning  */ {new Pool(R.color.brick_fill, .34f, .20f, -.10f)},
            /* day      */ {new Pool(R.color.light_ember, .44f, .84f, .06f), new Pool(R.color.light_rust, .34f, .20f, -.14f)},
            /* listen   */ {new Pool(R.color.mood_listen, .52f, .88f, -.06f), new Pool(R.color.light_plum, .26f, 0f, -.10f)},
            /* dusk     */ {new Pool(R.color.light_ember, .52f, .86f, -.02f), new Pool(R.color.light_plum, .62f, .10f, -.06f)},
    };

    /** How far the lamp's warmth goes at most (setWarmth(1)). */
    private static final float WARM = .40f;
    private static final float SUPER_DARK_DIM = .55f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Matrix place = new Matrix();
    /** What's lit now and what it is changing from (a mood picked while writing). */
    @NonNull private Pool[] now;
    @Nullable private Pool[] before;
    private float shift = 1f;
    private float warmth;
    @Nullable private ValueAnimator shifting, warming;

    public PageLightView(@NonNull Context context) {
        this(context, null);
    }

    public PageLightView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.PageLightView);
        try {
            now = PLACES[clamp(a.getInt(R.styleable.PageLightView_pageLight, HOME))];
        } finally {
            a.recycle();
        }
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static int clamp(int which) {
        return which < 0 || which >= PLACES.length ? HOME : which;
    }

    /** The light of another place (HOME …). */
    public void setPlace(int which, boolean animate) {
        moveTo(PLACES[clamp(which)], animate);
    }

    /** The light of a mood ("listen" · "advice" · "vent" · "heartbreak" · "happy"); anything else = the writing page's own. */
    public void setMood(@Nullable String mood, boolean animate) {
        int c = moodColor(mood);
        moveTo(c == 0 ? PLACES[WRITE] : new Pool[]{new Pool(c, .62f, .88f, -.06f), new Pool(c, .26f, 0f, 0f)}, animate);
    }

    /** The colour behind a mood; 0 = none. */
    @ColorRes
    public static int moodColor(@Nullable String mood) {
        if (mood == null) return 0;
        switch (mood) {
            case "listen": return R.color.mood_listen;
            case "advice": return R.color.mood_advice;
            case "vent": return R.color.mood_vent;
            case "heartbreak": return R.color.mood_heartbreak;
            case "happy": return R.color.mood_happy;
            default: return 0;
        }
    }

    /** The colour of a mood's name, as text on the dark page; 0 = none. */
    @ColorRes
    public static int moodText(@Nullable String mood) {
        if (mood == null) return 0;
        switch (mood) {
            case "listen": return R.color.mood_listen_text;
            case "advice": return R.color.mood_advice_text;
            case "vent": return R.color.mood_vent_text;
            case "heartbreak": return R.color.mood_heartbreak_text;
            case "happy": return R.color.mood_happy_text;
            default: return 0;
        }
    }

    /** 0 … 1: the lamp comes up as you write. */
    public void setWarmth(float to, boolean animate) {
        float t = Math.max(0f, Math.min(1f, to));
        if (warming != null) warming.cancel();
        if (!animate || !Motion.enabled() || !isAttachedToWindow()) {
            warmth = t;
            invalidate();
            return;
        }
        if (Math.abs(t - warmth) < 0.005f) return;
        warming = ValueAnimator.ofFloat(warmth, t);
        warming.setDuration(Motion.MOMENT);
        warming.setInterpolator(Motion.arrive());
        warming.addUpdateListener(a -> {
            warmth = (float) a.getAnimatedValue();
            invalidate();
        });
        warming.start();
    }

    private void moveTo(@NonNull Pool[] next, boolean animate) {
        if (next == now) return;
        if (shifting != null) shifting.cancel();
        before = now;
        now = next;
        if (!animate || !Motion.enabled() || !isAttachedToWindow()) {
            shift = 1f;
            before = null;
            invalidate();
            return;
        }
        shift = 0f;
        shifting = ValueAnimator.ofFloat(0f, 1f);
        shifting.setDuration(Motion.MOMENT);
        shifting.setInterpolator(Motion.arrive());
        shifting.addUpdateListener(a -> {
            shift = (float) a.getAnimatedValue();
            if (shift >= 1f) before = null;
            invalidate();
        });
        shifting.start();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float dim = ThemeTokens.superDark() ? SUPER_DARK_DIM : 1f;
        if (before != null) for (Pool p : before) pool(canvas, w, h, p, (1f - shift) * dim);
        for (Pool p : now) pool(canvas, w, h, p, (before == null ? 1f : shift) * dim);
        if (warmth > 0f) {
            pool(canvas, w, h, LAMP, warmth * dim);
            pool(canvas, w, h, LAMP_FAR, warmth * dim);
        }
    }

    private static final Pool LAMP = new Pool(R.color.light_ember, WARM, .10f, -.08f);
    private static final Pool LAMP_FAR = new Pool(R.color.light_rust, WARM * .55f, .70f, -.10f);

    /** An oval of light as wide as the page and as tall as this view, gone before its lower edge. */
    private void pool(@NonNull Canvas canvas, int w, int h, @NonNull Pool p, float strength) {
        if (strength <= 0f) return;
        int c = ContextCompat.getColor(getContext(), p.color);
        int a = Math.round(255 * p.alpha * strength);
        // Radius 1, stretched by the matrix: 1.1 × the width, the whole height.
        RadialGradient g = new RadialGradient(0f, 0f, 1f,
                new int[]{ColorUtils.setAlphaComponent(c, a), ColorUtils.setAlphaComponent(c, Math.round(a * .38f)),
                        ColorUtils.setAlphaComponent(c, 0)},
                new float[]{0f, .46f, .76f}, Shader.TileMode.CLAMP);
        place.reset();
        place.setScale(w * 1.1f, h);
        place.postTranslate(w * p.x, h * p.y);
        g.setLocalMatrix(place);
        paint.setShader(g);
        canvas.drawRect(0, 0, w, h, paint);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (shifting != null) shifting.cancel();
        if (warming != null) warming.cancel();
        shift = 1f;
        before = null;
        super.onDetachedFromWindow();
    }
}
