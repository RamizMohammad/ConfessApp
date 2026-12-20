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
 * Bright light: each time Confess comes to the front, the ambient light sensor is read for about a
 * second. In very bright surroundings (sunlight) super dark pauses for that visit — black screens are
 * hard to read outdoors — and comes back the next time the app is opened somewhere dimmer. The saved
 * setting never changes; "Pause in bright light" turns the check off.
 */
public final class SuperDark {

    private static final String PREFS = "appearance_local", KEY = "super_dark", KEY_AUTO = "super_dark_auto";
    /** Lux at or above which it's "very bright" (a bright office is ~500; outdoors in daylight is 10k+). */
    private static final float BRIGHT_LUX = 4000f;
    private static final long SAMPLE_MS = 1200;

    private static boolean paused;
    private static int started;
    @Nullable private static WeakReference<Activity> front;
    private static boolean measuring;

    private SuperDark() { }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The reader's setting (not whether it's showing right now — see {@link #paused()}). */
    public static boolean on(@NonNull Context c) {
        return prefs(c).getBoolean(KEY, false);
    }

    /** Paused because the app was opened in very bright light. */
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

    /** The reader switched it: their choice wins over the light check until the app is next opened. */
    public static void set(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY, on).apply();
        paused = false;
        ThemeTokens.setSuperDark(c.getApplicationContext(), on);
    }

    public static void setAutoBright(@NonNull Context c, boolean auto) {
        prefs(c).edit().putBoolean(KEY_AUTO, auto).apply();
        if (!auto && paused) {                                  // checking is off: back to the setting
            paused = false;
            apply(c.getApplicationContext(), null);
        }
    }

    // ── The light check ──────────────────────────────────────────────────

    /** Counts screens in front, so we know when the app itself is opened (0 → 1). */
    private static void watch(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(@NonNull Activity a) {
                if (started++ == 0) check(app);
            }
            @Override public void onActivityStopped(@NonNull Activity a) {
                if (started > 0) started--;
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

    /** Read the light for about a second (the median of what comes in) and pause / resume to match. */
    private static void check(@NonNull Application app) {
        if (measuring || !on(app) || !autoBright(app)) return;
        SensorManager sm = app.getSystemService(SensorManager.class);
        Sensor light = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_LIGHT);
        if (light == null) return;
        measuring = true;
        Handler main = new Handler(Looper.getMainLooper());
        List<Float> lux = Collections.synchronizedList(new ArrayList<>());
        SensorEventListener l = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                if (e.values.length > 0) lux.add(e.values[0]);
            }
            @Override public void onAccuracyChanged(Sensor s, int a) { }
        };
        sm.registerListener(l, light, SensorManager.SENSOR_DELAY_NORMAL, main);
        main.postDelayed(() -> {
            sm.unregisterListener(l);
            measuring = false;
            List<Float> got;
            synchronized (lux) {
                got = new ArrayList<>(lux);
            }
            if (got.isEmpty() || !on(app)) return;              // some sensors only report on change
            Collections.sort(got);
            boolean bright = got.get(got.size() / 2) >= BRIGHT_LUX;
            if (bright == paused) return;
            paused = bright;
            apply(app, bright ? app.getString(R.string.super_dark_paused) : null);
        }, SAMPLE_MS);
    }

    /** Switch what's showing to match (setting and pause), and redraw the screen in front. */
    private static void apply(@NonNull Context app, @Nullable String say) {
        boolean show = on(app) && !paused;
        if (show == ThemeTokens.superDark()) return;
        ThemeTokens.setSuperDark(app, show);
        Activity a = front == null ? null : front.get();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            a.getWindow().setWindowAnimations(android.R.style.Animation_Toast);   // a soft fade, not a flash
            a.recreate();
        }
        if (say != null) Toast.makeText(app, say, Toast.LENGTH_SHORT).show();
    }
}
