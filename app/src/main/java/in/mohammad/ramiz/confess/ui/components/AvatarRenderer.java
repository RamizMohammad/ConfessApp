package in.mohammad.ramiz.confess.ui.components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;

/**
 * Draws an {@link AvatarSpec}: the person from the avatar art ({@link AvatarKit}) in front of a
 * glowing backdrop painted here. Everything is a 100 × 100 box, scaled.
 *
 * Pictures are cached by (spec, size). Putting a new one together takes a few milliseconds, so
 * screens ask with {@link #load} (built off the main thread) and use {@link #cached} when it's there;
 * {@link #bitmap} builds it on the spot, for work that is already in the background or a one-off.
 *
 *  - {@link #ALL}: everything, with a moving backdrop frozen on one frame (lists, small sizes);
 *  - {@link #BACKDROP} + {@link #FIGURE}: the two layers a big avatar draws its moving backdrop
 *    ({@link AvatarMotion}) between;
 *  - {@link #ALL_BLINK} / {@link #FIGURE_BLINK}: the same with the eyes closed.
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
    private static final int[] FESTIVE = {0xFFF6C76A, 0xFFF2A7C3, 0xFF8FE0B8, 0xFF8AC4FF, 0xFFC7A6FF};

    /** The frame a moving backdrop freezes on in still pictures. */
    public static final float STILL_T = 1.3f;

    public static final int ALL = 0, BACKDROP = 1, FIGURE = 2, ALL_BLINK = 3, FIGURE_BLINK = 4;

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(
            (int) Math.min(24L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 10)) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newFixedThreadPool(2, r -> new Thread(() -> {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE);
        r.run();
    }, "avatar-art"));

    private AvatarRenderer() { }

    /** Square bitmap of the whole avatar (callers clip it to a circle), built now if needed. */
    @NonNull
    public static Bitmap bitmap(@NonNull AvatarSpec spec, int px) {
        return render(spec, px, ALL);
    }

    /** Just the backdrop and its pattern (cheap: safe on the main thread). */
    @NonNull
    public static Bitmap backdropBitmap(@NonNull AvatarSpec spec, int px) {
        return render(spec, px, BACKDROP);
    }

    /** One layer, built now if needed. */
    @NonNull
    public static Bitmap layer(@NonNull AvatarSpec spec, int px, int layer) {
        return render(spec, px, layer);
    }

    /** The picture if it has already been built, else null. */
    @Nullable
    public static Bitmap cached(@NonNull AvatarSpec spec, int px, int layer) {
        Bitmap b = CACHE.get(key(spec, Math.max(16, px), layer));
        return b == null || b.isRecycled() ? null : b;
    }

    /** Builds these layers in the background, then runs {@code done} on the main thread. */
    public static void load(@NonNull AvatarSpec spec, int px, @NonNull Runnable done, int... layers) {
        background(() -> { for (int layer : layers) render(spec, px, layer); }, done);
    }

    /** Any other avatar drawing off the main thread (studio tiles). */
    public static void background(@NonNull Runnable work, @NonNull Runnable done) {
        WORK.execute(() -> {
            try {
                work.run();
            } catch (RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("AvatarRenderer", "avatar not drawn", e);
                return;
            }
            MAIN.post(done);
        });
    }

    /** True when these eyes can blink (they're open to begin with). */
    public static boolean blinks(@NonNull AvatarSpec spec) {
        int e = spec.get(Part.EYES);
        return e != 2 && e != 4 && e != 6 && e != 9;
    }

    /**
     * Draws the avatar straight into {@code c}, which the caller has already scaled so the avatar's
     * 100 × 100 box lands where it wants and covers {@code px} pixels (uncached: for zoomed studio
     * tiles, which crop a small part of a big avatar). {@code sceneOnly}: backdrop + pattern.
     */
    public static void draw(@NonNull Canvas c, @NonNull AvatarSpec spec, boolean sceneOnly, int px) {
        Painter p = new Painter(spec);
        p.backdrop(c);
        p.pattern(c);
        if (sceneOnly) return;
        still(c, spec);
        AvatarKit.figure(c, spec, px, false, 0f, 0f);
    }

    /** Draws only the person, looking a little to one side (see {@link AvatarKit#figure}). */
    public static void person(@NonNull Canvas c, @NonNull AvatarSpec spec, int px, boolean blink, float turnX, float turnY) {
        AvatarKit.figure(c, spec, px, blink, turnX, turnY);
    }

    private static void still(Canvas c, AvatarSpec spec) {
        if (!spec.moves()) return;
        AvatarMotion.draw(c, spec.get(Part.MOTION), spec.hashCode(),
                lightBackdrop(spec.get(Part.BACKDROP)), STILL_T);
    }

    private static String key(AvatarSpec spec, int px, int layer) {
        return layer + ":" + spec.encode() + "@" + px;
    }

    @NonNull
    private static Bitmap render(@NonNull AvatarSpec spec, int size, int layer) {
        int px = Math.max(16, size);
        String key = key(spec, px, layer);
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        Bitmap bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(px / 100f, px / 100f);
        boolean person = layer != BACKDROP, scene = layer != FIGURE && layer != FIGURE_BLINK;
        if (scene) {
            Painter p = new Painter(spec);
            p.backdrop(c);
            p.pattern(c);
            if (person) still(c, spec);
        }
        if (person) AvatarKit.figure(c, spec, px, layer == ALL_BLINK || layer == FIGURE_BLINK, 0f, 0f);
        CACHE.put(key, bmp);
        return bmp;
    }

    // ── The backdrop ─────────────────────────────────────────────────────────

    private static final class Painter {
        final AvatarSpec s;
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        Painter(AvatarSpec s) {
            this.s = s;
            fill.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
        }

        void fill(@ColorInt int color) {
            fill.setShader(null);
            fill.setColor(color);
        }

        void stroke(@ColorInt int color, float width) {
            stroke.setColor(color);
            stroke.setStrokeWidth(width);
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
    }
}
