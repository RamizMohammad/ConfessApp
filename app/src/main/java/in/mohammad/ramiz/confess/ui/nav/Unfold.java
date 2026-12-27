package in.mohammad.ramiz.confess.ui.nav;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;

import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.lifecycle.Lifecycle;

import java.lang.ref.WeakReference;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.stories.StoryReveal;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Making something: the page opens as a circle out of the button that was pressed, amber for a moment if
 * the button is round and small, and closes back into it. The page behind steps back while it's open.
 * The page's window has to be see-through (Theme.Confess.Story). Nav.composeAnimation leaves one of these
 * for the page that is about to open; BaseActivity.makes picks it up and closes with it.
 */
public final class Unfold {

    private static final long OPEN_MS = 440, CLOSE_MS = 320;
    /** Starts gently, so the circle is seen growing. */
    private static final Interpolator GROW = new PathInterpolator(0.35f, 0f, 0.1f, 1f);
    private static final float BEHIND = 0.95f, SHADE = 0.45f;

    @Nullable private static Unfold next;
    private static long at;

    private final WeakReference<View> from, behind;
    /** The finger, measured from the pressed thing's corner. */
    private final float inX, inY;
    private final boolean small;
    @Nullable private StoryReveal reveal;
    @Nullable private View root, shade;

    private Unfold(@NonNull Tap t) {
        int[] corner = new int[2];
        t.target.getLocationOnScreen(corner);
        from = new WeakReference<>(t.target);
        inX = t.x - corner[0];
        inY = t.y - corner[1];
        float most = Tap.dp(t.activity, 80);
        small = t.target.getWidth() <= most && t.target.getHeight() <= most;
        ViewGroup content = t.activity.findViewById(android.R.id.content);
        behind = new WeakReference<>(content == null ? null : content.getChildAt(0));
    }

    /** Leave it for the page that opens next. False: nothing to open out of, rise the plain way. */
    static boolean hand(@NonNull Context ctx) {
        next = null;
        Tap t = Motion.enabled() ? Tap.recent(ctx) : null;
        if (t == null) return false;
        next = new Unfold(t);
        at = SystemClock.uptimeMillis();
        return true;
    }

    @Nullable
    public static Unfold take() {
        Unfold u = next;
        next = null;
        return u != null && SystemClock.uptimeMillis() - at < 3000 ? u : null;
    }

    public void open(@NonNull Activity page, @NonNull View root) {
        this.root = root;
        ViewGroup content = page.findViewById(android.R.id.content);
        shade = new View(page);
        shade.setBackgroundColor(0xFF060509);
        shade.setAlpha(0f);
        content.addView(shade, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.setAlpha(0f);
        reveal = new StoryReveal(root);
        OneShotPreDrawListener.add(content, () -> {
            float[] c = circle(root);
            root.setAlpha(1f);
            step(BEHIND, SHADE, OPEN_MS);
            if (c == null) return;
            if (small) amber(root, 255, 0, 30, 260);
            reveal.open(c, OPEN_MS, GROW, () -> { });
        });
    }

    /** @return false when the button isn't on screen any more */
    public boolean close(@NonNull ComponentActivity page, @NonNull Runnable closed) {
        View r = root;
        if (r == null || reveal == null || !Motion.enabled() || !r.isLaidOut()
                || !page.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return false;
        float[] c = circle(r);
        if (c == null) return false;
        InputMethodManager imm = (InputMethodManager) page.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(r.getWindowToken(), 0);
        page.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        if (small) amber(r, 0, 255, 140, 160);
        step(1f, 0f, CLOSE_MS);
        reveal.close(c, CLOSE_MS, closed);
        return true;
    }

    /** The page leaves another way (letting go has its own): only put the one behind back. */
    public void drop() {
        step(1f, 0f, 200);
    }

    /** Centre x, centre y and radius of where it opens from, in the page. */
    @Nullable
    private float[] circle(@NonNull View root) {
        View v = from.get();
        if (!Tap.onScreen(v)) return null;
        View page = behind.get();
        float scale = page == null ? 1f : page.getScaleX();
        if (page != null) {                                   // where it is with the page behind at full size
            page.setScaleX(1f);
            page.setScaleY(1f);
        }
        int[] a = new int[2], me = new int[2];
        v.getLocationOnScreen(a);
        root.getLocationOnScreen(me);
        if (page != null) {
            page.setScaleX(scale);
            page.setScaleY(scale);
        }
        float x = a[0] - me[0] + (small ? v.getWidth() / 2f : inX), y = a[1] - me[1] + (small ? v.getHeight() / 2f : inY);
        return new float[]{x, y, small ? Math.min(v.getWidth(), v.getHeight()) / 2f : Tap.dp(root.getContext(), 24)};
    }

    private void step(float scale, float dark, long ms) {
        View page = behind.get();
        if (page != null) page.animate().scaleX(scale).scaleY(scale).setDuration(ms).setInterpolator(Motion.ARRIVE).withLayer().start();
        if (shade != null) shade.animate().alpha(dark).setDuration(ms).setInterpolator(Motion.ARRIVE).start();
    }

    /** The button's colour over the page, going or coming. */
    private static void amber(@NonNull View root, int fromAlpha, int toAlpha, long delay, long ms) {
        ColorDrawable cover = new ColorDrawable(ContextCompat.getColor(root.getContext(), R.color.amber));
        cover.setBounds(0, 0, root.getWidth(), root.getHeight());
        cover.setAlpha(fromAlpha);
        root.getOverlay().add(cover);
        ObjectAnimator a = ObjectAnimator.ofInt(cover, "alpha", fromAlpha, toAlpha);
        a.setStartDelay(delay);
        a.setDuration(ms);
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                if (toAlpha == 0) root.getOverlay().remove(cover);
            }
        });
        a.start();
    }
}
