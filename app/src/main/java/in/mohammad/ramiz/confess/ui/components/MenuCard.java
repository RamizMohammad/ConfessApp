package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StyleRes;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ItemPopupRowBinding;
import in.mohammad.ramiz.confess.databinding.PopupPostMenuBinding;
import in.mohammad.ramiz.confess.ui.theme.Recolor;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The small menu behind {@link PopMenu} and the cards' menu (PostMenu): it grows out of the button
 * that opened it, from whichever corner is nearest, its rows drop in one after another, and the
 * page behind goes a little darker. Rows that remove something are brick red, under a line of their own.
 */
public final class MenuCard {

    private final Context ctx;
    private final PopupPostMenuBinding b;
    private final PopupWindow window;
    private boolean lined;

    public MenuCard(@NonNull Context ctx) {
        this.ctx = ctx;
        b = PopupPostMenuBinding.inflate(LayoutInflater.from(ctx));
        window = new PopupWindow(b.getRoot(), ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setOutsideTouchable(true);
        window.setElevation(dp(14));
        Drawable bg = ContextCompat.getDrawable(ctx, R.drawable.bg_popup_menu);
        if (bg != null && ThemeTokens.recolouring()) Recolor.drawable(bg.mutate());
        window.setBackgroundDrawable(bg);                     // its shape is the shadow's
    }

    /** @param on the current one of several: amber, with a tick */
    @NonNull
    public MenuCard row(@DrawableRes int icon, @NonNull CharSequence label, boolean danger, boolean on, @NonNull Runnable run) {
        return row(icon, 0, label, danger, on, run);
    }

    /** @param tint a colour of its own for the picture (a mood); 0 = the words' */
    @NonNull
    public MenuCard row(@DrawableRes int icon, @ColorInt int tint, @NonNull CharSequence label, boolean danger, boolean on, @NonNull Runnable run) {
        if (danger && !lined && b.rows.getChildCount() > 0) line();
        ItemPopupRowBinding r = ItemPopupRowBinding.inflate(LayoutInflater.from(ctx), b.rows, false);
        ColorStateList c = ColorStateList.valueOf(ContextCompat.getColor(ctx,
                danger ? R.color.brick_text : on ? R.color.amber : R.color.text_primary));
        r.icon.setImageResource(icon);
        r.icon.setImageTintList(tint == 0 ? c : ColorStateList.valueOf(tint));
        r.label.setText(label);
        r.label.setTextColor(c);
        if (on) {
            r.label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.ic_check, 0);
            r.label.setCompoundDrawablePadding(dp(16));
            r.label.setCompoundDrawableTintList(c);
        }
        r.getRoot().setContentDescription(label);
        r.getRoot().setSelected(on);
        r.getRoot().setOnClickListener(v -> {
            if (!window.isShowing()) return;
            window.dismiss();
            run.run();
        });
        b.rows.addView(r.getRoot());
        return this;
    }

    private void line() {
        lined = true;
        View l = new View(ctx);
        l.setBackgroundColor(0x1AFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(dp(19), dp(6), dp(19), dp(6));
        b.rows.addView(l, lp);
    }

    /** @param middle centred under the button (a title's dropdown) instead of lined up with its end */
    public void show(@NonNull View anchor, boolean middle) {
        if (b.rows.getChildCount() == 0 || !anchor.isAttachedToWindow()) return;
        b.getRoot().measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int w = b.getRoot().getMeasuredWidth(), h = b.getRoot().getMeasuredHeight();
        int gap = dp(4);
        boolean below = below(anchor, h + gap);
        int x = middle ? (anchor.getWidth() - w) / 2 : anchor.getWidth() - w;
        window.setAnimationStyle(style(below, middle));
        Haptics.tick(ctx);
        window.showAsDropDown(anchor, x, below ? gap : -(anchor.getHeight() + h + gap));
        dim(window, 0.34f);
        if (!Motion.enabled()) return;
        for (int i = 0; i < b.rows.getChildCount(); i++) {
            View r = b.rows.getChildAt(i);
            r.setAlpha(0f);
            r.setTranslationY(dp(below ? -6 : 6));
            r.animate().alpha(1f).translationY(0f).setStartDelay(30L * (below ? i + 1 : b.rows.getChildCount() - i))
                    .setDuration(200).setInterpolator(Motion.ARRIVE).start();
        }
    }

    // ── Shared with the reactions bar and the @ list ──────────────────────

    static boolean below(@NonNull View anchor, int needed) {
        Rect visible = new Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        return at[1] + anchor.getHeight() + needed <= visible.bottom;
    }

    @StyleRes
    private static int style(boolean below, boolean middle) {
        if (middle) return below ? R.style.Animation_Confess_Menu_TopMiddle : R.style.Animation_Confess_Menu_BottomMiddle;
        return below ? R.style.Animation_Confess_Menu_TopEnd : R.style.Animation_Confess_Menu_BottomEnd;
    }

    /** Darkens the page behind an open popup window. Call right after showing it. */
    public static void dim(@NonNull PopupWindow w, float amount) {
        View root = w.getContentView() == null ? null : w.getContentView().getRootView();
        if (root == null || !(root.getLayoutParams() instanceof WindowManager.LayoutParams)) return;
        WindowManager.LayoutParams lp = (WindowManager.LayoutParams) root.getLayoutParams();
        lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
        lp.dimAmount = amount;
        WindowManager wm = (WindowManager) root.getContext().getSystemService(Context.WINDOW_SERVICE);
        if (wm != null && root.isAttachedToWindow()) wm.updateViewLayout(root, lp);
    }

    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
