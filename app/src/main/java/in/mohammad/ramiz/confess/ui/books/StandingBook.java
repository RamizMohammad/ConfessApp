package in.mohammad.ramiz.confess.ui.books;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

/**
 * A book that stands on something: its cover, the edges of its pages at the right, and what sticks out of it. A ribbon
 * hangs down as far as I've read; an amber slip says there's a new chapter.
 *
 * It's a little bigger than the cover: {@link #OVER} above it and {@link #PAGES} beside it, for one that is 100 wide.
 */
final class StandingBook extends FrameLayout {

    private static final float OVER = 11, PAGES = 5;

    final BookCoverView cover;
    private final View shade;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint();
    private final Path ribbon = new Path();
    private int wide, over, pages;
    private float read = -1;
    private boolean fresh, empty;
    private final Paint dim = new Paint(Paint.ANTI_ALIAS_FLAG);

    StandingBook(@NonNull Context c) {
        super(c);
        setWillNotDraw(false);
        setClipChildren(false);
        cover = new BookCoverView(c);
        cover.setOutlineAmbientShadowColor(0xFF000000);
        cover.setOutlineSpotShadowColor(0xFF000000);
        addView(cover);
        shade = new View(c);
        shade.setAlpha(0f);
        addView(shade);
    }

    /** How wide the cover is, in pixels, and how far it stands off what's behind it. */
    void size(int px, float height) {
        if (wide == px) return;
        wide = px;
        over = Math.round(px * OVER / 100);
        pages = Math.round(px * PAGES / 100);
        int tall = Math.round(px * 1.5f);
        cover.setElevation(height);
        shade.setElevation(height);
        for (View v : new View[]{cover, shade}) {
            LayoutParams lp = new LayoutParams(px, tall, android.view.Gravity.LEFT | android.view.Gravity.TOP);
            lp.topMargin = over;
            v.setLayoutParams(lp);
        }
        shade.setOutlineProvider(null);
        GradientDrawable black = new GradientDrawable();
        black.setColor(0xFF000000);
        black.setCornerRadius(px * .035f);
        shade.setBackground(black);
        paint.setShader(new LinearGradient(0, 0, px * .1f, 0, 0xFFF2B45E, 0xFFD9893A, Shader.TileMode.CLAMP));
        shapes();
        requestLayout();
    }

    /** 0 … 1 through the book; below 0 = no ribbon. */
    void setRead(float part) {
        if (read == part) return;
        read = part;
        shapes();
        invalidate();
    }

    void setFresh(boolean on) {
        if (fresh == on) return;
        fresh = on;
        invalidate();
    }

    /** Only the place of a book that isn't known yet. */
    void setEmpty(boolean on) {
        empty = on;
        cover.setVisibility(on ? INVISIBLE : VISIBLE);
        invalidate();
    }

    /** 0 = in the light … 1 = black. */
    void setShade(float dark) {
        shade.setAlpha(dark);
    }

    private void shapes() {
        ribbon.reset();
        if (read < 0 || wide == 0) return;
        // On the drawing's 138 wide cover: 13 wide, 9 over its top, 18 long and up to 150 more
        float k = wide / 138f, w = 13 * k, h = (18 + 150 * Math.min(1f, read)) * k, cut = 7 * k;
        ribbon.moveTo(0, 0);
        ribbon.lineTo(w, 0);
        ribbon.lineTo(w, h);
        ribbon.lineTo(w / 2, h - cut);
        ribbon.lineTo(0, h);
        ribbon.close();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        super.onMeasure(MeasureSpec.makeMeasureSpec(wide + pages, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(over + Math.round(wide * 1.5f), MeasureSpec.EXACTLY));
    }

    /** What's behind the cover. While the book is being opened (BookOpening) nothing of it is here. */
    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        if (empty && wide > 0) {
            dim.setShader(new LinearGradient(0, over, 0, getHeight(), 0xFF2B2430, 0xFF1F1A24, Shader.TileMode.CLAMP));
            c.drawRoundRect(0, over, wide, getHeight(), wide * .035f, wide * .035f, dim);
            return;
        }
        if (cover.getVisibility() != VISIBLE || wide == 0) return;
        float k = wide / 102f;
        if (fresh) {
            c.save();
            c.translate((102 - 16 - 12) * k, over - 11 * k);
            c.drawRoundRect(0, 0, 12 * k, 30 * k, 2 * k, 2 * k, paint);
            c.restore();
        }
        float step = Math.max(1f, k), x = wide - 2 * step, foot = getHeight() - 3 * k;
        line.setStyle(Paint.Style.FILL);
        for (int i = 0; x < wide + pages - step * .5f; i++, x += step) {
            line.setColor(i % 2 == 0 ? 0xFFEDE6DA : 0xFFBBAE98);
            c.drawRect(x, over + 3 * k, x + step, foot, line);
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        if (cover.getVisibility() != VISIBLE) return;
        super.dispatchDraw(c);
        if (read < 0) return;
        float k = wide / 138f;
        c.save();
        c.translate(119 * k, over - 9 * k);
        c.drawPath(ribbon, paint);
        c.restore();
    }
}
