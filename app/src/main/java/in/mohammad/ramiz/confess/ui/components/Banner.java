package in.mohammad.ramiz.confess.ui.components;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A profile banner (the background of the Me page and profiles), drawn by {@link BannerView} —
 * never an image, so there is nothing to upload or moderate. Server value (users.banner):
 *
 *   ""                      automatic: the avatar's backdrop colour, a pattern picked from the alias
 *   "bn1:p3.c5"             the original form: pattern 0–9 × colour 0–11. Every app version draws it,
 *                           so {@link #spec()} still writes this whenever the choice fits in it
 *   "bn2:p12.c18.x4.t1.i2.m3"   6.3: one letter per setting (keep in sync with BANNER2_PARTS on the
 *                           server): p pattern · c colour · x second colour to blend (0 = none) ·
 *                           t tone · i pattern strength · m motion. Older apps show the automatic one.
 *
 * Colours are the avatar backdrop palette ({@link AvatarRenderer#backdropColours}): the first 12
 * are the old aura colours, so bn1 banners look exactly as before.
 */
public final class Banner {

    public static final int GLOW = 0, STARS = 1, WAVES = 2, RULED = 3, LETTERS = 4,
            MOON = 5, RAIN = 6, CONSTELLATION = 7, DUNES = 8, BOKEH = 9,
            // 6.3: illustrated scenes (BannerScenes)
            AURORA = 10, CITY = 11, LANTERNS = 12, BLOSSOM = 13, BEACH = 14,
            RETRO = 15, MOUNTAINS = 16, CLOUDS = 17, FOREST = 18, MILKY_WAY = 19,
            CONFESS = 20,                                        // Confess's own: the open envelope and its seal
            // made for stories, and for the page too
            RAINY_WINDOW = 21, CANDLELIGHT = 22, FOLDED_LETTER = 23, SILK = 24, PLAIN = 25;
    public static final int PATTERNS = 26;
    public static final int COLOURS = 24;

    /** Tone of the wash behind the pattern. */
    public static final int TONE_DEEP = 0, TONE_BRIGHT = 1, TONE_MIDNIGHT = 2, TONES = 3;
    /** How strongly the pattern shows. */
    public static final int SUBTLE = 0, NORMAL = 1, BOLD = 2, STRENGTHS = 3;
    /** How fast it moves (on profiles and the Me page). */
    public static final int STILL = 0, SLOW = 1, MOVING = 2, LIVELY = 3, MOTIONS = 4;

    private static final Pattern V1 = Pattern.compile("^bn1:p([0-9])\\.c([0-9]|1[01])$");
    private static final Pattern V2 = Pattern.compile("^bn2:[a-z]\\d{1,2}(\\.[a-z]\\d{1,2}){0,9}$");

    public final int pattern;
    /** 0–23, see {@link AvatarRenderer#backdropColours}. */
    public final int colour;
    /** Second colour blended into the wash, or -1 for none. */
    public final int blend;
    public final int tone, strength, motion;
    /** Not chosen: follows the avatar. */
    public final boolean automatic;

    private Banner(int pattern, int colour, int blend, int tone, int strength, int motion, boolean automatic) {
        this.pattern = Math.floorMod(pattern, PATTERNS);
        this.colour = Math.floorMod(colour, COLOURS);
        this.blend = blend < 0 || blend >= COLOURS ? -1 : blend;
        this.tone = clamp(tone, TONES, TONE_DEEP);
        this.strength = clamp(strength, STRENGTHS, NORMAL);
        this.motion = clamp(motion, MOTIONS, MOVING);
        this.automatic = automatic;
    }

    private static int clamp(int v, int count, int fallback) {
        return v < 0 || v >= count ? fallback : v;
    }

    /** The colours Confess's own scene comes in: amber into plum. */
    public static final int CONFESS_SKY = 3, CONFESS_HORIZON = 11;

    /** A chosen banner with the default tone, strength and motion. */
    @NonNull
    public static Banner of(int pattern, int colour) {
        return new Banner(pattern, colour, -1, TONE_DEEP, NORMAL, MOVING, false);
    }

    /** A story's background; null when this app doesn't know it (then its two colours are drawn). */
    @Nullable
    public static Banner parse(@Nullable String spec) {
        if (spec == null) return null;
        Matcher m = V1.matcher(spec);
        if (m.matches()) return of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
        return V2.matcher(spec).matches() ? parse2(spec) : null;
    }

    /** What to draw for a profile: its chosen banner, or the automatic one. */
    @NonNull
    public static Banner resolve(@Nullable String spec, @Nullable String avatar, @Nullable String alias) {
        if (spec != null) {
            String v = spec.trim();
            Matcher m = V1.matcher(v);
            if (m.matches()) return of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            if (V2.matcher(v).matches()) {
                Banner b = parse2(v);
                if (b != null) return b;
            }
        }
        return automatic(avatar, alias);
    }

    @Nullable
    private static Banner parse2(@NonNull String v) {
        int p = -1, c = -1, x = 0, t = TONE_DEEP, i = NORMAL, mo = MOVING;
        for (String token : v.substring(4).split("\\.")) {
            int n;
            try {
                n = Integer.parseInt(token.substring(1));
            } catch (NumberFormatException e) {
                continue;
            }
            switch (token.charAt(0)) {
                case 'p': p = n; break;
                case 'c': c = n; break;
                case 'x': x = n; break;
                case 't': t = n; break;
                case 'i': i = n; break;
                case 'm': mo = n; break;
                default: break;                                  // a newer setting this app doesn't know
            }
        }
        if (p < 0 || p >= PATTERNS || c < 0 || c >= COLOURS) return null;
        return new Banner(p, c, x - 1, t, i, mo, false);
    }

    /** The avatar's own backdrop colour (or its aura's), and a pattern from the alias. */
    @NonNull
    public static Banner automatic(@Nullable String avatar, @Nullable String alias) {
        int h = alias == null ? 0 : alias.toLowerCase(Locale.ROOT).hashCode();
        int colour = Conmoji.isSpec(avatar) ? Conmoji.parse(avatar).backdrop
                : AvatarSpec.isSpec(avatar) ? AvatarSpec.parse(avatar).get(AvatarSpec.Part.BACKDROP)
                : Aura.resolve(avatar).ordinal();
        return new Banner(Math.floorMod(h, 10), colour, -1, TONE_DEEP, NORMAL, MOVING, true);
    }

    @NonNull public Banner withPattern(int p) { return new Banner(p, colour, blend, tone, strength, motion, false); }
    @NonNull public Banner withColour(int c) { return new Banner(pattern, c, blend, tone, strength, motion, false); }
    @NonNull public Banner withBlend(int x) { return new Banner(pattern, colour, x, tone, strength, motion, false); }
    @NonNull public Banner withTone(int t) { return new Banner(pattern, colour, blend, t, strength, motion, false); }
    @NonNull public Banner withStrength(int i) { return new Banner(pattern, colour, blend, tone, i, motion, false); }
    @NonNull public Banner withMotion(int m) { return new Banner(pattern, colour, blend, tone, strength, m, false); }

    /** The same look, as if it followed the avatar or the page / as if it was chosen. */
    @NonNull public Banner following() { return new Banner(pattern, colour, blend, tone, strength, motion, true); }
    @NonNull public Banner chosen() { return new Banner(pattern, colour, blend, tone, strength, motion, false); }

    /** Nothing in it moves. */
    public boolean still() {
        return motion == STILL || pattern == RULED || pattern >= FOLDED_LETTER;
    }

    /** Light enough for dark words. */
    public boolean light() {
        return pattern == FOLDED_LETTER;
    }

    /** Two colours that stand in for it in an app that can't draw it. */
    @NonNull
    public java.util.List<String> wash() {
        if (light()) return new java.util.ArrayList<>(java.util.Arrays.asList("#EDE6DA", "#C9BBA6"));
        int a = AvatarRenderer.backdropColours(colour)[1], b = blend >= 0 ? AvatarRenderer.backdropColours(blend)[1]
                : AvatarRenderer.backdropColours(colour)[2];
        return new java.util.ArrayList<>(java.util.Arrays.asList(String.format(Locale.ROOT, "#%06X", a & 0xFFFFFF),
                String.format(Locale.ROOT, "#%06X", b & 0xFFFFFF)));
    }

    /** Fits the original bn1 form (so phones that haven't updated draw it too). */
    public boolean classic() {
        return pattern < 10 && colour < 12 && blend < 0 && tone == TONE_DEEP && strength == NORMAL && motion == MOVING;
    }

    /** The value saved on the server ("" for automatic). */
    @NonNull
    public String spec() {
        if (automatic) return "";
        if (classic()) return String.format(Locale.ROOT, "bn1:p%d.c%d", pattern, colour);
        return String.format(Locale.ROOT, "bn2:p%d.c%d.x%d.t%d.i%d.m%d",
                pattern, colour, blend + 1, tone, strength, motion);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Banner)) return false;
        Banner b = (Banner) o;
        return pattern == b.pattern && colour == b.colour && blend == b.blend && tone == b.tone
                && strength == b.strength && motion == b.motion && automatic == b.automatic;
    }

    @Override
    public int hashCode() {
        int h = pattern;
        h = h * 31 + colour;
        h = h * 31 + blend;
        h = h * 31 + tone;
        h = h * 31 + strength;
        h = h * 31 + motion;
        return h * 2 + (automatic ? 1 : 0);
    }
}
