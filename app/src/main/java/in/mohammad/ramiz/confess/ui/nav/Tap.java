package in.mohammad.ramiz.confess.ui.nav;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import java.lang.ref.WeakReference;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The last thing that was tapped. A page that opens can then start from it (its face, its button) without
 * every screen having to say what it was; {@link Row} lets the row glow once when you come back.
 * BaseActivity notes the taps.
 */
public final class Tap {

    /** Longer ago than this, whatever opens now didn't come from that tap. */
    private static final long FRESH_MS = 800;

    @NonNull private static WeakReference<Activity> where = new WeakReference<>(null);
    private static float lastX, lastY;
    private static long at;

    final Activity activity;
    /** On screen, in px. */
    final float x, y;
    /** What was pressed: the innermost thing under the finger that can be. */
    @NonNull final View target;

    private Tap(@NonNull Activity activity, float x, float y, @NonNull View target) {
        this.activity = activity;
        this.x = x;
        this.y = y;
        this.target = target;
    }

    public static void note(@NonNull Activity a, @NonNull MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return;
        if (where.get() != a) where = new WeakReference<>(a);
        lastX = e.getRawX();
        lastY = e.getRawY();
        at = SystemClock.uptimeMillis();
    }

    /** The tap on this screen that is opening something right now, if it was one. */
    @Nullable
    static Tap recent(@NonNull Context ctx) {
        Activity a = activity(ctx);
        if (a == null || a != where.get() || SystemClock.uptimeMillis() - at > FRESH_MS) return null;
        View content = a.findViewById(android.R.id.content);
        View hit = content == null ? null : pressed(content, lastX, lastY, new Rect(), new int[2]);
        return hit == null ? null : new Tap(a, lastX, lastY, hit);
    }

    /** The one picture of this kind that was tapped, or that is on the row that was tapped. */
    @Nullable
    static <V extends View> V only(@NonNull Context ctx, @NonNull Class<V> kind) {
        Tap t = recent(ctx);
        if (t == null) return null;
        if (kind.isInstance(t.target)) return kind.cast(t.target);
        // A whole card has a face on it too, but tapping its words isn't tapping the person
        if (kind == AuraAvatarView.class && t.target.getHeight() > dp(ctx, 132)) return null;
        View[] found = new View[1];
        return count(t.target, kind, found) == 1 ? kind.cast(found[0]) : null;
    }

    private static int count(@NonNull View v, @NonNull Class<?> kind, @NonNull View[] found) {
        if (v.getVisibility() != View.VISIBLE) return 0;
        if (kind.isInstance(v)) {
            found[0] = v;
            return 1;
        }
        int n = 0;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount() && n < 2; i++) n += count(g.getChildAt(i), kind, found);
        }
        return n;
    }

    @Nullable
    private static View pressed(@NonNull View v, float x, float y, @NonNull Rect seen, @NonNull int[] at) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f) return null;
        v.getLocationOnScreen(at);
        if (x < at[0] || y < at[1] || x >= at[0] + v.getWidth() || y >= at[1] + v.getHeight()) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View in = pressed(g.getChildAt(i), x, y, seen, at);
                if (in != null) return in;
            }
        }
        return v.isClickable() ? v : null;
    }

    // ── The row you came from ────────────────────────────────────────────────

    public static final class Row {
        private final WeakReference<View> row;
        private final int place;

        private Row(@NonNull View v) {
            row = new WeakReference<>(v);
            place = placeOf(v);
        }

        /** Back on this screen: the row you left from is still lit, and goes out once the page has settled. */
        public void glow() {
            View v = row.get();
            // The list changed while you were away: that row is someone else's now
            if (v == null || !Motion.enabled() || !v.isAttachedToWindow() || !v.isShown() || placeOf(v) != place) return;
            int in = Math.round(dp(v.getContext(), 4));
            GradientDrawable light = new GradientDrawable();
            light.setColor(ColorUtils.setAlphaComponent(ContextCompat.getColor(v.getContext(), R.color.amber), 46));
            light.setCornerRadius(dp(v.getContext(), 14));
            light.setBounds(in, in, v.getWidth() - in, v.getHeight() - in);
            v.getOverlay().add(light);
            ObjectAnimator out = ObjectAnimator.ofInt(light, "alpha", 255, 0);
            out.setStartDelay(420);
            out.setDuration(600);
            out.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(@NonNull Animator a) { v.getOverlay().remove(light); }
            });
            out.start();
        }

        private static int placeOf(@NonNull View v) {
            View c = v;
            while (c.getParent() instanceof View) {
                View up = (View) c.getParent();
                if (up instanceof RecyclerView) return ((RecyclerView) up).getChildAdapterPosition(c);
                c = up;
            }
            return -2;                                        // not in a list: always itself
        }
    }

    /** The tapped thing when it's a row of a list or a settings page (not a card, a button or an icon). */
    @Nullable
    public static Row row(@NonNull Activity a) {
        if (!Motion.enabled()) return null;
        Tap t = recent(a);
        if (t == null) return null;
        View v = t.target;
        boolean wide = v.getWidth() > 0.55f * a.getWindow().getDecorView().getWidth();
        return wide && v.getHeight() <= dp(a, 120) && !(v instanceof android.widget.Button) ? new Row(v) : null;
    }

    // ── Small helpers for this package ───────────────────────────────────────

    /** Most of it can be seen. */
    static boolean onScreen(@Nullable View v) {
        if (v == null || !v.isAttachedToWindow() || !v.isShown() || v.getWidth() == 0 || v.getHeight() == 0) return false;
        Rect seen = new Rect();
        return v.getGlobalVisibleRect(seen) && seen.width() >= 0.9f * v.getWidth() && seen.height() >= 0.9f * v.getHeight();
    }

    static float dp(@NonNull Context ctx, float v) {
        return v * ctx.getResources().getDisplayMetrics().density;
    }

    @Nullable
    static Activity activity(@Nullable Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }
}
