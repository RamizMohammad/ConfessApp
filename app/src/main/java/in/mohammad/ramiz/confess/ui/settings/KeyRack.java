package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * The key rack by the door of the room: a key for every phone that's signed in (four at most, the rest are in the list).
 * The master phone's key is gold and wears a crown. Keys keep their hook, so only the one that goes drops.
 */
final class KeyRack {

    /** One signed-in phone. */
    static final class Key {
        final String id;
        final boolean master;

        Key(@NonNull String id, boolean master) {
            this.id = id;
            this.master = master;
        }
    }

    static final int MOST = 4;
    private static final long FALL_MS = 500, NEXT_MS = 160, SWING_MS = 1500;
    private static final Interpolator FALL = new PathInterpolator(.5f, 0f, .9f, .5f);
    private static final float[] AT = {0, .18f, .4f, .62f, .82f, 1}, BY = {0, 9, -7, 4, -2, 0};
    /** The metal of each key and the light on it: the master's, then the others by their hook. */
    private static final int[][] METAL = {{0xFFF0AB55, 0xFFFFE3A6}, {0xFFC08A62, 0xFFEBC4A0}, {0xFFBDB7C8, 0xFFECE8F2}, {0xFF93A2B2, 0xFFD5DFE9}};

    private final RoomView room;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path crown = new Path();
    private final Key[] hooks = new Key[MOST];
    /** Each key: 0 = hangs … 1 = has dropped; how much of it is there. */
    private final float[] fallen = new float[MOST], there = new float[MOST];
    private final boolean[] goes = new boolean[MOST];
    private int count = 3;
    private float swing = 1;
    @Nullable private ValueAnimator moving, swinging;

    KeyRack(@NonNull RoomView room) {
        this.room = room;
        line.setStyle(Paint.Style.STROKE);
        crown.moveTo(-2.3f, 157.6f);
        crown.lineTo(-2.8f, 154.6f);
        crown.lineTo(-1.3f, 155.7f);
        crown.lineTo(0, 153.9f);
        crown.lineTo(1.3f, 155.7f);
        crown.lineTo(2.8f, 154.6f);
        crown.lineTo(2.3f, 157.6f);
        crown.close();
    }

    /** The phones signed in now. Who isn't among them any more drops; who is new comes onto a free hook. */
    void set(@NonNull List<Key> keys, boolean animate) {
        if (moving != null && moving.isRunning()) moving.end();
        int falls = 0;
        long[] after = new long[MOST];
        for (int h = 0; h < MOST; h++) {
            if (hooks[h] == null) continue;
            Key still = find(keys, hooks[h].id);
            if (still != null) hooks[h] = still;
            else {
                goes[h] = true;
                after[h] = NEXT_MS * falls++;
            }
        }
        for (int i = 0; i < keys.size() && i < MOST; i++) {
            Key k = keys.get(i);
            int free = -1;
            boolean hangs = false;
            for (int h = MOST - 1; h >= 0; h--) {
                if (hooks[h] == null) free = h;
                else if (hooks[h].id.equals(k.id)) hangs = true;
            }
            if (hangs || free < 0) continue;
            hooks[free] = k;
            there[free] = 0;
        }
        count = hooks[MOST - 1] != null ? MOST : 3;
        long all = FALL_MS + NEXT_MS * Math.max(0, falls - 1);
        float[] was = there.clone();
        moving = RoomView.run(moving, all, animate, t -> {
            float ms = t * all;
            for (int h = 0; h < MOST; h++) {
                if (goes[h]) {
                    fallen[h] = RoomView.part(ms, after[h], FALL_MS);
                    if (t >= 1f) {
                        hooks[h] = null;
                        goes[h] = false;
                        fallen[h] = 0;
                    }
                } else there[h] = RoomView.mix(was[h], 1, RoomView.part(ms, 0, 300));
            }
            room.invalidate();
        });
        if (falls > 0) swing();                                // the others feel it
    }

    @Nullable
    private static Key find(@NonNull List<Key> keys, @NonNull String id) {
        for (Key k : keys) if (k.id.equals(id)) return k;
        return null;
    }

    /** One has walked up to them. */
    void swing() {
        swinging = RoomView.run(swinging, SWING_MS, true, t -> {
            swing = t;
            room.invalidate();
        });
    }

    void end() {
        if (moving != null) moving.end();
        if (swinging != null) swinging.end();
    }

    void draw(@NonNull Canvas c, float a) {
        fill.setColor(0xFF6B432C);
        fill.setAlpha(Math.round(255 * a));
        c.drawRoundRect(266, 150.5f, 298, 156.5f, 1.6f, 1.6f, fill);
        fill.setColor(0xFF9A643F);
        fill.setAlpha(Math.round(255 * a));
        c.drawRoundRect(266, 150.5f, 298, 151.6f, .5f, .5f, fill);
        fill.setColor(0xFFC98842);
        fill.setAlpha(Math.round(255 * a));
        for (int h = 0; h < count; h++) c.drawCircle(hook(h), 154.6f, 1, fill);
        for (int h = 0; h < MOST; h++) if (hooks[h] != null) key(c, h, a * there[h]);
    }

    private float hook(int h) {
        return count == MOST ? 270 + 8 * h : 273 + 9 * h;
    }

    private void key(@NonNull Canvas c, int h, float a) {
        float down = FALL.getInterpolation(fallen[h]);
        a *= 1f - RoomView.part(fallen[h], .6f, .4f);
        if (a <= 0f) return;
        boolean master = hooks[h].master;
        int[] metal = METAL[master ? 0 : 1 + h % 3];
        c.save();
        c.translate(hook(h), 60 * down);
        c.rotate(RoomView.along(AT, BY, swing) * (1f - .16f * h) + 8 * down, 0, 156);
        line.setStrokeCap(Paint.Cap.BUTT);
        stroke(0xFF2A1A12, 1, a);
        c.drawLine(0, 155.5f, 0, 158.1f, line);
        stroke(metal[0], 1.7f, a);
        c.drawCircle(0, 161.4f, 2.9f, line);
        line.setStrokeCap(Paint.Cap.ROUND);
        stroke(metal[0], 1.5f, a);
        c.drawLine(0, 164.2f, 0, 173.6f, line);
        c.drawLine(0, 169.8f, 2.5f, 169.8f, line);
        c.drawLine(0, 172.9f, 2, 172.9f, line);
        line.setStrokeCap(Paint.Cap.BUTT);
        stroke(metal[1], .4f, a);
        c.drawLine(-.5f, 164.5f, -.5f, 173.1f, line);
        if (master) {
            fill.setColor(0xFFFFE3A6);
            fill.setAlpha(Math.round(255 * a));
            c.drawPath(crown, fill);
        }
        c.restore();
    }

    private void stroke(int color, float width, float alpha) {
        line.setStrokeWidth(width);
        line.setColor(color);
        line.setAlpha(Math.round(255 * alpha));
    }
}
