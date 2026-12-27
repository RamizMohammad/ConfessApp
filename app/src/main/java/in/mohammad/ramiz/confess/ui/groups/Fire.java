package in.mohammad.ramiz.confess.ui.groups;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * A group's fire, drawn in a box of 100 by 110. Its colour says what the group is for (the five moods), its flames move
 * a little against each other.
 */
final class Fire {

    /** Outer flame, middle, heart, light. */
    private static final int[] LISTEN = {0xFF4A74DB, 0xFF8DB6FF, 0xFFE8F1FF, 0xFF6E96FF}, ADVICE = {0xFF36965F, 0xFF86D9A6, 0xFFEAFBF0, 0xFF68CE92},
            VENT = {0xFFDC5526, 0xFFFF9A4E, 0xFFFFECCB, 0xFFFF8C46}, HEART = {0xFFBE4582, 0xFFF58FBC, 0xFFFFE7F2, 0xFFF078B0},
            HAPPY = {0xFFDE962A, 0xFFFFD066, 0xFFFFF7DA, 0xFFFFC45C};
    /** One round of a flame: when, how wide, how tall, how it leans. */
    private static final float[][] ROUND = {{0f, 1f, 1f, -1.5f}, {.23f, .96f, 1.06f, 1.5f}, {.48f, 1.03f, .96f, -.5f},
            {.72f, .98f, 1.04f, 2f}, {1f, 1f, 1f, -1.5f}};
    private static final Path OUTER = new Path(), MIDDLE = new Path(), INNER = new Path();
    private static final RectF LOG = new RectF(12, 93, 88, 104);
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);           // main thread only

    static {
        OUTER.moveTo(52, 3);
        OUTER.cubicTo(58, 24, 84, 40, 84, 70);
        OUTER.arcTo(new RectF(16, 38, 84, 102), 0, 180);
        OUTER.cubicTo(16, 50, 30, 43, 35, 26);
        OUTER.cubicTo(40, 32, 44, 37, 46, 43);
        OUTER.cubicTo(51, 31, 53, 18, 52, 3);
        OUTER.close();
        MIDDLE.moveTo(53, 35);
        MIDDLE.cubicTo(58, 49, 72, 57, 72, 75);
        MIDDLE.arcTo(new RectF(28, 54, 72, 96), 0, 180);
        MIDDLE.cubicTo(28, 63, 37, 58, 39, 48);
        MIDDLE.cubicTo(44, 52, 46, 56, 47, 59);
        MIDDLE.cubicTo(51, 51, 53, 44, 53, 35);
        MIDDLE.close();
        INNER.moveTo(50, 60);
        INNER.cubicTo(54, 68, 62, 72, 62, 82);
        INNER.arcTo(new RectF(38, 70, 62, 94), 0, 180);
        INNER.cubicTo(38, 74, 46, 69, 50, 60);
        INNER.close();
    }

    private Fire() { }

    @NonNull
    static int[] colors(@Nullable String mood) {
        switch (mood == null ? "" : mood) {
            case "listen": return LISTEN;
            case "advice": return ADVICE;
            case "heartbreak": return HEART;
            case "happy": return HAPPY;
            default: return VENT;
        }
    }

    @NonNull
    static int[] between(@NonNull int[] a, @NonNull int[] b, float p) {
        if (p >= 1f) return b;
        int[] c = new int[4];
        for (int i = 0; i < 4; i++) c[i] = ColorUtils.blendARGB(a[i], b[i], p);
        return c;
    }

    /**
     * @param size   how wide the box is on the canvas (its left top corner is at 0, 0)
     * @param burns  0 = only the wood, 1 = the whole fire (a little more while it flares)
     * @param turn   0 to 1, round and round: the flicker
     */
    static void draw(@NonNull Canvas c, float size, @NonNull int[] colors, float burns, float turn, boolean wood) {
        int all = c.save();
        c.scale(size / 100f, size / 100f);
        if (wood) log(c, 9f, 0xFF5B3A28);
        if (burns > 0f) {
            int fire = c.save();
            c.scale(burns, burns, 50, 102);
            flame(c, OUTER, colors[0], turn, 102);
            flame(c, MIDDLE, colors[1], (turn * 1f + .31f) % 1f, 96);
            flame(c, INNER, colors[2], (turn * 1f + .62f) % 1f, 94);
            c.restoreToCount(fire);
        }
        if (wood) log(c, -9f, 0xFF7A5038);
        c.restoreToCount(all);
    }

    private static void log(@NonNull Canvas c, float lean, int color) {
        int s = c.save();
        c.rotate(lean, 50, 98.5f);
        P.setColor(color);
        c.drawRoundRect(LOG, 5.5f, 5.5f, P);
        c.restoreToCount(s);
    }

    private static void flame(@NonNull Canvas c, @NonNull Path p, int color, float turn, float foot) {
        int i = 0;
        while (i < ROUND.length - 2 && turn > ROUND[i + 1][0]) i++;
        float[] a = ROUND[i], b = ROUND[i + 1];
        float f = (turn - a[0]) / (b[0] - a[0]);
        f = f * f * (3 - 2 * f);
        int s = c.save();
        c.rotate(a[3] + (b[3] - a[3]) * f, 50, foot);
        c.scale(a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f, 50, foot);
        P.setColor(color);
        c.drawPath(p, P);
        c.restoreToCount(s);
    }
}
