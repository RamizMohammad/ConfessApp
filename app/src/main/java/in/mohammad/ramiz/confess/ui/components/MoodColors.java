package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * The colours that go with a confession's mood: its tag on the card, and the light at the top of the
 * page when the confession is open. The card itself stays one plain paper colour ({@link PaperTone}).
 */
public final class MoodColors {

    private MoodColors() { }

    /** The colour of a mood ("listen" · "advice" · "vent" · "heartbreak" · "happy"); 0 = none. */
    @ColorInt
    public static int mood(@NonNull Context ctx, @Nullable String key) {
        return pick(ctx, key, R.color.mood_listen, R.color.mood_advice, R.color.mood_vent,
                R.color.mood_heartbreak, R.color.mood_happy);
    }

    /** The mood's name on the confession paper, light or dark; 0 = none. */
    @ColorInt
    public static int moodInk(@NonNull Context ctx, @Nullable String key) {
        return dark(PaperTone.paper(ctx))
                ? pick(ctx, key, R.color.mood_listen_text, R.color.mood_advice_text, R.color.mood_vent_text,
                        R.color.mood_heartbreak_text, R.color.mood_happy_text)
                : pick(ctx, key, R.color.mood_listen_ink, R.color.mood_advice_ink, R.color.mood_vent_ink,
                        R.color.mood_heartbreak_ink, R.color.mood_happy_ink);
    }

    /** A mood as an icon on the dark of the app (a menu); 0 = none. */
    @ColorInt
    public static int moodText(@NonNull Context ctx, @Nullable String key) {
        return pick(ctx, key, R.color.mood_listen_text, R.color.mood_advice_text, R.color.mood_vent_text,
                R.color.mood_heartbreak_text, R.color.mood_happy_text);
    }

    /** The accent as text or icon on the confession paper: amber on dark paper, its deep shade on light. */
    @ColorInt
    public static int accent(@NonNull Context ctx) {
        return ContextCompat.getColor(ctx, dark(PaperTone.paper(ctx)) ? R.color.amber : R.color.amber_ink);
    }

    @ColorInt
    private static int pick(@NonNull Context ctx, @Nullable String key, @ColorRes int listen, @ColorRes int advice,
                            @ColorRes int vent, @ColorRes int heartbreak, @ColorRes int happy) {
        if (key == null) return 0;
        switch (key) {
            case "listen": return ContextCompat.getColor(ctx, listen);
            case "advice": return ContextCompat.getColor(ctx, advice);
            case "vent": return ContextCompat.getColor(ctx, vent);
            case "heartbreak": return ContextCompat.getColor(ctx, heartbreak);
            case "happy": return ContextCompat.getColor(ctx, happy);
            default: return 0;
        }
    }

    /** Behind one confession's page: the page colour, lit from above by its mood (0 = the quiet light). */
    @NonNull
    public static Drawable page(@NonNull Context ctx, @ColorInt int mood) {
        int light = mood != 0 ? mood : ContextCompat.getColor(ctx, R.color.light_blue);
        float strength = mood != 0 ? (ThemeTokens.superDark() ? 0.26f : 0.46f) : 0.22f;
        GradientDrawable lamp = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{alpha(light, strength), alpha(light, 0f)});
        lamp.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        lamp.setGradientCenter(0.88f, 0f);
        lamp.setGradientRadius(ctx.getResources().getDisplayMetrics().widthPixels * 0.8f);
        return new LayerDrawable(new Drawable[]{new ColorDrawable(ContextCompat.getColor(ctx, R.color.ink)), lamp});
    }

    private static boolean dark(@ColorInt int c) {
        return ColorUtils.calculateLuminance(c | 0xFF000000) < 0.18;
    }

    @ColorInt
    private static int alpha(@ColorInt int c, float a) {
        return ColorUtils.setAlphaComponent(c, Math.round(255 * a));
    }
}
