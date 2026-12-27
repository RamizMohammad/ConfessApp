package in.mohammad.ramiz.confess.ui.groups;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.ui.util.Motion;

/** The light of a fire on the page, in the fire's colour. Drawn once; moving, growing and fading it costs nothing. */
public class GlowView extends View {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int color = Fire.colors(null)[3], to = color;
    @Nullable private ValueAnimator turning;

    public GlowView(@NonNull Context c) {
        this(c, null);
    }

    public GlowView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void setMood(@Nullable String mood, boolean animate) {
        int next = Fire.colors(mood)[3], from = color;
        if (next == to) return;
        to = next;
        if (turning != null) turning.cancel();
        if (!animate || !Motion.enabled()) {
            color(next);
            return;
        }
        turning = ValueAnimator.ofFloat(0f, 1f);
        turning.setDuration(480);
        turning.addUpdateListener(x -> color(ColorUtils.blendARGB(from, next, (float) x.getAnimatedValue())));
        turning.start();
    }

    private void color(int c) {
        color = c;
        shade();
        invalidate();
    }

    private void shade() {
        float r = Math.min(getWidth(), getHeight()) / 2f;
        if (r > 0) p.setShader(shader(getWidth() / 2f, getHeight() / 2f, r, color, .42f));
    }

    @NonNull
    static Shader shader(float x, float y, float r, int color, float strong) {
        return new RadialGradient(x, y, r, new int[]{a(color, strong), a(color, strong * .38f), a(color, strong * .12f), a(color, 0f)},
                new float[]{0f, .4f, .68f, 1f}, Shader.TileMode.CLAMP);
    }

    private static int a(int color, float alpha) {
        return ColorUtils.setAlphaComponent(color, Math.round(255 * alpha));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        shade();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        c.drawCircle(getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) / 2f, p);
    }
}
