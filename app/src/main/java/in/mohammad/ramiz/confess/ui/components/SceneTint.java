package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * The panel under a scene (the banner editor, the avatar studio) takes on the scene's darkest colour.
 */
public final class SceneTint {

    private SceneTint() { }

    /** Top and bottom of the panel for one of the 24 backdrop colours; {@code midnight} = the darker mood. */
    @NonNull
    public static int[] of(@NonNull Context ctx, int colour, boolean midnight) {
        int plate = ThemeTokens.remap(ContextCompat.getColor(ctx, R.color.surface_raised));
        int base = AvatarRenderer.backdropColours(colour)[2];
        if (ColorUtils.calculateLuminance(base) > 0.12) base = ColorUtils.blendARGB(base, Color.BLACK, 0.62f);   // Snow: text stays readable
        if (midnight) base = ColorUtils.blendARGB(base, Color.BLACK, 0.55f);
        return new int[]{ColorUtils.blendARGB(ColorUtils.blendARGB(plate, base, 0.62f), Color.WHITE, 0.035f),
                ColorUtils.blendARGB(plate, base, 0.3f)};
    }

    /** The panel itself: round at the top, {@code top} into {@code bottom}. */
    @NonNull
    public static GradientDrawable panel(@NonNull Context ctx, int top, int bottom) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        float r = 28 * ctx.getResources().getDisplayMetrics().density;
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }
}
