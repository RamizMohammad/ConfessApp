package in.mohammad.ramiz.confess.ui.letters;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.drafts.KeptLetters;
import in.mohammad.ramiz.confess.data.model.Letters;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.LettersRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityLetterBoxBinding;
import in.mohammad.ramiz.confess.databinding.ItemLetterBinding;
import in.mohammad.ramiz.confess.databinding.ItemLetterHeadBinding;
import in.mohammad.ramiz.confess.databinding.ItemLetterNoneBinding;
import in.mohammad.ramiz.confess.databinding.ItemLetterPartBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.EnvelopeView;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Me, "Letter box": everything I wrote that isn't an ordinary confession, and what strangers wrote to me.
 *
 *   From strangers    a new one is sealed; opened, it can be answered once
 *   To strangers      looking for a reader, on its way, read, answered
 *   Sealed            nobody can read them, not even me, until their day
 *   Opened            what has come back from an earlier me
 *   Only yours        on this phone alone (KeptLetters); they can be burned
 */
public class LetterBoxActivity extends BaseActivity {

    /** The valley begins this far down in Home's scene, like behind the writing page. */
    private static final int DOWN = 104;

    private ActivityLetterBoxBinding b;
    private final LettersRepository repo = new LettersRepository();
    private final Rows rows = new Rows();
    @Nullable private Letters.Box box;
    @Nullable private List<Letters.Sealed> sealed;
    @Nullable private String userId;
    private boolean cameIn;
    private int asking;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityLetterBoxBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.list, false);
        b.scene.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> v.setTranslationY(-b.scene.above(DOWN, r - l)));
        ViewCompat.setOnApplyWindowInsetsListener(b.scene, (v, in) -> {
            b.scene.setBar(in.getInsets(WindowInsetsCompat.Type.statusBars()).top);
            return in;
        });
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.list.setLayoutManager(new LinearLayoutManager(this));
        b.list.setAdapter(rows);
        b.list.setItemAnimator(null);
        Me me = SessionManager.get().cachedMe();
        userId = me == null ? null : me.id;
    }

    @Override
    protected void onResume() {
        super.onResume();
        b.scene.refresh();
        load();
    }

    private void load() {
        if (asking > 0) return;
        asking = 2;
        b.loading.setVisibility(box == null && sealed == null ? View.VISIBLE : View.GONE);
        repo.box(new ApiCallback<Letters.Box>() {
            @Override public void onSuccess(Letters.Box now) {
                box = now;
                answered(null);
            }
            @Override public void onError(ApiException e) { answered(e); }
        });
        repo.sealed(new ApiCallback<Letters.SealedList>() {
            @Override public void onSuccess(Letters.SealedList now) {
                sealed = now.letters;
                answered(null);
            }
            @Override public void onError(ApiException e) { answered(e); }
        });
    }

    @Nullable private ApiException wrong;

    private void answered(@Nullable ApiException e) {
        if (e != null) wrong = e;
        if (--asking > 0 || isDestroyed()) return;
        b.loading.setVisibility(View.GONE);
        if (wrong != null) Note.bad(b.root, wrong.userMessage(this), Snackbar.LENGTH_LONG).setAction(R.string.action_retry, v -> load()).show();
        wrong = null;
        show();
    }

    // ── What's in it ─────────────────────────────────────────────────────────

    private void show() {
        List<Row> all = new ArrayList<>();
        if (box != null && box.received != null && !box.received.isEmpty()) {
            all.add(Row.head(getString(R.string.letterbox_from)));
            for (Letters.Stranger s : box.received) all.add(received(s));
        }
        if (box != null && box.written != null && !box.written.isEmpty()) {
            all.add(Row.head(getString(R.string.letterbox_to)));
            for (Letters.Stranger s : box.written) all.add(written(s));
        }
        boolean closed = false, open = false;
        if (sealed != null) {
            for (Letters.Sealed s : sealed) {
                if (!s.open && !closed) all.add(Row.head(getString(R.string.letterbox_sealed)));
                if (s.open && !open) all.add(Row.head(getString(R.string.letterbox_opened)));
                closed |= !s.open;
                open |= s.open;
                all.add(s.open ? opened(s) : closed(s));
            }
        }
        List<KeptLetters.Kept> kept = KeptLetters.get(this).list(userId);
        if (!kept.isEmpty()) {
            all.add(Row.head(getString(R.string.letterbox_mine)));
            for (KeptLetters.Kept k : kept) all.add(mine(k));
        }
        if (all.isEmpty() && box != null) all.add(new Row(Row.NONE));
        if (box != null) all.add(new Row(Row.PART));
        rows.show(all);
        if (!cameIn && !all.isEmpty()) {
            cameIn = true;
            if (Motion.enabled()) Motion.enterList(b.list);
        }
    }

    @NonNull
    private Row received(@NonNull Letters.Stranger s) {
        if (Letters.Stranger.NEW.equals(s.state)) {
            return Row.letter(EnvelopeView.SEALED, getString(R.string.letter_new), null, getString(R.string.letter_new_line), true, () -> read(s));
        }
        return Row.letter(EnvelopeView.OPEN, null, LetterWords.start(s.text),
                getString(s.reply != null ? R.string.letter_you_answered : R.string.letter_can_answer), false, () -> read(s));
    }

    @NonNull
    private Row written(@NonNull Letters.Stranger s) {
        int says = s.newReply ? R.string.letter_reply_new : Letters.Stranger.ANSWERED.equals(s.state) ? R.string.letter_they_answered
                : Letters.Stranger.READ.equals(s.state) ? R.string.letter_was_read
                : Letters.Stranger.SENT.equals(s.state) ? R.string.letter_on_its_way : R.string.letter_looking;
        return Row.letter(s.newReply ? EnvelopeView.SEALED : s.reply != null ? EnvelopeView.OPEN : EnvelopeView.CLOSED, null,
                LetterWords.start(s.text), getString(says), s.newReply, () -> read(s));
    }

    private void read(@NonNull Letters.Stranger s) {
        LetterSheet.stranger(this, s, this::load);
    }

    /** Until its day it says when, and can only be thrown away. */
    @NonNull
    private Row closed(@NonNull Letters.Sealed s) {
        String day = LetterWords.day(s.opensAt);
        String name = s.letterTo != null ? getString(R.string.sealed_to, s.letterTo) : getString(s.forAll ? R.string.sealed_for_all : R.string.sealed_for_me);
        return Row.letter(EnvelopeView.SEALED, name, null, getString(R.string.sealed_opens, day), false, () ->
                ConfessDialog.with(this).icon(R.drawable.ic_clock)
                        .title(getString(R.string.sealed_opens, day))
                        .body(getString(s.forAll ? R.string.sealed_body_all : R.string.sealed_body, LetterWords.day(s.createdAt)))
                        .primary(R.string.sealed_leave, ConfessDialog::dismiss)
                        .secondary(R.string.sealed_throw, () -> LetterSheet.burn(this, null, R.string.sealed_throw_hold,
                                R.string.sealed_throw_title, R.string.sealed_throw_body, d -> throwAway(s, d)))
                        .show());
    }

    @NonNull
    private Row opened(@NonNull Letters.Sealed s) {
        String was = getString(R.string.sealed_was, LetterWords.day(s.createdAt));
        return Row.letter(EnvelopeView.OPEN, null, LetterWords.start(s.text), was, false, () -> {
            if (s.postId != null) Nav.post(this, s.postId, false);
            else LetterSheet.mine(this, was, s.text == null ? "" : s.text, R.string.letter_burn_hold, R.string.letter_burn_title,
                    R.string.letter_burn_body, d -> throwAway(s, d));
        });
    }

    private void throwAway(@NonNull Letters.Sealed s, @NonNull ConfessDialog d) {
        d.busy(true);
        repo.throwSealed(s.id, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject x) { d.done(LetterBoxActivity.this::load); }
            @Override public void onError(ApiException e) { d.error(e.userMessage(LetterBoxActivity.this)); }
        });
    }

    @NonNull
    private Row mine(@NonNull KeptLetters.Kept k) {
        String day = getString(R.string.kept_on, LetterWords.day(k.at));
        String words = k.letterTo == null ? k.text : getString(R.string.letter_to_line, k.letterTo) + "\n\n" + k.text;
        return Row.letter(EnvelopeView.SLIP, null, LetterWords.start(words), day, false, () ->
                LetterSheet.mine(this, day, words, R.string.letter_burn_hold, R.string.letter_burn_title, R.string.letter_burn_body, d -> {
                    KeptLetters.get(this).burn(userId, k.id);
                    d.done(this::show);
                }));
    }

    // ── The rows ─────────────────────────────────────────────────────────────

    private static final class Row {
        static final int HEAD = 0, LETTER = 1, PART = 2, NONE = 3;

        final int type;
        int picture;
        /** What it is, or how it begins: one of them. */
        @Nullable String title, start;
        @Nullable String line;
        boolean lit;
        @Nullable Runnable open;

        Row(int type) {
            this.type = type;
        }

        @NonNull
        static Row head(@NonNull String title) {
            Row r = new Row(HEAD);
            r.title = title;
            return r;
        }

        @NonNull
        static Row letter(int picture, @Nullable String title, @Nullable String start, @NonNull String line, boolean lit, @NonNull Runnable open) {
            Row r = new Row(LETTER);
            r.picture = picture;
            r.title = title;
            r.start = start;
            r.line = line;
            r.lit = lit;
            r.open = open;
            return r;
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ViewBinding b;

        Holder(@NonNull ViewBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    private final class Rows extends RecyclerView.Adapter<Holder> {

        private final List<Row> all = new ArrayList<>();

        void show(@NonNull List<Row> now) {
            all.clear();
            all.addAll(now);
            notifyDataSetChanged();
        }

        @Override public int getItemCount() { return all.size(); }

        @Override public int getItemViewType(int at) { return all.get(at).type; }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater inf = getLayoutInflater();
            switch (type) {
                case Row.HEAD: return new Holder(ItemLetterHeadBinding.inflate(inf, parent, false));
                case Row.PART: return new Holder(ItemLetterPartBinding.inflate(inf, parent, false));
                case Row.NONE: return new Holder(ItemLetterNoneBinding.inflate(inf, parent, false));
                default: return new Holder(ItemLetterBinding.inflate(inf, parent, false));
            }
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int at) {
            Row r = all.get(at);
            if (r.type == Row.HEAD) {
                ((ItemLetterHeadBinding) h.b).head.setText(r.title);
            } else if (r.type == Row.PART) {
                part((ItemLetterPartBinding) h.b);
            } else if (r.type == Row.NONE) {
                ItemLetterNoneBinding v = (ItemLetterNoneBinding) h.b;
                v.noneEnvelope.show(EnvelopeView.SEALED);
                v.noneWrite.setOnClickListener(x -> Nav.compose(LetterBoxActivity.this));
            } else {
                ItemLetterBinding v = (ItemLetterBinding) h.b;
                v.envelope.show(r.picture);
                v.title.setVisibility(r.title == null ? View.GONE : View.VISIBLE);
                v.title.setText(r.title);
                v.start.setVisibility(r.start == null ? View.GONE : View.VISIBLE);
                v.start.setText(r.start);
                v.line.setText(r.line);
                v.line.setTextColor(ContextCompat.getColor(LetterBoxActivity.this, r.lit ? R.color.dock_on : R.color.text_secondary));
                v.letter.setOnClickListener(x -> {
                    if (r.open != null) r.open.run();
                });
            }
        }
    }

    /** Letters from strangers: on or off, at once; back again when the server didn't hear it. */
    private void part(@NonNull ItemLetterPartBinding v) {
        boolean on = box != null && box.on;
        v.part.setOnCheckedChangeListener(null);
        v.part.setChecked(on);
        v.partSub.setText(on ? R.string.letterbox_part_on : R.string.letterbox_part_off);
        v.partText.setOnClickListener(x -> v.part.toggle());
        v.part.setOnCheckedChangeListener((x, now) -> {
            Haptics.tick(this);
            v.partSub.setText(now ? R.string.letterbox_part_on : R.string.letterbox_part_off);
            if (box != null) box.on = now;
            repo.takePart(now, new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject done) { }
                @Override public void onError(ApiException e) {
                    if (isDestroyed()) return;
                    if (box != null) box.on = !now;
                    part(v);
                    Note.bad(b.root, e.userMessage(LetterBoxActivity.this), Snackbar.LENGTH_LONG).show();
                }
            });
        });
    }
}
