package in.mohammad.ramiz.confess.core;

import android.app.Activity;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.Display;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.lang.ref.WeakReference;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.PaperToast;

/**
 * Every screen runs as fast as the phone can: 60, 90, 120, 144 … Many phones keep an app at 60 until it
 * asks for more. Android's animations follow the screen by themselves, so asking is all it takes.
 *
 * Two things bring it down to 60: battery saver, and the phone getting hot. Then Home says so, and why
 * ({@link #explain}). On a phone that only has 60 nothing is lowered, so nothing is said.
 *
 * It is a wish: the phone's own display setting still wins.
 */
public final class ScreenRate {

    private enum Slow { NO, BATTERY, HEAT }

    /** Once it has cooled down, wait this long: the temperature goes back and forth around the line. */
    private static final long COOL_MS = 60_000;
    /** The same reason isn't explained again sooner than this. */
    private static final long SAY_AGAIN_MS = 6 * 60 * 60_000L;
    private static final float CALM = 60f;
    private static final String PREFS = "screen_rate";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable COOLED = () -> {
        hot = false;
        changed();
    };

    private static boolean saver, hot;
    @NonNull private static WeakReference<Activity> front = new WeakReference<>(null);

    private ScreenRate() { }

    public static void install(@NonNull Application app) {
        PowerManager power = app.getSystemService(PowerManager.class);
        if (power != null) {
            saver = power.isPowerSaveMode();
            ContextCompat.registerReceiver(app, new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    saver = power.isPowerSaveMode();
                    changed();
                }
            }, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED);
            try {
                power.addThermalStatusListener(ContextCompat.getMainExecutor(app), ScreenRate::heat);
            } catch (RuntimeException e) {
                // A phone that doesn't report its temperature: battery saver is all we go by
            }
        }
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle state) { ask(a); }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityResumed(@NonNull Activity a) {
                front = new WeakReference<>(a);
                ask(a);                                      // another display, a new setting
            }
            @Override public void onActivityPaused(@NonNull Activity a) {
                if (front.get() == a) front = new WeakReference<>(null);
            }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle out) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    @MainThread
    private static void heat(int status) {
        MAIN.removeCallbacks(COOLED);
        if (status >= PowerManager.THERMAL_STATUS_MODERATE) {
            if (hot) return;
            hot = true;
            changed();
        } else if (hot) {
            MAIN.postDelayed(COOLED, COOL_MS);
        }
    }

    @MainThread
    private static void changed() {
        Activity a = front.get();
        if (a == null || a.isFinishing()) return;
        ask(a);
        if (a instanceof Host) explain(a);
    }

    /** The screen that explains it (Home); the others stay quiet: nobody wants this over a story or a book. */
    public interface Host { }

    @NonNull
    private static Slow reason() {
        return hot ? Slow.HEAT : saver ? Slow.BATTERY : Slow.NO;
    }

    /** Say why it's slower right now, if it is and they haven't just been told. */
    @MainThread
    public static void explain(@NonNull Activity a) {
        Slow why = reason();
        if (why == Slow.NO || !a.hasWindowFocus() || PaperToast.showing(a)) return;
        Display display = display(a);
        if (display == null) return;
        if (pick(display, true).getRefreshRate() <= pick(display, false).getRefreshRate() + 0.5f) return;   // nothing was lowered
        SharedPreferences told = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis(), last = told.getLong(why.name(), 0);
        if (now >= last && now - last < SAY_AGAIN_MS) return;
        told.edit().putLong(why.name(), now).apply();
        boolean heat = why == Slow.HEAT;
        PaperToast.show(a, heat ? R.string.rate_heat : R.string.rate_battery,
                heat ? R.drawable.ic_flame : R.drawable.ic_battery, 6000);
    }

    private static void ask(@NonNull Activity a) {
        Window window = a.getWindow();
        Display display = display(a);
        if (window == null || display == null) return;
        boolean fast = reason() == Slow.NO;
        Display.Mode mode = pick(display, fast);
        WindowManager.LayoutParams lp = window.getAttributes();
        if (lp.preferredDisplayModeId != mode.getModeId()) {
            lp.preferredDisplayModeId = mode.getModeId();
            lp.preferredRefreshRate = mode.getRefreshRate();
            window.setAttributes(lp);
        }
        // Android 15+: screens that change their rate by themselves don't slow down for small movements
        if (Build.VERSION.SDK_INT >= 35) window.setFrameRatePowerSavingsBalanced(!fast);
    }

    @Nullable
    private static Display display(@NonNull Activity a) {
        try {
            return a.getDisplay();
        } catch (UnsupportedOperationException e) {
            return null;                                     // not on a display (yet)
        }
    }

    /** At this resolution: the fastest mode, or the slowest one that is still 60. */
    @NonNull
    private static Display.Mode pick(@NonNull Display display, boolean fast) {
        Display.Mode now = display.getMode(), best = null;
        for (Display.Mode m : display.getSupportedModes()) {
            if (m.getPhysicalWidth() != now.getPhysicalWidth() || m.getPhysicalHeight() != now.getPhysicalHeight()) continue;
            float r = m.getRefreshRate();
            if (!fast && r < CALM - 1f) continue;
            if (best == null || (fast ? r > best.getRefreshRate() : r < best.getRefreshRate())) best = m;
        }
        return best == null ? now : best;
    }
}
