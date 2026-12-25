package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.NonNull;


/**
 * How confession text reads (Settings → Appearance → Confession text): size, line spacing and font.
 * The same in the feed and on the confession's own page, so the words only move when it opens.
 * Always upright, no italic.
 */
public final class CardText {

    public static final int MIN_SIZE = 16, MAX_SIZE = 26, DEFAULT_SIZE = 21;
    public static final int COMPACT = 0, NORMAL = 1, AIRY = 2;
    /** Font ids are {@link in.mohammad.ramiz.confess.ui.components.ReadingFonts}'s. */
    public static final int FONT_SERIF = in.mohammad.ramiz.confess.ui.components.ReadingFonts.NEWSREADER, FONT_SANS = in.mohammad.ramiz.confess.ui.components.ReadingFonts.MANROPE;

    /** Line height as a multiple of the text size: compact · normal · airy. */
    private static final float[] LINE = {1.42f, 1.55f, 1.75f};

    private static final String PREFS = "card_text";

    private CardText() { }

    /** Until 6.2 the size was for text on a card, three smaller than on the open page. */
    private static final int FROM_CARD = 3;

    public static int size(@NonNull Context c) {
        SharedPreferences p = prefs(c);
        int s = p.contains("page_size") ? p.getInt("page_size", DEFAULT_SIZE)
                : p.contains("size") ? p.getInt("size", 18) + FROM_CARD : DEFAULT_SIZE;
        return Math.max(MIN_SIZE, Math.min(MAX_SIZE, s));
    }

    public static void setSize(@NonNull Context c, int sp) {
        prefs(c).edit().putInt("page_size", Math.max(MIN_SIZE, Math.min(MAX_SIZE, sp))).apply();
    }

    public static int spacing(@NonNull Context c) {
        int s = prefs(c).getInt("spacing", NORMAL);
        return s == COMPACT || s == AIRY ? s : NORMAL;
    }

    public static void setSpacing(@NonNull Context c, int spacing) {
        prefs(c).edit().putInt("spacing", spacing).apply();
    }

    public static int font(@NonNull Context c) {
        return in.mohammad.ramiz.confess.ui.components.ReadingFonts.valid(prefs(c).getInt("font", in.mohammad.ramiz.confess.ui.components.ReadingFonts.DEFAULT));
    }

    public static void setFont(@NonNull Context c, int font) {
        prefs(c).edit().putInt("font", font).apply();
    }

    /** Changes since a screen drew with this? */
    public static int stamp(@NonNull Context c) {
        return size(c) * 100 + spacing(c) * 10 + font(c);
    }

    /** Style a confession's text. */
    public static void apply(@NonNull TextView t) {
        Context c = t.getContext();
        int font = font(c);
        float sp = size(c) * in.mohammad.ramiz.confess.ui.components.ReadingFonts.scale(font);   // handwriting reads small
        t.setTypeface(in.mohammad.ramiz.confess.ui.components.ReadingFonts.typeface(c, font));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp * LINE[spacing(c)],
                c.getResources().getDisplayMetrics());
        t.setLineHeight(Math.round(px));
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
