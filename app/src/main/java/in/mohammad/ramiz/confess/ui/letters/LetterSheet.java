package in.mohammad.ramiz.confess.ui.letters;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Care;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Letters;
import in.mohammad.ramiz.confess.data.repo.LettersRepository;
import in.mohammad.ramiz.confess.databinding.PopLetterBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.MenuCard;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.Pop;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.compose.Moderation;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Reading one letter. A new one from a stranger is closed: pressing the seal breaks it and the words are there. It can
 * be answered once. The menu puts it away, keeps its writer away, or reports it.
 */
final class LetterSheet {

    private final Activity a;
    private final LettersRepository repo = new LettersRepository();
    private final PopLetterBinding v;
    private final Pop pop;
    private final Runnable changed;
    @Nullable private Letters.Stranger s;
    private boolean cracked, opening;

    private LetterSheet(@NonNull Activity a, @NonNull Runnable changed) {
        this.a = a;
        this.changed = changed;
        v = PopLetterBinding.inflate(LayoutInflater.from(a));
        int paper = PaperTone.paper(a), ink = PaperTone.ink(a), meta = PaperTone.meta(a);
        v.paper.setBackgroundTintList(ColorStateList.valueOf(paper));
        v.cover.setBackgroundTintList(ColorStateList.valueOf(paper));
        v.words.setTextColor(ink);
        v.answerWords.setTextColor(ink);
        v.who.setTextColor(meta);
        v.answerWho.setTextColor(meta);
        v.coverSays.setTextColor(meta);
        v.rule.setBackgroundColor(PaperTone.rule(a));
        v.more.setImageTintList(ColorStateList.valueOf(meta));
        pop = new Pop(a, v.getRoot()).onClosed(changed);
    }

    // ── Mine ─────────────────────────────────────────────────────────────────

    /** Something I wrote for myself. {@code away} is asked for by holding its button down. */
    static void mine(@NonNull Activity a, @NonNull CharSequence who, @NonNull String words, int awayLabel, int awayTitle, int awayBody,
                     @NonNull ConfessDialog.Action away) {
        LetterSheet l = new LetterSheet(a, () -> { });
        l.v.who.setText(who);
        l.v.words.setText(words);
        l.v.more.setOnClickListener(x -> new MenuCard(a).row(R.drawable.ic_flame, a.getString(awayLabel), true, false, () -> {
            l.pop.dismiss();
            burn(a, words, awayLabel, awayTitle, awayBody, away);
        }).show(x, false));
        l.pop.show(l.v.inside, false);
    }

    static void burn(@NonNull Activity a, @Nullable String words, int label, int title, int body, @NonNull ConfessDialog.Action away) {
        ConfessDialog d = ConfessDialog.with(a).title(title).body(body).hold().primary(label, away).secondary(R.string.pop_keep_it, null);
        if (words != null) d.quote(null, words); else d.icon(R.drawable.ic_flame);
        d.show();
    }

    // ── A stranger ───────────────────────────────────────────────────────────

    static void stranger(@NonNull Activity a, @NonNull Letters.Stranger s, @NonNull Runnable changed) {
        LetterSheet l = new LetterSheet(a, changed);
        l.s = s;
        boolean closed = Letters.Stranger.NEW.equals(s.state);
        l.v.cover.setVisibility(closed ? View.VISIBLE : View.GONE);
        if (closed) l.v.cover.setOnClickListener(x -> l.breakSeal());
        else l.fill();
        l.v.more.setOnClickListener(l::menu);
        l.v.main.setOnClickListener(x -> l.write());
        l.v.care.setOnClickListener(x -> Care.reach(a));
        if (s.mine && s.newReply) l.repo.open(s.id, new ApiCallback<Letters.Stranger>() {      // I've seen their answer
            @Override public void onSuccess(Letters.Stranger now) { }
            @Override public void onError(ApiException e) { }
        });
        l.pop.show(closed ? null : l.v.inside, false);
    }

    private void breakSeal() {
        if (opening || s == null) return;
        opening = true;
        Haptics.click(a);
        v.seal.crack(() -> {
            cracked = true;
            reveal();
        });
        repo.open(s.id, new ApiCallback<Letters.Stranger>() {
            @Override public void onSuccess(Letters.Stranger now) {
                s = now;
                reveal();
            }
            @Override public void onError(ApiException e) {
                opening = cracked = false;
                v.seal.set(true);
                v.coverSays.setText(e.userMessage(a));
            }
        });
    }

    /** Both: the seal is off, and the words are here. */
    private void reveal() {
        if (!cracked || s == null || s.text == null) return;
        if (Motion.enabled()) TransitionManager.beginDelayedTransition((ViewGroup) v.getRoot().getRootView(), new ChangeBounds().setDuration(320));
        fill();
        if (!Motion.enabled()) {
            v.cover.setVisibility(View.GONE);
            return;
        }
        v.cover.animate().alpha(0f).setDuration(240).withLayer().withEndAction(() -> v.cover.setVisibility(View.GONE)).start();
        Motion.rise(v.inside);
    }

    private void fill() {
        if (s == null) return;
        String day = LetterWords.day(s.at);
        v.who.setText(a.getString(s.mine ? R.string.letter_you_wrote : R.string.letter_they_wrote, day));
        v.words.setText(s.text);
        boolean answered = s.reply != null;
        v.answer.setVisibility(answered ? View.VISIBLE : View.GONE);
        v.answerWho.setText(s.mine ? R.string.letter_they_answered : R.string.letter_you_answered);
        v.answerWords.setText(s.reply);
        String n = Care.number(a);
        v.care.setVisibility(s.care ? View.VISIBLE : View.GONE);
        v.care.setText(s.mine ? n == null ? a.getString(R.string.care_mine_find) : a.getString(R.string.care_mine, n)
                : n == null ? a.getString(R.string.care_theirs_find) : a.getString(R.string.care_theirs, n));
        boolean can = !s.mine && !answered;
        v.main.setVisibility(can ? View.VISIBLE : View.GONE);
        v.main.setText(R.string.letter_answer);
    }

    private void write() {
        Letters.Stranger to = s;
        if (to == null) return;
        pop.dismiss();
        ConfessDialog.with(a)
                .quote(a.getString(R.string.letter_a_stranger), to.text)
                .title(R.string.letter_answer_title)
                .body(R.string.letter_answer_body)
                .input(R.string.letter_answer_hint, null, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 500)
                .needs(t -> !t.trim().isEmpty())
                .primary(R.string.letter_send, d -> {
                    d.busy(true);
                    repo.answer(to.id, d.text().trim(), new ApiCallback<Letters.Stranger>() {
                        @Override public void onSuccess(Letters.Stranger now) {
                            d.done(() -> {
                                Say.ok(a, R.string.letter_answer_sent);
                                changed.run();
                            });
                        }
                        @Override public void onError(ApiException e) { d.error(Moderation.explain(a, e)); }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void menu(@NonNull View anchor) {
        Letters.Stranger one = s;
        if (one == null) return;
        MenuCard m = new MenuCard(a);
        m.row(R.drawable.ic_trash, a.getString(one.mine ? R.string.letter_throw : R.string.letter_put_away), false, false, () -> away(one, false));
        if (!one.mine || one.reply != null) {
            m.row(R.drawable.ic_ban, a.getString(R.string.letter_never), false, false, () -> away(one, true));
            m.row(R.drawable.ic_flag, a.getString(R.string.letter_report), true, false, () -> report(one));
        }
        m.show(anchor, false);
    }

    private void away(@NonNull Letters.Stranger one, boolean never) {
        repo.putAway(one.id, never, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject x) {
                Say.ok(a, never ? R.string.letter_never_done : R.string.letter_away_done);
                pop.dismiss();
                changed.run();
            }
            @Override public void onError(ApiException e) { Say.bad(a, e.userMessage(a)); }
        });
    }

    private void report(@NonNull Letters.Stranger one) {
        pop.dismiss();
        ConfessDialog.with(a).icon(R.drawable.ic_flag).title(R.string.letter_report_title).body(R.string.letter_report_body).danger()
                .primary(R.string.letter_report, d -> {
                    d.busy(true);
                    repo.report(one.id, new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject x) {
                            d.done(() -> {
                                Say.ok(a, R.string.reported);
                                changed.run();
                            });
                        }
                        @Override public void onError(ApiException e) { d.error(e.userMessage(a)); }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }
}
