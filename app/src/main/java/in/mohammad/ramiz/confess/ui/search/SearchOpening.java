package in.mohammad.ramiz.confess.ui.search;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.ActivitySearchBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The search icon that was tapped opens into the box you type in, wherever on the bar it was, and the
 * box closes back into it. The page itself only fades (Nav.search).
 */
final class SearchOpening {

    private static final long IN_MS = 340, OUT_MS = 280;

    private final ActivitySearchBinding b;
    private final float fromX, dp;
    /** 0 = the icon, 1 = the whole box. */
    private float open;

    /** @param fromX the middle of the icon, on screen */
    SearchOpening(@NonNull ActivitySearchBinding b, float fromX) {
        this.b = b;
        this.fromX = fromX;
        dp = b.getRoot().getResources().getDisplayMetrics().density;
        ViewOutlineProvider usual = b.box.getOutlineProvider();
        b.box.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                float x = icon(), half = v.getHeight() / 2f;
                o.setRoundRect(Math.round((x - half) * (1 - open)), 0,
                        Math.round(x + half + (v.getWidth() - x - half) * open), v.getHeight(), half + (12 * dp - half) * open);
            }
        });
        b.box.setClipToOutline(true);
        set(0f);
        words(0f);
        rest(0f, 20 * dp);
        OneShotPreDrawListener.add(b.getRoot(), () -> {
            set(0f);
            run(1f, IN_MS, () -> {
                b.box.setClipToOutline(false);
                b.box.setOutlineProvider(usual);
            });
            for (View w : new View[]{b.at, b.input}) w.animate().alpha(1f).setStartDelay(180).setDuration(160).start();
            for (View v : below()) {
                v.animate().alpha(1f).translationY(0f).setStartDelay(60).setDuration(IN_MS).setInterpolator(Motion.ARRIVE).start();
            }
        });
    }

    /** Back into the icon, then {@code then}. */
    void close(@NonNull Activity a, @NonNull Runnable then) {
        WindowCompat.getInsetsController(a.getWindow(), b.input).hide(WindowInsetsCompat.Type.ime());
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        b.box.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                float x = icon(), half = v.getHeight() / 2f;
                o.setRoundRect(Math.round((x - half) * (1 - open)), 0,
                        Math.round(x + half + (v.getWidth() - x - half) * open), v.getHeight(), half + (12 * dp - half) * open);
            }
        });
        b.box.setClipToOutline(true);
        for (View w : new View[]{b.at, b.input, b.clear}) w.animate().alpha(0f).setStartDelay(0).setDuration(80).start();
        for (View v : below()) v.animate().alpha(0f).setStartDelay(0).setDuration(140).start();
        run(0f, OUT_MS, () -> { });
        b.getRoot().postDelayed(then, 150);                  // the page fades while the box is still closing
    }

    private void run(float to, long ms, @NonNull Runnable done) {
        ValueAnimator a = ValueAnimator.ofFloat(open, to);
        a.setDuration(ms);
        a.setInterpolator(to == 1f ? Motion.ARRIVE : Motion.BACK);
        a.addUpdateListener(x -> set((float) x.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) { done.run(); }
        });
        a.start();
    }

    private void set(float to) {
        open = to;
        b.lens.setTranslationX((icon() - b.lens.getLeft() - b.lens.getWidth() / 2f) * (1 - to));
        b.box.invalidateOutline();
    }

    /** The middle of the icon inside the box; an icon beside it starts from the nearest end. */
    private float icon() {
        int[] at = new int[2];
        b.box.getLocationOnScreen(at);
        float half = b.box.getHeight() / 2f;
        return Math.max(half, Math.min(b.box.getWidth() - half, fromX - at[0]));
    }

    private void words(float alpha) {
        b.at.setAlpha(alpha);
        b.input.setAlpha(alpha);
    }

    private void rest(float alpha, float down) {
        for (View v : below()) {
            v.setAlpha(alpha);
            v.setTranslationY(down);
        }
    }

    /** Everything under the bar. */
    @NonNull
    private View[] below() {
        ViewGroup page = (ViewGroup) b.getRoot();
        View[] all = new View[page.getChildCount() - 1];
        for (int i = 0, n = 0; i < page.getChildCount(); i++) {
            if (page.getChildAt(i).getId() != R.id.topBar) all[n++] = page.getChildAt(i);
        }
        return all;
    }
}
