package in.mohammad.ramiz.confess.ui.map;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.Style;
import org.maplibre.android.snapshotter.MapSnapshotter;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.map.MapRepository;
import in.mohammad.ramiz.confess.data.model.MapModels;

/**
 * The Me page's Confess Map card: a small, tilted (3D) snapshot of my area in the Confess map style,
 * lying behind the card's row. Made with MapLibre's snapshotter — no live map on the Me page — and
 * kept in the cache for a few hours (one file per state: on / off-or-ghost).
 *
 * Where: the phone's last coarse position, only if location is already allowed (never asks), and
 * only on this phone (nothing is sent). No position → India from above. My amber glow sits in the
 * middle only while I'm on the map and not a ghost.
 */
public final class MapCardPreview {

    private static final long FRESH_MS = 6 * 60 * 60 * 1000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Nullable private MapSnapshotter snapshotter;
    private boolean released;

    /** Rounded clip for the card (the snapshot must not poke out of the corners). */
    public static void roundClip(@NonNull View card, float radiusDp) {
        float r = radiusDp * card.getResources().getDisplayMetrics().density;
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
        });
        card.setClipToOutline(true);
    }

    /** Show the cached snapshot right away (if any), and make a fresh one when it's stale. */
    public void load(@NonNull ImageView into) {
        Context ctx = into.getContext().getApplicationContext();
        MapModels.Settings s = MapRepository.cached();
        boolean live = s.enabled && !s.ghost;
        File file = new File(ctx.getCacheDir(), live ? "map_card_on.png" : "map_card_off.png");
        boolean fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < FRESH_MS;
        if (file.exists()) {
            IO.execute(() -> {
                Bitmap bm = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bm != null) MAIN.post(() -> show(into, bm, false));
            });
        }
        if (fresh) return;
        into.post(() -> {
            if (released || into.getWidth() == 0 || into.getHeight() == 0) return;
            snap(ctx, into, file, live);
        });
    }

    private void snap(@NonNull Context ctx, @NonNull ImageView into, @NonNull File file, boolean live) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int w = Math.round(into.getWidth() / d), h = Math.round(into.getHeight() / d);
        Location here = lastPlace(ctx);
        CameraPosition cam = here != null
                ? new CameraPosition.Builder().target(new LatLng(here.getLatitude(), here.getLongitude()))
                    .zoom(12.2).tilt(58).bearing(-18).build()
                : new CameraPosition.Builder().target(new LatLng(22.5, 79.0)).zoom(3.4).tilt(40).build();
        try {
            MapLibre.getInstance(ctx);
            MapSnapshotter.Options o = new MapSnapshotter.Options(w, h)
                    .withStyleBuilder(new Style.Builder().fromJson(styleJson(ctx)))
                    .withCameraPosition(cam)
                    .withPixelRatio(d)
                    .withLogo(false);
            if (snapshotter != null) snapshotter.cancel();
            snapshotter = new MapSnapshotter(ctx, o);
            snapshotter.start(snapshot -> {
                if (released) return;
                Bitmap bm = decorate(ctx, snapshot.getBitmap(), live && here != null);
                show(into, bm, true);
                IO.execute(() -> {
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        bm.compress(Bitmap.CompressFormat.PNG, 100, out);
                    } catch (Exception ignored) { }
                });
            }, error -> { });
        } catch (Exception ignored) { }
    }

    /** My glow in the middle (when I'm on the map) + the map credit in a corner. */
    @NonNull
    private static Bitmap decorate(@NonNull Context ctx, @NonNull Bitmap src, boolean me) {
        Bitmap bm = src.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(bm);
        float d = ctx.getResources().getDisplayMetrics().density;
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        if (me) {
            float cx = bm.getWidth() / 2f, cy = bm.getHeight() * 0.42f, r = 46 * d;
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setShader(new RadialGradient(cx, cy, r, new int[]{(amber & 0x00FFFFFF) | 0x80000000,
                    (amber & 0x00FFFFFF)}, null, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, glow);
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setColor(ContextCompat.getColor(ctx, R.color.paper));
            c.drawCircle(cx, cy, 7 * d, ring);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(amber);
            c.drawCircle(cx, cy, 5 * d, dot);
        }
        Paint credit = new Paint(Paint.ANTI_ALIAS_FLAG);
        credit.setColor(Color.argb(110, 255, 255, 255));
        credit.setTextSize(8 * d);
        credit.setTextAlign(Paint.Align.RIGHT);
        c.drawText("© OpenStreetMap", bm.getWidth() - 10 * d, 14 * d, credit);
        return bm;
    }

    private static void show(@NonNull ImageView into, @NonNull Bitmap bm, boolean fade) {
        into.setImageBitmap(bm);
        if (into.getAlpha() >= 1f || !fade) { into.setAlpha(1f); return; }
        into.animate().alpha(1f).setDuration(450).start();
    }

    @Nullable
    private static Location lastPlace(@NonNull Context ctx) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return null;
        LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        for (String p : new String[]{LocationManager.NETWORK_PROVIDER, "fused", LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Exception ignored) { }
        }
        return best;
    }

    @NonNull
    private static String styleJson(@NonNull Context ctx) {
        try (InputStream in = ctx.getAssets().open("map/confess_style.json")) {
            byte[] buf = new byte[in.available()];
            int n = in.read(buf);
            return new String(buf, 0, Math.max(0, n), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "{\"version\":8,\"sources\":{},\"layers\":[{\"id\":\"bg\",\"type\":\"background\",\"paint\":{\"background-color\":\"#121118\"}}]}";
        }
    }

    /** Stop any snapshot in flight (the page is going away). */
    public void release() {
        released = true;
        if (snapshotter != null) { snapshotter.cancel(); snapshotter = null; }
    }
}
