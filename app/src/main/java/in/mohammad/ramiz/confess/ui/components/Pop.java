package in.mohammad.ramiz.confess.ui.components;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.PopHostBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The card every question in Confess comes on: the page darkens, the card rises from the bottom
 * and floats a little above the edge. Pull it down, tap outside or go back to close it; it leaves
 * the way it came. It rides up with the keyboard. {@link ConfessDialog} and {@link ChoiceSheet}
 * put their words on it.
 *
 * {@link #onClosed} runs the moment it starts to leave, before whatever the caller does next.
 */
public final class Pop {

    private static final long IN_MS = 320, OUT_MS = 220;

    private final Context ctx;
    private final Dialog dialog;
    private final PopHostBinding v;
    private boolean cancelable = true, leaving;
    @Nullable private Runnable onClosed;
    @Nullable private LifecycleOwner owner;

    private final DefaultLifecycleObserver watch = new DefaultLifecycleObserver() {
        @Override
        public void onDestroy(@NonNull LifecycleOwner o) {
            leaving = true;
            closed();
            remove();
        }
    };

    public Pop(@NonNull Context ctx, @NonNull View content) {
        this.ctx = ctx;
        v = PopHostBinding.inflate(LayoutInflater.from(ctx));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        v.popCard.addView(content, lp);
        dialog = new Dialog(ctx, R.style.ThemeOverlay_Confess_Pop) {
            @Override
            public void onBackPressed() {
                if (cancelable) Pop.this.dismiss();
            }
        };
    }

    @NonNull
    public Pop onClosed(@Nullable Runnable r) {
        onClosed = r;
        return this;
    }

    /** False: only its own buttons close it. */
    @NonNull
    public Pop cancelable(boolean yes) {
        cancelable = yes;
        v.popGrab.setVisibility(yes ? View.VISIBLE : View.INVISIBLE);
        return this;
    }

    /** On screen and not on its way out. */
    public boolean isShowing() {
        return dialog.isShowing() && !leaving;
    }

    /** @param rows what eases in one after another; null = the card's content comes in one piece */
    public void show(@Nullable ViewGroup rows, boolean keyboard) {
        Activity a = activity(ctx);
        if (a != null && (a.isFinishing() || a.isDestroyed())) return;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(v.getRoot());
        dialog.setCanceledOnTouchOutside(false);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | (keyboard ? WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE : 0));
            WindowCompat.setDecorFitsSystemWindows(w, false);
        }
        fit();
        v.popShade.setOnClickListener(x -> {
            if (cancelable) dismiss();
        });
        v.popRoot.listen(v.popCard, new PopFrame.Pull() {
            @Override public boolean allowed() { return cancelable && !leaving; }

            @Override public void pulled(float dy) {
                v.popCard.animate().cancel();
                v.popCard.setTranslationY(dy);
                v.popShade.setAlpha(1f - Math.min(1f, dy / Math.max(1f, away())));
            }

            @Override public void letGo(float dy, float vy) {
                if (dy > v.popCard.getHeight() * 0.28f || (dy > 0 && vy > 1000 * density())) {
                    dismiss();
                    return;
                }
                v.popCard.animate().translationY(0f).setDuration(200).setInterpolator(Motion.ARRIVE).start();
                v.popShade.animate().alpha(1f).setDuration(200).start();
            }
        });
        if (a instanceof LifecycleOwner) {
            owner = (LifecycleOwner) a;
            owner.getLifecycle().addObserver(watch);
        }
        boolean moves = Motion.enabled();
        if (moves) {
            v.popShade.setAlpha(0f);
            v.popCard.setVisibility(View.INVISIBLE);
        }
        dialog.show();
        if (!moves) return;
        OneShotPreDrawListener.add(v.popCard, () -> {
            if (leaving) return;
            v.popCard.setVisibility(View.VISIBLE);
            v.popCard.setTranslationY(away());
            v.popCard.animate().translationY(0f).setDuration(IN_MS).setInterpolator(Motion.ARRIVE).start();
            v.popShade.animate().alpha(1f).setDuration(IN_MS).setInterpolator(Motion.ARRIVE).start();
            if (rows != null) Motion.rise(rows);
        });
    }

    public void dismiss() {
        if (leaving || !dialog.isShowing()) return;
        leaving = true;
        View focus = dialog.getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
        Window w = dialog.getWindow();
        if (w != null) {                                   // the page behind can be used while this leaves
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }
        closed();
        if (!Motion.enabled() || v.popCard.getHeight() == 0) {
            remove();
            return;
        }
        v.popShade.animate().cancel();
        v.popShade.animate().alpha(0f).setDuration(OUT_MS).setInterpolator(Motion.LEAVE).start();
        v.popCard.animate().cancel();
        v.popCard.animate().translationY(away()).setDuration(OUT_MS).setInterpolator(Motion.LEAVE)
                .withEndAction(this::remove).start();
    }

    // ── Inside ────────────────────────────────────────────────────────────

    private void closed() {
        Runnable r = onClosed;
        onClosed = null;
        if (r != null) r.run();
    }

    private void remove() {
        if (owner != null) owner.getLifecycle().removeObserver(watch);
        owner = null;
        Window w = dialog.getWindow();
        if (dialog.isShowing() && w != null && w.getDecorView().isAttachedToWindow()) dialog.dismiss();
    }

    /** Far enough down to be off the screen. */
    private float away() {
        return v.popCard.getHeight() + v.popHolder.getPaddingBottom() + 8 * density();
    }

    private float density() {
        return ctx.getResources().getDisplayMetrics().density;
    }

    /** Clear of the system bars, above the keyboard, and not too wide on a tablet. */
    private void fit() {
        int edge = ctx.getResources().getDimensionPixelSize(R.dimen.pop_edge);
        int most = Math.round(460 * density());
        if (ctx.getResources().getDisplayMetrics().widthPixels - 2 * edge > most) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.popCard.getLayoutParams();
            lp.width = most;
            v.popCard.setLayoutParams(lp);
        }
        FrameLayout holder = v.popHolder;
        ViewCompat.setOnApplyWindowInsetsListener(holder, (x, in) -> {
            Insets bars = in.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            int keys = in.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            holder.setPadding(edge + bars.left, bars.top + 2 * edge, edge + bars.right, Math.max(bars.bottom, keys) + edge);
            return WindowInsetsCompat.CONSUMED;
        });
        ViewCompat.setWindowInsetsAnimationCallback(holder,
                new WindowInsetsAnimationCompat.Callback(WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_STOP) {
                    private int before;
                    private float gap;

                    @Override public void onPrepare(@NonNull WindowInsetsAnimationCompat an) {
                        before = holder.getPaddingBottom();
                    }

                    @NonNull
                    @Override public WindowInsetsAnimationCompat.BoundsCompat onStart(
                            @NonNull WindowInsetsAnimationCompat an, @NonNull WindowInsetsAnimationCompat.BoundsCompat b) {
                        gap = holder.getPaddingBottom() - before;
                        holder.setTranslationY(gap);
                        return b;
                    }

                    @NonNull
                    @Override public WindowInsetsCompat onProgress(@NonNull WindowInsetsCompat in,
                                                                   @NonNull List<WindowInsetsAnimationCompat> running) {
                        for (WindowInsetsAnimationCompat an : running) {
                            if ((an.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) {
                                holder.setTranslationY(gap * (1f - an.getInterpolatedFraction()));
                            }
                        }
                        return in;
                    }

                    @Override public void onEnd(@NonNull WindowInsetsAnimationCompat an) {
                        holder.setTranslationY(0f);
                    }
                });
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
