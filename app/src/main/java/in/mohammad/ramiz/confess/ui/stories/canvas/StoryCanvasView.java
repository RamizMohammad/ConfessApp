package in.mohammad.ramiz.confess.ui.stories.canvas;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Collections;

import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.model.StorySticker;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.components.BannerView;
import in.mohammad.ramiz.confess.ui.stories.StoryStyles;

/**
 * Draws a story canvas: background, drawing, then the layers — on a 9:16 frame that fits the view
 * (the background fills the whole view). One renderer for the viewer, the editor and thumbnails.
 *
 *  - {@link #MODE_VIEW}: stickers are live (vote, slide, answer, remind, add yours, react, mention)
 *  - {@link #MODE_EDIT}: drag to move, two fingers to resize / turn, tap to edit, hold for order,
 *    drag onto the bin to delete; or, with {@link #setDrawing}, finger drawing
 *  - {@link #MODE_THUMB}: nothing moves, GIFs show their still frame (highlight covers)
 *
 * A background is two colours, or a scene (Banner): that one is a view of its own under the layers, so it can
 * move without anything else being drawn again. The drawing lies between the two.
 */
public class StoryCanvasView extends FrameLayout {

    public static final int MODE_VIEW = 0, MODE_EDIT = 1, MODE_THUMB = 2;

    /** Viewer callbacks (only the ones a sticker uses are called). */
    public interface Listener {
        default void onVote(int option) { }
        default void onSlide(float value) { }
        default void onAnswer() { }
        default void onRemind(boolean on) { }
        default void onAddYours() { }
        default void onOpenChain() { }
        default void onReact(boolean on) { }
        default void onMention(@NonNull String alias) { }
        /** Tapped a shared confession: open it. */
        default void onOpenPost(@NonNull String postId) { }
        /** Tapped a shared book: open its page. */
        default void onOpenBook(@NonNull String bookId) { }
        /** The writer tapped one of their own stickers (kind): show its results. */
        default void onMyResults(@NonNull String kind) { }
        /** A sticker is being dragged (slider) — the viewer pauses meanwhile. */
        default void onInteracting(boolean on) { }
    }

    /** Editor callbacks. */
    public interface EditListener {
        void onLayerTap(@NonNull StoryCanvas.Layer layer);
        void onLayerHold(@NonNull StoryCanvas.Layer layer);
        void onEmptyTap();
        /** Moving something: show the bin; overBin → it'll be deleted if let go now. */
        void onDrag(boolean dragging, boolean overBin);
        void onRemoved(@NonNull StoryCanvas.Layer layer);
        /** Something moved / a stroke ended (for undo, the "unsaved" state). */
        void onChanged();
    }

    private int mode = MODE_VIEW;
    @NonNull private StoryCanvas canvas = new StoryCanvas();
    @Nullable private String avatar;
    @NonNull private Map<String, StorySticker> stickers = Collections.emptyMap();
    private boolean mine;
    @Nullable private Listener listener;
    @Nullable private EditListener editListener;

    private final RectF frame = new RectF();
    private final Map<String, View> views = new HashMap<>();
    private final float density;

    // Background + drawing
    @Nullable private GradientDrawable bgDrawable;
    /** The scene, when the background is one; and whether backgrounds are left out (the background picker has its own). */
    @Nullable private BannerView scene;
    private boolean bare;
    private final Paint veil = new Paint(), shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Rounded at its left edge while it's pulled in over another story. */
    private float edge;
    private final List<Path> paths = new ArrayList<>();
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guidePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Editing
    private boolean drawing;
    private String brush = "pen";
    private String brushColor = "#EDE6DA";
    private float brushWidth = 0.012f;
    private boolean eraser;
    @Nullable private StoryCanvas.Stroke live;
    @Nullable private StoryCanvas.Layer target;
    private float downX, downY, lastX, lastY;
    private long downAt;
    private boolean moved, pinching, holdFired, overBin;
    private float pinchDist0, pinchAngle0, s0, r0;
    private boolean guideX, guideY;
    private final int touchSlop;
    private final Runnable hold = () -> {
        if (target != null && !moved && !pinching && editListener != null) {
            holdFired = true;
            editListener.onLayerHold(target);
        }
    };

    public StoryCanvasView(@NonNull Context c) {
        this(c, null);
    }

    public StoryCanvasView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setWillNotDraw(false);
        setClipChildren(false);
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        guidePaint.setStyle(Paint.Style.STROKE);
        guidePaint.setColor(0xCCF6C76A);
        guidePaint.setStrokeWidth(1.2f * density);
        guidePaint.setPathEffect(new DashPathEffect(new float[]{8 * density, 6 * density}, 0));
        shade.setShader(new RadialGradient(0, 0, 1f, new int[]{0x750C0912, 0x4D0C0912, 0x000C0912}, new float[]{0f, 0.45f, 1f},
                Shader.TileMode.CLAMP));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth() + Math.round(edge), v.getHeight(), edge);
            }
        });
    }

    // ── Setup ────────────────────────────────────────────────────────────────

    public void setMode(int mode) {
        this.mode = mode;
        if (scene != null) scene.setAnimated(mode != MODE_THUMB);
        rebuild();
    }

    public int getMode() {
        return mode;
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    public void setEditListener(@Nullable EditListener l) {
        editListener = l;
    }

    /** What to show. avatar: the writer's (for the avatar sticker) · stickers: their states by kind · mine: my story. */
    public void setStory(@NonNull StoryCanvas c, @Nullable String avatar, @Nullable Map<String, StorySticker> stickers,
                         boolean mine) {
        this.canvas = c;
        if (scene != null && !sceneOf(c.bg).equals(scene.getBanner())) scene.forget();   // never somebody else's scene
        setUpScene();
        this.avatar = avatar;
        this.stickers = stickers != null ? stickers : Collections.emptyMap();
        this.mine = mine;
        rebuild();
    }

    @NonNull
    public StoryCanvas getCanvas() {
        return canvas;
    }

    /** New results / my answer for one sticker — redraws just that one. */
    public void setSticker(@NonNull String kind, @Nullable StorySticker s) {
        if (!(stickers instanceof java.util.HashMap)) stickers = new java.util.HashMap<>(stickers);
        if (s != null) stickers.put(kind, s);
        StoryCanvas.Layer l = canvas.interactive(kind);
        if (l == null) return;
        View v = views.get(l.id);
        if (v instanceof StickerViews.Interactive) ((StickerViews.Interactive) v).bindState(stickers.get(kind), mine);
    }

    /** The frame's width in px (text sizes are fractions of it). */
    public float frameWidth() {
        return frame.width();
    }

    @NonNull
    public RectF frame() {
        return frame;
    }

    /** canvas.bg was replaced. */
    public void invalidateBackground() {
        bgDrawable = null;
        setUpScene();
        invalidate();
    }

    /** Only the drawing and the layers, on nothing. */
    public void setBare(boolean on) {
        bare = on;
        invalidateBackground();
    }

    /** Its background is so light that words and buttons on it are dark. */
    public static boolean light(@NonNull Context ctx, @Nullable StoryCanvas.Bg bg) {
        Banner b = bg != null ? Banner.parse(bg.scene) : null;
        if (b != null) return b.light();
        int c = bg != null && bg.colors != null && !bg.colors.isEmpty() ? StoryPalette.parse(bg.colors.get(0), 0xFF2A2236)
                : StoryStyles.background(ctx, bg != null && bg.style != null ? bg.style : 0);
        return ColorUtils.calculateLuminance(c) > 0.36;
    }

    public boolean isLight() {
        return light(getContext(), canvas.bg);
    }

    /** 0: a plain rectangle again. */
    public void setEdge(float px) {
        if (px == edge) return;
        edge = px;
        setClipToOutline(px > 0);
        invalidateOutline();
    }

    /** What the scene would be; "nothing" is a banner no story has. */
    @NonNull
    private static Banner sceneOf(@Nullable StoryCanvas.Bg bg) {
        Banner b = bg != null ? Banner.parse(bg.scene) : null;
        return b != null ? b : Banner.automatic(null, null);
    }

    private void setUpScene() {
        Banner b = bare || canvas.bg == null ? null : Banner.parse(canvas.bg.scene);
        if (b == null) {
            if (scene != null) removeView(scene);
            scene = null;
            return;
        }
        if (scene == null) {
            scene = new BannerView(getContext());
            scene.setFadeToInk(false);
            scene.setClean(true);
            scene.setPaintsBehind(true);
            scene.setAnimated(mode != MODE_THUMB);
            scene.setBanner(b);
            addView(scene, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        } else {
            scene.setBanner(b);
            scene.warm();
        }
        setUpVeil();
    }

    /** A little night over the scene: the bars, the words and the reply have to be read on it. */
    private void setUpVeil() {
        veil.setShader(getHeight() == 0 ? null : new LinearGradient(0, 0, 0, getHeight(),
                new int[]{0x6B0C0912, 0x330C0912, 0x4D0C0912, 0x290C0912, 0x750C0912}, new float[]{0f, 0.16f, 0.46f, 0.72f, 1f},
                Shader.TileMode.CLAMP));
    }

    /** Layers changed (added, removed, re-ordered, restyled): rebuild every view. */
    public void rebuild() {
        for (int i = getChildCount() - 1; i >= 0; i--) if (getChildAt(i) != scene) removeViewAt(i);
        views.clear();
        bgDrawable = null;
        if (frame.width() <= 0) return;
        float fw = frame.width();
        for (StoryCanvas.Layer l : canvas.layers) {
            View v = StickerViews.create(getContext(), l, fw, mode, avatar, stickers.get(l.type), mine, listener);
            if (v == null) continue;
            v.setTag(l);
            addView(v, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            views.put(l.id, v);
        }
        rebuildPaths();
        invalidate();
    }

    /** One layer's look changed (e.g. text restyled): rebuild only it, keeping its place in the stack. */
    public void refreshLayer(@NonNull StoryCanvas.Layer l) {
        View old = views.get(l.id);
        int index = old != null ? indexOfChild(old) : -1;
        if (old != null) removeView(old);
        View v = StickerViews.create(getContext(), l, frame.width(), mode, avatar, stickers.get(l.type), mine, listener);
        if (v == null) return;
        v.setTag(l);
        addView(v, index >= 0 ? index : getChildCount(), new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        views.put(l.id, v);
    }

    public void bringLayerToFront(@NonNull StoryCanvas.Layer l) {
        canvas.layers.remove(l);
        canvas.layers.add(l);
        View v = views.get(l.id);
        if (v != null) v.bringToFront();
        invalidate();
    }

    public void sendLayerBack(@NonNull StoryCanvas.Layer l) {
        canvas.layers.remove(l);
        canvas.layers.add(0, l);
        rebuild();
    }

    public void removeLayer(@NonNull StoryCanvas.Layer l) {
        canvas.layers.remove(l);
        View v = views.remove(l.id);
        if (v != null) removeView(v);
    }

    @Nullable
    public View viewOf(@NonNull StoryCanvas.Layer l) {
        return views.get(l.id);
    }

    // ── Drawing tools (editor) ───────────────────────────────────────────────

    public void setDrawing(boolean on) {
        drawing = on;
        live = null;
    }

    public boolean isDrawing() {
        return drawing;
    }

    public void setBrush(@NonNull String brush, @NonNull String color, float width, boolean eraser) {
        this.brush = brush;
        this.brushColor = color;
        this.brushWidth = width;
        this.eraser = eraser;
    }

    public boolean undoStroke() {
        if (canvas.draw.isEmpty()) return false;
        canvas.draw.remove(canvas.draw.size() - 1);
        rebuildPaths();
        invalidate();
        return true;
    }

    // ── Layout ───────────────────────────────────────────────────────────────

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        setUpVeil();
        float fw = Math.min(w, h * 9f / 16f);
        float fh = fw * 16f / 9f;
        float left = (w - fw) / 2f, top = (h - fh) / 2f;
        RectF next = new RectF(left, top, left + fw, top + fh);
        boolean widthChanged = Math.abs(next.width() - frame.width()) > 0.5f;
        frame.set(next);
        if (widthChanged) post(this::rebuild);
        else {
            bgDrawable = null;
            rebuildPaths();
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) place(getChildAt(i));
        if (scene != null) scene.layout(0, 0, getWidth(), getHeight());
    }

    /** Opening: the words and stickers come up into their places over the background. */
    public void riseIn(float from, long delay, long ms) {
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            if (v == scene) continue;
            float alpha = v.getAlpha();
            v.setAlpha(0f);
            v.setTranslationY(from);
            v.animate().alpha(alpha).translationY(0f).setStartDelay(delay).setDuration(ms)
                    .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f))
                    .withEndAction(() -> v.animate().setStartDelay(0)).start();
        }
    }

    /** Put a layer's view where its layer says: centre at (x, y) of the frame, scaled and turned. */
    private void place(@NonNull View v) {
        Object tag = v.getTag();
        if (!(tag instanceof StoryCanvas.Layer)) return;
        StoryCanvas.Layer l = (StoryCanvas.Layer) tag;
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        int cx = Math.round(frame.left + l.x * frame.width());
        int cy = Math.round(frame.top + l.y * frame.height());
        v.layout(cx - w / 2, cy - h / 2, cx - w / 2 + w, cy - h / 2 + h);
        v.setPivotX(w / 2f);
        v.setPivotY(h / 2f);
        v.setScaleX(l.s);
        v.setScaleY(l.s);
        v.setRotation(l.r);
    }

    // ── Painting ─────────────────────────────────────────────────────────────

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        if (scene == null) {
            if (!bare) drawBackground(c);
            drawStrokes(c);
        }
        super.dispatchDraw(c);
        if (mode == MODE_EDIT && target != null && moved && !pinching) {
            if (guideX) c.drawLine(frame.centerX(), frame.top, frame.centerX(), frame.bottom, guidePaint);
            if (guideY) c.drawLine(frame.left, frame.centerY(), frame.right, frame.centerY(), guidePaint);
        }
    }

    @Override
    protected boolean drawChild(@NonNull Canvas c, View child, long time) {
        boolean more = super.drawChild(c, child, time);
        if (child == scene) {
            drawShade(c);
            drawStrokes(c);
        }
        return more;
    }

    /** Over the scene: the veil, and on one with a lot going on, a wide soft dark behind light words. */
    private void drawShade(@NonNull Canvas c) {
        Banner b = scene.getBanner();
        if (b.light()) return;
        if (veil.getShader() != null) c.drawRect(0, 0, getWidth(), getHeight(), veil);
        if (b.pattern > Banner.RAINY_WINDOW) return;
        for (StoryCanvas.Layer l : canvas.layers) {
            if (!StoryCanvas.TEXT.equals(l.type) || (l.fill != null && l.fill > 0)) continue;
            View v = views.get(l.id);
            if (v == null || v.getVisibility() != VISIBLE || v.getWidth() == 0) continue;
            if (ColorUtils.calculateLuminance(StoryPalette.parse(l.color, 0xFFEDE6DA)) < 0.3) continue;
            c.save();
            c.translate(frame.left + l.x * frame.width(), frame.top + l.y * frame.height());
            c.rotate(l.r);
            c.scale(v.getWidth() * l.s * 0.62f + 44 * density, v.getHeight() * l.s * 0.8f + 56 * density);
            c.drawCircle(0, 0, 1f, shade);
            c.restore();
        }
    }

    private void drawBackground(@NonNull Canvas c) {
        if (bgDrawable == null) bgDrawable = background(getContext(), canvas.bg);
        bgDrawable.setBounds(0, 0, getWidth(), getHeight());
        bgDrawable.draw(c);
    }

    @NonNull
    public static GradientDrawable background(@NonNull Context ctx, @Nullable StoryCanvas.Bg bg) {
        if (bg != null && bg.colors != null && !bg.colors.isEmpty()) {
            int a = StoryPalette.parse(bg.colors.get(0), 0xFF2A2236);
            int b = bg.colors.size() > 1 ? StoryPalette.parse(bg.colors.get(1), a) : ColorUtils.blendARGB(a, Color.BLACK, 0.22f);
            return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        }
        int base = StoryStyles.background(ctx, bg != null && bg.style != null ? bg.style : 0);
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{ColorUtils.blendARGB(base, Color.BLACK, 0.12f),
                base, ColorUtils.blendARGB(base, Color.WHITE, 0.16f)});       // lighter towards the horizon
    }

    private void rebuildPaths() {
        paths.clear();
        for (StoryCanvas.Stroke s : canvas.draw) paths.add(path(s));
    }

    @NonNull
    private Path path(@NonNull StoryCanvas.Stroke s) {
        Path p = new Path();
        float[] pts = s.p;
        if (pts == null || pts.length < 2) return p;
        float px = fx(pts[0]), py = fy(pts[1]);
        p.moveTo(px, py);
        if (pts.length == 2) {
            p.lineTo(px + 0.1f, py);                 // a dot
            return p;
        }
        for (int i = 2; i + 1 < pts.length; i += 2) {
            float x = fx(pts[i]), y = fy(pts[i + 1]);
            p.quadTo(px, py, (px + x) / 2f, (py + y) / 2f);
            px = x;
            py = y;
        }
        p.lineTo(px, py);
        return p;
    }

    private float fx(float x) {
        return frame.left + x * frame.width();
    }

    private float fy(float y) {
        return frame.top + y * frame.height();
    }

    private void drawStrokes(@NonNull Canvas c) {
        for (int i = 0; i < canvas.draw.size() && i < paths.size(); i++) drawStroke(c, canvas.draw.get(i), paths.get(i));
        if (live != null) drawStroke(c, live, path(live));
    }

    private void drawStroke(@NonNull Canvas c, @NonNull StoryCanvas.Stroke s, @NonNull Path p) {
        int color = StoryPalette.parse(s.c, Color.WHITE);
        float w = Math.max(1f, s.w * frame.width());
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        switch (s.b == null ? "pen" : s.b) {
            case "marker":
                strokePaint.setStrokeCap(Paint.Cap.SQUARE);
                strokePaint.setColor(ColorUtils.setAlphaComponent(color, 120));
                strokePaint.setStrokeWidth(w * 1.6f);
                c.drawPath(p, strokePaint);
                break;
            case "neon":
                strokePaint.setColor(ColorUtils.setAlphaComponent(color, 50));
                strokePaint.setStrokeWidth(w * 3.2f);
                c.drawPath(p, strokePaint);
                strokePaint.setColor(ColorUtils.setAlphaComponent(color, 150));
                strokePaint.setStrokeWidth(w * 1.8f);
                c.drawPath(p, strokePaint);
                strokePaint.setColor(ColorUtils.blendARGB(color, Color.WHITE, 0.75f));
                strokePaint.setStrokeWidth(w * 0.7f);
                c.drawPath(p, strokePaint);
                break;
            default:
                strokePaint.setColor(color);
                strokePaint.setStrokeWidth(w);
                c.drawPath(p, strokePaint);
        }
    }

    // ── Editing touches ──────────────────────────────────────────────────────

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return mode == MODE_EDIT || mode == MODE_THUMB;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (mode == MODE_THUMB) return false;
        if (mode != MODE_EDIT) return super.onTouchEvent(e);
        if (frame.width() <= 0) return false;
        return drawing ? drawTouch(e) : layerTouch(e);
    }

    private float nx(float x) {
        return (x - frame.left) / frame.width();
    }

    private float ny(float y) {
        return (y - frame.top) / frame.height();
    }

    private boolean drawTouch(@NonNull MotionEvent e) {
        float x = nx(e.getX()), y = ny(e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (eraser) {
                    erase(x, y);
                    return true;
                }
                live = new StoryCanvas.Stroke();
                live.b = brush;
                live.c = brushColor;
                live.w = brushWidth;
                live.p = new float[]{round(x), round(y)};
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (eraser) {
                    erase(x, y);
                    return true;
                }
                if (live == null) return true;
                for (int h = 0; h < e.getHistorySize(); h++) append(nx(e.getHistoricalX(h)), ny(e.getHistoricalY(h)));
                append(x, y);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (live != null) {
                    if (live.p.length >= 2) {
                        canvas.draw.add(live);
                        paths.add(path(live));
                        if (editListener != null) editListener.onChanged();
                    }
                    live = null;
                    invalidate();
                }
                return true;
            default:
                return true;
        }
    }

    private static float round(float v) {
        return Math.round(v * 10000f) / 10000f;
    }

    /** Add a point unless it's barely moved (keeps strokes light — the server allows 400 points each). */
    private void append(float x, float y) {
        if (live == null) return;
        float[] p = live.p;
        int n = p.length;
        float dx = (x - p[n - 2]) * frame.width(), dy = (y - p[n - 1]) * frame.height();
        if (dx * dx + dy * dy < (2.5f * density) * (2.5f * density)) return;
        if (n >= 800) {                                      // full: finish this one, start the next
            canvas.draw.add(live);
            paths.add(path(live));
            StoryCanvas.Stroke next = new StoryCanvas.Stroke();
            next.b = live.b;
            next.c = live.c;
            next.w = live.w;
            next.p = new float[]{p[n - 2], p[n - 1]};
            live = next;
            p = live.p;
            n = p.length;
        }
        float[] q = new float[n + 2];
        System.arraycopy(p, 0, q, 0, n);
        q[n] = round(Math.max(-0.1f, Math.min(1.1f, x)));
        q[n + 1] = round(Math.max(-0.1f, Math.min(1.1f, y)));
        live.p = q;
    }

    /** Eraser: wipes any whole stroke the finger passes over. */
    private void erase(float x, float y) {
        float tol = 14 * density;
        for (int i = canvas.draw.size() - 1; i >= 0; i--) {
            StoryCanvas.Stroke s = canvas.draw.get(i);
            float reach = tol + s.w * frame.width();
            for (int j = 0; j + 1 < s.p.length; j += 2) {
                float dx = (s.p[j] - x) * frame.width(), dy = (s.p[j + 1] - y) * frame.height();
                if (dx * dx + dy * dy <= reach * reach) {
                    canvas.draw.remove(i);
                    rebuildPaths();
                    invalidate();
                    if (editListener != null) editListener.onChanged();
                    break;
                }
            }
        }
    }

    @Nullable
    private StoryCanvas.Layer hit(float x, float y) {
        float slop = 10 * density;
        Matrix inv = new Matrix();
        for (int i = getChildCount() - 1; i >= 0; i--) {
            View v = getChildAt(i);
            if (!(v.getTag() instanceof StoryCanvas.Layer)) continue;
            float[] pt = {x - v.getLeft(), y - v.getTop()};
            if (!v.getMatrix().invert(inv)) continue;
            inv.mapPoints(pt);
            float s = Math.max(0.2f, v.getScaleX());
            float pad = slop / s;
            if (pt[0] >= -pad && pt[0] <= v.getWidth() + pad && pt[1] >= -pad && pt[1] <= v.getHeight() + pad) {
                return (StoryCanvas.Layer) v.getTag();
            }
        }
        return null;
    }

    /** The bin: a circle low in the middle of the screen. */
    private boolean overBin(float x, float y) {
        float cx = getWidth() / 2f, cy = getHeight() - 96 * density;
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy <= (56 * density) * (56 * density);
    }

    private boolean layerTouch(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = lastX = e.getX();
                downY = lastY = e.getY();
                downAt = SystemClock.uptimeMillis();
                moved = pinching = holdFired = overBin = false;
                target = hit(downX, downY);
                if (target != null) postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN: {
                removeCallbacks(hold);
                if (target == null) target = hit(e.getX(1), e.getY(1));
                if (target == null || e.getPointerCount() < 2) return true;
                pinching = true;
                pinchDist0 = dist(e);
                pinchAngle0 = angle(e);
                s0 = target.s;
                r0 = target.r;
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (target == null) return true;
                View v = views.get(target.id);
                if (v == null) return true;
                if (pinching && e.getPointerCount() >= 2) {
                    float d = dist(e);
                    if (pinchDist0 > 0) target.s = clamp(s0 * d / pinchDist0, 0.2f, 6f);
                    float r = r0 + (angle(e) - pinchAngle0);
                    while (r > 180f) r -= 360f;
                    while (r < -180f) r += 360f;
                    float snap = Math.round(r / 90f) * 90f;
                    target.r = Math.abs(r - snap) < 4f ? snap : r;
                    moved = true;
                    place(v);
                    invalidate();
                    return true;
                }
                if (pinching) return true;
                float x = e.getX(), y = e.getY();
                if (!moved && Math.hypot(x - downX, y - downY) < touchSlop) return true;
                if (!moved) {
                    moved = true;
                    removeCallbacks(hold);
                    if (editListener != null) editListener.onDrag(true, false);
                }
                float nxv = target.x + (x - lastX) / frame.width();
                float nyv = target.y + (y - lastY) / frame.height();
                lastX = x;
                lastY = y;
                target.x = clamp(nxv, -0.25f, 1.25f);
                target.y = clamp(nyv, -0.25f, 1.25f);
                // Snap to the middle lines (shown as guides)
                guideX = Math.abs(target.x - 0.5f) < 0.012f;
                guideY = Math.abs(target.y - 0.5f) < 0.008f;
                float drawX = guideX ? 0.5f : target.x, drawY = guideY ? 0.5f : target.y;
                float keepX = target.x, keepY = target.y;
                target.x = drawX;
                target.y = drawY;
                place(v);
                target.x = keepX;
                target.y = keepY;
                boolean over = overBin(x, y);
                if (over != overBin) {
                    overBin = over;
                    v.animate().alpha(over ? 0.45f : 1f).setDuration(120).start();
                    if (editListener != null) editListener.onDrag(true, over);
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP:
                if (pinching && e.getPointerCount() <= 2) {
                    pinching = false;
                    int keep = e.getActionIndex() == 0 ? 1 : 0;   // carry on dragging with the finger left
                    lastX = e.getX(keep);
                    lastY = e.getY(keep);
                    if (editListener != null) editListener.onChanged();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(hold);
                StoryCanvas.Layer t = target;
                boolean wasMoved = moved;
                if (t != null && wasMoved) {
                    if (guideX) t.x = 0.5f;
                    if (guideY) t.y = 0.5f;
                }
                if (editListener != null && wasMoved) editListener.onDrag(false, false);
                if (t != null && wasMoved && overBin) {
                    removeLayer(t);
                    if (editListener != null) editListener.onRemoved(t);
                } else if (t != null && wasMoved) {
                    if (editListener != null) editListener.onChanged();
                } else if (!holdFired && SystemClock.uptimeMillis() - downAt < 400) {
                    if (editListener != null) {
                        if (t != null) editListener.onLayerTap(t);
                        else editListener.onEmptyTap();
                    }
                }
                target = null;
                moved = pinching = overBin = guideX = guideY = false;
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(hold);
                if (moved && editListener != null) editListener.onDrag(false, false);
                if (target != null) {
                    View v = views.get(target.id);
                    if (v != null) v.setAlpha(1f);
                }
                target = null;
                moved = pinching = overBin = guideX = guideY = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float dist(@NonNull MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    private static float angle(@NonNull MotionEvent e) {
        return (float) Math.toDegrees(Math.atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0)));
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(hold);
        super.onDetachedFromWindow();
    }
}
