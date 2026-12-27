package in.mohammad.ramiz.confess.ui.components;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.TextViewCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.util.Motion;

/** A short word on a slip of paper with a tick (or another small picture), dropping in at the top of the screen for a moment. */
public final class PaperToast {

    private static final long STAYS_MS = 2800;

    private PaperToast() { }

    public static void show(@NonNull Activity host, @StringRes int text) {
        show(host, text, R.drawable.ic_check, STAYS_MS);
    }

    /** One is on screen now. */
    public static boolean showing(@NonNull Activity host) {
        return host.findViewById(R.id.paper_toast) != null;
    }

    /** @param stays how long it can be read, in ms (a tap closes it sooner) */
    public static void show(@NonNull Activity host, @StringRes int text, @DrawableRes int icon, long stays) {
        FrameLayout root = host.findViewById(android.R.id.content);
        if (root != null) show(root, host.getText(text), icon, 260, stays);
    }

    /** @param root a whole window: a page's content, or a dialog's window */
    static void show(@NonNull FrameLayout root, @NonNull CharSequence text, @DrawableRes int icon, long wait, long stays) {
        Context host = root.getContext();
        View old = root.findViewById(R.id.paper_toast);
        if (old != null && old.getParent() instanceof ViewGroup) ((ViewGroup) old.getParent()).removeView(old);

        float dp = root.getResources().getDisplayMetrics().density;
        TextView t = new TextView(host);
        t.setId(R.id.paper_toast);
        t.setText(text);
        t.setTextAppearance(R.style.TextAppearance_Confess_Section);
        t.setTextColor(ContextCompat.getColor(host, R.color.paper_ink));
        t.setBackgroundResource(R.drawable.bg_toast_paper);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Math.round(48 * dp));
        t.setPadding(Math.round(18 * dp), Math.round(10 * dp), Math.round(22 * dp), Math.round(10 * dp));
        t.setElevation(10 * dp);
        Drawable tick = ContextCompat.getDrawable(host, icon);
        if (tick != null) {
            int s = Math.round(20 * dp);
            tick = tick.mutate();
            tick.setBounds(0, 0, s, s);
            t.setCompoundDrawablesRelative(tick, null, null, null);
            t.setCompoundDrawablePadding(Math.round(10 * dp));
            TextViewCompat.setCompoundDrawableTintList(t,
                    ColorStateList.valueOf(ContextCompat.getColor(host, R.color.amber_ink)));
        }
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(root);
        int top = insets == null ? 0 : insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = top + Math.round(8 * dp);
        lp.leftMargin = lp.rightMargin = Math.round(20 * dp);
        root.addView(t, lp);

        t.setOnClickListener(v -> leave(root, t));
        if (Motion.enabled()) {
            t.setAlpha(0f);
            t.setTranslationY(-28 * dp);
            t.animate().alpha(1f).translationY(0f).setStartDelay(wait).setDuration(320)
                    .setInterpolator(Motion.ARRIVE).start();
        }
        t.postDelayed(() -> leave(root, t), stays);
    }

    private static void leave(@NonNull ViewGroup root, @NonNull View t) {
        if (t.getParent() != root) return;
        t.animate().alpha(0f).translationY(-20 * t.getResources().getDisplayMetrics().density)
                .setStartDelay(0).setDuration(220).withEndAction(() -> root.removeView(t)).start();
    }
}
