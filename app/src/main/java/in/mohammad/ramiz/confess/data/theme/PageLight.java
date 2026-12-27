package in.mohammad.ramiz.confess.data.theme;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.Banner;

/**
 * "Use in the whole app" (the banner editor): the light at the top of every page takes the two colours
 * of my banner, its sky and its horizon, instead of the built-in amber, plum, blue and green.
 *
 * Only the light changes: confession cards, plates, texts and the amber of buttons stay as they are.
 * Kept on this phone, for this account; nobody else sees it. The colours are a layer in
 * {@link ThemeTokens}, so every page follows without knowing about it, and Super dark dims them.
 */
public final class PageLight {

    private static final String PREFS = "appearance_local";
    private static final String KEY_ON = "page_light", KEY_SKY = "page_light_sky", KEY_LOW = "page_light_low",
            KEY_WHO = "page_light_who";

    private PageLight() { }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** From ConfessApp.onCreate, before the first screen. */
    public static void init(@NonNull Context app) {
        SharedPreferences p = prefs(app);
        if (p.getBoolean(KEY_ON, false)) ThemeTokens.setPageLight(app.getApplicationContext(), p.getInt(KEY_SKY, 0), p.getInt(KEY_LOW, 0));
    }

    public static boolean on(@NonNull Context c) {
        return prefs(c).getBoolean(KEY_ON, false);
    }

    /** The switch in the banner editor, or a new banner while it's on. */
    public static void set(@NonNull Context c, boolean on, @NonNull Banner b, @Nullable String userId) {
        if (!on) {
            clear(c);
            return;
        }
        int[] l = of(b);
        prefs(c).edit().putBoolean(KEY_ON, true).putInt(KEY_SKY, l[0]).putInt(KEY_LOW, l[1])
                .putString(KEY_WHO, userId == null ? "" : userId).apply();
        ThemeTokens.setPageLight(c.getApplicationContext(), l[0], l[1]);
    }

    /** My profile came from the server: a banner changed on another phone changes the light here too. */
    public static void follow(@NonNull Context c, @Nullable Me me) {
        if (me == null || me.id == null || !on(c)) return;
        String who = prefs(c).getString(KEY_WHO, "");
        if (!me.id.equals(who)) {                                // another account: it chooses for itself
            clear(c);
            return;
        }
        Banner b = Banner.resolve(me.banner, me.avatar, me.alias);
        int[] l = of(b);
        if (l[0] != prefs(c).getInt(KEY_SKY, 0) || l[1] != prefs(c).getInt(KEY_LOW, 0)) set(c, true, b, me.id);
    }

    /** Off: also when signing out. */
    public static void clear(@NonNull Context c) {
        if (!on(c)) return;
        prefs(c).edit().remove(KEY_ON).remove(KEY_SKY).remove(KEY_LOW).remove(KEY_WHO).apply();
        ThemeTokens.setPageLight(c.getApplicationContext(), 0, 0);
    }

    /** A banner's two lights: the sky, and the horizon it melts into. */
    @NonNull
    public static int[] of(@NonNull Banner b) {
        int[] sky = AvatarRenderer.backdropColours(b.colour);     // glow, mid, base
        int low = b.blend >= 0 && b.blend != b.colour ? ColorUtils.blendARGB(AvatarRenderer.backdropColours(b.blend)[1],
                AvatarRenderer.backdropColours(b.blend)[0], 0.25f) : ColorUtils.blendARGB(sky[1], sky[0], 0.6f);
        return new int[]{light(ColorUtils.blendARGB(sky[1], sky[0], 0.2f), b.tone), light(low, b.tone)};
    }

    /**
     * The same hue as a lamp: some banner colours are nearly black and some nearly white, and at the low
     * strength of a page's light the first wouldn't show and the second would look like fog.
     */
    private static int light(int c, int tone) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(c | 0xFF000000, hsl);
        hsl[1] = Math.min(0.78f, hsl[1]);
        hsl[2] = tone == Banner.TONE_BRIGHT ? 0.64f : tone == Banner.TONE_MIDNIGHT ? 0.46f : 0.57f;
        double enough = tone == Banner.TONE_MIDNIGHT ? 0.11 : 0.19;
        while (ColorUtils.calculateLuminance(ColorUtils.HSLToColor(hsl)) < enough && hsl[2] < 0.8f) hsl[2] += 0.02f;
        return ColorUtils.HSLToColor(hsl);
    }

    /** What Super dark makes of a light. */
    static int dim(int c) {
        return ColorUtils.blendARGB(c | 0xFF000000, Color.BLACK, 0.45f);
    }
}
