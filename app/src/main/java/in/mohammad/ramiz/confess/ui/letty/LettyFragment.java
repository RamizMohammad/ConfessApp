package in.mohammad.ramiz.confess.ui.letty;

import android.content.Context;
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
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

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
import androidx.fragment.app.Fragment;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.compose.ComposeActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Letty (beta). The chat never leaves the phone and isn't saved: leaving it forgets it.
 * All Letty work runs on one background thread, in order; the UI only posts messages to it.
 *
 * <p>A fragment so she can be a swipeable page on Home ({@link #embedded()}: no back button, the
 * composer above the floating bar) as well as her own screen (LettyActivity, from Settings). Brain is
 * opened in onResume and closed in onPause: Home keeps its pages alive, but only the one on screen
 * is resumed, so the model is in memory only while you're looking at Letty.
 */
public class LettyFragment extends Fragment {

    private static final String ARG_EMBEDDED = "embedded";

    /** Home's Letty page. */
    @NonNull
    public static LettyFragment embedded() {
        return make(true);
    }

    /** On her own screen (LettyActivity). */
    @NonNull
    public static LettyFragment standalone() {
        return make(false);
    }

    private static LettyFragment make(boolean embedded) {
        LettyFragment f = new LettyFragment();
        Bundle a = new Bundle();
        a.putBoolean(ARG_EMBEDDED, embedded);
        f.setArguments(a);
        return f;
    }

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

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = ActivityLettyBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        boolean embedded = requireArguments().getBoolean(ARG_EMBEDDED, false);
        EdgeInsets.padTop(b.topBar);
        if (embedded) composerAboveBar();
        else EdgeInsets.padBottom(b.composer, true);

        b.back.setVisibility(embedded ? View.GONE : View.VISIBLE);          // a Home page: no way "back"
        b.back.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        b.packs.setOnClickListener(v -> startActivity(new Intent(requireContext(), LettyPacksActivity.class)));
        b.persona.setOnClickListener(v -> pickPersona());

        LinearLayoutManager lm = new LinearLayoutManager(requireContext());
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
        b.draftClose.setOnClickListener(v -> { b.draftCard.setVisibility(View.GONE); updateHero(); });

        setUpSuggestions();
        setReady(false);
        b.status.setText(R.string.letty_status_loading);
        if (!adapter.items.isEmpty()) scrollDown();                // view re-made: same chat
        updateHero();
    }

    // ── Premium bits: welcome, suggestions, live dot, motion ────────────────

    /** Letty couldn't start / needs a download: the dot goes still and red. */
    private boolean stopped;
    @Nullable private android.animation.ObjectAnimator dotPulse;

    /** One tap = say it to Letty (or, before she's downloaded, open the downloads). */
    private void setUpSuggestions() {
        int[] ids = {R.string.letty_try_bigger, R.string.letty_try_dim, R.string.letty_try_write,
                R.string.letty_try_talk, R.string.letty_try_bar};
        float dp = getResources().getDisplayMetrics().density;
        b.suggestions.removeAllViews();
        for (int i = 0; i < ids.length; i++) {
            android.widget.TextView chip = new android.widget.TextView(requireContext());
            chip.setText(ids[i]);
            chip.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
            chip.setTextSize(13);
            chip.setBackgroundResource(R.drawable.bg_letty_chip);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Math.round(14 * dp), 0, Math.round(14 * dp), 0);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(36 * dp));
            if (i > 0) lp.setMarginStart(Math.round(8 * dp));
            final String say = chip.getText().toString();
            chip.setOnClickListener(v -> {
                in.mohammad.ramiz.confess.core.Haptics.tick(requireContext());
                b.input.setText(say);
                send();
            });
            b.suggestions.addView(chip, lp);
        }
    }

    /** The welcome hero and the suggestions show until you've said something. */
    private void updateHero() {
        if (b == null) return;
        boolean spoke = false;
        for (Msg m : adapter.items) if (m.kind == Msg.ME) { spoke = true; break; }
        boolean show = !spoke && b.draftCard.getVisibility() != View.VISIBLE;
        fade(b.hero, show);
        fade(b.suggestionsScroll, show);
    }

    private void fade(@NonNull View v, boolean show) {
        boolean shown = v.getVisibility() == View.VISIBLE;
        if (show == shown) return;
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            v.setVisibility(show ? View.VISIBLE : View.GONE);
            return;
        }
        v.animate().cancel();
        if (show) {
            v.setAlpha(0f);
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setDuration(220).start();
        } else {
            v.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                v.setVisibility(View.GONE);
                v.setAlpha(1f);
            }).start();
        }
    }

    /** The dot on her mark: pulsing while she wakes up or writes, amber when ready, red when stopped. */
    private void updateDot() {
        if (b == null) return;
        boolean working = busy || (agent == null && !stopped);
        int color = stopped ? R.color.brick
                : agent != null && runtime != null && !runtime.brainOpen() ? R.color.text_secondary
                : R.color.amber;
        b.statusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), color)));
        if (working && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            if (dotPulse == null) {
                dotPulse = android.animation.ObjectAnimator.ofPropertyValuesHolder(b.statusDot,
                        android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 1f, 0.35f),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 0.75f),
                        android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 0.75f));
                dotPulse.setDuration(700);
                dotPulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                dotPulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                dotPulse.start();
            }
        } else {
            stopPulse();
        }
    }

    private void stopPulse() {
        if (dotPulse != null) dotPulse.cancel();
        dotPulse = null;
        if (b != null) {
            b.statusDot.setAlpha(1f);
            b.statusDot.setScaleX(1f);
            b.statusDot.setScaleY(1f);
        }
    }

    /**
     * On Home the bar docks along the bottom on this page: the composer rises above it — or above
     * the keyboard when that's open (the bar is behind the keyboard then).
     */
    private void composerAboveBar() {
        final int l = b.composer.getPaddingLeft(), t = b.composer.getPaddingTop(),
                r = b.composer.getPaddingRight(), bottom = b.composer.getPaddingBottom();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(b.composer, (v, insets) -> {
            int nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            int ime = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
            int bar = in.mohammad.ramiz.confess.ui.home.NavBar.dockedClearance(v.getContext());
            v.setPadding(l, t, r, bottom + Math.max(ime, nav + bar));
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(b.composer);
    }

    @Override
    public void onResume() {
        super.onResume();
        final Context app = requireContext().getApplicationContext();
        worker.execute(() -> {
            try {
                if (runtime == null) runtime = LettyRuntime.get(app);
                Agent a = runtime.agent();
                if (a == null) {
                    ui(() -> {
                        stopped = true;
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
                    stopped = false;
                    b.persona.setText(getString(R.string.letty_persona, p.name));
                    b.status.setText(brain ? R.string.letty_status_ready : R.string.letty_status_core_only);
                    if (adapter.items.isEmpty()) add(Msg.LETTY, getString(R.string.letty_hello));
                    setReady(true);
                    refreshActions();
                });
            } catch (Throwable t) {
                ui(() -> {
                    stopped = true;
                    b.status.setText(getString(R.string.letty_status_failed, String.valueOf(t.getMessage())));
                    setReady(false);
                });
            }
        });
    }

    @Override
    public void onPause() {
        super.onPause();
        if (runtime != null) {
            runtime.stopBrain();                    // ends a reply in progress
            if (!worker.isShutdown()) worker.execute(runtime::closeBrain);    // runs after it, frees the model
        }
        if (tts != null) tts.stop();
        // Swiped away mid-typing: put the keyboard down.
        if (b != null) {
            android.view.inputmethod.InputMethodManager imm = requireContext()
                    .getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (imm != null) imm.hideSoftInputFromWindow(b.input.getWindowToken(), 0);
        }
    }

    @Override
    public void onDestroyView() {
        stopPulse();
        b.messages.setAdapter(null);
        b = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (agent != null && !worker.isShutdown()) {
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
            startActivity(new Intent(requireContext(), LettyPacksActivity.class));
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
        @Override public void confirm(String title, String newValue) { ui(LettyFragment.this::refreshActions); }
        @Override public void applied(String id, Object value, boolean undoable) { ui(LettyFragment.this::refreshActions); }
        @Override public void open(Catalog.Setting s) { ui(() -> Screens.open(requireActivity(), s)); }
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
        if (b.draftCard.getVisibility() != View.VISIBLE && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            float dp = getResources().getDisplayMetrics().density;
            b.draftCard.setAlpha(0f);
            b.draftCard.setTranslationY(24 * dp);
            b.draftCard.setVisibility(View.VISIBLE);
            b.draftCard.animate().alpha(1f).translationY(0f).setDuration(320)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        } else {
            b.draftCard.setVisibility(View.VISIBLE);
        }
        updateHero();
    }

    /** Letty never posts by herself: the draft goes to the composer and you post it there. */
    private void openComposer(String text) {
        Me me = SessionManager.get().cachedMe();
        String id = Drafts.get(requireContext()).save(me == null ? null : me.id, null, text, true);
        Intent i = new Intent(requireContext(), ComposeActivity.class);
        if (id != null) i.putExtra(ComposeActivity.EXTRA_DRAFT_ID, id);
        startActivity(i, in.mohammad.ramiz.confess.ui.nav.Nav.composeAnimation(requireContext()).toBundle());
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
            tts = new TextToSpeech(requireContext().getApplicationContext(), status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { }
                    @Override public void onDone(String id) { ui(() -> b.draftRead.setText(R.string.letty_draft_read)); }
                    @Override public void onError(String id) { ui(() -> b.draftRead.setText(R.string.letty_draft_read)); }
                });
                if (!ttsReady) {
                    if (b != null) Note.bad(b.getRoot(), R.string.letty_tts_missing, Snackbar.LENGTH_SHORT).show();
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
        String now = b.persona.getText() == null ? "" : b.persona.getText().toString();
        in.mohammad.ramiz.confess.ui.components.ChoiceSheet sheet =
                in.mohammad.ramiz.confess.ui.components.ChoiceSheet.with(requireContext()).title(R.string.letty_pick_persona);
        for (Fmt.Persona p : list) {
            sheet.option(R.drawable.ic_user, p.name, p.relation == null || p.relation.isEmpty() ? null : p.relation,
                    now.equals(getString(R.string.letty_persona, p.name)), () -> {
                        worker.execute(() -> runtime.setPersona(p.id));
                        if (b != null) b.persona.setText(getString(R.string.letty_persona, p.name));
                    });
        }
        sheet.command(R.drawable.ic_refresh, R.string.letty_new_chat, this::newChat).show();
    }

    private void newChat() {
        if (agent == null) return;
        Agent a = agent;
        worker.execute(a::resetChat);
        adapter.clear();
        b.draftCard.setVisibility(View.GONE);
        add(Msg.LETTY, getString(R.string.letty_hello));
        refreshActions();
        updateHero();
    }

    // ── state ───────────────────────────────────────────────────────────────

    private void setReady(boolean ready) {
        b.input.setEnabled(ready);
        b.send.setEnabled(true);    // when not ready it opens the downloads screen
        b.input.setAlpha(ready ? 1f : 0.55f);
        updateDot();
    }

    private void setBusy(boolean on) {
        busy = on;
        b.send.setIconResource(on ? R.drawable.ic_close : R.drawable.ic_send);
        b.send.setContentDescription(getString(on ? R.string.letty_draft_stop : R.string.letty_send));
        if (!on && runtime != null && agent != null
                && getString(R.string.letty_status_thinking).contentEquals(b.status.getText())) {
            b.status.setText(runtime.brainOpen() ? R.string.letty_status_ready : R.string.letty_status_core_only);
        }
        updateDot();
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

    /** Back on the main thread, only while the view is there (Letty work can outlive a swipe). */
    private void ui(Runnable r) {
        android.app.Activity a = getActivity();
        if (a == null || a.isDestroyed()) return;
        a.runOnUiThread(() -> { if (b != null && isAdded()) r.run(); });
    }

    private void add(int kind, String text) {
        adapter.add(new Msg(kind, text));
        scrollDown();
        updateHero();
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

        void add(Msg m) {
            items.add(m);
            notifyItemInserted(items.size() - 1);
            // The line before may lose its avatar (only the last of her run keeps it).
            if (items.size() > 1) notifyItemChanged(items.size() - 2);
        }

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
            animatedUpTo = -1;
            notifyItemRangeRemoved(0, n);
        }



        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemLettyMessageBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        /** Lines added after this index ease in (earlier ones — e.g. after a rotation — don't). */
        int animatedUpTo = -1;

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Msg m = items.get(position);
            Context ctx = h.v.bubble.getContext();
            boolean typing = m.kind == Msg.LETTY && "…".equals(m.text);
            h.v.bubble.setText(m.text);
            h.v.bubble.setVisibility(typing ? View.GONE : View.VISIBLE);
            h.v.typing.setVisibility(typing ? View.VISIBLE : View.GONE);
            if (typing) h.startDots(); else h.stopDots();
            // Her mark only on the last of her lines in a row (like a signature).
            boolean hers = m.kind == Msg.LETTY;
            boolean nextHers = position + 1 < items.size() && items.get(position + 1).kind == Msg.LETTY;
            h.v.avatarBox.setVisibility(hers ? (nextHers ? View.INVISIBLE : View.VISIBLE) : View.GONE);
            switch (m.kind) {
                case Msg.ME:
                    h.v.row.setGravity(Gravity.END | Gravity.BOTTOM);
                    h.v.bubble.setBackgroundResource(R.drawable.bg_letty_bubble_me);
                    h.v.bubble.setTextColor(ContextCompat.getColor(ctx, R.color.paper_ink));
                    h.v.bubble.setTextSize(15);
                    h.v.bubble.setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
                    break;
                case Msg.LETTY:
                    h.v.row.setGravity(Gravity.START | Gravity.BOTTOM);
                    h.v.bubble.setBackgroundResource(R.drawable.bg_letty_bubble_her);
                    h.v.bubble.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
                    h.v.bubble.setTextSize(15);
                    h.v.bubble.setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11));
                    break;
                default:
                    h.v.row.setGravity(Gravity.CENTER_HORIZONTAL);
                    h.v.bubble.setBackgroundResource(R.drawable.bg_letty_note);
                    h.v.bubble.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted));
                    h.v.bubble.setTextSize(12);
                    h.v.bubble.setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5));
            }
            if (position > animatedUpTo) {
                animatedUpTo = position;
                if (android.animation.ValueAnimator.areAnimatorsEnabled() && position > 0) {
                    View row = h.v.row;
                    row.setAlpha(0f);
                    row.setTranslationY(dp(ctx, 12));
                    row.animate().alpha(1f).translationY(0f).setDuration(260)
                            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
                }
            }
        }

        @Override
        public void onViewRecycled(@NonNull VH h) {
            h.stopDots();
            h.v.row.animate().cancel();
            h.v.row.setAlpha(1f);
            h.v.row.setTranslationY(0f);
        }

        @Override public int getItemCount() { return items.size(); }

        final class VH extends RecyclerView.ViewHolder {
            final ItemLettyMessageBinding v;
            private final List<android.animation.Animator> dots = new ArrayList<>();
            VH(ItemLettyMessageBinding v) { super(v.getRoot()); this.v = v; }

            /** Three amber dots rising and fading in turn while she writes. */
            void startDots() {
                if (!dots.isEmpty() || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
                View[] d = {v.dot1, v.dot2, v.dot3};
                float lift = -4 * v.getRoot().getResources().getDisplayMetrics().density;
                for (int i = 0; i < d.length; i++) {
                    android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder(d[i],
                            android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, 0f, lift),
                            android.animation.PropertyValuesHolder.ofFloat(View.ALPHA, 0.35f, 1f));
                    a.setDuration(360);
                    a.setStartDelay(i * 140L);
                    a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                    a.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                    a.start();
                    dots.add(a);
                }
            }

            void stopDots() {
                for (android.animation.Animator a : dots) a.cancel();
                dots.clear();
                for (View d : new View[]{v.dot1, v.dot2, v.dot3}) { d.setTranslationY(0f); d.setAlpha(1f); }
            }
        }

        private int dp(Context c, int v) {
            return Math.round(v * c.getResources().getDisplayMetrics().density);
        }
    }
}
