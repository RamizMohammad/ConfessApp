package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.PopGroupPersonBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Pop;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/** Somebody in the group: since when, and what I can do. The one who looks after it can take them out. */
final class PersonSheet {

    interface Changed {
        void changed();
    }

    private PersonSheet() { }

    static void show(@NonNull Activity a, @NonNull Groups.Whole g, @NonNull Groups.Person p, @NonNull Changed done) {
        PopGroupPersonBinding v = PopGroupPersonBinding.inflate(LayoutInflater.from(a));
        Pop pop = new Pop(a, v.getRoot());
        boolean me = p.id.equals(g.me);
        v.face.setAvatar(p.face);
        v.name.setText(p.name);
        String since = GroupUi.since(a, p.since);
        v.since.setText(p.since == null ? "" : a.getString(me ? R.string.group_since_me : p.alias != null ? R.string.group_since_own : R.string.group_since, since));
        v.close.setOnClickListener(x -> pop.dismiss());
        LayoutInflater inf = LayoutInflater.from(a);
        if (!me) {
            if (p.alias != null) row(inf, v.rows, R.drawable.ic_user, R.string.group_person_page, 0, false, () -> {
                pop.dismiss();
                Nav.profile(a, p.alias);
            });
            if (p.here || p.hidden) row(inf, v.rows, p.hidden ? R.drawable.ic_eye : R.drawable.ic_eye_off, p.hidden ? R.string.group_person_show : R.string.group_person_hide,
                    p.hidden ? 0 : R.string.group_person_hide_sub, false, () -> {
                        pop.dismiss();
                        new GroupsRepository().hide(g.id, p.id, !p.hidden, after(a, done));
                    });
            if (g.keeper && p.here) row(inf, v.rows, R.drawable.ic_log_out, R.string.group_person_out, R.string.group_person_out_sub, false, () -> {
                pop.dismiss();
                ConfessDialog.with(a).avatar(p.face).title(a.getString(R.string.group_person_out_title, p.name)).body(R.string.group_person_out_body)
                        .danger().primary(R.string.group_person_out, d -> {
                            d.dismiss();
                            new GroupsRepository().takeOut(g.id, p.id, after(a, done));
                        }).secondary(R.string.action_cancel, null).show();
            });
            row(inf, v.rows, R.drawable.ic_flag, R.string.dm_menu_report, R.string.group_person_report_sub, true, () -> {
                pop.dismiss();
                GroupUi.report(a, g.id, null, p.id, null);
            });
        } else {
            v.rows.setVisibility(View.GONE);
        }
        pop.show(null, false);
    }

    private static ApiCallback<JsonObject> after(@NonNull Activity a, @NonNull Changed done) {
        return new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject ok) {
                if (GroupUi.alive(a)) done.changed();
            }
            @Override public void onError(ApiException e) {
                if (GroupUi.alive(a)) Say.bad(a, GroupUi.wrong(a, e));
            }
        };
    }

    static void row(@NonNull LayoutInflater inf, @NonNull ViewGroup into, @DrawableRes int icon, @StringRes int title, @StringRes int sub, boolean danger,
                    @NonNull Runnable run) {
        ViewRoomRowBinding r = ViewRoomRowBinding.inflate(inf, into, false);
        Context c = into.getContext();
        r.icon.setImageResource(icon);
        r.title.setText(title);
        if (sub != 0) {
            r.subtitle.setText(sub);
            r.subtitle.setVisibility(View.VISIBLE);
        }
        if (danger) {
            int red = ContextCompat.getColor(c, R.color.brick_text);
            r.title.setTextColor(red);
            r.icon.setImageTintList(ColorStateList.valueOf(red));
        }
        r.getRoot().setOnClickListener(x -> run.run());
        into.addView(r.getRoot());
    }
}
