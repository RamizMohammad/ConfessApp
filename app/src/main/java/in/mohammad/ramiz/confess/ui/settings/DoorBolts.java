package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

/**
 * Three bolts on the door, seen while one writes a password: each slides shut for one thing that makes it harder to guess
 * (eight characters, letters and numbers, a symbol). Shut ones shine, the others are drawn back and dull.
 */
final class DoorBolts {

    static final int COUNT = 3;
    /** What one looks at when one stands in front of them. */
    static final float X = 319, Y = 141;
    private static final float[] AT = {131, 141, 151};
    private static final float BACK = 7;
    private static final long SLIDE_MS = 320, RATTLE_MS = 420, SHINE_MS = 700, NEXT_MS = 90;
    /** A hair too far, then home. */
    private static final Interpolator SLIDE = new PathInterpolator(.5f, 0f, .3f, 1.25f);
    private static final float[] WHEN = {0, .2f, .4f, .6f, .8f, 1}, SHAKE = {0, 1.2f, -1, .8f, -.5f, 0};

    private final RoomView room;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader[] brass = new Shader[COUNT], dull = new Shader[COUNT];
    private final boolean[] shut = new boolean[COUNT];
    /** Where each bolt is (0 = back … 1 = shut, and a little past it), and how much it shines. */
    private final float[] slid = new float[COUNT], lit = new float[COUNT];
    private final ValueAnimator[] moving = new ValueAnimator[COUNT];
    private float shaken = 1, shine = 1, dark;
    @Nullable private ValueAnimator shaking, shining;

    DoorBolts(@NonNull RoomView room) {
        this.room = room;
        for (int i = 0; i < COUNT; i++) {
            brass[i] = new LinearGradient(0, AT[i], 0, AT[i] + 5.5f, new int[]{0xFFFFD998, 0xFFE8A04C, 0xFFA4662B}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP);
            dull[i] = new LinearGradient(0, AT[i], 0, AT[i] + 5.5f, new int[]{off(0xFFFFD998), off(0xFFE8A04C), off(0xFFA4662B)}, new float[]{0, .55f, 1},
                    Shader.TileMode.CLAMP);
        }
    }

    /** The same metal with no light on it. */
    private static int off(int c) {
        float grey = .3f * ((c >> 16) & 255) + .59f * ((c >> 8) & 255) + .11f * (c & 255);
        int g = Math.round(grey);
        return ColorUtils.blendARGB(ColorUtils.blendARGB(c, 0xFF000000 | g << 16 | g << 8 | g, .3f), 0xFF000000, .38f);
    }

    /** @return true if it wasn't like that already */
    boolean set(int i, boolean on, boolean animate) {
        if (shut[i] == on) return false;
        shut[i] = on;
        float from = slid[i], light = lit[i], to = on ? 1 : 0;
        moving[i] = RoomView.run(moving[i], SLIDE_MS, animate, t -> {
            slid[i] = RoomView.mix(from, to, t >= 1f ? 1f : SLIDE.getInterpolation(t));
            lit[i] = RoomView.mix(light, to, t);
            room.invalidate();
        });
        return true;
    }

    /** That wasn't the password: somebody is at the door, and it holds. */
    void rattle() {
        shaking = RoomView.run(shaking, RATTLE_MS, true, t -> {
            shaken = t;
            room.invalidate();
        });
    }

    /** It's saved: the light runs over them. */
    void shine() {
        shining = RoomView.run(shining, SHINE_MS + NEXT_MS * (COUNT - 1), true, t -> {
            shine = t;
            room.invalidate();
        });
    }

    void setDark(float much) {
        dark = much;
    }

    void end() {
        for (ValueAnimator a : moving) if (a != null) a.end();
        if (shaking != null) shaking.end();
        if (shining != null) shining.end();
    }

    void draw(@NonNull Canvas c, float a) {
        c.save();
        c.translate(RoomView.along(WHEN, SHAKE, shaken), 0);
        for (int i = 0; i < COUNT; i++) {
            float y = AT[i], x = BACK * (1f - slid[i]), on = lit[i];
            float ms = shine * (SHINE_MS + NEXT_MS * (COUNT - 1)), t = RoomView.part(ms, NEXT_MS * i, SHINE_MS);
            float glint = shine >= 1f ? 0f : t < .35f ? t / .35f : (1f - t) / .65f;
            // Where it goes in
            round(c, 300.5f, y - 1.3f, 5.7f, 8.1f, 1.2f, 0xFF7A4A20, on, glint, a);
            round(c, 302, y, 4.2f, 5.5f, 0, 0xFF1A0F0A, 1, 0, a);
            // The bolt and its knob
            bar(c, dull[i], x, y, a);
            if (on > 0f) bar(c, brass[i], x, y, a * on);
            if (dark > 0f || glint > 0f) round(c, 302.5f + x, y, 24, 5.5f, 1.8f, glint > 0f ? 0xFFFFF3D2 : 0xFF000000, 1, 0, a * (glint > 0f ? .5f * glint : .38f * dark));
            round(c, 303.5f + x, y + .9f, 22, .8f, .4f, 0xFFFFF0CC, on, glint, .75f * a);
            dot(c, 318.5f + x, y + 2.75f, 3.3f, 0xFFFFDFA4, on, glint, a);
            dot(c, 317.7f + x, y + 1.95f, 1.1f, 0xFFFFF6E2, on, glint, a);
            // What holds it
            round(c, 310, y - 1.3f, 3.2f, 8.1f, 1, 0xFF9A6230, on, glint, a);
            round(c, 333.5f, y - 1.3f, 3.2f, 8.1f, 1, 0xFF9A6230, on, glint, a);
        }
        c.restore();
    }

    private void bar(@NonNull Canvas c, @NonNull Shader s, float x, float y, float a) {
        fill.setColor(0xFF000000);
        fill.setShader(s);
        fill.setAlpha(Math.round(255 * a));
        c.drawRoundRect(302.5f + x, y, 326.5f + x, y + 5.5f, 1.8f, 1.8f, fill);
        fill.setShader(null);
    }

    private void paint(int color, float on, float glint, float a) {
        int c = ColorUtils.blendARGB(off(color), color, Math.min(1f, on));
        if (glint > 0f) c = ColorUtils.blendARGB(c, 0xFFFFF3D2, .45f * glint);
        if (dark > 0f) c = ColorUtils.blendARGB(c, 0xFF000000, .38f * dark);
        fill.setColor(c);
        fill.setAlpha(Math.round(255 * a));
    }

    private void round(@NonNull Canvas c, float l, float t, float w, float h, float r, int color, float on, float glint, float a) {
        paint(color, on, glint, a);
        c.drawRoundRect(l, t, l + w, t + h, r, r, fill);
    }

    private void dot(@NonNull Canvas c, float x, float y, float r, int color, float on, float glint, float a) {
        paint(color, on, glint, a);
        c.drawCircle(x, y, r, fill);
    }
}
