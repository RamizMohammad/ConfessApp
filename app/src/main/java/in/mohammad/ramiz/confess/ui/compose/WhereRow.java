package in.mohammad.ramiz.confess.ui.compose;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ItemMoodBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** Where the words go: to everyone, later, to one stranger, or nowhere. One is always picked. Looks like {@link MoodRow}. */
public final class WhereRow extends LinearLayout {

    static final int EVERYONE = 0, LATER = 1, STRANGER = 2, ME = 3;
    private static final int[] NAMES = {R.string.where_everyone, R.string.where_later, R.string.where_stranger, R.string.where_me};
    private static final int[] SIGNS = {R.drawable.ic_globe, R.drawable.ic_clock, R.drawable.ic_mail_open, R.drawable.ic_lock};
    private static final int[] COLOURS = {0xFFD98A3C, 0xFF8F7BD0, 0xFF6FA57A, 0xFFC96F62};

    interface Picked {
        void where(int now);
    }

    private final ItemMoodBinding[] items = new ItemMoodBinding[NAMES.length];
    private int now = -1;
    @Nullable private Picked picked;

    public WhereRow(@NonNull Context c) {
        this(c, null);
    }

    public WhereRow(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setOrientation(HORIZONTAL);
        setBaselineAligned(false);
        setClipChildren(false);
        int side = Math.round(16 * getResources().getDisplayMetrics().density);
        setPadding(side, 0, side, 0);
        for (int i = 0; i < items.length; i++) {
            int one = i;
            ItemMoodBinding b = items[i] = ItemMoodBinding.inflate(LayoutInflater.from(c), this, false);
            b.quiet.setBackground(MoodRow.disc(ColorUtils.setAlphaComponent(COLOURS[i], 0x3D)));
            b.full.setBackground(MoodRow.ringed(c, COLOURS[i]));
            b.sign.setImageResource(SIGNS[i]);
            b.name.setText(NAMES[i]);
            b.mood.setContentDescription(c.getString(NAMES[i]));
            b.mood.setOnClickListener(v -> {
                if (one == now) return;
                Haptics.tick(c);
                select(one);
                if (picked != null) picked.where(one);
            });
            addView(b.getRoot());
        }
        select(EVERYONE);
    }

    void listen(@NonNull Picked to) {
        picked = to;
    }

    /** Show this one as picked, without telling the listener. */
    void select(int where) {
        now = where;
        for (int i = 0; i < items.length; i++) {
            ItemMoodBinding b = items[i];
            boolean on = i == where;
            if (b.mood.isSelected() == on && b.full.getAlpha() == (on ? 1f : 0f)) continue;
            b.mood.setSelected(on);
            b.name.setTextColor(ContextCompat.getColor(getContext(), on ? R.color.text_primary : R.color.dock_off));
            b.full.animate().cancel();
            b.disc.animate().cancel();
            b.disc.setScaleX(1f);
            b.disc.setScaleY(1f);
            if (!Motion.enabled() || !isLaidOut()) {
                b.full.setAlpha(on ? 1f : 0f);
                continue;
            }
            b.full.animate().alpha(on ? 1f : 0f).setDuration(180).start();
            if (!on) continue;
            b.disc.setScaleX(.86f);
            b.disc.setScaleY(.86f);
            b.disc.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Motion.SPRING).start();
        }
    }

    @Override
    public void setEnabled(boolean on) {
        super.setEnabled(on);
        for (ItemMoodBinding b : items) if (b != null) b.mood.setEnabled(on);
    }
}
