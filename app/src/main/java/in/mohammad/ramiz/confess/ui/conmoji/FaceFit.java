package in.mohammad.ramiz.confess.ui.conmoji;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Measures a face from its outlines (ML Kit face contours: the face oval, brows, eyes, nose, lips),
 * for {@link FaceMatch}.
 *
 * Everything is worked out in the face's own frame, so a tilted phone or a face further away gives
 * the same numbers: 0,0 is midway between the eyes, 1 is the distance between them, u runs to the
 * picture's right and v runs down the face. Nothing relies on which point of an outline comes first,
 * or on which eye the detector calls "left".
 */
public final class FaceFit {

    private FaceFit() { }

    /** The outlines of one face, in the picture's pixels ({x, y} per point). */
    public static final class Points {
        public float[][] oval, eyeA, eyeB, browTopA, browBottomA, browTopB, browBottomB;
        public float[][] upperLipTop, upperLipBottom, lowerLipTop, lowerLipBottom, noseBridge, noseBottom;
        /** Head turn and tilt in degrees; 0 = straight at the camera. */
        public float yaw, pitch;

        /** Every outline is there (the detector leaves some out on small or half-hidden faces). */
        public boolean complete() {
            for (float[][] c : new float[][][]{oval, eyeA, eyeB, browTopA, browBottomA, browTopB, browBottomB,
                    upperLipTop, upperLipBottom, lowerLipTop, lowerLipBottom, noseBridge, noseBottom}) {
                if (c == null || c.length < 2) return false;
            }
            return oval.length >= 12 && eyeA.length >= 6 && eyeB.length >= 6;
        }
    }

    // ── The face's own frame ─────────────────────────────────────────────────

    /** Converts between the picture and the face's frame, and knows the oval's edges. */
    public static final class Frame {
        private final float mx, my, rx, ry;
        /** Pixels between the eyes. */
        public final float unit;
        private final float[][] oval;
        /** v of the oval's top (hairline) and bottom (chin). */
        public final float top, chin;

        private Frame(float mx, float my, float rx, float ry, float unit, float[][] ovalPx) {
            this.mx = mx;
            this.my = my;
            this.rx = rx;
            this.ry = ry;
            this.unit = unit;
            oval = new float[ovalPx.length][];
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int i = 0; i < ovalPx.length; i++) {
                oval[i] = face(ovalPx[i]);
                lo = Math.min(lo, oval[i][1]);
                hi = Math.max(hi, oval[i][1]);
            }
            top = lo;
            chin = hi;
        }

        @Nullable
        static Frame of(@NonNull Points p) {
            if (!p.complete()) return null;
            float[] a = centre(p.eyeA), b = centre(p.eyeB);
            if (a[0] > b[0]) { float[] t = a; a = b; b = t; }                 // a is on the picture's left
            float dx = b[0] - a[0], dy = b[1] - a[1], unit = (float) Math.hypot(dx, dy);
            if (unit < 8f) return null;
            Frame f = new Frame((a[0] + b[0]) / 2f, (a[1] + b[1]) / 2f, dx / unit, dy / unit, unit, p.oval);
            return f.chin < 0.6f || f.top > -0.2f ? null : f;                 // not a face the right way up
        }

        /** Picture → face frame. */
        float[] face(float[] p) {
            float x = p[0] - mx, y = p[1] - my;
            return new float[]{(x * rx + y * ry) / unit, (-x * ry + y * rx) / unit};
        }

        /** Face frame → picture. */
        float[] picture(float u, float v) {
            return new float[]{mx + unit * (u * rx - v * ry), my + unit * (u * ry + v * rx)};
        }

        /** Where the face's outline is at height v: {left u, right u}. */
        float[] edges(float v) {
            v = Math.max(top + 0.02f, Math.min(chin - 0.02f, v));
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int i = 0; i < oval.length; i++) {
                float[] a = oval[i], b = oval[(i + 1) % oval.length];
                if ((a[1] <= v) == (b[1] <= v)) continue;
                float u = a[0] + (b[0] - a[0]) * (v - a[1]) / (b[1] - a[1]);
                lo = Math.min(lo, u);
                hi = Math.max(hi, u);
            }
            return lo > hi ? new float[]{-1f, 1f} : new float[]{lo, hi};
        }

        float width(float v) {
            float[] e = edges(v);
            return e[1] - e[0];
        }
    }

    static float[] centre(@NonNull float[][] c) {
        float x = 0, y = 0;
        for (float[] p : c) { x += p[0]; y += p[1]; }
        return new float[]{x / c.length, y / c.length};
    }

    // ── Measures ─────────────────────────────────────────────────────────────

    /** Measure, its value on an average face, how big a difference counts as "clearly so", ratio or amount. */
    private static final Object[][] SCALE = {
            {"tall", 1.15f, 0.09f, true}, {"jaw", 0.86f, 0.075f, true}, {"chin", 0.65f, 0.15f, true},
            {"cheek", 0.95f, 0.05f, true}, {"temple", 0.80f, 0.07f, true}, {"noseW", 0.50f, 0.25f, true}, {"noseL", 0.77f, 0.18f, true},
            {"eyeOpen", 0.30f, 0.32f, true}, {"browThick", 0.088f, 0.35f, true}, {"browArch", 0.08f, 0.05f, false}};

    /** Proportions of a face, in units of the distance between the eyes. */
    @NonNull
    static Map<String, Float> measures(@NonNull Points p, @NonNull Frame f) {
        Map<String, Float> m = new LinkedHashMap<>();
        float widest = 0.01f;
        for (float v = f.top; v < f.chin; v += 0.05f) widest = Math.max(widest, f.width(v));
        float nose = f.face(centre(p.noseBottom))[1], mouth = f.face(centre(p.lowerLipTop))[1];
        float atMouth = f.width(mouth);
        m.put("tall", (f.chin - f.top) / widest);
        m.put("jaw", atMouth / widest);
        m.put("chin", f.width(mouth + (f.chin - mouth) * 0.62f) / Math.max(0.01f, atMouth));
        m.put("cheek", f.width(nose) / widest);
        float brows = Math.min(highest(p.browTopA, f), highest(p.browTopB, f));
        m.put("temple", f.width((f.top + brows) / 2f) / widest);                // halfway up the forehead
        m.put("noseW", spanU(p.noseBottom, f));
        m.put("noseL", nose - highest(p.noseBridge, f));
        m.put("eyeOpen", (openness(p.eyeA, f) + openness(p.eyeB, f)) / 2f);
        m.put("browThick", (thickness(p.browTopA, p.browBottomA, f) + thickness(p.browTopB, p.browBottomB, f)) / 2f);
        m.put("browArch", (arch(p.browTopA, f) + arch(p.browTopB, f)) / 2f);
        return m;
    }

    /** How far each proportion is from the average face: 0 = the same, ±1 = clearly more or less. */
    @NonNull
    static Map<String, Float> differences(@NonNull Map<String, Float> mine) {
        Map<String, Float> out = new LinkedHashMap<>();
        for (Object[] row : SCALE) {
            Float v = mine.get((String) row[0]);
            if (v == null || v.isNaN()) continue;
            float ref = (float) row[1], diff = (boolean) row[3] ? v / ref - 1f : v - ref;
            out.put((String) row[0], Math.round(diff / (float) row[2] * 100f) / 100f);
        }
        return out;
    }

    /** Gap between the lips, as a share of the mouth's width: a grin shows teeth. */
    static float mouthOpen(@NonNull Points p, @NonNull Frame f) {
        float gap = middle(p.lowerLipTop, f) - middle(p.upperLipBottom, f);
        return gap / Math.max(0.01f, spanU(p.upperLipTop, f));
    }

    /** v of an outline halfway along its width. */
    private static float middle(float[][] c, Frame f) {
        float u = f.face(centre(c))[0], best = 0f, off = Float.MAX_VALUE;
        for (float[] q : c) {
            float[] t = f.face(q);
            if (Math.abs(t[0] - u) < off) { off = Math.abs(t[0] - u); best = t[1]; }
        }
        return best;
    }

    private static float spanU(float[][] c, Frame f) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (float[] q : c) { float u = f.face(q)[0]; lo = Math.min(lo, u); hi = Math.max(hi, u); }
        return hi - lo;
    }

    private static float highest(float[][] c, Frame f) {
        float lo = Float.MAX_VALUE;
        for (float[] q : c) lo = Math.min(lo, f.face(q)[1]);
        return lo;
    }

    private static float openness(float[][] eye, Frame f) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (float[] q : eye) { float v = f.face(q)[1]; lo = Math.min(lo, v); hi = Math.max(hi, v); }
        return (hi - lo) / Math.max(0.01f, spanU(eye, f));
    }

    private static float thickness(float[][] top, float[][] bottom, Frame f) {
        return f.face(centre(bottom))[1] - f.face(centre(top))[1];
    }

    /** How far the brow's highest point sits above the line between its ends. */
    private static float arch(float[][] top, Frame f) {
        float[] a = null, b = null;
        for (float[] q : top) {
            float[] t = f.face(q);
            if (a == null || t[0] < a[0]) a = t;
            if (b == null || t[0] > b[0]) b = t;
        }
        return a == null ? 0f : (a[1] + b[1]) / 2f - highest(top, f);
    }

    // ── Colours from the picture ─────────────────────────────────────────────

    /** Skin, hair and eye colour sampled from one upright picture. */
    public static final class Colours {
        public final int skin, hair, eye;

        Colours(int skin, int hair, int eye) {
            this.skin = skin;
            this.hair = hair;
            this.eye = eye;
        }
    }

    @Nullable
    static Colours sample(@NonNull Bitmap bmp, @NonNull Points p, @NonNull Frame f) {
        if (f.unit < 16f) return null;                                        // too small to read colours
        int patch = Math.max(2, Math.round(f.unit * 0.045f)), small = Math.max(1, patch / 2);

        List<int[]> white = new ArrayList<>(), iris = new ArrayList<>(), skin = new ArrayList<>(), hair = new ArrayList<>();
        for (float[][] eye : new float[][][]{p.eyeA, p.eyeB}) {
            float[] at = f.face(centre(eye));
            for (int side = -1; side <= 1; side += 2) {
                // The iris beside the pupil (a highlight may sit on one side), and the white beyond it
                iris.add(patch(bmp, f.picture(at[0] + side * 0.07f, at[1] + 0.02f), small));
                white.add(patch(bmp, f.picture(at[0] + side * 0.145f, at[1] + 0.02f), small));
            }
        }

        // Skin: both cheeks, and the forehead where a fringe doesn't cover it
        float brow = Math.min(highest(p.browTopA, f), highest(p.browTopB, f)), forehead = brow + (f.top - brow) * 0.4f;
        float nose = f.face(centre(p.noseBottom))[1];
        for (int side = -1; side <= 1; side += 2) {
            skin.add(patch(bmp, f.picture(side * 0.76f, nose * 0.74f), patch));
            skin.add(patch(bmp, f.picture(side * 0.83f, nose * 0.40f), patch));
            skin.add(patch(bmp, f.picture(f.edges(nose * 0.66f)[side < 0 ? 0 : 1] * 0.84f, nose * 0.66f), patch));
            // Hair: over the forehead and above both temples, a little behind the hairline
            hair.add(patch(bmp, f.picture(side * 0.80f, f.top - 0.17f), patch));
            hair.add(patch(bmp, f.picture(side * 0.40f, f.top - 0.40f), patch));
        }
        hair.add(patch(bmp, f.picture(0f, f.top - 0.46f), patch));
        int[] cheeks = median(skin);
        for (float u : new float[]{-0.28f, 0f, 0.28f}) {
            int[] c = patch(bmp, f.picture(u, forehead), patch);
            if (Math.abs(c[0] - cheeks[0]) + Math.abs(c[1] - cheeks[1]) + Math.abs(c[2] - cheeks[2]) < 90) skin.add(c);
        }

        // White balance, only from spots that really look like eye white: bright and nearly grey
        List<int[]> clean = new ArrayList<>();
        for (int[] c : white) {
            int hi = Math.max(c[0], Math.max(c[1], c[2])), lo = Math.min(c[0], Math.min(c[1], c[2]));
            if (hi > 90 && hi - lo < hi * 0.2f && c[2] > cheeks[2] * 1.05f) clean.add(c);
        }
        float[] gain = {1f, 1f, 1f};
        if (clean.size() >= 2) {
            int[] wb = median(clean);
            float avg = (wb[0] + wb[1] + wb[2]) / 3f;
            for (int c = 0; c < 3; c++) gain[c] = clamp(avg / Math.max(1, wb[c]), 0.88f, 1.14f);
        }

        return new Colours(balanced(median(skin), gain), balanced(median(hair), gain), balanced(median(iris), gain));
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int balanced(int[] rgb, float[] gain) {
        int r = Math.round(clamp(rgb[0] * gain[0], 0, 255));
        int g = Math.round(clamp(rgb[1] * gain[1], 0, 255));
        int b = Math.round(clamp(rgb[2] * gain[2], 0, 255));
        return Color.rgb(r, g, b);
    }

    /** Median colour of a square patch. */
    static int[] patch(Bitmap bmp, float[] p, int r) {
        List<int[]> px = new ArrayList<>();
        int cx = Math.round(p[0]), cy = Math.round(p[1]);
        for (int y = cy - r; y <= cy + r; y++) {
            for (int x = cx - r; x <= cx + r; x++) {
                if (x < 0 || y < 0 || x >= bmp.getWidth() || y >= bmp.getHeight()) continue;
                int c = bmp.getPixel(x, y);
                px.add(new int[]{Color.red(c), Color.green(c), Color.blue(c)});
            }
        }
        return px.isEmpty() ? new int[]{128, 128, 128} : median(px);
    }

    @NonNull
    static int[] median(@NonNull List<int[]> px) {
        int n = px.size();
        int[] out = new int[3];
        int[] ch = new int[n];
        for (int c = 0; c < 3; c++) {
            for (int i = 0; i < n; i++) ch[i] = px.get(i)[c];
            Arrays.sort(ch);
            out[c] = ch[n / 2];
        }
        return out;
    }
}
