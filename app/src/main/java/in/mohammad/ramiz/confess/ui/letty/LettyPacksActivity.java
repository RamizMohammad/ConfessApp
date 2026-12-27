package in.mohammad.ramiz.confess.ui.letty;

import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;

import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.letty.LettyPacks;
import in.mohammad.ramiz.confess.databinding.ActivityLettyPacksBinding;
import in.mohammad.ramiz.confess.databinding.ItemLettyPackBinding;
import in.mohammad.ramiz.confess.letty.android.LettyRuntime;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Download / update / remove Letty's packs. The manifest is checked against the Ed25519 key built
 * into the app before anything is downloaded; every file is checked by size and SHA-256.
 */
public class LettyPacksActivity extends BaseActivity {

    private ActivityLettyPacksBinding b;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Map<String, ItemLettyPackBinding> rows = new LinkedHashMap<>();
    @Nullable private JsonObject manifest;
    private LettyPacks packs;
    private int catalogVersion;
    @Nullable private String downloading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityLettyPacksBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.scroll, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        packs = LettyPacks.get(this);

        row(LettyPacks.CORE, R.string.letty_pack_core, R.string.letty_pack_core_what);
        row(LettyPacks.BRAIN, R.string.letty_pack_brain, R.string.letty_pack_brain_what);

        if (BuildConfig.DEBUG) {
            b.note.setText(getString(R.string.letty_sideload_note, packs.sideloadDir().getAbsolutePath()));
            b.note.setVisibility(View.VISIBLE);
        }
        b.removeAll.setOnClickListener(v -> {
            if (downloading != null) return;
            io.execute(() -> {
                packs.remove(new java.util.ArrayList<>(packs.installed().keySet()));
                resetRuntime();
                runOnUiThread(this::render);
            });
        });

        render();
        loadManifest();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (downloading != null) packs.cancel();
        io.shutdown();
    }

    private void row(String pack, int name, int what) {
        ItemLettyPackBinding r = ItemLettyPackBinding.inflate(getLayoutInflater(), b.list, true);
        r.name.setText(name);
        r.what.setText(what);
        r.primary.setOnClickListener(v -> {
            if (pack.equals(downloading)) { packs.cancel(); return; }
            download(pack);
        });
        r.remove.setOnClickListener(v -> {
            if (downloading != null) return;
            io.execute(() -> {
                packs.remove(Collections.singletonList(pack));
                resetRuntime();
                runOnUiThread(this::render);
            });
        });
        rows.put(pack, r);
    }

    private void loadManifest() {
        io.execute(() -> {
            try {
                LettyRuntime rt = LettyRuntime.get(this);
                catalogVersion = rt.catalog.version;
                JsonObject m = packs.manifest();
                runOnUiThread(() -> { manifest = m; render(); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    render();
                    Note.bad(b.getRoot(), getString(R.string.letty_manifest_failed, String.valueOf(e.getMessage())),
                            Snackbar.LENGTH_LONG).show();
                });
            }
        });
    }

    private void download(String pack) {
        if (manifest == null || downloading != null) return;
        if (LettyPacks.BRAIN.equals(pack) && !BuildConfig.LETTY_BETA) {
            Note.bad(b.getRoot(), R.string.letty_brain_unsupported, Snackbar.LENGTH_LONG).show();
            return;
        }
        downloading = pack;
        render();
        JsonObject m = manifest;
        io.execute(() -> {
            String error = null;
            try {
                packs.download(m, pack, catalogVersion, (p, done, total) -> runOnUiThread(() -> progress(p, done, total)));
                resetRuntime();
            } catch (Exception e) {
                error = e.getMessage();
            }
            String err = error;
            runOnUiThread(() -> {
                downloading = null;
                render();
                if (err != null && !isFinishing())
                    Note.bad(b.getRoot(), getString(R.string.letty_download_failed, err), Snackbar.LENGTH_LONG).show();
            });
        });
    }

    private void resetRuntime() {
        try { LettyRuntime.get(this).reset(); } catch (Exception ignored) { }
    }

    private void progress(String pack, long done, long total) {
        ItemLettyPackBinding r = rows.get(pack);
        if (r == null) return;
        r.progress.setVisibility(View.VISIBLE);
        r.progress.setMax(1000);
        r.progress.setIndeterminate(total <= 0);
        if (total > 0) r.progress.setProgressCompat((int) (done * 1000 / total), true);
        r.state.setText(getString(R.string.letty_pack_progress,
                Formatter.formatShortFileSize(this, done), Formatter.formatShortFileSize(this, total)));
    }

    private void render() {
        Map<String, Integer> have = packs.installed();
        for (Map.Entry<String, ItemLettyPackBinding> e : rows.entrySet()) {
            String pack = e.getKey();
            ItemLettyPackBinding r = e.getValue();
            boolean side = LettyPacks.CORE.equals(pack) ? packs.sideloadCore() : packs.sideloadBrain();
            Integer installed = have.get(pack);
            JsonObject p = manifest == null || !manifest.getAsJsonObject("packs").has(pack) ? null
                    : manifest.getAsJsonObject("packs").getAsJsonObject(pack);
            int latest = p == null ? 0 : p.get("version").getAsInt();
            String why = p == null ? null : LettyPacks.incompatible(p, catalogVersion);

            if (pack.equals(downloading)) {
                r.primary.setText(R.string.letty_cancel_download);
                r.primary.setEnabled(true);
                r.remove.setVisibility(View.GONE);
                r.progress.setVisibility(View.VISIBLE);
                continue;
            }
            r.progress.setVisibility(View.GONE);

            if (side) {
                r.state.setText(R.string.letty_pack_sideloaded);
            } else if (installed != null && installed >= latest) {
                r.state.setText(getString(R.string.letty_pack_installed, installed));
            } else if (installed != null) {
                r.state.setText(getString(R.string.letty_pack_update, latest));
            } else if (p != null) {
                r.state.setText(getString(R.string.letty_pack_size,
                        Formatter.formatShortFileSize(this, LettyPacks.packSize(p)), latest));
            } else {
                r.state.setText(R.string.letty_pack_not_installed);
            }
            if (why != null) r.state.setText(why);

            boolean canGet = p != null && why == null && downloading == null && (installed == null || installed < latest);
            r.primary.setText(installed == null ? R.string.letty_download : R.string.letty_update);
            r.primary.setEnabled(canGet);
            r.primary.setVisibility(installed != null && installed >= latest ? View.GONE : View.VISIBLE);
            r.remove.setVisibility(installed != null && downloading == null ? View.VISIBLE : View.GONE);
        }
        b.removeAll.setVisibility(have.isEmpty() ? View.GONE : View.VISIBLE);
        b.removeAll.setEnabled(downloading == null);
        if (!BuildConfig.LETTY_BETA) {
            ItemLettyPackBinding brain = rows.get(LettyPacks.BRAIN);
            if (brain != null) brain.state.setText(R.string.letty_brain_unsupported);
        }
    }
}
