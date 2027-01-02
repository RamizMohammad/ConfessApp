package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.Random;

import in.mohammad.ramiz.confess.R;

/**
 * Draws a {@link Banner}: a two-tone wash in its colour (deep, bright or midnight; optionally blended
 * into a second colour), the pattern on top in its glow colour at the chosen strength, a soft dark band at the top (status bar / labels stay readable) and, on profiles,
 * a fade into the page at the bottom so the avatar sits on it without a hard edge.
 *
 * Every shape comes from a fixed seed per pattern, placed in fractions of the size — the same
 * banner looks the same on every phone. With {@link #setAnimated} the stars twinkle, rain falls,
 * waves roll… slowly, and only while it's on screen and the phone allows animations.
 */
public class BannerView extends View {

    /** One loop of the animation, by Banner.motion: still · slow · normal · lively. */
    private static final long[] LOOP_MS = {0, 22_000, 14_000, 8_000};
    private static final int[] FESTIVE = {0xFFF6C76A, 0xFFF2A7C3, 0xFF8FE0B8, 0xFF8AC4FF, 0xFFC7A6FF};

    @NonNull private Banner banner = Banner.of(Banner.GLOW, 3);
    /** The banner's colours after tone: glow (the pattern), mid, base; and the blend's mid / base. */
    private int gl, md, bs, md2, bs2;
    /** Pattern strength: multiplies every pattern alpha (scrims and fades stay as they are). */
    private float boost = 1f;
    /** Patterns 10–25 are illustrated scenes (BannerScenes), built for this size and colour. */
    @Nullable private BannerScenes.Scene scene;
    private boolean sceneStale = true;
    private float corner;
    private boolean fade = true;
    /** Where the fade into the page starts, as a fraction of the height. */
    private float fadeFrom = 0.5f;
    private boolean animated;
    /** Behind a whole header: a long, soft fade from the middle down to the page (Me, profiles). */
    private boolean longFade;
    /** Paint scenes off the main thread; what was asked for last, and since when the new one is showing. */
    private boolean paintsBehind;
    /** Behind a story: only the scene, without this view's own darkening. */
    private boolean clean;
    /** A scene is never painted wider than this; on sharper screens it's drawn a little larger. */
    private static final int WIDEST = 1080;
    @Nullable private Banner asked;
    private int askedW, askedH;
    private long shownAt;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wash = new Paint();
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint topScrim = new Paint();
    private final Paint bottomFade = new Paint();
    private final Paint veil = new Paint();
    private final Path path = new Path(), path2 = new Path(), clip = new Path();
    private final Matrix m = new Matrix();
    @Nullable private RadialGradient glowShader;
    private final float dp;
    private final int ink;

    /** Pattern pieces, in fractions of the view: x, y, size (dp), alpha, phase. */
    private float[] ex = new float[0], ey = new float[0], es = new float[0], ea = new float[0], ep = new float[0];
    private int[] linkA = new int[0], linkB = new int[0];

    @Nullable private ValueAnimator clock;
    private float t;

    public BannerView(Context c) {
        this(c, null);
    }

    public BannerView(Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        ink = ContextCompat.getColor(c, R.color.ink);
        if (BannerScenes.letterC == null) BannerScenes.letterC = BannerScenes.outline(c.getString(R.string.path_logo_c));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        colours();
        build();
    }

    // ── API ──────────────────────────────────────────────────────────────────

    public void setBanner(@NonNull Banner b) {
        if (b.equals(banner)) return;
        boolean newShapes = b.pattern != banner.pattern;
        boolean newClock = newShapes || b.motion != banner.motion;
        // Another speed alone keeps the painted scene.
        if (newShapes || b.colour != banner.colour || b.blend != banner.blend || b.tone != banner.tone
                || b.strength != banner.strength) sceneStale = true;
        banner = b;
        colours();
        if (newShapes) build();
        if (newClock) {
            stop();
            start();
        }
        shaders();
        invalidate();
    }

    /**
     * Like {@link #setBanner}, without a stutter for big views: a scene is painted on a background thread
     * first, then {@code ready} runs. For a view that isn't drawn yet (alpha 0): the caller fades it in.
     */
    public void prepare(@NonNull Banner b, @NonNull Runnable ready) {
        int ticket = ++job;
        setBanner(b);
        int w = getWidth(), h = getHeight();
        if (!BannerScenes.isScene(b.pattern) || w == 0 || h == 0 || !sceneStale) {
            ready.run();
            return;
        }
        BannerScenes.Palette k = new BannerScenes.Palette(gl, md, bs, md2, bs2, boost);
        float d = dp;
        PAINTER.execute(() -> {
            BannerScenes.Scene made = BannerScenes.create(b.pattern, k, w, h, d);
            MAIN.post(() -> {
                if (ticket != job || !isAttachedToWindow() || w != getWidth() || h != getHeight()) {
                    made.release();
                    if (ticket == job) ready.run();          // resized meanwhile: it paints itself on the next draw
                    return;
                }
                if (scene != null) scene.release();
                scene = made;
                sceneStale = false;
                invalidate();
                ready.run();
            });
        });
    }

    /** Still pictures of banners (the editor's cards), painted off the main thread. */
    public interface Still {
        void onStill(@NonNull android.graphics.Bitmap picture);
    }

    /** A still {@code w} by {@code h} px picture of {@code b}; {@code to} is called on the main thread. */
    public static void still(@NonNull Context c, @NonNull Banner b, int w, int h, @NonNull Still to) {
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        BannerView v = new BannerView(c);                    // the soft patterns are a few shapes: drawn right here
        v.fade = false;
        v.setBanner(b);
        if (!BannerScenes.isScene(b.pattern)) {
            v.layout(0, 0, w, h);
            v.draw(new Canvas(out));
            to.onStill(out);
            return;
        }
        BannerScenes.Palette k = new BannerScenes.Palette(v.gl, v.md, v.bs, v.md2, v.bs2, v.boost);
        float d = v.dp;
        PAINTER.execute(() -> {
            BannerScenes.Scene s = BannerScenes.create(b.pattern, k, w, h, d);
            s.draw(new Canvas(out), 0.3f);
            s.release();
            MAIN.post(() -> to.onStill(out));
        });
    }

    private static final java.util.concurrent.ExecutorService PAINTER = java.util.concurrent.Executors.newFixedThreadPool(2);
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Counts {@link #prepare} calls: only the last one is shown. */
    private int job;

    /** Palette colour → the three colours drawn, after tone; plus the blend colour. */
    private void colours() {
        int[] c = AvatarRenderer.backdropColours(banner.colour);
        gl = c[0];
        md = c[1];
        bs = c[2];
        switch (banner.tone) {
            case Banner.TONE_BRIGHT:
                gl = lighten(gl, 0.12f);
                md = lighten(md, 0.22f);
                bs = mix(bs, md, 0.5f);
                break;
            case Banner.TONE_MIDNIGHT:
                md = shade(md, 0.5f);
                bs = shade(bs, 0.45f);
                break;
            default:
                break;
        }
        if (banner.blend >= 0) {
            int[] d = AvatarRenderer.backdropColours(banner.blend);
            md2 = banner.tone == Banner.TONE_MIDNIGHT ? shade(d[1], 0.5f) : banner.tone == Banner.TONE_BRIGHT ? lighten(d[1], 0.22f) : d[1];
            bs2 = banner.tone == Banner.TONE_MIDNIGHT ? shade(d[2], 0.45f) : d[2];
        } else {
            md2 = md;
            bs2 = bs;
        }
        boost = banner.strength == Banner.SUBTLE ? 0.45f : banner.strength == Banner.BOLD ? 1.6f : 1f;
    }

    @NonNull
    public Banner getBanner() {
        return banner;
    }

    /** Rounded corners (thumbnails, the picker's preview). */
    public void setCornerRadius(float px) {
        corner = px;
        invalidate();
    }

    /** Fade the bottom into the page (profiles). Off for thumbnails. */
    public void setFadeToInk(boolean on) {
        fade = on;
        shaders();
        invalidate();
    }

    /**
     * A banner behind a whole header (avatar, name, about…) fades late, so the pattern shows
     * behind all of it and only melts into the page at the very bottom.
     */
    public void setFadeStart(float fraction) {
        fadeFrom = Math.max(0f, Math.min(0.95f, fraction));
        shaders();
        invalidate();
    }

    /** Reaches far down behind the avatar and the texts, melting into the page all the way. */
    public void setLongFade() {
        longFade = true;
        setFadeStart(0.45f);
    }

    /**
     * For a big banner whose size settles while its page loads: scenes are painted on a background thread,
     * and until the new one is ready the old one (or the plain wash) stays.
     */
    public void setPaintsBehind(boolean on) {
        paintsBehind = on;
    }

    /** No dark bands above and below: whoever holds this view sees to that (stories). */
    public void setClean(boolean on) {
        clean = on;
        invalidate();
    }

    /** Paint the scene now, though the view isn't on screen yet (the next story). */
    public void warm() {
        if (!paintsBehind || getWidth() == 0 || !BannerScenes.isScene(banner.pattern)) return;
        if (scene == null || sceneStale) paintBehind(getWidth(), getHeight());
    }

    /** Somebody else's scene comes next: the old one must not show until it's there. */
    public void forget() {
        job++;
        dropScene();
    }

    /** The dark band under the status bar; it doesn't grow with a tall header. */
    private float scrimHeight(int h) {
        return longFade ? Math.min(h * 0.38f, 72 * dp) : h * 0.38f;
    }

    private void paintBehind(int w, int h) {
        if (askedW == w && askedH == h && banner.equals(asked)) return;
        asked = banner;
        askedW = w;
        askedH = h;
        int ticket = ++job;
        Banner b = banner;
        BannerScenes.Palette k = new BannerScenes.Palette(gl, md, bs, md2, bs2, boost);
        float less = Math.min(1f, WIDEST / (float) w), d = dp * less;
        int pw = Math.round(w * less), ph = Math.round(h * less);
        PAINTER.execute(() -> {
            BannerScenes.Scene made = BannerScenes.create(b.pattern, k, pw, ph, d);
            MAIN.post(() -> {
                if (ticket != job || !b.equals(banner) || w != getWidth() || h != getHeight() || !isAttachedToWindow()) {
                    made.release();
                    if (ticket == job) {                     // nothing newer is on its way: ask again on the next draw
                        asked = null;
                        invalidate();
                    }
                    return;
                }
                if (scene == null) shownAt = android.os.SystemClock.uptimeMillis();
                else scene.release();
                scene = made;
                sceneStale = false;
                asked = null;
                invalidate();
            });
        });
    }

    /** The scene for now: the right one, the old one stretched to the new size, or the wash. */
    private void drawBehind(@NonNull Canvas c, int w, int h) {
        if (scene == null || sceneStale) paintBehind(w, h);
        if (scene == null) {
            c.drawRect(0, 0, w, h, wash);
            return;
        }
        float at = clock == null ? 0.3f : t;
        if (scene.w == w && scene.h == h) {
            scene.draw(c, at);
        } else {
            int s = c.save();
            c.scale(w / (float) scene.w, h / (float) scene.h);
            scene.draw(c, at);
            c.restoreToCount(s);
        }
        float in = (android.os.SystemClock.uptimeMillis() - shownAt) / 280f;
        if (in >= 1f || !ValueAnimator.areAnimatorsEnabled()) return;
        wash.setAlpha(Math.round(255 * (1f - Math.max(0f, in))));   // the first scene comes in over the wash
        c.drawRect(0, 0, w, h, wash);
        wash.setAlpha(255);
        postInvalidateOnAnimation();
    }

    public void setAnimated(boolean on) {
        animated = on;
        if (on) start(); else stop();
    }

    // ── Clock ────────────────────────────────────────────────────────────────

    private void start() {
        if (!animated || clock != null || !isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled()) return;
        if (banner.still()) return;                          // paper and cloth stay still
        clock = ValueAnimator.ofFloat(0f, 1f);
        clock.setDuration(LOOP_MS[banner.motion]);
        clock.setRepeatCount(ValueAnimator.INFINITE);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            t = (float) a.getAnimatedValue();
            invalidate();
        });
        clock.start();
        if (!hasWindowFocus()) clock.pause();                // starts moving once the page is in front
    }

    /** Holds still while something is open over this window; that needs the frames. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (clock == null) return;
        if (hasFocus) clock.resume(); else clock.pause();
    }

    private void stop() {
        if (clock != null) {
            clock.cancel();
            clock = null;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        dropScene();                                         // its bitmaps come back on the next draw
        super.onDetachedFromWindow();
    }

    private void dropScene() {
        if (scene != null) scene.release();
        scene = null;
        sceneStale = true;
        asked = null;
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) start(); else stop();
    }

    // ── Shapes ───────────────────────────────────────────────────────────────

    private int count() {
        switch (banner.pattern) {
            case Banner.STARS: return 120;
            case Banner.WAVES: return 5;
            case Banner.RULED: return 3;
            case Banner.LETTERS: return 16;
            case Banner.MOON: return 60;
            case Banner.RAIN: return 90;
            case Banner.CONSTELLATION: return 16;
            case Banner.DUNES: return 4;
            case Banner.BOKEH: return 20;
            default: return 0;
        }
    }

    private void build() {
        int n = count();
        Random r = new Random(7919L * (banner.pattern + 1));
        ex = new float[n];
        ey = new float[n];
        es = new float[n];
        ea = new float[n];
        ep = new float[n];
        for (int i = 0; i < n; i++) {
            ex[i] = r.nextFloat();
            ey[i] = r.nextFloat();
            es[i] = r.nextFloat();
            ea[i] = r.nextFloat();
            ep[i] = r.nextFloat();
        }
        if (banner.pattern == Banner.CONSTELLATION) {
            for (int i = 0; i < n; i++) {                    // keep them off the very edges and the fade
                ex[i] = 0.05f + ex[i] * 0.9f;
                ey[i] = 0.12f + ey[i] * 0.6f;
            }
            links(n);
        }
    }

    /** Each star to its nearest neighbour after it (a drawing, not a mesh). Width ≈ 2.4 × height. */
    private void links(int n) {
        int[] a = new int[n], b = new int[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            int best = -1;
            float bd = Float.MAX_VALUE;
            for (int j = 0; j < n; j++) {
                if (j == i) continue;
                float dx = (ex[i] - ex[j]) * 2.4f, dy = ey[i] - ey[j];
                float d = dx * dx + dy * dy;
                if (d < bd) {
                    bd = d;
                    best = j;
                }
            }
            if (best >= 0 && bd < 0.12f) {
                a[k] = i;
                b[k] = best;
                k++;
            }
        }
        linkA = java.util.Arrays.copyOf(a, k);
        linkB = java.util.Arrays.copyOf(b, k);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        sceneStale = true;
        shaders();
        warm();
    }

    private void shaders() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float keep = boost;
        boost = 1f;                                          // the wash and fades never change strength
        wash.setShader(banner.light()                       // paper from the first frame: its words are dark
                ? new LinearGradient(0, 0, w, h, 0xFFF1EBE0, 0xFFCDBFAA, Shader.TileMode.CLAMP)
                : banner.blend >= 0
                ? new LinearGradient(0, 0, w, h * 1.2f,
                        new int[]{shade(md, 0.62f), mix(shade(md, 0.42f), shade(md2, 0.42f), 0.5f), mix(bs, bs2, 0.85f)},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP)
                : new LinearGradient(0, 0, w * 0.6f, h * 1.4f,
                        new int[]{shade(md, 0.62f), shade(md, 0.38f), bs}, new float[]{0f, 0.45f, 1f},
                        Shader.TileMode.CLAMP));
        glowShader = new RadialGradient(0, 0, 1f,
                new int[]{alpha(gl, Math.round(150 * keep)), alpha(gl, Math.round(40 * keep)), alpha(gl, 0)},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        glowPaint.setShader(glowShader);
        veil.setShader(new LinearGradient(0, h * 0.45f, 0, h, new int[]{alpha(ink, 0), alpha(ink, 70), alpha(ink, 0)},
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        topScrim.setShader(new LinearGradient(0, 0, 0, scrimHeight(h), alpha(ink, 120), alpha(ink, 0), Shader.TileMode.CLAMP));
        bottomFade.setShader(fade && longFade
                ? new LinearGradient(0, h * fadeFrom, 0, h,
                new int[]{alpha(ink, 0), alpha(ink, 107), alpha(ink, 204), alpha(ink, 242), ink},
                new float[]{0f, 0.27f, 0.55f, 0.78f, 1f}, Shader.TileMode.CLAMP)
                : fade
                ? new LinearGradient(0, h * fadeFrom, 0, h, new int[]{alpha(ink, 0), alpha(ink, 140), ink},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP)
                : new LinearGradient(0, h * 0.5f, 0, h, alpha(ink, 0), alpha(ink, 90), Shader.TileMode.CLAMP));
        boost = keep;
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (wash.getShader() == null) shaders();
        int save = c.save();
        if (corner > 0) {
            clip.reset();
            clip.addRoundRect(0, 0, w, h, corner, corner, Path.Direction.CW);
            c.clipPath(clip);
        }
        float tau = (float) (Math.PI * 2);
        float keep = boost;
        if (BannerScenes.isScene(banner.pattern) && paintsBehind) {
            drawBehind(c, w, h);
        } else if (BannerScenes.isScene(banner.pattern)) {
            if (scene == null || sceneStale) {
                if (scene != null) scene.release();
                scene = BannerScenes.create(banner.pattern,
                        new BannerScenes.Palette(gl, md, bs, md2, bs2, boost), w, h, dp);
                sceneStale = false;
            }
            scene.draw(c, clock == null ? 0.3f : t);
        } else {
            c.drawRect(0, 0, w, h, wash);
        }
        switch (BannerScenes.isScene(banner.pattern) ? -1 : banner.pattern) {
            case -1: break;
            case Banner.STARS: glow(c, w * 0.75f, h * 0.2f, w * 0.55f); stars(c, w, h, ex.length, 1f); sparkles(c, w, h); break;
            case Banner.WAVES: glow(c, w * 0.2f, h * 0.15f, w * 0.6f); waves(c, w, h, tau); break;
            case Banner.RULED: glow(c, w * 0.85f, h * 0.1f, w * 0.5f); ruled(c, w, h); break;
            case Banner.LETTERS: glow(c, w * 0.3f, h * 0.3f, w * 0.6f); letters(c, w, h, tau); break;
            case Banner.MOON: moon(c, w, h); break;
            case Banner.RAIN: glow(c, w * 0.5f, 0, w * 0.7f); rain(c, w, h); break;
            case Banner.CONSTELLATION: glow(c, w * 0.65f, h * 0.35f, w * 0.5f); constellation(c, w, h, tau); break;
            case Banner.DUNES: dunes(c, w, h, tau); break;
            case Banner.BOKEH: bokeh(c, w, h, tau); break;
            default:                                         // GLOW: two soft lights drifting
                glow(c, w * (0.25f + 0.06f * (float) Math.sin(tau * t)), h * (0.4f + 0.1f * (float) Math.cos(tau * t)), w * 0.7f);
                glow(c, w * (0.82f - 0.05f * (float) Math.sin(tau * t)), h * 0.2f, w * 0.45f);
                arcs(c, w, h);
        }
        if (clean) {
            c.restoreToCount(save);
            return;
        }
        boost = 1f;                                          // scrims and fades at their own strength
        if (fade && banner.light()) c.drawColor(alpha(ink, 80));   // light names lie on this one
        c.drawRect(0, 0, w, scrimHeight(h), topScrim);
        if (fade && fadeFrom > 0.6f) c.drawRect(0, 0, w, h, veil);
        c.drawRect(0, h * (fade ? fadeFrom : 0.5f), w, h, bottomFade);
        boost = keep;
        c.restoreToCount(save);
    }

    private void glow(Canvas c, float x, float y, float radius) {
        if (glowShader == null) return;
        m.setScale(radius, radius);
        m.postTranslate(x, y);
        glowShader.setLocalMatrix(m);
        c.drawCircle(x, y, radius, glowPaint);
    }

    /** Faint rings around the first light (GLOW). */
    private void arcs(Canvas c, int w, int h) {
        line.setStrokeWidth(dp);
        for (int i = 1; i <= 4; i++) {
            line.setColor(alpha(gl, 46 - i * 8));
            c.drawCircle(w * 0.25f, h * 0.4f, h * 0.28f * i, line);
        }
    }

    private float twinkle(int i, float speed) {
        if (clock == null) return 1f;
        return 0.55f + 0.45f * (float) Math.sin(Math.PI * 2 * (t * speed + ep[i]));
    }

    private void stars(Canvas c, int w, int h, int n, float scale) {
        int g = gl;
        for (int i = 0; i < n; i++) {
            float r = (0.5f + es[i] * 1.2f) * dp * scale;
            fill.setColor(alpha(lighten(g, 0.5f), (int) ((60 + ea[i] * 190) * twinkle(i, 3))));
            c.drawCircle(ex[i] * w, ey[i] * h * 0.9f, r, fill);
        }
    }

    private void sparkles(Canvas c, int w, int h) {
        int g = lighten(gl, 0.6f);
        for (int i = 0; i < 5; i++) {
            float x = ex[i] * w, y = (0.1f + ey[i] * 0.5f) * h, s = (4f + es[i] * 4f) * dp * twinkle(i, 2);
            fill.setColor(alpha(g, 230));
            path.reset();
            path.moveTo(x, y - s);
            path.quadTo(x, y, x + s, y);
            path.quadTo(x, y, x, y + s);
            path.quadTo(x, y, x - s, y);
            path.quadTo(x, y, x, y - s);
            path.close();
            c.drawPath(path, fill);
        }
    }

    private void waves(Canvas c, int w, int h, float tau) {
        float step = Math.max(4f, 6f * dp);
        for (int i = 0; i < ex.length; i++) {
            float base = h * (0.3f + i * 0.13f), amp = h * (0.05f + 0.03f * es[i]);
            float k = tau * (0.8f + ex[i] * 0.9f) / w;
            float ph = tau * ep[i] + tau * t * (i % 2 == 0 ? 1 : -1);
            path.reset();
            path.moveTo(0, h);
            for (float x = 0; x <= w + step; x += step) {
                path.lineTo(x, base + amp * (float) Math.sin(k * x + ph));
            }
            path.lineTo(w, h);
            path.close();
            fill.setColor(alpha(mix(gl, md, i / 4f), 34 + i * 9));
            c.drawPath(path, fill);
        }
    }

    /** Letter paper: ruled lines, a margin, three lines of "handwriting" and a wax seal. */
    private void ruled(Canvas c, int w, int h) {
        float gap = 20 * dp;
        line.setStrokeWidth(dp);
        line.setColor(alpha(gl, 34));
        for (float y = 30 * dp; y < h; y += gap) c.drawLine(0, y, w, y, line);
        float mx = w * 0.12f;
        line.setColor(alpha(gl, 90));
        c.drawLine(mx, 0, mx, h, line);
        c.drawLine(mx + 3 * dp, 0, mx + 3 * dp, h, line);
        line.setStrokeWidth(1.6f * dp);
        line.setColor(alpha(lighten(gl, 0.3f), 120));
        for (int i = 0; i < ex.length; i++) {
            float y = 30 * dp + gap * (i + 1) - 4 * dp, end = mx + 14 * dp + w * (0.25f + 0.35f * ex[i]);
            path.reset();
            path.moveTo(mx + 14 * dp, y);
            for (float x = mx + 14 * dp; x < end; x += 5 * dp) {
                path.lineTo(x, y - (float) Math.abs(Math.sin(x / (3.2f * dp) + ep[i] * 6)) * 5 * dp);
            }
            c.drawPath(path, line);
        }
        float sx = w * 0.86f, sy = h * 0.34f, sr = 17 * dp;
        fill.setColor(alpha(md, 235));
        c.drawCircle(sx, sy, sr, fill);
        line.setStrokeWidth(1.4f * dp);
        line.setColor(alpha(gl, 170));
        c.drawCircle(sx, sy, sr * 0.68f, line);
        heart(c, sx, sy, sr * 0.34f, alpha(lighten(gl, 0.2f), 220));
    }

    private void heart(Canvas c, float x, float y, float s, int colour) {
        path.reset();
        path.moveTo(x, y + s);
        path.cubicTo(x - s * 1.6f, y - s * 0.2f, x - s * 0.6f, y - s * 1.4f, x, y - s * 0.4f);
        path.cubicTo(x + s * 0.6f, y - s * 1.4f, x + s * 1.6f, y - s * 0.2f, x, y + s);
        path.close();
        fill.setColor(colour);
        c.drawPath(path, fill);
    }

    private void letters(Canvas c, int w, int h, float tau) {
        line.setStrokeWidth(1.5f * dp);
        for (int i = 0; i < ex.length; i++) {
            float s = (18 + es[i] * 18) * dp, hh = s * 0.66f;
            float drift = clock == null ? 0f : 3 * dp * (float) Math.sin(tau * (2 * t + ep[i]));
            c.save();
            c.translate(ex[i] * w, ey[i] * h * 0.85f + drift);
            c.rotate(-30 + ep[i] * 60);
            line.setColor(alpha(lighten(gl, 0.2f), (int) (50 + ea[i] * 110)));
            c.drawRoundRect(-s / 2, -hh / 2, s / 2, hh / 2, 2 * dp, 2 * dp, line);
            path.reset();
            path.moveTo(-s / 2, -hh / 2);
            path.lineTo(0, hh * 0.08f);
            path.lineTo(s / 2, -hh / 2);
            c.drawPath(path, line);
            c.restore();
        }
    }

    private void moon(Canvas c, int w, int h) {
        float cx = w * 0.78f, cy = h * 0.32f, r = h * 0.17f;
        glow(c, cx, cy, r * 4.2f);
        stars(c, w, h, ex.length, 0.9f);
        path.reset();
        path.addCircle(cx, cy, r, Path.Direction.CW);
        path2.reset();
        path2.addCircle(cx + r * 0.45f, cy - r * 0.2f, r * 0.9f, Path.Direction.CW);
        path.op(path2, Path.Op.DIFFERENCE);
        fill.setColor(alpha(lighten(gl, 0.45f), 245));
        c.drawPath(path, fill);
        hills(c, w, h, 0.66f, mix(md, bs, 0.5f), 0.05f);
        hills(c, w, h, 0.76f, shade(bs, 0.8f), 0.6f);
    }

    private void hills(Canvas c, int w, int h, float top, int colour, float shift) {
        path.reset();
        path.moveTo(0, h);
        path.lineTo(0, h * (top + 0.06f));
        path.cubicTo(w * (0.25f + shift * 0.2f), h * (top - 0.08f), w * 0.45f, h * (top + 0.12f), w * 0.68f, h * top);
        path.cubicTo(w * 0.82f, h * (top - 0.05f), w * 0.92f, h * (top + 0.02f), w, h * (top - 0.02f));
        path.lineTo(w, h);
        path.close();
        fill.setColor(colour);
        c.drawPath(path, fill);
    }

    private void rain(Canvas c, int w, int h) {
        int g = lighten(gl, 0.3f);
        line.setStrokeWidth(1.2f * dp);
        for (int i = 0; i < ex.length; i++) {
            float len = (10 + es[i] * 16) * dp, speed = 2f + ep[i] * 2f;
            float y = ((ey[i] + t * speed) % 1f) * (h + len) - len;
            float x = ex[i] * (w + h * 0.3f) - (y + len) * 0.28f;
            line.setColor(alpha(g, (int) (40 + ea[i] * 110)));
            c.drawLine(x, y, x + len * 0.28f, y + len, line);
        }
    }

    private void constellation(Canvas c, int w, int h, float tau) {
        int g = lighten(gl, 0.4f);
        line.setStrokeWidth(dp);
        line.setColor(alpha(g, 70));
        for (int k = 0; k < linkA.length; k++) {
            int i = linkA[k], j = linkB[k];
            c.drawLine(ex[i] * w, ey[i] * h, ex[j] * w, ey[j] * h, line);
        }
        for (int i = 0; i < ex.length; i++) {
            float r = (1.6f + es[i] * 1.6f) * dp, tw = twinkle(i, 2);
            fill.setColor(alpha(g, (int) (40 * tw)));
            c.drawCircle(ex[i] * w, ey[i] * h, r * 3.2f, fill);
            fill.setColor(alpha(g, (int) (160 + 90 * tw)));
            c.drawCircle(ex[i] * w, ey[i] * h, r, fill);
        }
    }

    private void dunes(Canvas c, int w, int h, float tau) {
        glow(c, w * 0.7f, h * 0.18f, w * 0.5f);
        for (int i = 0; i < ex.length; i++) {
            float top = h * (0.3f + 0.14f * i), sway = clock == null ? 0f : 0.03f * (float) Math.sin(tau * (t + i * 0.25f));
            path.reset();
            path.moveTo(0, h);
            path.lineTo(0, top + h * 0.08f * (ex[i] - 0.5f));
            path.cubicTo(w * (0.3f + sway), top - h * (0.1f + 0.06f * es[i]), w * (0.6f - sway), top + h * 0.12f,
                    w, top - h * 0.04f * ep[i]);
            path.lineTo(w, h);
            path.close();
            fill.setColor(mix(alpha(gl, 120), bs, i / 3f));
            c.drawPath(path, fill);
        }
    }

    private void bokeh(Canvas c, int w, int h, float tau) {
        int g = gl;
        glow(c, w * 0.5f, h * 0.3f, w * 0.6f);
        line.setStrokeWidth(dp);
        for (int i = 0; i < ex.length; i++) {
            float r = (8 + es[i] * 36) * dp;
            float dx = clock == null ? 0f : 6 * dp * (float) Math.cos(tau * (t + ep[i]));
            float dy = clock == null ? 0f : 6 * dp * (float) Math.sin(tau * (t + ep[i]));
            int al = (int) (16 + ea[i] * 44);
            fill.setColor(alpha(g, al));
            c.drawCircle(ex[i] * w + dx, ey[i] * h * 0.85f + dy, r, fill);
            line.setColor(alpha(g, al + 30));
            c.drawCircle(ex[i] * w + dx, ey[i] * h * 0.85f + dy, r, line);
        }
    }

    // ── Colour ───────────────────────────────────────────────────────────────

    /** {@code c} at alpha {@code a}, scaled by the pattern strength while a pattern is drawn. */
    private int alpha(int c, int a) {
        int v = Math.round(a * boost);
        return (Math.max(0, Math.min(255, v)) << 24) | (c & 0x00FFFFFF);
    }

    /** Darker by {@code f} (0 = black, 1 = unchanged); keeps alpha. */
    private static int shade(int c, float f) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
    }

    private static int lighten(int c, float f) {
        return mix(c, 0xFFFFFFFF, f);
    }

    private static int mix(int a, int b, float f) {
        float g = 1f - f;
        return Color.argb((int) (Color.alpha(a) * g + Color.alpha(b) * f), (int) (Color.red(a) * g + Color.red(b) * f),
                (int) (Color.green(a) * g + Color.green(b) * f), (int) (Color.blue(a) * g + Color.blue(b) * f));
    }
}
