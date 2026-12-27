package in.mohammad.ramiz.confess.ui.nav;

import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.Transition;
import android.transition.TransitionListenerAdapter;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.animation.Interpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.app.SharedElementCallback;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.ui.books.BookCoverView;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.stories.StoryViewerActivity;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The same person or book, closer: the face (or the cover) you tapped travels to its place on the page that
 * opens, and back when you leave; the old page is covered quickly and the new one fades in around it.
 *
 * {@link #pack} on the way out (Nav), {@link #land} in the page's onCreate. What was tapped is handed over
 * ({@link Carried}), so the page can show it before anything has loaded. While it moves, the picture is
 * only drawn bigger or smaller, never made again ({@code hold}).
 */
public final class Travel {

    /** Where it lands. Asked again and again until it's there. */
    public interface Target {
        @Nullable View view();
    }

    public static final class Carried {
        /** A face: its value, and the picture as it was on screen (null = none ready). */
        @Nullable public String avatar;
        @Nullable public Bitmap still;
        /** A book's cover. */
        @Nullable public BookCoverView cover;
        /** What else moves: the moment the picture sets off, and the moment it goes back. */
        @Nullable public Runnable onGo, onBack;
    }

    private static final String EXTRA = "travels", NAME = "travels";
    private static final long IN_MS = 380, BACK_MS = 300;
    /** The page has this long to show the place it lands in; after that it just fades in. */
    private static final long WAIT_MS = 320;

    @Nullable private static Carried next;

    private final AppCompatActivity page;
    private final Target target;
    @NonNull public final Carried carried;
    @Nullable private View landed;

    private Travel(@NonNull AppCompatActivity page, @NonNull Target target, @NonNull Carried carried) {
        this.page = page;
        this.target = target;
        this.carried = carried;
    }

    // ── Leaving ──────────────────────────────────────────────────────────────

    /** @return the options to start {@code page} with, or null: open it the usual way */
    @Nullable
    public static ActivityOptionsCompat pack(@NonNull Context ctx, @Nullable View v, @NonNull Intent page) {
        next = null;
        Activity a = Tap.activity(ctx);
        if (a == null || a.isFinishing() || a instanceof StoryViewerActivity || !Motion.enabled() || !Tap.onScreen(v)) return null;
        Carried c = new Carried();
        if (v instanceof AuraAvatarView) {
            c.avatar = ((AuraAvatarView) v).value();
            c.still = ((AuraAvatarView) v).still();
            if (c.avatar == null) return null;
        } else if (v instanceof BookCoverView) {
            c.cover = (BookCoverView) v;
        } else {
            return null;
        }
        next = c;
        page.putExtra(EXTRA, true);
        String was = what(v);
        ActivityCompat.setExitSharedElementCallback(a, new SharedElementCallback() {
            @Override
            public void onMapSharedElements(List<String> names, Map<String, View> views) {
                View now = views.get(NAME);
                // Its row was given to someone else while the page was open: fade, don't fly to them
                if (now != null && inList(now) && !was.equals(what(now))) {
                    names.remove(NAME);
                    views.remove(NAME);
                }
            }
        });
        return ActivityOptionsCompat.makeSceneTransitionAnimation(a, v, NAME);
    }

    @NonNull
    private static String what(@NonNull View v) {
        if (v instanceof AuraAvatarView) return String.valueOf(((AuraAvatarView) v).value());
        return String.valueOf(v.getContentDescription());
    }

    private static boolean inList(@NonNull View v) {
        for (ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p instanceof RecyclerView) return true;
        return false;
    }

    // ── Arriving ─────────────────────────────────────────────────────────────

    /** Right after setContentView. Null: it was opened some other way. */
    @Nullable
    public static Travel land(@NonNull AppCompatActivity page, boolean fresh, @NonNull Target target) {
        Carried c = next;
        next = null;
        if (!fresh || c == null || !page.getIntent().getBooleanExtra(EXTRA, false)) return null;
        Travel t = new Travel(page, target, c);
        t.setUp();
        return t;
    }

    private void setUp() {
        ViewGroup content = page.findViewById(android.R.id.content);
        if (content.getChildAt(0) instanceof ViewGroup) ((ViewGroup) content.getChildAt(0)).setTransitionGroup(true);   // fades as one
        Window w = page.getWindow();
        Transition in = move(IN_MS, Motion.ARRIVE);
        in.addListener(new TransitionListenerAdapter() {
            @Override public void onTransitionEnd(Transition x) { free(); }
        });
        w.setSharedElementEnterTransition(in);
        w.setSharedElementReturnTransition(move(BACK_MS, Motion.BACK));
        w.setEnterTransition(fade(200, 70));
        w.setReturnTransition(fade(100, 0));
        w.setTransitionBackgroundFadeDuration(110);
        ActivityCompat.setEnterSharedElementCallback(page, new SharedElementCallback() {
            @Override
            public void onMapSharedElements(List<String> names, Map<String, View> views) {
                if (landed != null && (!page.isFinishing() || Tap.onScreen(landed))) return;
                names.clear();                                // scrolled away, or never came: only fade
                views.clear();
            }
        });
        page.getOnBackPressedDispatcher().addCallback(page, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { page.finish(); }
        });
        page.supportPostponeEnterTransition();
        waitFor(SystemClock.uptimeMillis() + WAIT_MS);
    }

    private void waitFor(long until) {
        View v = target.view();
        boolean there = v != null && v.isLaidOut() && v.getWidth() > 0 && v.isShown() && !v.getRootView().isLayoutRequested();
        if (!there && SystemClock.uptimeMillis() < until) {
            page.getWindow().getDecorView().postOnAnimation(() -> {
                if (!page.isDestroyed()) waitFor(until);
            });
            return;
        }
        if (there) {
            landed = v;
            v.setTransitionName(NAME);
            hold(v, true);
            v.postDelayed(this::free, IN_MS + 700);           // in case the phone skipped the move
        }
        page.supportStartPostponedEnterTransition();
        if (carried.onGo != null) carried.onGo.run();
    }

    private void free() {
        if (landed != null && !page.isFinishing()) hold(landed, false);
    }

    /** Going back. False: its place isn't on screen any more, close the usual way. */
    public boolean back() {
        if (landed == null || !Motion.enabled()) return false;
        View now = target.view();                             // a list may have given it another row since
        if (!Tap.onScreen(now)) return false;
        if (now != landed) {
            landed.setTransitionName(null);
            now.setTransitionName(NAME);
            landed = now;
        }
        hold(landed, true);
        if (carried.onBack != null) carried.onBack.run();
        return true;
    }

    /** Comes up {@code dp} into place, with the picture. */
    public static void rise(@Nullable View v, float dp, long ms) {
        if (v == null) return;
        ObjectAnimator a = ObjectAnimator.ofFloat(v, View.TRANSLATION_Y, Tap.dp(v.getContext(), dp), 0f);
        a.setDuration(ms);
        a.setInterpolator(Motion.ARRIVE);
        a.start();
    }

    /** Sinks {@code dp} again on the way back. */
    public static void sink(@Nullable View v, float dp) {
        if (v == null) return;
        ObjectAnimator a = ObjectAnimator.ofFloat(v, View.TRANSLATION_Y, Tap.dp(v.getContext(), dp));
        a.setDuration(BACK_MS);
        a.setInterpolator(Motion.BACK);
        a.start();
    }

    private static void hold(@NonNull View v, boolean on) {
        if (v instanceof AuraAvatarView) ((AuraAvatarView) v).hold(on);
        else if (v instanceof BookCoverView) ((BookCoverView) v).hold(on);
    }

    @NonNull
    private static Transition move(long ms, @NonNull Interpolator curve) {
        ChangeBounds m = new ChangeBounds();
        m.setDuration(ms);
        m.setInterpolator(curve);
        return m;
    }

    @NonNull
    private static Transition fade(long ms, long delay) {
        Fade f = new Fade();
        f.setDuration(ms);
        f.setStartDelay(delay);
        f.excludeTarget(android.R.id.statusBarBackground, true);
        f.excludeTarget(android.R.id.navigationBarBackground, true);
        return f;
    }
}
