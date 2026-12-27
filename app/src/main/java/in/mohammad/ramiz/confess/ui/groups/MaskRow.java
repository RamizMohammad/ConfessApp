package in.mohammad.ramiz.confess.ui.groups;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ViewGroupMaskBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Who I am in a group: a face and a name the server makes up only for it. Another one comes with a small hop. With
 * {@link #own} it's me as I am everywhere on Confess.
 */
final class MaskRow {

    private final ViewGroupMaskBinding v;
    @Nullable private final String code;
    private final Runnable changed;
    private List<Groups.Name> names = new ArrayList<>();
    private int at;
    private boolean own, asking;

    /** @param code the link they came through: names somebody already has in there don't come */
    MaskRow(@NonNull ViewGroupMaskBinding v, @Nullable String code, @NonNull Runnable changed) {
        this.v = v;
        this.code = code;
        this.changed = changed;
        v.maskNext.setOnClickListener(x -> next());
        show(false);
        ask();
    }

    boolean ready() {
        return own || at < names.size();
    }

    boolean own() { return own; }

    void own(boolean on) {
        if (own == on) return;
        own = on;
        show(true);
        changed.run();
    }

    /** What the server is told. */
    void into(@NonNull Groups.AsWhom as) {
        as.own = own;
        as.code = code;
        if (own || at >= names.size()) return;
        as.maskName = names.get(at).name;
        as.face = names.get(at).face;
    }

    @NonNull
    static String alias() {
        Me me = SessionManager.get().cachedMe();
        return me == null || me.alias == null ? "" : me.alias;
    }

    private void ask() {
        if (asking) return;
        asking = true;
        new GroupsRepository().names(code, new ApiCallback<Groups.Names>() {
            @Override public void onSuccess(Groups.Names now) {
                asking = false;
                boolean first = at >= names.size();
                List<Groups.Name> all = new ArrayList<>();
                if (!first) all.add(names.get(at));
                all.addAll(now.names);
                names = all;
                at = 0;
                if (first) {
                    show(false);
                    changed.run();
                }
            }
            @Override public void onError(ApiException e) { asking = false; }
        });
    }

    private void next() {
        Haptics.tick(v.getRoot().getContext());
        if (at >= names.size()) {                     // none came yet: ask again
            ask();
            return;
        }
        if (at < names.size() - 1) at++;
        if (at >= names.size() - 2) ask();
        show(true);
        if (Motion.enabled()) v.maskNext.animate().rotationBy(180f).setDuration(320).setInterpolator(Motion.SPRING).start();
    }

    private void show(boolean hop) {
        Me me = SessionManager.get().cachedMe();
        Groups.Name n = at < names.size() ? names.get(at) : null;
        v.maskFace.setAvatar(own ? me == null ? null : me.avatar : n == null ? null : n.face);
        v.maskName.setText(own ? alias() : n == null ? "" : n.name);
        v.maskSub.setText(own ? R.string.group_everywhere : R.string.group_only_here);
        v.maskNext.setVisibility(own ? View.INVISIBLE : View.VISIBLE);
        if (!hop || !Motion.enabled()) return;
        float up = 12 * v.getRoot().getResources().getDisplayMetrics().density;
        v.maskFace.setScaleX(.6f);
        v.maskFace.setScaleY(.6f);
        v.maskFace.animate().scaleX(1f).scaleY(1f).setDuration(340).setInterpolator(Motion.SPRING).start();
        for (View t : new View[]{v.maskName, v.maskSub}) {
            t.setTranslationY(up);
            t.setAlpha(0f);
            t.animate().translationY(0f).alpha(1f).setDuration(300).setInterpolator(Motion.ARRIVE).start();
        }
    }
}
