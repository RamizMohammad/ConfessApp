package in.mohammad.ramiz.confess.core;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.crashlytics.FirebaseCrashlytics;
import com.google.firebase.perf.FirebasePerformance;
import com.google.firebase.perf.metrics.Trace;

import in.mohammad.ramiz.confess.BuildConfig;

/**
 * Crashlytics (crashes, ANRs, Release Monitoring) and Performance Monitoring (app start, screen
 * rendering, network timings, our own traces) — how Confess behaves, never what anyone wrote.
 *
 * What goes to Google: stack traces, the phone model and OS, app version, which screen and home
 * tab were open, a few fixed setup keys (super dark on/off), and request timings by URL pattern.
 * Never: confession / response / DM text, aliases, user ids, emails, search words or location.
 * No user id is ever set.
 *
 * On by default with an off switch (Settings → Lock & privacy → Send crash reports). Debug builds
 * send nothing. The manifest keeps both off until {@link #init} applies the reader's choice.
 */
public final class Telemetry {

    private static final String PREFS = "telemetry";
    private static final String K_ON = "crash_reports";

    private static volatile boolean on;
    @Nullable private static FirebaseCrashlytics crashlytics;
    @Nullable private static FirebasePerformance perf;

    private Telemetry() { }

    /** ConfessApp.onCreate, first thing (so a crash during start-up is still caught). */
    public static void init(@NonNull Application app) {
        try {
            crashlytics = FirebaseCrashlytics.getInstance();
            perf = FirebasePerformance.getInstance();
        } catch (RuntimeException e) {
            crashlytics = null;                                 // no google-services config: stays off
            perf = null;
            return;
        }
        apply(enabled(app));
        key("version", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
        key("letty_beta", BuildConfig.LETTY_BETA);
        key("super_dark", in.mohammad.ramiz.confess.data.theme.SuperDark.on(app));

        // Breadcrumbs: which screens were open before a crash (class names only)
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(@NonNull Activity a) {
                String name = a.getClass().getSimpleName();
                log("open " + name);
                key("screen", name);
            }
            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle s) { }
            @Override public void onActivityStarted(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivityStopped(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle s) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    public static boolean enabled(@NonNull Context c) {
        return prefs(c).getBoolean(K_ON, true);
    }

    /** Settings switch. Off also drops crash reports not sent yet. */
    public static void setEnabled(@NonNull Context c, boolean enabled) {
        prefs(c).edit().putBoolean(K_ON, enabled).apply();
        apply(enabled);
        FirebaseCrashlytics fc = crashlytics;
        if (!enabled && fc != null) {
            try {
                fc.deleteUnsentReports();
            } catch (RuntimeException ignored) { }
        }
    }

    private static void apply(boolean enabled) {
        boolean send = enabled && !BuildConfig.DEBUG;
        on = send;
        try {
            if (crashlytics != null) crashlytics.setCrashlyticsCollectionEnabled(send);
            if (perf != null) perf.setPerformanceCollectionEnabled(send);
        } catch (RuntimeException ignored) { }
    }

    /** A line in the next crash report's log (short, fixed words — never what someone wrote). */
    public static void log(@NonNull String line) {
        FirebaseCrashlytics fc = crashlytics;
        if (!on || fc == null) return;
        try {
            fc.log(line);
        } catch (RuntimeException ignored) { }
    }

    /** A fixed fact shown with crash reports (screen, tab, a setting). */
    public static void key(@NonNull String name, @NonNull String value) {
        FirebaseCrashlytics fc = crashlytics;
        if (!on || fc == null) return;
        try {
            fc.setCustomKey(name, value);
        } catch (RuntimeException ignored) { }
    }

    public static void key(@NonNull String name, boolean value) {
        FirebaseCrashlytics fc = crashlytics;
        if (!on || fc == null) return;
        try {
            fc.setCustomKey(name, value);
        } catch (RuntimeException ignored) { }
    }

    /** Something went wrong but the app carried on (e.g. an answer we couldn't read). */
    public static void nonFatal(@NonNull Throwable t) {
        FirebaseCrashlytics fc = crashlytics;
        if (!on || fc == null) return;
        try {
            fc.recordException(t);
        } catch (RuntimeException ignored) { }
    }

    /** Start a custom trace ("story_tray_load" …); pass it to {@link #stop}. Null while off. */
    @Nullable
    public static Trace trace(@NonNull String name) {
        FirebasePerformance p = perf;
        if (!on || p == null) return null;
        try {
            Trace t = p.newTrace(name);
            t.start();
            return t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** End a trace with how it went ("ok" · "error"). */
    public static void stop(@Nullable Trace t, @NonNull String outcome) {
        if (t == null) return;
        try {
            t.putAttribute("outcome", outcome);
            t.stop();
        } catch (RuntimeException ignored) { }
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
