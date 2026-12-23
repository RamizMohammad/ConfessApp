package in.mohammad.ramiz.confess.ui.components;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.Random;

import in.mohammad.ramiz.confess.R;

/**
 * A designed avatar, stored in the user's {@code avatar} field:
 * {@code "av1:k2.a0.h3.c1.e0.i0.b1.n0.m2.s0.f0.r0.g0.x0.y0.o3.d5.p0.z0"} — one letter per part,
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
        FACE('a', 5, R.string.avs_face, Kind.FACE),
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
        MOTION('z', 7, R.string.avs_motion, Kind.BACKDROP);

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

    /** A pleasant random look: the extras (beard, glasses, hat, marks…) only some of the time. */
    @NonNull
    public static AvatarSpec random(@NonNull Random r) {
        AvatarSpec s = new AvatarSpec();
        for (Part p : Part.values()) s.v[p.ordinal()] = r.nextInt(p.count);
        int[] rare = {Part.BEARD.ordinal(), Part.GLASSES.ordinal(), Part.HAT.ordinal(), Part.MARKS.ordinal(),
                Part.EARRINGS.ordinal(), Part.PATTERN.ordinal(), Part.MOTION.ordinal()};
        for (int i : rare) if (r.nextInt(3) > 0) s.v[i] = 0;
        if (r.nextInt(3) > 0) s.v[Part.EYE_COLOR.ordinal()] = 0;
        if (r.nextInt(2) > 0) s.v[Part.NOSE.ordinal()] = 0;
        int hc = s.v[Part.HAIR_COLOR.ordinal()];
        boolean bright = (hc >= 7 && hc <= 9) || hc == 12 || hc == 13;        // red, blue, violet, pink, teal
        if (bright && r.nextBoolean()) s.v[Part.HAIR_COLOR.ordinal()] = r.nextInt(5);
        return s;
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
