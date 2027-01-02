package in.mohammad.ramiz.confess.ui.profile;

import androidx.annotation.NonNull;

import java.util.Random;

import in.mohammad.ramiz.confess.ui.components.Banner;

/** What the banner editor knows about the scenes: their order, their groups, and the colours that suit them. */
public final class BannerLooks {

    private BannerLooks() { }

    static final int ALL = 0, SKY = 1, WATER = 2, LAND = 3, SOFT = 4, GROUPS = 5,
            MOVING = 5, STILL = 6;                               // for stories, which play for a few seconds

    /** Confess's own first, then the other illustrated scenes, the soft patterns last. */
    private static final int[] ORDER = {
            Banner.CONFESS, Banner.RAINY_WINDOW, Banner.CANDLELIGHT, Banner.BLOSSOM, Banner.SILK, Banner.BEACH, Banner.AURORA,
            Banner.MOUNTAINS, Banner.LANTERNS, Banner.CLOUDS, Banner.FOREST,
            Banner.MILKY_WAY, Banner.CITY, Banner.RETRO, Banner.MOON, Banner.DUNES, Banner.WAVES, Banner.STARS,
            Banner.CONSTELLATION, Banner.RAIN, Banner.FOLDED_LETTER, Banner.PLAIN, Banner.GLOW, Banner.BOKEH, Banner.RULED, Banner.LETTERS};

    @NonNull
    static int[] group(int g) {
        switch (g) {
            case SKY: return new int[]{Banner.AURORA, Banner.MILKY_WAY, Banner.LANTERNS, Banner.MOON, Banner.STARS, Banner.CONSTELLATION};
            case WATER: return new int[]{Banner.BEACH, Banner.MOUNTAINS, Banner.WAVES, Banner.RAINY_WINDOW, Banner.RAIN};
            case LAND: return new int[]{Banner.CONFESS, Banner.BLOSSOM, Banner.FOREST, Banner.CLOUDS, Banner.DUNES, Banner.CITY, Banner.RETRO};
            case MOVING: return new int[]{Banner.RAINY_WINDOW, Banner.CANDLELIGHT, Banner.BLOSSOM, Banner.AURORA, Banner.LANTERNS, Banner.BEACH,
                    Banner.MOUNTAINS, Banner.CLOUDS, Banner.FOREST, Banner.MILKY_WAY, Banner.CITY, Banner.RETRO, Banner.CONFESS, Banner.MOON,
                    Banner.DUNES, Banner.WAVES, Banner.STARS, Banner.CONSTELLATION, Banner.RAIN, Banner.GLOW, Banner.BOKEH, Banner.LETTERS};
            case STILL: return new int[]{Banner.FOLDED_LETTER, Banner.SILK, Banner.PLAIN, Banner.RULED};
            case SOFT: return new int[]{Banner.CANDLELIGHT, Banner.SILK, Banner.FOLDED_LETTER, Banner.PLAIN, Banner.GLOW, Banner.BOKEH, Banner.RULED, Banner.LETTERS};
            default: return ORDER;
        }
    }

    static int indexOf(@NonNull int[] list, int value) {
        for (int i = 0; i < list.length; i++) if (list[i] == value) return i;
        return -1;
    }

    /** Four colours (0–23, see Banner) that suit each pattern, by pattern number. */
    private static final int[][] SUITS = {
            {0, 6, 11, 2}, {4, 23, 2, 0}, {19, 9, 2, 15}, {3, 8, 5, 13}, {16, 11, 6, 13},       // glow … envelopes
            {4, 9, 0, 2}, {4, 23, 2, 9}, {23, 4, 0, 9}, {5, 12, 8, 18}, {6, 11, 21, 0},         // moonrise … bokeh
            {9, 0, 23, 2}, {4, 0, 21, 2}, {0, 2, 11, 23}, {6, 11, 0, 13}, {6, 12, 11, 0},       // northern lights … beach
            {0, 6, 21, 23}, {2, 9, 4, 1}, {2, 6, 13, 15}, {1, 9, 23, 5}, {0, 23, 6, 2},         // retro … milky way
            {3, 11, 0, 12},                                                                      // Confess
            {4, 2, 11, 9}, {3, 11, 5, 21}, {3, 13, 14, 22}, {21, 6, 9, 3}, {3, 12, 6, 1}};       // rainy window … plain

    @NonNull
    static int[] suits(int pattern) {
        return SUITS[Math.floorMod(pattern, SUITS.length)];
    }

    /** What a new story starts on: a different calm one each time. */
    @NonNull
    public static Banner story(@NonNull Random r) {
        int[] calm = {Banner.RAINY_WINDOW, Banner.CANDLELIGHT, Banner.SILK, Banner.PLAIN, Banner.MILKY_WAY, Banner.LANTERNS, Banner.DUNES};
        int p = calm[r.nextInt(calm.length)];
        int[] s = suits(p);
        return Banner.of(p, s[r.nextInt(s.length)]);
    }

    /** Another scene in colours that go together; mood, details and movement stay as they were. */
    @NonNull
    static Banner surprise(@NonNull Banner now, @NonNull Random r) {
        int p;
        do p = ORDER[r.nextInt(20)]; while (p == now.pattern);   // the plain patterns are never a surprise
        int[] s = suits(p);
        int colour = s[r.nextInt(s.length)], horizon = r.nextInt(5) < 2 ? s[r.nextInt(s.length)] : -1;
        return now.withPattern(p).withColour(colour).withBlend(horizon == colour ? -1 : horizon);
    }
}
