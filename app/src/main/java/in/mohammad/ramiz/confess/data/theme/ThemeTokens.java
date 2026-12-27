package in.mohammad.ramiz.confess.data.theme;

import android.content.Context;
import android.content.res.ColorStateList;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import in.mohammad.ramiz.confess.R;

/**
 * The live theme's colours, as one lookup: built-in colour (RGB) → theme colour (RGB).
 *
 * Every colour the app draws goes through {@link #remap}: ones the theme doesn't touch come back
 * unchanged, and derived colours keep their alpha (amber_tint = 8 % amber stays 8 % of the
 * theme's accent). Empty when no theme is live, so it costs nothing then.
 *
 * Fed by {@link AppearanceRepo}; read by ui/theme (ThemedResources for colours set in code,
 * ThemeInflaterFactory for colours set in XML).
 *
 * The ends of our gradients (amber_light, paper_deep, sheet_top …) aren't in a theme pack: they are
 * worked out from the theme's own accent, paper and surfaces ({@link #derive}), so an older pack
 * recolours them too.
 *
 * Super dark (Settings → Appearance, {@link SuperDark}) is a layer on top: the page, plates,
 * pressed rows and hairlines go to (near) pure black — over the built-in look or any live theme's
 * backgrounds, and the light at the top of a page is dimmed; the theme's accent is left alone.
 *
 * "Use in the whole app" in the banner editor ({@link PageLight}) is another: the light at the top of
 * every page takes my banner's colours.
 */
public final class ThemeTokens {

    /** Theme token (server name) → the colours.xml entry it replaces. onAmber has no own entry. */
    private static final String[][] TOKENS = {
            {"ink", "ink"}, {"surfaceRaised", "surface_raised"}, {"surfaceHigh", "surface_high"},
            {"hairline", "hairline"}, {"paper", "paper"}, {"paperInk", "paper_ink"},
            {"textPrimary", "text_primary"}, {"textSecondary", "text_secondary"}, {"textMuted", "text_muted"},
            {"amber", "amber"}, {"amberPressed", "amber_pressed"},
    };
    private static final int[] RES = {
            R.color.ink, R.color.surface_raised, R.color.surface_high, R.color.hairline, R.color.paper,
            R.color.paper_ink, R.color.text_primary, R.color.text_secondary, R.color.text_muted,
            R.color.amber, R.color.amber_pressed,
    };

    /** Super dark: built-in background tokens → near pure black (true black page for OLED). */
    private static final int[] DARK_RES = {R.color.ink, R.color.surface_raised, R.color.surface_high, R.color.hairline,
            R.color.high_light, R.color.high_deep, R.color.sheet_top, R.color.line,
            R.color.light_ember, R.color.light_rust, R.color.light_plum, R.color.light_blue, R.color.light_green,
            R.color.light_ember_low};
    private static final int[] DARK_TO = {0x000000, 0x0B0B0E, 0x151418, 0x1E1D23,
            0x1C1B22, 0x111015, 0x141318, 0x2C2B34,
            0x7C4B27, 0x613520, 0x3A294A, 0x223455, 0x2B4C3B,
            0x7C4B27};

    /** The lights a page can have, and which colour of my banner each takes ({@link PageLight}). */
    private static final int[] LIGHT_SKY = {R.color.light_ember, R.color.light_blue},
            LIGHT_LOW = {R.color.light_ember_low, R.color.light_plum, R.color.light_green, R.color.light_rust};

    private static volatile Map<Integer, Integer> map = Collections.emptyMap();
    private static volatile String stamp = "";
    @Nullable private static volatile Appearance current;
    private static volatile boolean superDark;
    /** My banner's colours for the light of every page, 0 = the built-in ones. */
    private static volatile int lightSky, lightLow;

    private ThemeTokens() { }

    /** Called by AppearanceRepo whenever the effective theme changes (null = built-in look). */
    static synchronized void set(@NonNull Context app, @Nullable Appearance a) {
        current = a;
        rebuild(app);
    }

    /** Super dark on / off (from {@link SuperDark}; screens pick it up as they're drawn or come back). */
    static synchronized void setSuperDark(@NonNull Context app, boolean on) {
        superDark = on;
        rebuild(app);
    }

    public static boolean superDark() {
        return superDark;
    }

    /** My banner's colours behind every page (from {@link PageLight}); 0, 0 = off. */
    static synchronized void setPageLight(@NonNull Context app, int sky, int low) {
        lightSky = sky;
        lightLow = low;
        rebuild(app);
    }

    /** Changes when the pages take another light: a screen drawn with an older one redraws. */
    public static long pageLight() {
        return ((long) lightSky << 32) | (lightLow & 0xFFFFFFFFL);
    }

    private static void rebuild(@NonNull Context app) {
        Appearance a = current;
        String s = a == null ? "" : a.stamp();
        if (lightSky != 0) s += "#light" + Integer.toHexString(lightSky) + Integer.toHexString(lightLow);
        stamp = superDark ? s + "#superdark" : s;
        Map<Integer, Integer> m = new HashMap<>();
        if (a != null) {
            Map<String, Integer> pal = a.palette();
            for (int i = 0; i < TOKENS.length; i++) {
                Integer to = pal.get(TOKENS[i][0]);
                if (to == null) continue;
                int from = ContextCompat.getColor(app, RES[i]) & 0xFFFFFF;
                m.put(from, to & 0xFFFFFF);
            }
            derive(app, pal, m);
        }
        if (superDark) {
            for (int i = 0; i < DARK_RES.length; i++) {
                m.put(ContextCompat.getColor(app, DARK_RES[i]) & 0xFFFFFF, DARK_TO[i]);
            }
        }
        if (lightSky != 0) {                                     // last: my own choice, over a theme's light too
            for (int r : LIGHT_SKY) put(app, m, r, superDark ? PageLight.dim(lightSky) : lightSky);
            for (int r : LIGHT_LOW) put(app, m, r, superDark ? PageLight.dim(lightLow) : lightLow);
        }
        map = m.isEmpty() ? Collections.emptyMap() : m;
    }

    /** The gradient ends (and the few colours that go with them) for the tokens this theme changes. */
    private static void derive(@NonNull Context app, @NonNull Map<String, Integer> pal, @NonNull Map<Integer, Integer> m) {
        Integer amber = pal.get("amber"), paper = pal.get("paper");
        Integer raised = pal.get("surfaceRaised"), high = pal.get("surfaceHigh"), hairline = pal.get("hairline");
        if (amber != null) {
            put(app, m, R.color.amber_light, lift(amber, 0.12f));
            put(app, m, R.color.amber_deep, lift(amber, -0.06f));
            put(app, m, R.color.ember, lift(amber, -0.17f));
            put(app, m, R.color.light_ember, amber);
            put(app, m, R.color.light_ember_low, amber);
        }
        if (paper != null) {
            put(app, m, R.color.paper_light, lift(paper, 0.04f));
            put(app, m, R.color.paper_deep, lift(paper, -0.05f));
        }
        if (amber != null || paper != null) {
            // The accent as text on paper: the accent itself, darkened until it reads.
            int on = opaque(paper != null ? paper : ContextCompat.getColor(app, R.color.paper));
            int text = opaque(amber != null ? amber : ContextCompat.getColor(app, R.color.amber_ink));
            for (int i = 0; i < 20 && ColorUtils.calculateContrast(text, on) < 4.5; i++) text = lift(text, -0.04f);
            put(app, m, R.color.amber_ink, text);
        }
        if (high != null) {
            put(app, m, R.color.high_light, lift(high, 0.045f));
            put(app, m, R.color.high_deep, lift(high, -0.01f));
        }
        if (raised != null) put(app, m, R.color.sheet_top, lift(raised, 0.045f));
        if (hairline != null) put(app, m, R.color.line, lift(hairline, 0.06f));
    }

    private static void put(@NonNull Context app, @NonNull Map<Integer, Integer> m, int res, int to) {
        m.put(ContextCompat.getColor(app, res) & 0xFFFFFF, to & 0xFFFFFF);
    }

    private static int opaque(int c) {
        return c | 0xFF000000;
    }

    /** The same hue, lighter or darker by {@code by} (0 … 1 of the whole range). */
    private static int lift(int color, float by) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(opaque(color), hsl);
        hsl[2] = Math.max(0f, Math.min(1f, hsl[2] + by));
        return ColorUtils.HSLToColor(hsl);
    }

    /** The theme that's live on this phone now (null = the built-in look). */
    @Nullable
    public static Appearance current() {
        return current;
    }

    /** "" = built-in. Screens compare it to know whether they were drawn with an older theme. */
    @NonNull
    public static String stamp() {
        return stamp;
    }

    public static boolean recolouring() {
        return !map.isEmpty();
    }

    @ColorInt
    public static int remap(@ColorInt int color) {
        Map<Integer, Integer> m = map;
        if (m.isEmpty()) return color;
        Integer to = m.get(color & 0xFFFFFF);
        return to == null ? color : (color & 0xFF000000) | to;
    }

    private static final int[][] STATES = {
            {-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {android.R.attr.state_selected},
            {android.R.attr.state_activated}, {android.R.attr.state_pressed}, {android.R.attr.state_focused}, {},
    };

    /** A recoloured copy (same object back when nothing in it changes). */
    @Nullable
    public static ColorStateList remap(@Nullable ColorStateList csl) {
        if (csl == null || map.isEmpty()) return csl;
        int def = csl.getDefaultColor();
        if (!csl.isStateful()) {
            int to = remap(def);
            return to == def ? csl : ColorStateList.valueOf(to);
        }
        int[] colors = new int[STATES.length];
        boolean changed = false;
        for (int i = 0; i < STATES.length; i++) {
            int c = csl.getColorForState(STATES[i], def);
            colors[i] = remap(c);
            changed |= colors[i] != c;
        }
        return changed ? new ColorStateList(STATES, colors) : csl;
    }
}
