package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupWindow;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ItemPopupRowBinding;
import in.mohammad.ramiz.confess.databinding.PopupPostMenuBinding;

/**
 * Our ⋯ popup for any screen (the card menu's look, {@code PostMenu}), instead of the system
 * PopupMenu: raised surface, icon · label rows, brick red for destructive ones; opens beside
 * the anchor, right-aligned, above it when there's no room below.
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

    /** The menus' raised surface, in the live theme's colours (popups aren't inflated, so it's done here). */
    @androidx.annotation.Nullable
    public static android.graphics.drawable.Drawable background(@NonNull Context ctx) {
        android.graphics.drawable.Drawable d = ContextCompat.getDrawable(ctx, R.drawable.bg_popup_menu);
        if (d == null) return null;
        d = d.mutate();
        in.mohammad.ramiz.confess.ui.theme.Recolor.drawable(d);
        return d;
    }

    public void show() {
        Context ctx = anchor.getContext();
        PopupPostMenuBinding b = PopupPostMenuBinding.inflate(LayoutInflater.from(ctx));
        PopupWindow window = new PopupWindow(b.getRoot(),
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setOutsideTouchable(true);
        window.setElevation(ctx.getResources().getDisplayMetrics().density * 12);
        window.setAnimationStyle(R.style.Animation_Confess_Popup);
        window.setBackgroundDrawable(background(ctx));
        for (Item it : items) {
            ItemPopupRowBinding r = ItemPopupRowBinding.inflate(LayoutInflater.from(ctx), b.rows, false);
            int c = ContextCompat.getColor(ctx, it.danger ? R.color.brick_text : it.on ? R.color.amber : R.color.text_primary);
            r.icon.setImageResource(it.icon);
            r.icon.setImageTintList(ColorStateList.valueOf(c));
            r.label.setText(it.label);
            r.label.setTextColor(c);
            if (it.on) {
                r.label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_check, 0);
                r.label.setCompoundDrawablePadding(Math.round(ctx.getResources().getDisplayMetrics().density * 16));
                r.label.setCompoundDrawableTintList(ColorStateList.valueOf(c));
            }
            r.getRoot().setContentDescription(it.label);
            r.getRoot().setOnClickListener(v -> {
                window.dismiss();
                it.run.run();
            });
            b.rows.addView(r.getRoot());
        }
        b.getRoot().measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = b.getRoot().getMeasuredWidth(), h = b.getRoot().getMeasuredHeight();
        Rect visible = new Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int[] loc = new int[2];
        anchor.getLocationOnScreen(loc);
        int gap = Math.round(ctx.getResources().getDisplayMetrics().density * 4);
        int x = centered ? (anchor.getWidth() - w) / 2 : anchor.getWidth() - w;
        boolean below = loc[1] + anchor.getHeight() + gap + h <= visible.bottom;
        int y = below ? gap : -(anchor.getHeight() + h + gap);
        Haptics.tick(ctx);
        window.showAsDropDown(anchor, x, y);
    }
}
