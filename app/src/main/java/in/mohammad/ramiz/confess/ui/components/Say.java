package in.mohammad.ramiz.confess.ui.components;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.lang.ref.WeakReference;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;

/**
 * What the system's grey toast did, on our slip of paper ({@link PaperToast}): a word at the top of
 * whatever is on screen. It can be said just before a screen closes, and it shows on the one behind
 * it; with a dialog or a sheet open it shows over that. With no screen of ours in front (the app was
 * left) the phone's own toast says it.
 *
 *   Say.ok(ctx, R.string.saved);   Say.bad(ctx, e.userMessage(ctx));
 */
public final class Say {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int TRIES = 12;
    private static final long EVERY_MS = 90;

    @NonNull private static WeakReference<Activity> front = new WeakReference<>(null);

    private Say() { }

    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle s) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityResumed(@NonNull Activity a) { front = new WeakReference<>(a); }
            @Override public void onActivityPaused(@NonNull Activity a) {
                if (front.get() == a) front = new WeakReference<>(null);
            }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle out) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    public static void ok(@NonNull Context ctx, @StringRes int text) {
        ok(ctx, ctx.getText(text));
    }

    public static void ok(@NonNull Context ctx, @Nullable CharSequence text) {
        say(ctx, text, R.drawable.ic_check, 2400);
    }

    /** Only something to know. */
    public static void tell(@NonNull Context ctx, @Nullable CharSequence text) {
        say(ctx, text, R.drawable.ic_help, 3400);
    }

    public static void bad(@NonNull Context ctx, @StringRes int text) {
        bad(ctx, ctx.getText(text));
    }

    /** Something didn't work, or can't be done: a little longer, there's more to read. */
    public static void bad(@NonNull Context ctx, @Nullable CharSequence text) {
        say(ctx, text, R.drawable.ic_alert, 3400);
    }

    private static void say(@NonNull Context ctx, @Nullable CharSequence text, @DrawableRes int icon, long stays) {
        if (text == null || text.length() == 0) return;
        Context app = ctx.getApplicationContext();
        long read = Math.max(stays, 1400 + 55L * text.length());
        // A moment first: whoever says it often closes its own screen right after.
        MAIN.postDelayed(() -> look(app, text, icon, read, 0), 60);
    }

    private static void look(@NonNull Context app, @NonNull CharSequence text, @DrawableRes int icon, long stays, int tried) {
        Activity a = front.get();
        boolean gone = a == null || a.isFinishing() || (a instanceof BaseActivity && ((BaseActivity) a).leaving());
        FrameLayout top = gone ? null : top();
        if (top == null && tried < TRIES) {
            MAIN.postDelayed(() -> look(app, text, icon, stays, tried + 1), EVERY_MS);
            return;
        }
        if (top == null && !gone) top = a.findViewById(android.R.id.content);
        if (top == null) Toast.makeText(app, text, Toast.LENGTH_LONG).show();
        else PaperToast.show(top, text, icon, 0, stays);
    }

    /** The window being used right now: the page, or the dialog or sheet over it. Not a small menu. */
    @Nullable
    private static FrameLayout top() {
        List<View> all = WindowInspector.getGlobalWindowViews();
        for (int i = all.size() - 1; i >= 0; i--) {
            View v = all.get(i);
            if (v instanceof FrameLayout && v.isAttachedToWindow() && v.hasWindowFocus()
                    && v.getHeight() > 0.7f * v.getResources().getDisplayMetrics().heightPixels) {
                return (FrameLayout) v;
            }
        }
        return null;
    }
}
