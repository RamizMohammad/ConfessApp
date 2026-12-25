package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Tabs as plain words, each with the same share of the width, and a line of light as wide as the word
 * under the current one that glides when it changes:
 *
 *   tabs.set(R.string.scope_everyone, R.string.scope_following);
 *   tabs.setListener(i -> …);      // the screen calls select(i, true) if the tab really changes
 */
public class LineTabs extends LinearLayout {

    public interface Listener {
        void onTab(int index);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final float thick;
    private int current;
    private float left, right;
    @Nullable private ValueAnimator glide;
    @Nullable private Listener listener;

    public LineTabs(@NonNull Context context) {
        this(context, null);
    }

    public LineTabs(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        thick = 3 * getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    public void set(@StringRes int... labels) {
        removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < labels.length; i++) {
            TextView t = new TextView(getContext());
            TextViewCompat.setTextAppearance(t, R.style.TextAppearance_Confess_Label);
            t.setText(labels[i]);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setClickable(true);
            t.setFocusable(true);
            t.setPadding(Math.round(8 * d), 0, Math.round(8 * d), 0);
            t.setBackgroundResource(R.drawable.bg_row_ripple);
            LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
            final int at = i;
            t.setOnClickListener(v -> {
                if (listener != null) listener.onTab(at);
            });
            t.setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override
                public void onInitializeAccessibilityNodeInfo(@NonNull View host, @NonNull AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setSelected(at == current);
                    info.setCollectionItemInfo(AccessibilityNodeInfo.CollectionItemInfo.obtain(0, 1, at, 1, false, at == current));
                }
            });
            addView(t, lp);
        }
        colour();
    }

    public int selected() {
        return current;
    }

    public void select(int index, boolean animate) {
        if (glide != null) glide.cancel();
        glide = null;
        boolean move = index != current;
        current = index;
        colour();
        View t = getChildAt(index);
        if (t == null || t.getWidth() == 0) return;                    // placed by the first layout
        if (!move || !animate || !Motion.enabled()) {
            place(start(t), end(t));
            return;
        }
        final float l0 = left, r0 = right, l1 = start(t), r1 = end(t);
        glide = ValueAnimator.ofFloat(0f, 1f);
        glide.setDuration(Motion.PAGE);
        glide.setInterpolator(Motion.arrive());
        glide.addUpdateListener(a -> {
            float k = (float) a.getAnimatedValue();
            place(l0 + (l1 - l0) * k, r0 + (r1 - r0) * k);
        });
        glide.start();
    }

    private void colour() {
        int on = ContextCompat.getColor(getContext(), R.color.text_primary);
        int off = ContextCompat.getColor(getContext(), R.color.text_secondary);
        for (int i = 0; i < getChildCount(); i++) {
            TextView t = (TextView) getChildAt(i);
            t.setTextColor(i == current ? on : off);
            t.setSelected(i == current);
        }
    }

    /** Where the word itself begins and ends inside its tab. */
    private static float start(@NonNull View tab) {
        return (tab.getLeft() + tab.getRight() - word(tab)) / 2f;
    }

    private static float end(@NonNull View tab) {
        return (tab.getLeft() + tab.getRight() + word(tab)) / 2f;
    }

    private static float word(@NonNull View tab) {
        TextView t = (TextView) tab;
        float room = t.getWidth() - t.getPaddingLeft() - t.getPaddingRight();
        return Math.min(room, t.getPaint().measureText(t.getText().toString()));
    }

    private void place(float l, float to) {
        left = l;
        right = to;
        if (to > l) paint.setShader(new LinearGradient(l, 0, to, 0, ContextCompat.getColor(getContext(), R.color.amber_light),
                ContextCompat.getColor(getContext(), R.color.ember), Shader.TileMode.CLAMP));
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int rr, int b) {
        super.onLayout(changed, l, t, rr, b);
        View v = getChildAt(current);
        if (v != null && (glide == null || !glide.isRunning())) place(start(v), end(v));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        if (right <= left) return;
        r.set(left, getHeight() - thick, right, getHeight());
        canvas.drawRoundRect(r, thick / 2, thick / 2, paint);
    }
}
