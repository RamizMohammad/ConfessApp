package in.mohammad.ramiz.confess.ui.dm;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.dm.DmSocket;
import in.mohammad.ramiz.confess.databinding.FragmentRequestsBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmRequestBinding;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * People who want to whisper, one letter at a time: their face, their name and their first words, with
 * the next letters under it. "Let in" and it flies up; "Not now" and it falls away. The sender never
 * learns that it was looked at. If the server says no, the letter comes back.
 */
public class RequestsFragment extends Fragment {

    /** How the letters lie: the top one, and two under it. */
    private static final float[] TURN = {-1.2f, 1.8f, -2.4f}, DOWN = {0f, 12f, 24f}, SIZE = {1f, .965f, .93f};
    private static final int[] PAPER = {0xFFEDE6DA, 0xFFCFC6B7, 0xFFABA396};
    private static final PathInterpolator UP = new PathInterpolator(.4f, 0f, .7f, .4f), FALL = new PathInterpolator(.4f, 0f, .8f, .5f);

    private FragmentRequestsBinding b;
    private DmEngine engine;
    private final List<DmModels.Conv> asking = new ArrayList<>();
    /** Answered here: an older answer from the server doesn't bring them back. */
    private final Set<String> answered = new HashSet<>();
    /** The letters on screen, the top one first. */
    private final List<Letter> deck = new ArrayList<>();
    @Nullable private String cursor;
    private boolean loading, known, socketHeld, away;
    private int left;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentRequestsBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        engine = DmEngine.get(requireContext());
        EdgeInsets.padSystemBars(b.page, false);
        deck.clear();
        b.back.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        b.block.setOnClickListener(v -> {
            if (deck.isEmpty()) return;
            Letter top = deck.get(0);
            DmUi.blockOrReport(requireContext(), top.c, top.last, () -> {
                if (b == null || deck.isEmpty() || deck.get(0) != top) return;
                gone(top);
                leave(top, false);
            });
        });
        b.stateAction.setOnClickListener(v -> {
            b.state.setVisibility(View.GONE);
            b.loading.setVisibility(View.VISIBLE);
            load(true);
        });
        DmEvents.changes().observe(getViewLifecycleOwner(), t -> read());
        load(true);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!socketHeld) {
            DmSocket.acquire(requireContext());
            socketHeld = true;
        }
        engine.ensureOn(null);
        engine.syncNow();                             // their words are opened on this phone
        if (away) load(true);                         // maybe answered inside the chat
        away = false;
    }

    @Override
    public void onPause() {
        if (socketHeld) {
            DmSocket.release();
            socketHeld = false;
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        for (Letter l : deck) l.v.getRoot().animate().cancel();
        deck.clear();
        b = null;
        super.onDestroyView();
    }

    private void load(boolean fresh) {
        if (loading || (!fresh && cursor == null)) return;
        loading = true;
        engine.conversations("requests", fresh ? null : cursor, new DmEngine.Done<DmModels.ConvPage>() {
            @Override public void ok(DmModels.ConvPage page) {
                loading = false;
                if (b == null || !isAdded()) return;
                known = true;
                left = page.requests;
                if (fresh) asking.clear();
                for (DmModels.Conv c : page.items) if (!answered.contains(c.id)) asking.add(c);
                cursor = page.nextCursor;
                deal();
            }
            @Override public void fail(@NonNull ApiException e) {
                loading = false;
                if (b == null || !isAdded()) return;
                b.loading.setVisibility(View.GONE);
                if (!known) {                          // nothing to show yet: say why, and try again
                    b.state.setVisibility(View.VISIBLE);
                    b.stateTitle.setText(e.userMessage(requireContext()));
                    b.stateBody.setVisibility(View.GONE);
                    b.stateAction.setVisibility(View.VISIBLE);
                } else {
                    Note.bad(b.root, e.userMessage(requireContext()), Snackbar.LENGTH_LONG).show();
                }
            }
        });
    }

    // ── The letters ───────────────────────────────────────────────────────────

    private final class Letter {
        final DmModels.Conv c;
        final ItemDmRequestBinding v;
        final GradientDrawable paper = new GradientDrawable();
        @Nullable DmMessage last;
        int place = -1;

        Letter(@NonNull DmModels.Conv c) {
            this.c = c;
            v = ItemDmRequestBinding.inflate(getLayoutInflater(), b.deck, false);
            paper.setCornerRadius(getResources().getDimension(R.dimen.radius_card));
            v.getRoot().setBackground(paper);
            String alias = alias();
            v.face.setAvatar(c.with != null ? c.with.avatar : null);
            v.name.setText(alias);
            v.time.setText(DmUi.ago(requireContext(), DmUi.ms(c.lastMessageAt)));
            v.who.setOnClickListener(x -> Nav.profile(requireContext(), alias));
            v.words.setOnClickListener(x -> {
                away = true;
                engine.remember(c);
                Nav.chat(requireContext(), c.id, alias);
            });
            v.words.addOnLayoutChangeListener((x, l, t, r, z, ol, ot, or, oz) -> {
                int lines = Math.max(1, (z - t) / Math.max(1, v.words.getLineHeight()));
                if (lines != v.words.getMaxLines()) v.words.post(() -> v.words.setMaxLines(lines));
            });
            v.no.setOnClickListener(x -> answer(this, false));
            v.yes.setOnClickListener(x -> answer(this, true));
        }

        @NonNull
        String alias() {
            return c.with != null && c.with.alias != null ? c.with.alias : "";
        }

        void say(@Nullable DmMessage m) {
            last = m != null && !m.mine && !m.isNotice() ? m : last;
            v.words.setText(last == null ? getString(R.string.dm_request_opening)
                    : last.isGif() ? getString(R.string.dm_request_gif) : last.preview());
        }

        /** To its place in the pile: only the top letter can be read and answered. */
        void lie(int at, boolean move) {
            if (at == place) return;
            int was = place;
            place = at;
            View p = v.getRoot();
            float dp = getResources().getDisplayMetrics().density;
            p.setElevation((10 - 3 * at) * dp);
            boolean top = at == 0;
            v.inside.setImportantForAccessibility(top ? View.IMPORTANT_FOR_ACCESSIBILITY_YES : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            for (View x : new View[]{v.who, v.words, v.no, v.yes}) x.setClickable(top);
            if (!move || was < 0 || !Motion.enabled()) {
                p.setRotation(TURN[at]);
                p.setTranslationY(DOWN[at] * dp);
                p.setScaleX(SIZE[at]);
                p.setScaleY(SIZE[at]);
                paper.setColor(PAPER[at]);
                v.inside.setAlpha(top ? 1f : 0f);
                return;
            }
            p.animate().rotation(TURN[at]).translationY(DOWN[at] * dp).translationX(0f).scaleX(SIZE[at]).scaleY(SIZE[at]).alpha(1f)
                    .setStartDelay(0).setDuration(460).setInterpolator(Motion.ARRIVE).start();
            v.inside.animate().alpha(top ? 1f : 0f).setDuration(200).start();
            android.animation.ValueAnimator tone = android.animation.ValueAnimator.ofArgb(PAPER[was], PAPER[at]);
            tone.setDuration(300);
            tone.addUpdateListener(x -> paper.setColor((int) x.getAnimatedValue()));
            tone.start();
        }
    }

    /** Lay out the first three; the ones that are there already keep their view. */
    private void deal() {
        if (b == null) return;
        b.loading.setVisibility(View.GONE);
        boolean first = deck.isEmpty();
        List<Letter> now = new ArrayList<>();
        for (int i = 0; i < Math.min(3, asking.size()); i++) {
            DmModels.Conv c = asking.get(i);
            Letter l = null;
            for (Letter have : deck) if (have.c.id.equals(c.id)) l = have;
            if (l == null) {
                l = new Letter(c);
                l.say(null);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height());
                b.deck.addView(l.v.getRoot(), 0, lp);
            }
            now.add(l);
        }
        for (Letter old : deck) if (!now.contains(old)) b.deck.removeView(old.v.getRoot());
        deck.clear();
        deck.addAll(now);
        for (int i = 0; i < deck.size(); i++) deck.get(i).lie(i, !first);
        if (first && !deck.isEmpty() && Motion.enabled()) {
            float up = 60 * getResources().getDisplayMetrics().density;
            for (int i = deck.size() - 1; i >= 0; i--) {
                View p = deck.get(i).v.getRoot();
                float rest = p.getTranslationY();
                p.setTranslationY(rest + up);
                p.setAlpha(0f);
                p.animate().alpha(1f).translationY(rest).setStartDelay(60L * (deck.size() - 1 - i)).setDuration(480)
                        .setInterpolator(Motion.ARRIVE).start();
            }
        }
        read();
        boolean nobody = asking.isEmpty();
        if (nobody && cursor != null) {
            load(false);
            b.loading.setVisibility(View.VISIBLE);
            return;
        }
        if (asking.size() <= 3) load(false);
        b.block.setVisibility(nobody ? View.INVISIBLE : View.VISIBLE);
        if (!nobody) {
            b.state.setVisibility(View.GONE);
        } else if (b.state.getVisibility() != View.VISIBLE || b.stateAction.getVisibility() == View.VISIBLE) {
            b.stateTitle.setText(R.string.dm_requests_empty_title);
            b.stateBody.setVisibility(View.VISIBLE);
            b.stateAction.setVisibility(View.GONE);
            b.state.setVisibility(View.VISIBLE);
            Motion.rise(b.state);
        }
    }

    /** As tall as there's room for, but a letter: not a wall. */
    private int height() {
        float dp = getResources().getDisplayMetrics().density;
        int room = b.deck.getHeight();
        return room <= 0 ? ViewGroup.LayoutParams.MATCH_PARENT : Math.min(room, Math.round(440 * dp));
    }

    /** Their words, once this phone has opened them. */
    private void read() {
        if (b == null || deck.isEmpty()) return;
        List<String> ids = new ArrayList<>();
        for (Letter l : deck) ids.add(l.c.id);
        engine.glances(ids, now -> {
            if (b == null || !isAdded()) return;
            for (Letter l : deck) {
                DmEngine.Glance g = now.get(l.c.id);
                if (g != null) l.say(g.last);
            }
        });
    }

    // ── Answering ─────────────────────────────────────────────────────────────

    private void answer(@NonNull Letter l, boolean in) {
        if (deck.isEmpty() || deck.get(0) != l) return;
        Haptics.click(requireContext());
        gone(l);
        leave(l, in);
        android.content.Context app = requireContext();
        if (in) {
            engine.accept(l.c, new DmEngine.Done<DmModels.Conv>() {
                @Override public void ok(DmModels.Conv c) {
                    Say.ok(app, app.getString(R.string.dm_request_in, l.alias()));
                }
                @Override public void fail(@NonNull ApiException e) {
                    back(l.c, e);
                }
            });
        } else {
            engine.decline(l.c, new DmEngine.Done<Boolean>() {
                @Override public void ok(Boolean done) { }
                @Override public void fail(@NonNull ApiException e) {
                    back(l.c, e);
                }
            });
        }
    }

    private void gone(@NonNull Letter l) {
        answered.add(l.c.id);
        asking.remove(l.c);
        left = Math.max(0, left - 1);
        engine.setRequestCount(left);
    }

    /** The top letter goes, and the ones under it move up. */
    private void leave(@NonNull Letter l, boolean in) {
        deck.remove(l);
        View p = l.v.getRoot();
        l.v.inside.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (!Motion.enabled()) {
            b.deck.removeView(p);
        } else {
            float dp = getResources().getDisplayMetrics().density;
            FrameLayout box = b.deck;
            p.animate().cancel();
            p.setElevation(16 * dp);
            if (in) p.animate().translationY(-560 * dp).rotation(5f).scaleX(.5f).scaleY(.5f).alpha(0f).setDuration(520).setInterpolator(UP);
            else p.animate().translationY(getResources().getDisplayMetrics().heightPixels * .9f).translationX(-60 * dp).rotation(-16f)
                    .setDuration(500).setInterpolator(FALL);
            p.animate().setListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(@NonNull Animator a) {
                    box.post(() -> box.removeView(p));
                }
            }).start();
        }
        deal();
    }

    /** It didn't go through: the letter comes back on top. */
    private void back(@NonNull DmModels.Conv c, @NonNull ApiException e) {
        answered.remove(c.id);
        if (b == null || !isAdded()) return;
        boolean there = false;
        for (DmModels.Conv x : asking) there |= x.id.equals(c.id);
        if (!there) {
            asking.add(0, c);
            left++;
            engine.setRequestCount(left);
        }
        Note.bad(b.root, e.userMessage(requireContext()), Snackbar.LENGTH_LONG).show();
        deal();
    }
}
