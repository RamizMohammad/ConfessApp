package in.mohammad.ramiz.confess.ui.whatsnew;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.BuildConfig;

/**
 * "What's new": the release notes live in assets/whats_new.json, one entry per versionCode.
 * On the first open after an update, every entry newer than the last one this reader saw is
 * shown once (an update that skipped versions shows them all). A fresh install shows nothing:
 * everything is new to them anyway. The side menu and Settings can open it any time.
 */
public final class WhatsNew {

    public static final class Feature {
        public String icon, title, body;
        @Nullable public String action;
    }

    public static final class Release {
        public int version;
        public String name, title;
        public final List<Feature> features = new ArrayList<>();
    }

    private static final String PREFS = "whats_new";
    private static final String K_SEEN = "seen_version";

    private WhatsNew() { }

    /** Releases to show now (newest first); empty = nothing new. Marks a fresh install as up to date. */
    @NonNull
    public static List<Release> pending(@NonNull Context c) {
        SharedPreferences p = prefs(c);
        int current = BuildConfig.VERSION_CODE;
        int seen = p.getInt(K_SEEN, -1);
        if (seen < 0) {
            if (freshInstall(c)) {                       // new here: nothing to catch up on
                markSeen(c);
                return new ArrayList<>();
            }
            seen = 0;                                    // updated from a version before this feature
        }
        List<Release> out = new ArrayList<>();
        if (seen >= current) return out;
        for (Release r : all(c)) {
            if (r.version > seen && r.version <= current && !r.features.isEmpty()) out.add(r);
        }
        if (out.isEmpty()) markSeen(c);                  // an update with no notes: nothing to show
        return out;
    }

    public static void markSeen(@NonNull Context c) {
        prefs(c).edit().putInt(K_SEEN, BuildConfig.VERSION_CODE).apply();
    }

    /** Every release in the file, newest first (the latest few, for "What's new" from the menu). */
    @NonNull
    public static List<Release> all(@NonNull Context c) {
        List<Release> out = new ArrayList<>();
        try (InputStream in = c.getAssets().open("whats_new.json")) {
            byte[] data = new byte[in.available()];
            int read = 0;
            while (read < data.length) {
                int n = in.read(data, read, data.length - read);
                if (n < 0) break;
                read += n;
            }
            JSONArray rs = new JSONObject(new String(data, 0, read, StandardCharsets.UTF_8)).getJSONArray("releases");
            for (int i = 0; i < rs.length(); i++) {
                JSONObject r = rs.getJSONObject(i);
                Release rel = new Release();
                rel.version = r.getInt("version");
                rel.name = r.optString("name", "");
                rel.title = r.optString("title", "");
                JSONArray fs = r.optJSONArray("features");
                if (fs != null) {
                    for (int k = 0; k < fs.length(); k++) {
                        JSONObject f = fs.getJSONObject(k);
                        Feature ft = new Feature();
                        ft.icon = f.optString("icon", "sparkles");
                        ft.title = f.optString("title", "");
                        ft.body = f.optString("body", "");
                        ft.action = f.has("action") ? f.optString("action", null) : null;
                        if (!ft.title.isEmpty()) rel.features.add(ft);
                    }
                }
                if (rel.version <= BuildConfig.VERSION_CODE) out.add(rel);   // notes written ahead stay hidden
            }
        } catch (Exception e) {
            in.mohammad.ramiz.confess.core.Telemetry.nonFatal(e);         // a broken notes file: worth knowing
        }
        out.sort((a, b) -> Integer.compare(b.version, a.version));
        return out;
    }

    private static boolean freshInstall(@NonNull Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.firstInstallTime == pi.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @NonNull
    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
