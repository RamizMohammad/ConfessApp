package in.mohammad.ramiz.confess.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.analytics.FirebaseAnalytics;

import java.util.EnumMap;
import java.util.Map;

/**
 * Google Analytics (Firebase) — how Confess is used, never what anyone wrote.
 *
 * What goes to Google: event names and a few fixed labels (which tab, which kind of confession,
 * which reaction), screens, the app version, the phone model and OS, and a rough country from
 * the IP (Google's default). Never: confession / response / DM text, aliases, user ids, emails,
 * search words, map location, the advertising ID or Android ID. No user id is ever set.
 *
 * Events come from one place, {@link in.mohammad.ramiz.confess.data.api.AnalyticsInterceptor}
 * (successful API calls), plus home tabs from HomeActivity.
 *
 * On by default with an off switch (Settings → Lock & privacy → Share usage stats). Off stops
 * collection and deletes what's on the phone (resetAnalyticsData). The manifest keeps collection
 * off until {@link #init} applies the reader's choice, so nothing is sent before it.
 */
public final class Analytics {

    private static final String PREFS = "analytics";
    private static final String K_ON = "share_usage";

    @Nullable private static FirebaseAnalytics fa;
    private static volatile boolean on;

    private Analytics() { }

    /** ConfessApp.onCreate. */
    public static void init(@NonNull Context c) {
        Context app = c.getApplicationContext();
        try {
            fa = FirebaseAnalytics.getInstance(app);
        } catch (RuntimeException e) {
            fa = null;                                        // no google-services config: stays off
            return;
        }
        apply(app, enabled(app));
    }

    public static boolean enabled(@NonNull Context c) {
        return prefs(c).getBoolean(K_ON, true);
    }

    /** Settings switch. Off also wipes the analytics data kept on this phone. */
    public static void setEnabled(@NonNull Context c, boolean enabled) {
        prefs(c).edit().putBoolean(K_ON, enabled).apply();
        apply(c.getApplicationContext(), enabled);
        if (!enabled && fa != null) fa.resetAnalyticsData();
    }

    private static void apply(@NonNull Context c, boolean enabled) {
        on = enabled;
        if (fa == null) return;
        Map<FirebaseAnalytics.ConsentType, FirebaseAnalytics.ConsentStatus> consent =
                new EnumMap<>(FirebaseAnalytics.ConsentType.class);
        consent.put(FirebaseAnalytics.ConsentType.ANALYTICS_STORAGE,
                enabled ? FirebaseAnalytics.ConsentStatus.GRANTED : FirebaseAnalytics.ConsentStatus.DENIED);
        consent.put(FirebaseAnalytics.ConsentType.AD_STORAGE, FirebaseAnalytics.ConsentStatus.DENIED);
        consent.put(FirebaseAnalytics.ConsentType.AD_USER_DATA, FirebaseAnalytics.ConsentStatus.DENIED);
        consent.put(FirebaseAnalytics.ConsentType.AD_PERSONALIZATION, FirebaseAnalytics.ConsentStatus.DENIED);
        fa.setConsent(consent);
        fa.setAnalyticsCollectionEnabled(enabled);
        fa.setUserId(null);                                  // never: anonymity first
    }

    /** One event. {@code params}: short fixed labels only (see the class comment). */
    public static void event(@NonNull String name, @Nullable Bundle params) {
        FirebaseAnalytics f = fa;
        if (!on || f == null) return;
        try {
            f.logEvent(name, params);
        } catch (RuntimeException ignored) { }
    }

    public static void event(@NonNull String name) {
        event(name, null);
    }

    /** A page that isn't its own Activity (home tabs). */
    public static void screen(@NonNull String name, @NonNull String screenClass) {
        Bundle b = new Bundle();
        b.putString(FirebaseAnalytics.Param.SCREEN_NAME, name);
        b.putString(FirebaseAnalytics.Param.SCREEN_CLASS, screenClass);
        event(FirebaseAnalytics.Event.SCREEN_VIEW, b);
    }

    /** A reader's setup choice (e.g. bottom bar floating / docked). Fixed values only. */
    public static void property(@NonNull String name, @Nullable String value) {
        FirebaseAnalytics f = fa;
        if (!on || f == null) return;
        try {
            f.setUserProperty(name, value);
        } catch (RuntimeException ignored) { }
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
