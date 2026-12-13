package in.mohammad.ramiz.confess.ui.letty;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityLettyBinding;
import in.mohammad.ramiz.confess.databinding.ItemLettyMessageBinding;
import in.mohammad.ramiz.confess.letty.Agent;
import in.mohammad.ramiz.confess.letty.Catalog;
import in.mohammad.ramiz.confess.letty.Fmt;
import in.mohammad.ramiz.confess.letty.android.LettyRuntime;
import in.mohammad.ramiz.confess.letty.android.Screens;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.compose.ComposeActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Letty (beta). The chat never leaves the phone and isn't saved: closing the screen forgets it.
 * All Letty work runs on one background thread, in order; the UI only posts messages to it.
 * Brain is opened in onStart and closed in onStop so it never sits in memory in the background.
 */
public class LettyActivity extends BaseActivity {

    private ActivityLettyBinding b;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "letty");
        t.setPriority(Thread.NORM_PRIORITY);
        return t;
    });
    private final Adapter adapter = new Adapter();
    private LettyRuntime runtime;
    private Agent agent;
    private volatile boolean busy;
    private TextToSpeech tts;
    private boolean ttsReady;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityLettyBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.composer, true);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.packs.setOnClickListener(v -> startActivity(new Intent(this, LettyPacksActivity.class)));
        b.persona.setOnClickListener(v -> pickPersona());

        LinearLayoutManager lm = new LinearLayoutManager(this);
        lm.setStackFromEnd(true);
        b.messages.setLayoutManager(lm);
        b.messages.setAdapter(adapter);

        b.send.setOnClickListener(v -> send());
        b.input.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEND) { send(); return true; }
            return false;
        });
        b.apply.setOnClickListener(v -> run(() -> agent.applyPending(listener)));
        b.cancel.setOnClickListener(v -> run(() -> agent.cancelPending(listener)));
        b.undo.setOnClickListener(v -> run(() -> agent.undo(listener)));

        b.draftCompose.setOnClickListener(v -> openComposer(b.draftText.getText().toString()));
        b.draftRead.setOnClickListener(v -> toggleRead(b.draftText.getText().toString()));
        b.draftClose.setOnClickListener(v -> b.draftCard.setVisibility(View.GONE));

        setReady(false);
        b.status.setText(R.string.letty_status_loading);
    }

    @Override
    protected void onStart() {
        super.onStart();
        worker.execute(() -> {
            try {
                if (runtime == null) runtime = LettyRuntime.get(this);
                Agent a = runtime.agent();
                if (a == null) {
                    ui(() -> {
                        b.status.setText(R.string.letty_need_core);
                        if (adapter.items.isEmpty()) add(Msg.NOTE, getString(R.string.letty_need_core));
                        setReady(false);
                    });
                    return;
                }
                boolean brain = runtime.openBrain();
                Fmt.Persona p = a.persona();
                ui(() -> {
                    agent = a;
                    b.persona.setText(getString(R.string.letty_persona, p.name));
                    b.status.setText(brain ? R.string.letty_status_ready : R.string.letty_status_core_only);
                    if (adapter.items.isEmpty()) add(Msg.LETTY, getString(R.string.letty_hello));
                    setReady(true);
                    refreshActions();
                });
            } catch (Throwable t) {
                ui(() -> {
                    b.status.setText(getString(R.string.letty_status_failed, String.valueOf(t.getMessage())));
                    setReady(false);
                });
            }
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (runtime != null) {
            runtime.stopBrain();                    // ends a reply in progress
            worker.execute(runtime::closeBrain);    // runs after it, frees the model
        }
        if (tts != null) tts.stop();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (isFinishing() && agent != null) {
            Agent a = agent;
            worker.execute(a::resetChat);           // the chat is never kept
        }
        worker.shutdown();
        if (tts != null) tts.shutdown();
    }

    // ── sending ─────────────────────────────────────────────────────────────

    private void send() {
        if (busy) {                                 // the send button doubles as stop
            if (runtime != null) runtime.stopBrain();
            return;
        }
        if (agent == null) {
            startActivity(new Intent(this, LettyPacksActivity.class));
            return;
        }
        String text = b.input.getText() == null ? "" : b.input.getText().toString().trim();
        if (text.isEmpty()) return;
        b.input.setText("");
        add(Msg.ME, text);
        run(() -> agent.handle(text, listener));
    }

    /** Runs Letty work on the worker; the send button turns into stop meanwhile. */
    private void run(Runnable r) {
        if (agent == null || worker.isShutdown()) return;
        setBusy(true);
        worker.execute(() -> {
            try {
                r.run();
            } catch (Throwable t) {
                android.util.Log.e("Letty", "Letty failed", t);
                Throwable root = t.getCause() != null ? t.getCause() : t;
                ui(() -> add(Msg.NOTE, "error: " + root.getClass().getSimpleName()
                        + (root.getMessage() == null ? "" : " · " + root.getMessage())));
            } finally {
                ui(() -> { setBusy(false); refreshActions(); });
            }
        });
    }

    // ── Letty → screen (called on the worker) ───────────────────────────────

    private final Agent.Listener listener = new Agent.Listener() {
        @Override public void letty(String text) { ui(() -> add(Msg.LETTY, text)); }
        @Override public void debug(String text) { ui(() -> add(Msg.NOTE, text)); }
        @Override public void confirm(String title, String newValue) { ui(LettyActivity.this::refreshActions); }
        @Override public void applied(String id, Object value, boolean undoable) { ui(LettyActivity.this::refreshActions); }
        @Override public void open(Catalog.Setting s) { ui(() -> Screens.open(LettyActivity.this, s)); }
        @Override public void streamStart() {
            ui(() -> {
                b.status.setText(R.string.letty_status_thinking);
                add(Msg.LETTY, "…");
            });
        }
        @Override public void stream(String visibleSoFar) {
            ui(() -> adapter.updateLast(visibleSoFar.isEmpty() ? "…" : visibleSoFar));
        }
        @Override public void reply(Fmt.Reply r, Agent.Brain.Result stats) {
            ui(() -> {
                adapter.updateLast(r.text.isEmpty() ? "…" : r.text);
                b.status.setText(getString(R.string.letty_status_stats, (int) stats.msFirst, stats.tokPerSec));
                scrollDown();
            });
        }
        @Override public void confession(String text) { ui(() -> showDraft(text)); }
        @Override public void post(String text) { ui(() -> openComposer(text)); }
        @Override public void read(String text) { ui(() -> { showDraft(text); speak(text); }); }
    };

    // ── draft ───────────────────────────────────────────────────────────────

    private void showDraft(String text) {
        b.draftText.setText(text);
        b.draftCard.setVisibility(View.VISIBLE);
    }

    /** Letty never posts by herself: the draft goes to the composer and you post it there. */
    private void openComposer(String text) {
        Me me = SessionManager.get().cachedMe();
        String id = Drafts.get(this).save(me == null ? null : me.id, null, text, true);
        Intent i = new Intent(this, ComposeActivity.class);
        if (id != null) i.putExtra(ComposeActivity.EXTRA_DRAFT_ID, id);
        startActivity(i);
    }

    private void toggleRead(String text) {
        if (tts != null && tts.isSpeaking()) {
            tts.stop();
            b.draftRead.setText(R.string.letty_draft_read);
            return;
        }
        speak(text);
    }

    private void speak(String text) {
        if (tts == null) {
            tts = new TextToSpeech(this, status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { ui(() -> b.draftRead.setText(R.string.letty_draft_read)); }
                    @Override public void onError(String id) { ui(() -> b.draftRead.setText(R.string.letty_draft_read)); }
                });
                if (!ttsReady) {
                    Snackbar.make(b.getRoot(), R.string.letty_tts_missing, Snackbar.LENGTH_SHORT).show();
                    return;
                }
                speak(text);
            });
            return;
        }
        if (!ttsReady) return;
        boolean devanagari = text.codePoints().anyMatch(c -> c >= 0x0900 && c <= 0x097F);
        Locale loc = devanagari ? new Locale("hi", "IN") : new Locale("en", "IN");
        if (tts.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE) tts.setLanguage(loc);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "letty-draft");
        b.draftRead.setText(R.string.letty_draft_stop);
    }

    // ── persona ─────────────────────────────────────────────────────────────

    private void pickPersona() {
        if (runtime == null) return;
        List<Fmt.Persona> list = new ArrayList<>(runtime.personas.values());
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) {
            Fmt.Persona p = list.get(i);
            names[i] = p.relation == null || p.relation.isEmpty() ? p.name : p.name + " · " + p.relation;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.letty_pick_persona)
                .setItems(names, (d, which) -> {
                    Fmt.Persona p = list.get(which);
                    worker.execute(() -> runtime.setPersona(p.id));
                    b.persona.setText(getString(R.string.letty_persona, p.name));
                })
                .setNeutralButton(R.string.letty_new_chat, (d, w) -> newChat())
                .show();
    }

    private void newChat() {
        if (agent == null) return;
        Agent a = agent;
        worker.execute(a::resetChat);
        adapter.clear();
        b.draftCard.setVisibility(View.GONE);
        add(Msg.LETTY, getString(R.string.letty_hello));
        refreshActions();
    }

    // ── state ───────────────────────────────────────────────────────────────

    private void setReady(boolean ready) {
        b.input.setEnabled(ready);
        b.send.setEnabled(true);    // when not ready it opens the downloads screen
    }

    private void setBusy(boolean on) {
        busy = on;
        b.send.setIconResource(on ? R.drawable.ic_close : R.drawable.ic_send);
        if (!on && runtime != null && agent != null
                && getString(R.string.letty_status_thinking).contentEquals(b.status.getText())) {
            b.status.setText(runtime.brainOpen() ? R.string.letty_status_ready : R.string.letty_status_core_only);
        }
    }

    private void refreshActions() {
        if (agent == null) { b.actions.setVisibility(View.GONE); return; }
        boolean confirm = agent.awaitingConfirm();
        boolean undo = agent.canUndo();
        b.apply.setVisibility(confirm ? View.VISIBLE : View.GONE);
        b.cancel.setVisibility(confirm ? View.VISIBLE : View.GONE);
        b.undo.setVisibility(undo ? View.VISIBLE : View.GONE);
        b.actions.setVisibility(confirm || undo ? View.VISIBLE : View.GONE);
    }

    private void ui(Runnable r) {
        if (!isDestroyed()) runOnUiThread(() -> { if (!isDestroyed()) r.run(); });
    }

    private void add(int kind, String text) {
        adapter.add(new Msg(kind, text));
        scrollDown();
    }

    private void scrollDown() {
        if (adapter.getItemCount() > 0) b.messages.scrollToPosition(adapter.getItemCount() - 1);
    }

    // ── list ────────────────────────────────────────────────────────────────

    static final class Msg {
        static final int ME = 0, LETTY = 1, NOTE = 2;
        final int kind;
        String text;
        Msg(int kind, String text) { this.kind = kind; this.text = text; }
    }

    private final class Adapter extends RecyclerView.Adapter<Adapter.VH> {
        final List<Msg> items = new ArrayList<>();

        void add(Msg m) { items.add(m); notifyItemInserted(items.size() - 1); }

        void updateLast(String text) {
            for (int i = items.size() - 1; i >= 0; i--) {
                if (items.get(i).kind == Msg.LETTY) {
                    items.get(i).text = text;
                    notifyItemChanged(i);
                    return;
                }
            }
        }

        void clear() {
            int n = items.size();
            items.clear();
            notifyItemRangeRemoved(0, n);
        }

        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemLettyMessageBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Msg m = items.get(position);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) h.v.bubble.getLayoutParams();
            int amber = ContextCompat.getColor(LettyActivity.this, R.color.amber);
            int raised = ContextCompat.getColor(LettyActivity.this, R.color.surface_raised);
            h.v.bubble.setText(m.text);
            switch (m.kind) {
                case Msg.ME:
                    lp.gravity = Gravity.END;
                    h.v.bubble.setBackgroundTintList(ColorStateList.valueOf(ColorUtils.setAlphaComponent(amber, 0x40)));
                    h.v.bubble.setTextColor(ContextCompat.getColor(LettyActivity.this, R.color.text_primary));
                    h.v.bubble.setTextSize(15);
                    break;
                case Msg.LETTY:
                    lp.gravity = Gravity.START;
                    h.v.bubble.setBackgroundTintList(ColorStateList.valueOf(raised));
                    h.v.bubble.setTextColor(ContextCompat.getColor(LettyActivity.this, R.color.text_primary));
                    h.v.bubble.setTextSize(15);
                    break;
                default:
                    lp.gravity = Gravity.CENTER_HORIZONTAL;
                    h.v.bubble.setBackgroundTintList(ColorStateList.valueOf(0));
                    h.v.bubble.setTextColor(ContextCompat.getColor(LettyActivity.this, R.color.text_muted));
                    h.v.bubble.setTextSize(12);
            }
            h.v.bubble.setLayoutParams(lp);
        }

        @Override public int getItemCount() { return items.size(); }

        final class VH extends RecyclerView.ViewHolder {
            final ItemLettyMessageBinding v;
            VH(ItemLettyMessageBinding v) { super(v.getRoot()); this.v = v; }
        }
    }
}
