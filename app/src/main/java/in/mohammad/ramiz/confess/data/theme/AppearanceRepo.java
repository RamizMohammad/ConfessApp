package in.mohammad.ramiz.confess.data.theme;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import retrofit2.Response;

/**
 * Live themes on this phone (server 4.4): what the server says this person should look like,
 * kept on disk so it works offline and from the very first frame.
 *
 *   fetch     GET /appearance (signed in) or /appearance/public, with the last ETag (304 = same).
 *             On app start, when the app comes back to the front, after `checkAfter`, and when the
 *             silent FCM message {type: appearance_changed} arrives on topic "appearance".
 *   switch    the answer carries the current theme AND the next one; which one is live is worked
 *             out from the clock every time, so a scheduled theme starts on time with no network.
 *   assets    images of the current + next theme are downloaded ahead, checked against their
 *             SHA-256, and drawn from disk (ThemeAssets).
 *   failsafe  if the app dies twice in a row within 15 s of starting with a theme, that theme
 *             version is switched off on this phone (built-in look) until the server sends a newer one.
 *   reader    anything the reader set themselves (bottom bar, Me page, paper tone) wins.
 */
public final class AppearanceRepo {

    private static final String TAG = "Appearance";
    public static final String PLATFORM = "android";
    public static final String FCM_TOPIC = "appearance";
    private static final String PREFS = "appearance_live";
    private static final String CACHE = "appearance.json";
    private static final long MIN_GAP_MS = 60_000;           // never refetch more than once a minute
    private static final long BOOT_OK_MS = 15_000;

    private static volatile AppearanceRepo instance;

    @NonNull private final Context app;
    @NonNull private final SharedPreferences prefs;
    @NonNull private final ExecutorService io = Executors.newSingleThreadExecutor();
    @NonNull private final Handler main = new Handler(Looper.getMainLooper());
    @NonNull private final MutableLiveData<Appearance> live = new MutableLiveData<>(null);

    @Nullable private Appearance theme;      // from the last answer
    @Nullable private Appearance next;
    private long checkAfterMs = 3_600_000;
    private long lastFetch;
    private int started;                     // activities on screen
    @NonNull private final Runnable tick = this::onTick;
    @NonNull private final Runnable recheck = () -> refresh(false);

    private AppearanceRepo(@NonNull Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @NonNull
    public static AppearanceRepo get() {
        AppearanceRepo r = instance;
        if (r == null) throw new IllegalStateException("AppearanceRepo.init() not called");
        return r;
    }

    /** From Application.onCreate, before any Activity: the cached theme is live from the first frame. */
    public static void init(@NonNull Application application) {
        if (instance != null) return;
        AppearanceRepo r = new AppearanceRepo(application);
        instance = r;
        r.loadCache();
        r.bootGuard();
        r.apply();
        application.registerActivityLifecycleCallbacks(r.lifecycle);
        try {
            FirebaseMessaging.getInstance().subscribeToTopic(FCM_TOPIC);
        } catch (RuntimeException e) {
            Log.w(TAG, "topic subscribe failed", e);
        }
    }

    // ── Reading ───────────────────────────────────────────────────────────

    /** The theme live on this phone now (null = built-in). Observe to redraw parts that can change live. */
    @NonNull
    public LiveData<Appearance> live() {
        return live;
    }

    /** Which theme is live right now — from the clock, so it works offline. */
    @Nullable
    private Appearance effective(long now) {
        Appearance cur = theme != null && theme.liveAt(now) ? theme : null;
        if (next != null && next.liveAt(now) && (cur == null || next.priority >= cur.priority)) cur = next;
        if (cur != null && disabledStamp().equals(cur.stamp())) return null;
        return cur;
    }

    // ── Fetching ──────────────────────────────────────────────────────────

    /** Ask the server (now unless asked in the last minute; force = the silent push said so). */
    public void refresh(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - lastFetch < MIN_GAP_MS) return;
        lastFetch = now;
        io.execute(this::fetch);
    }

    private void fetch() {
        try {
            boolean signedIn = SessionManager.get().isSignedIn();
            String etag = prefs.getString(signedIn ? "etag" : "etag_public", null);
            AppearanceApi api = signedIn ? ApiClient.appearance() : ApiClient.appearancePublic();
            Response<JsonObject> res = (signedIn
                    ? api.mine(PLATFORM, BuildConfig.VERSION_CODE, etag)
                    : api.everyone(PLATFORM, BuildConfig.VERSION_CODE, etag)).execute();
            if (res.code() == 304) {
                main.post(this::apply);
                return;
            }
            JsonObject body = res.body();
            if (!res.isSuccessful() || body == null) return;
            String tag = body.has("etag") && body.get("etag").isJsonPrimitive() ? "\"" + body.get("etag").getAsString() + "\"" : null;
            // Download first, switch after: a banner never shows without its image.
            Appearance t = Appearance.of(body.get("theme")), n = Appearance.of(body.get("next"));
            ThemeAssets.fetch(app, t);
            ThemeAssets.fetch(app, n);
            writeCache(body);
            prefs.edit().putString(signedIn ? "etag" : "etag_public", tag)
                    .putString(signedIn ? "etag_public" : "etag", null)   // the other one is stale now
                    .apply();
            main.post(() -> {
                adopt(body);
                apply();
            });
        } catch (Exception e) {                                  // offline, TLS, anything: keep what we have
            Log.w(TAG, "fetch failed: " + e.getClass().getSimpleName());
        }
    }

    private void adopt(@NonNull JsonObject body) {
        theme = Appearance.of(body.get("theme"));
        next = Appearance.of(body.get("next"));
        JsonElement ca = body.get("checkAfter");
        long s = ca != null && ca.isJsonPrimitive() ? ca.getAsLong() : 3600;
        checkAfterMs = Math.max(30, Math.min(s, 3600)) * 1000L;
    }

    /** Work out what's live now, hand it to ThemeTokens and observers, and plan the next look. */
    private void apply() {
        long now = System.currentTimeMillis();
        Appearance eff = effective(now);
        ThemeTokens.set(app, eff);
        live.setValue(eff);                 // also when only the time moved (banner windows)
        schedule(now);
    }

    private void schedule(long now) {
        main.removeCallbacks(tick);
        long wake = Long.MAX_VALUE;
        for (Appearance a : new Appearance[]{theme, next}) {
            if (a == null) continue;
            if (a.startsAt > now) wake = Math.min(wake, a.startsAt);
            if (a.endsAt > now) wake = Math.min(wake, a.endsAt);
        }
        if (wake != Long.MAX_VALUE) main.postDelayed(tick, Math.max(1000, wake - now + 500));
        main.removeCallbacks(recheck);
        if (started > 0) main.postDelayed(recheck, checkAfterMs);
    }

    private void onTick() {
        apply();
    }

    // ── Banners ───────────────────────────────────────────────────────────

    public boolean dismissed(@NonNull String packId, @NonNull String bannerId) {
        return prefs.getStringSet("dismissed", new HashSet<>()).contains(packId + "/" + bannerId);
    }

    public void dismiss(@NonNull String packId, @NonNull String bannerId) {
        Set<String> s = new HashSet<>(prefs.getStringSet("dismissed", new HashSet<>()));
        s.add(packId + "/" + bannerId);
        prefs.edit().putStringSet("dismissed", s).apply();
        if (!SessionManager.get().isSignedIn()) return;
        io.execute(() -> {
            try {
                JsonObject b = new JsonObject();
                b.addProperty("packId", packId);
                b.addProperty("bannerId", bannerId);
                ApiClient.appearance().dismiss(b).execute();
            } catch (Exception e) {
                Log.w(TAG, "dismiss failed: " + e.getClass().getSimpleName());
            }
        });
    }

    /** From SessionManager.clear(); safe before init (then there's nothing to forget). */
    public static void onSignedOut() {
        AppearanceRepo r = instance;
        if (r != null) r.reset();
    }

    /** Signed out / another account: forget the old answer (next fetch asks again from scratch). */
    public void reset() {
        prefs.edit().remove("etag").remove("etag_public").remove("dismissed").apply();
        lastFetch = 0;
        refresh(true);
    }

    // ── Disk ──────────────────────────────────────────────────────────────

    private void loadCache() {
        try {
            File f = new File(app.getFilesDir(), CACHE);
            if (!f.exists()) return;
            JsonElement e = JsonParser.parseString(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            if (e.isJsonObject()) adopt(e.getAsJsonObject());
        } catch (Exception e) {
            Log.w(TAG, "cache unreadable", e);
        }
    }

    private void writeCache(@NonNull JsonObject body) {
        File tmp = new File(app.getFilesDir(), CACHE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(new File(app.getFilesDir(), CACHE));
    }

    // ── Failsafe ──────────────────────────────────────────────────────────

    @NonNull
    private String disabledStamp() {
        return prefs.getString("disabled", "");
    }

    /**
     * "boot" holds the theme a start began with until it has run 15 s. Still there at the next
     * start = that start died early; twice in a row = switch that theme version off here.
     */
    private void bootGuard() {
        Appearance eff = effective(System.currentTimeMillis());
        String pending = prefs.getString("boot", "");
        int strikes = prefs.getInt("strikes", 0);
        SharedPreferences.Editor ed = prefs.edit();
        if (eff != null && pending.equals(eff.stamp())) {
            strikes++;
            if (strikes >= 2) {
                Log.w(TAG, "theme " + eff.stamp() + " switched off after early crashes");
                ed.putString("disabled", eff.stamp());
                strikes = 0;
            }
        } else {
            strikes = 0;
        }
        Appearance now = effective(System.currentTimeMillis());
        ed.putInt("strikes", strikes).putString("boot", now == null ? "" : now.stamp()).apply();
        main.postDelayed(() -> prefs.edit().putString("boot", "").putInt("strikes", 0).apply(), BOOT_OK_MS);
    }

    // ── Foreground ────────────────────────────────────────────────────────

    private final Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
        @Override public void onActivityStarted(@NonNull Activity a) {
            if (started++ == 0) {
                apply();                    // the clock may have moved a theme on while away
                refresh(false);
            }
        }
        @Override public void onActivityStopped(@NonNull Activity a) {
            if (--started <= 0) {
                started = 0;
                main.removeCallbacks(recheck);
            }
        }
        @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
        @Override public void onActivityResumed(@NonNull Activity a) { }
        @Override public void onActivityPaused(@NonNull Activity a) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
        @Override public void onActivityDestroyed(@NonNull Activity a) { }
    };
}
