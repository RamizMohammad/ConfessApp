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
 * so scrolling content shows through live. The blurred copy is a quarter of the size: under a blur
 * that can't be seen, and it is sixteen times less to blur on every frame.
 *
 * As the dock ({@code glassDock}) its top edge rises a little in the middle, like the hill in the valley, over the
 * seal one writes with; the tint runs from light to dark, there is warm light around the seal, and it can close
 * from both sides into the seal ({@link #fold}).
 *
 * Falls back to a near-solid tint (no blur) when there is no source, the canvas isn't hardware
 * accelerated, or Android has blurs off (battery saver / "reduce blur" / weak GPU —
 * {@link WindowManager#isCrossWindowBlurEnabled()}).
 */
public class GlassView extends View {

    /** The blurred copy is this many times smaller than the screen. */
    private static final float SMALLER = 4f;

    /** Which edge gets the hairline: all round (floating), only the top (docked bar), only the bottom (top bar). */
    public static final int EDGE_OUTLINE = 0, EDGE_TOP = 1, EDGE_BOTTOM = 2;

    /** The dock: how far the edge rises, how wide the hill is on each side, and what stays of the plate when it's closed (dp). */
    private static final float RISE = 10f, HILL = 62f, CLOSED = 54f;

    private float radius;
    /** This is the dock's plate. */
    private boolean dock;
    /** 0 = open, 1 = closed into the seal. */
    private float folded;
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
    private final Path window = new Path();
    private final Paint warm = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    /** The colour and the size the dock's shading was made for. */
    private int shadedFor, shadedWide, shadedTall = -1;
    private final float hairline;

    /** The whole page is moving as one picture: what shows through can't change. */
    private boolean held;

    private final ViewTreeObserver.OnPreDrawListener preDraw = () -> {
        if (!held && source != null && getVisibility() == VISIBLE && getAlpha() > 0f) invalidate();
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
        dp = getResources().getDisplayMetrics().density;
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
            dock = a.getBoolean(R.styleable.GlassView_glassDock, false);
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

    /** Stop looking at what's behind (it moves together with this view), or look again. */
    public void hold(boolean on) {
        held = on;
        if (!on) invalidate();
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

    /** The dock: 0 open … 1 closed from both sides into the seal, and gone. */
    public void fold(float f) {
        if (f == folded) return;
        folded = f;
        setAlpha(1f - Math.max(0f, (f - .63f) / .37f));
        buildShape(getWidth(), getHeight());
        invalidate();
    }

    /** The dock: how much warm light there is around the seal, 0 … 1. */
    public void warm(float much) {
        warm.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, much))));
        invalidate();
    }

    /** What the dock's plate throws a shadow of: without its hill, that would only blur the shadow. */
    public void outline(@NonNull android.graphics.Outline o) {
        int w = getWidth(), h = getHeight(), top = Math.round(RISE * dp), off = Math.round(folded * (w - CLOSED * dp) / 2f);
        if (h <= top) return;
        o.setRoundRect(off, top, w - off, h, Math.min(folded > 0f ? Math.max(radius, 27 * dp * folded) : radius, (h - top) / 2f));
        o.setAlpha(getAlpha());
    }

    public void setCornerRadius(float px) {
        if (px == radius) return;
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
        if (dock) {
            plate(w, h);
            return;
        }
        float r = Math.min(radius, Math.min(w, h) / 2f);
        shape.addRoundRect(rect, r, r, Path.Direction.CW);
        shine.setShader(h <= 0 ? null : new LinearGradient(0, 0, 0, Math.max(1, h * 0.55f),
                highlightColor, Color.TRANSPARENT, Shader.TileMode.CLAMP));
    }

    /** The dock's outline: straight, up over the seal and down again; closed, only what's left around the seal. */
    private void plate(int w, int h) {
        if (w <= 0 || h <= 0) return;
        float in = hairline / 2f, l = in, t = in, r = w - in, b = h - in, y = RISE * dp, cx = w / 2f;
        float q = Math.min(radius, (b - y) / 2f), hill = Math.min(HILL * dp, cx - q);
        shape.moveTo(l + q, y);
        shape.lineTo(cx - hill, y);
        shape.cubicTo(cx - hill * .71f, y, cx - hill * .613f, t, cx, t);
        shape.cubicTo(cx + hill * .613f, t, cx + hill * .71f, y, cx + hill, y);
        shape.lineTo(r - q, y);
        if (q > 0) shape.arcTo(r - 2 * q, y, r, y + 2 * q, -90, 90, false);
        shape.lineTo(r, b - q);
        if (q > 0) shape.arcTo(r - 2 * q, b - 2 * q, r, b, 0, 90, false);
        shape.lineTo(l + q, b);
        if (q > 0) shape.arcTo(l, b - 2 * q, l + 2 * q, b, 90, 90, false);
        shape.lineTo(l, y + q);
        if (q > 0) shape.arcTo(l, y, l + 2 * q, y + 2 * q, 180, 90, false);
        shape.close();
        if (folded > 0f) {
            float off = folded * (w - CLOSED * dp) / 2f, round = 33 * dp * Math.min(1f, folded * 8f);
            window.reset();
            window.addRoundRect(off, 0, w - off, h, round, round, Path.Direction.CW);
            shape.op(window, Path.Op.INTERSECT);
        }
    }

    /** Lighter where the light falls, darker below: from the bar's own colour, so a theme or Super dark still sets it. */
    private void shade(int base, int w, int h) {
        if (shadedTall == h && shadedWide == w && shadedFor == base) return;
        shadedTall = h;
        shadedWide = w;
        shadedFor = base;
        fill.setShader(new LinearGradient(0, 0, 0, h, lighter(base, .125f), lighter(base, .02f), Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x42FFFFFF, 0x0FFFFFFF, 0x08FFFFFF}, null, Shader.TileMode.CLAMP));
        android.graphics.RadialGradient g = new android.graphics.RadialGradient(0, 0, 1, 0x61FFC06A, 0x00FFC06A, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(70 * dp, 44 * dp);
        m.postTranslate(w / 2f, 38 * dp);
        g.setLocalMatrix(m);
        warm.setShader(g);
    }

    private static int lighter(int c, float by) {
        return Color.rgb(Math.round(Color.red(c) + (255 - Color.red(c)) * by), Math.round(Color.green(c) + (255 - Color.green(c)) * by),
                Math.round(Color.blue(c) + (255 - Color.blue(c)) * by));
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
        if (dock) {
            shade(base, w, h);
            fill.setAlpha(Math.round(alpha * 255));
            canvas.drawPath(shape, fill);
            canvas.drawPath(shape, warm);
            canvas.drawPath(shape, edge);
            return;
        }
        fill.setColor((Math.round(alpha * 255) << 24) | (base & 0x00FFFFFF));
        canvas.drawPath(shape, fill);
        canvas.drawPath(shape, shine);

        edge.setColor(strokeColor);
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

    /** How big this view is on screen compared to its own size (a page that stepped back or aside). */
    private float shrunk() {
        float s = getScaleX();
        for (android.view.ViewParent p = getParent(); p instanceof View; p = p.getParent()) s *= ((View) p).getScaleX();
        return s > 0f ? s : 1f;
    }

    /** Records the source (as placed behind this view) into a blurred RenderNode and draws it clipped to the shape. */
    private boolean drawBackdrop(@NonNull Canvas canvas, int w, int h) {
        View src = source;
        if (src == null) return false;
        try {
            int pad = (int) Math.ceil(blur * 2);                     // room so edges blur from real pixels
            if (node == null) {
                node = new RenderNode("glass");
                node.setRenderEffect(RenderEffect.createBlurEffect(blur / SMALLER, blur / SMALLER, Shader.TileMode.CLAMP));
                node.setUseCompositingLayer(true, null);             // blurred at its own small size
            }
            node.setPosition(0, 0, (int) Math.ceil((w + 2 * pad) / SMALLER), (int) Math.ceil((h + 2 * pad) / SMALLER));
            getLocationInWindow(myLoc);
            src.getLocationInWindow(srcLoc);
            RecordingCanvas rc = node.beginRecording();
            try {
                rc.scale(1f / SMALLER, 1f / SMALLER);
                float size = shrunk();                              // both may be on a page that's smaller right now
                rc.translate(pad + (srcLoc[0] - myLoc[0]) / size - src.getScrollX(),
                        pad + (srcLoc[1] - myLoc[1]) / size - src.getScrollY());
                src.draw(rc);
            } finally {
                node.endRecording();
            }
            int save = canvas.save();
            canvas.clipPath(shape);
            canvas.translate(-pad, -pad);
            canvas.scale(SMALLER, SMALLER);
            canvas.drawRenderNode(node);
            canvas.restoreToCount(save);
            return true;
        } catch (RuntimeException e) {
            // A view tree in an odd state mid-transition: skip the blur this frame.
            return false;
        }
    }
}
