package in.mohammad.ramiz.confess.ui.components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.LruCache;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import java.util.Random;

import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;

/**
 * Draws an {@link AvatarSpec}: a flat, friendly illustrated face on a glowing backdrop.
 * All geometry lives in a 100 × 100 box and is scaled, so it's crisp at 28 dp and at 180 dp.
 *
 * Three ways to get it, all cached by (spec, size):
 *  - {@link #bitmap}: everything, with a moving backdrop frozen on one frame (lists, small sizes);
 *  - {@link #backdropBitmap} + {@link #figureBitmap}: the two layers a big avatar draws its
 *    moving backdrop ({@link AvatarMotion}) between.
 */
public final class AvatarRenderer {

    // ── Palettes (index = option number; keep counts in sync with AvatarSpec.Part) ──
    // New choices are only ever added at the end, so saved avatars keep their look.

    public static final int[] SKIN = {
            0xFFFFE0C7, 0xFFF6CBA5, 0xFFE8B184, 0xFFD39A68, 0xFFB57A4E, 0xFF94603B, 0xFF6F452A, 0xFF4E301E,
            0xFFFFEBDD, 0xFFC68B5E, 0xFFE2A77F, 0xFF3A2216};
    public static final int[] HAIR = {
            0xFF1E1B1A, 0xFF3B2A20, 0xFF6B4423, 0xFFA5652D, 0xFFD9B26F,
            0xFFEDE0C4, 0xFF9C9AA0, 0xFFC0485A, 0xFF4A74C0, 0xFF8A63C9,
            0xFFC9BFA4, 0xFFB5562A, 0xFFF2A7C3, 0xFF3FA6A0, 0xFFE4E6EA, 0xFF6E1F33};
    public static final int[] OUTFIT = {
            0xFFE8A04C, 0xFF8FB39A, 0xFFD2553F, 0xFF6C4F8C, 0xFF2F4A6D,
            0xFF2A2832, 0xFFEDE6DA, 0xFF3E8E8A, 0xFFD98BA3, 0xFFC9A227,
            0xFF4F8FD6, 0xFF7A1E3A, 0xFF5C7A3A, 0xFFF0A070, 0xFF9A7FD6, 0xFF8A94A6, 0xFF1C6E9A, 0xFFF6C76A};
    public static final int[] EYE = {
            0xFF1B1A20, 0xFF6B4226, 0xFF8A7A3A, 0xFF3F8A5A, 0xFF3F74B8, 0xFF7E8A96};
    /** Scarves, turbans: the hair colour slot picks the cloth (the hair is under it anyway). */
    public static final int[] CLOTH = {
            0xFF2A2832, 0xFF6B4423, 0xFF8A5A3A, 0xFFC9A227, 0xFFE8C98A,
            0xFFEDE6DA, 0xFF8A94A6, 0xFFD2553F, 0xFF2F4A6D, 0xFF6C4F8C,
            0xFFD9CDB4, 0xFFB5562A, 0xFFD98BA3, 0xFF3E8E8A, 0xFFF4F1EA, 0xFF7A1E3A};

    /** Backdrops: glow, mid, base, focus x, focus y (as a fraction of the radius). The first 12 are the old auras. */
    private static final int[][] GLOW = new int[24][];
    private static final float[][] FOCUS = new float[24][];

    static {
        Aura[] a = Aura.values();
        for (int i = 0; i < a.length; i++) {
            GLOW[i] = new int[]{a[i].glow, a[i].mid, a[i].base};
            FOCUS[i] = new float[]{a[i].focusX, a[i].focusY};
        }
        backdrop(12, 0xFFFFB38A, 0xFFD2553F, 0xFF3A1210, 0.15f, -0.25f);   // Sunset coral
        backdrop(13, 0xFFF6C9C0, 0xFFC07A72, 0xFF3A1E1C, -0.20f, -0.20f);  // Rose gold
        backdrop(14, 0xFFC8F2DC, 0xFF5FB38A, 0xFF143A2A, 0.00f, -0.30f);   // Mint day
        backdrop(15, 0xFFBFE3FF, 0xFF4F8FD6, 0xFF0E2A4E, -0.15f, -0.30f);  // Sky
        backdrop(16, 0xFFE6D8FF, 0xFF9A7FD6, 0xFF2A1E4A, 0.20f, -0.20f);   // Lavender
        backdrop(17, 0xFFFFF2A8, 0xFFE0B83A, 0xFF3A2E08, -0.10f, -0.25f);  // Lemon
        backdrop(18, 0xFFFFDCC2, 0xFFF0A070, 0xFF4A2414, 0.10f, -0.30f);   // Peach
        backdrop(19, 0xFF5FE0E8, 0xFF1C6E9A, 0xFF061A2E, 0.25f, 0.20f);    // Ocean
        backdrop(20, 0xFFA8D88A, 0xFF3E7A3A, 0xFF0E200C, -0.25f, 0.10f);   // Forest
        backdrop(21, 0xFFE07A8E, 0xFF7A1E3A, 0xFF1E0610, 0.00f, 0.25f);    // Wine
        backdrop(22, 0xFFFFFFFF, 0xFFD8DEE8, 0xFF8A94A6, -0.20f, -0.30f);  // Snow
        backdrop(23, 0xFF5A6AA8, 0xFF1A1E3E, 0xFF05060E, 0.00f, -0.35f);   // Midnight
    }

    private static void backdrop(int i, int glow, int mid, int base, float fx, float fy) {
        GLOW[i] = new int[]{glow, mid, base};
        FOCUS[i] = new float[]{fx, fy};
    }

    /** The three backdrop colours (glow, mid, base) for a choice. */
    @NonNull
    public static int[] backdropColours(int i) {
        return GLOW[Math.floorMod(i, GLOW.length)];
    }

    /** Pale backdrops get dark patterns and motion instead of light ones. */
    public static boolean lightBackdrop(int i) {
        return ColorUtils.calculateLuminance(backdropColours(i)[1]) > 0.5;
    }

    private static final int INK = 0xFF1B1A20;
    private static final int LIP = 0xFF9E3B3B;
    private static final int TONGUE = 0xFFE07A8A;
    private static final int GOLD = 0xFFE3B341;
    private static final int SILVER = 0xFFC9CED6;
    private static final int MOLE = 0xFF4A2E22;
    private static final int[] FESTIVE = {0xFFF6C76A, 0xFFF2A7C3, 0xFF8FE0B8, 0xFF8AC4FF, 0xFFC7A6FF};

    /** The frame a moving backdrop freezes on in still pictures. */
    public static final float STILL_T = 1.3f;

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    private static final int ALL = 0, BACKDROP = 1, FIGURE = 2;

    private AvatarRenderer() { }

    /** Square bitmap of the whole avatar (callers clip it to a circle). */
    @NonNull
    public static Bitmap bitmap(@NonNull AvatarSpec spec, int px) {
        return render(spec, px, ALL);
    }

    /** Just the backdrop and its pattern. */
    @NonNull
    public static Bitmap backdropBitmap(@NonNull AvatarSpec spec, int px) {
        return render(spec, px, BACKDROP);
    }

    /** Just the person, on transparent. */
    @NonNull
    public static Bitmap figureBitmap(@NonNull AvatarSpec spec, int px) {
        return render(spec, px, FIGURE);
    }

    @NonNull
    private static Bitmap render(@NonNull AvatarSpec spec, int px, int layer) {
        px = Math.max(16, px);
        String key = layer + ":" + spec.encode() + "@" + px;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(px / 100f, px / 100f);
        Painter p = new Painter(spec);
        if (layer != FIGURE) {
            p.backdrop(c);
            p.pattern(c);
        }
        if (layer == ALL && spec.moves()) {
            AvatarMotion.draw(c, spec.get(Part.MOTION), spec.hashCode(),
                    lightBackdrop(spec.get(Part.BACKDROP)), STILL_T);
        }
        if (layer != BACKDROP) p.figure(c);
        CACHE.put(key, bmp);
        return bmp;
    }

    // ── The drawing ──────────────────────────────────────────────────────────

    private static final class Painter {
        // Headwear (Part.HAT)
        static final int BEANIE = 1, CAP = 2, HEADPHONES = 3, HEADBAND = 4, BUCKET = 5, BERET = 6,
                HIJAB = 7, TURBAN = 8, FLOWERS = 9, BANDANA = 10, HOOD = 11;

        final AvatarSpec s;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        final int skin, skinShade, hair, hairShade, outfit, cloth, eye, hat;

        Painter(AvatarSpec s) {
            this.s = s;
            fill.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            skin = SKIN[s.get(Part.SKIN)];
            skinShade = ColorUtils.blendARGB(skin, Color.BLACK, 0.14f);
            hair = HAIR[s.get(Part.HAIR_COLOR)];
            hairShade = ColorUtils.blendARGB(hair, Color.BLACK, 0.25f);
            outfit = OUTFIT[s.get(Part.OUTFIT)];
            cloth = CLOTH[s.get(Part.HAIR_COLOR)];
            eye = EYE[s.get(Part.EYE_COLOR)];
            hat = s.get(Part.HAT);
        }

        void figure(Canvas c) {
            int save = c.save();
            c.scale(1.12f, 1.12f, 50f, 58f);                               // fill the circle like a portrait
            hairBack(c);
            body(c);
            hatBack(c);
            if (hat != HIJAB) {                                             // ears (a hijab covers them)
                fill(skinShade);
                c.drawCircle(29.5f, 50f, 4.6f, fill);
                c.drawCircle(70.5f, 50f, 4.6f, fill);
            }
            fill(skin);
            c.drawPath(head(), fill);
            earrings(c);
            blush(c);
            marks(c);
            beard(c);
            nose(c);
            mouth(c);
            eyes(c);
            brows(c);
            hairFront(c);
            hatFront(c);
            glasses(c);
            c.restoreToCount(save);
        }

        void fill(@ColorInt int color) {
            fill.setShader(null);
            fill.setColor(color);
        }

        void stroke(@ColorInt int color, float width) {
            stroke.setColor(color);
            stroke.setStrokeWidth(width);
        }

        static int darker(int c, float by) {
            return ColorUtils.blendARGB(c, Color.BLACK, by);
        }

        static int lighter(int c, float by) {
            return ColorUtils.blendARGB(c, Color.WHITE, by);
        }

        /** The mirror image of a path across the face's middle (x = 50). */
        static Path mirror(Path p) {
            Path m = new Path(p);
            android.graphics.Matrix flip = new android.graphics.Matrix();
            flip.setScale(-1, 1, 50, 0);
            m.transform(flip);
            return m;
        }

        static Path star(float cx, float cy, float outer, float inner) {
            Path p = new Path();
            for (int i = 0; i < 8; i++) {
                double a = -Math.PI / 2 + Math.PI * i / 4;
                float r = i % 2 == 0 ? outer : inner;
                float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
            }
            p.close();
            return p;
        }

        // ── Backdrop + pattern ──────────────────────────────────────────────

        void backdrop(Canvas c) {
            int i = s.get(Part.BACKDROP);
            int[] g = backdropColours(i);
            float[] f = FOCUS[Math.floorMod(i, FOCUS.length)];
            fill.setShader(new RadialGradient(50 + f[0] * 50, 50 + f[1] * 50, 62,
                    g, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 100, 100, fill);
            fill.setShader(null);
        }

        void pattern(Canvas c) {
            int kind = s.get(Part.PATTERN);
            if (kind == 0) return;
            int bd = s.get(Part.BACKDROP);
            boolean light = lightBackdrop(bd);
            int tone = light ? INK : Color.WHITE;
            Random r = new Random(bd * 131L + kind * 17L);
            float[] f = FOCUS[Math.floorMod(bd, FOCUS.length)];
            switch (kind) {
                case 1:                                                     // stars
                    for (int i = 0; i < 14; i++) {
                        float x = r.nextFloat() * 100, y = r.nextFloat() * 70, size = 1f + r.nextFloat() * 1.8f;
                        fill(ColorUtils.setAlphaComponent(tone, 70 + r.nextInt(90)));
                        c.drawPath(star(x, y, size, size * 0.32f), fill);
                    }
                    for (int i = 0; i < 12; i++) {
                        fill(ColorUtils.setAlphaComponent(tone, 50 + r.nextInt(80)));
                        c.drawCircle(r.nextFloat() * 100, r.nextFloat() * 80, 0.5f, fill);
                    }
                    break;
                case 2:                                                     // polka dots
                    fill(ColorUtils.setAlphaComponent(tone, 40));
                    for (int row = 0; row < 9; row++) {
                        for (int col = 0; col < 9; col++) {
                            c.drawCircle(col * 12.5f + (row % 2) * 6.25f, row * 12.5f, 2.2f, fill);
                        }
                    }
                    break;
                case 3: {                                                   // stripes
                    int save = c.save();
                    c.rotate(35, 50, 50);
                    fill(ColorUtils.setAlphaComponent(tone, 30));
                    for (float x = -60; x < 160; x += 14) c.drawRect(x, -40, x + 6, 140, fill);
                    c.restoreToCount(save);
                    break;
                }
                case 4:                                                     // waves
                    stroke(ColorUtils.setAlphaComponent(tone, 60), 1.6f);
                    for (float y = 14; y < 100; y += 9) {
                        Path w = new Path();
                        w.moveTo(-8, y);
                        for (float x = -8; x < 108; x += 16) {
                            w.quadTo(x + 4, y - 3.2f, x + 8, y);
                            w.quadTo(x + 12, y + 3.2f, x + 16, y);
                        }
                        c.drawPath(w, stroke);
                    }
                    break;
                case 5:                                                     // rain
                    stroke(ColorUtils.setAlphaComponent(tone, 80), 1f);
                    for (int i = 0; i < 28; i++) {
                        float x = r.nextFloat() * 110 - 5, y = r.nextFloat() * 100, len = 3.5f + r.nextFloat() * 3;
                        c.drawLine(x, y, x - len * 0.3f, y + len, stroke);
                    }
                    break;
                case 6:                                                     // confetti
                    for (int i = 0; i < 24; i++) {
                        fill(ColorUtils.setAlphaComponent(FESTIVE[r.nextInt(FESTIVE.length)], 210));
                        int save = c.save();
                        float x = r.nextFloat() * 100, y = r.nextFloat() * 100;
                        c.rotate(r.nextFloat() * 180, x, y);
                        c.drawRoundRect(new RectF(x - 1.4f, y - 0.6f, x + 1.4f, y + 0.6f), 0.4f, 0.4f, fill);
                        c.restoreToCount(save);
                    }
                    break;
                case 7:                                                     // grid
                    stroke(ColorUtils.setAlphaComponent(tone, 36), 0.6f);
                    for (float v = 5; v < 100; v += 10) {
                        c.drawLine(v, 0, v, 100, stroke);
                        c.drawLine(0, v, 100, v, stroke);
                    }
                    break;
                case 8: {                                                   // sunburst
                    float ox = 50 + f[0] * 50, oy = 50 + f[1] * 50;
                    fill(ColorUtils.setAlphaComponent(tone, 26));
                    for (int i = 0; i < 16; i += 2) {
                        double a0 = Math.PI * 2 * i / 16, a1 = Math.PI * 2 * (i + 1) / 16;
                        Path ray = new Path();
                        ray.moveTo(ox, oy);
                        ray.lineTo(ox + (float) Math.cos(a0) * 160, oy + (float) Math.sin(a0) * 160);
                        ray.lineTo(ox + (float) Math.cos(a1) * 160, oy + (float) Math.sin(a1) * 160);
                        ray.close();
                        c.drawPath(ray, fill);
                    }
                    break;
                }
                case 9: {                                                   // moon and clouds
                    Path moon = new Path();
                    moon.addCircle(78, 20, 8, Path.Direction.CW);
                    Path bite = new Path();
                    bite.addCircle(82.5f, 16.5f, 7, Path.Direction.CW);
                    moon.op(bite, Path.Op.DIFFERENCE);
                    fill(ColorUtils.setAlphaComponent(light ? 0xFFE0B83A : 0xFFFFF4D6, 220));
                    c.drawPath(moon, fill);
                    fill(ColorUtils.setAlphaComponent(tone, 60));
                    cloud(c, 18, 30, 1f);
                    cloud(c, 84, 62, 0.8f);
                    fill(ColorUtils.setAlphaComponent(tone, 120));
                    c.drawPath(star(26, 12, 1.6f, 0.5f), fill);
                    c.drawPath(star(62, 9, 1.2f, 0.4f), fill);
                    break;
                }
                case 10:                                                    // city lights
                    for (float x = -2; x < 102; ) {
                        float w = 7 + r.nextFloat() * 8, top = 62 + r.nextFloat() * 22;
                        fill(ColorUtils.setAlphaComponent(light ? INK : Color.BLACK, light ? 60 : 110));
                        c.drawRect(x, top, x + w, 100, fill);
                        fill(ColorUtils.setAlphaComponent(0xFFF6C76A, 190));
                        for (float wy = top + 3; wy < 98; wy += 4.5f) {
                            for (float wx = x + 1.6f; wx < x + w - 2; wx += 3.2f) {
                                if (r.nextInt(3) == 0) c.drawRect(wx, wy, wx + 1.2f, wy + 1.6f, fill);
                            }
                        }
                        x += w + 1;
                    }
                    break;
                default:                                                    // petals
                    for (int i = 0; i < 14; i++) {
                        fill(ColorUtils.setAlphaComponent(i % 2 == 0 ? 0xFF8FE0B8 : 0xFFF2A7C3, 120));
                        int save = c.save();
                        float x = r.nextFloat() * 100, y = r.nextFloat() * 100;
                        c.rotate(r.nextFloat() * 180, x, y);
                        c.drawOval(new RectF(x - 2.6f, y - 1.1f, x + 2.6f, y + 1.1f), fill);
                        c.restoreToCount(save);
                    }
                    break;
            }
        }

        void cloud(Canvas c, float x, float y, float k) {
            c.drawCircle(x - 6 * k, y + 1 * k, 4 * k, fill);
            c.drawCircle(x, y - 1.5f * k, 5.5f * k, fill);
            c.drawCircle(x + 6 * k, y + 1 * k, 4.2f * k, fill);
            c.drawRect(x - 6 * k, y + 1 * k, x + 6 * k, y + 5 * k, fill);
        }

        // ── Head + body ─────────────────────────────────────────────────────

        Path head() {
            Path p = new Path();
            switch (s.get(Part.FACE)) {
                case 1: p.addOval(new RectF(28f, 25f, 72f, 71f), Path.Direction.CW); break;            // round
                case 2: p.addOval(new RectF(30.5f, 21f, 69.5f, 73.5f), Path.Direction.CW); break;      // long
                case 3:                                                                                 // heart
                    p.moveTo(50, 23);
                    p.cubicTo(64, 23, 71.5f, 31, 71, 46);
                    p.cubicTo(70.5f, 60, 60, 72, 50, 72.5f);
                    p.cubicTo(40, 72, 29.5f, 60, 29, 46);
                    p.cubicTo(28.5f, 31, 36, 23, 50, 23);
                    p.close();
                    break;
                case 4: p.addRoundRect(new RectF(29.5f, 24f, 70.5f, 71.5f), 13, 13, Path.Direction.CW); break; // square
                default: p.addOval(new RectF(29f, 23f, 71f, 72f), Path.Direction.CW); break;           // oval
            }
            return p;
        }

        Path torso() {
            Path p = new Path();
            p.moveTo(12, 101);
            p.cubicTo(12, 85, 28, 77, 50, 77);
            p.cubicTo(72, 77, 88, 85, 88, 101);
            p.close();
            return p;
        }

        void body(Canvas c) {
            int style = s.get(Part.OUTFIT_STYLE);
            fill(skinShade);
            c.drawRect(43.5f, 62f, 56.5f, 82f, fill);                        // neck
            Path torso = torso();
            fill(outfit);
            c.drawPath(torso, fill);
            if (style == 7) {                                               // striped sweater
                int save = c.save();
                c.clipPath(torso);
                fill(lighter(outfit, 0.35f));
                for (float y = 84; y < 101; y += 6) c.drawRect(0, y, 100, y + 2.4f, fill);
                c.restoreToCount(save);
            }
            fill(darker(outfit, 0.18f));                                    // soft shoulder shading
            Path seam = new Path();
            seam.moveTo(12, 101);
            seam.cubicTo(12, 92, 16, 87, 22, 84);
            seam.cubicTo(20, 90, 20, 96, 21, 101);
            seam.close();
            c.drawPath(seam, fill);
            c.drawPath(mirror(seam), fill);
            switch (style) {
                case 1: case 7: crew(c); break;
                case 2: {                                                   // hoodie
                    fill(darker(outfit, 0.14f));
                    Path hood = new Path();
                    hood.moveTo(37, 79.5f);
                    hood.cubicTo(39, 73.5f, 61, 73.5f, 63, 79.5f);
                    hood.cubicTo(58, 77.6f, 42, 77.6f, 37, 79.5f);
                    hood.close();
                    c.drawPath(hood, fill);
                    crew(c);
                    stroke(0xFFEDE6DA, 1f);
                    c.drawLine(46.6f, 80.5f, 46f, 90f, stroke);
                    c.drawLine(53.4f, 80.5f, 54f, 90f, stroke);
                    fill(0xFFEDE6DA);
                    c.drawCircle(46f, 90.4f, 0.9f, fill);
                    c.drawCircle(54f, 90.4f, 0.9f, fill);
                    stroke(darker(outfit, 0.2f), 1f);
                    c.drawRoundRect(new RectF(38, 93, 62, 106), 3, 3, stroke);
                    break;
                }
                case 3: {                                                   // collared shirt
                    vNeck(c);
                    fill(lighter(outfit, 0.28f));
                    Path flap = new Path();
                    flap.moveTo(43.5f, 76.5f);
                    flap.lineTo(50, 84.5f);
                    flap.lineTo(44, 84.5f);
                    flap.lineTo(40, 78.8f);
                    flap.close();
                    c.drawPath(flap, fill);
                    c.drawPath(mirror(flap), fill);
                    fill(darker(outfit, 0.3f));
                    c.drawCircle(50, 89f, 0.8f, fill);
                    c.drawCircle(50, 95f, 0.8f, fill);
                    break;
                }
                case 4:                                                     // turtleneck
                    fill(darker(outfit, 0.08f));
                    c.drawRoundRect(new RectF(42.5f, 67.5f, 57.5f, 80f), 3, 3, fill);
                    stroke(darker(outfit, 0.22f), 0.8f);
                    c.drawLine(43.5f, 72f, 56.5f, 72f, stroke);
                    c.drawLine(43.5f, 75.6f, 56.5f, 75.6f, stroke);
                    break;
                case 5: {                                                   // kurta
                    crew(c);
                    fill(darker(outfit, 0.15f));
                    c.drawRect(48.6f, 80f, 51.4f, 96f, fill);
                    fill(GOLD);
                    c.drawCircle(50, 83.5f, 0.7f, fill);
                    c.drawCircle(50, 88f, 0.7f, fill);
                    c.drawCircle(50, 92.5f, 0.7f, fill);
                    stroke(ColorUtils.setAlphaComponent(GOLD, 170), 0.9f);
                    Path edge = new Path();
                    edge.moveTo(41.6f, 78.6f);
                    edge.quadTo(50, 85.4f, 58.4f, 78.6f);
                    c.drawPath(edge, stroke);
                    break;
                }
                case 6: {                                                   // open jacket over a tee
                    fill(0xFFEDE6DA);
                    Path tee = new Path();
                    tee.moveTo(42.5f, 77.5f);
                    tee.lineTo(57.5f, 77.5f);
                    tee.lineTo(55.5f, 101);
                    tee.lineTo(44.5f, 101);
                    tee.close();
                    c.drawPath(tee, fill);
                    crew(c);
                    fill(darker(outfit, 0.22f));
                    Path lapel = new Path();
                    lapel.moveTo(42.5f, 77.5f);
                    lapel.lineTo(46.5f, 101);
                    lapel.lineTo(39.5f, 101);
                    lapel.lineTo(37, 82.5f);
                    lapel.close();
                    c.drawPath(lapel, fill);
                    c.drawPath(mirror(lapel), fill);
                    break;
                }
                default: vNeck(c); break;                                   // v-neck tee
            }
        }

        void vNeck(Canvas c) {
            fill(skinShade);
            Path v = new Path();
            v.moveTo(43.5f, 77);
            v.lineTo(50, 85);
            v.lineTo(56.5f, 77);
            v.close();
            c.drawPath(v, fill);
        }

        void crew(Canvas c) {
            fill(skinShade);
            Path n = new Path();
            n.moveTo(43.5f, 77);
            n.quadTo(50, 82.4f, 56.5f, 77);
            n.close();
            c.drawPath(n, fill);
            stroke(darker(outfit, 0.2f), 1.3f);
            Path rib = new Path();
            rib.moveTo(42.6f, 77.4f);
            rib.quadTo(50, 83.6f, 57.4f, 77.4f);
            c.drawPath(rib, stroke);
        }

        void blush(Canvas c) {
            boolean rosy = s.get(Part.MARKS) == 4;
            fill(ColorUtils.setAlphaComponent(0xFFFF7A8A, rosy ? 84 : s.get(Part.SKIN) >= 4 ? 30 : 44));
            float r = rosy ? 5f : 3.6f;
            c.drawCircle(37.5f, 59f, r, fill);
            c.drawCircle(62.5f, 59f, r, fill);
        }

        void marks(Canvas c) {
            switch (s.get(Part.MARKS)) {
                case 1: {                                                   // freckles
                    fill(ColorUtils.setAlphaComponent(darker(skin, 0.35f), 170));
                    float[][] dots = {{36, 55.4f}, {38.6f, 54.4f}, {40.4f, 56.2f}, {37.4f, 57.4f}, {39.6f, 58.2f}};
                    for (float[] d : dots) {
                        c.drawCircle(d[0], d[1], 0.65f, fill);
                        c.drawCircle(100 - d[0], d[1], 0.65f, fill);
                    }
                    c.drawCircle(47.8f, 55f, 0.55f, fill);
                    c.drawCircle(52.2f, 55f, 0.55f, fill);
                    break;
                }
                case 2: fill(MOLE); c.drawCircle(61.5f, 63.5f, 0.9f, fill); break;   // mole
                case 3: fill(MOLE); c.drawCircle(42.8f, 60f, 0.85f, fill); break;    // beauty mark
                case 5: fill(0xFFC8283C); c.drawCircle(50f, 40.8f, 1.5f, fill); break; // bindi
                case 6:                                                     // glitter
                    fill(0xFFF6C76A);
                    c.drawPath(star(34.5f, 58f, 1.7f, 0.55f), fill);
                    c.drawPath(star(37.8f, 62f, 1.1f, 0.4f), fill);
                    c.drawPath(star(36.2f, 54.4f, 0.9f, 0.35f), fill);
                    break;
                default: break;                                             // none / rosy (in blush)
            }
        }

        void earrings(Canvas c) {
            int style = s.get(Part.EARRINGS);
            if (style == 0 || hat == HIJAB) return;
            float ly = 54.2f, lx = 29.6f, rx = 70.4f;
            switch (style) {
                case 1: stud(c, lx, ly, GOLD); stud(c, rx, ly, GOLD); break;
                case 2: hoop(c, lx, ly, GOLD); hoop(c, rx, ly, GOLD); break;
                case 3: pearl(c, lx, ly); pearl(c, rx, ly); break;
                case 4: stud(c, lx, ly, SILVER); stud(c, rx, ly, SILVER); break;
                default: hoop(c, lx, ly, SILVER); stud(c, rx, ly, SILVER); break;
            }
        }

        void stud(Canvas c, float x, float y, int col) {
            fill(col);
            c.drawCircle(x, y, 1.3f, fill);
            fill(ColorUtils.setAlphaComponent(Color.WHITE, 170));
            c.drawCircle(x - 0.4f, y - 0.4f, 0.4f, fill);
        }

        void hoop(Canvas c, float x, float y, int col) {
            stroke(col, 1.1f);
            c.drawCircle(x, y + 2.6f, 2.6f, stroke);
        }

        void pearl(Canvas c, float x, float y) {
            stroke(GOLD, 0.7f);
            c.drawLine(x, y, x, y + 2.4f, stroke);
            fill(0xFFF4EFE6);
            c.drawCircle(x, y + 3.7f, 1.5f, fill);
            fill(0xFFD8D0C2);
            c.drawCircle(x + 0.4f, y + 4.1f, 0.7f, fill);
        }

        void nose(Canvas c) {
            Path p = new Path();
            switch (s.get(Part.NOSE)) {
                case 1:                                                     // button
                    fill(ColorUtils.setAlphaComponent(skinShade, 200));
                    c.drawCircle(50f, 57.2f, 1.9f, fill);
                    fill(ColorUtils.setAlphaComponent(Color.WHITE, 60));
                    c.drawCircle(49.4f, 56.5f, 0.6f, fill);
                    return;
                case 2:                                                     // straight
                    stroke(skinShade, 1.3f);
                    p.moveTo(50.2f, 50.5f);
                    p.lineTo(49.4f, 56.8f);
                    p.quadTo(50.4f, 58f, 52f, 57.4f);
                    break;
                case 3:                                                     // wide
                    stroke(skinShade, 1.3f);
                    p.moveTo(46.6f, 56.4f);
                    p.quadTo(48f, 59.6f, 50f, 58.8f);
                    p.quadTo(52f, 59.6f, 53.4f, 56.4f);
                    break;
                case 4: return;                                             // none
                default:
                    stroke(skinShade, 1.4f);
                    p.moveTo(48.4f, 57.2f);
                    p.quadTo(50f, 59.2f, 51.6f, 57.2f);
                    break;
            }
            c.drawPath(p, stroke);
        }

        // ── Eyes / brows / mouth ─────────────────────────────────────────────

        void eyes(Canvas c) {
            switch (s.get(Part.EYES)) {
                case 1: roundEye(c, 41, 1f); roundEye(c, 59, 1f); break;
                case 2: happyEye(c, 41); happyEye(c, 59); break;
                case 3: sleepyEye(c, 41); sleepyEye(c, 59); break;
                case 4: dotEye(c, 41, 2.7f); happyEye(c, 59); break;
                case 5: lashEye(c, 41, -1); lashEye(c, 59, 1); break;
                case 6: {                                                   // wink
                    dotEye(c, 41, 2.7f);
                    stroke(INK, 1.8f);
                    Path w = new Path();
                    w.moveTo(56.2f, 48.4f);
                    w.lineTo(61.6f, 50.6f);
                    w.lineTo(56.2f, 52.8f);
                    c.drawPath(w, stroke);
                    break;
                }
                case 7: roundEye(c, 41, 1.18f); roundEye(c, 59, 1.18f); break;   // big sparkly
                case 8: wingEye(c, 41, -1); wingEye(c, 59, 1); break;
                case 9: calmEye(c, 41); calmEye(c, 59); break;
                case 10:                                                    // starry
                    fill(0xFFF6C76A);
                    stroke(INK, 0.7f);
                    for (float x : new float[]{41, 59}) {
                        Path st = star(x, 50.5f, 3.6f, 1.5f);
                        c.drawPath(st, fill);
                        c.drawPath(st, stroke);
                    }
                    break;
                case 11:                                                    // tired
                    for (float x : new float[]{41, 59}) {
                        dotEye(c, x, 2.5f);
                        stroke(darker(skin, 0.25f), 1.1f);
                        Path bag = new Path();
                        bag.moveTo(x - 3.4f, 54.4f);
                        bag.quadTo(x, 56.4f, x + 3.4f, 54.4f);
                        c.drawPath(bag, stroke);
                        stroke(INK, 1.2f);
                        c.drawLine(x - 3.2f, 48.4f, x + 3.2f, 48.4f, stroke);
                    }
                    break;
                default: dotEye(c, 41, 2.7f); dotEye(c, 59, 2.7f); break;
            }
        }

        void dotEye(Canvas c, float x, float r) {
            if (s.get(Part.EYE_COLOR) == 0) {
                fill(INK);
                c.drawCircle(x, 50.5f, r, fill);
            } else {
                fill(eye);
                c.drawCircle(x, 50.5f, r, fill);
                fill(INK);
                c.drawCircle(x, 50.5f, r * 0.55f, fill);
            }
            fill(Color.WHITE);
            c.drawCircle(x + r * 0.35f, 50.5f - r * 0.4f, r * 0.33f, fill);
        }

        void roundEye(Canvas c, float x, float k) {
            fill(Color.WHITE);
            c.drawOval(new RectF(x - 4.4f * k, 50.5f - 4.5f * k, x + 4.4f * k, 50.5f + 4.5f * k), fill);
            dotEye(c, x, 2.5f * k);
            if (k > 1f) {                                                   // a second sparkle
                fill(Color.WHITE);
                c.drawCircle(x - 1.2f * k, 52f, 0.6f * k, fill);
            }
        }

        void happyEye(Canvas c, float x) {
            stroke(INK, 1.9f);
            Path p = new Path();
            p.moveTo(x - 3.6f, 51.5f);
            p.quadTo(x, 47f, x + 3.6f, 51.5f);
            c.drawPath(p, stroke);
        }

        void sleepyEye(Canvas c, float x) {
            stroke(INK, 1.8f);
            Path p = new Path();
            p.moveTo(x - 3.6f, 50.5f);
            p.quadTo(x, 53.5f, x + 3.6f, 50.5f);
            c.drawPath(p, stroke);
        }

        void calmEye(Canvas c, float x) {
            sleepyEye(c, x);
            stroke(INK, 1f);
            c.drawLine(x - 2.2f, 52.2f, x - 2.8f, 53.8f, stroke);
            c.drawLine(x, 52.8f, x, 54.5f, stroke);
            c.drawLine(x + 2.2f, 52.2f, x + 2.8f, 53.8f, stroke);
        }

        void lashEye(Canvas c, float x, int side) {
            dotEye(c, x, 2.9f);
            stroke(INK, 1.3f);
            float ox = x + side * 2.6f;
            c.drawLine(ox, 48.6f, ox + side * 2.2f, 46.6f, stroke);
            c.drawLine(ox - side * 0.6f, 47.6f, ox + side * 0.6f, 45.4f, stroke);
        }

        void wingEye(Canvas c, float x, int side) {
            dotEye(c, x, 2.7f);
            stroke(INK, 1.4f);
            Path lid = new Path();
            lid.moveTo(x - side * 3.2f, 48.8f);
            lid.quadTo(x, 46.6f, x + side * 3.2f, 48.6f);
            lid.lineTo(x + side * 5.6f, 46.8f);
            c.drawPath(lid, stroke);
        }

        void brows(Canvas c) {
            int style = s.get(Part.BROWS);
            int col = ColorUtils.blendARGB(hat == HIJAB || hat == TURBAN ? darker(skin, 0.6f) : hairShade, INK, 0.25f);
            switch (style) {
                case 3:                                                     // serious
                    stroke(col, 1.7f);
                    c.drawLine(37f, 42.2f, 45f, 44.2f, stroke);
                    c.drawLine(55f, 44.2f, 63f, 42.2f, stroke);
                    return;
                case 4:                                                     // thick straight
                    stroke(col, 2.9f);
                    c.drawLine(37.2f, 43.2f, 44.8f, 43.2f, stroke);
                    c.drawLine(55.2f, 43.2f, 62.8f, 43.2f, stroke);
                    return;
                case 5: {                                                   // one raised
                    stroke(col, 1.8f);
                    Path p = new Path();
                    p.moveTo(37f, 43.5f);
                    p.quadTo(41f, 41.3f, 45f, 43.5f);
                    p.moveTo(55f, 40.2f);
                    p.quadTo(59f, 36.6f, 63f, 40f);
                    c.drawPath(p, stroke);
                    return;
                }
                case 6:                                                     // worried
                    stroke(col, 1.8f);
                    c.drawLine(37f, 43.6f, 45f, 41.2f, stroke);
                    c.drawLine(55f, 41.2f, 63f, 43.6f, stroke);
                    return;
                default: {
                    stroke(col, style == 1 ? 2.7f : 1.7f);
                    float y = style == 2 ? 40.5f : 43.5f;
                    float lift = style == 2 ? 3.2f : 2.2f;
                    Path p = new Path();
                    p.moveTo(37f, y);
                    p.quadTo(41f, y - lift, 45f, y);
                    p.moveTo(55f, y);
                    p.quadTo(59f, y - lift, 63f, y);
                    c.drawPath(p, stroke);
                }
            }
        }

        void mouth(Canvas c) {
            Path p = new Path();
            switch (s.get(Part.MOUTH)) {
                case 1: {                                                   // grin
                    p.moveTo(43.5f, 61.5f);
                    p.quadTo(50f, 70.5f, 56.5f, 61.5f);
                    p.close();
                    fill(LIP);
                    c.drawPath(p, fill);
                    fill(Color.WHITE);
                    c.drawRect(45.5f, 61.5f, 54.5f, 63.4f, fill);
                    break;
                }
                case 2:                                                     // flat
                    stroke(INK, 1.8f);
                    c.drawLine(45.6f, 64f, 54.4f, 64f, stroke);
                    break;
                case 3:                                                     // "o"
                    fill(LIP);
                    c.drawOval(new RectF(47.4f, 61.2f, 52.6f, 67.4f), fill);
                    break;
                case 4:                                                     // smirk
                    stroke(INK, 1.8f);
                    p.moveTo(45f, 63.6f);
                    p.quadTo(51.5f, 66f, 56f, 61.8f);
                    c.drawPath(p, stroke);
                    break;
                case 5: {                                                   // tongue out
                    p.moveTo(43.8f, 61.8f);
                    p.quadTo(50f, 69.5f, 56.2f, 61.8f);
                    p.close();
                    fill(LIP);
                    c.drawPath(p, fill);
                    fill(TONGUE);
                    c.drawOval(new RectF(47.2f, 63.6f, 52.8f, 69.6f), fill);
                    break;
                }
                case 6: {                                                   // big laugh
                    p.moveTo(42.5f, 61f);
                    p.quadTo(50f, 74f, 57.5f, 61f);
                    p.close();
                    fill(LIP);
                    c.drawPath(p, fill);
                    int save = c.save();
                    c.clipPath(p);
                    fill(Color.WHITE);
                    c.drawRect(44f, 61f, 56f, 63.2f, fill);
                    fill(TONGUE);
                    c.drawOval(new RectF(46.4f, 64.6f, 53.6f, 70.4f), fill);
                    c.restoreToCount(save);
                    break;
                }
                case 7:                                                     // shy wave
                    stroke(INK, 1.6f);
                    p.moveTo(45f, 63.6f);
                    p.quadTo(47.5f, 61.6f, 50f, 63.6f);
                    p.quadTo(52.5f, 65.6f, 55f, 63.6f);
                    c.drawPath(p, stroke);
                    break;
                case 8: {                                                   // toothy grin
                    RectF r = new RectF(43.2f, 60.6f, 56.8f, 66.4f);
                    fill(Color.WHITE);
                    c.drawRoundRect(r, 2.8f, 2.8f, fill);
                    stroke(ColorUtils.setAlphaComponent(INK, 90), 0.5f);
                    c.drawLine(44f, 63.5f, 56f, 63.5f, stroke);
                    for (float x : new float[]{46.6f, 50f, 53.4f}) c.drawLine(x, 60.8f, x, 66.2f, stroke);
                    stroke(LIP, 1.3f);
                    c.drawRoundRect(r, 2.8f, 2.8f, stroke);
                    break;
                }
                case 9:                                                     // pout
                    fill(0xFFC0556A);
                    c.drawOval(new RectF(46.2f, 61.4f, 53.8f, 66.2f), fill);
                    stroke(darker(0xFFC0556A, 0.3f), 0.8f);
                    p.moveTo(46.8f, 63.8f);
                    p.quadTo(50f, 63.1f, 53.2f, 63.8f);
                    c.drawPath(p, stroke);
                    break;
                case 10:                                                    // sad
                    stroke(INK, 1.8f);
                    p.moveTo(44.6f, 65.6f);
                    p.quadTo(50f, 60.6f, 55.4f, 65.6f);
                    c.drawPath(p, stroke);
                    break;
                case 11:                                                    // :3
                    stroke(INK, 1.6f);
                    p.moveTo(44.6f, 62.2f);
                    p.quadTo(47.3f, 65.4f, 50f, 62.6f);
                    p.quadTo(52.7f, 65.4f, 55.4f, 62.2f);
                    c.drawPath(p, stroke);
                    break;
                default:                                                    // smile
                    stroke(INK, 1.8f);
                    p.moveTo(44.2f, 62f);
                    p.quadTo(50f, 67.6f, 55.8f, 62f);
                    c.drawPath(p, stroke);
                    break;
            }
        }

        // ── Beard ────────────────────────────────────────────────────────────

        void beard(Canvas c) {
            int style = s.get(Part.BEARD);
            if (style == 0) return;
            if (style == 1) {                                               // stubble
                fill(ColorUtils.setAlphaComponent(hair, 70));
                Path p = new Path();
                p.moveTo(29.5f, 52);
                p.cubicTo(30, 70, 40, 72.5f, 50, 72.5f);
                p.cubicTo(60, 72.5f, 70, 70, 70.5f, 52);
                p.cubicTo(68, 63, 60, 67, 50, 67);
                p.cubicTo(40, 67, 32, 63, 29.5f, 52);
                p.close();
                c.drawPath(p, fill);
                return;
            }
            if (style == 6) {                                               // chin strap
                fill(hair);
                Path p = new Path();
                p.moveTo(29.5f, 50);
                p.cubicTo(30, 70, 40, 75, 50, 75);
                p.cubicTo(60, 75, 70, 70, 70.5f, 50);
                p.lineTo(68.6f, 50);
                p.cubicTo(68, 66, 59, 72, 50, 72);
                p.cubicTo(41, 72, 32, 66, 31.4f, 50);
                p.close();
                c.drawPath(p, fill);
                return;
            }
            fill(hair);
            if (style == 4 || style == 7) {                                 // full / short boxed beard
                float chin = style == 4 ? 79 : 75.5f;
                if (style == 7) fill(ColorUtils.setAlphaComponent(hair, 215));
                Path p = new Path();
                p.moveTo(29, 50);
                p.cubicTo(28.5f, chin - 7, 40, chin, 50, chin);
                p.cubicTo(60, chin, 71.5f, chin - 7, 71, 50);
                p.cubicTo(69, 58, 65, 62, 61, 64.5f);
                p.cubicTo(57, 61.5f, 43, 61.5f, 39, 64.5f);
                p.cubicTo(35, 62, 31, 58, 29, 50);
                p.close();
                c.drawPath(p, fill);
                fill(hair);
            }
            if (style == 3) {                                               // goatee
                Path g = new Path();
                g.moveTo(45.6f, 66.6f);
                g.quadTo(50, 68.8f, 54.4f, 66.6f);
                g.lineTo(53.4f, 72.4f);
                g.quadTo(50, 74.6f, 46.6f, 72.4f);
                g.close();
                c.drawPath(g, fill);
            }
            Path m = new Path();                                            // mustache (2, 3, 4, 5, 7)
            m.moveTo(42.6f, 61f);
            m.cubicTo(45.6f, 58.4f, 48.8f, 58.8f, 50f, 60.1f);
            m.cubicTo(51.2f, 58.8f, 54.4f, 58.4f, 57.4f, 61f);
            m.cubicTo(54.4f, 62.8f, 51.4f, 62f, 50f, 61.3f);
            m.cubicTo(48.6f, 62f, 45.6f, 62.8f, 42.6f, 61f);
            m.close();
            c.drawPath(m, fill);
            if (style == 5) {                                               // handlebar curls
                stroke(hair, 1.3f);
                Path curl = new Path();
                curl.moveTo(42.8f, 61f);
                curl.cubicTo(40.4f, 61.6f, 39.6f, 60f, 40.8f, 58.8f);
                c.drawPath(curl, stroke);
                c.drawPath(mirror(curl), stroke);
            }
        }

        // ── Hair ─────────────────────────────────────────────────────────────

        /** Hats squash tall styles; a hijab or turban hides the hair (-1). */
        int hairStyle() {
            int h = s.get(Part.HAIR);
            if (hat == HIJAB || hat == TURBAN) return -1;
            boolean covering = hat == BEANIE || hat == CAP || hat == BUCKET || hat == HOOD;
            boolean tall = h == 4 || h == 8 || h == 12 || h == 14 || h == 17;
            if (covering && tall) return 2;
            if ((hat == BEANIE || hat == BUCKET || hat == HOOD) && h == 5) return 6;   // bun under a beanie → long-ish
            if (hat == BERET && (h == 12 || h == 14 || h == 17)) return 2;
            if (hat == HOOD && h == 9) return 2;                            // an afro doesn't fit in a hood
            return h;
        }

        /** Top of the head behind the face, for long and loose styles. */
        void crownBack(Path p, float top) {
            p.moveTo(25.5f, 44);
            p.cubicTo(23.5f, 22, 38, top, 50, top);
            p.cubicTo(62, top, 76.5f, 22, 74.5f, 44);
        }

        void hairBack(Canvas c) {
            int style = hairStyle();
            fill(hairShade);
            Path p = new Path();
            switch (style) {
                case 5:                                                     // bun
                    fill(hair);
                    c.drawCircle(50, 17, 8.5f, fill);
                    break;
                case 6:                                                     // long
                    p.moveTo(26, 44);
                    p.cubicTo(24, 23, 38, 16, 50, 16);
                    p.cubicTo(62, 16, 76, 23, 74, 44);
                    p.lineTo(77, 82);
                    p.cubicTo(70, 88, 30, 88, 23, 82);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case 7:                                                     // bob
                    p.moveTo(25, 44);
                    p.cubicTo(24, 21, 38, 15, 50, 15);
                    p.cubicTo(62, 15, 76, 21, 75, 44);
                    p.lineTo(75.5f, 67);
                    p.cubicTo(70, 71, 30, 71, 24.5f, 67);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case 9:                                                     // afro
                    fill(hair);
                    c.drawCircle(50, 39, 31, fill);
                    break;
                case 10:                                                    // ponytail
                    p.moveTo(66, 28);
                    p.cubicTo(80, 30, 84, 48, 78, 66);
                    p.cubicTo(76, 72, 72, 74, 70, 70);
                    p.cubicTo(76, 56, 74, 40, 64, 34);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case 13:                                                    // wavy long
                    crownBack(p, 15);
                    p.cubicTo(78, 54, 73, 62, 77, 70);
                    p.cubicTo(80, 78, 74, 86, 68, 86);
                    p.lineTo(32, 86);
                    p.cubicTo(26, 86, 20, 78, 23, 70);
                    p.cubicTo(27, 62, 22, 54, 25.5f, 44);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case 14:                                                    // space buns
                    fill(hair);
                    c.drawCircle(31, 22, 7.5f, fill);
                    c.drawCircle(69, 22, 7.5f, fill);
                    break;
                case 15: {                                                  // locs
                    crownBack(p, 16);
                    p.close();
                    c.drawPath(p, fill);
                    RectF[] locs = {new RectF(22.5f, 36, 27.5f, 84), new RectF(27, 38, 31.5f, 80), new RectF(20.5f, 44, 24.5f, 76)};
                    for (RectF r : locs) {
                        c.drawRoundRect(r, 2.5f, 2.5f, fill);
                        c.drawRoundRect(new RectF(100 - r.right, r.top, 100 - r.left, r.bottom), 2.5f, 2.5f, fill);
                    }
                    break;
                }
                case 16:                                                    // curtain bangs, shoulder length
                    p.moveTo(25.5f, 44);
                    p.cubicTo(24, 21, 38, 15, 50, 15);
                    p.cubicTo(62, 15, 76, 21, 74.5f, 44);
                    p.lineTo(75.5f, 72);
                    p.cubicTo(70, 77, 30, 77, 24.5f, 72);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case 17:                                                    // top knot
                    fill(hair);
                    c.drawCircle(50, 15.5f, 6.2f, fill);
                    fill(hairShade);
                    c.drawRect(46.5f, 19.6f, 53.5f, 22.4f, fill);
                    break;
                case 18: {                                                  // two braids
                    crownBack(p, 16);
                    p.close();
                    c.drawPath(p, fill);
                    for (float x0 : new float[]{26.5f, 73.5f}) {
                        for (float y = 46; y < 84; y += 6) {
                            fill(hair);
                            c.drawOval(new RectF(x0 - 3.4f, y, x0 + 3.4f, y + 7), fill);
                            stroke(hairShade, 0.7f);
                            c.drawLine(x0 - 2.4f, y + 6.2f, x0 + 2.4f, y + 6.2f, stroke);
                        }
                        fill(0xFFE8A04C);
                        c.drawCircle(x0, 85.5f, 1.6f, fill);
                    }
                    break;
                }
                default:
                    break;
            }
        }

        /** Hair swept from a centre part (long, bun, waves, buns, braids). */
        void centrePart(Path p) {
            p.moveTo(27.5f, 48);
            p.cubicTo(26, 24, 40, 18, 50, 18);
            p.cubicTo(60, 18, 74, 24, 72.5f, 48);
            p.cubicTo(70, 36, 60, 30, 50, 28.5f);
            p.cubicTo(40, 30, 30, 36, 27.5f, 48);
        }

        void buzz(Path p) {
            p.moveTo(29.2f, 43);
            p.cubicTo(29, 27, 39, 22, 50, 22);
            p.cubicTo(61, 22, 71, 27, 70.8f, 43);
            p.cubicTo(66, 35.5f, 58, 33, 50, 33);
            p.cubicTo(42, 33, 34, 35.5f, 29.2f, 43);
        }

        void hairFront(Canvas c) {
            int style = hairStyle();
            fill(hair);
            Path p = new Path();
            switch (style) {
                case 1:                                                     // buzz
                    fill(ColorUtils.setAlphaComponent(hair, 215));
                    buzz(p);
                    break;
                case 2:                                                     // short
                    p.moveTo(27.5f, 46);
                    p.cubicTo(26, 25, 38, 18, 50, 18);
                    p.cubicTo(63, 18, 74, 25, 72.5f, 46);
                    p.cubicTo(70.5f, 40, 68, 35.5f, 64, 33.5f);
                    p.cubicTo(57, 37.5f, 45, 37.5f, 37, 33.5f);
                    p.cubicTo(32.5f, 36, 29.5f, 40, 27.5f, 46);
                    break;
                case 3:                                                     // side sweep
                    p.moveTo(27.5f, 47);
                    p.cubicTo(25.5f, 24, 40, 16, 53, 17);
                    p.cubicTo(66, 18, 75, 27, 72.5f, 46);
                    p.cubicTo(70, 36, 64, 30.5f, 56, 30);
                    p.cubicTo(46, 29.5f, 35, 35, 27.5f, 47);
                    break;
                case 4:                                                     // curly
                    p.moveTo(28, 45);
                    p.cubicTo(27, 26, 39, 20, 50, 20);
                    p.cubicTo(61, 20, 73, 26, 72, 45);
                    p.cubicTo(66, 36, 34, 36, 28, 45);
                    c.drawPath(p, fill);
                    for (int i = 0; i <= 8; i++) {
                        double a = Math.PI + Math.PI * i / 8.0;
                        float x = 50 + (float) Math.cos(a) * 21.5f;
                        float y = 40 + (float) Math.sin(a) * 19.5f;
                        c.drawCircle(x, y, 6.2f, fill);
                    }
                    return;
                case 5: case 6: case 13: case 14: case 18:                  // centre part
                    centrePart(p);
                    break;
                case 7:                                                     // bob fringe
                    p.moveTo(27.5f, 46);
                    p.cubicTo(26, 24, 38, 17, 50, 17);
                    p.cubicTo(62, 17, 74, 24, 72.5f, 46);
                    p.lineTo(72.5f, 39.5f);
                    p.cubicTo(66, 36.5f, 34, 36.5f, 27.5f, 39.5f);
                    break;
                case 8:                                                     // spiky
                    p.moveTo(28, 44);
                    p.lineTo(29.5f, 30);
                    p.lineTo(34.5f, 33);
                    p.lineTo(37.5f, 21);
                    p.lineTo(43, 28);
                    p.lineTo(48, 16.5f);
                    p.lineTo(53, 27);
                    p.lineTo(58.5f, 18.5f);
                    p.lineTo(62, 29);
                    p.lineTo(67.5f, 23.5f);
                    p.lineTo(69, 33.5f);
                    p.lineTo(72.5f, 31.5f);
                    p.lineTo(72, 44);
                    p.cubicTo(66, 36, 34, 36, 28, 44);
                    break;
                case 9:                                                     // afro hairline (full, soft edge)
                    p.moveTo(27.5f, 46);
                    p.cubicTo(26, 25, 38, 19, 50, 19);
                    p.cubicTo(62, 19, 74, 25, 72.5f, 46);
                    p.cubicTo(69, 39, 64, 36, 58, 35.5f);
                    p.cubicTo(54, 37.5f, 46, 37.5f, 42, 35.5f);
                    p.cubicTo(36, 36, 31, 39, 27.5f, 46);
                    break;
                case 10:                                                    // ponytail: pulled back
                    p.moveTo(28, 46);
                    p.cubicTo(26.5f, 24, 38, 18, 50, 18);
                    p.cubicTo(62, 18, 73.5f, 24, 72, 46);
                    p.cubicTo(70, 37, 62, 31, 50, 31);
                    p.cubicTo(38, 31, 30, 37, 28, 46);
                    break;
                case 11:                                                    // pixie
                    p.moveTo(28.5f, 46);
                    p.cubicTo(27, 25, 39, 19, 51, 19);
                    p.cubicTo(63, 19, 73, 26, 71.5f, 45);
                    p.cubicTo(70, 39, 66, 35.5f, 61, 34.5f);
                    p.cubicTo(55, 38, 46, 41, 38, 40.5f);
                    p.cubicTo(33, 40.5f, 30, 42.5f, 28.5f, 46);
                    break;
                case 12: {                                                  // mohawk
                    Path sides = new Path();
                    buzz(sides);
                    sides.close();
                    fill(ColorUtils.setAlphaComponent(hair, 90));
                    c.drawPath(sides, fill);
                    fill(hair);
                    p.moveTo(44, 37);
                    p.lineTo(42.5f, 22);
                    p.lineTo(45.5f, 24);
                    p.lineTo(45, 13);
                    p.lineTo(48.5f, 16.5f);
                    p.lineTo(50.5f, 8.5f);
                    p.lineTo(52.5f, 16);
                    p.lineTo(56, 12.5f);
                    p.lineTo(55, 23);
                    p.lineTo(57.5f, 21.5f);
                    p.lineTo(56, 37);
                    break;
                }
                case 15: {                                                  // locs
                    p.moveTo(27.5f, 47);
                    p.cubicTo(26, 24, 38, 18, 50, 18);
                    p.cubicTo(62, 18, 74, 24, 72.5f, 47);
                    p.cubicTo(70, 38, 64, 33, 50, 33);
                    p.cubicTo(36, 33, 30, 38, 27.5f, 47);
                    p.close();
                    c.drawPath(p, fill);
                    RectF[] ends = {new RectF(33, 30, 37, 42), new RectF(40, 31, 44, 39.5f)};
                    for (RectF r : ends) {
                        c.drawRoundRect(r, 2, 2, fill);
                        c.drawRoundRect(new RectF(100 - r.right, r.top, 100 - r.left, r.bottom), 2, 2, fill);
                    }
                    return;
                }
                case 16:                                                    // curtain bangs
                    p.moveTo(27.5f, 50);
                    p.cubicTo(26, 24, 40, 17, 50, 17);
                    p.cubicTo(60, 17, 74, 24, 72.5f, 50);
                    p.cubicTo(71, 42, 66, 37, 57, 36);
                    p.cubicTo(53, 36.5f, 51, 38, 50, 40);
                    p.cubicTo(49, 38, 47, 36.5f, 43, 36);
                    p.cubicTo(34, 37, 29, 42, 27.5f, 50);
                    break;
                case 17: {                                                  // top knot, faded sides
                    Path sides = new Path();
                    buzz(sides);
                    sides.close();
                    fill(ColorUtils.setAlphaComponent(hair, 120));
                    c.drawPath(sides, fill);
                    fill(hair);
                    p.moveTo(31, 36);
                    p.cubicTo(33, 22, 42, 19, 50, 19);
                    p.cubicTo(58, 19, 67, 22, 69, 36);
                    p.cubicTo(62, 32, 38, 32, 31, 36);
                    break;
                }
                case 19: {                                                  // slicked back
                    p.moveTo(28.5f, 44);
                    p.cubicTo(27, 22, 39, 16, 50, 16);
                    p.cubicTo(61, 16, 73, 22, 71.5f, 44);
                    p.cubicTo(69, 34, 61, 28.5f, 50, 28.5f);
                    p.cubicTo(39, 28.5f, 31, 34, 28.5f, 44);
                    p.close();
                    c.drawPath(p, fill);
                    stroke(lighter(hair, 0.25f), 0.9f);
                    Path shine = new Path();
                    shine.moveTo(36, 26);
                    shine.quadTo(44, 20, 54, 20.5f);
                    shine.moveTo(40, 29);
                    shine.quadTo(49, 23.5f, 60, 24.5f);
                    c.drawPath(shine, stroke);
                    return;
                }
                default:                                                    // bald, or hidden under a hijab / turban
                    return;
            }
            p.close();
            c.drawPath(p, fill);
        }

        // ── Headwear ─────────────────────────────────────────────────────────

        /** The parts of a hijab or hood that sit behind the head. */
        void hatBack(Canvas c) {
            Path p = new Path();
            if (hat == HIJAB) {
                fill(cloth);
                p.moveTo(50, 14);
                p.cubicTo(70, 14, 79, 30, 78.5f, 48);
                p.cubicTo(78, 62, 74, 72, 70, 78);
                p.lineTo(84, 101);
                p.lineTo(16, 101);
                p.lineTo(30, 78);
                p.cubicTo(26, 72, 21.5f, 62, 21.5f, 48);
                p.cubicTo(21, 30, 30, 14, 50, 14);
                p.close();
                c.drawPath(p, fill);
                stroke(darker(cloth, 0.15f), 1f);                           // a soft fold under the chin
                Path fold = new Path();
                fold.moveTo(34, 80);
                fold.quadTo(50, 88, 66, 80);
                c.drawPath(fold, stroke);
            } else if (hat == HOOD) {
                fill(darker(outfit, 0.12f));
                p.moveTo(20, 86);
                p.cubicTo(16, 50, 22, 16, 50, 14);
                p.cubicTo(78, 16, 84, 50, 80, 86);
                p.close();
                c.drawPath(p, fill);
            }
        }

        void hatFront(Canvas c) {
            if (hat == 0) return;
            Path p = new Path();
            switch (hat) {
                case BEANIE: {
                    int col = 0xFFD2553F;
                    fill(col);
                    p.moveTo(26, 39);
                    p.cubicTo(26, 13, 74, 13, 74, 39);
                    p.close();
                    c.drawPath(p, fill);
                    fill(darker(col, 0.2f));
                    c.drawRoundRect(new RectF(24.5f, 34.5f, 75.5f, 42.5f), 4, 4, fill);
                    fill(0xFFEDE6DA);
                    c.drawCircle(50, 13.5f, 4.4f, fill);
                    break;
                }
                case CAP: {
                    int col = 0xFF2F4A6D;
                    fill(col);
                    p.moveTo(27, 39);
                    p.cubicTo(27, 15, 73, 15, 73, 39);
                    p.close();
                    c.drawPath(p, fill);
                    fill(darker(col, 0.25f));
                    Path brim = new Path();
                    brim.moveTo(48, 38);
                    brim.lineTo(80, 39.5f);
                    brim.cubicTo(84, 41.5f, 81, 44.5f, 75, 44);
                    brim.lineTo(48, 41.5f);
                    brim.close();
                    c.drawPath(brim, fill);
                    fill(0xFFE8A04C);
                    c.drawCircle(50, 17.6f, 1.8f, fill);
                    break;
                }
                case HEADPHONES: {
                    stroke(0xFF2A2832, 3.6f);
                    RectF arc = new RectF(25, 19, 75, 69);
                    c.drawArc(arc, 190, 160, false, stroke);
                    fill(0xFF2A2832);
                    c.drawRoundRect(new RectF(22, 41, 31, 58), 4, 4, fill);
                    c.drawRoundRect(new RectF(69, 41, 78, 58), 4, 4, fill);
                    fill(0xFFE8A04C);
                    c.drawRoundRect(new RectF(23.5f, 44, 29.5f, 55), 3, 3, fill);
                    c.drawRoundRect(new RectF(70.5f, 44, 76.5f, 55), 3, 3, fill);
                    break;
                }
                case HEADBAND: {
                    fill(0xFF8FB39A);
                    p.moveTo(28, 37);
                    p.cubicTo(36, 30, 64, 30, 72, 37);
                    p.lineTo(72.5f, 40.5f);
                    p.cubicTo(64, 34, 36, 34, 27.5f, 40.5f);
                    p.close();
                    c.drawPath(p, fill);
                    fill(0xFFF6C76A);
                    for (int i = 0; i < 5; i++) {
                        double a = Math.PI * 2 * i / 5;
                        c.drawCircle(35 + (float) Math.cos(a) * 2.6f, 33.5f + (float) Math.sin(a) * 2.6f, 2.2f, fill);
                    }
                    fill(0xFFD2553F);
                    c.drawCircle(35, 33.5f, 1.6f, fill);
                    break;
                }
                case BUCKET: {
                    int col = 0xFF8FB39A;
                    fill(col);
                    p.moveTo(30, 34);
                    p.cubicTo(30, 15, 70, 15, 70, 34);
                    p.close();
                    c.drawPath(p, fill);
                    fill(darker(col, 0.18f));
                    Path brim = new Path();
                    brim.moveTo(21, 41.5f);
                    brim.quadTo(50, 31, 79, 41.5f);
                    brim.lineTo(74, 33.5f);
                    brim.quadTo(50, 27, 26, 33.5f);
                    brim.close();
                    c.drawPath(brim, fill);
                    break;
                }
                case BERET: {
                    int col = 0xFFC0485A;
                    fill(col);
                    int save = c.save();
                    c.rotate(-12, 50, 27);
                    c.drawOval(new RectF(27, 18, 74, 36), fill);
                    c.restoreToCount(save);
                    fill(darker(col, 0.2f));
                    c.drawCircle(47, 17.8f, 1.6f, fill);
                    break;
                }
                case HIJAB:
                    fill(cloth);
                    p.moveTo(27, 48);
                    p.cubicTo(26, 22, 38, 16, 50, 16);
                    p.cubicTo(62, 16, 74, 22, 73, 48);
                    p.cubicTo(71, 38, 63, 33, 50, 33);
                    p.cubicTo(37, 33, 29, 38, 27, 48);
                    p.close();
                    c.drawPath(p, fill);
                    stroke(lighter(cloth, 0.18f), 1f);
                    Path edge = new Path();
                    edge.moveTo(28, 46);
                    edge.cubicTo(30, 38, 38, 34, 50, 34);
                    edge.cubicTo(62, 34, 70, 38, 72, 46);
                    c.drawPath(edge, stroke);
                    break;
                case TURBAN: {
                    fill(cloth);
                    p.moveTo(25.5f, 42);
                    p.cubicTo(23, 22, 36, 9, 50, 9);
                    p.cubicTo(64, 9, 77, 22, 74.5f, 42);
                    p.cubicTo(66, 36, 34, 36, 25.5f, 42);
                    p.close();
                    c.drawPath(p, fill);
                    stroke(darker(cloth, 0.2f), 1.2f);
                    Path folds = new Path();
                    folds.moveTo(28, 38);
                    folds.quadTo(44, 24, 66, 16);
                    folds.moveTo(34, 40);
                    folds.quadTo(52, 28, 72, 30);
                    c.drawPath(folds, stroke);
                    break;
                }
                case FLOWERS: {
                    int[] petals = {0xFFF2A7C3, 0xFFF6C76A, 0xFFF4F1EA};
                    for (int i = 0; i < 7; i++) {
                        double a = Math.PI * (1.1 + 0.8 * i / 6.0);
                        float x = 50 + (float) Math.cos(a) * 22f, y = 38 + (float) Math.sin(a) * 19f;
                        fill(0xFF5C9A5A);
                        c.drawOval(new RectF(x + 1.6f, y - 1f, x + 5.4f, y + 1f), fill);
                        fill(petals[i % petals.length]);
                        for (int k = 0; k < 5; k++) {
                            double b = Math.PI * 2 * k / 5;
                            c.drawCircle(x + (float) Math.cos(b) * 1.9f, y + (float) Math.sin(b) * 1.9f, 1.6f, fill);
                        }
                        fill(0xFFE8A04C);
                        c.drawCircle(x, y, 1.1f, fill);
                    }
                    break;
                }
                case BANDANA: {
                    int col = 0xFFD2553F;
                    fill(col);
                    p.moveTo(27.5f, 38);
                    p.cubicTo(36, 30, 64, 30, 72.5f, 38);
                    p.lineTo(72.8f, 42.6f);
                    p.cubicTo(64, 35, 36, 35, 27.2f, 42.6f);
                    p.close();
                    c.drawPath(p, fill);
                    Path tail = new Path();
                    tail.moveTo(72, 39.5f);
                    tail.lineTo(80, 36.4f);
                    tail.lineTo(79, 43);
                    tail.close();
                    tail.moveTo(72, 41);
                    tail.lineTo(78.5f, 47.5f);
                    tail.lineTo(74.4f, 48.4f);
                    tail.close();
                    fill(darker(col, 0.15f));
                    c.drawPath(tail, fill);
                    fill(ColorUtils.setAlphaComponent(Color.WHITE, 200));
                    for (float x = 34; x < 68; x += 6) c.drawCircle(x, 35.8f, 0.7f, fill);
                    break;
                }
                case HOOD: {
                    stroke(darker(outfit, 0.25f), 3.2f);
                    Path rim = new Path();
                    rim.moveTo(25.5f, 62);
                    rim.cubicTo(22.5f, 30, 35, 17, 50, 17);
                    rim.cubicTo(65, 17, 77.5f, 30, 74.5f, 62);
                    c.drawPath(rim, stroke);
                    break;
                }
                default:
                    break;
            }
        }

        // ── Glasses ──────────────────────────────────────────────────────────

        void glasses(Canvas c) {
            int style = s.get(Part.GLASSES);
            if (style == 0) return;
            switch (style) {
                case 3: {                                                   // sunglasses
                    fill(0xF0141318);
                    c.drawRoundRect(new RectF(33.5f, 45.5f, 47.5f, 55.5f), 4, 4, fill);
                    c.drawRoundRect(new RectF(52.5f, 45.5f, 66.5f, 55.5f), 4, 4, fill);
                    stroke(0xFF141318, 1.6f);
                    c.drawLine(47.5f, 48f, 52.5f, 48f, stroke);
                    fill(ColorUtils.setAlphaComponent(Color.WHITE, 90));
                    c.drawRoundRect(new RectF(35.5f, 47f, 40f, 49f), 1, 1, fill);
                    c.drawRoundRect(new RectF(54.5f, 47f, 59f, 49f), 1, 1, fill);
                    return;
                }
                case 4: {                                                   // aviators
                    Path lens = new Path();
                    lens.moveTo(34, 46.2f);
                    lens.lineTo(47.4f, 46.2f);
                    lens.cubicTo(47.6f, 52, 46, 56.4f, 41.4f, 56.4f);
                    lens.cubicTo(36.4f, 56.4f, 33.6f, 52.4f, 34, 46.2f);
                    lens.close();
                    Path other = mirror(lens);
                    fill(0x993A4A5E);
                    c.drawPath(lens, fill);
                    c.drawPath(other, fill);
                    stroke(GOLD, 1.1f);
                    c.drawPath(lens, stroke);
                    c.drawPath(other, stroke);
                    c.drawLine(47.4f, 46.8f, 52.6f, 46.8f, stroke);
                    return;
                }
                case 5: {                                                   // cat-eye frames
                    int frame = 0xFF6C2E3A;
                    stroke(frame, 1.6f);
                    c.drawRoundRect(new RectF(34.2f, 45.5f, 47.6f, 55.5f), 3.5f, 3.5f, stroke);
                    c.drawRoundRect(new RectF(52.4f, 45.5f, 65.8f, 55.5f), 3.5f, 3.5f, stroke);
                    fill(frame);
                    Path wing = new Path();
                    wing.moveTo(34.4f, 46.6f);
                    wing.lineTo(31.2f, 43.4f);
                    wing.lineTo(37.4f, 45.4f);
                    wing.close();
                    c.drawPath(wing, fill);
                    c.drawPath(mirror(wing), fill);
                    bridge(c, 47.6f, 52.4f);
                    return;
                }
                case 6:                                                     // half-rim
                    stroke(INK, 2.2f);
                    c.drawLine(34.2f, 46f, 47.6f, 46f, stroke);
                    c.drawLine(52.4f, 46f, 65.8f, 46f, stroke);
                    stroke(ColorUtils.setAlphaComponent(INK, 90), 0.8f);
                    c.drawArc(new RectF(34.2f, 42f, 47.6f, 55.5f), 0, 180, false, stroke);
                    c.drawArc(new RectF(52.4f, 42f, 65.8f, 55.5f), 0, 180, false, stroke);
                    stroke(INK, 1.5f);
                    bridge(c, 47.6f, 52.4f);
                    return;
                case 7:                                                     // tinted round
                    fill(0x66E8A04C);
                    c.drawCircle(41, 50.5f, 6f, fill);
                    c.drawCircle(59, 50.5f, 6f, fill);
                    stroke(0xFF8A5A2A, 1.4f);
                    c.drawCircle(41, 50.5f, 6f, stroke);
                    c.drawCircle(59, 50.5f, 6f, stroke);
                    bridge(c, 47f, 53f);
                    return;
                default:
                    break;
            }
            stroke(INK, 1.5f);
            if (style == 1) {                                               // round
                c.drawCircle(41, 50.5f, 6f, stroke);
                c.drawCircle(59, 50.5f, 6f, stroke);
                bridge(c, 47f, 53f);
            } else {                                                        // square
                c.drawRoundRect(new RectF(34.2f, 45.5f, 47.6f, 55.5f), 2.5f, 2.5f, stroke);
                c.drawRoundRect(new RectF(52.4f, 45.5f, 65.8f, 55.5f), 2.5f, 2.5f, stroke);
                bridge(c, 47.6f, 52.4f);
            }
        }

        /** The bridge over the nose, in the current stroke. */
        void bridge(Canvas c, float l, float r) {
            Path p = new Path();
            p.moveTo(l, 50f);
            p.quadTo(50, 48f, r, 50f);
            c.drawPath(p, stroke);
        }
    }
}
