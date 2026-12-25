package in.mohammad.ramiz.confess.ui.components;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.Random;

import in.mohammad.ramiz.confess.R;

/**
 * A designed avatar, stored in the user's {@code avatar} field:
 * {@code "av1:k2.a0.h3.c1.e0.i0.b1.n0.m2.s0.f0.r0.g0.x0.y0.o3.d5.p0.z0.u3"} — one letter per part,
 * one number per choice. The server checks exactly these letters and ranges (app/schemas/user.py,
 * AVATAR_PARTS), so keep them in sync.
 *
 * Backward compatible on purpose: apps before 6.3 skip letters they don't know and show choice 0
 * for numbers past their range, so a new avatar still draws on an old phone, only plainer.
 *
 * Illustrated and non-photographic on purpose: it shows a mood, never who you are.
 */
public final class AvatarSpec {

    public static final String PREFIX = "av1:";

    /** How the studio shows a part's choices. */
    public enum Kind { FACE, SWATCH, BACKDROP }

    /** One customisable part, in the studio's order. */
    public enum Part {
        SKIN('k', 12, R.string.avs_skin, Kind.SWATCH),
        FACE('a', 7, R.string.avs_face, Kind.FACE),
        HAIR('h', 20, R.string.avs_hair, Kind.FACE),
        HAIR_COLOR('c', 16, R.string.avs_hair_color, Kind.SWATCH),
        EYES('e', 12, R.string.avs_eyes, Kind.FACE),
        EYE_COLOR('i', 6, R.string.avs_eye_color, Kind.SWATCH),
        BROWS('b', 7, R.string.avs_brows, Kind.FACE),
        NOSE('n', 5, R.string.avs_nose, Kind.FACE),
        MOUTH('m', 12, R.string.avs_mouth, Kind.FACE),
        MARKS('s', 7, R.string.avs_marks, Kind.FACE),
        BEARD('f', 8, R.string.avs_beard, Kind.FACE),
        EARRINGS('r', 6, R.string.avs_earrings, Kind.FACE),
        GLASSES('g', 8, R.string.avs_glasses, Kind.FACE),
        HAT('x', 12, R.string.avs_hat, Kind.FACE),
        OUTFIT_STYLE('y', 8, R.string.avs_outfit_style, Kind.FACE),
        OUTFIT('o', 18, R.string.avs_outfit, Kind.SWATCH),
        BACKDROP('d', 24, R.string.avs_backdrop, Kind.BACKDROP),
        PATTERN('p', 12, R.string.avs_pattern, Kind.BACKDROP),
        MOTION('z', 7, R.string.avs_motion, Kind.BACKDROP),
        /** Three builds (neutral, feminine, masculine) in three sizes (average, slim, full). */
        BODY('u', 9, R.string.avs_body, Kind.FACE);

        public final char key;
        public final int count;
        @StringRes public final int label;
        public final Kind kind;

        Part(char key, int count, @StringRes int label, Kind kind) {
            this.key = key;
            this.count = count;
            this.label = label;
            this.kind = kind;
        }

        /** Shown as colour swatches rather than little avatars. */
        public boolean swatch() {
            return kind == Kind.SWATCH;
        }
    }

    private final int[] v = new int[Part.values().length];

    public AvatarSpec() {
        v[Part.HAIR.ordinal()] = 2;
        v[Part.HAIR_COLOR.ordinal()] = 1;
        v[Part.SKIN.ordinal()] = 2;
        v[Part.OUTFIT.ordinal()] = 0;
        v[Part.BACKDROP.ordinal()] = 3;
    }

    public int get(@NonNull Part p) {
        return v[p.ordinal()];
    }

    @NonNull
    public AvatarSpec with(@NonNull Part p, int value) {
        AvatarSpec c = copy();
        c.v[p.ordinal()] = clamp(p, value);
        return c;
    }

    @NonNull
    public AvatarSpec copy() {
        AvatarSpec c = new AvatarSpec();
        System.arraycopy(v, 0, c.v, 0, v.length);
        return c;
    }

    private static int clamp(Part p, int value) {
        return value < 0 || value >= p.count ? 0 : value;
    }

    /** 0 neutral, 1 feminine, 2 masculine: jaw, neck, shoulders and the size of the features. */
    public static int build(int body) {
        return body / 3;
    }

    /** 0 average, 1 slim, 2 full. */
    public static int size(int body) {
        return body % 3;
    }

    public static int body(int build, int size) {
        return build * 3 + size;
    }

    public static boolean isSpec(@Nullable String value) {
        return value != null && value.startsWith(PREFIX);
    }

    /** Parse leniently (unknown keys / bad numbers fall back to defaults). */
    @NonNull
    public static AvatarSpec parse(@Nullable String value) {
        AvatarSpec s = new AvatarSpec();
        if (!isSpec(value)) return s;
        for (String token : value.substring(PREFIX.length()).split("\\.")) {
            if (token.length() < 2) continue;
            char key = token.charAt(0);
            int n;
            try {
                n = Integer.parseInt(token.substring(1));
            } catch (NumberFormatException e) {
                continue;
            }
            for (Part p : Part.values()) {
                if (p.key == key) s.v[p.ordinal()] = clamp(p, n);
            }
        }
        return s;
    }

    @NonNull
    public String encode() {
        StringBuilder sb = new StringBuilder(PREFIX);
        Part[] parts = Part.values();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append('.');
            sb.append(parts[i].key).append(v[i]);
        }
        return sb.toString();
    }

    /** True when the backdrop moves (drawn live in big avatars). */
    public boolean moves() {
        return get(Part.MOTION) != 0;
    }

    /** The builds in the order to offer them: average, slim, full of feminine, masculine, neutral. */
    public static final int[] BUILDS = {3, 6, 0, 4, 7, 1, 5, 8, 2};

    /** Whether a haircut is one this build mostly wears (what to suggest first; anyone can pick any). */
    public static boolean suits(int hair, int build) {
        if (build == 0) return true;
        for (int h : build == 1 ? LONGER : SHORTER) if (h == hair) return true;
        return false;
    }

    // Haircuts a build mostly gets when the dice are rolled; anyone can pick any of them
    private static final int[] LONGER = {4, 5, 6, 7, 9, 10, 11, 13, 14, 15, 16, 18};
    private static final int[] SHORTER = {1, 2, 3, 4, 8, 9, 11, 12, 15, 17, 19};
    // The ones that leave no doubt, for people who asked for female or male faces
    private static final int[] FEMALE_CUTS = {5, 6, 7, 10, 13, 14, 15, 16, 18};
    private static final int[] MALE_CUTS = {1, 2, 3, 4, 8, 9, 12, 17, 19};

    /**
     * A pleasant random look: a build first, then parts that suit it, and the extras (beard, glasses,
     * hat, marks…) only some of the time.
     */
    @NonNull
    public static AvatarSpec random(@NonNull Random r) {
        return random(r, r.nextInt(5) == 0 ? 0 : 1 + r.nextInt(2), false);
    }

    /** A random look with this build; female and male ones only get haircuts that suit them. */
    @NonNull
    public static AvatarSpec random(@NonNull Random r, int build) {
        return random(r, build, true);
    }

    @NonNull
    private static AvatarSpec random(@NonNull Random r, int build, boolean strict) {
        AvatarSpec s = new AvatarSpec();
        for (Part p : Part.values()) s.v[p.ordinal()] = r.nextInt(p.count);
        s.v[Part.BODY.ordinal()] = body(build, r.nextInt(2) == 0 ? 0 : 1 + r.nextInt(2));
        if (build > 0 && (strict || r.nextInt(7) > 0)) {
            int[] cuts = strict ? (build == 1 ? FEMALE_CUTS : MALE_CUTS) : build == 1 ? LONGER : SHORTER;
            s.v[Part.HAIR.ordinal()] = cuts[r.nextInt(cuts.length)];
        }
        if (build != 2 || (strict ? r.nextInt(3) : r.nextInt(2)) == 0) s.v[Part.BEARD.ordinal()] = 0;
        int[] rare = {Part.GLASSES.ordinal(), Part.HAT.ordinal(), Part.MARKS.ordinal(),
                Part.EARRINGS.ordinal(), Part.PATTERN.ordinal(), Part.MOTION.ordinal()};
        for (int i : rare) if (r.nextInt(3) > 0) s.v[i] = 0;
        if (r.nextInt(3) > 0) s.v[Part.EYE_COLOR.ordinal()] = 0;
        if (r.nextInt(2) > 0) s.v[Part.NOSE.ordinal()] = 0;
        int hc = s.v[Part.HAIR_COLOR.ordinal()];
        boolean bright = (hc >= 7 && hc <= 9) || hc == 12 || hc == 13;        // red, blue, violet, pink, teal
        if (bright && r.nextBoolean()) s.v[Part.HAIR_COLOR.ordinal()] = r.nextInt(5);
        s.dropMismatched(build);
        return s;
    }

    /** The same avatar as a woman (1) or a man (2): colours, clothes and backdrop stay. */
    @NonNull
    public AvatarSpec as(int build) {
        AvatarSpec s = copy();
        s.v[Part.BODY.ordinal()] = body(build, size(get(Part.BODY)));
        if (!clear(get(Part.HAIR), build)) s.v[Part.HAIR.ordinal()] = build == 1 ? 13 : 2;
        s.dropMismatched(build);
        return s;
    }

    private static boolean clear(int hair, int build) {
        if (hair == 0 && build == 2) return true;                              // bald
        for (int h : build == 1 ? FEMALE_CUTS : MALE_CUTS) if (h == hair) return true;
        return false;
    }

    /** Takes off what the other one wears: beard and turban, or scarves, flowers, hoops, bindi and long lashes. */
    private void dropMismatched(int build) {
        int hat = get(Part.HAT), eyes = get(Part.EYES);
        if (build == 1) {
            v[Part.BEARD.ordinal()] = 0;
            if (hat == 8) v[Part.HAT.ordinal()] = 0;
        } else if (build == 2) {
            if (hat == 4 || hat == 7 || hat == 9) v[Part.HAT.ordinal()] = 0;
            if (get(Part.EARRINGS) == 2 || get(Part.EARRINGS) == 3) v[Part.EARRINGS.ordinal()] = 0;
            if (get(Part.MARKS) == 5) v[Part.MARKS.ordinal()] = 0;
            if (eyes == 5 || eyes == 8) v[Part.EYES.ordinal()] = 0;
        }
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof AvatarSpec && java.util.Arrays.equals(v, ((AvatarSpec) o).v);
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(v);
    }
}
