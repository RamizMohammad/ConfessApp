package in.mohammad.ramiz.confess.ui.map;

import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.GridLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.snackbar.Snackbar;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.HeatmapLayer;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.Point;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.map.MapRepository;
import in.mohammad.ramiz.confess.data.model.MapModels;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.PostPage;
import in.mohammad.ramiz.confess.databinding.ActivityConfessMapBinding;
import in.mohammad.ramiz.confess.databinding.ItemMapFriendBinding;
import in.mohammad.ramiz.confess.databinding.ItemSearchConfessionBinding;
import in.mohammad.ramiz.confess.databinding.SheetMapAreaBinding;
import in.mohammad.ramiz.confess.databinding.SheetMapMoodsBinding;
import in.mohammad.ramiz.confess.databinding.SheetMapSettingsBinding;
import in.mohammad.ramiz.confess.databinding.ViewMapAudienceBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Aura;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.feed.Moods;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import retrofit2.Call;

/**
 * Confess Map (server 4.8). Our own night style (assets/map/confess_style.json: no shops, POIs or road
 * names — only cities and countries) on OpenFreeMap tiles, with:
 *
 *   people    aura pins with an amber glow — already blurred to their ~500 m area by the server
 *   crowds    amber circles with a count (≥ 3 people; the only thing shown while off or a ghost)
 *   me        my pin, with a paper ring and a "you are here" ripple
 *   heat      far out, crowds melt into an amber heat glow; closer in they become numbered circles
 *   pulse     every pin breathes softly (one animator, paused with the activity)
 *
 * 4.9 (Snapchat-like): a mood badge on my pin (☕ 🎧 🥺 💔 🎉 …), a tray of friends on the map (tap to fly),
 * a richer pin card (mood · latest confession · Whisper · Profile), and "Around here" — tap a crowd or
 * long-press anywhere to read recent confessions from that area (only people who share with everyone).
 *
 * Opt-in: the first visit asks (who can see me: everyone · followers · mutuals). Ghost (top) hides me
 * and hides everyone from me. My place is sent only while the map is open, on and not a ghost — a
 * coarse (network) position, never precise, never in the background. Zoom stops at city level.
 *
 * Dec 2026: the locate button always flies to me (it used to only the first time); a fix that comes
 * before the map is ready waits for it. "Look around" (the compass button): the map turns and tilts
 * with the phone (rotation-vector sensor, smoothed) — flat shows the map from above, raising the phone
 * tilts it towards the horizon, turning yourself turns the map. Off on pause; nothing is sent.
 */
public class ConfessMapActivity extends BaseActivity {

    private static final String SRC_PEOPLE = "people-src", SRC_CROWDS = "crowds-src", SRC_ME = "me-src";
    private static final String L_PEOPLE = "people", L_CROWDS = "crowds", L_CROWD_COUNT = "crowd-count", L_ME = "me",
            L_AREAS = "areas", L_HEAT = "heat", L_PULSE = "pulse", L_RIPPLE = "ripple";
    /** Heat far out, circles closer in. */
    private static final float HEAT_UNTIL = 8.5f;
    private static final long FRIENDS_EVERY_MS = 30_000;
    /** 3D buildings need street zoom; past PIN_ZOOM pins become ~500 m area glows (never a pin on a rooftop). */
    private static final double MAX_ZOOM = 16.5;
    private static final float PIN_ZOOM = 15f;
    private static final double TILT_3D = 55.0;
    private static final LatLng INDIA = new LatLng(22.5, 79.0);

    private ActivityConfessMapBinding b;
    private final MapRepository repo = new MapRepository();
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private MapLibreMap map;
    @Nullable private Style style;
    @Nullable private Call<MapModels.View> viewCall;
    private MapModels.Settings settings = MapRepository.cached();
    private final Map<String, MapModels.Pin> pins = new HashMap<>();
    private final Set<String> icons = new HashSet<>();
    private boolean centredOnMe;
    /** The locate button was tapped: fly to the next fix even if we've centred before. */
    private boolean flyToMe;
    /** A fix that came before the map was ready (flown to once it is). */
    @Nullable private LatLng pendingFly;
    @Nullable private LatLng lastFix;
    private long lastFixAt;
    // Look around (gyro): the map follows the phone's heading and tilt.
    private boolean gyroOn;
    @Nullable private android.hardware.SensorManager sensors;
    @Nullable private android.hardware.SensorEventListener gyroListener;
    private float gyroBearing = Float.NaN, gyroTilt = 0f;
    private long gyroDrawnAt;
    @Nullable private CancellationSignal locating;
    private final Runnable refresh = this::loadView;
    @Nullable private ValueAnimator pulse;
    private final List<MapModels.Pin> friends = new ArrayList<>();
    private final FriendsAdapter friendsAdapter = new FriendsAdapter();
    private long friendsAt;
    @Nullable private Boolean trayState;
    @Nullable private Call<PostPage> latestCall;
    @Nullable private BottomSheetDialog areaSheet;

    private final ActivityResultLauncher<String> locationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) locate();
                else Snackbar.make(b.root, R.string.map_need_permission, Snackbar.LENGTH_LONG)
                        .setAction(R.string.map_open_settings, v -> startActivity(new Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))))
                        .show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MapLibre.getInstance(this);
        b = ActivityConfessMapBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottomBar, false);
        liftCards();

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.settings.setOnClickListener(v -> openSettings());
        b.ghost.setOnClickListener(v -> toggleGhost());
        b.locate.setOnClickListener(v -> {
            Haptics.tick(this);
            if (!settings.enabled || settings.ghost) { showIntro(true); return; }
            flyToMe = true;
            // A fix from the last few minutes: go there now; a fresh one follows and settles it.
            if (lastFix != null && System.currentTimeMillis() - lastFixAt < 5 * 60_000L) flyTo(lastFix);
            locate();
        });
        b.gyro.setOnClickListener(v -> toggleGyro());
        b.status.setOnClickListener(v -> openSettings());
        b.view3d.setOnClickListener(v -> toggle3d());
        b.pinProfile.setOnClickListener(v -> {
            Object alias = b.pinCard.getTag();
            if (alias instanceof String) Nav.profile(this, (String) alias);
        });
        b.pinWhisper.setOnClickListener(v -> {
            Object alias = b.pinCard.getTag();
            if (alias instanceof String) Nav.chat(this, null, (String) alias);
        });
        b.mood.setOnClickListener(v -> openMoods());
        b.tray.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        b.tray.setAdapter(friendsAdapter);
        b.introLater.setOnClickListener(v -> {
            getSharedPreferences("confess_map_ui", MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            fade(b.intro, false);
        });
        b.introOn.setOnClickListener(v -> turnOn(selectedAudience(b.introAudience)));
        selectAudience(b.introAudience, MapModels.EVERYONE);
        render();

        b.map.onCreate(savedInstanceState);
        b.map.getMapAsync(m -> {
            map = m;
            m.getUiSettings().setRotateGesturesEnabled(true);           // 3D: twist and tilt (two fingers)
            m.getUiSettings().setTiltGesturesEnabled(true);
            m.getUiSettings().setCompassEnabled(true);                  // tap to face north again
            m.getUiSettings().setCompassFadeFacingNorth(true);
            m.getUiSettings().setCompassMargins(0, Math.round(120 * getResources().getDisplayMetrics().density),
                    Math.round(16 * getResources().getDisplayMetrics().density), 0);
            m.getUiSettings().setLogoEnabled(false);
            m.getUiSettings().setAttributionTintColor(ContextCompat.getColor(this, R.color.text_muted));
            m.setMaxZoomPreference(MAX_ZOOM);
            m.setMinZoomPreference(1.5);
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(INDIA, 3.6));
            m.setStyle(new Style.Builder().fromJson(styleJson()), s -> {
                style = s;
                addLayers(s);
                m.addOnCameraIdleListener(() -> {
                    main.removeCallbacks(refresh);
                    main.postDelayed(refresh, 250);
                    render3dButton();
                });
                m.addOnMapClickListener(this::onMapTap);
                m.addOnMapLongClickListener(p -> {                          // long-press: what's confessed around here
                    Haptics.tick(this);
                    openArea(p, areaKm(m.getCameraPosition().zoom));
                    return true;
                });
                startPulse();
                loadView();
                if (pendingFly != null) { LatLng p = pendingFly; pendingFly = null; flyTo(p); }
            });
        });

        repo.settings(new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings s) {
                if (isFinishing()) return;
                settings = s;
                render();
                if (!s.enabled) showIntro(false);
                else if (!s.ghost) locate();
            }
            @Override public void onError(ApiException e) {
                if (!isFinishing()) Snackbar.make(b.root, e.userMessage(ConfessMapActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    // ── Joining · ghost · settings ────────────────────────────────────────

    private void showIntro(boolean evenIfAsked) {
        boolean asked = getSharedPreferences("confess_map_ui", MODE_PRIVATE).getBoolean("asked", false);
        if (asked && !evenIfAsked) return;
        b.pinCard.setVisibility(View.GONE);
        fade(b.intro, true);
    }

    private void turnOn(@NonNull String audience) {
        Haptics.click(this);
        b.introOn.setEnabled(false);
        repo.save(true, false, audience, new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings s) {
                b.introOn.setEnabled(true);
                settings = s;
                fade(b.intro, false);
                render();
                locate();
            }
            @Override public void onError(ApiException e) {
                b.introOn.setEnabled(true);
                Snackbar.make(b.root, e.userMessage(ConfessMapActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void toggleGhost() {
        if (!settings.enabled) { showIntro(true); return; }
        Haptics.tick(this);
        boolean ghost = !settings.ghost;
        repo.save(null, ghost, null, new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings s) {
                settings = s;
                render();
                Snackbar.make(b.root, ghost ? R.string.map_ghost_on : R.string.map_ghost_off, Snackbar.LENGTH_SHORT).show();
                if (!ghost) locate(); else loadView();
            }
            @Override public void onError(ApiException e) {
                Snackbar.make(b.root, e.userMessage(ConfessMapActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void openSettings() {
        BottomSheetDialog d = new BottomSheetDialog(this);
        SheetMapSettingsBinding s = SheetMapSettingsBinding.inflate(LayoutInflater.from(this));
        s.enabled.setChecked(settings.enabled);
        s.ghost.setChecked(settings.ghost);
        s.ghost.setEnabled(settings.enabled);
        selectAudience(s.audience, settings.audience);
        s.enabled.setOnCheckedChangeListener((v, on) -> save(on, null, null, s));
        s.ghost.setOnCheckedChangeListener((v, on) -> save(null, on, null, s));
        s.audience.group.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked && !selectedAudience(s.audience).equals(settings.audience)) save(null, null, selectedAudience(s.audience), s);
        });
        d.setContentView(s.getRoot());
        d.show();
    }

    private void save(@Nullable Boolean enabled, @Nullable Boolean ghost, @Nullable String audience,
                      @NonNull SheetMapSettingsBinding s) {
        Haptics.tick(this);
        repo.save(enabled, ghost, audience, new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings fresh) {
                settings = fresh;
                s.ghost.setEnabled(fresh.enabled);
                render();
                if (fresh.enabled && !fresh.ghost && !fresh.hasLocation) locate(); else loadView();
            }
            @Override public void onError(ApiException e) {
                Snackbar.make(s.getRoot(), e.userMessage(ConfessMapActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    /** Status pill + ghost button. */
    private void render() {
        if (!settings.enabled) b.status.setText(R.string.map_status_off);
        else if (settings.ghost) b.status.setText(R.string.map_status_ghost);
        else b.status.setText(getString(R.string.map_status_on, getString(audienceName(settings.audience))));
        b.ghost.setColorFilter(ContextCompat.getColor(this, settings.ghost ? R.color.amber : R.color.text_primary));
        b.ghost.setAlpha(settings.enabled ? 1f : 0.5f);
        String e = MapMoods.emoji(settings.mood);
        b.mood.setText(e != null ? e : getString(R.string.map_mood_none));
        b.mood.setAlpha(settings.enabled && !settings.ghost ? 1f : 0.5f);
        boolean visible = settings.enabled && !settings.ghost;          // on ↔ off / ghost: refresh the tray now
        if (trayState == null || trayState != visible) {
            trayState = visible;
            if (map != null) maybeLoadFriends(true);
        }
    }

    @StringRes
    public static int audienceName(@Nullable String a) {
        if (MapModels.FOLLOWERS.equals(a)) return R.string.map_audience_followers;
        if (MapModels.MUTUALS.equals(a)) return R.string.map_audience_mutuals;
        return R.string.map_audience_everyone;
    }

    private static void selectAudience(@NonNull ViewMapAudienceBinding a, @Nullable String value) {
        int id = MapModels.FOLLOWERS.equals(value) ? a.followers.getId()
                : MapModels.MUTUALS.equals(value) ? a.mutuals.getId() : a.everyone.getId();
        ((MaterialButtonToggleGroup) a.group).check(id);
    }

    @NonNull
    private static String selectedAudience(@NonNull ViewMapAudienceBinding a) {
        int id = ((MaterialButtonToggleGroup) a.group).getCheckedButtonId();
        if (id == a.followers.getId()) return MapModels.FOLLOWERS;
        if (id == a.mutuals.getId()) return MapModels.MUTUALS;
        return MapModels.EVERYONE;
    }

    // ── My place (coarse, only while open, on and not a ghost) ────────────

    private void locate() {
        if (!settings.enabled || settings.ghost) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION);
            return;
        }
        LocationManager lm = getSystemService(LocationManager.class);
        if (lm == null || !lm.isLocationEnabled()) {
            Snackbar.make(b.root, R.string.map_location_off, Snackbar.LENGTH_LONG)
                    .setAction(R.string.map_open_settings, v -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                    .show();
            return;
        }
        b.status.setText(R.string.map_status_locating);
        // 1) A recent fix any provider already has (instant; Xiaomi's fused provider often never answers).
        android.location.Location best = null;
        for (String p : new String[]{LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                if (!lm.hasProvider(p)) continue;
                android.location.Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (SecurityException | IllegalArgumentException ignored) { }
        }
        if (best != null && System.currentTimeMillis() - best.getTime() < 30 * 60_000L) {
            android.util.Log.d("ConfessMap", "last known fix from " + best.getProvider());
            usePlace(best);
            return;
        }
        // 2) Ask for a fresh one: network first (what coarse location is for), then fused, then GPS;
        //    each gets 12 s. 3) Nothing at all → an older last-known fix, or tell the reader.
        List<String> chain = new ArrayList<>();
        for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.FUSED_PROVIDER,
                LocationManager.GPS_PROVIDER}) {
            try {
                if (lm.hasProvider(p) && lm.isProviderEnabled(p)) chain.add(p);
            } catch (IllegalArgumentException ignored) { }
        }
        tryFresh(lm, chain, 0, best);
    }

    private void tryFresh(@NonNull LocationManager lm, @NonNull List<String> chain, int i,
                          @Nullable android.location.Location fallback) {
        if (isFinishing()) return;
        if (i >= chain.size()) {
            if (fallback != null) { usePlace(fallback); return; }
            android.util.Log.w("ConfessMap", "no position from " + chain);
            render();
            Snackbar.make(b.root, R.string.map_no_fix, Snackbar.LENGTH_LONG)
                    .setAction(R.string.map_try_again, v -> locate()).show();
            return;
        }
        String provider = chain.get(i);
        if (locating != null) locating.cancel();
        CancellationSignal signal = new CancellationSignal();
        locating = signal;
        boolean[] done = {false};
        Runnable timeout = () -> {
            if (done[0] || signal.isCanceled()) return;
            done[0] = true;
            signal.cancel();
            android.util.Log.d("ConfessMap", provider + " timed out");
            tryFresh(lm, chain, i + 1, fallback);
        };
        main.postDelayed(timeout, 12_000L);
        try {
            lm.getCurrentLocation(provider, signal, ContextCompat.getMainExecutor(this), loc -> {
                if (done[0]) return;
                done[0] = true;
                main.removeCallbacks(timeout);
                if (locating == signal) locating = null;
                if (loc != null) {
                    android.util.Log.d("ConfessMap", "fresh fix from " + provider);
                    usePlace(loc);
                } else {
                    tryFresh(lm, chain, i + 1, fallback);
                }
            });
        } catch (SecurityException | IllegalArgumentException e) {
            done[0] = true;
            main.removeCallbacks(timeout);
            tryFresh(lm, chain, i + 1, fallback);
        }
    }

    /** A position: go to the area right away (the server's blurred pin follows), and send it to be blurred. */
    private void usePlace(@NonNull android.location.Location loc) {
        if (isFinishing()) return;
        LatLng here = new LatLng(loc.getLatitude(), loc.getLongitude());
        lastFix = here;
        lastFixAt = System.currentTimeMillis();
        if (!centredOnMe || flyToMe) {
            flyToMe = false;
            if (map != null && style != null) flyTo(here);
            else pendingFly = here;                                   // the map isn't ready yet
        }
        repo.sendPlace(loc.getLatitude(), loc.getLongitude(), new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings s) {
                settings = s;
                render();
                if (!s.saved) android.util.Log.w("ConfessMap", "place not kept: enabled=" + s.enabled + " ghost=" + s.ghost);
                loadView();
            }
            @Override public void onError(ApiException e) {
                render();
                Snackbar.make(b.root, e.userMessage(ConfessMapActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    /** To my area, at street level, tilted (keeps the current tilt / heading while looking around). */
    private void flyTo(@NonNull LatLng target) {
        MapLibreMap m = map;
        if (m == null) { pendingFly = target; return; }
        centredOnMe = true;
        org.maplibre.android.camera.CameraPosition now = m.getCameraPosition();
        m.animateCamera(CameraUpdateFactory.newCameraPosition(new org.maplibre.android.camera.CameraPosition.Builder()
                .target(target).zoom(Math.max(13, Math.min(now.zoom, PIN_ZOOM)))
                .tilt(gyroOn ? now.tilt : TILT_3D).bearing(gyroOn ? now.bearing : 0).build()), 1100);
    }

    // ── Look around: the map follows the phone (gyro) ─────────────────────

    private void toggleGyro() {
        Haptics.tick(this);
        if (gyroOn) {
            stopGyro();
            gyroOn = false;
            MapLibreMap m = map;
            if (m != null) m.animateCamera(CameraUpdateFactory.newCameraPosition(
                    new org.maplibre.android.camera.CameraPosition.Builder(m.getCameraPosition()).bearing(0).build()), 500);
            Snackbar.make(b.root, R.string.map_gyro_off, Snackbar.LENGTH_SHORT).show();
        } else {
            if (!startGyro()) {
                Snackbar.make(b.root, R.string.map_gyro_unavailable, Snackbar.LENGTH_LONG).show();
                return;
            }
            gyroOn = true;
            Snackbar.make(b.root, R.string.map_gyro_on, Snackbar.LENGTH_SHORT).show();
        }
        b.gyro.setColorFilter(ContextCompat.getColor(this, gyroOn ? R.color.amber : R.color.text_primary));
    }

    /** Listens to the rotation-vector sensor (gyro + compass, fused by Android); false if the phone has none. */
    private boolean startGyro() {
        if (sensors == null) sensors = getSystemService(android.hardware.SensorManager.class);
        if (sensors == null) return false;
        android.hardware.Sensor s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_ROTATION_VECTOR);
        if (s == null) s = sensors.getDefaultSensor(android.hardware.Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (s == null) return false;
        float[] rot = new float[9];
        gyroBearing = Float.NaN;
        gyroListener = new android.hardware.SensorEventListener() {
            @Override public void onSensorChanged(android.hardware.SensorEvent e) {
                android.hardware.SensorManager.getRotationMatrixFromVector(rot, e.values);
                // Where the phone "looks": its top edge when flat, its back when held up — summed, so the
                // heading never jumps between the two. World axes: x east, y north, z up.
                float fx = rot[1] - rot[2], fy = rot[4] - rot[5];
                if (fx * fx + fy * fy < 1e-4f) return;
                float heading = (float) Math.toDegrees(Math.atan2(fx, fy));
                // How far the back of the phone is raised from facing the ground: 0 (flat) … 90 (upright).
                float raised = 90f + (float) Math.toDegrees(Math.asin(Math.max(-1f, Math.min(1f, -rot[8]))));
                float tilt = Math.max(0f, Math.min(60f, (raised - 10f) * 0.8f));
                if (Float.isNaN(gyroBearing)) gyroBearing = heading;
                float d = ((heading - gyroBearing + 540f) % 360f) - 180f;  // shortest way round
                gyroBearing = (gyroBearing + d * 0.12f + 360f) % 360f;     // smoothed
                gyroTilt += (tilt - gyroTilt) * 0.12f;
                long now = android.os.SystemClock.uptimeMillis();
                if (now - gyroDrawnAt < 32) return;                           // ~30 frames a second is plenty
                gyroDrawnAt = now;
                MapLibreMap m = map;
                if (m == null) return;
                m.moveCamera(CameraUpdateFactory.newCameraPosition(
                        new org.maplibre.android.camera.CameraPosition.Builder(m.getCameraPosition())
                                .bearing(gyroBearing).tilt(gyroTilt).build()));
            }
            @Override public void onAccuracyChanged(android.hardware.Sensor sensor, int accuracy) { }
        };
        return sensors.registerListener(gyroListener, s, android.hardware.SensorManager.SENSOR_DELAY_GAME);
    }

    private void stopGyro() {
        if (sensors != null && gyroListener != null) sensors.unregisterListener(gyroListener);
        gyroListener = null;
    }

    // ── The map ───────────────────────────────────────────────────────────

    private void loadView() {
        MapLibreMap m = map;
        if (m == null || style == null) return;
        LatLngBounds box = m.getProjection().getVisibleRegion().latLngBounds;
        if (viewCall != null) viewCall.cancel();
        viewCall = repo.view(box.getLatSouth(), box.getLonWest(), box.getLatNorth(), box.getLonEast(),
                m.getCameraPosition().zoom, new ApiCallback<MapModels.View>() {
                    @Override public void onSuccess(MapModels.View v) {
                        viewCall = null;
                        if (isFinishing() || style == null) return;
                        if (v.settings != null) { settings = v.settings; render(); }
                        draw(v);
                        maybeLoadFriends(false);
                        if (!centredOnMe && v.me != null && map != null) {
                            centredOnMe = true;
                            main.postDelayed(ConfessMapActivity.this::startPulse, 1300);    // once the camera arrives
                            map.animateCamera(CameraUpdateFactory.newCameraPosition(new org.maplibre.android.camera.CameraPosition.Builder()
                                    .target(new LatLng(v.me.lat, v.me.lng)).zoom(13).tilt(TILT_3D).build()), 1200);
                        }
                    }
                    @Override public void onError(ApiException e) { viewCall = null; }
                });
    }

    private void addLayers(@NonNull Style s) {
        s.addSource(new GeoJsonSource(SRC_CROWDS, FeatureCollection.fromFeatures(new Feature[0])));
        s.addSource(new GeoJsonSource(SRC_PEOPLE, FeatureCollection.fromFeatures(new Feature[0])));
        s.addSource(new GeoJsonSource(SRC_ME, FeatureCollection.fromFeatures(new Feature[0])));
        int amber = ContextCompat.getColor(this, R.color.amber);
        int amberA = amber & 0x00FFFFFF;
        // Far out: a heat glow (weighted by crowd size). It fades as the numbered circles fade in.
        s.addLayer(new HeatmapLayer(L_HEAT, SRC_CROWDS).withProperties(
                PropertyFactory.heatmapWeight(Expression.interpolate(Expression.linear(), Expression.get("count"),
                        Expression.stop(3, 0.25f), Expression.stop(100, 0.7f), Expression.stop(2000, 1f))),
                PropertyFactory.heatmapIntensity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                        Expression.stop(2, 0.8f), Expression.stop(HEAT_UNTIL, 1.6f))),
                PropertyFactory.heatmapRadius(Expression.interpolate(Expression.linear(), Expression.zoom(),
                        Expression.stop(2, 14f), Expression.stop(HEAT_UNTIL, 44f))),
                PropertyFactory.heatmapColor(Expression.interpolate(Expression.linear(), Expression.heatmapDensity(),
                        Expression.stop(0f, Expression.color(amberA)),
                        Expression.stop(0.25f, Expression.color(0x40000000 | amberA)),
                        Expression.stop(0.6f, Expression.color(0xA0000000 | amberA)),
                        Expression.stop(1f, Expression.color(0xFFFFE2A8)))),
                PropertyFactory.heatmapOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                        Expression.stop(HEAT_UNTIL - 0.5f, 0.9f), Expression.stop(HEAT_UNTIL + 0.5f, 0f)))));
        Expression nearOnly = Expression.interpolate(Expression.linear(), Expression.zoom(),
                Expression.stop(HEAT_UNTIL - 0.5f, 0f), Expression.stop(HEAT_UNTIL + 0.5f, 1f));
        s.addLayer(new CircleLayer(L_CROWDS, SRC_CROWDS).withProperties(
                PropertyFactory.circleColor(amber),
                PropertyFactory.circleOpacity(Expression.product(Expression.literal(0.22f), nearOnly)),
                PropertyFactory.circleStrokeOpacity(Expression.product(Expression.literal(0.55f), nearOnly)),
                PropertyFactory.circleBlur(0.35f),
                PropertyFactory.circleStrokeColor(amber),
                PropertyFactory.circleStrokeWidth(1.2f),
                PropertyFactory.circleRadius(Expression.interpolate(Expression.linear(), Expression.get("count"),
                        Expression.stop(3, 16f), Expression.stop(50, 28f), Expression.stop(1000, 46f)))));
        s.addLayer(new SymbolLayer(L_CROWD_COUNT, SRC_CROWDS).withProperties(
                PropertyFactory.textField(Expression.toString(Expression.get("count"))),
                PropertyFactory.textFont(new String[]{"Noto Sans Bold"}),
                PropertyFactory.textSize(13f),
                PropertyFactory.textColor(ContextCompat.getColor(this, R.color.paper)),
                PropertyFactory.textOpacity(nearOnly),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true)));
        // Living pins: a soft breathing halo under every pin (animated in tickPulse), gone past PIN_ZOOM.
        s.addLayer(new CircleLayer(L_PULSE, SRC_PEOPLE).withProperties(
                PropertyFactory.circleColor(amber),
                PropertyFactory.circleOpacity(0f),
                PropertyFactory.circleRadius(18f),
                PropertyFactory.circleBlur(0.6f),
                PropertyFactory.circlePitchAlignment("viewport")));
        // Up close, a person is a soft ~500 m glow, never a pin on some building (pins are 500 m blurs).
        // Radius ≈ 250 m in pixels: 250 m ÷ metres-per-pixel (≈ 2.1 m at zoom 15 around India), doubling per zoom.
        s.addLayer(new CircleLayer(L_AREAS, SRC_PEOPLE).withProperties(
                PropertyFactory.circleColor(amber),
                PropertyFactory.circleBlur(0.85f),
                PropertyFactory.circleOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                        Expression.stop(PIN_ZOOM, 0f), Expression.stop(PIN_ZOOM + 0.8f, 0.22f))),
                PropertyFactory.circleRadius(Expression.interpolate(Expression.exponential(2f), Expression.zoom(),
                        Expression.stop(PIN_ZOOM, 118f), Expression.stop(20f, 118f * 128f))),
                PropertyFactory.circlePitchAlignment("map")));
        s.addLayer(new SymbolLayer(L_PEOPLE, SRC_PEOPLE).withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconOpacity(Expression.interpolate(Expression.linear(), Expression.zoom(),
                        Expression.stop(PIN_ZOOM, 1f), Expression.stop(PIN_ZOOM + 0.8f, 0f))),
                PropertyFactory.iconPitchAlignment("viewport"),
                PropertyFactory.iconSize(Expression.interpolate(Expression.linear(), Expression.zoom(),
                        Expression.stop(3, 0.55f), Expression.stop(10, 0.9f), Expression.stop(13, 1f)))));
        // You are here: a ripple ring that keeps spreading from my pin.
        s.addLayer(new CircleLayer(L_RIPPLE, SRC_ME).withProperties(
                PropertyFactory.circleColor(Color.TRANSPARENT),
                PropertyFactory.circleStrokeColor(ContextCompat.getColor(this, R.color.paper)),
                PropertyFactory.circleStrokeWidth(2f),
                PropertyFactory.circleStrokeOpacity(0f),
                PropertyFactory.circleRadius(20f),
                PropertyFactory.circlePitchAlignment("viewport")));
        s.addLayer(new SymbolLayer(L_ME, SRC_ME).withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)));
    }

    private void draw(@NonNull MapModels.View v) {
        Style s = style;
        if (s == null) return;
        List<Feature> crowds = new ArrayList<>();
        for (MapModels.Cluster c : v.clusters) {
            Feature f = Feature.fromGeometry(Point.fromLngLat(c.lng, c.lat));
            f.addNumberProperty("count", c.count);
            crowds.add(f);
        }
        pins.clear();
        List<Feature> people = new ArrayList<>();
        for (MapModels.Pin p : v.people) {
            String icon = iconFor(s, p, false);
            Feature f = Feature.fromGeometry(Point.fromLngLat(p.lng, p.lat));
            f.addStringProperty("icon", icon);
            f.addStringProperty("alias", p.alias);
            people.add(f);
            pins.put(p.alias, p);
        }
        List<Feature> me = new ArrayList<>();
        if (v.me != null) {
            Feature f = Feature.fromGeometry(Point.fromLngLat(v.me.lng, v.me.lat));
            f.addStringProperty("icon", iconFor(s, v.me, true));
            me.add(f);
        }
        GeoJsonSource sc = s.getSourceAs(SRC_CROWDS), sp = s.getSourceAs(SRC_PEOPLE), sm = s.getSourceAs(SRC_ME);
        if (sc != null) sc.setGeoJson(FeatureCollection.fromFeatures(crowds));
        if (sp != null) sp.setGeoJson(FeatureCollection.fromFeatures(people));
        if (sm != null) sm.setGeoJson(FeatureCollection.fromFeatures(me));
    }

    private boolean onMapTap(@NonNull LatLng point) {
        MapLibreMap m = map;
        if (m == null) return false;
        PointF at = m.getProjection().toScreenLocation(point);
        boolean close = m.getCameraPosition().zoom > PIN_ZOOM + 0.4;          // pins have become area glows
        List<Feature> hit = m.queryRenderedFeatures(at, close ? L_AREAS : L_PEOPLE);
        if (!hit.isEmpty()) {
            String alias = hit.get(0).getStringProperty("alias");
            MapModels.Pin p = alias == null ? null : pins.get(alias);
            if (p != null) { showPin(p); return true; }
        }
        double zoom = m.getCameraPosition().zoom;
        List<Feature> crowd = m.queryRenderedFeatures(at, L_CROWDS);
        if (!crowd.isEmpty() && zoom >= HEAT_UNTIL) {                    // a crowd: what's confessed there
            Haptics.tick(this);
            openArea(point, areaKm(zoom));
            return true;
        }
        android.graphics.RectF near = new android.graphics.RectF(at.x - 40, at.y - 40, at.x + 40, at.y + 40);
        if (zoom < HEAT_UNTIL && !m.queryRenderedFeatures(near, L_HEAT).isEmpty()) {   // the glow: fly closer
            Haptics.tick(this);
            m.animateCamera(CameraUpdateFactory.newLatLngZoom(point, Math.max(HEAT_UNTIL + 1, zoom + 3)), 700);
            return true;
        }
        hidePin();
        return false;
    }

    private void showPin(@NonNull MapModels.Pin p) {
        Haptics.tick(this);
        b.pinCard.setTag(p.alias);
        b.pinAvatar.setAvatar(p.avatar);
        b.pinAvatar.setStoryAlias(p.alias);
        b.pinAlias.setText("@" + p.alias);
        b.pinWhen.setText(getString(R.string.map_pin_around, Formats.relative(p.locatedAt)));
        String e = MapMoods.emoji(p.mood);
        b.pinMood.setVisibility(e != null ? View.VISIBLE : View.GONE);
        if (e != null) b.pinMood.setText(e + "  " + MapMoods.label(p.mood));
        b.pinLatest.setVisibility(View.GONE);
        b.pinLatest.setOnClickListener(null);
        if (latestCall != null) latestCall.cancel();
        final String alias = p.alias;
        latestCall = Calls.enqueue(ApiClient.api().postsByAlias(alias, null, 1), new ApiCallback<PostPage>() {
            @Override public void onSuccess(PostPage page) {
                latestCall = null;
                if (isFinishing() || !alias.equals(b.pinCard.getTag()) || page.posts.isEmpty()) return;
                Post post = page.posts.get(0);
                if (post.sensitive || post.text == null || post.text.trim().isEmpty()) return;
                b.pinLatest.setText("“" + post.text.trim() + "”");
                b.pinLatest.setOnClickListener(v -> Nav.post(ConfessMapActivity.this, post.postId, false));
                b.pinLatest.setVisibility(View.VISIBLE);
            }
            @Override public void onError(ApiException err) { latestCall = null; }
        });
        fade(b.tray, false);
        fade(b.pinCard, true);
    }

    private void hidePin() {
        fade(b.pinCard, false);
        if (!friends.isEmpty()) fade(b.tray, true);
    }

    // ── Living pins ───────────────────────────────────────────────────────

    /** One pulse (halos breathe once, my ripple spreads once), then everything is still again.
     *  Plays when the map opens and when my pin lands. */
    private void startPulse() {
        if (pulse != null) pulse.cancel();
        pulse = ValueAnimator.ofFloat(0f, 1f);
        pulse.setDuration(1600);
        pulse.setInterpolator(new LinearInterpolator());
        pulse.addUpdateListener(a -> tickPulse((float) a.getAnimatedValue()));
        pulse.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) { tickPulse(1f); }
        });
        pulse.start();
    }

    private void tickPulse(float t) {
        Style s = style;
        MapLibreMap m = map;
        if (s == null || m == null || !s.isFullyLoaded()) return;
        double zoom = m.getCameraPosition().zoom;
        float pinsVisible = zoom >= PIN_ZOOM ? 0f : 1f;
        float breathe = (float) (0.5 - 0.5 * Math.cos(t * 2 * Math.PI));          // 0 → 1 → 0
        CircleLayer halo = s.getLayerAs(L_PULSE);
        if (halo != null) halo.setProperties(
                PropertyFactory.circleRadius(16f + 8f * breathe),
                PropertyFactory.circleOpacity(pinsVisible * 0.28f * breathe));
        CircleLayer ripple = s.getLayerAs(L_RIPPLE);
        if (ripple != null) ripple.setProperties(
                PropertyFactory.circleRadius(22f + 38f * t),
                PropertyFactory.circleStrokeOpacity(0.75f * (1f - t)));
    }

    // ── Mood ──────────────────────────────────────────────────────────────

    private void openMoods() {
        Haptics.tick(this);
        if (!settings.enabled || settings.ghost) {
            Snackbar.make(b.root, R.string.map_mood_needs_on, Snackbar.LENGTH_SHORT).show();
            return;
        }
        BottomSheetDialog d = new BottomSheetDialog(this);
        SheetMapMoodsBinding sb = SheetMapMoodsBinding.inflate(LayoutInflater.from(this));
        float dp = getResources().getDisplayMetrics().density;
        for (String key : MapMoods.KEYS) {
            TextView cell = new TextView(this);
            cell.setText(MapMoods.emoji(key) + "\n" + MapMoods.label(key));
            cell.setGravity(android.view.Gravity.CENTER);
            cell.setTextSize(12f);
            cell.setLineSpacing(4 * dp, 1f);
            cell.setTextColor(ContextCompat.getColor(this, key.equals(settings.mood) ? R.color.amber : R.color.text_primary));
            cell.setBackgroundResource(key.equals(settings.mood) ? R.drawable.bg_letty_chip : R.drawable.bg_search_result_card);
            int pad = Math.round(10 * dp);
            cell.setPadding(pad / 2, pad, pad / 2, pad);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            int mg = Math.round(4 * dp);
            lp.setMargins(mg, mg, mg, mg);
            cell.setLayoutParams(lp);
            cell.setOnClickListener(v -> { d.dismiss(); setMood(key); });
            sb.grid.addView(cell);
        }
        sb.clear.setOnClickListener(v -> { d.dismiss(); setMood(""); });
        d.setContentView(sb.getRoot());
        d.show();
    }

    private void setMood(@NonNull String key) {
        Haptics.tick(this);
        settings.mood = key.isEmpty() ? null : key;                     // show it at once
        render();
        repo.saveMood(key, new ApiCallback<MapModels.Settings>() {
            @Override public void onSuccess(MapModels.Settings s) {
                if (isFinishing()) return;
                settings = s;
                render();
                loadView();                                              // redraw my pin with its badge
            }
            @Override public void onError(ApiException e) {
                if (!isFinishing()) Snackbar.make(b.root, e.userMessage(ConfessMapActivity.this), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    // ── Friends tray ──────────────────────────────────────────────────────

    private void maybeLoadFriends(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now - friendsAt < FRIENDS_EVERY_MS) return;
        friendsAt = now;
        if (!settings.enabled || settings.ghost) { showFriends(new ArrayList<>()); return; }
        repo.friends(new ApiCallback<MapModels.Friends>() {
            @Override public void onSuccess(MapModels.Friends f) { if (!isFinishing()) showFriends(f.people); }
            @Override public void onError(ApiException e) { }
        });
    }

    private void showFriends(@NonNull List<MapModels.Pin> list) {
        friends.clear();
        friends.addAll(list);
        friendsAdapter.notifyDataSetChanged();
        if (friends.isEmpty()) fade(b.tray, false);
        else if (b.pinCard.getVisibility() != View.VISIBLE && b.intro.getVisibility() != View.VISIBLE) fade(b.tray, true);
    }

    private void flyTo(@NonNull MapModels.Pin p) {
        MapLibreMap m = map;
        if (m == null) return;
        Haptics.tick(this);
        m.animateCamera(CameraUpdateFactory.newCameraPosition(new org.maplibre.android.camera.CameraPosition.Builder()
                .target(new LatLng(p.lat, p.lng)).zoom(PIN_ZOOM - 2)
                .tilt(m.getCameraPosition().tilt).build()), 1100);
        showPin(p);
    }

    private final class FriendsAdapter extends RecyclerView.Adapter<FriendsAdapter.VH> {
        final class VH extends RecyclerView.ViewHolder {
            final ItemMapFriendBinding h;
            VH(ItemMapFriendBinding h) { super(h.getRoot()); this.h = h; }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new VH(ItemMapFriendBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH vh, int position) {
            MapModels.Pin p = friends.get(position);
            vh.h.avatar.setAvatar(p.avatar);
            vh.h.alias.setText(p.alias);
            String e = MapMoods.emoji(p.mood);
            vh.h.mood.setVisibility(e != null ? View.VISIBLE : View.GONE);
            if (e != null) vh.h.mood.setText(e);
            vh.h.row.setOnClickListener(v -> flyTo(p));
        }

        @Override public int getItemCount() { return friends.size(); }
    }

    // ── Around here ───────────────────────────────────────────────────────

    /** How wide "around here" is for the current zoom. */
    private static double areaKm(double zoom) {
        if (zoom >= 14) return 1;
        if (zoom >= 12) return 3;
        if (zoom >= 10) return 6;
        if (zoom >= 8) return 15;
        return 40;
    }

    private void openArea(@NonNull LatLng at, double km) {
        if (areaSheet != null && areaSheet.isShowing()) areaSheet.dismiss();
        hidePin();
        BottomSheetDialog d = new BottomSheetDialog(this);
        SheetMapAreaBinding sb = SheetMapAreaBinding.inflate(LayoutInflater.from(this));
        sb.list.setLayoutManager(new LinearLayoutManager(this));
        d.setContentView(sb.getRoot());
        d.show();
        areaSheet = d;
        Call<MapModels.AreaPosts> call = repo.area(at.getLatitude(), at.getLongitude(), km,
                new ApiCallback<MapModels.AreaPosts>() {
                    @Override public void onSuccess(MapModels.AreaPosts r) {
                        if (isFinishing() || !d.isShowing()) return;
                        sb.loading.setVisibility(View.GONE);
                        List<Post> shown = new ArrayList<>();
                        for (Post p : r.posts) if (!p.sensitive || p.isMine) shown.add(p);
                        if (shown.isEmpty()) { sb.empty.setVisibility(View.VISIBLE); return; }
                        sb.list.setAdapter(new AreaAdapter(shown, d));
                        sb.list.setVisibility(View.VISIBLE);
                    }
                    @Override public void onError(ApiException e) {
                        if (isFinishing() || !d.isShowing()) return;
                        sb.loading.setVisibility(View.GONE);
                        sb.empty.setText(e.userMessage(ConfessMapActivity.this));
                        sb.empty.setVisibility(View.VISIBLE);
                    }
                });
        d.setOnDismissListener(x -> { call.cancel(); if (areaSheet == d) areaSheet = null; });
    }

    private final class AreaAdapter extends RecyclerView.Adapter<AreaAdapter.VH> {
        private final List<Post> posts;
        private final BottomSheetDialog sheet;

        AreaAdapter(List<Post> posts, BottomSheetDialog sheet) { this.posts = posts; this.sheet = sheet; }

        final class VH extends RecyclerView.ViewHolder {
            final ItemSearchConfessionBinding h;
            VH(ItemSearchConfessionBinding h) { super(h.getRoot()); this.h = h; }
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new VH(ItemSearchConfessionBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH vh, int position) {
            Post p = posts.get(position);
            String alias = p.author != null ? p.author.alias : "";
            vh.h.avatar.setAvatar(p.author != null ? p.author.avatar : null);
            vh.h.alias.setText(alias);
            vh.h.time.setText(Formats.relative(p.createdAt));
            boolean mood = p.mood != null && !p.mood.isEmpty();
            vh.h.mood.setVisibility(mood ? View.VISIBLE : View.GONE);
            if (mood) {
                vh.h.mood.setText(Moods.label(p.mood));
                int c = in.mohammad.ramiz.confess.ui.components.PageLightView.moodText(p.mood);
                vh.h.mood.setTextColor(androidx.core.content.ContextCompat.getColor(ConfessMapActivity.this,
                        c == 0 ? R.color.text_secondary : c));
            }
            boolean letter = p.letterTo != null && !p.letterTo.isEmpty();
            vh.h.to.setVisibility(letter ? View.VISIBLE : View.GONE);
            if (letter) vh.h.to.setText(getString(R.string.search_letter_to, p.letterTo));
            vh.h.text.setText(p.text == null ? "" : p.text);
            vh.h.row.setOnClickListener(v -> { sheet.dismiss(); Nav.post(ConfessMapActivity.this, p.postId, false); });
        }

        @Override public int getItemCount() { return posts.size(); }
    }

    // ── 3D ────────────────────────────────────────────────────────────────

    /** Flat ↔ tilted. Buildings rise once zoomed into a city (they're in the style from zoom 14). */
    private void toggle3d() {
        MapLibreMap m = map;
        if (m == null) return;
        Haptics.tick(this);
        org.maplibre.android.camera.CameraPosition c = m.getCameraPosition();
        boolean flat = c.tilt < 10;
        m.animateCamera(CameraUpdateFactory.newCameraPosition(new org.maplibre.android.camera.CameraPosition.Builder(c)
                .tilt(flat ? TILT_3D : 0).bearing(flat ? c.bearing : 0).build()), 700);
    }

    private void render3dButton() {
        MapLibreMap m = map;
        if (m == null) return;
        boolean tilted = m.getCameraPosition().tilt >= 10;
        b.view3d.setColorFilter(ContextCompat.getColor(this, tilted ? R.color.amber : R.color.text_primary));
    }

    // ── Pins: the person's aura in a glowing amber ring ───────────────────

    @NonNull
    private String iconFor(@NonNull Style s, @NonNull MapModels.Pin p, boolean me) {
        String id = (me ? "me:" : "pin:") + (p.avatar == null ? p.alias : p.avatar) + ":" + (p.mood == null ? "" : p.mood);
        if (icons.add(id)) s.addImage(id, pinBitmap(p, me));
        return id;
    }

    @NonNull
    private Bitmap pinBitmap(@NonNull MapModels.Pin p, boolean me) {
        return MapPinArt.bitmap(this, p.avatar, p.alias, p.mood, me, me ? 64 : 56);
    }

    // ── Bits ──────────────────────────────────────────────────────────────

    @NonNull
    private String styleJson() {
        return MapPinArt.styleJson(this);
    }

    /** The cards over the map stay above the navigation bar. */
    private void liftCards() {
        int base = getResources().getDimensionPixelSize(R.dimen.space_md);
        ViewCompat.setOnApplyWindowInsetsListener(b.intro, (v, insets) -> {
            int nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom;
            ((ViewGroup.MarginLayoutParams) b.intro.getLayoutParams()).bottomMargin = base + nav;
            ((ViewGroup.MarginLayoutParams) b.pinCard.getLayoutParams()).bottomMargin = base * 4 + nav + base;
            ((ViewGroup.MarginLayoutParams) b.tray.getLayoutParams()).bottomMargin = base * 4 + nav + base;
            b.intro.requestLayout();
            b.pinCard.requestLayout();
            b.tray.requestLayout();
            return insets;
        });
    }

    private void fade(@NonNull View v, boolean show) {
        if ((v.getVisibility() == View.VISIBLE) == show) return;
        v.animate().cancel();
        if (show) {
            v.setAlpha(0f);
            v.setTranslationY(24 * getResources().getDisplayMetrics().density);
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).translationY(0f).setDuration(Motion.SMALL).start();
        } else {
            v.animate().alpha(0f).setDuration(Motion.SMALL).withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
    }

    // ── MapView lifecycle ─────────────────────────────────────────────────

    @Override protected void onStart() { super.onStart(); b.map.onStart(); }
    @Override protected void onResume() {
        super.onResume();
        b.map.onResume();
        maybeLoadFriends(true);
        if (gyroOn && gyroListener == null && !startGyro()) gyroOn = false;   // back from elsewhere: carry on
    }
    @Override protected void onPause() {
        stopGyro();                                                           // never in the background
        b.map.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        b.map.onStop();
        if (locating != null) { locating.cancel(); locating = null; }
        super.onStop();
    }

    @Override public void onLowMemory() { super.onLowMemory(); b.map.onLowMemory(); }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);                           // refresh + the delayed pulse
        if (viewCall != null) viewCall.cancel();
        if (latestCall != null) latestCall.cancel();
        if (pulse != null) { pulse.cancel(); pulse = null; }
        if (areaSheet != null) areaSheet.dismiss();
        b.map.onDestroy();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        b.map.onSaveInstanceState(out);
    }
}
