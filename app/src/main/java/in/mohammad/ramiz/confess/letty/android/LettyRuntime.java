package in.mohammad.ramiz.confess.letty.android;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import in.mohammad.ramiz.confess.data.letty.LettyPacks;
import in.mohammad.ramiz.confess.letty.Agent;
import in.mohammad.ramiz.confess.letty.Catalog;
import in.mohammad.ramiz.confess.letty.CoreModel;
import in.mohammad.ramiz.confess.letty.Fmt;

/**
 * Everything Letty needs on the phone, loaded off the main thread:
 *   catalog + personas (assets/letty), Core (downloaded pack), Brain (downloaded pack, llama.cpp).
 * Brain is opened when Letty's screen opens and closed when it closes (spec: never kept in memory).
 */
public final class LettyRuntime {

    private static volatile LettyRuntime instance;

    public final Catalog catalog;
    public final Map<String, Fmt.Persona> personas;
    private final Context app;
    private final SharedPreferences prefs;
    @Nullable private CoreModel core;
    @Nullable private Agent agent;
    @Nullable private NativeBrain brain;

    private LettyRuntime(Context c) throws IOException {
        app = c.getApplicationContext();
        catalog = Catalog.parse(asset("letty/settings_catalog.json"));
        personas = Fmt.parsePersonas(asset("letty/personas.json"));
        prefs = app.getSharedPreferences("letty", Context.MODE_PRIVATE);
    }

    public static LettyRuntime get(@NonNull Context c) throws IOException {
        if (instance == null) {
            synchronized (LettyRuntime.class) {
                if (instance == null) instance = new LettyRuntime(c);
            }
        }
        return instance;
    }

    private String asset(String path) throws IOException {
        try (InputStream in = app.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    public Fmt.Persona persona() {
        Fmt.Persona p = personas.get(prefs.getString("persona", "letty"));
        return p != null ? p : personas.values().iterator().next();
    }

    public void setPersona(@NonNull String id) {
        prefs.edit().putString("persona", id).apply();
        if (agent != null && personas.get(id) != null) agent.setPersona(personas.get(id));
    }

    /** Core + agent. Null if the Core pack isn't installed (or is for another settings list). */
    @Nullable
    public synchronized Agent agent() throws IOException {
        if (agent != null) return agent;
        File dir = LettyPacks.get(app).coreDir();
        if (dir == null) return null;
        core = CoreModel.load(dir);
        if (core.catalogVersion != 0 && core.catalogVersion != catalog.version)
            throw new IOException("Letty Core was made for another settings list — download it again");
        agent = new Agent(catalog, core, new SettingsBridge(app, catalog), persona());
        return agent;
    }

    /** Opens Brain if it's installed and this build has native Letty. Slow (≈ a second): background only. */
    public synchronized boolean openBrain() {
        if (brain != null) return true;
        File f = LettyPacks.get(app).brainFile();
        if (f == null || !LettyNative.ensure(app)) return false;
        brain = NativeBrain.open(f);
        if (brain != null && agent != null) agent.setBrain(brain);
        return brain != null;
    }

    public synchronized boolean brainOpen() { return brain != null; }

    public void stopBrain() {
        NativeBrain b = brain;
        if (b != null) b.stop();
    }

    public synchronized void closeBrain() {
        if (agent != null) agent.setBrain(null);
        if (brain != null) {
            brain.close();
            brain = null;
        }
    }

    /** Sign-out: forget the persona choice and any loaded model. Downloaded packs stay (they hold no user data). */
    public static void onSignedOut(@NonNull Context c) {
        LettyRuntime r = instance;
        if (r != null) r.reset();
        c.getSharedPreferences("letty", Context.MODE_PRIVATE).edit().clear().apply();
    }

    /** After packs change: forget loaded models so the next open uses the new files. */
    public synchronized void reset() {
        closeBrain();
        agent = null;
        core = null;
    }
}
