package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;

/**
 * A wheel to turn: five lines high, the middle one is the choice. Lines further away are smaller and
 * fainter. Tapping a line brings it to the middle. A screen reader hears one control that goes up and down.
 */
public class WheelView extends RecyclerView {

    public interface OnPick {
        /** The wheel rests on {@code index}; {@code byHand} when a person turned it there. */
        void picked(int index, boolean byHand);
    }

    private static final int LINES = 5;

    private final List<String> items = new ArrayList<>();
    private final LinearLayoutManager lines;
    private final int line;
    private int at;
    private boolean byHand;
    @Nullable private OnPick onPick;
    private CharSequence label = "";

    public WheelView(@NonNull Context c) {
        this(c, null);
    }

    public WheelView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        line = Math.round(44 * getResources().getDisplayMetrics().density);
        lines = new LinearLayoutManager(c);
        setLayoutManager(lines);
        setClipToPadding(false);
        setPadding(0, line * (LINES / 2), 0, line * (LINES / 2));
        setOverScrollMode(OVER_SCROLL_NEVER);
        setItemAnimator(null);
        setHasFixedSize(true);
        setNestedScrollingEnabled(false);
        setFocusable(true);
        setAdapter(new Lines());
        new LinearSnapHelper().attachToRecyclerView(this);
        addOnScrollListener(new OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView v, int dx, int dy) {
                look();
                int now = middle();
                if (now != at && now >= 0) {
                    at = now;
                    if (byHand) Haptics.tick(getContext());
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView v, int state) {
                if (state == SCROLL_STATE_DRAGGING) byHand = true;
                if (state == SCROLL_STATE_IDLE) rest();
            }
        });
    }

    public void setup(@NonNull CharSequence what, @NonNull List<String> all, int first, @NonNull OnPick to) {
        label = what;
        items.clear();
        items.addAll(all);
        onPick = to;
        at = first;
        //noinspection DataFlowIssue
        getAdapter().notifyDataSetChanged();
        lines.scrollToPositionWithOffset(first, 0);
        post(this::look);
        say();
    }

    public int picked() {
        return at;
    }

    /** Turn it to {@code index} (by itself: not as if someone had). */
    public void turnTo(int index) {
        if (index == at || index < 0 || index >= items.size()) return;
        smoothScrollBy(0, (index - at) * line);
    }

    private void rest() {
        look();
        int now = middle();
        if (now >= 0) at = now;
        boolean hand = byHand;
        byHand = false;
        say();
        if (onPick != null) onPick.picked(at, hand);
    }

    private int middle() {
        View v = findChildViewUnder(getWidth() / 2f, getHeight() / 2f);
        return v == null ? -1 : getChildAdapterPosition(v);
    }

    /** Each line by how far it is from the middle. */
    private void look() {
        float mid = getHeight() / 2f;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            float off = Math.min(2.4f, Math.abs((v.getTop() + v.getBottom()) / 2f - mid) / line);
            v.setAlpha(off < 1f ? 1f - .5f * off : Math.max(.12f, .5f - .28f * (off - 1f)));
            float s = 1f - .11f * Math.min(2f, off);
            v.setScaleX(s);
            v.setScaleY(s);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        look();
    }

    /** Turning a wheel never scrolls the page under it. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        return super.dispatchTouchEvent(e);
    }

    // ── For a screen reader ──────────────────────────────────────────────────

    private void say() {
        if (at >= 0 && at < items.size()) setContentDescription(label + ", " + items.get(at));
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        if (at < items.size() - 1) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (at > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override
    public boolean performAccessibilityAction(int action, @Nullable Bundle args) {
        int by = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0;
        if (by == 0) return super.performAccessibilityAction(action, args);
        int to = at + by;
        if (to < 0 || to >= items.size()) return false;
        at = to;
        lines.scrollToPositionWithOffset(to, 0);
        post(this::look);
        say();
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED);
        if (onPick != null) onPick.picked(at, true);
        return true;
    }

    private final class Lines extends Adapter<ViewHolder> {

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            TextView t = new TextView(parent.getContext());
            t.setTextAppearance(R.style.TextAppearance_Confess_Section);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            t.setTextColor(androidx.core.content.ContextCompat.getColor(parent.getContext(), R.color.text_primary));
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            t.setLayoutParams(new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, line));
            ViewHolder h = new ViewHolder(t) { };
            t.setOnClickListener(v -> {
                int to = h.getBindingAdapterPosition();
                if (to == NO_POSITION || to == at) return;
                byHand = true;
                smoothScrollBy(0, (to - at) * line);
            });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder h, int i) {
            ((TextView) h.itemView).setText(items.get(i));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
