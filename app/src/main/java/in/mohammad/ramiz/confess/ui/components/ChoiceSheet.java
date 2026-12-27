package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.SheetChoiceBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Confess's own "pick one", on the card that rises from the bottom ({@link Pop}): a title, a line
 * about it, and rows easing in one after another. When one of them is the current value, an amber
 * mark slides to the one you tap and then the card leaves; a list of things to do closes at once.
 *
 *   ChoiceSheet.with(ctx).title(R.string.x)
 *           .option(R.drawable.ic_bell, "Phone's default", "Whatever your phone uses", true, () -> …)
 *           .show();
 *
 * Tapping an option picks it and closes the sheet — or, with {@link #confirm}, marks it and the
 * confirm button does the rest (report reasons: you choose, then send). {@link #onMark} hears
 * each mark in that mode (the sound library plays the sound you tapped).
 */
public final class ChoiceSheet {

    public interface Confirmed {
        void onConfirm(int index);
    }

    public interface Marked {
        void onMark(int index);
    }

    private static final class Option {
        @DrawableRes final int icon;
        @NonNull final CharSequence label;
        @Nullable final CharSequence sub;
        final boolean selected, danger;
        @Nullable final Runnable onPick;
        /** Something to do, not a value: it never gets the mark. */
        boolean command;

        Option(int icon, @NonNull CharSequence label, @Nullable CharSequence sub, boolean selected, boolean danger,
               @Nullable Runnable onPick) {
            this.icon = icon;
            this.label = label;
            this.sub = sub;
            this.selected = selected;
            this.danger = danger;
            this.onPick = onPick;
        }
    }

    private final Context ctx;
    @Nullable private CharSequence title, subtitle;
    private final List<Option> options = new ArrayList<>();
    @Nullable private CharSequence confirmLabel;
    private boolean confirmDanger;
    @Nullable private Confirmed confirmed;
    @Nullable private Runnable onDismiss;
    @Nullable private Marked onMark;

    private ChoiceSheet(@NonNull Context ctx) {
        this.ctx = ctx;
    }

    @NonNull
    public static ChoiceSheet with(@NonNull Context ctx) {
        return new ChoiceSheet(ctx);
    }

    @NonNull
    public ChoiceSheet title(@StringRes int res) {
        title = ctx.getString(res);
        return this;
    }

    @NonNull
    public ChoiceSheet title(@NonNull CharSequence text) {
        title = text;
        return this;
    }

    @NonNull
    public ChoiceSheet subtitle(@StringRes int res) {
        subtitle = ctx.getString(res);
        return this;
    }

    @NonNull
    public ChoiceSheet subtitle(@Nullable CharSequence text) {
        subtitle = text;
        return this;
    }

    /** An option (icon 0 = none). Picking it closes the sheet and runs {@code onPick}. */
    @NonNull
    public ChoiceSheet option(@DrawableRes int icon, @NonNull CharSequence label, @Nullable CharSequence sub,
                              boolean selected, @Nullable Runnable onPick) {
        options.add(new Option(icon, label, sub, selected, false, onPick));
        return this;
    }

    @NonNull
    public ChoiceSheet option(@DrawableRes int icon, @StringRes int label, @StringRes int sub, boolean selected,
                              @Nullable Runnable onPick) {
        return option(icon, ctx.getString(label), sub == 0 ? null : ctx.getString(sub), selected, onPick);
    }

    /** Something to do, under the values to pick from ("New chat"). */
    @NonNull
    public ChoiceSheet command(@DrawableRes int icon, @StringRes int label, @NonNull Runnable run) {
        Option o = new Option(icon, ctx.getString(label), null, false, false, run);
        o.command = true;
        options.add(o);
        return this;
    }

    /** A destructive option (brick red). */
    @NonNull
    public ChoiceSheet danger(@DrawableRes int icon, @NonNull CharSequence label, @Nullable CharSequence sub,
                              @Nullable Runnable onPick) {
        options.add(new Option(icon, label, sub, false, true, onPick));
        return this;
    }

    /** Choose first, then press this (it's enabled once something is chosen). */
    @NonNull
    public ChoiceSheet confirm(@StringRes int label, boolean danger, @NonNull Confirmed c) {
        confirmLabel = ctx.getString(label);
        confirmDanger = danger;
        confirmed = c;
        return this;
    }

    /** Confirm mode: called each time an option is marked (before confirming). */
    @NonNull
    public ChoiceSheet onMark(@Nullable Marked m) {
        onMark = m;
        return this;
    }

    @NonNull
    public ChoiceSheet onDismiss(@Nullable Runnable r) {
        onDismiss = r;
        return this;
    }

    @NonNull
    public Pop show() {
        SheetChoiceBinding s = SheetChoiceBinding.inflate(LayoutInflater.from(ctx));
        Pop pop = new Pop(ctx, s.getRoot()).onClosed(onDismiss);
        s.title.setText(title);
        if (title != null) androidx.core.view.ViewCompat.setAccessibilityPaneTitle(s.getRoot(), title);
        s.title.setVisibility(title == null || title.length() == 0 ? View.GONE : View.VISIBLE);
        if (subtitle != null) {
            s.subtitle.setVisibility(View.VISIBLE);
            s.subtitle.setText(subtitle);
        }
        int now = -1;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            s.options.add(o.icon, o.label, o.sub, o.danger);
            if (o.selected) now = i;
        }
        if (now >= 0) s.options.pick(now);
        boolean choosing = now >= 0;                          // picking a value, not running a command
        s.options.onTap(index -> {
            if (!pop.isShowing()) return;
            if (confirmed != null) {                          // choose, then press the button
                Haptics.tick(ctx);
                s.options.pick(index);
                s.confirm.setEnabled(true);
                if (onMark != null) onMark.onMark(index);
                return;
            }
            Haptics.click(ctx);
            Option o = options.get(index);
            if (!choosing || o.command || o.danger) {
                pop.dismiss();
                if (o.onPick != null) o.onPick.run();
                return;
            }
            boolean moves = s.options.picked() != index && Motion.enabled();
            s.options.pick(index);
            s.options.onTap(null);
            s.options.postDelayed(() -> {                     // let the mark land before it closes
                pop.dismiss();
                if (o.onPick != null) o.onPick.run();
            }, moves ? 280 : 60);
        });
        if (confirmed != null) {
            s.buttons.setVisibility(View.VISIBLE);
            s.confirm.setText(confirmLabel);
            s.confirm.setEnabled(now >= 0);
            if (confirmDanger) {
                s.confirm.setBackgroundResource(R.drawable.bg_button_delete);
                s.confirm.setTextColor(ContextCompat.getColorStateList(ctx, R.color.sl_button_delete_text));
            }
            s.confirm.setOnClickListener(v -> {
                if (s.options.picked() < 0 || !pop.isShowing()) return;
                Haptics.click(ctx);
                pop.dismiss();
                confirmed.onConfirm(s.options.picked());
            });
        }
        s.cancel.setOnClickListener(v -> pop.dismiss());
        pop.show(null, false);
        s.options.rise();
        return pop;
    }
}
