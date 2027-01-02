package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * My room at night, over Settings. The things in it are settings and show how they are set: the lamp and the sheet
 * (paper and text), the door (lock), the bell (notifications), the phone (bottom bar), the candle (whispers), Letty
 * (help), the window (language), the books on the shelf (book pages), my picture (me). Three more show people and phones:
 * the key rack (signed-in devices), the photos on a string (close friends), the sign on the door (blocked people). Close to the door
 * three bolts show how hard a password is to guess.
 * {@link #go} walks up to one of them and back.
 *
 * The drawing is 390 wide and 300 high; everything on the desk stands on y = 246. It is lines and shapes, drawn again
 * only while something in it moves, so it is sharp from close by too. The flame, my face and Letty are small views of
 * their own: the flame's loop never redraws the room.
 */
public final class RoomView extends FrameLayout {

    /** The pages of Settings, and where one stands for each. */
    public static final int MAIN = 0, LOOK = 1, LOCK = 2, BELL = 3, BAR = 4, WHISPERS = 5, HELP = 6, BOOK = 7, LANGUAGE = 8,
            PICTURE = 9, DEVICES = 10, FRIENDS = 11, BLOCKED = 12, PASSWORD = 13, PAGES = 14;

    static final float WIDE = 390, HIGH = 300;
    private static final long WALK_MS = 700, ARRIVED_MS = 620;
    /** What one looks at (x, y), how close, and how high on the page it ends up. */
    private static final float[][] STAND = {{195, 180, 1, 180}, {150, 214, 1.9f, 172}, {326, 160, 1.85f, 172}, {284, 113, 3, 172},
            {223, 226, 4.6f, 172}, {251, 226, 3.7f, 172}, {56, 222, 2.6f, 172}, {163, 150, 2.4f, 172}, {67, 147, 3.1f, 172}, {243, 125, 4, 202},
            {284, 164.5f, 5.6f, 172}, {233, 163, FriendString.CLOSE, 172}, {DoorSign.X, DoorSign.Y, 4.9f, 172}, {DoorBolts.X, DoorBolts.Y, 4, 172}};
    /** What steps aside there: my face, the bell, the phone, the candle, the sheet, the shelf, the keys, the photos, the sign. And only at the password: three bolts. And what comes: the shade behind the title, my picture. */
    private static final int FACE = 0, RING = 1, PHONE = 2, CANDLE = 3, SHEET = 4, SHADE = 5, SHELF = 6, HUNG = 7, KEYS = 8, STRING = 9, SIGN = 10, BOLTS = 11;
    private static final float[][] SHOWN = {{1, 1, 1, 1, 1, 0, 1, 0, 1, 1, 1, 0}, {0, 1, 1, 1, 0, 1, 1, 0, 0, 0, 1, 0}, {0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0},
            {1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 1, 0}, {1, 1, 0, 0, 1, 1, 1, 0, 1, 0, 1, 0}, {1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 1, 0},
            {1, 1, 1, 1, 1, 1, 1, 0, 1, 1, 1, 0}, {0, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1, 0}, {1, 1, 1, 1, 1, 1, 1, 0, 1, 1, 1, 0},
            {0, 0, 0, 0, 0, 1, 0, 1, 0, 0, 0, 0}, {0, 0, 0, 0, 1, 1, 0, 0, 1, 0, 0, 0}, {0, 0, 0, 0, 1, 1, 0, 0, 0, 1, 0, 0},
            {0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 1, 0}, {0, 0, 0, 0, 1, 1, 0, 0, 0, 0, 0, 1}};
    /** An open door: how much narrower it looks, and how much it leans. */
    private static final float AJAR = .26f, LEAN = .0524f;

    private static final Interpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f), SWING = new PathInterpolator(.42f, 0f, .58f, 1f);
    private static final float[] SWING_AT = {0, .12f, .28f, .44f, .6f, .78f, 1}, SWING_BY = {0, 17, -14, 10, -7, 3, 0};
    private static final float[] CLAP_AT = {0, .12f, .28f, .44f, .6f, 1}, CLAP_BY = {0, -3, 3, -2, 2, 0};
    /** The books: colour, width, height. */
    private static final int[] BOOKS = {0xFF8A4634, 7, 23, 0xFFD9CDB8, 5, 20, 0xFF5B3A4C, 8, 25, 0xFFC98842, 6, 21, 0xFF3D3246, 7, 24, 0xFFA9583C, 5, 19,
            0xFFEDE6DA, 6, 22, 0xFF6B4A3A, 8, 24};

    /** How close the camera comes to my face and to Letty: they are drawn that big and only made smaller. */
    private static final float FACE_CLOSE = 3, LETTY_CLOSE = 2.6f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader wall, sky, desk, wood, light, cone, shade, brass, grey, spill;
    private final Path hills = new Path(), near = new Path(), lamp = new Path(), beam = new Path(), bell = new Path(),
            waves = new Path(), sheet = new Path(), keyhole = new Path();
    private final float[] stars = new float[16 * 4];

    private final AuraAvatarView face;
    private final FrameLayout letty;
    private final ImageView awake, asleep;
    private final Flame flame;
    private final Veil veil;
    private final KeyRack keys;
    private final FriendString friends;
    private final DoorSign sign;
    private final DoorBolts bolts;

    /** Pixels per unit of the drawing, what's free at the sides, and how far down it starts. */
    private float u = 1, side;
    private int drop, sized;

    private float x = 195, y = 180, close = 1, high = 180;
    private final float[] shown = SHOWN[MAIN].clone();

    private boolean lampOn = true, locked = true, quiet, dark;
    /** 0 … 1: the lamp's light; how dark the paper is set (it dims the lamp); how grey the bell is. */
    private float lit = 1, tone, hush;
    /** The door 0 = shut … 1 = open; the bolt 0 = across … 1 = drawn back; how much of the bolt, its holder and the light outside shows. */
    private float door, bolt, boltShown = 1, holder = 1, outside;
    /** The bell: 0 … 1 through one swing. */
    private float swing = 1;

    @Nullable private ValueAnimator walk, lamps, doors, bells, hushing;
    private final Runnable arrivedAtBell = this::ring, arrivedAtLetty = this::hop, arrivedAtKeys = this::swingKeys, arrivedAtSign = this::swingSign;

    public RoomView(@NonNull Context c) {
        this(c, null);
    }

    public RoomView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setWillNotDraw(false);
        setClipChildren(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        line.setStyle(Paint.Style.STROKE);

        wall = down(-120, 310, new int[]{0xFF17131C, 0xFF1D1721, 0xFF1A141C}, 0, .8f, 1);
        sky = down(98, 196, new int[]{0xFF15121F, 0xFF3A2A3C, 0xFF8A5444}, 0, .6f, 1);
        desk = down(246, 300, new int[]{0xFF5A3A2C, 0xFF3B2620, 0x00171116}, 0, .16f, 1);
        wood = across(306, 376, 0xFF5E3A2A, 0xFF40281F);
        light = new RadialGradient(0, 0, 1, new int[]{0x9EFFCB82, 0x4DEFA254, 0x17E28846, 0x00E28846}, new float[]{0, .3f, .65f, 1}, Shader.TileMode.CLAMP);
        cone = down(184, 246, new int[]{0x8CFFDFA6, 0x0AFFDFA6}, 0, 1);
        shade = across(150, 202, 0xFFF9D08E, 0xFFF0AB55, 0xFFC97B34);
        brass = across(271.5f, 296.5f, 0xFFFFDDA0, 0xFFE8A04C, 0xFF8F5722);
        grey = across(271.5f, 296.5f, 0xFF868686, 0xFF656565, 0xFF3A3A3A);
        spill = across(306, 246, 0xE6FFD493, 0x00FFD493);
        shapes();

        face = new AuraAvatarView(c);
        addView(face);
        letty = new FrameLayout(c);
        letty.setClipChildren(false);
        awake = pose(c, R.drawable.letty_pose_wave);
        asleep = pose(c, R.drawable.letty_pose_sleepy);
        asleep.setAlpha(0f);
        addView(letty);
        flame = new Flame(c);
        addView(flame);
        friends = new FriendString(c);
        addView(friends);
        keys = new KeyRack(this);
        sign = new DoorSign(this);
        bolts = new DoorBolts(this);
        veil = new Veil(c);
        addView(veil, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    @NonNull
    private ImageView pose(@NonNull Context c, @DrawableRes int art) {
        ImageView v = new ImageView(c);
        v.setImageResource(art);
        letty.addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        return v;
    }

    private static Shader down(float from, float to, int[] colors, float... stops) {
        return new LinearGradient(0, from, 0, to, colors, stops, Shader.TileMode.CLAMP);
    }

    private static Shader across(float from, float to, int... colors) {
        return new LinearGradient(from, 0, to, 0, colors, null, Shader.TileMode.CLAMP);
    }

    private void shapes() {
        Random r = new Random(4);
        for (int i = 0; i < stars.length; i += 4) {
            do {
                stars[i] = 24 + r.nextFloat() * 86;
                stars[i + 1] = 100 + r.nextFloat() * 46;
            } while (Math.hypot(stars[i] - 86, stars[i + 1] - 128) < 20);          // none in the moon's light
            stars[i + 2] = .4f + r.nextFloat() * .6f;
            stars[i + 3] = .4f + r.nextFloat() * .6f;
        }
        poly(hills, 22, 178, 38, 162, 52, 172, 70, 154, 92, 172, 112, 160, 112, 196, 22, 196);
        near.moveTo(22, 184);
        near.quadTo(50, 174, 76, 182);
        near.quadTo(102, 190, 112, 178);
        near.lineTo(112, 196);
        near.lineTo(22, 196);
        near.close();
        poly(lamp, 160, 158, 192, 158, 202, 186, 150, 186);
        poly(beam, 152, 184, 112, 246, 240, 246, 200, 184);
        poly(sheet, 100, 246, 108, 236, 150, 236, 146, 246);
        poly(keyhole, 316.6f, 175.5f, 318.4f, 175.5f, 319.2f, 180.5f, 315.8f, 180.5f);

        bell.moveTo(281, 106);
        bell.arcTo(281, 103, 287, 109, 180, 180, false);
        bell.cubicTo(292, 107.5f, 293.5f, 112, 293.5f, 117);
        bell.cubicTo(293.5f, 121, 295, 123, 296.5f, 124.5f);
        bell.lineTo(271.5f, 124.5f);
        bell.cubicTo(273, 123, 274.5f, 121, 274.5f, 117);
        bell.cubicTo(274.5f, 112, 276, 107.5f, 281, 106);
        bell.close();
        waves.moveTo(267, 112);
        waves.quadTo(263.5f, 118, 267, 124);
        waves.moveTo(301, 112);
        waves.quadTo(304.5f, 118, 301, 124);
    }

    private static void poly(@NonNull Path p, float... at) {
        p.moveTo(at[0], at[1]);
        for (int i = 2; i < at.length; i += 2) p.lineTo(at[i], at[i + 1]);
        p.close();
    }

    // ── Where things are ─────────────────────────────────────────────────────

    /** How far down the room starts: under a tall status bar the title would otherwise stand in it. */
    void setDrop(int px) {
        if (drop == px) return;
        drop = px;
        size(sized);
        requestLayout();
    }

    /** From a place in the drawing (seen from the door, nothing close by) to pixels of this view. */
    float toX(float at) {
        return side + at * u;
    }

    float toY(float at) {
        return drop + at * u;
    }

    float unit() {
        return u;
    }

    private void size(int w) {
        if (w == 0) return;
        sized = w;
        u = Math.min(w / WIDE, getResources().getDisplayMetrics().density * 1.25f);        // a tablet's room isn't blown up
        side = (w - WIDE * u) / 2f;
        box(face, 30 * FACE_CLOSE * u, 30 * FACE_CLOSE * u);
        box(letty, 46 * LETTY_CLOSE * u, 41.4f * LETTY_CLOSE * u);
        box(flame, Flame.WIDE * u, Flame.TALL * u);
        float near = FriendString.CLOSE * u;
        box(friends, FriendString.WIDE * near, FriendString.TALL * near);
        friends.fit(near);
        place();
    }

    private static void box(@NonNull View v, float w, float h) {
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        lp.width = Math.round(w);
        lp.height = Math.round(h);
        v.setLayoutParams(lp);
        v.setPivotX(0f);
        v.setPivotY(0f);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w != sized) size(w);
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(drop + Math.round(HIGH * u), MeasureSpec.EXACTLY));
    }

    private float px(float at) {
        return side + u * (195 + close * (at - x));
    }

    private float py(float at) {
        return drop + u * (high + close * (at - y));
    }

    /** My face, Letty and the flame follow the camera. */
    private void place() {
        put(face, 228, 110, close / FACE_CLOSE);
        face.setAlpha(shown[FACE]);
        put(letty, 32, 206, close / LETTY_CLOSE);
        put(flame, Flame.LEFT, Flame.TOP, close);
        flame.setAlpha(shown[CANDLE]);
        flame.setVisibility(shown[CANDLE] > 0f ? VISIBLE : INVISIBLE);
        put(friends, FriendString.LEFT, FriendString.TOP, close / FriendString.CLOSE);
        friends.setAlpha(shown[STRING]);
        friends.setVisibility(shown[STRING] > 0f ? VISIBLE : INVISIBLE);
        veil.shade(shown[SHADE], shown[BOLTS]);
        if (walked != null) walked.run();
        invalidate();
    }

    // My picture hangs over the drawing, on its own page (HangingPicture), and grows as one walks up to it

    @Nullable private Runnable walked;

    /** Told whenever the camera has moved. */
    void follow(@NonNull Runnable r) {
        walked = r;
        r.run();
    }

    /** How big the picture is now, where 1 is up close. */
    float hungScale() {
        return close / STAND[PICTURE][2];
    }

    /** How far its middle is from where it hangs up close, in pixels. */
    float hungX() {
        return u * close * (STAND[PICTURE][0] - x);
    }

    float hungY() {
        return u * (high - STAND[PICTURE][3] + close * (STAND[PICTURE][1] - y));
    }

    float hungShown() {
        return shown[HUNG];
    }

    /** One stands half-way to a page's thing: the screen opened on that page, and the rest is walked. */
    void near(int to) {
        x = stand(to)[0];
        y = stand(to)[1];
        close = STAND[to][2] / 2f;
        high = STAND[to][3];
        System.arraycopy(SHOWN[to], 0, shown, 0, shown.length);
        place();
    }

    private void put(@NonNull View v, float left, float top, float scale) {
        v.setTranslationX(px(left));
        v.setTranslationY(py(top));
        v.setScaleX(scale);
        v.setScaleY(scale);
    }

    // ── Moving ───────────────────────────────────────────────────────────────

    interface Step {
        void at(float part);
    }

    private static void stop(@Nullable ValueAnimator a) {
        if (a != null) a.cancel();
    }

    /** From 0 to 1, evenly; each step bends it the way it wants. */
    @Nullable
    static ValueAnimator run(@Nullable ValueAnimator before, long ms, boolean animate, @NonNull Step s) {
        stop(before);
        if (!animate || !Motion.enabled()) {
            s.at(1f);
            return null;
        }
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(ms);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(v -> s.at((float) v.getAnimatedValue()));
        a.start();
        return a;
    }

    static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    static float part(float ms, float from, float takes) {
        return Math.max(0f, Math.min(1f, (ms - from) / takes));
    }

    /** Where one stands for a page. The sign hangs on the door: with the lock off it has gone with it. */
    @NonNull
    private float[] stand(int to) {
        if (to != BLOCKED || locked) return STAND[to];
        float[] at = STAND[to].clone();
        float from = at[0] - 376;
        at[0] = 376 + from * (1f - AJAR);
        at[1] += from * LEAN;
        return at;
    }

    /** Walk up to a page's thing, or back to the middle of the room. */
    public void go(int to, boolean animate) {
        removeCallbacks(arrivedAtBell);
        removeCallbacks(arrivedAtLetty);
        removeCallbacks(arrivedAtKeys);
        removeCallbacks(arrivedAtSign);
        float[] from = {x, y, close, high}, was = shown.clone(), at = stand(to), then = SHOWN[to];
        friends.setNear(to == FRIENDS);
        walk = run(walk, WALK_MS, animate, t -> {
            float e = MOVE.getInterpolation(t), f = Math.min(1f, t * 2);
            x = mix(from[0], at[0], e);
            y = mix(from[1], at[1], e);
            close = mix(from[2], at[2], e);
            high = mix(from[3], at[3], e);
            for (int i = 0; i < shown.length; i++) shown[i] = mix(was[i], then[i], f);
            place();
        });
        if (!animate || !Motion.enabled()) return;
        if (to == BELL && !quiet) postDelayed(arrivedAtBell, ARRIVED_MS);
        if (to == HELP) postDelayed(arrivedAtLetty, 550);
        if (to == DEVICES) postDelayed(arrivedAtKeys, 500);
        if (to == BLOCKED) postDelayed(arrivedAtSign, 500);
    }

    /** The lamp comes on (the room was dark when the page opened), or it's switched by Super dark. */
    public void setLamp(boolean on, boolean animate) {
        lampOn = on;
        lamp(animate);
    }

    public void setDark(boolean on, boolean animate) {
        dark = on;
        lamp(animate);
        friends.setDark(on ? 1 : 0);
        sign.setDark(on ? 1 : 0);
        bolts.setDark(on ? 1 : 0);
        awake.animate().cancel();
        asleep.animate().cancel();
        if (animate && Motion.enabled()) {
            awake.animate().alpha(on ? 0f : 1f).setDuration(400).start();
            asleep.animate().alpha(on ? 1f : 0f).setDuration(400).start();
        } else {
            awake.setAlpha(on ? 0f : 1f);
            asleep.setAlpha(on ? 1f : 0f);
        }
    }

    private void lamp(boolean animate) {
        float from = lit, to = lampOn && !dark ? 1f : 0f;
        lamps = run(lamps, 450, animate, t -> {
            lit = mix(from, to, t);
            invalidate();
        });
    }

    /** The paper slider: 0 = bright … 1 = dark. The lamp goes with it. */
    public void setTone(float value) {
        tone = value;
        invalidate();
    }

    public void setFace(@Nullable String avatar) {
        face.setAvatar(avatar);
    }

    /** Lock on: the door shuts and the bolt slides across. Off: it opens, with the light of the hall behind it. */
    public void setLocked(boolean on, boolean animate) {
        if (locked == on) return;
        locked = on;
        float d = door, b = bolt, bs = boltShown, h = holder, o = outside;
        boolean moves = animate && Motion.enabled();
        doors = run(doors, 760, moves, t -> {
            float ms = t * 760;
            if (on) {
                door = mix(d, 0, MOVE.getInterpolation(part(ms, 0, 600)));
                outside = mix(o, 0, part(ms, 0, 500));
                bolt = mix(b, 0, MOVE.getInterpolation(part(ms, 300, 340)));
                boltShown = mix(bs, 1, part(ms, 300, 100));
                holder = mix(h, 1, part(ms, 300, 100));
            } else {
                door = mix(d, 1, MOVE.getInterpolation(part(ms, 120, 600)));
                outside = mix(o, .8f, part(ms, 200, 500));
                bolt = mix(b, 1, MOVE.getInterpolation(part(ms, 0, 200)));
                boltShown = mix(bs, 0, part(ms, 160, 100));
                holder = mix(h, 0, part(ms, 140, 100));
            }
            invalidate();
        });
    }

    /** All notifications off: the bell is grey and still. */
    public void setQuiet(boolean on, boolean animate) {
        if (quiet == on) return;
        quiet = on;
        if (on) {
            removeCallbacks(arrivedAtBell);
            stop(bells);
            swing = 1f;
        }
        float from = hush;
        hushing = run(hushing, 300, animate, t -> {
            hush = mix(from, on ? 1 : 0, t);
            invalidate();
        });
    }

    // ── Keys, photos, the sign ───────────────────────────────────────────────

    /** The phones signed in: this one first. */
    void setKeys(@NonNull java.util.List<KeyRack.Key> phones, boolean animate) {
        keys.set(phones, animate);
    }

    /** My close friends: four of them hang here. */
    void setFriends(@NonNull java.util.List<in.mohammad.ramiz.confess.data.model.Author> people, boolean animate) {
        friends.set(people, animate);
    }

    /** How many are blocked; {@code more}: at least that many. */
    void setOutside(int people, boolean more, boolean animate) {
        sign.set(people, more, animate);
    }

    /** One of the three bolts at the password. @return true if it wasn't like that already */
    boolean setBolt(int i, boolean shut, boolean animate) {
        return bolts.set(i, shut, animate);
    }

    void rattle() {
        bolts.rattle();
    }

    void shine() {
        bolts.shine();
    }

    private void swingKeys() {
        keys.swing();
    }

    private void swingSign() {
        sign.swing();
    }

    public void ring() {
        if (quiet || !Motion.enabled()) return;
        bells = run(bells, 1000, true, t -> {
            swing = t;
            invalidate();
        });
    }

    private void hop() {
        ImageView v = dark ? asleep : awake;
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() * .9f);
        float up = 3 * LETTY_CLOSE * u;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(900);
        a.setInterpolator(new LinearInterpolator());
        float[] when = {0, .25f, .5f, .75f, 1}, lean = {0, -7, 6, -3, 0}, rise = {0, -1, 0, 0, 0};
        a.addUpdateListener(p -> {
            float t = (float) p.getAnimatedValue();
            v.setRotation(along(when, lean, t));
            v.setTranslationY(up * along(when, rise, t));
        });
        a.start();
    }

    /** Between two marks the way a hand moves: slow, quick, slow. */
    static float along(float[] when, float[] what, float t) {
        for (int i = 1; i < when.length; i++) {
            if (t > when[i]) continue;
            return mix(what[i - 1], what[i], SWING.getInterpolation((t - when[i - 1]) / (when[i] - when[i - 1])));
        }
        return what[what.length - 1];
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(arrivedAtBell);
        removeCallbacks(arrivedAtLetty);
        removeCallbacks(arrivedAtKeys);
        removeCallbacks(arrivedAtSign);
        keys.end();
        sign.end();
        bolts.end();
        for (ValueAnimator a : new ValueAnimator[]{walk, lamps, doors, bells, hushing}) if (a != null) a.end();
        super.onDetachedFromWindow();
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    private void color(int c, float alpha) {
        fill.setShader(null);
        fill.setColor(c);
        fill.setAlpha(Math.round((c >>> 24) * alpha));
    }

    private void shader(@NonNull Shader s, float alpha) {
        fill.setColor(0xFF000000);
        fill.setShader(s);
        fill.setAlpha(Math.round(255 * alpha));
    }

    private void round(@NonNull Canvas c, float l, float t, float w, float h, float r) {
        c.drawRoundRect(l, t, l + w, t + h, r, r, fill);
    }

    private void stroke(int color, float width, float alpha) {
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setAlpha(Math.round((color >>> 24) * alpha));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        if (getWidth() == 0) return;
        c.save();
        c.clipRect(0, 0, getWidth(), getHeight());
        c.translate(side, drop);
        c.scale(u, u);
        c.translate(195, high);
        c.scale(close, close);
        c.translate(-x, -y);

        shader(wall, 1);
        c.drawRect(-1000, -600, 1400, 310, fill);
        window(c);
        if (shown[SHELF] >= 1f) {
            shelf(c);
        } else if (shown[SHELF] > 0f) {
            int all = c.saveLayerAlpha(120, 96, 206, 134, Math.round(255 * shown[SHELF]));
            shelf(c);
            c.restoreToCount(all);
        }
        if (shown[FACE] > 0f) {
            color(0xFFC98842, shown[FACE]);
            round(c, 222, 104, 42, 42, 4);
            color(0xFF17121A, shown[FACE]);
            round(c, 225, 107, 36, 36, 2);
        }
        door(c);
        if (shown[RING] > 0f) bell(c, shown[RING]);
        if (shown[KEYS] > 0f) keys.draw(c, shown[KEYS]);

        float glow = lit * (1f - tone * .55f);
        if (glow > 0f) {
            c.save();
            c.translate(176, 196);
            c.scale(190, 190);
            shader(light, glow);
            c.drawCircle(0, 0, 1, fill);
            c.restore();
            shader(cone, glow);
            c.drawPath(beam, fill);
        }
        shader(desk, 1);
        c.drawRect(-1000, 246, 1400, 300, fill);
        color(0xFF8A5A3C, 1);
        c.drawRect(-1000, 246, 1400, 247.6f, fill);

        color(0xFFA86C2E, 1);
        c.drawRect(174.6f, 184, 177.4f, 242, fill);
        color(0xFFC98842, 1);
        round(c, 162, 241, 28, 5, 2.5f);
        shader(shade, 1);
        c.drawPath(lamp, fill);
        if (lit < 1f) {
            color(0xFF4A3A38, 1f - lit);
            c.drawPath(lamp, fill);
        }
        if (shown[SHEET] > 0f) {
            color(0xFFEDE6DA, shown[SHEET]);
            c.drawPath(sheet, fill);
            stroke(0xFFA3978A, 1, shown[SHEET]);
            c.drawLine(111, 239.5f, 141, 239.5f, line);
            c.drawLine(109, 242.5f, 135, 242.5f, line);
        }
        if (shown[PHONE] > 0f) phone(c, shown[PHONE]);
        if (shown[CANDLE] > 0f) {
            color(0xFFF4E3C8, shown[CANDLE]);
            round(c, 248, 228, 7, 16, 1.8f);
            color(0xFFC98842, shown[CANDLE]);
            round(c, 244, 243, 15, 3, 1.5f);
            c.save();
            c.translate(251.5f, 221);
            c.scale(22, 22);
            shader(light, shown[CANDLE]);
            c.drawCircle(0, 0, 1, fill);
            c.restore();
        }
        c.restore();
    }

    private void window(@NonNull Canvas c) {
        c.save();
        c.clipRect(22, 98, 112, 196);
        shader(sky, 1);
        c.drawRect(22, 98, 112, 196, fill);
        for (int i = 0; i < stars.length; i += 4) {
            color(0xFFFFF4DE, stars[i + 3]);
            c.drawCircle(stars[i], stars[i + 1], stars[i + 2], fill);
        }
        color(0xFFF6C98A, 1);
        c.drawCircle(86, 128, 8.5f, fill);
        color(0xFFF6C98A, .14f);
        c.drawCircle(86, 128, 17, fill);
        color(0xFF5A3440, 1);
        c.drawPath(hills, fill);
        color(0xFF2A1822, 1);
        c.drawPath(near, fill);
        color(0xFFFFD890, 1);
        c.drawRect(36, 184, 38.4f, 186.4f, fill);
        c.drawRect(46, 186, 48.4f, 188.4f, fill);
        c.drawRect(58, 185, 60.4f, 187.4f, fill);
        c.restore();
        stroke(0xFF4A3028, 4, 1);
        c.drawRoundRect(22, 98, 112, 196, 4, 4, line);
        stroke(0xFF4A3028, 2.6f, 1);
        c.drawLine(67, 98, 67, 196, line);
        c.drawLine(22, 147, 112, 147, line);
        color(0xFF5A3A2C, 1);
        round(c, 16, 196, 102, 5, 2);
    }

    private void shelf(@NonNull Canvas c) {
        float at = 130;
        for (int i = 0; i < BOOKS.length; i += 3) {
            int w = BOOKS[i + 1], h = BOOKS[i + 2];
            color(BOOKS[i], 1);
            round(c, at, 128 - h, w, h, 1);
            color(0xFF000000, .22f);
            c.drawRect(at + 1.2f, 132 - h, at + w - 1.2f, 133.4f - h, fill);
            at += w + .8f;
        }
        color(0xFF5A3A2C, 1);
        round(c, 124, 128, 78, 4, 1.5f);
    }

    private void door(@NonNull Canvas c) {
        // A password is written at a shut door, also when the lock is still off
        float other = shown[BOLTS], door = this.door * (1f - other), boltShown = this.boltShown * (1f - other), holder = this.holder * (1f - other);
        color(0xFF2A1C1A, 1);
        round(c, 302, 94, 78, 152, 3);
        if (door > 0f) {                                            // the hall
            color(0xFFF8C17C, 1);
            c.drawRect(306, 98, 376, 246, fill);
        }
        c.save();
        c.clipRect(300, 60, 376, 246);
        c.translate(376, 172);
        c.scale(1f - AJAR * door, 1f);
        c.skew(0f, LEAN * door);
        c.translate(-376, -172);
        shader(wood, 1);
        c.drawRect(306, 98, 376, 246, fill);
        stroke(0xFF2F1C16, 2, 1);
        c.drawRoundRect(314, 107, 368, 163, 2, 2, line);
        c.drawRoundRect(314, 184, 368, 238, 2, 2, line);
        color(0xFFC98842, 1);
        round(c, 311, 166, 13, 17, 2);
        color(0xFFFFDDA0, 1);
        c.drawCircle(317.5f, 171, 2.6f, fill);
        color(0xFF2A1A12, 1);
        c.drawPath(keyhole, fill);
        if (shown[SIGN] > 0f) sign.draw(c, shown[SIGN], part(close, 2.5f, 2));
        c.restore();
        if (boltShown > 0f) {
            color(0xFFFFCF88, boltShown);
            round(c, 299 + 13 * bolt, 149, 19, 5.5f, 2);
        }
        if (holder > 0f) {
            color(0xFFA86C2E, holder);
            round(c, 311, 147.5f, 10, 8.5f, 2);
        }
        if (other > 0f) bolts.draw(c, other);
        if (outside > 0f && shown[SHELF] > 0f) {
            shader(spill, outside * shown[SHELF]);
            c.drawRect(246, 98, 306, 246, fill);
        }
    }

    private void bell(@NonNull Canvas c, float a) {
        stroke(0xFF8F5722, 2.2f, a);
        c.drawLine(284, 98, 284, 104, line);
        stroke(0xFF8F5722, 3, a);
        line.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(276, 98, 292, 98, line);
        c.save();
        c.rotate(along(SWING_AT, SWING_BY, swing), 284, 103);
        if (hush < 1f) {
            shader(brass, a);
            c.drawPath(bell, fill);
        }
        if (hush > 0f) {
            shader(grey, a * hush);
            c.drawPath(bell, fill);
        }
        color(hush > .5f ? 0xFF535353 : 0xFFC97B34, a);
        c.drawCircle(284 + along(CLAP_AT, CLAP_BY, swing), 127, 2.7f, fill);
        c.restore();
        if (swing < 1f) {
            stroke(0xFFF6C078, 1.5f, a * (swing < .15f ? swing / .15f : (1f - swing) / .85f));
            c.drawPath(waves, line);
        }
        line.setStrokeCap(Paint.Cap.BUTT);
    }

    private void phone(@NonNull Canvas c, float a) {
        color(0xFF0B0A0E, a);
        round(c, 214, 210, 19, 36, 3.5f);
        stroke(0xFF5E5A66, 1, a);
        c.drawRoundRect(214, 210, 233, 246, 3.5f, 3.5f, line);
        color(0xFFEDE6DA, a);
        round(c, 216.5f, 214, 14, 7, 1.5f);
        round(c, 216.5f, 223, 14, 7, 1.5f);
        color(0xFF35323F, a);
        round(c, 216, 239, 15, 4.5f, 2.2f);
        color(0xFFE8A04C, a);
        c.drawCircle(223.5f, 241.2f, 1.9f, fill);
    }

    // ── The flame ────────────────────────────────────────────────────────────

    /** Moves only while it can be seen and this window is in front; after half a minute it stands still. */
    private final class Flame extends View {

        static final float LEFT = 243.5f, TOP = 210, WIDE = 16, TALL = 18;
        private static final float FOOT_X = 251.5f, FOOT_Y = 225;

        private final float[] when = {0, .25f, .5f, .75f, 1}, wide = {1, .95f, 1.04f, .98f, 1}, tall = {1, 1.08f, .95f, 1.05f, 1}, lean = {-2, 2, 0, 3, -2};
        private final Path shape = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Nullable private ValueAnimator loop;
        private float turn;
        private final Runnable rest = this::still;

        Flame(@NonNull Context c) {
            super(c);
            paint.setColor(0xFFF9BC62);
            shape.moveTo(251.5f, 214);
            shape.cubicTo(252.3f, 217.6f, 254.7f, 219, 254.7f, 222.2f);
            shape.arcTo(248.3f, 219, 254.7f, 225.4f, 0, 180, false);
            shape.cubicTo(248.3f, 219.2f, 250.5f, 217.5f, 251.5f, 214);
            shape.close();
        }

        private void wake() {
            removeCallbacks(rest);
            if (!Motion.enabled() || !isAttachedToWindow() || !hasWindowFocus() || !isShown()) return;
            postDelayed(rest, 30_000);
            if (loop != null) return;
            loop = ValueAnimator.ofFloat(0f, 1f);
            loop.setDuration(2600);
            loop.setRepeatCount(ValueAnimator.INFINITE);
            loop.setInterpolator(new LinearInterpolator());
            loop.addUpdateListener(v -> {
                turn = (float) v.getAnimatedValue();
                invalidate();
            });
            loop.start();
        }

        private void still() {
            removeCallbacks(rest);
            if (loop != null) loop.cancel();
            loop = null;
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
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.scale(u, u);
            c.translate(-LEFT, -TOP);
            c.translate(FOOT_X, FOOT_Y);
            c.scale(along(when, wide, turn), along(when, tall, turn));
            c.rotate(along(when, lean, turn));
            c.translate(-FOOT_X, -FOOT_Y);
            c.drawPath(shape, paint);
        }
    }

    // ── The page over the room ───────────────────────────────────────────────

    /** The room goes over into the page below it; from close by, it is darker behind the title. */
    private final class Veil extends View {

        private final Paint top = new Paint(), foot = new Paint(), low = new Paint();
        private final int page;
        private float shade, close;

        Veil(@NonNull Context c) {
            super(c);
            page = ContextCompat.getColor(c, R.color.ink);
        }

        /** {@code low}: the room goes over into the page only further down: there's something to see there. */
        void shade(float alpha, float low) {
            if (shade == alpha && close == low) return;
            shade = alpha;
            close = low;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            top.setShader(new LinearGradient(0, 0, 0, drop + 150 * u, new int[]{0xF00F0C12, 0xCC0F0C12, 0x000F0C12}, new float[]{0, .48f, 1},
                    Shader.TileMode.CLAMP));
            foot.setShader(new LinearGradient(0, drop + 150 * u, 0, h, page & 0xFFFFFF, page | 0xFF000000, Shader.TileMode.CLAMP));
            low.setShader(new LinearGradient(0, drop + 222 * u, 0, drop + 272 * u, page & 0xFFFFFF, page | 0xFF000000, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float middle = drop + 150 * u;
            if (shade > 0f) {
                top.setAlpha(Math.round(255 * shade));
                c.drawRect(0, 0, getWidth(), middle, top);
            }
            if (close < 1f) {
                foot.setAlpha(Math.round(255 * (1f - close)));
                c.drawRect(0, middle, getWidth(), getHeight(), foot);
            }
            if (close > 0f) {
                low.setAlpha(Math.round(255 * close));
                c.drawRect(0, drop + 222 * u, getWidth(), getHeight(), low);
            }
        }
    }
}
