package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

/**
 * What scrolls up under a fixed top bar melts into the page instead of being cut in a straight line.
 *
 * The page's own background (the parent's) is drawn once more over the first {@link #FADE_DP} dp,
 * full at the top and clear at the bottom, so the colours always match: the amber light, a live
 * theme, Super dark. Only that strip is drawn again, the list itself isn't touched.
 *
 * {@link #setScrolled} says how far the content has moved: nothing fades while it's at the top.
 */
public class SoftTopLayout extends CoordinatorLayout {

    private static final float FADE_DP = 44;

    private final Paint mask = new Paint();
    private final int fade;
    private float amount;

    public SoftTopLayout(@NonNull Context context) {
        this(context, null);
    }

    public SoftTopLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        fade = Math.round(FADE_DP * getResources().getDisplayMetrics().density);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        mask.setShader(new LinearGradient(0, 0, 0, fade,
                new int[]{0xFF000000, 0xE0000000, 0x80000000, 0x26000000, 0x00000000},
                new float[]{0f, 0.22f, 0.5f, 0.78f, 1f}, Shader.TileMode.CLAMP));
    }

    /** @param px how far the content has scrolled up from its resting place */
    public void setScrolled(int px) {
        float to = Math.max(0f, Math.min(1f, px / (float) fade));
        if (to == amount) return;
        amount = to;
        invalidate();
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        View page = getParent() instanceof View ? (View) getParent() : null;
        Drawable light = page == null ? null : page.getBackground();
        if (light == null || amount == 0f) return;
        int layer = canvas.saveLayer(0, 0, getWidth(), fade, null);
        canvas.save();
        canvas.translate(-getLeft(), -getTop());
        light.draw(canvas);
        canvas.restore();
        mask.setAlpha(Math.round(amount * 255));
        canvas.drawRect(0, 0, getWidth(), fade, mask);
        canvas.restoreToCount(layer);
    }
}
