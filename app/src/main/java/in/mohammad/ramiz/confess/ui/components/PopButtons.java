package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A dialog's two answers. Side by side in equal halves (the main one at the end); when either name
 * is too long for half the card (another language, big text) they go under each other instead, the
 * main one on top. First child = the quiet answer, second = the main one.
 */
public final class PopButtons extends ViewGroup {

    private final int gap;
    private boolean stacked;

    public PopButtons(@NonNull Context ctx, @Nullable AttributeSet attrs) {
        super(ctx, attrs);
        gap = Math.round(10 * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int shown = 0, widest = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            shown++;
            c.measure(free, free);
            widest = Math.max(widest, c.getMeasuredWidth());
        }
        int half = (w - gap) / 2;
        stacked = shown > 1 && widest > half;
        int each = MeasureSpec.makeMeasureSpec(shown > 1 && !stacked ? half : w, MeasureSpec.EXACTLY);
        int tall = 0, total = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            c.measure(each, free);
            tall = Math.max(tall, c.getMeasuredHeight());
            total += c.getMeasuredHeight();
        }
        if (stacked) {
            setMeasuredDimension(w, total + gap * (shown - 1));
            return;
        }
        for (int i = 0; i < getChildCount(); i++) {         // the same height for both
            View c = getChildAt(i);
            if (c.getVisibility() != GONE) c.measure(each, MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(w, tall);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        if (stacked) {
            int y = 0;
            for (int i = getChildCount() - 1; i >= 0; i--) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                c.layout(0, y, w, y + c.getMeasuredHeight());
                y += c.getMeasuredHeight() + gap;
            }
            return;
        }
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int x = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            int cw = c.getMeasuredWidth();
            int left = rtl ? w - x - cw : x;
            c.layout(left, 0, left + cw, c.getMeasuredHeight());
            x += cw + gap;
        }
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
}
