package in.mohammad.ramiz.confess.ui.components;

import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.ui.theme.Recolor;

/**
 * A strip of paper at the bottom of the screen: what just happened, and one way to take it back.
 *
 *   ConfessToast.on(view).text(R.string.drafts_deleted).action(R.string.action_undo, this::restore).show();
 *
 * Plain Snackbars look the same (the theme styles them); this is for one with an action, its own
 * time, or something to do once it's gone unused ({@link #otherwise}: really delete it).
 */
public final class ConfessToast {

    /** Long enough to read and to reach Undo. */
    private static final int WITH_ACTION_MS = 5000;

    private final View anchor;
    @Nullable private View above;
    @NonNull private CharSequence text = "";
    @Nullable private CharSequence actionLabel;
    @Nullable private Runnable action, otherwise;
    private int ms;

    private ConfessToast(@NonNull View anchor) {
        this.anchor = anchor;
    }

    @NonNull
    public static ConfessToast on(@NonNull View anchor) {
        return new ConfessToast(anchor);
    }

    @NonNull
    public ConfessToast text(@StringRes int res) {
        text = anchor.getContext().getString(res);
        return this;
    }

    @NonNull
    public ConfessToast text(@NonNull CharSequence t) {
        text = t;
        return this;
    }

    @NonNull
    public ConfessToast action(@StringRes int label, @NonNull Runnable run) {
        actionLabel = anchor.getContext().getString(label);
        action = run;
        return this;
    }

    /** Runs when it goes away without its action being used. */
    @NonNull
    public ConfessToast otherwise(@Nullable Runnable run) {
        otherwise = run;
        return this;
    }

    /** Sits on top of this view (the bottom bar, a bar of buttons). */
    @NonNull
    public ConfessToast above(@Nullable View view) {
        above = view;
        return this;
    }

    @NonNull
    public ConfessToast forMs(int millis) {
        ms = millis;
        return this;
    }

    @NonNull
    public Snackbar show() {
        int time = ms > 0 ? ms : actionLabel != null ? WITH_ACTION_MS : Snackbar.LENGTH_SHORT;
        Snackbar bar = Snackbar.make(anchor, text, time);
        Drawable paper = ContextCompat.getDrawable(anchor.getContext(), R.drawable.bg_toast);
        if (paper != null) {
            paper = paper.mutate();
            Recolor.drawable(paper);
            bar.getView().setBackgroundTintList(null);
            bar.getView().setBackground(paper);
        }
        if (above != null) bar.setAnchorView(above);
        final boolean[] used = {false};
        if (actionLabel != null) {
            bar.setAction(actionLabel, v -> {
                used[0] = true;
                Haptics.tick(anchor.getContext());
                if (action != null) action.run();
            });
        }
        if (otherwise != null) {
            bar.addCallback(new Snackbar.Callback() {
                @Override public void onDismissed(Snackbar b, int event) {
                    if (!used[0]) otherwise.run();
                }
            });
        }
        bar.show();
        return bar;
    }
}
