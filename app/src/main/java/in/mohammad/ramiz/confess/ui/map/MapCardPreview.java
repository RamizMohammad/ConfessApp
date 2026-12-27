package in.mohammad.ramiz.confess.ui.map;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;

/**
 * The picture behind the Me page's map and graph card: a tilted night view of my area in the Confess map
 * style, cut so that my place lies under the pin (R.dimen.me_city_pin). Made with MapLibre's snapshotter,
 * so there is no live map on the Me page, and kept in the cache for a few hours.
 *
 * Where: the phone's last coarse position, only if location is already allowed (never asks), and only on
 * this phone (nothing is sent). Without it there is no picture and the card shows a drawn city instead.
 */
public final class MapCardPreview {

    public interface Listener {
        /** On the main thread. */
        void onPicture(@NonNull Bitmap picture);
    }

    private static final long FRESH_MS = 6 * 60 * 60 * 1000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Nullable private MapSnapshotter snapshotter;
    private boolean released;

    /**
     * The kept picture right away (if there is one), and a fresh one when it's old. {@code box} gives the width.
     * False if there is nothing to show: location isn't allowed, or the phone doesn't know where it is.
     */
    public boolean load(@NonNull View box, @NonNull Listener to) {
        Context ctx = box.getContext().getApplicationContext();
        if (!allowed(ctx)) return false;
        File file = new File(ctx.getCacheDir(), "map_card_v3.webp");
        boolean kept = file.exists();
        if (kept) {
            IO.execute(() -> {
                Bitmap bm = BitmapFactory.decodeFile(file.getAbsolutePath());
                if (bm != null) MAIN.post(() -> { if (!released) to.onPicture(bm); });
            });
        } else {
            IO.execute(() -> {                               // the pictures of the old, separate map card
                for (String old : new String[]{"map_card_on.png", "map_card_off.png", "map_card_on_v2.png", "map_card_off_v2.png"}) {
                    //noinspection ResultOfMethodCallIgnored
                    new File(ctx.getCacheDir(), old).delete();
                }
            });
        }
        if (kept && System.currentTimeMillis() - file.lastModified() < FRESH_MS) return true;
        Location here = lastPlace(ctx);
        if (here == null) return kept;
        box.post(() -> {
            if (!released && box.getWidth() > 0) snap(ctx, box.getWidth(), here, file, to);
        });
        return true;
    }

    private void snap(@NonNull Context ctx, int widthPx, @NonNull Location here, @NonNull File file, @NonNull Listener to) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int cardH = ctx.getResources().getDimensionPixelSize(R.dimen.me_city_map);
        int pin = ctx.getResources().getDimensionPixelSize(R.dimen.me_city_pin);
        // The snapshotter puts the place in the middle: take a taller picture and cut its top off.
        int tall = 2 * Math.max(pin, cardH - pin);
        CameraPosition cam = new CameraPosition.Builder()
                .target(new LatLng(here.getLatitude(), here.getLongitude()))
                .zoom(14.6).tilt(56).bearing(-17).build();
        try {
            MapLibre.getInstance(ctx);
            MapSnapshotter.Options o = new MapSnapshotter.Options(Math.round(widthPx / d), Math.round(tall / d))
                    .withStyleBuilder(new Style.Builder().fromJson(MapPinArt.styleJson(ctx)))
                    .withCameraPosition(cam)
                    .withPixelRatio(d)
                    .withLogo(false);
            if (snapshotter != null) snapshotter.cancel();
            snapshotter = new MapSnapshotter(ctx, o);
            snapshotter.start(snapshot -> {
                if (released) return;
                Bitmap all = snapshot.getBitmap();
                int top = Math.max(0, all.getHeight() / 2 - pin);
                int h = Math.min(cardH, all.getHeight() - top);
                if (h <= 0) return;
                Bitmap bm = Bitmap.createBitmap(all, 0, top, all.getWidth(), h);
                to.onPicture(bm);
                IO.execute(() -> {
                    try (FileOutputStream out = new FileOutputStream(file)) {
                        bm.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, out);
                    } catch (Exception ignored) { }
                });
            }, error -> { });
        } catch (Exception ignored) { }
    }

    private static boolean allowed(@NonNull Context ctx) {
        return ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Nullable
    private static Location lastPlace(@NonNull Context ctx) {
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

    /** Stop any picture in the making (the page is going away). */
    public void release() {
        released = true;
        if (snapshotter != null) {
            snapshotter.cancel();
            snapshotter = null;
        }
    }
}
