package in.mohammad.ramiz.confess.ui.compose;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.widget.LinearLayout;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ItemMoodBinding;
import in.mohammad.ramiz.confess.ui.components.MoodColors;
import in.mohammad.ramiz.confess.ui.feed.Moods;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** The five moods beside each other: at most one is picked, and tapping it again takes it back. */
public final class MoodRow extends LinearLayout {

    interface Picked {
        /** @param key one of {@link Moods#KEYS}, or null when the picked one was tapped again */
        void mood(@Nullable String key);
    }

    private final ItemMoodBinding[] items = new ItemMoodBinding[Moods.KEYS.length];
    @Nullable private String now;
    @Nullable private Picked picked;

    public MoodRow(@NonNull Context c) {
        this(c, null);
    }

    public MoodRow(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setOrientation(HORIZONTAL);
        setBaselineAligned(false);
        setClipChildren(false);
        int side = Math.round(10 * getResources().getDisplayMetrics().density);
        setPadding(side, 0, side, 0);
        for (int i = 0; i < items.length; i++) {
            String key = Moods.KEYS[i];
            ItemMoodBinding b = items[i] = ItemMoodBinding.inflate(LayoutInflater.from(c), this, false);
            int colour = MoodColors.mood(c, key) | 0xFF000000;
            b.quiet.setBackground(disc(ColorUtils.setAlphaComponent(colour, 0x3D)));
            b.full.setBackground(ringed(c, colour));
            b.sign.setImageResource(sign(key));
            b.name.setText(Moods.label(key));
            b.mood.setContentDescription(getResources().getString(Moods.label(key)));
            b.mood.setOnClickListener(v -> {
                Haptics.tick(c);
                select(key.equals(now) ? null : key);
                if (picked != null) picked.mood(now);
            });
            addView(b.getRoot());
        }
    }

    void listen(@NonNull Picked to) {
        picked = to;
    }

    /** Show this one as picked (null = none), without telling the listener. */
    void select(@Nullable String key) {
        now = key;
        for (int i = 0; i < items.length; i++) {
            ItemMoodBinding b = items[i];
            boolean on = Moods.KEYS[i].equals(key);
            if (b.mood.isSelected() == on) continue;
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

    /** The picture of a mood, here and on Home. */
    @DrawableRes
    public static int sign(@NonNull String key) {
        switch (key) {
            case "advice": return R.drawable.ic_mood_advice;
            case "listen": return R.drawable.ic_mood_listen;
            case "happy": return R.drawable.ic_mood_happy;
            case "heartbreak": return R.drawable.ic_mood_heartbreak;
            default: return R.drawable.ic_mood_vent;
        }
    }

    @NonNull
    static GradientDrawable disc(int colour) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(colour);
        return d;
    }

    /** The full disc, a little air, and a ring in the same colour. */
    @NonNull
    static Drawable ringed(@NonNull Context c, int colour) {
        float dp = c.getResources().getDisplayMetrics().density;
        GradientDrawable ring = disc(Color.TRANSPARENT);
        ring.setStroke(Math.round(1.5f * dp), colour);
        LayerDrawable both = new LayerDrawable(new Drawable[]{ring, disc(colour)});
        int in = Math.round(4 * dp);
        both.setLayerInset(1, in, in, in, in);
        return both;
    }
}
