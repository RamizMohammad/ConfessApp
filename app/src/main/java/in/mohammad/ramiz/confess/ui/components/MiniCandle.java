package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** A small candle, as tall as the time that's left: beside a chat, in its top bar, over its first words. */
public final class MiniCandle extends Drawable {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path flame = new Path();
    private final float u;
    private final int high;
    private final boolean lit;
    private final int wax;

    /**
     * @param left 0 (nearly gone) to 1 (just lit); below 0: not lit, words stay
     * @param high its height in its own units (17 on a row, 22 in the top bar)
     * @param zoom dp in one of those units
     */
    public MiniCandle(@NonNull Context c, float left, int high, float zoom) {
        u = c.getResources().getDisplayMetrics().density * zoom;
        this.high = high;
        lit = left >= 0f;
        wax = Math.max(3, Math.round((high - 7) * Math.min(1f, Math.abs(left))));
        float y = high - wax - 7;
        flame.moveTo(4.5f, y);
        flame.cubicTo(5.1f, y + 2, 6.5f, y + 2.8f, 6.5f, y + 4.3f);
        flame.arcTo(2.5f, y + 2.3f, 6.5f, y + 6.3f, 0, 180, false);
        flame.cubicTo(2.5f, y + 2.8f, 3.9f, y + 2, 4.5f, y);
        flame.close();
    }

    @Override
    public void draw(@NonNull Canvas c) {
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(u, u, 0, 0);
        int a = fill.getAlpha();
        paint(0xFFF6B45A, a);
        if (lit) c.drawPath(flame, fill);
        paint(lit ? 0xFFEDE6DA : 0xFF8E8996, a);
        c.drawRoundRect(2, high - wax - 1, 7, high - 1, 1.5f, 1.5f, fill);
        paint(0xFF8E8996, a);
        c.drawRoundRect(0, high - 1.5f, 9, high, .75f, .75f, fill);
        c.restore();
    }

    private void paint(int color, int alpha) {
        fill.setColor(color);
        fill.setAlpha(alpha);
    }

    @Override public int getIntrinsicWidth() { return Math.round(9 * u); }
    @Override public int getIntrinsicHeight() { return Math.round(high * u); }
    @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); }
    @Override public void setColorFilter(@Nullable ColorFilter f) { fill.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
