package in.mohammad.ramiz.confess.data.letty;

import android.content.Context;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.crypto.tink.subtle.Ed25519Verify;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import retrofit2.Call;

/**
 * Letty's model packs on this phone: download, check, install, remove.
 *
 * Trust chain (nothing is used unless all of it holds):
 *   1. manifest from our server, signed on Ramiz's Mac (Ed25519) — checked with BuildConfig.LETTY_PUBLIC_KEY
 *   2. each file's size + SHA-256 from that manifest
 *   3. the server only hands out short-lived links to files listed in the manifest
 * Files come from Hugging Face's CDN (or our mirror); the connection is plain HTTPS because integrity
 * comes from 1 + 2, not from the host.
 *
 * Layout in app-private storage:  files/letty/<pack>/<version>/<file>, files/letty/state.json
 * Debug builds only: files/letty/sideload/ (core_model.bin, core_meta.json, brain-q4_0.gguf) pushed with
 * adb is used instead, for testing before the server is deployed.
 *
 * All methods block — call them off the main thread.
 */
public final class LettyPacks {

    public interface Progress { void onProgress(@NonNull String pack, long done, long total); }

    public static final String CORE = "core", BRAIN = "brain";
    public static final String BRAIN_FILE = "brain-q4_0.gguf";

    private static volatile LettyPacks instance;
    private final Context app;
    private final File root;
    private final OkHttpClient http;
    private volatile boolean cancel;

    private LettyPacks(Context context) {
        app = context.getApplicationContext();
        root = new File(app.getFilesDir(), "letty");
        //noinspection ResultOfMethodCallIgnored
        root.mkdirs();
        http = new OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(false)        // never drop to http
                .build();
    }

    public static LettyPacks get(@NonNull Context c) {
        if (instance == null) {
            synchronized (LettyPacks.class) {
                if (instance == null) instance = new LettyPacks(c);
            }
        }
        return instance;
    }

    public void cancel() { cancel = true; }

    // ── what's on the phone ─────────────────────────────────────────────────

    public File sideloadDir() { return new File(root, "sideload"); }

    public boolean sideloadCore() {
        return BuildConfig.DEBUG && new File(sideloadDir(), "core_model.bin").isFile()
                && new File(sideloadDir(), "core_meta.json").isFile();
    }

    public boolean sideloadBrain() {
        return BuildConfig.DEBUG && new File(sideloadDir(), BRAIN_FILE).isFile();
    }

    /** {pack → installed version} from state.json. */
    public synchronized Map<String, Integer> installed() {
        Map<String, Integer> out = new LinkedHashMap<>();
        JsonObject st = readState();
        for (Map.Entry<String, JsonElement> e : st.getAsJsonObject("packs").entrySet())
            out.put(e.getKey(), e.getValue().getAsJsonObject().get("version").getAsInt());
        return out;
    }

    @Nullable
    public File coreDir() {
        if (sideloadCore()) return sideloadDir();
        Integer v = installed().get(CORE);
        File d = v == null ? null : new File(root, CORE + "/" + v);
        return d != null && new File(d, "core_model.bin").isFile() ? d : null;
    }

    @Nullable
    public File brainFile() {
        if (sideloadBrain()) return new File(sideloadDir(), BRAIN_FILE);
        Integer v = installed().get(BRAIN);
        File f = v == null ? null : new File(root, BRAIN + "/" + v + "/" + BRAIN_FILE);
        return f != null && f.isFile() ? f : null;
    }

    // ── manifest ────────────────────────────────────────────────────────────

    /** Fetch the manifest and check its signature. Throws if it isn't signed by our key. */
    public JsonObject manifest() throws IOException {
        JsonObject m = execute(ApiClient.letty().manifest());
        verify(m);
        return m;
    }

    static void verify(JsonObject m) throws IOException {
        String pub = BuildConfig.LETTY_PUBLIC_KEY;
        if (pub == null || pub.isEmpty()) throw new IOException("This build has no Letty public key (LETTY_PUBLIC_KEY)");
        if (!m.has("signature") || m.get("format") == null || m.get("format").getAsInt() != 1)
            throw new IOException("Letty manifest has an unknown format");
        try {
            new Ed25519Verify(Base64.decode(pub, Base64.DEFAULT))
                    .verify(Base64.decode(m.get("signature").getAsString(), Base64.DEFAULT), Canonical.bytesWithoutSignature(m));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IOException("Letty manifest signature is not valid — refusing it", e);
        }
    }

    /** Why this pack can't be used by this app build, or null if it can. */
    @Nullable
    public static String incompatible(@NonNull JsonObject pack, int catalogVersion) {
        if (pack.has("minApp") && pack.get("minApp").getAsInt() > BuildConfig.VERSION_CODE)
            return "Needs a newer Confess (" + pack.get("minApp").getAsInt() + "+)";
        return null;
    }

    // ── download + install ──────────────────────────────────────────────────

    public void download(@NonNull JsonObject manifest, @NonNull String pack, int catalogVersion,
                         @Nullable Progress progress) throws IOException {
        cancel = false;
        JsonObject p = manifest.getAsJsonObject("packs").getAsJsonObject(pack);
        if (p == null) throw new IOException("No " + pack + " pack in the manifest");
        String why = incompatible(p, catalogVersion);
        if (why != null) throw new IOException(why);
        if (CORE.equals(pack) && manifest.has("catalogVersion") && !manifest.get("catalogVersion").isJsonNull()
                && manifest.get("catalogVersion").getAsInt() != catalogVersion)
            throw new IOException("This Letty Core was made for another settings list — update Confess");

        int version = p.get("version").getAsInt();
        JsonArray files = p.getAsJsonArray("files");
        long total = 0, before = 0;
        for (JsonElement f : files) total += f.getAsJsonObject().get("size").getAsLong();

        File dir = new File(root, pack + "/" + version);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        for (JsonElement fe : files) {
            JsonObject f = fe.getAsJsonObject();
            String path = f.get("path").getAsString();
            long size = f.get("size").getAsLong();
            String sha = f.get("sha256").getAsString();
            File dest = new File(dir, path.substring(path.lastIndexOf('/') + 1));
            if (!(dest.isFile() && dest.length() == size && sha256(dest).equals(sha))) {
                final long base = before, all = total;
                fetch(pack, version, path, size, sha, dest, (pk, d, t) -> {
                    if (progress != null) progress.onProgress(pack, base + d, all);
                });
            }
            before += size;
            if (progress != null) progress.onProgress(pack, before, total);
        }
        if (BRAIN.equals(pack)) checkGguf(new File(dir, BRAIN_FILE));

        synchronized (this) {
            JsonObject st = readState();
            JsonObject entry = new JsonObject();
            entry.addProperty("version", version);
            st.getAsJsonObject("packs").add(pack, entry);
            writeState(st);
        }
        deleteOtherVersions(pack, version);
        try {
            JsonObject body = new JsonObject();
            body.addProperty("pack", pack);
            body.addProperty("version", version);
            body.addProperty("platform", "android");
            body.addProperty("appVersion", BuildConfig.VERSION_CODE);
            execute(ApiClient.letty().installed(body));
        } catch (IOException ignored) {
            // best effort — the pack is installed either way
        }
    }

    private void fetch(String pack, int version, String path, long size, String sha, File dest, Progress progress)
            throws IOException {
        File part = new File(dest.getPath() + ".part");
        for (int attempt = 0; attempt < 3; attempt++) {
            JsonObject body = new JsonObject();
            body.addProperty("pack", pack);
            body.addProperty("version", version);
            body.addProperty("path", path);
            body.addProperty("platform", "android");
            body.addProperty("appVersion", BuildConfig.VERSION_CODE);
            JsonObject link = execute(ApiClient.letty().download(body));
            String url = link.get("url").getAsString();
            if (!url.startsWith("https://")) throw new IOException("Refusing a non-HTTPS download link");

            long have = part.isFile() ? part.length() : 0;
            if (have > size) { //noinspection ResultOfMethodCallIgnored
                part.delete(); have = 0; }
            Request.Builder rb = new Request.Builder().url(url);
            if (have > 0) rb.header("Range", "bytes=" + have + "-");
            try (Response r = http.newCall(rb.build()).execute()) {
                if (r.code() == 403 || r.code() == 410) continue;          // link expired mid-way: ask again
                if (r.code() == 416) { //noinspection ResultOfMethodCallIgnored
                    part.delete(); continue; }
                if (!r.isSuccessful()) throw new IOException("Download failed (" + r.code() + ")");
                boolean append = r.code() == 206 && have > 0;
                if (!append) have = 0;
                ResponseBody rbody = r.body();
                if (rbody == null) throw new IOException("Empty download");
                try (InputStream in = rbody.byteStream(); OutputStream out = new FileOutputStream(part, append)) {
                    byte[] buf = new byte[1 << 16];
                    int n;
                    long done = have, lastTick = 0;
                    while ((n = in.read(buf)) > 0) {
                        if (cancel) throw new IOException("Cancelled");
                        out.write(buf, 0, n);
                        done += n;
                        if (done > size) throw new IOException("Download is bigger than the manifest says");
                        if (done - lastTick > (1 << 20) || done == size) {
                            progress.onProgress(pack, done, size);
                            lastTick = done;
                        }
                    }
                }
            }
            if (part.length() < size) continue;                          // cut off: resume with a fresh link
            String got = sha256(part);
            if (!got.equals(sha)) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new IOException("Downloaded file doesn't match its SHA-256 — deleted it");
            }
            if (dest.exists() && !dest.delete()) throw new IOException("Couldn't replace " + dest.getName());
            if (!part.renameTo(dest)) throw new IOException("Couldn't save " + dest.getName());
            return;
        }
        throw new IOException("Download kept stopping — try again on a better connection");
    }

    private static void checkGguf(File f) throws IOException {
        byte[] magic = new byte[4];
        try (InputStream in = new FileInputStream(f)) {
            if (in.read(magic) != 4 || !"GGUF".equals(new String(magic, StandardCharsets.US_ASCII)))
                throw new IOException("Letty Brain file isn't a GGUF model");
        }
    }

    // ── remove ──────────────────────────────────────────────────────────────

    public void remove(@NonNull List<String> packs) {
        synchronized (this) {
            JsonObject st = readState();
            for (String p : packs) {
                st.getAsJsonObject("packs").remove(p);
                deleteTree(new File(root, p));
            }
            writeState(st);
        }
        try {
            JsonObject body = new JsonObject();
            JsonArray a = new JsonArray();
            for (String p : packs) a.add(p);
            body.add("packs", a);
            execute(ApiClient.letty().removed(body));
        } catch (IOException ignored) {
            // best effort
        }
    }

    /** Wipe everything (sign-out). */
    public synchronized void wipe() { deleteTree(root); //noinspection ResultOfMethodCallIgnored
        root.mkdirs(); }

    // ── helpers ─────────────────────────────────────────────────────────────

    private void deleteOtherVersions(String pack, int keep) {
        File[] vs = new File(root, pack).listFiles();
        if (vs == null) return;
        for (File v : vs) if (!v.getName().equals(String.valueOf(keep))) deleteTree(v);
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private JsonObject readState() {
        File f = new File(root, "state.json");
        try {
            if (f.isFile()) {
                JsonObject o = JsonParser.parseString(new String(java.nio.file.Files.readAllBytes(f.toPath()),
                        StandardCharsets.UTF_8)).getAsJsonObject();
                if (o.has("packs")) return o;
            }
        } catch (Exception ignored) {
            // corrupt → start fresh
        }
        JsonObject o = new JsonObject();
        o.add("packs", new JsonObject());
        return o;
    }

    private void writeState(JsonObject st) {
        File tmp = new File(root, "state.json.tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(st.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(new File(root, "state.json"));
    }

    static String sha256(File f) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static <T> T execute(Call<T> call) throws IOException {
        retrofit2.Response<T> r = call.execute();
        if (r.isSuccessful() && r.body() != null) return r.body();
        ApiException e = ApiException.fromErrorBody(r.code(), r.errorBody());
        throw new IOException(e.serverMessage.isEmpty() ? "Server error " + r.code() : e.serverMessage, e);
    }

    /** Sizes from the manifest (for the download screen). */
    public static long packSize(@NonNull JsonObject pack) {
        long t = 0;
        for (JsonElement f : pack.getAsJsonArray("files")) t += f.getAsJsonObject().get("size").getAsLong();
        return t;
    }

    public static List<String> names(@NonNull JsonObject manifest) {
        return new ArrayList<>(manifest.getAsJsonObject("packs").keySet());
    }
}
