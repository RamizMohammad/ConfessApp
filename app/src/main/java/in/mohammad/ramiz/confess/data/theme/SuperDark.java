package in.mohammad.ramiz.confess.data.theme;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import in.mohammad.ramiz.confess.R;

/**
 * Super dark: pure black backgrounds, near-black cards with soft white text (asked for by readers
 * on OLED phones and at night). Kept on this phone; applied at app start before the first frame
 * ({@link #init}) and live from Settings → Appearance. The colours are a layer in {@link ThemeTokens}
 * (cards: PaperTone).
 *
 * The light around the phone (ambient light sensor), watched while Confess is in front:
 *   - Super dark on, and it gets very bright (sunlight) for a few seconds → it steps aside, since
 *     black screens are hard to read outdoors; when it's dim again for a while, it comes back.
 *     The saved setting never changes; "Pause in bright light" turns this off.
 *   - Super dark off, and it's nearly dark for a while → a gentle "Turn on super dark?" (at most
 *     once a day; after three "Not now"s it stops asking).
 * Readings are smoothed (median of the last few seconds) and each change waits its time, so a
 * passing shadow or a lamp switched on never flips the screen back and forth.
 */
public final class SuperDark {

    private static final String PREFS = "appearance_local", KEY = "super_dark", KEY_AUTO = "super_dark_auto";
    private static final String KEY_SUGGEST_AT = "super_dark_suggest_at", KEY_SUGGEST_NO = "super_dark_suggest_no";

    /** Lux at or above which it's "very bright" (a bright office is ~500; shade outdoors ~2–5k, sun 10k+). */
    private static final float BRIGHT_LUX = 2500f;
    /** Below this it's dim enough to come back after a pause. */
    private static final float BACK_LUX = 600f;
    /** Below this it's "nearly dark" (a dark room, a dim bedside lamp is ~10–20). */
    private static final float DARK_LUX = 8f;
    private static final long BRIGHT_FOR_MS = 2500, BACK_FOR_MS = 5000, DARK_FOR_MS = 6000;
    private static final long WINDOW_MS = 3000, TICK_MS = 1000, CALM_AFTER_SWITCH_MS = 8000;
    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private static boolean paused;
    private static int started;
    @Nullable private static WeakReference<Activity> front;

    // Watching
    @Nullable private static SensorEventListener listener;
    @Nullable private static Handler main;
    private static final List<long[]> samples = new ArrayList<>();     // {time, lux × 100}
    private static long brightSince, backSince, darkSince, lastSwitch;
    private static boolean suggestedThisRun;

    private SuperDark() { }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The reader's setting (not whether it's showing right now — see {@link #paused()}). */
    public static boolean on(@NonNull Context c) {
        return prefs(c).getBoolean(KEY, false);
    }

    /** Stepped aside because it's very bright right now. */
    public static boolean paused() {
        return paused;
    }

    public static boolean autoBright(@NonNull Context c) {
        return prefs(c).getBoolean(KEY_AUTO, true);
    }

    public static boolean hasLightSensor(@NonNull Context c) {
        SensorManager sm = c.getSystemService(SensorManager.class);
        return sm != null && sm.getDefaultSensor(Sensor.TYPE_LIGHT) != null;
    }

    /** From ConfessApp.onCreate, before the saved theme is loaded. */
    public static void init(@NonNull Context app) {
        ThemeTokens.setSuperDark(app.getApplicationContext(), on(app));
        if (app instanceof Application) watch((Application) app);
    }

    /** The reader switched it: their choice wins over the light until it changes a lot again. */
    public static void set(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY, on).apply();
        paused = false;
        lastSwitch = SystemClock.uptimeMillis();
        brightSince = backSince = darkSince = 0;
        ThemeTokens.setSuperDark(c.getApplicationContext(), on);
    }

    public static void setAutoBright(@NonNull Context c, boolean auto) {
        prefs(c).edit().putBoolean(KEY_AUTO, auto).apply();
        if (!auto && paused) {                                  // checking is off: back to the setting
            paused = false;
            apply(c.getApplicationContext(), null);
        }
    }

    // ── Watching the light ───────────────────────────────────────────────

    /** Listen while any screen of ours is in front; stop when the app goes to the background. */
    private static void watch(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(@NonNull Activity a) {
                if (started++ == 0) startListening(app);
            }
            @Override public void onActivityStopped(@NonNull Activity a) {
                if (started > 0 && --started == 0) stopListening(app);
            }
            @Override public void onActivityResumed(@NonNull Activity a) {
                front = new WeakReference<>(a);
            }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    private static void startListening(@NonNull Application app) {
        if (listener != null) return;
        SensorManager sm = app.getSystemService(SensorManager.class);
        Sensor light = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (light == null) return;
        if (main == null) main = new Handler(Looper.getMainLooper());
        synchronized (samples) {
            samples.clear();
        }
        brightSince = backSince = darkSince = 0;
        SensorEventListener l = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                if (e.values.length == 0) return;
                synchronized (samples) {
                    samples.add(new long[]{SystemClock.uptimeMillis(), Math.round(e.values[0] * 100)});
                }
            }
            @Override public void onAccuracyChanged(Sensor s, int a) { }
        };
        listener = l;
        sm.registerListener(l, light, SensorManager.SENSOR_DELAY_NORMAL, main);
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (listener != l) return;                      // stopped meanwhile
                tick(app);
                main.postDelayed(this, TICK_MS);
            }
        }, TICK_MS);
    }

    private static void stopListening(@NonNull Application app) {
        SensorEventListener l = listener;
        listener = null;
        if (l == null) return;
        SensorManager sm = app.getSystemService(SensorManager.class);
        if (sm != null) sm.unregisterListener(l);
    }

    /** Once a second: the light lately (median of the last few seconds), and what it means. */
    private static void tick(@NonNull Application app) {
        long now = SystemClock.uptimeMillis();
        float lux;
        synchronized (samples) {
            // Keep the window, but always the latest reading (some sensors only report on change)
            while (samples.size() > 1 && now - samples.get(0)[0] > WINDOW_MS) samples.remove(0);
            if (samples.isEmpty()) return;
            List<Long> v = new ArrayList<>();
            for (long[] s : samples) v.add(s[1]);
            Collections.sort(v);
            lux = v.get(v.size() / 2) / 100f;
        }
        if (in.mohammad.ramiz.confess.ui.base.ThemeSwitch.busy()) return;   // mid-scene: wait
        if (now - lastSwitch < CALM_AFTER_SWITCH_MS) {          // just switched: let things settle
            brightSince = backSince = darkSince = 0;
            return;
        }
        boolean on = on(app);
        brightSince = lux >= BRIGHT_LUX ? (brightSince == 0 ? now : brightSince) : 0;
        backSince = lux < BACK_LUX ? (backSince == 0 ? now : backSince) : 0;
        darkSince = lux <= DARK_LUX ? (darkSince == 0 ? now : darkSince) : 0;

        if (on && autoBright(app)) {
            if (!paused && brightSince > 0 && now - brightSince >= BRIGHT_FOR_MS) {
                paused = true;
                lastSwitch = now;
                apply(app, app.getString(R.string.super_dark_paused));
            } else if (paused && backSince > 0 && now - backSince >= BACK_FOR_MS) {
                paused = false;
                lastSwitch = now;
                apply(app, app.getString(R.string.super_dark_back));
            }
        } else if (!on && darkSince > 0 && now - darkSince >= DARK_FOR_MS) {
            darkSince = 0;
            suggest(app);
        }
    }

    /** It's nearly dark and super dark is off: offer it (gently, rarely). */
    private static void suggest(@NonNull Application app) {
        if (suggestedThisRun) return;
        SharedPreferences p = prefs(app);
        if (p.getInt(KEY_SUGGEST_NO, 0) >= 3) return;           // they've said no enough times
        if (System.currentTimeMillis() - p.getLong(KEY_SUGGEST_AT, 0) < DAY_MS) return;
        Activity a = front == null ? null : front.get();
        if (!(a instanceof in.mohammad.ramiz.confess.ui.base.BaseActivity)
                || a.isFinishing() || a.isDestroyed() || !a.hasWindowFocus()) return;   // a popup is up: later
        suggestedThisRun = true;
        p.edit().putLong(KEY_SUGGEST_AT, System.currentTimeMillis()).apply();
        in.mohammad.ramiz.confess.ui.components.ConfessDialog.with(a)
                .icon(R.drawable.ic_moon)
                .title(R.string.super_dark_dim_title)
                .body(R.string.super_dark_dim_body)
                .primary(R.string.super_dark_dim_on, d -> {
                    d.dismiss();
                    in.mohammad.ramiz.confess.core.Haptics.click(a);
                    set(a, true);
                    if (!a.isFinishing() && !a.isDestroyed()) {
                        in.mohammad.ramiz.confess.ui.base.ThemeSwitch.recreate(a, null);   // the night-sky scene
                    }
                })
                .secondary(R.string.super_dark_dim_later,
                        () -> p.edit().putInt(KEY_SUGGEST_NO, p.getInt(KEY_SUGGEST_NO, 0) + 1).apply())
                .show();
    }

    /** Switch what's showing to match (setting and pause), and redraw the screen in front. */
    private static void apply(@NonNull Context app, @Nullable String say) {
        boolean show = on(app) && !paused;
        if (show == ThemeTokens.superDark()) return;
        ThemeTokens.setSuperDark(app, show);
        Activity a = front == null ? null : front.get();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            in.mohammad.ramiz.confess.ui.base.ThemeSwitch.recreate(a, null);    // the night-sky scene
        }
        if (say != null) Toast.makeText(app, say, Toast.LENGTH_SHORT).show();
    }
}
