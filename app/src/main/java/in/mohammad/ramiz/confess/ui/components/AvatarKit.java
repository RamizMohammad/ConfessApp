package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import in.mohammad.ramiz.confess.ConfessApp;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;

/**
 * The avatar art (assets/avatar): every face, haircut, eye, mouth, hat… modelled as a real person in
 * 3D (from an open head model made of face scans) and rendered once as its own see-through picture,
 * all on the same 720 × 720 sheet. An avatar is a stack of them.
 *
 * Skin pictures (faces with neck and chest, noses, mouths, lids) are ordinary pictures of one skin
 * tone. Hair and cloth pictures hold three greys instead of a colour: red as if dyed black, green
 * mid grey, blue nearly white. tints.txt has the colour matrix that turns them into each skin, hair,
 * outfit and scarf colour, measured from renders of the real colours. Things with their own colours
 * (hats, glasses, earrings, teeth) are ordinary pictures. "sh_…" pictures are the light a haircut,
 * hat, collar or pair of glasses takes from the skin under it; "cut…" is the hair a hat hides; "gap…"
 * the room a beard leaves for a mouth.
 *
 * Everyone shares one skull, so every haircut and hat fits. What differs is the lower face (seven
 * shapes: "head{shape}_{build}") and the build — neutral, feminine or masculine — which has its own
 * jaw, nose, lips, neck and shoulders in the art and its own size of the features drawn on top here.
 * Beards are drawn once and fitted to each jaw ({@link Jaw}).
 *
 * Two sizes: l/ (720) for big avatars and s/ (240) for lists. The art is made by the scripts in
 * conmoji/kit; index.txt lists each picture and where it sits on the sheet, faces.txt the jaws.
 */
final class AvatarKit {

    private static final String TAG = "AvatarKit";
    private static final String DIR = "avatar/";
    private static final int SHEET = 720;
    /** The art's own measure is a centimetre: the sheet shows 36, x from the middle, z up; the eyes are at 3.5. */
    private static final float WIDE = 36f, UNIT = 100f / WIDE, MIDDLE = 2f;
    /** Up to this many pixels across, the small pictures are sharp enough. */
    private static final int SMALL_MAX = 240;
    /** Up to these sizes, half of the small or the large picture is: hair stays smooth instead of flickering. */
    private static final int TINY_MAX = 130, MEDIUM_MAX = 400;

    // Headwear (Part.HAT)
    private static final int HIJAB = 7, TURBAN = 8, HOOD = 11;
    /** How near a picture is: this one stays with the shoulders, 0 lies on the face, more is in front of it. */
    private static final float STILL = -1f;
    /** The eyes when they blink (never saved). */
    private static final int BLINK = 12;

    private static final class Sprite {
        final boolean large;
        final RectF box;                                   // on the 720 sheet

        Sprite(boolean large, RectF box) {
            this.large = large;
            this.box = box;
        }
    }

    private static final LruCache<String, Bitmap> PICTURES = new LruCache<String, Bitmap>(
            (int) Math.min(28L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 9)) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    @Nullable private static Map<String, Sprite> index;
    /** "skin 3" → 3 × 4 numbers: how the stored picture becomes that colour. */
    private static final Map<String, float[]> TINTS = new HashMap<>();
    /** "0_1" (face_build) → x and z of nine points along the jaw, from the ear to the chin. */
    private static final Map<String, float[]> JAWS = new HashMap<>();

    private AvatarKit() { }

    @NonNull
    private static synchronized Map<String, Sprite> index(@NonNull Context ctx) {
        if (index != null) return index;
        Map<String, Sprite> m = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(DIR + "index.txt")))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.trim().split(" ");
                if (p.length != 6) continue;
                float x = Float.parseFloat(p[2]), y = Float.parseFloat(p[3]);
                m.put(p[0], new Sprite(p[1].indexOf('l') >= 0,
                        new RectF(x, y, x + Float.parseFloat(p[4]), y + Float.parseFloat(p[5]))));
            }
        } catch (IOException | NumberFormatException e) {
            Log.e(TAG, "avatar art missing", e);
        }
        numbers(ctx, "tints.txt", TINTS, 12);
        numbers(ctx, "faces.txt", JAWS, 18);
        index = m;
        return m;
    }

    /** Lines of "name number(s) values…", keyed by what comes before the last {@code count} numbers. */
    private static void numbers(Context ctx, String file, Map<String, float[]> into, int count) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(DIR + file)))) {
            String line;
            while ((line = r.readLine()) != null) {
                String[] p = line.trim().split(" ");
                int head = p.length - count;
                if (head < 1 || line.startsWith("#")) continue;
                float[] v = new float[count];
                for (int i = 0; i < count; i++) v[i] = Float.parseFloat(p[head + i]);
                into.put(join(p, head), v);
            }
        } catch (IOException | NumberFormatException e) {
            Log.e(TAG, "missing " + file, e);
        }
    }

    private static String join(String[] p, int count) {
        StringBuilder b = new StringBuilder(p[0]);
        for (int i = 1; i < count; i++) b.append(' ').append(p[i]);
        return b.toString();
    }

    @Nullable
    private static Bitmap picture(@NonNull Context ctx, @NonNull String name, @NonNull Sprite s, int px) {
        boolean large = s.large && px > SMALL_MAX, half = px <= (large ? MEDIUM_MAX : TINY_MAX);
        String path = DIR + (large ? "l/" : "s/") + name + ".webp", key = half ? path + "/2" : path;
        Bitmap b = PICTURES.get(key);
        if (b != null) return b;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = half ? 2 : 1;
        try (InputStream in = ctx.getAssets().open(path)) {
            b = BitmapFactory.decodeStream(in, null, o);
        } catch (IOException e) {
            Log.w(TAG, "missing " + path);
        }
        if (b != null) PICTURES.put(key, b);
        return b;
    }

    /**
     * Draws the person into {@code c}, already scaled so the avatar is a 100 × 100 box.
     *
     * @param px    how many pixels that box covers on screen (picks the art size)
     * @param blink eyes closed for a moment
     * @param turnX −1…1, looking left or right; {@code turnY} up or down
     */
    static void figure(@NonNull Canvas c, @NonNull AvatarSpec s, int px, boolean blink, float turnX, float turnY) {
        new Drawing(c, s, px, turnX, turnY).person(blink);
    }

    private static float ux(float x) {
        return 50f + x * UNIT;
    }

    private static float uz(float z) {
        return 50f - (z - MIDDLE) * UNIT;
    }

    // ── Builds ───────────────────────────────────────────────────────────────

    // Neutral, feminine, masculine: the faces have these built in; the features drawn over them follow.
    private static final float[] EYE_SIZE = {1f, 1.05f, 0.98f};
    private static final float[] NOSE_SIZE = {1f, 0.92f, 1.08f};
    private static final float[] MOUTH_WIDE = {1f, 0.98f, 1.03f}, MOUTH_TALL = {1f, 1.07f, 0.97f};
    private static final float[] BROW_THICK = {1f, 0.88f, 1.16f}, BROW_LOWER = {0f, -0.45f, 0.35f};
    /** Deep skin catches the light more: how much of that to add, by skin tone. */
    private static final float[] SHINE = {0f, 0f, 0f, 0f, 0.2f, 0.4f, 0.65f, 0.85f, 0f, 0f, 0f, 1f};
    /** How far each mouth lifts the upper lip, cm. */
    private static final float[] LIP_RISE = {0f, 0.34f, -0.10f, 0.10f, 0.03f, 0.05f, 0.35f, -0.04f, 0.50f, 0.14f, -0.20f, -0.10f};
    /** Average, slim, full: how wide neck and shoulders are, and the cheeks and jaw. */
    private static final float[] BODY_WIDE = {1f, 0.92f, 1.10f}, JAW_WIDE = {1f, 0.955f, 1.075f};

    /** The outline of a lower face, from the cheekbone to the chin. */
    private static final class Jaw {
        private static final float TOP = 0.5f;                                 // cheekbones, cm
        /** The face the beards were grown on. */
        static final int FACE = 0, BUILD = 2;

        final float chin;
        private final float[] x = new float[9], z = new float[9];

        Jaw(int face, int build) {
            float[] v = JAWS.get("jaw " + face + " " + build);
            for (int i = 0; i < 9; i++) {
                x[i] = v == null ? 7f : v[i * 2];
                z[i] = v == null ? 3f - i : v[i * 2 + 1];
            }
            chin = z[8];
        }

        /** Half width {@code t} of the way from the cheekbones (0) to the chin (1). */
        float width(float t) {
            float at = TOP + Math.max(0f, Math.min(1f, t)) * (chin - TOP);
            for (int i = 1; i < 9; i++) {
                if (at >= z[i]) return x[i] + (x[i - 1] - x[i]) * (at - z[i]) / Math.max(0.01f, z[i - 1] - z[i]);
            }
            return x[8];
        }

        /** Moves {@code p} (x, z) from where it sits on {@code from} to the same place on this face. */
        void fit(Jaw from, float[] p) {
            float px = p[0], pz = p[1], t = (pz - TOP) / (from.chin - TOP), half = Math.max(0.5f, from.width(t));
            p[0] = px + Math.signum(px) * (width(t) - half) * smooth(1.8f, TOP - 0.5f, pz)
                    * smooth(half * 0.25f, half * 0.95f, Math.abs(px));
            p[1] = pz + (chin - from.chin) * smooth(-4.6f, from.chin, pz);
        }
    }

    private static float smooth(float from, float to, float v) {
        float t = Math.max(0f, Math.min(1f, (v - from) / (to - from)));
        return t * t * (3f - 2f * t);
    }

    // ── One avatar ───────────────────────────────────────────────────────────

    private static final class Drawing {
        final Canvas c;
        final AvatarSpec s;
        final int px;
        final float tx, ty;
        final boolean turning;
        final Context ctx = ConfessApp.getAppContext();
        final Map<String, Sprite> index = index(ctx);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        final RectF dst = new RectF();
        final Rect src = new Rect();
        final int skin;
        /** 0 neutral, 1 feminine, 2 masculine; and 0 average, 1 slim, 2 full. */
        final int build, size;
        final ColorFilter skinTint, hairTint, browTint, outfitTint, clothTint, shade;

        Drawing(Canvas c, AvatarSpec s, int px, float turnX, float turnY) {
            this.c = c;
            this.s = s;
            this.px = px;
            tx = turnX;
            ty = turnY;
            turning = turnX != 0f || turnY != 0f;
            build = AvatarSpec.build(s.get(Part.BODY));
            size = AvatarSpec.size(s.get(Part.BODY));
            int tone = s.get(Part.SKIN), hair = s.get(Part.HAIR_COLOR), hat = s.get(Part.HAT);
            skin = AvatarRenderer.SKIN[tone];
            skinTint = tint("skin " + tone);
            hairTint = tint("hair " + hair);
            // Under a scarf or turban the hair colour is the cloth's; pale brows vanish on a face
            boolean covered = hat == HIJAB || hat == TURBAN;
            browTint = covered ? tint("hair 0") : luma(AvatarRenderer.HAIR[hair]) < 0.6f ? hairTint
                    : tint(mix(TINTS.get("hair " + hair), TINTS.get("hair 2"), 0.45f));
            outfitTint = tint("cloth " + s.get(Part.OUTFIT));
            clothTint = tint("scarf " + hair);
            shade = new PorterDuffColorFilter(ColorUtils.blendARGB(skin, Color.BLACK, 0.86f), PorterDuff.Mode.SRC_IN);
        }

        void person(boolean blink) {
            int hair = s.get(Part.HAIR), hat = s.get(Part.HAT), face = s.get(Part.FACE), mouth = s.get(Part.MOUTH);
            int eyes = blink ? BLINK : s.get(Part.EYES), beard = s.get(Part.BEARD), glasses = s.get(Part.GLASSES);
            boolean covered = hat == HIJAB || hat == TURBAN;

            int all = c.saveLayer(0, 0, 100, 100, null);      // shadows stay on the person, off the backdrop
            if (!covered && has("back" + hair)) {
                int layer = cutting(hat) ? c.saveLayer(0, 0, 100, 100, null) : -1;
                draw("back" + hair, hairTint, STILL);
                if (layer >= 0) { cut("cut" + hat, STILL); c.restoreToCount(layer); }
            }
            if (hat == HOOD) draw("hatback" + HOOD, outfitTint, STILL);

            String clothes = s.get(Part.OUTFIT_STYLE) + "_" + build;
            wide();
            draw("topb" + clothes, outfitTint, STILL);
            scale();
            if (hat == HIJAB) draw("hatback" + HIJAB, clothTint, STILL);

            String head = "head" + face + "_" + build;
            if (size == 0) draw(head, skinTint, 0f); else fitted(head, skinTint, false);            // slimmer or fuller cheeks and neck
            wide();
            shadow("sh_top" + clothes, STILL);
            draw("top" + clothes, outfitTint, STILL);
            draw("extra" + clothes, null, STILL);
            scale();

            // The face has the first eyes, nose and mouth in it; any others are laid over them
            if (s.get(Part.NOSE) > 0) {
                scale(50f, uz(1.6f), NOSE_SIZE[build], NOSE_SIZE[build]);
                draw("nose" + s.get(Part.NOSE), skinTint, 0f);
                scale();
            }
            if (mouth > 0) {
                scale(50f, uz(-3.5f), MOUTH_WIDE[build], MOUTH_TALL[build]);
                draw("mouth" + mouth, skinTint, 0f);
                draw("in" + mouth, null, 0f);
                scale();
            }
            if (eyes > 0) eyes("lid" + eyes, skinTint);
            float shine = SHINE[s.get(Part.SKIN)];
            if (shine > 0f) {
                alpha = Math.round(255 * shine);
                put("shine", null, PorterDuff.Mode.SRC_ATOP, 0f);
                alpha = 255;
            }
            marks();
            if (eyes > 0) eyes("eye" + eyes, tint("iris " + s.get(Part.EYE_COLOR)));
            else draw("eye0_" + build, tint("iris " + s.get(Part.EYE_COLOR)), 0f);
            if (eyes == 10) eyes("star", null);
            scale(50f, uz(5.9f), 1f, BROW_THICK[build]);
            lower = BROW_LOWER[build];
            draw("brow" + s.get(Part.BROWS), browTint, 0f);
            scale();
            if (beard > 0) beard(beard, face, mouth);
            bindi();
            if (glasses > 0) {
                shadow("sh_glass" + glasses, 0f);
                draw("glass" + glasses, null, 0.30f);
            }
            if (!covered && hat != HOOD) shadow("sh_hair" + hair, 0f);
            if (s.get(Part.EARRINGS) > 0 && hat != HIJAB) draw("ear" + s.get(Part.EARRINGS), null, 0f);
            if (!covered && has("hair" + hair)) {
                int layer = cutting(hat) ? c.saveLayer(0, 0, 100, 100, null) : -1;
                draw("hair" + hair, hairTint, 0.10f);
                if (layer >= 0) { cut("cut" + hat, 0.10f); c.restoreToCount(layer); }
            }
            if (hat > 0) {
                shadow("sh_hat" + hat, 0f);
                draw("hat" + hat, covered ? clothTint : hat == HOOD ? outfitTint : null, 0.16f);
            }
            if (hat == HIJAB && has("cut7")) cut("cut7", 0f);   // no ears outside the scarf
            c.restoreToCount(all);
        }

        /** Neck and shoulders of this size. */
        void wide() {
            scale(50f, 100f, BODY_WIDE[size], 1f);
        }

        /** Hats that press the hair down (a band or a flower crown sits on it instead). */
        boolean cutting(int hat) {
            return hat != HIJAB && has("cut" + hat);
        }

        void beard(int style, int face, int mouth) {
            boolean moustache = style == 2 || style == 5;                     // hangs from the nose, whatever the jaw
            boolean gap = mouth > 0 && has("gap" + mouth);                     // lips that are not where the beard left room for them
            int layer = gap ? c.saveLayer(0, 0, 100, 100, null) : -1;
            if (moustache) {                                                   // and rises with the lip
                lower = -LIP_RISE[mouth] * UNIT;
                draw("beard" + style, browTint, 0f);
                scale();
            } else fitted("beard" + style, browTint, true);
            if (gap) {
                scale(50f, uz(-3.5f), MOUTH_WIDE[build], MOUTH_TALL[build]);
                cut("gap" + mouth, 0f);
                scale();
                c.restoreToCount(layer);
            }
        }

        /** A head or a beard, stretched to this person's jaw. */
        void fitted(String name, ColorFilter colours, boolean beard) {
            Sprite sp = index.get(name);
            Bitmap b = sp == null ? null : picture(ctx, name, sp, px);
            if (b == null) return;
            Jaw mine = new Jaw(s.get(Part.FACE), build), grown = beard ? new Jaw(Jaw.FACE, Jaw.BUILD) : null;
            sheet(b, sp.box, 18, 24, p -> {
                p[0] = (p[0] - 50f) / UNIT;                                 // centimetres
                p[1] = MIDDLE - (p[1] - 50f) / UNIT;
                if (beard) mine.fit(grown, p);
                if (size != 0) p[0] = sized(p[0], p[1], mine);
                p[0] = ux(p[0]);
                p[1] = uz(p[1]);
                bend(p, 0f);
            }, colours, null);
        }

        /** Draws a picture as a soft sheet: {@code to} says where each point of it goes (in the 100 × 100 box). */
        private void sheet(Bitmap b, RectF box, int cols, int rows, Consumer<float[]> to, @Nullable ColorFilter colours, @Nullable PorterDuff.Mode mode) {
            float[] v = new float[(cols + 1) * (rows + 1) * 2], p = new float[2];
            for (int r = 0, i = 0; r <= rows; r++) {
                for (int q = 0; q <= cols; q++, i += 2) {
                    p[0] = (box.left + box.width() * q / cols) * 100f / SHEET;
                    p[1] = (box.top + box.height() * r / rows) * 100f / SHEET;
                    to.accept(p);
                    v[i] = p[0];
                    v[i + 1] = p[1];
                }
            }
            paint(colours, mode);
            c.drawBitmapMesh(b, cols, rows, v, 0, null, 0, paint);
            paint(null, null);
        }

        private void paint(@Nullable ColorFilter colours, @Nullable PorterDuff.Mode mode) {
            paint.setShader(null);
            paint.setColor(Color.BLACK);
            paint.setAlpha(alpha);
            paint.setColorFilter(colours);
            paint.setXfermode(mode == null ? null : new PorterDuffXfermode(mode));
        }

        /**
         * A head that turns a little: the face is a dome, so its middle moves most, the nose a bit more, and the rim
         * and the ears stay. Everything on the face goes through here, so it all moves as one.
         */
        void bend(float[] p, float near) {
            if (!turning || near < 0f) return;
            float x = (p[0] - 50f) / UNIT, z = MIDDLE - (p[1] - 50f) / UNIT;
            float dome = Math.max(0f, 1f - square(x / 9.4f) - square((z - 3.4f) / 12.6f));
            float nose = 0.22f * (float) Math.exp(-square(x / 1.7f) - square((z - 0.6f) / 2.1f));
            p[0] += tx * 3.4f * (dome + nose + near);
            p[1] += ty * 2.4f * (dome + nose + near);
        }

        /** Where a point of the face goes on a slimmer or fuller person: cheeks and jaw by one measure, neck and chest by another. */
        float sized(float x, float z, Jaw jaw) {
            float edge = 7.4f, side = Math.min(Math.abs(x), edge);                          // ears move with the cheek
            float cheek = (JAW_WIDE[size] - 1f) * smooth(4.5f, -2.5f, z) * smooth(edge * 0.28f, edge * 0.85f, side);
            float neck = BODY_WIDE[size] - 1f, low = smooth(jaw.chin + 1.2f, jaw.chin - 1.2f, z);
            return x + Math.signum(x) * (side * cheek * (1f - low) + Math.abs(x) * neck * low);
        }

        // ── Marks: small enough to paint ─────────────────────────────────────

        void marks() {
            switch (s.get(Part.MARKS)) {
                case 1:                                                     // freckles: a picture of where the skin is darker
                    put("freckles", new PorterDuffColorFilter(ColorUtils.blendARGB(skin, 0xFF351409, 0.70f), PorterDuff.Mode.SRC_IN), PorterDuff.Mode.SRC_ATOP, 0f);
                    break;
                case 2: mole(62.4f, 59.6f, 0.56f); break;
                case 3: mole(42.6f, 60f, 0.50f); break;                     // beauty mark
                case 4: rosy(-1); rosy(1); break;
                case 6:                                                     // glitter
                    for (int side = -1; side <= 1; side += 2) {
                        star(50 + side * 14.6f, 53.4f, 2.2f);
                        star(50 + side * 11.2f, 56.8f, 1.5f);
                        star(50 + side * 17.4f, 57.3f, 1.2f);
                    }
                    break;
                default: break;
            }
        }

        /** Where a spot on the face is now. */
        private float[] spot(float x, float y) {
            float[] p = {x, y};
            bend(p, 0f);
            return p;
        }

        void bindi() {
            if (s.get(Part.MARKS) != 5) return;
            float[] p = spot(50f, 38f + BROW_LOWER[build] * 0.5f);
            paint.setColor(0xFFC01F36);
            c.drawCircle(p[0], p[1], 1.12f, paint);
            paint.setColor(0x59FFFFFF);
            c.drawCircle(p[0] - 0.35f, p[1] - 0.38f, 0.30f, paint);
        }

        void mole(float atX, float atY, float r) {
            float[] p = spot(atX, atY);
            paint.setColor(ColorUtils.blendARGB(skin, 0xFF1E0E08, 0.72f));
            c.drawCircle(p[0], p[1], r, paint);
            paint.setColor(0x33FFFFFF);
            c.drawCircle(p[0] - r * 0.3f, p[1] - r * 0.35f, r * 0.35f, paint);
        }

        /** A flush over the cheekbone: widest under the eye, rising towards the ear. */
        void rosy(int side) {
            int pink = luma(skin) > 0.45f ? 0xFFE8566A : 0xFFB4323F;
            float[] p = spot(50 + side * 12.6f, 55.4f);
            float x = p[0], y = p[1], r = 8.6f;
            c.save();
            c.rotate(side * -24f, x, y);
            c.scale(1f, 0.72f, x, y);
            paint.setShader(new RadialGradient(x, y, r, new int[]{ColorUtils.setAlphaComponent(pink, 40),
                    ColorUtils.setAlphaComponent(pink, 30), ColorUtils.setAlphaComponent(pink, 10), ColorUtils.setAlphaComponent(pink, 0)},
                    new float[]{0f, 0.38f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, paint);
            paint.setShader(null);
            c.restore();
        }

        void star(float atX, float atY, float r) {
            float[] at = spot(atX, atY);
            float x = at[0], y = at[1];
            Path p = new Path();
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4;
                float q = i % 2 == 0 ? r : r * 0.34f;
                float px = x + (float) Math.sin(a) * q, py = y - (float) Math.cos(a) * q;
                if (i == 0) p.moveTo(px, py); else p.lineTo(px, py);
            }
            p.close();
            paint.setColor(0xFFFFD66B);
            c.drawPath(p, paint);
            paint.setColor(0xCCFFFFFF);
            c.drawCircle(x, y, r * 0.22f, paint);
        }

        // ── Pictures ─────────────────────────────────────────────────────────

        boolean has(String name) {
            return index.containsKey(name);
        }

        void draw(String name, @Nullable ColorFilter colours, float near) {
            put(name, colours, null, near);
        }

        /** Darkens what is already painted, only where there is something painted. */
        void shadow(String name, float near) {
            put(name, shade, PorterDuff.Mode.SRC_ATOP, near);
        }

        void cut(String name, float near) {
            put(name, null, PorterDuff.Mode.DST_OUT, near);
        }

        /** From here on, pictures are drawn this much bigger or smaller around (x, y). */
        void scale(float x, float y, float wide, float tall) {
            aboutX = x;
            aboutY = y;
            scaleX = wide;
            scaleY = tall;
            lower = 0f;
        }

        void scale() {
            scale(50f, 50f, 1f, 1f);
        }

        /** Each eye is sized around its own middle, so the eyes stay where they are. */
        void eyes(String name, @Nullable ColorFilter colours) {
            float k = EYE_SIZE[build], apart = 3.1f;
            if (k == 1f) { draw(name, colours, 0f); return; }
            if (turning) {
                Sprite sp = index.get(name);
                Bitmap b = sp == null ? null : picture(ctx, name, sp, px);
                if (b != null) sheet(b, sp.box, 16, 8, p -> {
                    float side = Math.signum(p[0] - 50f), middle = 50f + side * apart * UNIT, whole = smooth(0f, 4f, Math.abs(p[0] - 50f));
                    p[0] += (p[0] - middle) * (k - 1f) * whole;
                    p[1] += (p[1] - uz(3.5f)) * (k - 1f);
                    bend(p, 0f);
                }, colours, null);
                return;
            }
            for (int side = -1; side <= 1; side += 2) {
                half = side;
                scale(ux(side * apart), uz(3.5f), k, k);
                draw(name, colours, 0f);
            }
            half = 0;
            scale();
        }

        private float aboutX = 50f, aboutY = 50f, scaleX = 1f, scaleY = 1f;
        /** Shifts the picture down (after sizing it), until the next {@link #scale}. */
        private float lower;
        /** −1 or 1: only that half of the sheet. */
        private int half;
        private int alpha = 255;

        private void put(String name, @Nullable ColorFilter colours, @Nullable PorterDuff.Mode mode, float near) {
            Sprite sp = index.get(name);
            if (sp == null) return;
            Bitmap b = picture(ctx, name, sp, px);
            if (b == null) return;
            if (turning && near >= 0f) {
                sheet(b, sp.box, Math.max(4, Math.round(sp.box.width() / 40f)), Math.max(4, Math.round(sp.box.height() / 40f)), p -> {
                    p[0] = aboutX + (p[0] - aboutX) * scaleX;
                    p[1] = aboutY + (p[1] - aboutY) * scaleY + lower;
                    bend(p, near);
                }, colours, mode);
                return;
            }
            float left = sp.box.left, right = sp.box.right;
            src.set(0, 0, b.getWidth(), b.getHeight());
            if (half != 0) {
                float per = b.getWidth() / sp.box.width();
                int middle = Math.max(0, Math.min(b.getWidth(), Math.round((SHEET / 2f - left) * per)));
                if (half < 0) { src.right = middle; right = left + middle / per; }
                else { src.left = middle; left += middle / per; }
                if (src.width() <= 0) return;
            }
            float k = 100f / SHEET;
            dst.set(aboutX + (left * k - aboutX) * scaleX, aboutY + (sp.box.top * k - aboutY) * scaleY + lower,
                    aboutX + (right * k - aboutX) * scaleX, aboutY + (sp.box.bottom * k - aboutY) * scaleY + lower);
            paint(colours, mode);
            c.drawBitmap(b, src, dst, paint);
            paint(null, null);
        }

        private static float square(float v) {
            return v * v;
        }
    }

    // ── Colour ───────────────────────────────────────────────────────────────

    /** One of the colours in tints.txt; plain if it isn't there. */
    @Nullable
    private static ColorFilter tint(@NonNull String name) {
        return tint(TINTS.get(name));
    }

    /** 3 × 4 numbers (what red, green and blue of the picture give, and what is always there) as a filter. */
    @Nullable
    private static ColorFilter tint(@Nullable float[] v) {
        if (v == null) return null;
        float[] m = new float[20];
        for (int i = 0; i < 3; i++) {
            m[i * 5] = v[i * 4];
            m[i * 5 + 1] = v[i * 4 + 1];
            m[i * 5 + 2] = v[i * 4 + 2];
            m[i * 5 + 4] = v[i * 4 + 3] * 255f;
        }
        m[18] = 1f;
        return new ColorMatrixColorFilter(new ColorMatrix(m));
    }

    @Nullable
    private static float[] mix(@Nullable float[] a, @Nullable float[] b, float share) {
        if (a == null || b == null) return a;
        float[] m = new float[a.length];
        for (int i = 0; i < m.length; i++) m[i] = a[i] + (b[i] - a[i]) * share;
        return m;
    }

    private static float luma(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }
}
