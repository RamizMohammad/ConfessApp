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

    private static final String PAPER = "#EDE6DA", INK = "#1B1A20";

    /** Plain words in one of the app's two inks take the one that reads on this background; chosen colours stay. */
    public static void ink(@NonNull in.mohammad.ramiz.confess.data.model.StoryCanvas c, boolean light) {
        for (in.mohammad.ramiz.confess.data.model.StoryCanvas.Layer l : c.layers) {
            if (!in.mohammad.ramiz.confess.data.model.StoryCanvas.TEXT.equals(l.type) || (l.fill != null && l.fill > 0)) continue;
            if (l.color == null || PAPER.equalsIgnoreCase(l.color) || INK.equalsIgnoreCase(l.color)) l.color = light ? INK : PAPER;
        }
    }

    @NonNull
    public static String ink(boolean light) {
        return light ? INK : PAPER;
    }

    /** Hue 0-360 at a lively saturation/brightness (the hue bar). */
    @ColorInt
    public static int fromHue(float hue) {
        return Color.HSVToColor(new float[]{hue, 0.72f, 0.96f});
    }
}
