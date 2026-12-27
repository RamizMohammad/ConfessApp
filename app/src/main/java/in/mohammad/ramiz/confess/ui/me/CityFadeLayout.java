package in.mohammad.ramiz.confess.ui.me;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Holds the map picture of {@link CityCard} and lets it melt away towards the bottom. The picture itself
 * becomes see-through, so the plate behind it shows in whatever colour it has (Super dark, live themes).
 */
public class CityFadeLayout extends FrameLayout {

    private static final int[] KEEP = {0xFF000000, 0xFF000000, 0x70000000, 0x33000000, 0x14000000, 0x00000000};
    private static final float[] AT = {0f, 0.37f, 0.57f, 0.75f, 0.88f, 1f};

    private final Paint mask = new Paint();
    private boolean melting = true;

    public CityFadeLayout(@NonNull Context c) {
        this(c, null);
    }

    public CityFadeLayout(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    /** Off when the map has the card to itself. */
    public void setMelting(boolean on) {
        if (on == melting) return;
        melting = on;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (h > 0) mask.setShader(new LinearGradient(0, 0, 0, h, KEEP, AT, Shader.TileMode.CLAMP));
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        if (!melting || mask.getShader() == null) {
            super.dispatchDraw(c);
            return;
        }
        int save = c.saveLayer(0, 0, getWidth(), getHeight(), null);
        super.dispatchDraw(c);
        c.drawRect(0, 0, getWidth(), getHeight(), mask);
        c.restoreToCount(save);
    }
}
