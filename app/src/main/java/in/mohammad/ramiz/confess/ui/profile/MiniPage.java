package in.mohammad.ramiz.confess.ui.profile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;

/** A page of the app, very small, in the light it would have: the banner editor's "Use in the whole app". */
final class MiniPage extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final int ink, paper, bar, edge;
    private int sky, low;

    MiniPage(@NonNull Context c) {
        ink = ContextCompat.getColor(c, R.color.ink);
        paper = ContextCompat.getColor(c, R.color.paper);
        bar = ContextCompat.getColor(c, R.color.surface_high);
        edge = 0x33FFFFFF;
    }

    void light(int sky, int low) {
        this.sky = sky;
        this.low = low;
        invalidateSelf();
    }

    @Override
    public void draw(@NonNull Canvas c) {
        Rect b = getBounds();
        float w = b.width(), h = b.height(), r = w * 0.2f;
        if (w == 0 || h == 0) return;
        c.save();
        c.translate(b.left, b.top);
        shape.reset();
        shape.addRoundRect(0, 0, w, h, r, r, Path.Direction.CW);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(ink);
        c.drawPath(shape, paint);
        // Stronger than on a real page, or it wouldn't show at this size
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(0, 0, 0, h * 0.7f, new int[]{ColorUtils.setAlphaComponent(sky, 0xB0),
                ColorUtils.setAlphaComponent(low, 0x70), ColorUtils.setAlphaComponent(low, 0)}, null, Shader.TileMode.CLAMP));
        c.drawPath(shape, paint);
        paint.setShader(null);
        paint.setColor(paper);
        float side = w * 0.14f, round = w * 0.09f;
        c.drawRoundRect(side, h * 0.3f, w - side, h * 0.52f, round, round, paint);
        c.drawRoundRect(side, h * 0.57f, w - side, h * 0.76f, round, round, paint);
        paint.setColor(bar);
        c.drawRoundRect(side, h * 0.83f, w - side, h * 0.92f, round, round, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, w * 0.025f));
        paint.setColor(edge);
        float in = paint.getStrokeWidth() / 2;
        c.drawRoundRect(in, in, w - in, h - in, r, r, paint);
        c.restore();
    }

    @Override public void setAlpha(int alpha) { }

    @Override public void setColorFilter(@Nullable ColorFilter filter) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
