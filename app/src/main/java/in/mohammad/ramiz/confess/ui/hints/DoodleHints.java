package in.mohammad.ramiz.confess.ui.hints;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import in.mohammad.ramiz.confess.BuildConfig;

/**
 * "What's new", shown where it lives: the first time someone opens a screen after an update, the
 * new things on it get a hand-drawn ring, a curly arrow and a handwritten note, right on the real
 * screen (like the coach marks in Swiggy or Zomato). No text page.
 *
 * Each {@link Hint} says which version it arrived in ({@code since} = versionCode). A hint shows to
 * someone who updated from an older version (or a new install: all of them), once, and only if its
 * thing is on screen right then (otherwise it waits for a later visit).
 *
 * Adding one for a new feature: {@code new Hint("unique_id", <versionCode>, () -> view, R.string.x)}
 * in that screen's {@code show(...)} call. That's all: it appears for updaters, once.
 */
public final class DoodleHints {

    /** One thing to point at. */
    public static final class Hint {
        final String id;
        final int since;
        @Nullable final Target target;          // null = the swipe-right gesture
        @StringRes final int words;
        boolean round;

        public Hint(@NonNull String id, int since, @Nullable Target target, @StringRes int words) {
            this.id = id;
            this.since = since;
            this.target = target;
            this.words = words;
        }

        /** Ring it as a circle (icons, avatars). */
        @NonNull
        public Hint round() {
            round = true;
            return this;
        }
    }

    /** Told when hints go up and come down (e.g. a story pauses its timer meanwhile). */
    public interface Showing {
        void onShowing(boolean showing);
    }

    /** The view to point at, looked up when it's its turn (it may not exist yet). */
    public interface Target {
        @Nullable View get();
    }

    private static final String PREFS = "doodle_hints";
    private static final String K_LAST_RUN = "last_run";
    private static final String K_FROM = "updated_from";
    private static final String K_SEEN = "seen";
    private static final String TAG = "doodle_hints_overlay";

    private DoodleHints() { }

    /** ConfessApp.onCreate: note which version this person updated from (once per version). */
    public static void init(@NonNull Context c) {
        SharedPreferences p = prefs(c);
        int current = BuildConfig.VERSION_CODE;
        int last = p.getInt(K_LAST_RUN, -1);
        if (last == current) return;
        int from;
        // An update: what arrived since their version. A new install (or reinstall): all of it,
        // since everything is new to them (there's no tour page any more).
        if (last >= 0) from = last;
        else from = 0;
        p.edit().putInt(K_LAST_RUN, current).putInt(K_FROM, from).apply();
    }

    /**
     * On a screen's resume: point at what's new there, one after another (tap to go on). Waits a
     * moment so the screen has settled, and never over another popup or a second time.
     */
    public static void show(@NonNull Activity a, @NonNull Hint... hints) {
        show(a, null, hints);
    }

    public static void show(@NonNull Activity a, @Nullable Showing showing, @NonNull Hint... hints) {
        if (a.isFinishing() || a.isDestroyed()) return;
        List<Hint> due = due(a, Arrays.asList(hints));
        if (due.isEmpty()) return;
        View root = a.getWindow().getDecorView();
        root.postDelayed(() -> start(a, due, 0, showing), 650);
    }

    @NonNull
    private static List<Hint> due(@NonNull Context c, @NonNull List<Hint> hints) {
        SharedPreferences p = prefs(c);
        int from = p.getInt(K_FROM, BuildConfig.VERSION_CODE);
        Set<String> seen = p.getStringSet(K_SEEN, new HashSet<>());
        List<Hint> out = new ArrayList<>();
        for (Hint h : hints) {
            if (h.since > from && h.since <= BuildConfig.VERSION_CODE && !seen.contains(h.id)) out.add(h);
        }
        return out;
    }

    private static void start(@NonNull Activity a, @NonNull List<Hint> due, int tries, @Nullable Showing showing) {
        if (a.isFinishing() || a.isDestroyed()) return;
        ViewGroup content = a.findViewById(android.R.id.content);
        if (content == null || content.findViewWithTag(TAG) != null) return;     // one at a time
        if (!a.hasWindowFocus()) {                                    // a popup or the tour is up: later
            if (tries < 10) content.postDelayed(() -> start(a, due, tries + 1, showing), 1200);
            return;
        }
        // Only what's on screen right now; the rest waits for another visit
        List<Hint> now = new ArrayList<>();
        for (Hint h : due) if (h.target == null || onScreen(h.target.get())) now.add(h);
        if (now.isEmpty()) return;

        OnBackPressedCallback[] back = new OnBackPressedCallback[1];
        int[] at = {0};
        DoodleHintView[] view = new DoodleHintView[1];
        Runnable close = () -> {
            View v = view[0];
            if (v == null || v.getParent() == null) return;
            if (back[0] != null) back[0].remove();
            if (showing != null) showing.onShowing(false);
            v.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            }).start();
        };
        view[0] = new DoodleHintView(a, new DoodleHintView.Listener() {
            @Override public void onNext() {
                at[0]++;
                while (at[0] < now.size() && now.get(at[0]).target != null && !onScreen(now.get(at[0]).target.get())) {
                    at[0]++;                                          // gone meanwhile: skip, keep for later
                }
                if (at[0] >= now.size()) close.run();
                else present(view[0], now.get(at[0]), at[0], now.size(), a);
            }
            @Override public void onSkip() {
                for (int i = at[0]; i < now.size(); i++) markSeen(a, now.get(i).id);   // skip = seen
                close.run();
            }
        });
        view[0].setTag(TAG);
        view[0].setAlpha(0f);
        content.addView(view[0], new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        view[0].setElevation(100f);
        view[0].animate().alpha(1f).setDuration(220).start();
        if (a instanceof ComponentActivity) {
            back[0] = new OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() {
                    view[0].performClick();
                }
            };
            ((ComponentActivity) a).getOnBackPressedDispatcher().addCallback(back[0]);
        }
        if (showing != null) showing.onShowing(true);
        present(view[0], now.get(0), 0, now.size(), a);
    }

    private static void present(@NonNull DoodleHintView v, @NonNull Hint h, int i, int n, @NonNull Activity a) {
        markSeen(a, h.id);                                            // once seen, never again
        RectF where = null;
        View t = h.target != null ? h.target.get() : null;
        if (t != null) {
            int[] tl = new int[2], vl = new int[2];
            t.getLocationInWindow(tl);
            v.getLocationInWindow(vl);
            float x = tl[0] - vl[0], y = tl[1] - vl[1];
            where = new RectF(x, y, x + t.getWidth() * t.getScaleX(), y + t.getHeight() * t.getScaleY());
        }
        v.show(where, h.round, a.getString(h.words), i, n);
    }

    private static boolean onScreen(@Nullable View v) {
        if (v == null || !v.isShown() || v.getWidth() == 0 || v.getHeight() == 0 || v.getAlpha() < 0.5f) return false;
        Rect r = new Rect();
        if (!v.getGlobalVisibleRect(r)) return false;
        return r.width() >= v.getWidth() * 0.8f && r.height() >= v.getHeight() * 0.8f;
    }

    private static void markSeen(@NonNull Context c, @NonNull String id) {
        SharedPreferences p = prefs(c);
        Set<String> seen = new HashSet<>(p.getStringSet(K_SEEN, new HashSet<>()));
        if (seen.add(id)) p.edit().putStringSet(K_SEEN, seen).apply();
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
