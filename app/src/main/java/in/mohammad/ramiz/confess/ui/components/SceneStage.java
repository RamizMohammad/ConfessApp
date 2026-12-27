package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * A moving scene that fades into the next one: two BannerViews, the new scene painted off the main thread
 * in the one that isn't on show. The scene lies behind whatever the screen puts over it.
 */
public class SceneStage extends FrameLayout {

    private final BannerView under, over;
    private BannerView front, spare;
    @Nullable private Banner wanted, shown;

    public SceneStage(@NonNull Context c) {
        this(c, null);
    }

    public SceneStage(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        under = new BannerView(c);
        over = new BannerView(c);
        for (BannerView v : new BannerView[]{under, over}) {
            v.setFadeToInk(false);
            v.setAlpha(0f);
            addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }
        front = over;
        spare = under;
    }

    public void show(@NonNull Banner b) {
        if (b.equals(wanted)) return;
        wanted = b;
        if (isLaidOut() && getWidth() > 0) swap(b);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (shown == null && wanted != null && getWidth() > 0) {
            Banner first = wanted;
            post(() -> { if (first.equals(wanted) && shown == null) swap(first); });
        }
    }

    private void swap(@NonNull Banner b) {
        boolean first = shown == null;
        shown = b;
        BannerView in = spare, out = front;
        in.animate().cancel();
        out.animate().cancel();
        in.setAlpha(0f);
        if (!first) out.setAlpha(1f);
        in.prepare(b, () -> {
            if (in != spare || !b.equals(wanted)) return;
            front = in;
            spare = out;
            in.setAnimated(true);
            long ms = Motion.enabled() ? 420 : 0;
            if (in == over || first) {                       // on top (or alone): it fades in
                in.animate().alpha(1f).setDuration(ms).setInterpolator(new FastOutSlowInInterpolator())
                        .withEndAction(() -> retire(out)).start();
            } else {                                         // underneath: the old one fades away
                in.setAlpha(1f);
                out.animate().alpha(0f).setDuration(ms).setInterpolator(new FastOutSlowInInterpolator())
                        .withEndAction(() -> retire(out)).start();
            }
        });
    }

    private void retire(@NonNull BannerView v) {
        if (v != spare) return;
        v.setAnimated(false);
        v.setAlpha(0f);
    }
}
