package in.mohammad.ramiz.confess.ui.me;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** The shade over my scene: dark at the left, gone at the right, and melting away at its lower end. */
final class SideShade extends Drawable {

    private final Paint paint = new Paint();

    @Override
    protected void onBoundsChange(@NonNull Rect b) {
        if (b.isEmpty()) return;
        Shader side = new LinearGradient(b.left, 0, b.right, 0, new int[]{0xBD0C0912, 0x8F0C0912, 0x000C0912},
                new float[]{0f, .58f, 1f}, Shader.TileMode.CLAMP);
        Shader end = new LinearGradient(0, b.top + b.height() * .7f, 0, b.bottom, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
        paint.setShader(new ComposeShader(side, end, PorterDuff.Mode.DST_IN));
    }

    @Override
    public void draw(@NonNull Canvas c) {
        c.drawRect(getBounds(), paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter f) {
        paint.setColorFilter(f);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
