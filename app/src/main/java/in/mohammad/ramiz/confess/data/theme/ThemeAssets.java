package in.mohammad.ramiz.confess.data.theme;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;

import in.mohammad.ramiz.confess.data.api.ApiClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Theme images on disk: files/theme_assets/<sha256>.<ext>. Downloaded ahead (current + next theme)
 * over the pinned client, and kept only if their bytes hash to the name — so a file can't be swapped
 * on the way. Old files are cleared when they haven't been used for 30 days.
 */
public final class ThemeAssets {

    private static final String TAG = "ThemeAssets";
    private static final String DIR = "theme_assets";
    private static final long MAX_BYTES = 3_000_000;
    private static final long KEEP_MS = 30L * 24 * 3600 * 1000;
    private static final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };

    private ThemeAssets() { }

    @NonNull
    private static File dir(@NonNull Context c) {
        File d = new File(c.getFilesDir(), DIR);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    @NonNull
    private static File file(@NonNull Context c, @NonNull Appearance.Asset a) {
        return new File(dir(c), a.sha + "." + a.type);
    }

    /** Every drawable asset of this theme on disk (already there = nothing to do). */
    @WorkerThread
    static void fetch(@NonNull Context c, @Nullable Appearance theme) {
        if (theme == null) return;
        for (Appearance.Asset a : theme.assets()) {
            if (!a.drawable()) continue;
            File f = file(c, a);
            if (f.exists()) {
                //noinspection ResultOfMethodCallIgnored
                f.setLastModified(System.currentTimeMillis());
                continue;
            }
            download(c, a, f);
        }
        sweep(c);
    }

    private static void download(@NonNull Context c, @NonNull Appearance.Asset a, @NonNull File f) {
        String url = ApiClient.baseUrl() + (a.path.startsWith("/") ? a.path.substring(1) : a.path);
        File tmp = new File(f.getPath() + ".part");
        try (Response r = ApiClient.socketClient().newCall(new Request.Builder().url(url).build()).execute()) {
            ResponseBody body = r.body();
            if (!r.isSuccessful() || body == null) return;
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (InputStream in = body.byteStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new java.io.IOException("too big");
                    sha.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : sha.digest()) hex.append(String.format("%02x", b));
            if (!hex.toString().equals(a.sha)) {
                Log.w(TAG, "asset " + a.sha.substring(0, 12) + " didn't match its hash — dropped");
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return;
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(f);
        } catch (Exception e) {
            Log.w(TAG, "download failed: " + e.getClass().getSimpleName());
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static void sweep(@NonNull Context c) {
        File[] files = dir(c).listFiles();
        if (files == null) return;
        long cutoff = System.currentTimeMillis() - KEEP_MS;
        for (File f : files) {
            if (f.lastModified() < cutoff) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    /**
     * The image, decoded at most `maxPx` on its long side; null when it isn't on disk (yet) or
     * can't be drawn on Android (SVG / Lottie). Fast enough for the main thread once cached.
     */
    @Nullable
    public static Bitmap bitmap(@NonNull Context c, @Nullable Appearance.Asset a, int maxPx) {
        if (a == null || !a.drawable()) return null;
        String key = a.sha + "@" + maxPx;
        Bitmap hit = memory.get(key);
        if (hit != null) return hit;
        File f = file(c, a);
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= maxPx) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap bm = BitmapFactory.decodeFile(f.getPath(), o);
        if (bm != null) memory.put(key, bm);
        return bm;
    }
}
