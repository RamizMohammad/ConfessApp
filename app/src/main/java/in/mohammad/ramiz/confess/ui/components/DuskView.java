package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.content.res.AppCompatResources;

import java.util.function.Consumer;

import in.mohammad.ramiz.confess.R;

/**
 * The place where Confess begins: one evening in a valley. The sun is the wax seal. Every step of
 * joining moves the view a little, the sun lower, and lights one more window in the village; whoever
 * comes back finds it at night. The same drawing stands behind the opening, welcome, joining, unlock,
 * a slow start and maintenance, so the evening never starts over ({@link Look}).
 *
 * Each layer is drawn once and kept on the GPU; a move only shifts and fades them. Nothing runs while
 * the view stands still. The drawing is 390 wide, measured from the top.
 */
public class DuskView extends View {

    /** Where the view stands and how late it is. */
    public static final class Look {
        /** How far the land has moved up (negative) and the sun has sunk; how dark it is; the stars. */
        public final float cam, sun, night, stars;
        /** Windows lit in the village (0 to 5), Letty by the postbox, asleep, and the sun's own light. */
        public final float lit, letty, sleep, glow;

        public Look(float cam, float sun, float night, float stars, float lit, float letty, float sleep, float glow) {
            this.cam = cam;
            this.sun = sun;
            this.night = night;
            this.stars = stars;
            this.lit = lit;
            this.letty = letty;
            this.sleep = sleep;
            this.glow = glow;
        }

        @NonNull
        public float[] pack() {
            return new float[]{cam, sun, night, stars, lit, letty, sleep, glow};
        }

        @NonNull
        public static Look unpack(@NonNull float[] f) {
            return new Look(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7]);
        }

        @NonNull
        Look towards(@NonNull Look b, float p) {
            return new Look(mid(cam, b.cam, p), mid(sun, b.sun, p), mid(night, b.night, p), mid(stars, b.stars, p),
                    mid(lit, b.lit, p), mid(letty, b.letty, p), mid(sleep, b.sleep, p), mid(glow, b.glow, p));
        }

        private static float mid(float a, float b, float p) {
            return a + (b - a) * p;
        }
    }

    /** The first page, signing in, and a slow start. */
    public static final Look WELCOME = new Look(0, 0, 0f, .45f, 0, 1, 0, 1);
    public static final Look SIGN_IN = new Look(-60, 14, 0f, .45f, 0, 1, 0, 1);
    public static final Look SLOW = new Look(-90, 0, .12f, .45f, 0, 1, 0, 1);
    public static final Look PROMISES = new Look(-352, 46, .18f, .55f, 0, 1, 0, 1);
    public static final Look NAME = new Look(-360, 70, .34f, .65f, 1, 1, 0, 1);
    public static final Look BIRTHDAY = new Look(-328, 96, .52f, .78f, 2, 0, 0, 1);
    public static final Look FACE = new Look(-306, 130, .7f, .9f, 3, 0, 0, 1);
    public static final Look LOCK = new Look(-290, 170, .86f, 1f, 4, 0, 0, 1);
    public static final Look GOING_IN = new Look(-60, 230, 1f, 1f, 5, 0, 0, 1);
    public static final Look COMING_BACK = new Look(-226, 330, 1f, 1f, 5, 1, 1, 1);
    public static final Look BREAK = new Look(-190, 300, 1f, 1f, 5, 1, 1, 1);

    /** How the evening moves on. */
    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);
    private static final int INK = 0xFF0F0E13;
    /** x, y, radius and strength of each star, in tenths. */
    private static final int[] STARS = {
            2429, 2581, 12, 10, 2886, 3473, 5, 7, 3679, 2154, 13, 4, 1829, 615, 10, 7, 51, 527, 8, 9, 2986, 371, 12, 4,
            2408, 291, 5, 9, 817, 523, 14, 9, 1128, 3677, 10, 8, 799, 3570, 11, 10, 3486, 780, 8, 5, 568, 163, 8, 7,
            13, 2285, 8, 6, 3192, 1443, 8, 7, 2748, 149, 14, 4, 2924, 3081, 5, 9, 1428, 1846, 5, 4, 706, 3644, 7, 8,
            3626, 3575, 8, 6, 2046, 2742, 6, 8, 3109, 3155, 5, 10, 356, 922, 10, 9, 1326, 3483, 10, 6, 1236, 418, 6, 4,
            2688, 3863, 6, 4, 3848, 1657, 9, 5, 2316, 2989, 9, 6, 217, 3441, 5, 7, 3270, 300, 12, 10, 2459, 2802, 6, 6,
            582, 3080, 8, 6, 3897, 3118, 14, 6, 1904, 2524, 9, 5, 1575, 338, 8, 10, 3743, 2057, 9, 6, 348, 695, 12, 9,
            1409, 2793, 12, 8, 2590, 2666, 8, 8, 1095, 1463, 12, 8, 1146, 3594, 11, 7, 45, 1713, 7, 8, 1805, 2942, 11, 9,
            1357, 2133, 12, 9, 1365, 3071, 13, 8, 3807, 3651, 10, 7, 648, 3040, 13, 7, 2697, 2478, 12, 5, 3043, 1856, 11, 6,
            2433, 2738, 11, 8, 108, 372, 9, 8, 854, 2322, 11, 4, 1839, 554, 5, 4, 1238, 429, 7, 4, 1815, 1062, 11, 7,
            928, 3375, 5, 6, 1086, 1171, 6, 9, 1458, 116, 11, 4, 2126, 917, 10, 10, 3192, 1205, 12, 8, 1441, 327, 10, 7,
            3733, 3711, 10, 6, 3485, 80, 6, 7, 2399, 324, 11, 9, 1466, 1252, 7, 5,
    };
    /** Middle and reach of each window's light, in the field's drawing. */
    private static final float[][] LIGHT = {{17.9f, 97.4f, 13.8f}, {43.5f, 105.8f, 11.8f}, {68.5f, 102.6f, 14.4f}, {96.2f, 106.2f, 11.8f}, {119.4f, 98.7f, 13.1f}};
    private static final float[] CLOUD = {.34f, .26f, .3f, .36f, .34f};

    /** A layer: drawn once, then only moved and faded. */
    private static final class Layer {
        final RenderNode node = new RenderNode("dusk");
        final float top, tall;
        final Consumer<Canvas> art;

        Layer(float top, float tall, @NonNull Consumer<Canvas> art) {
            this.top = top;
            this.tall = tall;
            this.art = art;
        }
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Drawable awake, asleep;
    private final Layer stars, seal, clouds, far, farNight, near, nearNight, hill, rim;
    private final Layer[] windows = new Layer[5];
    private Shader sky, nightSky, sunLight, shade;
    private Look look = WELCOME;
    @Nullable private ValueAnimator move;
    /** Pixels in one unit of the drawing, and how much shorter than the drawing this screen is. */
    private float u, less;
    /** The seal in the sky is on its way there by itself (the opening): leave it out. */
    private boolean sunComing;

    public DuskView(@NonNull Context c) {
        this(c, null);
    }

    public DuskView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        WaxSeal.prepare(c);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        awake = AppCompatResources.getDrawable(c, R.drawable.letty_pose_wave);
        asleep = AppCompatResources.getDrawable(c, R.drawable.letty_pose_sleepy);
        stars = new Layer(0, 400, this::drawStars);
        seal = new Layer(320, 104, x -> WaxSeal.draw(x, 312, 52, 40.5f, 1f, WaxSeal.SUN));
        clouds = new Layer(200, 160, this::drawClouds);
        far = new Layer(420, 420, x -> mountains(x, false));
        farNight = new Layer(420, 420, x -> mountains(x, true));
        near = new Layer(474, 300, x -> field(x, false));
        nearNight = new Layer(474, 300, x -> field(x, true));
        hill = new Layer(490, 420, this::drawHill);
        rim = new Layer(490, 200, this::drawRim);
        for (int i = 0; i < 5; i++) {
            final int n = i;
            windows[i] = new Layer(474, 140, x -> window(x, n));
        }
    }

    // ── Moving on ────────────────────────────────────────────────────────────

    @NonNull
    public Look look() {
        return look;
    }

    public void set(@NonNull Look to) {
        if (move != null) move.cancel();
        move = null;
        look = to;
        invalidate();
    }

    /** The evening moves on to {@code to}. */
    public void go(@NonNull Look to) {
        go(to, 900);
    }

    public void go(@NonNull Look to, long ms) {
        if (move != null) move.cancel();
        move = null;
        if (!ValueAnimator.areAnimatorsEnabled() || !isAttachedToWindow() || getWidth() == 0) {
            look = to;
            invalidate();
            return;
        }
        Look from = look;
        move = ValueAnimator.ofFloat(0f, 1f);
        move.setDuration(ms);
        move.setInterpolator(MOVE);
        move.addUpdateListener(x -> {
            look = from.towards(to, (float) x.getAnimatedValue());
            invalidate();
        });
        move.start();
    }

    /** While the seal still flies up from the splash. */
    public void sunComing(boolean on) {
        sunComing = on;
        invalidate();
    }

    /** Middle of the sun and its radius in {@code at}, in this view's pixels. */
    @NonNull
    public float[] sunAt(@NonNull Look at) {
        return new float[]{312 * u, (372 + at.cam * .7f + at.sun) * u, 40.5f * u};
    }

    /** Middle of Letty by the postbox in {@code at}, and how wide she is, in this view's pixels. */
    @NonNull
    public float[] lettyAt(@NonNull Look at) {
        return new float[]{(266.6f + 23) * u, (525.8f + 20.7f + cam(at)) * u, 46 * u};
    }

    /** The land moves with the camera; on a short screen it also stands a little higher. */
    private float cam(@NonNull Look at) {
        return at.cam - less * .6f;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (move != null) move.cancel();
        move = null;
        super.onDetachedFromWindow();
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w == 0 || h == 0) return;
        u = w / 390f;
        less = Math.max(0f, 844 - h / u);
        sky = new LinearGradient(0, 0, 0, 844, new int[]{0xFF1A1224, 0xFF3A2034, 0xFF7E4640, 0xFFD98548, 0xFFF4B468},
                new float[]{0f, .2f, .38f, .55f, .66f}, Shader.TileMode.CLAMP);
        nightSky = new LinearGradient(0, 0, 0, 844, new int[]{0xFF0B0A11, 0xFF14111D, 0xFF2A1C2C, 0xFF5A3438},
                new float[]{0f, .34f, .58f, .76f}, Shader.TileMode.CLAMP);
        sunLight = new RadialGradient(0, 0, 194 * .97f, new int[]{0xBFFFDEA0, 0x59FABA6E, 0x00F0A054},
                new float[]{0f, .32f, .7f}, Shader.TileMode.CLAMP);
        shade = new LinearGradient(0, 844 * .4f, 0, 844, 0x000B0A11, 0xA80B0A11, Shader.TileMode.CLAMP);
        for (Layer l : new Layer[]{stars, seal, clouds, far, farNight, near, nearNight, hill, rim}) record(l);
        for (Layer l : windows) record(l);
    }

    private void record(@NonNull Layer l) {
        l.node.setPosition(0, 0, getWidth(), Math.max(1, Math.round(l.tall * u)));
        l.node.setUseCompositingLayer(true, null);
        RecordingCanvas c = l.node.beginRecording();
        try {
            c.scale(u, u, 0, 0);
            l.art.accept(c);
        } finally {
            l.node.endRecording();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        if (u == 0) return;
        Look at = look;
        float w = 390, h = getHeight() / u, cam = cam(at);
        fill.setAlpha(255);
        c.save();
        c.scale(u, u, 0, 0);
        if (at.night < 1f) {
            c.save();
            c.translate(0, at.cam * .55f);
            fill.setShader(sky);
            c.drawRect(0, -60, w, h + 260, fill);
            c.restore();
        }
        if (at.night > 0f) {
            fill.setShader(nightSky);
            fill.setAlpha(Math.round(255 * at.night));
            c.drawRect(0, 0, w, h, fill);
            fill.setAlpha(255);
        }
        fill.setShader(null);
        c.restore();

        layer(c, stars, 0, at.stars);
        float sy = at.cam * .7f + at.sun;
        if (372 + sy < h + 200 && at.glow > 0f) {
            c.save();
            c.scale(u, u, 0, 0);
            c.translate(312, 372 + sy);
            float s = .3f + .7f * at.glow;
            c.scale(s, s, 0, 0);
            fill.setColor(INK);
            fill.setShader(sunLight);
            fill.setAlpha(Math.round(255 * at.glow));
            c.drawCircle(0, 0, 194, fill);
            fill.setAlpha(255);
            fill.setShader(null);
            c.restore();
        }
        if (!sunComing) layer(c, seal, sy, 1f);
        layer(c, clouds, at.cam * .62f, 1f - at.night * .85f);
        layer(c, far, cam * .94f, 1f);
        layer(c, farNight, cam * .94f, at.night * .92f);
        layer(c, near, cam, 1f);
        layer(c, nearNight, cam, at.night * .92f);
        for (int i = 0; i < 5; i++) layer(c, windows[i], cam, Math.max(0f, Math.min(1f, at.lit - i)));
        layer(c, hill, cam, 1f);
        layer(c, rim, cam, 1f - at.night);
        float end = (hill.top + hill.tall + cam) * u - 1;
        if (end < getHeight()) {
            fill.setColor(INK);
            c.drawRect(0, end, getWidth(), getHeight(), fill);
        }
        if (at.night > 0f) {
            c.save();
            c.scale(u, u, 0, 0);
            fill.setShader(shade);
            fill.setAlpha(Math.round(255 * at.night));
            c.drawRect(0, 844 * .4f, w, h, fill);
            fill.setAlpha(255);
            fill.setShader(null);
            c.restore();
        }
        letty(c, awake, at, at.letty * (1f - at.sleep));
        letty(c, asleep, at, at.letty * at.sleep);
    }

    private void letty(@NonNull Canvas c, @Nullable Drawable d, @NonNull Look at, float alpha) {
        if (d == null || alpha <= 0f) return;
        float[] p = lettyAt(at);
        int hw = Math.round(p[2] / 2), hh = Math.round(p[2] * .45f);
        d.setBounds(-hw, -hh, hw, hh);
        d.setAlpha(Math.round(255 * alpha));
        c.save();
        c.translate(p[0], p[1]);
        d.draw(c);
        c.restore();
    }

    private void layer(@NonNull Canvas c, @NonNull Layer l, float dy, float alpha) {
        if (alpha <= 0f) return;
        float y = (l.top + dy) * u;
        if (y > getHeight() || y + l.tall * u < 0) return;
        c.save();
        c.translate(0, y);
        if (c.isHardwareAccelerated() && l.node.hasDisplayList()) {
            l.node.setAlpha(Math.min(1f, alpha));
            c.drawRenderNode(l.node);
        } else {                                             // a picture of the page, not the page itself
            int to = alpha >= 1f ? 0 : c.saveLayerAlpha(0, 0, getWidth(), l.tall * u, Math.round(255 * alpha));
            c.save();
            c.scale(u, u, 0, 0);
            l.art.accept(c);
            c.restore();
            if (alpha < 1f) c.restoreToCount(to);
        }
        c.restore();
    }

    // ── The layers, in the drawing's own units ───────────────────────────────

    @NonNull
    private Path shape(int res) {
        return BannerScenes.outline(getContext().getString(res));
    }

    /** Every gradient takes the paint's own alpha, so each starts from a whole colour. */
    private void across(@NonNull Canvas c, int path, float top, float bottom, int a, int b) {
        fill.setColor(INK);                                  // whole: a gradient takes the paint\'s own alpha
        fill.setShader(new LinearGradient(0, top, 0, bottom, a, b, Shader.TileMode.CLAMP));
        c.drawPath(shape(path), fill);
        fill.setShader(null);
    }

    private void drawStars(@NonNull Canvas c) {
        for (int i = 0; i < STARS.length; i += 4) {
            fill.setColor(Color.argb(Math.round(25.5f * STARS[i + 3]), 255, 244, 222));
            c.drawCircle(STARS[i] / 10f, STARS[i + 1] / 10f, STARS[i + 2] / 10f, fill);
        }
    }

    private void drawClouds(@NonNull Canvas c) {
        int[] paths = {R.string.path_dusk_cloud0, R.string.path_dusk_cloud1, R.string.path_dusk_cloud2,
                R.string.path_dusk_cloud3, R.string.path_dusk_cloud4};
        c.translate(0, -200);
        for (int i = 0; i < paths.length; i++) {
            fill.setColor(BannerScenes.alphaOf(0xFFF9C689, Math.round(255 * CLOUD[i])));
            c.drawPath(shape(paths[i]), fill);
        }
        c.translate(0, 200);
    }

    private void mountains(@NonNull Canvas c, boolean night) {
        if (night) {
            across(c, R.string.path_dusk_m1, 0, 420, 0xFF2B1C2B, 0xFF2B1C2B);
            across(c, R.string.path_dusk_m2, 0, 420, 0xFF221622, 0xFF221622);
            across(c, R.string.path_dusk_m3, 0, 420, 0xFF1A111B, 0xFF1A111B);
        } else {
            across(c, R.string.path_dusk_m1, 22, 340, 0xFFA8604C, 0xFFD98A56);
            across(c, R.string.path_dusk_m2, 58, 384, 0xFF7A4248, 0xFFB06A4C);
            across(c, R.string.path_dusk_m3, 92, 387, 0xFF58303E, 0xFF84493F);
        }
    }

    private void field(@NonNull Canvas c, boolean night) {
        if (night) {
            across(c, R.string.path_dusk_forest, 0, 118, 0xFF140D15, 0xFF140D15);
            across(c, R.string.path_dusk_field, 0, 420, 0xFF120C13, 0xFF120C13);
        } else {
            across(c, R.string.path_dusk_forest, 0, 118, 0xFF4A2833, 0xFF4A2833);
            fill.setColor(INK);                                  // whole: a gradient takes the paint\'s own alpha
            fill.setShader(new LinearGradient(0, 70, 0, 420, new int[]{0xFF4C2A36, 0xFF2A1722, 0xFF170D15},
                    new float[]{0f, .25f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(shape(R.string.path_dusk_field), fill);
            fill.setShader(null);
        }
        fill.setColor(0xFF2A1824);
        c.drawPath(shape(R.string.path_dusk_homes), fill);
        fill.setColor(0xFF1C1019);
        c.drawPath(shape(R.string.path_dusk_roofs), fill);
    }

    private void window(@NonNull Canvas c, int i) {
        int[] paths = {R.string.path_dusk_light0, R.string.path_dusk_light1, R.string.path_dusk_light2,
                R.string.path_dusk_light3, R.string.path_dusk_light4};
        float[] l = LIGHT[i];
        fill.setColor(INK);                                  // whole: a gradient takes the paint\'s own alpha
        fill.setShader(new RadialGradient(l[0], l[1], l[2], 0x99FFC870, 0x00FFC870, Shader.TileMode.CLAMP));
        c.drawCircle(l[0], l[1], l[2], fill);
        fill.setShader(null);
        fill.setColor(0xFFFFD890);
        c.drawPath(shape(paths[i]), fill);
    }

    /** The near hill with its grass and the postbox. Drawn 46 lower: the postbox stands above the hill's own top. */
    private void drawHill(@NonNull Canvas c) {
        c.translate(0, 46);
        fill.setColor(INK);                                  // whole: a gradient takes the paint\'s own alpha
        fill.setShader(new LinearGradient(0, 22, 0, 760, new int[]{0xFF23131D, 0xFF140C13, INK}, new float[]{0f, .22f, .48f}, Shader.TileMode.CLAMP));
        c.drawPath(shape(R.string.path_dusk_hill), fill);
        fill.setShader(null);
        line.setStrokeWidth(.9f);
        line.setColor(0xFF3A2028);
        c.drawPath(shape(R.string.path_dusk_grass), line);
        float x = 341.2f, y = 33.1f;
        fill.setColor(0xFF160C14);
        c.drawRoundRect(x - 10, y - 4, x + 10, y + 1, 1.5f, 1.5f, fill);
        fill.setColor(INK);                                  // whole: a gradient takes the paint\'s own alpha
        fill.setShader(new LinearGradient(x - 8, 0, x + 8, 0, new int[]{0xFFE88A62, 0xFFB5432E, 0xFF5A1F1A}, new float[]{0f, .45f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(x - 8, y - 30, x + 8, y - 3, fill);
        Path cap = new Path();
        cap.moveTo(x - 8.6f, y - 33);
        cap.quadTo(x, y - 41, x + 8.6f, y - 33);
        cap.close();
        c.drawPath(cap, fill);
        fill.setShader(null);
        fill.setColor(0xFFD0694A);
        c.drawRoundRect(x - 10, y - 33.5f, x + 10, y - 29, 2, 2, fill);
        fill.setColor(0xFFFFE2A8);
        c.drawRoundRect(x - 5.2f, y - 25, x + 5.2f, y - 23, 1, 1, fill);
        fill.setColor(0xFFF7E9D2);
        c.drawRoundRect(x - 4, y - 19, x + 4, y - 13, 1, 1, fill);
        c.translate(0, -46);
    }

    /** The last light along the hill's edge. */
    private void drawRim(@NonNull Canvas c) {
        c.translate(0, 46);
        line.setStrokeWidth(1.3f);
        line.setColor(0xFFFFFFFF);
        line.setShader(new LinearGradient(117, 0, 361, 0, new int[]{0x00F6B468, 0xB3F6B468, 0x00F6B468}, null, Shader.TileMode.CLAMP));
        c.drawPath(shape(R.string.path_dusk_rim), line);
        line.setShader(null);
        c.translate(0, -46);
    }
}
