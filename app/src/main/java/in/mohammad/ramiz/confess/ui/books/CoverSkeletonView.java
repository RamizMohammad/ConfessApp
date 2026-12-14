package in.mohammad.ramiz.confess.ui.books;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;

/** A placeholder book while the shelf loads: BookCoverView's 2:3 shape, its corners, plain grey. */
public class CoverSkeletonView extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public CoverSkeletonView(Context context) {
        this(context, null);
    }

    public CoverSkeletonView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        fill.setColor(ContextCompat.getColor(context, R.color.surface_high));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, Math.round(w * 1.5f));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float r = getWidth() * 0.035f;
        rect.set(0, 0, getWidth(), getHeight());
        c.drawRoundRect(rect, r, r, fill);
    }
}
