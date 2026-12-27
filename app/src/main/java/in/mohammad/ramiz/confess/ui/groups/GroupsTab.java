package in.mohammad.ramiz.confess.ui.groups;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityMessagesBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmHeaderBinding;
import in.mohammad.ramiz.confess.databinding.ItemGroupRowBinding;
import in.mohammad.ramiz.confess.ui.components.MiniCandle;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.dm.DmUi;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The other half of Whispers: "Two of you" and "Groups" under its title. With Groups the candle becomes a fire, and my
 * groups (at most ten) stand where the chats were. Only there when groups are switched on at the server.
 */
public final class GroupsTab {

    private static final long LOOK_MS = 20_000;
    /** What was chosen last, for as long as the app runs. */
    private static boolean groups;

    private final Fragment page;
    private final ActivityMessagesBinding b;
    private final ItemDmHeaderBinding h;
    private final Runnable changed;
    private final GroupsRepository repo = new GroupsRepository();
    private boolean asking;

    /** @param changed the page draws itself again */
    public GroupsTab(@NonNull Fragment page, @NonNull ActivityMessagesBinding b, @NonNull ItemDmHeaderBinding h, @NonNull Runnable changed) {
        this.page = page;
        this.b = b;
        this.h = h;
        this.changed = changed;
        h.tabTwo.setOnClickListener(v -> choose(false));
        h.tabGroups.setOnClickListener(v -> choose(true));
        b.groupStart.setOnClickListener(v -> Nav.groupStart(page.requireContext()));
        b.groupFind.setOnClickListener(v -> Nav.groupFind(page.requireContext()));
        h.noFire.setBurns(0f, false);
        if (!GroupsRepository.available()) groups = false;
        dress(false);
    }

    public boolean on() { return groups; }

    /** The words stand there, except while somebody is being looked for. */
    public void show(boolean looking) {
        h.tabs.setVisibility(GroupsRepository.available() && !looking ? View.VISIBLE : View.GONE);
    }

    public void resume() {
        if (!GroupsRepository.available()) {
            if (groups) choose(false);
            show(false);
            return;
        }
        look();
    }

    public void pause() {
        b.root.removeCallbacks(again);
    }

    private final Runnable again = this::look;

    private void look() {
        b.root.removeCallbacks(again);
        b.root.postDelayed(again, LOOK_MS);
        load();
    }

    private void choose(boolean many) {
        if (many == groups) return;
        groups = many;
        Haptics.tick(page.requireContext());
        dress(Motion.enabled());
        changed.run();
        b.list.scrollToPosition(0);
        if (many) load();
    }

    /** The candle for two, or the fire for many, and what belongs to each. */
    private void dress(boolean animate) {
        boolean many = groups;
        h.tabTwo.setSelected(!many);
        h.tabGroups.setSelected(many);
        b.search.setVisibility(many ? View.GONE : View.VISIBLE);
        b.groupBar.setVisibility(many ? View.VISIBLE : View.GONE);
        h.groups.setVisibility(many ? View.VISIBLE : View.GONE);
        if (many) {
            android.graphics.drawable.Drawable shield = ContextCompat.getDrawable(b.root.getContext(), R.drawable.ic_shield);
            int s = Math.round(16 * b.root.getResources().getDisplayMetrics().density);
            if (shield != null) shield.mutate().setBounds(0, 0, s, s);
            h.subtitle.setCompoundDrawablesRelative(shield, null, null, null);
            h.subtitle.setText(R.string.group_checked);
        } else {
            h.subtitle.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_lock_small, 0, 0, 0);
        }
        h.fire.setVisibility(View.VISIBLE);
        h.fire.setPivotX(h.fire.getLayoutParams().width / 2f);
        h.fire.setPivotY(h.fire.getLayoutParams().height * .9f);
        h.candle.setPivotX(h.candle.getLayoutParams().width / 2f);
        h.candle.setPivotY(h.candle.getLayoutParams().height);
        float fire = many ? 1f : .1f, wide = many ? .5f : 1f, tall = many ? .2f : 1f;
        if (many) b.glow.animate().alpha(1f).setDuration(animate ? 400 : 0).start();
        if (!animate) {
            h.fire.setVisibility(many ? View.VISIBLE : View.GONE);
            h.fire.setScaleX(fire);
            h.fire.setScaleY(fire);
            h.candle.setScaleX(wide);
            h.candle.setScaleY(tall);
            h.candle.setAlpha(many ? 0f : 1f);
            return;
        }
        h.fire.animate().scaleX(fire).scaleY(fire).alpha(many ? 1f : 0f).setStartDelay(many ? 120 : 0).setDuration(many ? 540 : 200)
                .setInterpolator(many ? Motion.SPRING : Motion.LEAVE).withEndAction(() -> {
                    if (!groups) h.fire.setVisibility(View.GONE);
                }).start();
        h.candle.animate().scaleX(wide).scaleY(tall).alpha(many ? 0f : 1f).setStartDelay(many ? 0 : 140).setDuration(many ? 240 : 420)
                .setInterpolator(many ? Motion.LEAVE : Motion.SPRING).start();
        if (many) {
            h.groups.setAlpha(0f);
            h.groups.setTranslationX(80 * b.root.getResources().getDisplayMetrics().density);
            h.groups.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(Motion.ARRIVE).start();
            b.groupBar.setAlpha(0f);
            b.groupBar.animate().alpha(1f).setDuration(300).start();
        }
    }

    // ── My groups ────────────────────────────────────────────────────────────

    /** Asked again when the page is pulled down. */
    public void load() {
        Groups.Cards saved = GroupsRepository.mineKnown();
        if (saved != null) draw(saved.groups);
        if (groups) skeleton(saved == null);
        if (asking) return;
        asking = true;
        repo.mine(new ApiCallback<Groups.Cards>() {
            @Override public void onSuccess(Groups.Cards now) {
                asking = false;
                if (page.getView() == null) return;
                stopped();
                draw(now.groups);
            }
            @Override public void onError(ApiException e) {
                asking = false;
                if (page.getView() == null) return;
                stopped();
                if (!groups || GroupsRepository.mineKnown() != null && !e.isOffline()) return;
                if (GroupsRepository.mineKnown() == null) draw(Collections.emptyList());
                Note.bad(b.root, GroupUi.wrong(b.root.getContext(), e), Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void stopped() {
        if (groups) b.refresh.setRefreshing(false);
        if (groups) skeleton(false);
    }

    private void skeleton(boolean on) {
        h.skeleton.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) h.skeleton.startShimmer(); else h.skeleton.stopShimmer();
        if (on) h.groupsNone.setVisibility(View.GONE);
    }

    private void draw(@NonNull List<Groups.Card> all) {
        int fresh = 0;
        for (Groups.Card c : all) fresh += c.fresh;
        h.tabNew.setVisibility(fresh > 0 && !groups ? View.VISIBLE : View.GONE);
        h.tabNew.setText(fresh > 99 ? "99+" : String.valueOf(fresh));
        h.groupsNone.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
        LayoutInflater inf = LayoutInflater.from(b.root.getContext());
        while (h.groupRows.getChildCount() > all.size()) h.groupRows.removeViewAt(h.groupRows.getChildCount() - 1);
        while (h.groupRows.getChildCount() < all.size()) h.groupRows.addView(ItemGroupRowBinding.inflate(inf, h.groupRows, false).getRoot());
        for (int i = 0; i < all.size(); i++) row(ItemGroupRowBinding.bind(h.groupRows.getChildAt(i)), all.get(i));
    }

    private void row(@NonNull ItemGroupRowBinding v, @NonNull Groups.Card g) {
        Context c = b.root.getContext();
        boolean fresh = g.fresh > 0;
        v.sign.setMood(g.mood, false);
        v.name.setText(g.name);
        v.preview.setText(fresh ? g.awake > 1 ? c.getString(R.string.group_new_awake, g.fresh, g.awake) : c.getString(R.string.group_new_words, g.fresh)
                : g.last == null ? c.getString(R.string.group_quiet)
                : c.getString(R.string.group_said, g.last.mine ? c.getString(R.string.group_you) : g.last.name,
                TextUtils.isEmpty(g.last.text) ? c.getString(R.string.group_gif) : g.last.text));
        v.preview.setTextColor(ContextCompat.getColor(c, fresh ? R.color.text_primary : R.color.text_secondary));
        v.preview.setTypeface(Typeface.create(v.name.getTypeface(), fresh ? 700 : 500, false));
        v.time.setText(DmUi.when(c, DmUi.ms(g.last == null ? g.lastAt : g.last.at)));
        long ends = g.last == null ? 0 : DmUi.ms(g.last.endsAt), now = System.currentTimeMillis();
        v.left.setVisibility(ends > now ? View.VISIBLE : View.GONE);
        if (ends > now) {
            String until = DmUi.until(c, ends);
            float whole = Math.max(1f, ends - DmUi.ms(g.last.at));
            v.left.setText(until);
            v.left.setContentDescription(c.getString(R.string.dm_gone_in, until));
            v.left.setCompoundDrawablesRelativeWithIntrinsicBounds(new MiniCandle(c, Math.min(1f, (ends - now) / whole), 17, 1f), null, null, null);
        }
        v.row.setOnClickListener(x -> Nav.groupChat(c, g.id, false));
    }
}
