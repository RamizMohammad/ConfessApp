package in.mohammad.ramiz.confess.ui.stories;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

/**
 * The light around a story lamp that has something new. It has no colour of its own: Home gives it the
 * sky's ({@code HomeScene.lampLight}), and it thins out softly before the next lamp, so it reads as lit
 * air and never as a disc or a band.
 */
final class LampGlow {

    /** Strength from the middle to the edge. The lamp itself covers the first half. */
    private static final float[] AT = {0f, .46f, .56f, .68f, .82f, 1f}, HOW = {1f, .8f, .46f, .2f, .06f, 0f};
    /** What Close friends adds: enough to tell, the ring says it clearly. */
    private static final int CLOSE = 0xFF8FD3A8;

    private LampGlow() { }

    /** @param light the colour, with its strength as alpha */
    @NonNull
    static Drawable of(@ColorInt int light, boolean close, float radius) {
        int full = light | 0xFF000000, alpha = light >>> 24;
        if (close) full = ColorUtils.blendARGB(full, CLOSE, .5f);
        int[] colours = new int[AT.length];
        for (int i = 0; i < AT.length; i++) colours[i] = ColorUtils.setAlphaComponent(full, Math.round(alpha * HOW[i]));
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        d.setGradientRadius(radius);
        d.setColors(colours, AT);
        return d;
    }
}
