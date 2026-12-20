package in.mohammad.ramiz.confess.ui.base;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * Super dark on / off as a little night-sky scene, covering the screen while it's rebuilt:
 *
 *   Going dark: the night sky falls over the screen, a crescent moon rises, clouds drift in from
 *   both sides and swallow it — everything goes black — then the sky fades away onto the new,
 *   darker app.
 *   Leaving: the sky falls with the moon already behind clouds; the clouds part, the moon comes
 *   out and its warm light blooms across the screen, fading onto the lighter app.
 *
 * The screen is rebuilt underneath while the sky fully covers it (the new screen picks the same
 * frame up and plays the second half), so the switch itself is never seen.
 */
public final class ThemeSwitch {

    private static final long COVER_MS = 1400, REVEAL_MS = 1700;   // slow enough to watch the moon go

    /** A switch under way: the new screen plays the second half. */
    private static boolean pending, pendingToDark;
    private static long pendingAt;

    /** The scene is playing (from the cover starting until the new screen is revealed). */
    private static long busySince;

    private ThemeSwitch() { }

    /** A switch is on screen right now (the light watcher waits for it). */
    public static boolean busy() {
        return busySince > 0 && SystemClock.uptimeMillis() - busySince < 6000;
    }

    /** Play the scene and rebuild {@code a} with the new look under it. ({@code from} isn't used.) */
    public static void recreate(@NonNull Activity a, @Nullable View from) {
        if (a.isFinishing() || a.isDestroyed()) return;
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        if (decor.getWidth() == 0 || !(a instanceof BaseActivity) || !ValueAnimator.areAnimatorsEnabled()) {
            a.getWindow().setWindowAnimations(android.R.style.Animation_Toast);
            a.recreate();
            return;
        }
        if (decor.findViewWithTag(Sky.TAG) != null) return;            // already switching
        boolean toDark = ThemeTokens.superDark();                     // the look we're going to
        busySince = SystemClock.uptimeMillis();
        Sky sky = new Sky(a, toDark);
        decor.addView(sky, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        sky.bringToFront();
        sky.play(0f, 1f, COVER_MS, () -> {
            pending = true;
            pendingToDark = toDark;
            pendingAt = SystemClock.uptimeMillis();
            a.getWindow().setWindowAnimations(0);
            a.recreate();
            a.overridePendingTransition(0, 0);
        });
    }

    /** BaseActivity.onCreate: mid-switch, cover the new screen with the same sky and play the rest. */
    public static void attach(@NonNull Activity a) {
        if (!pending) return;
        pending = false;
        if (SystemClock.uptimeMillis() - pendingAt > 3000) {            // an old, abandoned switch
            busySince = 0;
            return;
        }
        ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
        Sky sky = new Sky(a, pendingToDark);
        sky.setT(1f);
        decor.addView(sky, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        sky.bringToFront();
        Runnable reveal = () -> sky.play(1f, 2f, REVEAL_MS, () -> {
            ViewGroup p = (ViewGroup) sky.getParent();
            if (p != null) p.removeView(sky);
            busySince = 0;
        });
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                sky.postDelayed(reveal, 250);                           // a beat in the dark; the lists fill in
                return true;
            }
        });
        sky.postDelayed(reveal, 1300);                                  // never stuck behind the sky
    }

    /** The scene. t: 0 → 1 covers the screen, 1 → 2 reveals the new one. */
    @SuppressLint("ViewConstructor")
    private static final class Sky extends View {
        static final String TAG = "theme_switch_sky";

        private final boolean toDark;
        private final float dp;
        private float t;
        private boolean playing2;

        private final Paint sky = new Paint();
        private final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint moon = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cloudBack = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint cloudFront = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bloom = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path cloud = new Path();
        private final Path bite = new Path();
        private float[] stars = new float[0];
        private int builtW, builtH;

        Sky(@NonNull Context c, boolean toDark) {
            super(c);
            this.toDark = toDark;
            dp = c.getResources().getDisplayMetrics().density;
            setTag(TAG);
            setElevation(2000f);
            setClickable(true);                                         // nothing underneath is tapped mid-switch
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setLayerType(LAYER_TYPE_HARDWARE, null);
            moon.setColor(0xFFF4E7C9);
            star.setColor(0xFFF4E7C9);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(1.2f * dp);
            rim.setColor(0xFFF4E7C9);
            buildCloud();
        }

        void setT(float v) {
            t = v;
            invalidate();
        }

        void play(float from, float to, long ms, @NonNull Runnable end) {
            if (to > 1f) {
                if (playing2) return;
                playing2 = true;
            }
            ValueAnimator a = ValueAnimator.ofFloat(from, to);
            a.setDuration(ms);
            a.setInterpolator(new PathInterpolator(0.45f, 0f, 0.2f, 1f));
            a.addUpdateListener(v -> setT((float) v.getAnimatedValue()));
            a.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator x) {
                    end.run();
                }
            });
            a.start();
        }

        /** One soft cloud (puffs over a flat base), centred on 0,0, about 220dp wide. */
        private void buildCloud() {
            float u = dp * 1.15f;
            Path p = new Path();
            p.addCircle(-58 * u, 8 * u, 34 * u, Path.Direction.CW);
            Path q = new Path();
            q.addCircle(-16 * u, -16 * u, 46 * u, Path.Direction.CW);
            p.op(q, Path.Op.UNION);
            q.reset();
            q.addCircle(34 * u, -2 * u, 38 * u, Path.Direction.CW);
            p.op(q, Path.Op.UNION);
            q.reset();
            q.addCircle(74 * u, 14 * u, 26 * u, Path.Direction.CW);
            p.op(q, Path.Op.UNION);
            q.reset();
            q.addRoundRect(-92 * u, 6 * u, 100 * u, 40 * u, 17 * u, 17 * u, Path.Direction.CW);
            p.op(q, Path.Op.UNION);
            cloud.set(p);
        }

        private void build(int w, int h) {
            builtW = w;
            builtH = h;
            Random r = new Random(7);
            stars = new float[48 * 4];
            for (int i = 0; i < 48; i++) {
                stars[i * 4] = r.nextFloat() * w;
                stars[i * 4 + 1] = r.nextFloat() * h * 0.75f;
                stars[i * 4 + 2] = (0.6f + r.nextFloat() * 1.1f) * dp;
                stars[i * 4 + 3] = r.nextFloat() * 6.28f;
            }
            sky.setShader(new LinearGradient(0, 0, 0, h,
                    toDark ? new int[]{0xFF07060D, 0xFF030306, 0xFF000000} : new int[]{0xFF0E0C1C, 0xFF0B0A14, 0xFF0F0E13},
                    null, Shader.TileMode.CLAMP));
            cloudBack.setShader(new LinearGradient(0, -60 * dp, 0, 50 * dp, 0xFF1D1B26, 0xFF0D0C12, Shader.TileMode.CLAMP));
            cloudFront.setShader(new LinearGradient(0, -60 * dp, 0, 50 * dp, 0xFF2F2B3A, 0xFF16141D, Shader.TileMode.CLAMP));
        }

        private static float clamp(float v) {
            return Math.max(0f, Math.min(1f, v));
        }

        private static float ease(float v) {
            v = clamp(v);
            return v * v * (3f - 2f * v);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0) return;
            if (w != builtW || h != builtH) build(w, h);
            float cover = clamp(t), rev = clamp(t - 1f);

            // How solid the whole scene is: falls in, stays, then lifts off the new screen
            float scene = t <= 1f ? ease(cover / 0.55f)
                    : toDark ? 1f - ease((rev - 0.35f) / 0.65f)
                    : 1f - ease((rev - 0.62f) / 0.38f);
            if (scene <= 0f) return;
            int sa = Math.round(255 * scene);

            float mx = w / 2f, my = h * 0.42f, mr = 46 * dp;

            // Clouds: 0 = parted (off to the sides), 1 = closed over the moon
            float closed = toDark ? ease((cover - 0.3f) / 0.7f)
                    : 1f - ease((rev - 0.05f) / 0.6f);
            float drift = toDark ? rev * 0.25f : 0f;                     // after closing, they keep moving a little

            // Moon light: bright, dimming as the clouds close; leaving, it comes back brighter
            float light = toDark ? 1f - 0.85f * closed : 0.2f + 0.8f * (1f - closed);
            float rise = toDark ? (1f - ease(cover / 0.6f)) * 30 * dp : 0f;

            sky.setAlpha(sa);
            c.drawRect(0, 0, w, h, sky);

            // Stars, twinkling, dimmer behind cloud
            long now = SystemClock.uptimeMillis();
            for (int i = 0; i < stars.length; i += 4) {
                float tw = 0.55f + 0.45f * (float) Math.sin(now / 420.0 + stars[i + 3]);
                star.setAlpha(Math.round(sa * 0.8f * tw * (0.35f + 0.65f * light)));
                c.drawCircle(stars[i], stars[i + 1], stars[i + 2], star);
            }

            // Moon glow + crescent
            float gy = my + rise;
            float gr = mr * (2.6f + (toDark ? 0f : 1.2f * (1f - closed)));
            glow.setShader(new RadialGradient(mx, gy, gr,
                    new int[]{0x66F4E7C9, 0x22E8A04C, 0x00E8A04C}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            glow.setAlpha(Math.round(sa * light));
            c.drawCircle(mx, gy, gr, glow);
            c.save();
            bite.reset();
            bite.addCircle(mx + mr * 0.42f, gy - mr * 0.26f, mr * 0.84f, Path.Direction.CW);
            c.clipOutPath(bite);
            moon.setAlpha(Math.round(sa * (0.25f + 0.75f * light)));
            c.drawCircle(mx, gy, mr, moon);
            c.restore();

            // Clouds: a slow back layer, a closer front layer, from both sides
            float open = 1f - closed;
            drawCloud(c, mx - 40 * dp - open * w * 0.75f - drift * w, my + 36 * dp, 1.25f, cloudBack, sa, light, 0.9f);
            drawCloud(c, mx + 52 * dp + open * w * 0.75f + drift * w, my + 30 * dp, 1.15f, cloudBack, sa, light, 0.9f);
            drawCloud(c, mx - 70 * dp - open * w * 0.95f - drift * w * 1.4f, my + 6 * dp, 1.0f, cloudFront, sa, light, 1f);
            drawCloud(c, mx + 66 * dp + open * w * 0.95f + drift * w * 1.4f, my - 2 * dp, 0.95f, cloudFront, sa, light, 1f);

            // Leaving super dark: the moon's warm light blooms over everything
            if (!toDark && rev > 0.35f) {
                float b = ease((rev - 0.35f) / 0.5f);
                float br = Math.max(w, h) * (0.2f + 1.1f * b);
                bloom.setShader(new RadialGradient(mx, gy, br,
                        new int[]{0xFFF4E7C9, 0xCC3A2A1E, 0x000F0E13}, new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
                bloom.setAlpha(Math.round(sa * 0.55f * b));
                c.drawCircle(mx, gy, br, bloom);
            }
            if (t < 2f) postInvalidateOnAnimation();                     // the stars keep twinkling
        }

        private void drawCloud(@NonNull Canvas c, float x, float y, float scale, @NonNull Paint p,
                               int sa, float light, float alpha) {
            c.save();
            c.translate(x, y);
            c.scale(scale, scale);
            p.setAlpha(Math.round(sa * alpha));
            c.drawPath(cloud, p);
            rim.setAlpha(Math.round(sa * 0.22f * light));               // moonlight catching the edge
            c.drawPath(cloud, rim);
            c.restore();
        }
    }
}
