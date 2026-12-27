package in.mohammad.ramiz.confess.ui.stories;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Where a story was opened from: the viewer grows out of that ring and goes back into it
 * (StoryViewerActivity, StoryReveal). In the feed's tray it knows everyone's ring, so it closes into
 * the ring of the person being watched, not the one that was tapped.
 */
public final class StoryOrigin {

    public interface Rings {
        /** This person's ring on screen; null = not there. */
        @Nullable View of(@Nullable String alias);

        /** Watching this person now: bring their ring into view, ready to close into. */
        default void follow(@Nullable String alias) { }
    }

    /** Handed from the tap to the viewer that is about to open. */
    @Nullable private static StoryOrigin next;

    private final WeakReference<View> tapped, behind;
    private final Rings rings;

    private StoryOrigin(@NonNull View ring, @Nullable Rings rings) {
        tapped = new WeakReference<>(ring);
        behind = new WeakReference<>(page(ring));
        this.rings = rings != null ? rings : alias -> tapped.get();
    }

    /** One ring on its own: an avatar, a highlight. */
    @NonNull
    public static StoryOrigin of(@NonNull View ring) {
        return new StoryOrigin(ring, null);
    }

    /** A ring among others. */
    @NonNull
    public static StoryOrigin of(@NonNull View ring, @NonNull Rings rings) {
        return new StoryOrigin(ring, rings);
    }

    /** Leave it for the viewer. False: open the usual way (ring not on screen, animations off). */
    public boolean hand() {
        if (!Motion.enabled() || !onScreen(tapped.get())) return false;
        next = this;
        return true;
    }

    @Nullable
    static StoryOrigin take() {
        StoryOrigin o = next;
        next = null;
        return o;
    }

    void follow(@Nullable String alias) {
        rings.follow(alias);
    }

    /** This person's ring as a circle in {@code root}: centre x, centre y; null when it isn't on screen. */
    @Nullable
    float[] centre(@NonNull View root, @Nullable String alias) {
        View ring = rings.of(alias);
        if (!onScreen(ring)) return null;
        View page = behind.get();
        float scale = page == null ? 1f : page.getScaleX();
        if (page != null) {                          // where it is once the page behind is back to full size
            page.setScaleX(1f);
            page.setScaleY(1f);
        }
        int[] at = new int[2], me = new int[2];
        ring.getLocationOnScreen(at);
        root.getLocationOnScreen(me);
        if (page != null) {
            page.setScaleX(scale);
            page.setScaleY(scale);
        }
        return new float[]{at[0] - me[0] + ring.getWidth() / 2f, at[1] - me[1] + ring.getHeight() / 2f};
    }

    /** The page behind steps back a little while a story is open over it. */
    void step(float scale, long ms) {
        View page = behind.get();
        if (page == null || page.getScaleX() == scale) return;
        page.animate().scaleX(scale).scaleY(scale).setDuration(ms).setInterpolator(StoryReveal.ARRIVE).withLayer().start();
    }

    private static boolean onScreen(@Nullable View v) {
        if (v == null || !v.isAttachedToWindow() || !v.isShown() || v.getWidth() == 0) return false;
        Rect seen = new Rect();
        return v.getGlobalVisibleRect(seen) && seen.width() * 2 > v.getWidth();
    }

    /** The screen the ring is on (nothing for one in a sheet or a dialog). */
    @Nullable
    private static View page(@NonNull View ring) {
        Context c = ring.getContext();
        while (c instanceof ContextWrapper && !(c instanceof Activity)) c = ((ContextWrapper) c).getBaseContext();
        if (!(c instanceof Activity) || ((Activity) c).getWindow().getDecorView() != ring.getRootView()) return null;
        ViewGroup content = ((Activity) c).findViewById(android.R.id.content);
        return content == null ? null : content.getChildAt(0);
    }
}
