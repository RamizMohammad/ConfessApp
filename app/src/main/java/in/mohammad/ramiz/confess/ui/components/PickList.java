package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.ItemChoiceOptionBinding;
import in.mohammad.ramiz.confess.databinding.ViewPickListBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** Rows to pick one from: an amber mark slides to the one you tap. Used by {@link ChoiceSheet} and the report sheet. */
public final class PickList extends FrameLayout {

    public interface OnTap {
        void tapped(int index);
    }

    private final ViewPickListBinding v;
    private final List<ItemChoiceOptionBinding> rows = new ArrayList<>();
    private final List<Boolean> dangers = new ArrayList<>();
    private int picked = -1;
    private boolean sliding, easing;
    @Nullable private OnTap onTap;

    public PickList(@NonNull Context ctx, @Nullable AttributeSet attrs) {
        super(ctx, attrs);
        v = ViewPickListBinding.inflate(LayoutInflater.from(ctx), this);
    }

    public void onTap(@Nullable OnTap t) {
        onTap = t;
    }

    public int picked() {
        return picked;
    }

    /** @param icon 0 = none */
    public void add(@DrawableRes int icon, @NonNull CharSequence label, @Nullable CharSequence sub, boolean danger) {
        ItemChoiceOptionBinding r = ItemChoiceOptionBinding.inflate(LayoutInflater.from(getContext()), v.pickRows, false);
        r.label.setText(label);
        if (sub != null && sub.length() > 0) {
            r.sub.setVisibility(VISIBLE);
            r.sub.setText(sub);
        }
        if (icon != 0) r.icon.setImageResource(icon);
        else r.icon.setVisibility(GONE);
        if (danger) {
            int brick = ContextCompat.getColor(getContext(), R.color.brick_text);
            r.label.setTextColor(brick);
            r.icon.setImageTintList(ColorStateList.valueOf(brick));
        }
        r.row.setContentDescription(r.sub.getVisibility() == VISIBLE ? label + ". " + sub : label);
        int index = rows.size();
        r.row.setOnClickListener(x -> {
            if (onTap != null) onTap.tapped(index);
        });
        rows.add(r);
        dangers.add(danger);
        v.pickRows.addView(r.getRoot());
    }

    /** The rows ease in one after another, then the mark. */
    public void rise() {
        Motion.rise(v.pickRows);
        if (picked < 0 || !Motion.enabled()) return;
        easing = true;
        v.pickMark.setAlpha(0f);
        v.pickMark.animate().alpha(1f).setStartDelay(160).setDuration(200).start();
    }

    /** Puts the mark on a row; it slides there when it was already on another one. */
    public void pick(int index) {
        if (index < 0 || index >= rows.size() || index == picked) return;
        int before = picked;
        picked = index;
        int amber = ContextCompat.getColor(getContext(), R.color.amber);
        int plain = ContextCompat.getColor(getContext(), R.color.text_secondary);
        for (int i = 0; i < rows.size(); i++) {
            ItemChoiceOptionBinding r = rows.get(i);
            boolean on = i == index;
            r.row.setSelected(on);
            if (!dangers.get(i)) r.icon.setImageTintList(ColorStateList.valueOf(on ? amber : plain));
            r.check.setVisibility(on ? VISIBLE : INVISIBLE);
            if (on && isLaidOut() && Motion.enabled()) {
                r.check.setScaleX(0.4f);
                r.check.setScaleY(0.4f);
                r.check.animate().scaleX(1f).scaleY(1f).setStartDelay(80).setDuration(200)
                        .setInterpolator(Motion.SPRING).start();
            }
        }
        if (!isLaidOut()) return;                             // onLayout puts it in place
        View to = rows.get(index).row;
        v.pickMark.animate().cancel();
        v.pickMark.animate().setStartDelay(0);
        sliding = false;
        if (before < 0 || !Motion.enabled()) {
            put();
            if (before < 0 && Motion.enabled()) v.pickMark.animate().alpha(1f).setDuration(120).start();
            else v.pickMark.setAlpha(1f);
            return;
        }
        v.pickMark.layout(0, 0, getWidth(), to.getHeight());
        v.pickMark.setAlpha(1f);
        sliding = true;
        v.pickMark.animate().translationY(v.pickRows.getTop() + to.getTop()).setDuration(260)
                .setInterpolator(Motion.SPRING).withEndAction(() -> sliding = false).start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (picked >= 0 && !sliding) {
            boolean first = v.pickMark.getAlpha() == 0f && v.pickMark.getHeight() == 0;
            put();
            if (first && !easing) v.pickMark.setAlpha(1f);
        } else if (picked >= 0) {
            v.pickMark.layout(0, 0, getWidth(), rows.get(picked).row.getHeight());
        }
    }

    private void put() {
        View to = rows.get(picked).row;
        v.pickMark.layout(0, 0, getWidth(), to.getHeight());
        v.pickMark.setTranslationY(v.pickRows.getTop() + to.getTop());
    }
}
