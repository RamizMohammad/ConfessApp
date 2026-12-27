package in.mohammad.ramiz.confess.ui.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;

/**
 * The dock's light: a small lamp on its edge, and what it throws down on the tab under it. It is drawn once and then
 * only moved ({@link NavBar#placeIndicator}, {@link NavBar#slideIndicator}).
 */
public final class DockLight extends View {

    /** The dock this light stands on is closing or opening ({@link NavBar#fold}). */
    @Nullable ValueAnimator folding;
    /** 0 = that dock is open, 1 = closed into the seal; and where it's going. */
    float folded;
    boolean closed;
    /** How much the seal still glows from landing there (the splash's, {@link NavBar#landed}). */
    float landing;

    private final Paint lamp = new Paint(Paint.ANTI_ALIAS_FLAG), beam = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cone = new Path();
    private final float dp;

    public DockLight(@NonNull Context c) {
        this(c, null);
    }

    public DockLight(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        lamp.setColor(ContextCompat.getColor(c, R.color.dock_on));
        beam.setShader(new LinearGradient(0, dp, 0, 61 * dp, 0x6BFFD08A, 0x00FFB45A, Shader.TileMode.CLAMP));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        float x = w / 2f;
        cone.reset();
        cone.moveTo(x - 13 * dp, dp);
        cone.lineTo(x - 30 * dp, 61 * dp);
        cone.lineTo(x + 30 * dp, 61 * dp);
        cone.lineTo(x + 13 * dp, dp);
        cone.close();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float x = getWidth() / 2f;
        c.drawPath(cone, beam);
        c.drawRoundRect(x - 13 * dp, 0, x + 13 * dp, 2.6f * dp, 1.3f * dp, 1.3f * dp, lamp);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
