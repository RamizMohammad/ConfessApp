package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.function.Consumer;

import in.mohammad.ramiz.confess.R;

/**
 * Frosted glass. Sits behind a bar (as its first child, or as a sibling right under it) and draws:
 *
 *   1. the blur source ({@link #setBlurSource}) — whatever is on screen behind this view, blurred
 *      with a {@link RenderEffect} (GPU; minSdk 31 so every supported phone has it)
 *   2. a tint (a colour resource, so live themes recolour it) at {@code glassTintAlpha}
 *   3. a soft white highlight fading down from the top edge, and a hairline edge
 *
 * The source must not contain this view (use a sibling drawn earlier, e.g. the pager under the
 * floating bar). It is re-drawn into a private RenderNode every frame something on screen changes,
 * so scrolling content shows through live.
 *
 * Falls back to a near-solid tint (no blur) when there is no source, the canvas isn't hardware
 * accelerated, or Android has blurs off (battery saver / "reduce blur" / weak GPU —
 * {@link WindowManager#isCrossWindowBlurEnabled()}).
 */
public class GlassView extends View {

    /** Which edge gets the hairline: all round (floating), only the top (docked bar), only the bottom (top bar); the last two fade at their ends. */
    public static final int EDGE_OUTLINE = 0, EDGE_TOP = 1, EDGE_BOTTOM = 2;

    private float radius;
    private float blur;
    private int tintRes = 0;
    private int tintColor;
    private float tintAlpha;
    private int strokeColor;
    private int highlightColor;
    private int edgeMode = EDGE_OUTLINE;
    /** false = solid: no blur, the tint fully opaque. */
    private boolean frosted = true;

    @Nullable private View source;
    @Nullable private RenderNode node;
    private boolean systemBlurOn = true;

    private final int[] myLoc = new int[2];
    private final int[] srcLoc = new int[2];
    private final RectF rect = new RectF();
    private final Path shape = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float hairline;

    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        if (source != null && getVisibility() == VISIBLE && getAlpha() > 0f) invalidate();
        return true;
    };
    private final Consumer<Boolean> blurListener = on -> {
        systemBlurOn = on;
        invalidate();
    };

    public GlassView(@NonNull Context context) {
        this(context, null);
    }

    public GlassView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float dp = getResources().getDisplayMetrics().density;
        hairline = Math.max(1f, dp);
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.GlassView);
        try {
            radius = a.getDimension(R.styleable.GlassView_glassCornerRadius, 0f);
            blur = a.getDimension(R.styleable.GlassView_glassBlurRadius,
                    getResources().getDimension(R.dimen.glass_blur));
            TypedValue tv = a.peekValue(R.styleable.GlassView_glassTint);
            if (tv != null && tv.resourceId != 0) tintRes = tv.resourceId;
            else tintColor = a.getColor(R.styleable.GlassView_glassTint, 0);
            if (tv == null) tintRes = R.color.surface_raised;
            tintAlpha = a.getFloat(R.styleable.GlassView_glassTintAlpha, 0.58f);
            strokeColor = a.getColor(R.styleable.GlassView_glassStrokeColor, 0x1FFFFFFF);
            highlightColor = a.getColor(R.styleable.GlassView_glassHighlightColor, 0x14FFFFFF);
            edgeMode = a.getBoolean(R.styleable.GlassView_glassBottomLine, false) ? EDGE_BOTTOM : EDGE_OUTLINE;
        } finally {
            a.recycle();
        }
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(hairline);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    // ── Public ────────────────────────────────────────────────────────────

    /** What shows through, blurred. Null = plain tint. Must be drawn before this view and not contain it. */
    public void setBlurSource(@Nullable View view) {
        source = view;
        invalidate();
    }

    /** How much of the tint shows over the blur, 0 (clear) … 1 (solid). */
    public void setTintAlpha(float alpha) {
        float a = Math.max(0f, Math.min(1f, alpha));
        if (a == tintAlpha) return;
        tintAlpha = a;
        invalidate();
    }

    /** Glass (blur + tint) or solid (opaque tint, nothing shows through). */
    public void setFrosted(boolean on) {
        if (on == frosted) return;
        frosted = on;
        invalidate();
    }

    public void setEdge(int mode) {
        if (mode == edgeMode) return;
        edgeMode = mode;
        invalidate();
    }

    public void setCornerRadius(float px) {
        radius = px;
        buildShape(getWidth(), getHeight());
        invalidate();
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(preDraw);
        WindowManager wm = getContext().getSystemService(WindowManager.class);
        if (wm != null) {
            systemBlurOn = wm.isCrossWindowBlurEnabled();
            wm.addCrossWindowBlurEnabledListener(ContextCompat.getMainExecutor(getContext()), blurListener);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(preDraw);
        WindowManager wm = getContext().getSystemService(WindowManager.class);
        if (wm != null) wm.removeCrossWindowBlurEnabledListener(blurListener);
        if (node != null) {
            node.discardDisplayList();
            node = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        buildShape(w, h);
    }

    private void buildShape(int w, int h) {
        rect.set(0, 0, w, h);
        shape.reset();
        float r = Math.min(radius, Math.min(w, h) / 2f);
        shape.addRoundRect(rect, r, r, Path.Direction.CW);
        shine.setShader(h <= 0 ? null : new LinearGradient(0, 0, 0, Math.max(1, h * 0.55f),
                highlightColor, Color.TRANSPARENT, Shader.TileMode.CLAMP));
    }

    // ── Drawing ───────────────────────────────────────────────────────────

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean blurred = frosted && source != null && systemBlurOn && canvas.isHardwareAccelerated()
                && source.getWidth() > 0 && source.getHeight() > 0 && drawBackdrop(canvas, w, h);

        int base = tintRes != 0 ? ContextCompat.getColor(getContext(), tintRes) : tintColor;
        float alpha = !frosted ? 1f : blurred ? tintAlpha : Math.max(tintAlpha, 0.94f);   // no blur: nearly solid
        fill.setColor((Math.round(alpha * 255) << 24) | (base & 0x00FFFFFF));
        canvas.drawPath(shape, fill);
        canvas.drawPath(shape, shine);

        edge.setColor(edgeMode == EDGE_OUTLINE ? strokeColor : Color.BLACK);   // with a shader only its alpha counts
        edge.setShader(edgeMode == EDGE_OUTLINE ? null : fadedLine(w));
        if (edgeMode == EDGE_BOTTOM) {
            canvas.drawLine(0, h - hairline / 2f, w, h - hairline / 2f, edge);
        } else if (edgeMode == EDGE_TOP) {
            canvas.drawLine(0, hairline / 2f, w, hairline / 2f, edge);
        } else {
            float r = Math.min(radius, Math.min(w, h) / 2f);
            float in = hairline / 2f;
            canvas.drawRoundRect(in, in, w - in, h - in, r, r, edge);
        }
    }

    @Nullable private Shader line;
    private int lineWidth;

    /** A line across the bar that is gone at both ends. */
    @NonNull
    private Shader fadedLine(int w) {
        if (line == null || lineWidth != w) {
            lineWidth = w;
            int none = strokeColor & 0x00FFFFFF;
            line = new LinearGradient(0, 0, w, 0, new int[]{none, strokeColor, strokeColor, none},
                    new float[]{0f, .22f, .78f, 1f}, Shader.TileMode.CLAMP);
        }
        return line;
    }

    /** Records the source (as placed behind this view) into a blurred RenderNode and draws it clipped to the shape. */
    private boolean drawBackdrop(@NonNull Canvas canvas, int w, int h) {
        View src = source;
        if (src == null) return false;
        try {
            int pad = (int) Math.ceil(blur * 2);                     // room so edges blur from real pixels
            if (node == null) {
                node = new RenderNode("glass");
                node.setRenderEffect(RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP));
            }
            node.setPosition(-pad, -pad, w + pad, h + pad);
            getLocationInWindow(myLoc);
            src.getLocationInWindow(srcLoc);
            RecordingCanvas rc = node.beginRecording();
            try {
                rc.translate(pad + srcLoc[0] - myLoc[0] - src.getScrollX(),
                        pad + srcLoc[1] - myLoc[1] - src.getScrollY());
                src.draw(rc);
            } finally {
                node.endRecording();
            }
            int save = canvas.save();
            canvas.clipPath(shape);
            canvas.drawRenderNode(node);
            canvas.restoreToCount(save);
            return true;
        } catch (RuntimeException e) {
            // A view tree in an odd state mid-transition: skip the blur this frame.
            return false;
        }
    }
}
