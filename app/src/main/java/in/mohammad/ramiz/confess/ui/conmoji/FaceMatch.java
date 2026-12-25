package in.mohammad.ramiz.confess.ui.conmoji;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;

/**
 * A selfie → the closest avatar parts. Nothing is bent to fit: the face is measured, and each part
 * is picked from the ones drawn for the avatar (that is what keeps every result good-looking).
 *
 *  - face shape, nose, brows, eyes, mouth: from the outlines of the face, compared with an average face;
 *  - skin, hair and eye colour: the nearest palette colours, after a white balance on the eyes;
 *  - beard and hair length: from how dark the picture is around the mouth, jaw and shoulders.
 *
 * Hair can't be read reliably from one picture, so {@link Result#candidates} offers several
 * haircuts of the likely length and the person picks. Everything happens on the phone; only the
 * avatar code leaves this class. To see the numbers on a test phone: adb shell setprop log.tag.FaceMatch DEBUG
 */
public final class FaceMatch {

    private static final String TAG = "FaceMatch";

    /** Hair length guesses. */
    private static final int BALD = 0, SHORT = 1, EARS = 2, JAW = 3, LONG = 4;

    /** Haircuts to offer for each guess, most likely first (Part.HAIR numbers). */
    private static final int[][] HAIRCUTS = {
            {0, 1, 2, 19, 3, 8, 4, 11, 17},
            {3, 2, 4, 8, 19, 1, 11, 17, 9, 12, 15, 16},
            {11, 7, 2, 4, 3, 16, 9, 5, 19, 12, 8, 17},              // over the ears
            {7, 16, 11, 13, 4, 9, 5, 15, 10, 3, 6, 14},             // to the jaw
            {6, 13, 16, 10, 5, 18, 7, 14, 15, 9, 11, 4}};

    /** Everyday hair colours (Part.HAIR_COLOR numbers): a selfie never suggests blue hair. */
    private static final int[] NATURAL_HAIR = {0, 1, 2, 3, 4, 5, 6, 11, 14};

    private FaceMatch() { }

    /** What the selfie matched. */
    public static final class Result {
        /** The matched face with the first haircut, on the backdrop and clothes it started with. */
        @NonNull public final AvatarSpec best;
        /** The same face with different haircuts, most likely first. */
        @NonNull public final List<AvatarSpec> candidates;

        Result(@NonNull AvatarSpec best, @NonNull List<AvatarSpec> candidates) {
            this.best = best;
            this.candidates = candidates;
        }
    }

    /** Collects a second or so of good frames, then matches them together (steadier than one picture). */
    public static final class Collector {
        private final Map<String, List<Float>> shape = new LinkedHashMap<>();
        private final List<int[]> skin = new ArrayList<>(), hair = new ArrayList<>(), eye = new ArrayList<>();
        private final List<Float> chin = new ArrayList<>(), lip = new ArrayList<>(), jaw = new ArrayList<>(), open = new ArrayList<>();
        private final int[] lengths = new int[HAIRCUTS.length];
        private int frames;

        /** @param p the outlines of the face in {@code picture}'s pixels */
        public void add(@NonNull FaceFit.Points p, @NonNull Bitmap picture) {
            FaceFit.Frame f = FaceFit.Frame.of(p);
            FaceFit.Colours c = f == null ? null : FaceFit.sample(picture, p, f);
            if (c == null) return;
            frames++;
            for (Map.Entry<String, Float> e : FaceFit.measures(p, f).entrySet()) {
                shape.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
            }
            skin.add(rgb(c.skin));
            hair.add(rgb(c.hair));
            eye.add(rgb(c.eye));
            float light = (float) lab(c.skin)[0];
            float nose = f.face(FaceFit.centre(p.noseBottom))[1], lipTop = f.face(FaceFit.centre(p.upperLipTop))[1];
            float lipEnd = f.face(FaceFit.centre(p.lowerLipBottom))[1], under = nose + (lipTop - nose) * 0.45f;
            chin.add(light - Math.min(lightness(picture, f, 0f, lipEnd + (f.chin - lipEnd) * 0.45f),
                    lightness(picture, f, 0f, lipEnd + (f.chin - lipEnd) * 0.7f)));
            lip.add(light - Math.min(lightness(picture, f, 0f, under),
                    Math.min(lightness(picture, f, -0.16f, under), lightness(picture, f, 0.16f, under))));
            float low = lipEnd + (f.chin - lipEnd) * 0.1f;
            float[] side = f.edges(low);
            jaw.add(light - (lightness(picture, f, side[0] * 0.78f, low) + lightness(picture, f, side[1] * 0.78f, low)) / 2f);
            open.add(FaceFit.mouthOpen(p, f));
            lengths[length(picture, f, c, nose * 0.4f, lipEnd)]++;
        }

        public int frames() {
            return frames;
        }

        /** @param from the avatar to start from (its backdrop, clothes and accessories stay) */
        @Nullable
        public Result match(@NonNull AvatarSpec from) {
            if (frames == 0) return null;
            Map<String, Float> typical = new LinkedHashMap<>();
            for (Map.Entry<String, List<Float>> e : shape.entrySet()) typical.put(e.getKey(), mid(e.getValue()));
            Map<String, Float> d = FaceFit.differences(typical);
            int skinRgb = rgb(FaceFit.median(skin)), hairRgb = rgb(FaceFit.median(hair));
            int len = 0;
            for (int i = 1; i < lengths.length; i++) if (lengths[i] > lengths[len]) len = i;

            boolean grin = mid(open) > 0.16f;
            int beard = beard(mid(lip), mid(chin), mid(jaw));
            if (len == JAW && (beard == 4 || beard == 6 || beard == 7)) len = SHORT;      // that was the beard

            AvatarSpec s = from
                    .with(Part.SKIN, nearest(skinRgb, AvatarRenderer.SKIN, null))
                    .with(Part.HAIR_COLOR, len == BALD ? 1 : nearest(hairRgb, AvatarRenderer.HAIR, NATURAL_HAIR))
                    .with(Part.EYE_COLOR, eyeColour(rgb(FaceFit.median(eye))))
                    .with(Part.FACE, faceShape(d))
                    .with(Part.NOSE, nose(d, grin))
                    .with(Part.BROWS, brows(d))
                    .with(Part.EYES, at(d, "eyeOpen") > 1.5f ? 1 : 0)
                    .with(Part.MOUTH, grin ? 1 : 0)
                    .with(Part.BEARD, beard)
                    .with(Part.MARKS, 0);
            int hat = s.get(Part.HAT);
            if (hat != 7 && hat != 8) s = s.with(Part.HAT, 0);            // a hijab or turban stays on

            List<AvatarSpec> list = new ArrayList<>();
            for (int cut : HAIRCUTS[len]) list.add(s.with(Part.HAIR, cut));
            if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, String.format(Locale.ROOT, "%s len=%d lip=%.0f chin=%.0f jaw=%.0f %s",
                    list.get(0).encode(), len, mid(lip), mid(chin), mid(jaw), d));
            return new Result(list.get(0), list);
        }
    }

    // ── Shapes: each number is "how far from average", ±1 = clearly so ────────

    private static float at(@NonNull Map<String, Float> d, @NonNull String key) {
        Float v = d.get(key);
        return v == null || v.isNaN() ? 0f : v;
    }

    private static int faceShape(@NonNull Map<String, Float> d) {
        float tall = at(d, "tall"), jaw = at(d, "jaw"), chin = at(d, "chin"), cheek = at(d, "cheek");
        float temple = at(d, "temple");                              // how wide the forehead is
        float[] score = {
                1f,                                                  // oval: nothing stands out
                -1.1f * tall + 0.3f * cheek,                         // round
                1.15f * tall,                                        // long
                -0.9f * jaw - 0.55f * chin + 0.45f * temple,         // heart: narrow jaw and chin, wide forehead
                0.95f * jaw + 0.6f * chin,                           // square
                -0.75f * jaw - 0.25f * chin - 0.85f * temple,        // diamond: narrow above and below the cheekbones
                0.85f * jaw + 0.2f * chin - 0.85f * temple};         // triangle: the jaw is the widest part
        int best = 0;
        for (int i = 1; i < score.length; i++) if (score[i] > score[best]) best = i;
        return best;
    }

    private static int nose(@NonNull Map<String, Float> d, boolean grin) {
        float wide = at(d, "noseW") - (grin ? 0.5f : 0f), tall = at(d, "noseL");
        if (wide > 0.75f) return 3;
        if (tall < -0.6f) return 1;                                  // button
        if (tall > 0.6f) return 2;                    // straight
        return 0;
    }

    private static int brows(@NonNull Map<String, Float> d) {
        float thick = at(d, "browThick"), arch = at(d, "browArch");
        if (thick > 0.6f) return arch < -0.3f ? 4 : 1;
        if (arch > 0.6f) return 2;
        return 0;
    }

    /** How much darker than the cheeks (L*): above the lip, the chin, the jaw. */
    private static int beard(float lip, float chin, float jaw) {
        boolean l = lip > 13f, c = chin > 13f, j = jaw > 11f;
        if (l && c && j) return chin > 24f && lip > 20f ? (jaw > 26f ? 4 : 7) : 1;    // full, short, stubble
        if (l && c) return chin > 20f ? 3 : 1;                        // goatee
        if (l) return lip > 20f ? 2 : 0;                              // moustache
        if (c && j) return 6;                                         // chin strap
        return 0;
    }

    // ── Hair length: is the picture hair-coloured beside the jaw, at the shoulders…? ──

    private static int length(@NonNull Bitmap b, @NonNull FaceFit.Frame f, @NonNull FaceFit.Colours c, float earV, float jawV) {
        double[] hair = lab(c.hair), skin = lab(c.skin);
        if (distance(hair, skin) < 11) return BALD;                           // "hair" above the forehead is skin
        int patch = Math.max(2, Math.round(f.unit * 0.045f));
        float[] ear = f.edges(earV), edge = f.edges(jawV);
        float wide = ear[1] - ear[0];
        int ears = 0, jaw = 0, shoulder = 0;
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            if (like(b, f.picture(ear[i] + side * wide * 0.07f, earV), patch, hair, skin)) ears++;
            boolean j = false, sh = false;                                    // a little out, and further out
            for (float out = 0.06f; out < 0.27f; out += 0.05f) {
                j |= like(b, f.picture(edge[i] + side * wide * out, jawV), patch, hair, skin);
                sh |= like(b, f.picture(edge[i] + side * wide * out, jawV + 0.95f), patch, hair, skin);
            }
            if (j) jaw++;
            if (sh) shoulder++;
        }
        if (shoulder > 0 && jaw > 0) return LONG;
        return jaw > 0 ? JAW : ears > 1 ? EARS : SHORT;
    }

    private static boolean like(Bitmap b, float[] at, int r, double[] hair, double[] skin) {
        if (at[0] < r || at[1] < r || at[0] >= b.getWidth() - r || at[1] >= b.getHeight() - r) return false;
        double[] v = lab(rgb(FaceFit.patch(b, at, r)));
        double d = distance(v, hair);
        return d < 17 && d < distance(v, skin) * 0.9;
    }

    /** Lightness (L*) of the picture at one place on the face. */
    private static float lightness(Bitmap b, FaceFit.Frame f, float u, float v) {
        return (float) lab(rgb(FaceFit.patch(b, f.picture(u, v), Math.max(2, Math.round(f.unit * 0.032f)))))[0];
    }

    // ── Colours ───────────────────────────────────────────────────────────────

    /** The closest palette entry to the eye (CIELAB), lightness counting a little less: selfies are lit unevenly. */
    private static int nearest(int rgb, @NonNull int[] palette, @Nullable int[] only) {
        double[] want = lab(rgb);
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int k = 0; k < (only == null ? palette.length : only.length); k++) {
            int i = only == null ? k : only[k];
            double[] have = lab(palette[i]);
            double dl = (want[0] - have[0]) * 0.8, da = want[1] - have[1], db = want[2] - have[2];
            double d = dl * dl + da * da + db * db;
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    /** Irises are tiny and shaded: go by which way the colour leans rather than the exact shade. */
    private static int eyeColour(int c) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        float light = (r + g + b) / 3f, spread = Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));
        if (light < 32) return 0;                                    // near black
        if (light > 58 && b > r * 1.10f) return 4;                   // blue
        if (light > 58 && g > r * 1.03f && g >= b) return 3;         // green
        if (light > 95 && spread < 14) return 5;                     // grey
        if (light > 105 && r > b * 1.35f) return 2;                   // hazel
        return 1;                                                    // brown
    }

    private static double[] lab(int c) {
        double[] out = new double[3];
        ColorUtils.colorToLAB(c | 0xFF000000, out);
        return out;
    }

    private static double distance(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return Math.sqrt(x * x + y * y + z * z);
    }

    private static int[] rgb(int c) {
        return new int[]{Color.red(c), Color.green(c), Color.blue(c)};
    }

    private static int rgb(int[] c) {
        return Color.rgb(c[0], c[1], c[2]);
    }

    private static float mid(@NonNull List<Float> v) {
        if (v.isEmpty()) return 0f;
        List<Float> s = new ArrayList<>(v);
        Collections.sort(s);
        return s.get(s.size() / 2);
    }
}
