package in.mohammad.ramiz.confess.ui.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * What one sees from the window on the Language page: the world at night, with a soft light wherever a language is at
 * home ({@link LanguagePlaces}) and a slip of paper that says hello. {@link #fly} folds the slip into an envelope,
 * takes it to where another language is spoken, and opens it there.
 *
 * It is land only, no borders. The land comes with the app (res/raw/world_land.bin): Natural Earth's 1:50m coast,
 * public domain, simplified, in Mercator and already cut into triangles. The graphics chip draws those at any
 * closeness, so nothing is loaded and the coast stays sharp all the way through a flight; only the soft line along the
 * coast is worked out again for each picture. Nothing is drawn while nothing moves.
 */
final class WorldView extends FrameLayout {

    interface Listener {
        /** A light was tapped. */
        void onPicked(@NonNull String tag);
    }

    /** The hello stands this far under the title's line. */
    private static final float STANDS = 74, DESIGN = 390;
    /** The land in the file: from x = -5, 60 steps to a unit. */
    private static final float FROM_X = -5, STEP = 60, TOP_Y = 40, LEFT_X = 0, RIGHT_X = 1000;
    private static final int LAND_TOP = 0xFF4A3A62, LAND_MID = 0xFF3D2F52, LAND_FOOT = 0xFF2E2440, COAST = 0xFF8571A6, WATER = 0xFF6A5590, UNDER = 0xFF0B0812;
    /** From the water to the land across the coast, in dp: fades in, up to the coast, the coast, land. */
    private static final float[] ACROSS = {5, .9f, 0, -.9f};
    private static final float LOW = .2f, SMALL = .2f;
    private static final long FOLDS_MS = 170, SPRING_MS = 460, LIGHT_MS = 500;

    private final float dp;
    /** The coast: places, and which way is out to sea. */
    private float[] coast, out;
    private float[] land, band;
    private int[] landColors, bandColors;
    private short[] landParts, bandParts;

    private final Paint plain = new Paint(), sea = new Paint(), under = new Paint(), light = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(), foot = new Paint(),
            dim = new Paint();
    private final Slip slip;
    private final Pin pin;
    private final Envelope envelope;
    private final GestureDetector hand;
    @Nullable private Listener listener;
    @Nullable private float[] home;

    /** What is looked at: the middle in the world's units, and how close (dp to a unit). */
    private float x, y, zoom = 1, fit = 1, middle;
    private int bar;
    private float pinX, pinY;
    private String at = "en";
    /** How bright each language's light is: LOW … 1. */
    private final float[] lit = new float[LanguagePlaces.ALL.length];
    private boolean flying, seen = true;
    @Nullable private ValueAnimator flight, lights;
    private final Runnable setOff = this::setOff;

    @SuppressLint("ClickableViewAccessibility")                    // every language can be picked by its name under the map
    WorldView(@NonNull Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);                   // the world isn't mirrored
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        load(c);
        plain.setColor(0xFFFFFFFF);                                 // the triangles bring their own colours
        under.setColor(UNDER);
        dim.setColor(0x66000000);
        light.setShader(new RadialGradient(0, 0, 1, new int[]{0xC7FFCB82, 0x75F0A552, 0x24E28846, 0x00E28846}, new float[]{0, .3f, .65f, 1},
                Shader.TileMode.CLAMP));
        light.setBlendMode(BlendMode.SCREEN);

        pin = new Pin(c);
        addView(pin, new LayoutParams(Math.round(Pin.WIDE * dp), Math.round(Pin.WIDE * dp), Gravity.LEFT | Gravity.TOP));
        slip = new Slip(c);
        addView(slip, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        envelope = new Envelope(c);
        envelope.setAlpha(0f);
        addView(envelope, new LayoutParams(Math.round(Envelope.WIDE * dp), Math.round(Envelope.TALL * dp), Gravity.LEFT | Gravity.TOP));

        hand = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override public boolean onScroll(@Nullable MotionEvent first, @NonNull MotionEvent e, float dx, float dy) {
                if (flying) return true;
                stop(flight);
                look(x + dx / unit(), y + dy / unit(), zoom);
                return true;
            }

            @Override public boolean onSingleTapUp(@NonNull MotionEvent e) {
                String near = near(e.getX(), e.getY());
                if (near != null && listener != null) listener.onPicked(near);
                return true;
            }
        });
        Arrays.fill(lit, LOW);
    }

    void setListener(@NonNull Listener l) {
        listener = l;
    }

    /** Longitude and latitude where English says hello: the person's own country. */
    void setHome(@Nullable float[] lonLat) {
        home = lonLat;
    }

    /** Where the title's line ends. */
    void setBar(int px) {
        if (bar == px) return;
        bar = px;
        shades();
        look(x, y, zoom);
    }

    // ── The land ─────────────────────────────────────────────────────────────

    private void load(@NonNull Context c) {
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(c.getResources().openRawResource(R.raw.world_land), 1 << 15))) {
            int[] rings = new int[in.readUnsignedShort()];
            int n = 0;
            for (int i = 0; i < rings.length; i++) n += rings[i] = in.readUnsignedShort();
            coast = new float[n * 2];
            for (int i = 0; i < n * 2; i += 2) {
                coast[i] = in.readUnsignedShort() / STEP + FROM_X;
                coast[i + 1] = in.readUnsignedShort() / STEP;
            }
            landParts = new short[in.readInt()];
            for (int i = 0; i < landParts.length; i++) landParts[i] = in.readShort();
            shore(rings, n);
        } catch (IOException | RuntimeException e) {               // no land then; the lights and the hello are still there
            coast = out = new float[0];
            landParts = bandParts = new short[0];
            landColors = bandColors = new int[0];
        }
        land = new float[coast.length];
        band = new float[coast.length * ACROSS.length];
    }

    /** Colours, the way out to sea at every point, and the band along the coast that makes its edge soft. */
    private void shore(@NonNull int[] rings, int n) {
        out = new float[n * 2];
        landColors = new int[n];
        int wide = ACROSS.length;
        bandColors = new int[n * wide];
        bandParts = new short[n * (wide - 1) * 6];
        int first = 0, k = 0;
        for (int many : rings) {
            for (int j = 0; j < many; j++) {
                int i = first + j, before = first + (j + many - 1) % many, next = first + (j + 1) % many;
                float ax = coast[i * 2] - coast[before * 2], ay = coast[i * 2 + 1] - coast[before * 2 + 1];
                float bx = coast[next * 2] - coast[i * 2], by = coast[next * 2 + 1] - coast[i * 2 + 1];
                float al = Math.max(1e-4f, (float) Math.hypot(ax, ay)), bl = Math.max(1e-4f, (float) Math.hypot(bx, by));
                float nx = -(ay / al + by / bl), ny = ax / al + bx / bl, l = Math.max(1e-3f, (float) Math.hypot(nx, ny));
                nx /= l;
                ny /= l;
                float longer = Math.min(1.7f, 1f / Math.max(.3f, nx * -ay / al + ny * ax / al));       // a corner keeps the band's width
                out[i * 2] = nx * longer;
                out[i * 2 + 1] = ny * longer;

                float down = (coast[i * 2 + 1] - 150) / 540f;
                int soil = down < .55f ? ColorUtils.blendARGB(LAND_TOP, LAND_MID, Math.max(0, down / .55f)) : ColorUtils.blendARGB(LAND_MID, LAND_FOOT, Math.min(1, (down - .55f) / .45f));
                landColors[i] = soil;
                bandColors[i * wide] = WATER & 0xFFFFFF;
                bandColors[i * wide + 1] = WATER & 0xFFFFFF | 0x33000000;
                bandColors[i * wide + 2] = ColorUtils.blendARGB(soil, COAST, .55f);
                bandColors[i * wide + 3] = soil & 0xFFFFFF;

                if (edge(i) && edge(next)) continue;                                                // the end of the map isn't a coast
                for (int s = 0; s < wide - 1; s++) {
                    int a = i * wide + s, b = next * wide + s;
                    bandParts[k++] = (short) a;
                    bandParts[k++] = (short) b;
                    bandParts[k++] = (short) (a + 1);
                    bandParts[k++] = (short) (a + 1);
                    bandParts[k++] = (short) b;
                    bandParts[k++] = (short) (b + 1);
                }
            }
            first += many;
        }
        bandParts = Arrays.copyOf(bandParts, k);
    }

    private boolean edge(int i) {
        return coast[i * 2] < LEFT_X - 4.9f || coast[i * 2] > RIGHT_X + 4.9f || coast[i * 2 + 1] < TOP_Y + .05f;
    }

    // ── Looking ──────────────────────────────────────────────────────────────

    /** Pixels for one unit of the world. */
    private float unit() {
        return zoom * dp * fit;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        fit = Math.min(1.4f, w / (DESIGN * dp));
        shades();
        look(x, y, zoom);
    }

    private void shades() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        middle = bar + STANDS * dp;
        sea.setShader(new LinearGradient(0, 0, 0, h, new int[]{0xFF0F0D18, 0xFF161224, 0xFF191426}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
        shade.setShader(new LinearGradient(0, 0, 0, bar + 24 * dp, 0x8C0F0C12, 0x000F0C12, Shader.TileMode.CLAMP));
        int page = ContextCompat.getColor(getContext(), R.color.ink);
        foot.setShader(new LinearGradient(0, bar + (h - bar) * .6f, 0, h, page & 0xFFFFFF, page | 0xFF000000, Shader.TileMode.CLAMP));
    }

    /** Look at this place, this close. The world ends at its sides and in the far north and south. */
    private void look(float toX, float toY, float close) {
        zoom = close;
        float half = getWidth() / 2f / Math.max(.01f, unit());
        x = half >= 500 ? 500 : Math.max(half, Math.min(1000 - half, toX));
        y = Math.max(250, Math.min(640, toY));
        float px = getWidth() / 2f + (pinX - x) * unit(), py = middle + (pinY - y) * unit();
        pin.setTranslationX(px - pin.getLayoutParams().width / 2f);
        pin.setTranslationY(py - pin.getLayoutParams().height / 2f);
        slip.setTranslationX(px - slip.getMeasuredWidth() / 2f);
        slip.setTranslationY(py - 7 * dp - slip.getMeasuredHeight());
        boolean there = px > 40 * dp && px < getWidth() - 40 * dp && py > bar + 40 * dp && py < getHeight() - 6 * dp;
        if (seen != there) {
            seen = there;
            if (!flying) {
                slip.animate().alpha(there ? 1f : 0f).setStartDelay(0).setDuration(200).start();
                pin.animate().alpha(there ? 1f : 0f).setStartDelay(0).setDuration(200).start();
            }
        }
        invalidate();
    }

    /** Where to look for a language, and where its hello stands. English looks at the whole world from home. */
    @NonNull
    private float[] aim(@NonNull String tag) {
        LanguagePlaces.Place p = LanguagePlaces.of(tag);
        pinX = p.x;
        pinY = p.y;
        if (!"en".equals(p.tag) || home == null) return new float[]{p.lookX, p.lookY, p.zoom};
        pinX = LanguagePlaces.x(home[0]);
        pinY = LanguagePlaces.y(home[1]);
        // A little to the west of home, so that Africa and Europe are in the picture too
        return new float[]{LanguagePlaces.x(home[0] - 26), Math.max(pinY - 60 / p.zoom, Math.min(pinY + 10 / p.zoom, p.lookY)), p.zoom};
    }

    @NonNull
    String at() {
        return at;
    }

    /** Be there, without a flight. */
    void put(@NonNull String tag) {
        still();
        at = tag;
        slip.say(LanguagePlaces.of(tag).hello);
        float[] to = aim(tag);
        for (int i = 0; i < lit.length; i++) lit[i] = LanguagePlaces.ALL[i].tag.equals(tag) ? 1f : LOW;
        flying = false;
        seen = true;
        for (View v : new View[]{slip, pin}) {
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
        }
        slip.setRotation(-2f);
        envelope.setAlpha(0f);
        look(to[0], to[1], to[2]);
    }

    /** The hello goes there in an envelope. */
    void fly(@NonNull String tag) {
        if (!Motion.enabled() || getWidth() == 0) {
            put(tag);
            return;
        }
        boolean already = flying;
        flying = true;
        at = tag;
        removeCallbacks(setOff);
        stop(flight);
        slip.animate().cancel();
        slip.animate().scaleX(SMALL).scaleY(SMALL).rotation(8f).alpha(0f).setStartDelay(0).setDuration(200).setInterpolator(Motion.LEAVE).start();
        pin.animate().cancel();
        pin.animate().alpha(0f).setStartDelay(0).setDuration(160).start();
        float to = LanguagePlaces.of(tag).x;
        envelope.animate().cancel();
        if (!already) {
            envelope.setTranslationX(getWidth() / 2f - Envelope.WIDE * dp / 2f);
            envelope.setTranslationY(middle - Envelope.TALL * dp / 2f + 10 * dp);
            envelope.setScaleX(.5f);
            envelope.setScaleY(.5f);
            envelope.setRotation(0f);
        }
        envelope.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(middle - Envelope.TALL * dp / 2f).rotation(to < x ? -12f : 10f)
                .setDuration(300).setInterpolator(Motion.ARRIVE).start();
        postDelayed(setOff, FOLDS_MS);
    }

    private void setOff() {
        float[] to = aim(at);
        glow(at);
        go(to, 0, this::open);
    }

    private void open() {
        flying = false;
        slip.say(LanguagePlaces.of(at).hello);
        look(x, y, zoom);
        envelope.animate().alpha(0f).scaleX(.5f).scaleY(.5f).setDuration(200).setInterpolator(Motion.LEAVE).start();
        slip.animate().scaleX(1f).scaleY(1f).rotation(-2f).alpha(seen ? 1f : 0f).setStartDelay(0).setDuration(SPRING_MS).setInterpolator(Motion.SPRING).start();
        pin.animate().alpha(seen ? 1f : 0f).setStartDelay(0).setDuration(200).start();
    }

    /** Look at one of the parts of the world (LanguagePlaces.AREAS). */
    void area(int which) {
        if (flying) return;
        go(LanguagePlaces.AREAS[which], 800, null);
    }

    /** Over the land: a little higher on the way, the further it is the more. */
    private void go(@NonNull float[] to, long ms, @Nullable Runnable then) {
        stop(flight);
        float half = getWidth() / 2f / (to[2] * dp * fit);
        float fromX = x, fromY = y, from = zoom, toX = half >= 500 ? 500 : Math.max(half, Math.min(1000 - half, to[0])), toY = to[1];
        if (!Motion.enabled()) {
            look(toX, toY, to[2]);
            if (then != null) then.run();
            return;
        }
        float far = (float) Math.hypot(toX - fromX, toY - fromY) * Math.min(from, to[2]) / DESIGN, rise = Math.min(.55f, .12f + far * .3f);
        ValueAnimator a = flight = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ms > 0 ? ms : Math.min(1500, 800 + Math.round(far * 420)));
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(v -> {
            float p = v.getAnimatedFraction(), e = p < .5f ? 4 * p * p * p : 1f - (float) Math.pow(2 - 2 * p, 3) / 2f;
            float close = (float) (Math.exp(Math.log(from) + (Math.log(to[2]) - Math.log(from)) * e) * (1 - rise * Math.sin(Math.PI * p)));
            look(fromX + (toX - fromX) * e, fromY + (toY - fromY) * e, close);
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean stopped;

            @Override public void onAnimationCancel(@NonNull Animator x) {
                stopped = true;
            }

            @Override public void onAnimationEnd(@NonNull Animator x) {
                if (!stopped && then != null) then.run();
            }
        });
        a.start();
    }

    private void glow(@NonNull String tag) {
        stop(lights);
        float[] was = lit.clone();
        ValueAnimator a = lights = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(LIGHT_MS);
        a.addUpdateListener(v -> {
            float t = v.getAnimatedFraction();
            for (int i = 0; i < lit.length; i++) lit[i] = was[i] + ((LanguagePlaces.ALL[i].tag.equals(tag) ? 1f : LOW) - was[i]) * t;
            invalidate();
        });
        a.start();
    }

    private static void stop(@Nullable ValueAnimator a) {
        if (a != null) a.cancel();
    }

    /** Nothing moves any more. */
    void still() {
        removeCallbacks(setOff);
        stop(flight);
        stop(lights);
        slip.animate().cancel();
        pin.animate().cancel();
        envelope.animate().cancel();
    }

    @Override
    protected void onDetachedFromWindow() {
        still();
        super.onDetachedFromWindow();
    }

    // ── A finger ─────────────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return hand.onTouchEvent(e);
    }

    /** The language whose light is closest to where was tapped. */
    @Nullable
    private String near(float tapX, float tapY) {
        float wx = (tapX - getWidth() / 2f) / unit() + x, wy = (tapY - middle) / unit() + y, best = 70 * dp / unit();
        String found = null;
        for (LanguagePlaces.Place p : LanguagePlaces.ALL) {
            if ("en".equals(p.tag)) continue;                      // it's at home nearly everywhere; it has its row
            for (int i = 0; i < p.lights.length; i += 3) {
                float d = (float) Math.hypot(p.lights[i] - wx, p.lights[i + 1] - wy);
                if (d >= best) continue;
                best = d;
                found = p.tag;
            }
        }
        return found;
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0) return;
        c.save();
        c.clipRect(0, 0, w, h);
        c.drawRect(0, 0, w, h, sea);

        float k = unit(), left = w / 2f - x * k, top = middle - y * k;
        int wide = ACROSS.length, n = coast.length / 2;
        for (int i = 0, b = 0; i < n; i++) {
            float px = left + coast[i * 2] * k, py = top + coast[i * 2 + 1] * k, ox = out[i * 2] * dp, oy = out[i * 2 + 1] * dp;
            land[i * 2] = px;
            land[i * 2 + 1] = py;
            for (int s = 0; s < wide; s++) {
                band[b++] = px + ox * ACROSS[s];
                band[b++] = py + oy * ACROSS[s];
            }
        }
        if (n > 0) {
            c.save();
            c.translate(0, .8f * k);                               // it lies a little over the water
            c.drawVertices(Canvas.VertexMode.TRIANGLES, land.length, land, 0, null, 0, null, 0, landParts, 0, landParts.length, under);
            c.restore();
            c.drawVertices(Canvas.VertexMode.TRIANGLES, land.length, land, 0, null, 0, landColors, 0, landParts, 0, landParts.length, plain);
            c.drawVertices(Canvas.VertexMode.TRIANGLES, band.length, band, 0, null, 0, bandColors, 0, bandParts, 0, bandParts.length, plain);
        }
        if (ThemeTokens.superDark()) c.drawRect(0, 0, w, h, dim);

        float size = 2.7f * (float) Math.sqrt(zoom) * dp * fit;
        for (int i = 0; i < lit.length; i++) {
            float[] all = LanguagePlaces.ALL[i].lights;
            light.setAlpha(Math.round(255 * lit[i]));
            for (int j = 0; j < all.length; j += 3) {
                float px = left + all[j] * k, py = top + all[j + 1] * k, r = all[j + 2] * size;
                if (px + r < 0 || px - r > w || py + r < 0 || py - r > h) continue;
                c.save();
                c.translate(px, py);
                c.scale(r, r);
                c.drawCircle(0, 0, 1, light);
                c.restore();
            }
        }
        c.drawRect(0, 0, w, bar + 24 * dp, shade);
        c.drawRect(0, bar + (h - bar) * .6f, w, h, foot);
        c.restore();
    }

    // ── What flies ───────────────────────────────────────────────────────────

    /** A slip of paper with hello on it, pointing down to where it's said. */
    private static final class Slip extends AppCompatTextView {

        private static final float ROUND = 12, TAIL = 6;
        private final Path shape = new Path();
        private final Paint paper = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final float dp;

        Slip(@NonNull Context c) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            paper.setColor(ContextCompat.getColor(c, R.color.paper));
            setTextColor(ContextCompat.getColor(c, R.color.reader_paper_ink));
            setTypeface(ResourcesCompat.getFont(c, R.font.caveat_regular));
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 25 * dp);       // a picture: it doesn't grow with the text size
            setMaxLines(1);
            setIncludeFontPadding(false);
            setGravity(Gravity.CENTER);
            setPadding(Math.round(18 * dp), Math.round(11 * dp), Math.round(18 * dp), Math.round((12 + TAIL) * dp));
            setElevation(10 * dp);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), Math.max(0, v.getHeight() - Math.round(TAIL * dp)), ROUND * dp);
                }
            });
        }

        void say(@NonNull String hello) {
            setText(hello);
            measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            setPivotX(getMeasuredWidth() / 2f);
            setPivotY(getMeasuredHeight());
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            setPivotX(w / 2f);
            setPivotY(h);
            shape.reset();
            box.set(0, 0, w, h - TAIL * dp);
            shape.addRoundRect(box, ROUND * dp, ROUND * dp, Path.Direction.CW);
            shape.moveTo(w / 2f - 9 * dp, h - TAIL * dp - .5f);
            shape.lineTo(w / 2f + 9 * dp, h - TAIL * dp - .5f);
            shape.lineTo(w / 2f + 1.6f * dp, h - .8f * dp);
            shape.quadTo(w / 2f, h, w / 2f - 1.6f * dp, h - .8f * dp);
            shape.close();
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawPath(shape, paper);
            super.onDraw(c);
        }
    }

    /** The light the slip points to. */
    private static final class Pin extends View {

        static final float WIDE = 44;
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);

        Pin(@NonNull Context c) {
            super(c);
            dot.setColor(0xFFFFD995);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            glow.setShader(new RadialGradient(w / 2f, h / 2f, w / 2f, new int[]{0xA6FFC47A, 0x4DFFBE68, 0x00FFBE68}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float m = getWidth() / 2f;
            c.drawCircle(m, m, m, glow);
            c.drawCircle(m, m, m * 4 / (WIDE / 2f), dot);
        }
    }

    /** The Confess envelope, over its own shadow. */
    private static final class Envelope extends View {

        static final float WIDE = 72, TALL = 72;
        private static final float MARK = 42;
        private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Nullable private final Drawable mark;

        Envelope(@NonNull Context c) {
            super(c);
            mark = ContextCompat.getDrawable(c, R.drawable.logo_letty);
            shadow.setShader(new RadialGradient(0, 0, 1, 0x8C000000, 0, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (mark == null) return;
            int a = Math.round(w * MARK / WIDE), b = Math.round(a * 58f / 74);
            mark.setBounds((w - a) / 2, (h - b) / 2, (w + a) / 2, (h + b) / 2);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float w = getWidth(), h = getHeight();
            c.save();
            c.translate(w / 2, h * .74f);
            c.scale(w * .34f, h * .22f);
            c.drawCircle(0, 0, 1, shadow);
            c.restore();
            if (mark != null) mark.draw(c);
        }
    }
}
