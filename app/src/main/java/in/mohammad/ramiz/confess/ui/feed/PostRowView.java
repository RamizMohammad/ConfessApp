package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * One confession in a list: no card, the words sit on the page. It draws two things behind them:
 * a soft light from the right in the mood's colour ({@link #setLight}) and the line that parts it
 * from the next one ({@link #setLine}). Both are kept until the size or the colour changes, so
 * scrolling costs nothing extra.
 */
public class PostRowView extends FrameLayout {

    /** As strong as the design's: a mood, and a letter to someone. */
    static final float MOOD = .30f, LETTER = .20f;
    private static final float SUPER_DARK_DIM = .60f;

    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint rule = new Paint();
    private final Matrix place = new Matrix();
    private final float start, hair;
    @ColorRes private int light;
    private float strength;
    private boolean line = true;

    public PostRowView(@NonNull Context context) {
        this(context, null);
    }

    public PostRowView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        start = getResources().getDimension(R.dimen.margin_screen);
        hair = Math.max(1f, getResources().getDisplayMetrics().density);
    }

    /** The light beside the words; 0 = none. */
    public void setLight(@ColorRes int color, float alpha) {
        if (color == light && alpha == strength) return;
        light = color;
        strength = alpha;
        shade();
        invalidate();
    }

    /** The line under it (off on the confession's own page and inside a slider). */
    public void setLine(boolean on) {
        if (on == line) return;
        line = on;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        shade();
    }

    private void shade() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        Context c = getContext();
        rule.setShader(new LinearGradient(start, 0, w, 0,
                new int[]{ContextCompat.getColor(c, R.color.line), ContextCompat.getColor(c, R.color.line_soft),
                        ContextCompat.getColor(c, R.color.line_none)},
                new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP));
        if (light == 0) {
            glow.setShader(null);
            return;
        }
        int color = ContextCompat.getColor(c, light);
        int a = Math.round(255 * strength * (ThemeTokens.superDark() ? SUPER_DARK_DIM : 1f));
        RadialGradient g = new RadialGradient(0f, 0f, 1f,
                new int[]{ColorUtils.setAlphaComponent(color, a), ColorUtils.setAlphaComponent(color, Math.round(a * .38f)),
                        ColorUtils.setAlphaComponent(color, 0)},
                new float[]{0f, .44f, .78f}, Shader.TileMode.CLAMP);
        place.reset();
        place.setScale(w * .72f, h * .62f);
        place.postTranslate(w * 1.06f, h * .44f);
        g.setLocalMatrix(place);
        glow.setShader(g);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (light != 0 && glow.getShader() != null) canvas.drawRect(w * .4f, 0, w, h, glow);
        if (line) canvas.drawRect(start, h - hair, w, h, rule);
    }
}
