package in.mohammad.ramiz.confess.data.map;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ConfessApp;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.MapModels;
import retrofit2.Call;

/**
 * Confess Map calls, plus a small local copy of my map settings (for the Me card's line and to
 * know whether to send a place at all). The place sent is the phone's coarse position; the server
 * blurs it to a ~2 km cell before keeping it.
 */
public final class MapRepository {

    private static final String PREFS = "confess_map";

    public Call<MapModels.Settings> settings(@NonNull ApiCallback<MapModels.Settings> cb) {
        return Calls.enqueue(ApiClient.api().mapSettings(), remember(cb));
    }

    public Call<MapModels.Settings> save(@Nullable Boolean enabled, @Nullable Boolean ghost, @Nullable String audience,
                                         @NonNull ApiCallback<MapModels.Settings> cb) {
        return Calls.enqueue(ApiClient.api().saveMapSettings(new MapModels.SettingsRequest(enabled, ghost, audience)),
                remember(cb));
    }

    /** Set ("chai" …) or clear ("") my mood badge. */
    public Call<MapModels.Settings> saveMood(@NonNull String mood, @NonNull ApiCallback<MapModels.Settings> cb) {
        MapModels.SettingsRequest r = new MapModels.SettingsRequest(null, null, null);
        r.mood = mood;
        return Calls.enqueue(ApiClient.api().saveMapSettings(r), remember(cb));
    }

    public Call<MapModels.Friends> friends(@NonNull ApiCallback<MapModels.Friends> cb) {
        return Calls.enqueue(ApiClient.api().mapFriends(), cb);
    }

    public Call<MapModels.AreaPosts> area(double lat, double lng, double km, @NonNull ApiCallback<MapModels.AreaPosts> cb) {
        return Calls.enqueue(ApiClient.api().mapArea(lat, lng, km), cb);
    }

    public Call<MapModels.Settings> sendPlace(double lat, double lng, @NonNull ApiCallback<MapModels.Settings> cb) {
        return Calls.enqueue(ApiClient.api().mapLocation(new MapModels.LocationRequest(lat, lng)), remember(cb));
    }

    public Call<MapModels.View> view(double minLat, double minLng, double maxLat, double maxLng, double zoom,
                                     @NonNull ApiCallback<MapModels.View> cb) {
        return Calls.enqueue(ApiClient.api().mapView(minLat, minLng, maxLat, maxLng, zoom), new ApiCallback<MapModels.View>() {
            @Override public void onSuccess(MapModels.View v) {
                if (v.settings != null) store(v.settings);
                cb.onSuccess(v);
            }
            @Override public void onError(ApiException e) { cb.onError(e); }
        });
    }

    private ApiCallback<MapModels.Settings> remember(@NonNull ApiCallback<MapModels.Settings> cb) {
        return new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings s) {
                store(s);
                cb.onSuccess(s);
            }
            @Override public void onError(ApiException e) { cb.onError(e); }
        };
    }

    // ── Local copy (Me card, whether to send a place) ─────────────────────

    public static void store(@NonNull MapModels.Settings s) {
        prefs().edit().putBoolean("enabled", s.enabled).putBoolean("ghost", s.ghost)
                .putString("audience", s.audience == null ? MapModels.EVERYONE : s.audience).apply();
    }

    @NonNull
    public static MapModels.Settings cached() {
        SharedPreferences p = prefs();
        MapModels.Settings s = new MapModels.Settings();
        s.enabled = p.getBoolean("enabled", false);
        s.ghost = p.getBoolean("ghost", false);
        s.audience = p.getString("audience", MapModels.EVERYONE);
        return s;
    }

    /** Sign-out: forget the local copy. */
    public static void wipe(@NonNull Context c) {
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    private static SharedPreferences prefs() {
        return ConfessApp.getAppContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
