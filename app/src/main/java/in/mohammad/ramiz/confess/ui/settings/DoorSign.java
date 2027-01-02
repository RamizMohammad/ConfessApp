package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;

/**
 * The sign on the door's handle: how many people stay outside (blocked), or that everyone may come in. It turns over when
 * that changes. It's drawn on the door, so it goes with the door when the lock is off.
 */
final class DoorSign {

    /** What it hangs from, and the middle of the sign. */
    static final float X = 317.5f, Y = 184;
    private static final float TOP = 171.5f, MIDDLE = 188;
    private static final long TURN_MS = 480, SWING_MS = 1700;
    private static final float[] AT = {0, .18f, .4f, .62f, .82f, 1}, BY = {0, 9, -7, 4, -2, 0};

    private final RoomView room;
    private final Resources words;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    @Nullable private final Typeface bold, half;
    /** People outside; -1 = not known yet. {@code more}: at least that many. */
    private int count = -1, written = -1;
    private boolean more, moreWritten;
    private float turn = 1, swing = 1, dark;
    @Nullable private ValueAnimator turning, swinging;

    DoorSign(@NonNull RoomView room) {
        this.room = room;
        Context c = room.getContext();
        words = c.getResources();
        bold = ResourcesCompat.getFont(c, R.font.manrope_bold);
        half = ResourcesCompat.getFont(c, R.font.manrope_semibold);
        line.setStyle(Paint.Style.STROKE);
        pen.setTextAlign(Paint.Align.CENTER);
    }

    void set(int people, boolean andMore, boolean animate) {
        if (count == people && more == andMore) return;
        boolean first = count < 0;
        count = people;
        more = andMore;
        turning = RoomView.run(turning, TURN_MS, animate && !first, t -> {
            turn = t;
            if (t >= .5f) {
                written = count;
                moreWritten = more;
            }
            room.invalidate();
        });
    }

    void setDark(float much) {
        dark = much;
    }

    void swing() {
        swinging = RoomView.run(swinging, SWING_MS, true, t -> {
            swing = t;
            room.invalidate();
        });
    }

    void end() {
        if (turning != null) turning.end();
        if (swinging != null) swinging.end();
    }

    /** {@code near}: 0 = from across the room, where an empty sign isn't worth a look … 1 = one stands at the door. */
    void draw(@NonNull Canvas c, float a, float near) {
        if (written < 0) return;
        if (written == 0) a *= near;
        if (a <= 0f) return;
        c.save();
        c.rotate(RoomView.along(AT, BY, swing), X, TOP);
        line.setColor(0xFFE9DCC6);
        line.setStrokeWidth(.7f);
        line.setAlpha(Math.round(255 * a));
        c.drawLine(X, TOP, X - 5.7f, 179.5f, line);
        c.drawLine(X, TOP, X + 5.7f, 179.5f, line);
        c.scale(Math.max(.001f, Math.abs(1f - 2f * turn)), 1f, X, MIDDLE);
        fill.setColor(shade(0xFFEDE6DA));
        fill.setAlpha(Math.round(255 * a));
        c.drawRoundRect(306.5f, 179, 328.5f, 198.5f, 2, 2, fill);
        boolean open = written == 0;
        line.setColor(shade(open ? 0xFF4C7D5B : 0xFFB9503C));
        line.setStrokeWidth(.5f);
        line.setAlpha(Math.round(255 * a));
        c.drawRoundRect(307.8f, 180.3f, 327.2f, 197.2f, 1.2f, 1.2f, line);
        pen.setColor(shade(0xFF1B1A20));
        pen.setAlpha(Math.round(255 * a));
        if (open) {
            write(c, words.getString(R.string.room_x_everyone), 188.3f, 3.3f, bold);
            write(c, words.getString(R.string.room_x_come_in), 192.8f, 2.7f, half);
        } else {
            write(c, moreWritten ? words.getString(R.string.room_x_more, written) : String.valueOf(written), 188.8f, 7.4f, bold);
            write(c, words.getQuantityString(R.plurals.room_x_outside, written), 193.8f, 2.7f, half);
        }
        c.restore();
    }

    private int shade(int color) {
        return dark <= 0f ? color : ColorUtils.blendARGB(color, 0xFF000000, .4f * dark);
    }

    /** Ten times as big and then made smaller: letters this small don't keep their shape. */
    private void write(@NonNull Canvas c, @NonNull String t, float y, float size, @Nullable Typeface face) {
        pen.setTypeface(face);
        pen.setTextSize(size * 10);
        float wide = pen.measureText(t);
        if (wide > 176) pen.setTextSize(size * 10 * 176 / wide);
        c.save();
        c.translate(X, y);
        c.scale(.1f, .1f);
        c.drawText(t, 0, 0, pen);
        c.restore();
    }
}
