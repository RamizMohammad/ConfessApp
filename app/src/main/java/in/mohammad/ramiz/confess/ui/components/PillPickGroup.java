package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.button.MaterialButton;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * {@link GlideToggleGroup}'s look for a choice of several at once (Settings → Bottom bar → Tabs in
 * the bar): the same groove, and a piece of paper under every picked option (two
 * picked side by side share one bubble), with
 * ink text + icon on it and grey elsewhere. A pill fades and grows in when picked, out when not.
 *
 * Holds bare MaterialButtons (Widget.Confess.Button.Segment). It has no checked state of its own:
 * the screen says what's picked ({@link #setPicked}) from its real data, so the pills always
 * match what's actually in the bar.
 */
public class PillPickGroup extends LinearLayout {

    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF trackRect = new RectF();
    private final RectF r = new RectF();
    private final RectF bridgeA = new RectF();
    private final RectF bridge = new RectF();
    private final float inset, trackRadius, pieceRadius;
    private final int on, off;
    private final int paperTop, paperBottom;
    /** 0–1 per option: how much of its pill shows. */
    private final Map<View, Float> shown = new HashMap<>();
    private final Map<View, ValueAnimator> fades = new HashMap<>();
    private final Set<View> picked = new HashSet<>();

    public PillPickGroup(@NonNull Context context) {
        this(context, null);
    }

    public PillPickGroup(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setWillNotDraw(false);                               // onDraw runs before the buttons draw
        paperTop = ContextCompat.getColor(context, R.color.paper_light);
        paperBottom = ContextCompat.getColor(context, R.color.paper_deep);
        track.setColor(ContextCompat.getColor(context, R.color.track));
        inset = getResources().getDisplayMetrics().density * 4;
        trackRadius = getResources().getDimension(R.dimen.radius_track);
        pieceRadius = getResources().getDimension(R.dimen.radius_piece);
        on = ContextCompat.getColor(context, R.color.paper_ink);
        off = ContextCompat.getColor(context, R.color.text_secondary);
    }

    /** Exactly these options are picked; the rest aren't. */
    public void setPicked(@NonNull Collection<? extends View> views, boolean animate) {
        boolean motion = animate && isLaidOut() && ValueAnimator.areAnimatorsEnabled();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            boolean want = views.contains(v);
            boolean was = picked.contains(v);
            if (want) picked.add(v); else picked.remove(v);
            float target = want ? 1f : 0f;
            ValueAnimator running = fades.remove(v);
            if (running != null) running.cancel();
            float from = value(v);
            if (!motion || want == was && from == target) {
                shown.put(v, target);
                continue;
            }
            ValueAnimator a = ValueAnimator.ofFloat(from, target);
            a.setDuration(Motion.SMALL);
            a.addUpdateListener(x -> {
                shown.put(v, (float) x.getAnimatedValue());
                tint(v);
                invalidate();
            });
            fades.put(v, a);
            a.start();
        }
        for (int i = 0; i < getChildCount(); i++) tint(getChildAt(i));
        invalidate();
    }

    private float value(@NonNull View v) {
        Float f = shown.get(v);
        return f == null ? 0f : f;
    }

    /** Ink on a pill, grey off it — blended while the pill fades. */
    private void tint(@NonNull View v) {
        if (!(v instanceof MaterialButton)) return;
        int c = ColorUtils.blendARGB(off, on, value(v));
        MaterialButton m = (MaterialButton) v;
        m.setTextColor(c);
        m.setIconTint(ColorStateList.valueOf(c));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        pill.setShader(new LinearGradient(0, inset, 0, Math.max(inset + 1, h - inset), paperTop, paperBottom,
                Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        trackRect.set(0, 0, getWidth(), getHeight());
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, track);
        // Each picked option gets a pill; two picked side by side are joined into one bubble by a
        // bridge between their centres (it fades with the fainter of the two).
        View prev = null;
        float prevF = 0f;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            float f = v.getVisibility() == VISIBLE && v.getWidth() > 0 ? value(v) : 0f;
            if (f > 0f) {
                pillRect(v, f, r);
                drawPill(canvas, r, f);
                if (prev != null && prevF > 0f) {
                    float join = Math.min(f, prevF);
                    pillRect(prev, prevF, bridgeA);
                    bridge.set(bridgeA.centerX(), Math.max(bridgeA.top, r.top),
                            r.centerX(), Math.min(bridgeA.bottom, r.bottom));
                    pill.setAlpha(Math.round(255 * join));
                    canvas.drawRect(bridge, pill);
                }
            }
            prev = v;
            prevF = f;
        }
    }

    /** Where an option's pill sits; a fading pill is drawn a little smaller. */
    private void pillRect(@NonNull View v, float f, @NonNull RectF out) {
        float grow = (1f - f) * (v.getHeight() - 2 * inset) * 0.12f;
        out.set(v.getLeft() + inset + grow, v.getTop() + inset + grow,
                v.getRight() - inset - grow, v.getBottom() - inset - grow);
    }

    private void drawPill(@NonNull Canvas canvas, @NonNull RectF rect, float f) {
        pill.setAlpha(Math.round(255 * f));
        canvas.drawRoundRect(rect, pieceRadius, pieceRadius, pill);
    }

    @Override
    protected void onDetachedFromWindow() {
        for (ValueAnimator a : fades.values()) a.cancel();
        fades.clear();
        super.onDetachedFromWindow();
    }
}
