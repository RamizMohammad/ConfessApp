package in.mohammad.ramiz.confess.ui.components;

import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.List;

/**
 * A small menu for any screen, instead of the system PopupMenu: icon and name on each row, brick red
 * for what removes something. It grows out of its button ({@link MenuCard}).
 *
 *   PopMenu.at(anchor).item(R.drawable.ic_eye, R.string.desk_preview, this::preview)
 *           .danger(R.drawable.ic_trash, R.string.desk_delete, this::confirmDelete).show();
 */
public final class PopMenu {

    private static final class Item {
        @DrawableRes final int icon;
        @NonNull final CharSequence label;
        final boolean danger;
        @NonNull final Runnable run;
        /** A choice that's on now: amber, with a tick at its end. */
        boolean on;

        Item(int icon, @NonNull CharSequence label, boolean danger, @NonNull Runnable run) {
            this.icon = icon;
            this.label = label;
            this.danger = danger;
            this.run = run;
        }
    }

    private final View anchor;
    private final List<Item> items = new ArrayList<>();
    private boolean centered;

    private PopMenu(@NonNull View anchor) {
        this.anchor = anchor;
    }

    @NonNull
    public static PopMenu at(@NonNull View anchor) {
        return new PopMenu(anchor);
    }

    @NonNull
    public PopMenu item(@DrawableRes int icon, @StringRes int label, @NonNull Runnable run) {
        items.add(new Item(icon, anchor.getContext().getString(label), false, run));
        return this;
    }

    @NonNull
    public PopMenu danger(@DrawableRes int icon, @StringRes int label, @NonNull Runnable run) {
        items.add(new Item(icon, anchor.getContext().getString(label), true, run));
        return this;
    }

    /** One of several choices (a dropdown); on = the current one, shown amber with a tick. */
    @NonNull
    public PopMenu choice(@DrawableRes int icon, @StringRes int label, boolean on, @NonNull Runnable run) {
        Item it = new Item(icon, anchor.getContext().getString(label), false, run);
        it.on = on;
        items.add(it);
        return this;
    }

    /** Open centred under the anchor (a title dropdown) instead of right-aligned. */
    @NonNull
    public PopMenu centered() {
        centered = true;
        return this;
    }

    public void show() {
        MenuCard card = new MenuCard(anchor.getContext());
        for (Item it : items) card.row(it.icon, it.label, it.danger, it.on, it.run);
        card.show(anchor, centered);
    }
}
