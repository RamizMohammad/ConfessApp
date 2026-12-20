package in.mohammad.ramiz.confess.ui.stories.editor;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.LocationManager;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;

/**
 * The Location sticker: your city, or any city you search for. Only a place NAME goes on the story —
 * "Use my city" asks for coarse location, turns it into a city name on the phone, and drops the
 * coordinates straight away. Search never touches your location at all.
 */
public final class LocationPicker {

    public interface Done {
        void on(@NonNull StoryCanvas.Layer layer);
    }

    /** The activity asks for coarse location, then calls {@link #permissionResult}. */
    public interface Permission {
        void request();
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

    private final Context ctx;
    private final Done done;
    private final Permission permission;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BottomSheetDialog dialog;
    private final LinearLayout results;
    private final TextView status;
    private final MaterialButton mine;
    @Nullable private CancellationSignal fix;
    private int searchSeq;

    private LocationPicker(@NonNull Context ctx, @NonNull Permission permission, @NonNull Done done) {
        this.ctx = ctx;
        this.done = done;
        this.permission = permission;
        LinearLayout col = Sheets.column(ctx);
        col.addView(Sheets.title(ctx, ctx.getString(R.string.location_title)));
        col.addView(Sheets.note(ctx, ctx.getString(R.string.location_note)));

        mine = Sheets.primary(ctx, ctx.getString(R.string.location_mine));
        mine.setIconResource(R.drawable.ic_map_pin);
        mine.setOnClickListener(v -> useMyCity());
        col.addView(mine, Sheets.gap(ctx, 6));

        EditText search = Sheets.field(ctx, ctx.getString(R.string.location_search), null, 40, false);
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawablePadding(Sheets.dp(ctx, 10));
        search.setCompoundDrawableTintList(ContextCompat.getColorStateList(ctx, R.color.text_secondary));
        col.addView(search, Sheets.gap(ctx, 14));

        status = Sheets.note(ctx, "");
        status.setVisibility(View.GONE);
        col.addView(status, Sheets.gap(ctx, 8));
        results = new LinearLayout(ctx);
        results.setOrientation(LinearLayout.VERTICAL);
        col.addView(results);

        dialog = Sheets.sheet(ctx, col);
        dialog.setOnDismissListener(d -> {
            if (fix != null) fix.cancel();
            main.removeCallbacksAndMessages(null);
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                main.removeCallbacksAndMessages(null);
                String q = s.toString().trim();
                main.postDelayed(() -> search(q), 450);
            }
        });
    }

    @NonNull
    public static LocationPicker show(@NonNull Context ctx, @NonNull Permission permission, @NonNull Done done) {
        LocationPicker p = new LocationPicker(ctx, permission, done);
        p.dialog.show();
        return p;
    }

    public void permissionResult(boolean granted) {
        if (granted) useMyCity();
        else say(ctx.getString(R.string.location_denied));
    }

    // ── Use my city ──────────────────────────────────────────────────────────

    @SuppressLint("MissingPermission")
    private void useMyCity() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            permission.request();
            return;
        }
        LocationManager lm = ctx.getSystemService(LocationManager.class);
        if (lm == null) {
            say(ctx.getString(R.string.location_unavailable));
            return;
        }
        mine.setEnabled(false);
        say(ctx.getString(R.string.location_finding));
        // A recent fix is fine (it's only a city); else ask for a fresh, coarse one.
        for (String p : new String[]{LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER}) {
            try {
                android.location.Location l = lm.getLastKnownLocation(p);
                if (l != null && System.currentTimeMillis() - l.getTime() < 30 * 60_000L) {
                    cityAt(l.getLatitude(), l.getLongitude());
                    return;
                }
            } catch (Exception ignored) { }
        }
        String provider = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ? LocationManager.NETWORK_PROVIDER
                : lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) ? LocationManager.FUSED_PROVIDER
                : LocationManager.GPS_PROVIDER;
        fix = new CancellationSignal();
        try {
            lm.getCurrentLocation(provider, fix, ContextCompat.getMainExecutor(ctx), loc -> {
                if (loc == null) {
                    mine.setEnabled(true);
                    say(ctx.getString(R.string.location_unavailable));
                } else {
                    cityAt(loc.getLatitude(), loc.getLongitude());
                }
            });
        } catch (Exception e) {
            mine.setEnabled(true);
            say(ctx.getString(R.string.location_unavailable));
        }
    }

    /** Coordinates → a city name, on the phone. The coordinates go no further than this method. */
    private void cityAt(double lat, double lng) {
        if (!Geocoder.isPresent()) {
            mine.setEnabled(true);
            say(ctx.getString(R.string.location_unavailable));
            return;
        }
        Geocoder g = new Geocoder(ctx, Locale.getDefault());
        if (Build.VERSION.SDK_INT >= 33) {
            g.getFromLocation(lat, lng, 1, new Geocoder.GeocodeListener() {
                @Override public void onGeocode(@NonNull List<Address> list) { main.post(() -> pickFirst(list)); }
                @Override public void onError(@Nullable String m) { main.post(() -> pickFirst(new ArrayList<>())); }
            });
        } else {
            IO.execute(() -> {
                List<Address> list;
                try {
                    //noinspection deprecation
                    list = g.getFromLocation(lat, lng, 1);
                } catch (IOException e) {
                    list = null;
                }
                List<Address> out = list != null ? list : new ArrayList<>();
                main.post(() -> pickFirst(out));
            });
        }
    }

    private void pickFirst(@NonNull List<Address> list) {
        mine.setEnabled(true);
        for (Address a : list) {
            StoryCanvas.Layer l = layer(a);
            if (l != null) {
                finish(l);
                return;
            }
        }
        say(ctx.getString(R.string.location_unavailable));
    }

    // ── Search ───────────────────────────────────────────────────────────────

    private void search(@NonNull String q) {
        int seq = ++searchSeq;
        results.removeAllViews();
        if (q.length() < 2) {
            status.setVisibility(View.GONE);
            return;
        }
        if (!Geocoder.isPresent()) {
            say(ctx.getString(R.string.location_unavailable));
            return;
        }
        say(ctx.getString(R.string.location_searching));
        Geocoder g = new Geocoder(ctx, Locale.getDefault());
        if (Build.VERSION.SDK_INT >= 33) {
            g.getFromLocationName(q, 8, new Geocoder.GeocodeListener() {
                @Override public void onGeocode(@NonNull List<Address> list) { main.post(() -> show(seq, list)); }
                @Override public void onError(@Nullable String m) { main.post(() -> show(seq, new ArrayList<>())); }
            });
        } else {
            IO.execute(() -> {
                List<Address> list;
                try {
                    //noinspection deprecation
                    list = g.getFromLocationName(q, 8);
                } catch (IOException e) {
                    list = null;
                }
                List<Address> out = list != null ? list : new ArrayList<>();
                main.post(() -> show(seq, out));
            });
        }
    }

    private void show(int seq, @NonNull List<Address> list) {
        if (seq != searchSeq || !dialog.isShowing()) return;
        results.removeAllViews();
        Set<String> seen = new LinkedHashSet<>();
        for (Address a : list) {
            StoryCanvas.Layer l = layer(a);
            if (l == null) continue;
            String key = (l.city + "|" + l.country).toLowerCase(Locale.ROOT);
            if (!seen.add(key)) continue;
            results.addView(row(l, a.getAdminArea()));
        }
        if (results.getChildCount() == 0) say(ctx.getString(R.string.location_none));
        else status.setVisibility(View.GONE);
    }

    @NonNull
    private View row(@NonNull StoryCanvas.Layer l, @Nullable String region) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundResource(R.drawable.bg_row_ripple);
        int p = Sheets.dp(ctx, 10);
        r.setPadding(Sheets.dp(ctx, 4), p, Sheets.dp(ctx, 4), p);
        TextView name = new TextView(ctx);
        name.setText(l.city);
        name.setTextAppearance(R.style.TextAppearance_Confess_BodyMedium);
        name.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        name.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_map_pin, 0, 0, 0);
        name.setCompoundDrawablePadding(Sheets.dp(ctx, 10));
        name.setCompoundDrawableTintList(ContextCompat.getColorStateList(ctx, R.color.amber));
        name.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(name);
        String sub = region != null && !region.equals(l.city) ? region + (l.country != null ? ", " + l.country : "")
                : l.country;
        if (sub != null) {
            TextView s = Sheets.note(ctx, sub);
            s.setPadding(Sheets.dp(ctx, 34), Sheets.dp(ctx, 2), 0, 0);
            r.addView(s);
        }
        r.setOnClickListener(v -> finish(l));
        return r;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /** An address → a Location layer holding only a place name (or null if it has none we accept). */
    @Nullable
    private static StoryCanvas.Layer layer(@NonNull Address a) {
        String city = firstPlace(a.getLocality(), a.getSubAdminArea(), a.getAdminArea());
        if (city == null) return null;
        StoryCanvas.Layer l = new StoryCanvas.Layer();
        l.id = Long.toString(System.nanoTime() & 0xFFFFFFFFFFL, 36);
        l.type = StoryCanvas.LOCATION;
        l.city = city;
        l.country = isPlace(a.getCountryName()) ? a.getCountryName() : null;
        l.look = "amber";
        l.x = 0.5f;
        l.y = 0.3f;
        return l;
    }

    @Nullable
    private static String firstPlace(@Nullable String... names) {
        for (String n : names) if (isPlace(n)) return n.trim();
        return null;
    }

    /** Same rule as the server: letters (any script, with their marks), spaces and . ' - only; ≤ 40. */
    static boolean isPlace(@Nullable String name) {
        if (name == null) return false;
        String n = name.trim();
        if (n.isEmpty() || n.length() > 40 || !Character.isLetter(n.codePointAt(0))) return false;
        for (int i = 0; i < n.length(); ) {
            int c = n.codePointAt(i);
            int t = Character.getType(c);
            boolean ok = Character.isLetter(c) || t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK
                    || t == Character.ENCLOSING_MARK || c == ' ' || c == '.' || c == '\'' || c == '-';
            if (!ok) return false;
            i += Character.charCount(c);
        }
        return true;
    }

    private void finish(@NonNull StoryCanvas.Layer l) {
        Haptics.tick(ctx);
        dialog.dismiss();
        done.on(l);
    }

    private void say(@NonNull String text) {
        status.setText(text);
        status.setVisibility(View.VISIBLE);
    }
}
