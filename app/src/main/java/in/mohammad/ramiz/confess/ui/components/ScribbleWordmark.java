package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;

/**
 * "Confess" in handwriting (Caveat) that writes itself the first time the app opens: an amber pen
 * traces each letter left to right, the ink fills in behind it, and a quick swash underlines the
 * word. After that (and on every later screen in this launch) it's simply drawn.
 *
 * Respects "remove animations": with animator scale 0 it just appears.
 */
public class ScribbleWordmark extends View {

    /** Written once per launch; later instances start finished. */
    private static boolean played;

    private static final long DURATION = 1900;

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nib = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint swashPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path word = new Path();
    private final Path swash = new Path();
    private final Path piece = new Path();
    private final List<PathMeasure> contours = new ArrayList<>();
    private final List<Float> lengths = new ArrayList<>();
    private final float[] pos = new float[2];
    private float total;
    private float progress = 1f;                    // 0 → 1 over the animation; 1 = written
    private String text = "Confess";
    private float textSize;
    private int inkColor, penColor;
    @Nullable private ValueAnimator anim;

    public ScribbleWordmark(Context context) {
        this(context, null);
    }

    public ScribbleWordmark(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 30, getResources().getDisplayMetrics());
        inkColor = ContextCompat.getColor(context, R.color.text_primary);
        penColor = ContextCompat.getColor(context, R.color.amber);
        Typeface hand = ReadingFonts.typeface(context, ReadingFonts.CAVEAT);
        for (Paint p : new Paint[]{ink, pen}) {
            p.setTypeface(hand);
            p.setTextSize(textSize);
        }
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(inkColor);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setColor(penColor);
        nib.setColor(penColor);
        swashPaint.setStyle(Paint.Style.STROKE);
        swashPaint.setStrokeCap(Paint.Cap.ROUND);
        swashPaint.setColor(penColor);
        setContentDescription(text);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        if (!played) progress = 0f;
    }

    public void setText(@NonNull String t) {
        text = t;
        setContentDescription(t);
        requestLayout();
        invalidate();
    }

    public void setTextSizePx(float px) {
        textSize = px;
        ink.setTextSize(px);
        pen.setTextSize(px);
        requestLayout();
        invalidate();
    }

    // ── Size + shape ─────────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        Paint.FontMetrics fm = ink.getFontMetrics();
        int w = Math.round(ink.measureText(text) + textSize * 0.25f) + getPaddingLeft() + getPaddingRight();
        int h = Math.round(fm.descent - fm.ascent + textSize * 0.12f) + getPaddingTop() + getPaddingBottom();
        setMeasuredDimension(resolveSize(w, widthSpec), resolveSize(h, heightSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        build();
    }

    private void build() {
        Paint.FontMetrics fm = ink.getFontMetrics();
        float x = getPaddingLeft() + textSize * 0.08f;
        float base = getPaddingTop() - fm.ascent;
        word.reset();
        ink.getTextPath(text, 0, text.length(), x, base, word);
        contours.clear();
        lengths.clear();
        total = 0f;
        PathMeasure pm = new PathMeasure(word, false);
        do {
            float len = pm.getLength();
            if (len <= 0f) continue;
            PathMeasure one = new PathMeasure();
            Path c = new Path();
            pm.getSegment(0f, len, c, true);
            one.setPath(c, false);
            contours.add(one);
            lengths.add(len);
            total += len;
        } while (pm.nextContour());
        // The swash: a quick, slightly rising line under the word, like a pen flick
        float w = ink.measureText(text);
        float y = base + textSize * 0.16f;
        swash.reset();
        swash.moveTo(x + w * 0.06f, y + textSize * 0.02f);
        swash.cubicTo(x + w * 0.35f, y + textSize * 0.09f, x + w * 0.7f, y - textSize * 0.02f, x + w * 1.02f, y - textSize * 0.07f);
        pen.setStrokeWidth(Math.max(1f, textSize * 0.035f));
        swashPaint.setStrokeWidth(Math.max(1f, textSize * 0.05f));
    }

    // ── Animation ────────────────────────────────────────────────────────────

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (progress < 1f) post(this::play);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    /** Write it now (from the start). */
    public void play() {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            played = true;
            progress = 1f;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        played = true;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(DURATION);
        anim.setStartDelay(250);
        anim.setInterpolator(new PathInterpolator(0.35f, 0f, 0.25f, 1f));
        anim.addUpdateListener(a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (contours.isEmpty() && total == 0f) build();
        if (progress >= 1f) {
            canvas.drawPath(word, ink);
            swashPaint.setAlpha(200);
            canvas.drawPath(swash, swashPaint);
            return;
        }
        // 0 – 0.72: the pen traces the letters · 0.35 – 0.9: ink fills in · 0.72 – 1: the swash
        float trace = clamp(progress / 0.72f);
        float fill = clamp((progress - 0.35f) / 0.55f);
        float flick = clamp((progress - 0.72f) / 0.28f);

        if (fill > 0f) {
            ink.setAlpha(Math.round(255 * fill));
            canvas.drawPath(word, ink);
            ink.setAlpha(255);
        }
        float left = total * trace;
        boolean nibDrawn = false;
        pen.setAlpha(Math.round(255 * (1f - fill * 0.85f)));
        for (int i = 0; i < contours.size() && left > 0f; i++) {
            float len = lengths.get(i);
            float take = Math.min(len, left);
            piece.reset();
            contours.get(i).getSegment(0f, take, piece, true);
            canvas.drawPath(piece, pen);
            left -= take;
            if (left <= 0f && trace < 1f) {
                contours.get(i).getPosTan(take, pos, null);
                canvas.drawCircle(pos[0], pos[1], pen.getStrokeWidth() * 1.6f, nib);
                nibDrawn = true;
            }
        }
        pen.setAlpha(255);
        if (flick > 0f) {
            PathMeasure sm = new PathMeasure(swash, false);
            piece.reset();
            sm.getSegment(0f, sm.getLength() * flick, piece, true);
            swashPaint.setAlpha(200);
            canvas.drawPath(piece, swashPaint);
            if (!nibDrawn && flick < 1f) {
                sm.getPosTan(sm.getLength() * flick, pos, null);
                canvas.drawCircle(pos[0], pos[1], swashPaint.getStrokeWidth() * 1.2f, nib);
            }
        }
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : Math.min(1f, v);
    }
}
