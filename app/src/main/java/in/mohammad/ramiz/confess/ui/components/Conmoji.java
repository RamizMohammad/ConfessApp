package in.mohammad.ramiz.confess.ui.components;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ui.components.AvatarSpec.Part;

/**
 * Early Conmoji codes ("cm1:s2.h0.e1.d5.p0.z3"). A Conmoji is now a designed avatar like any other
 * ("av1:…", matched from a selfie by ui.conmoji), so nothing makes these any more; this only reads
 * the ones already saved and gives the closest avatar.
 *
 *   s skin 0–5 · h hair colour 0–5 · e expression (0 neutral, 1 smile) · d backdrop · p pattern · z motion
 */
public final class Conmoji {

    public static final String PREFIX = "cm1:";

    /** Their skin and hair colours → the closest choices in AvatarRenderer.SKIN / HAIR. */
    private static final int[] SKIN = {1, 2, 9, 4, 6, 7};
    private static final int[] HAIR = {0, 1, 2, 2, 4, 6};

    private int skin = 2, hair, expression, pattern, motion;
    /** Which backdrop (the same list as av1), for banners that borrow its colour. */
    public int backdrop = 3;

    private Conmoji() { }

    public static boolean isSpec(@Nullable String value) {
        return value != null && value.startsWith(PREFIX);
    }

    @NonNull
    public static Conmoji parse(@Nullable String value) {
        Conmoji c = new Conmoji();
        if (!isSpec(value)) return c;
        for (String token : value.substring(PREFIX.length()).split("\\.")) {
            if (token.length() < 2) continue;
            int n;
            try {
                n = Integer.parseInt(token.substring(1));
            } catch (NumberFormatException e) {
                continue;
            }
            switch (token.charAt(0)) {
                case 's': c.skin = n; break;
                case 'h': c.hair = n; break;
                case 'e': c.expression = n; break;
                case 'd': c.backdrop = pick(n, Part.BACKDROP.count); break;
                case 'p': c.pattern = n; break;
                case 'z': c.motion = n; break;
                default: break;
            }
        }
        return c;
    }

    /** The designed avatar that looks most like it. */
    @NonNull
    public AvatarSpec toAvatar() {
        return new AvatarSpec()
                .with(Part.SKIN, SKIN[pick(skin, SKIN.length)])
                .with(Part.HAIR, 3)
                .with(Part.HAIR_COLOR, HAIR[pick(hair, HAIR.length)])
                .with(Part.EYE_COLOR, 1)
                .with(Part.MOUTH, expression == 1 ? 1 : 0)
                .with(Part.OUTFIT_STYLE, 1)
                .with(Part.OUTFIT, 4)
                .with(Part.BACKDROP, backdrop)
                .with(Part.PATTERN, pattern)
                .with(Part.MOTION, motion);
    }

    private static int pick(int n, int count) {
        return n < 0 || n >= count ? 0 : n;
    }
}
