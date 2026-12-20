package in.mohammad.ramiz.confess.ui.stories.canvas;

import android.graphics.Color;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/** The colours the story editor offers (text, drawing, backgrounds, sticker tints) and colour helpers. */
public final class StoryPalette {

    /** Swatch row: the app's own colours first, then a bright spread. */
    public static final String[] SWATCHES = {
            "#EDE6DA", "#0F0E13", "#E8A04C", "#F6C76A", "#D2553F", "#8FB39A",
            "#2A2236", "#FFFFFF", "#FF5A7A", "#FF8A3D", "#FFD43B", "#7ED957",
            "#3DD6C6", "#4DA3FF", "#7C6CFF", "#C86BFA", "#8E8A96", "#5A4F45",
    };

    /** Ready-made washes for the background sheet. */
    public static final String[][] GRADIENTS = {
            {"#2A2236", "#0F0E13"}, {"#E8A04C", "#D2553F"}, {"#F6C76A", "#E8A04C"}, {"#8FB39A", "#2F4A3A"},
            {"#4DA3FF", "#7C6CFF"}, {"#FF5A7A", "#7C6CFF"}, {"#3DD6C6", "#1B3B6F"}, {"#C86BFA", "#FF8A3D"},
            {"#0F0E13", "#2A2832"}, {"#EDE6DA", "#C9BBA6"}, {"#FF8A3D", "#FFD43B"}, {"#1B1A20", "#5A4F45"},
    };

    private StoryPalette() { }

    @ColorInt
    public static int parse(@Nullable String hex, @ColorInt int fallback) {
        if (hex == null) return fallback;
        try {
            return Color.parseColor(hex);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    @NonNull
    public static String hex(@ColorInt int color) {
        return String.format(Locale.ROOT, "#%06X", 0xFFFFFF & color);
    }

    /** Readable ink on top of this colour (paper ink on light, paper on dark). */
    @ColorInt
    public static int inkOn(@ColorInt int bg) {
        return androidx.core.graphics.ColorUtils.calculateLuminance(bg) > 0.5 ? 0xFF1B1A20 : 0xFFEDE6DA;
    }

    /** Hue 0-360 at a lively saturation/brightness (the hue bar). */
    @ColorInt
    public static int fromHue(float hue) {
        return Color.HSVToColor(new float[]{hue, 0.72f, 0.96f});
    }
}
