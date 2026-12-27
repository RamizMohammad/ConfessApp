package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.PopGroupInBinding;
import in.mohammad.ramiz.confess.ui.components.Pop;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * Coming in to a group: what it's about, that Confess can check what's said, and who they will see. Then I sit down
 * ({@link SitDownActivity}). Already in it: straight to its words.
 */
public final class ComeIn {

    private ComeIn() { }

    /** Through a link: find out which group it is first. */
    public static void byCode(@NonNull Activity a, @NonNull String code) {
        new GroupsRepository().byCode(code, new ApiCallback<Groups.Card>() {
            @Override public void onSuccess(Groups.Card g) {
                if (GroupUi.alive(a)) ask(a, g, code);
            }
            @Override public void onError(ApiException e) {
                if (!GroupUi.alive(a)) return;
                if (GroupUi.out(e)) Nav.groupOut(a);
                else Say.bad(a, GroupUi.wrong(a, e));
            }
        });
    }

    /** @param code the link they came through, or null when they found it on their own */
    public static void ask(@NonNull Activity a, @NonNull Groups.Card g, @Nullable String code) {
        if (g.inside) {
            Nav.groupChat(a, g.id, false);
            return;
        }
        PopGroupInBinding v = PopGroupInBinding.inflate(LayoutInflater.from(a));
        Pop pop = new Pop(a, v.getRoot());
        v.sign.setMood(g.mood, false);
        v.name.setText(g.name);
        v.people.setText(GroupUi.people(a, g.people, g.awake, false));
        v.line.setText(g.line);
        v.line.setVisibility(TextUtils.isEmpty(g.line) ? View.GONE : View.VISIBLE);
        v.lasts.setText(a.getString(R.string.group_fact_lasts, GroupUi.lasts(a, g.hours)));
        v.warnText.setText(a.getString(R.string.group_own_warn_in, MaskRow.alias()));
        if (g.full) v.in.setText(R.string.group_full);
        MaskRow[] mask = new MaskRow[1];
        v.in.setEnabled(false);
        mask[0] = new MaskRow(v.mask, code, () -> {
            v.in.setEnabled(mask[0].ready() && !g.full);
            v.warn.setVisibility(mask[0].own() ? View.VISIBLE : View.GONE);
            v.own.setText(mask[0].own() ? R.string.group_use_other : R.string.group_use_own);
        });
        v.own.setOnClickListener(x -> mask[0].own(!mask[0].own()));
        v.in.setOnClickListener(x -> {
            Groups.AsWhom as = new Groups.AsWhom();
            mask[0].into(as);
            v.in.setEnabled(false);
            Haptics.click(a);
            new GroupsRepository().join(g.id, as, new ApiCallback<Groups.Whole>() {
                @Override public void onSuccess(Groups.Whole in) {
                    g.inside = true;
                    pop.dismiss();
                    if (GroupUi.alive(a)) Nav.groupSit(a, in.id);
                }
                @Override public void onError(ApiException e) {
                    v.in.setEnabled(!g.full);
                    if (!GroupUi.alive(a)) return;
                    if (GroupUi.out(e)) {
                        pop.dismiss();
                        Nav.groupOut(a);
                    } else {
                        Say.bad(a, GroupUi.wrong(a, e));
                    }
                }
            });
        });
        pop.show(null, false);
    }
}
