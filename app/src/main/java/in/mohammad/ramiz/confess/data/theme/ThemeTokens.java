package in.mohammad.ramiz.confess.data.theme;

import android.content.Context;
import android.content.res.ColorStateList;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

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
 * Super dark (Settings → Appearance, {@link SuperDark}) is a layer on top: the page, plates,
 * pressed rows and hairlines go to (near) pure black — over the built-in look or any live theme's
 * backgrounds; the theme's accent and the paper cards are left alone.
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
    private static final int[] DARK_RES = {R.color.ink, R.color.surface_raised, R.color.surface_high, R.color.hairline};
    private static final int[] DARK_TO = {0x000000, 0x0B0B0E, 0x151418, 0x1E1D23};

    private static volatile Map<Integer, Integer> map = Collections.emptyMap();
    private static volatile String stamp = "";
    @Nullable private static volatile Appearance current;
    private static volatile boolean superDark;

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

    private static void rebuild(@NonNull Context app) {
        Appearance a = current;
        String s = a == null ? "" : a.stamp();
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
        }
        if (superDark) {
            for (int i = 0; i < DARK_RES.length; i++) {
                m.put(ContextCompat.getColor(app, DARK_RES[i]) & 0xFFFFFF, DARK_TO[i]);
            }
        }
        map = m.isEmpty() ? Collections.emptyMap() : m;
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
