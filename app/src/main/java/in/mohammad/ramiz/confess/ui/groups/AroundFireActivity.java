package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityGroupAroundBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Around the fire: everybody in the group (a face says who it is), and what can be set. The one who looks after it
 * tells the feed, says who can come in and how long words last, and can put the fire out.
 */
public class AroundFireActivity extends BaseActivity {

    static final String EXTRA_GROUP = "group";
    private static final int[] HOURS = {6, 24, 72, 168};

    private ActivityGroupAroundBinding b;
    private final GroupsRepository repo = new GroupsRepository();
    @Nullable private Groups.Whole g;
    private String id;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityGroupAroundBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padSystemBars(b.page, false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        id = getIntent().getStringExtra(EXTRA_GROUP);
        if (id == null) {
            finish();
            return;
        }
        b.ring.onTapped(this::person);
        b.everybody.setOnClickListener(v -> everybody());
        b.leave.setOnClickListener(v -> leave());
        b.end.setOnClickListener(v -> end());
        Groups.Whole known = GroupsRepository.known(id);
        b.page.setVisibility(known == null ? View.INVISIBLE : View.VISIBLE);
        if (known != null) show(known);
    }

    /** Screenshots stay blank here like in the chat: who sits around it is nobody else's business. */
    @Override
    protected void applySecureFlag() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        repo.one(id, whole);
    }

    private final ApiCallback<Groups.Whole> whole = new ApiCallback<Groups.Whole>() {
        @Override public void onSuccess(Groups.Whole now) {
            if (isDestroyed()) return;
            b.page.setVisibility(View.VISIBLE);
            show(now);
        }
        @Override public void onError(ApiException e) {
            if (isDestroyed()) return;
            if (GroupUi.out(e)) {
                Nav.groupOut(AroundFireActivity.this);
                finish();
                return;
            }
            Say.bad(AroundFireActivity.this, GroupUi.wrong(AroundFireActivity.this, e));
            if (g == null || e.is("GROUP_NOT_IN")) finish();
            else show(g);                             // a switch goes back to how it is
        }
    };

    private void show(@NonNull Groups.Whole now) {
        Groups.Whole was = g;
        g = now;
        b.ring.setMood(now.mood);
        if (was == null || !who(was).equals(who(now))) b.ring.show(now.members, now.me);
        b.name.setText(now.name);
        b.line.setText(now.line);
        b.line.setVisibility(TextUtils.isEmpty(now.line) ? View.GONE : View.VISIBLE);
        b.people.setText(getString(R.string.group_tap_face, GroupUi.people(this, now.people, now.awake, false)));
        b.looking.setVisibility(now.hidden && now.keeper ? View.VISIBLE : View.GONE);
        b.everybody.setVisibility(now.members.size() > 12 ? View.VISIBLE : View.GONE);
        row(b.bring, R.drawable.ic_send, R.string.group_bring, now.keeper ? R.string.group_bring_sub : R.string.group_bring_sub_in, null, true,
                () -> Nav.groupBring(this, id, false));
        row(b.tell, R.drawable.ic_letters, R.string.group_tell, !now.canTell ? R.string.group_tell_row_done : now.open ? R.string.group_tell_row
                : R.string.group_tell_row_opens, null, now.canTell, now.canTell ? () -> TellFeed.ask(this, now, this::show) : null);
        row(b.whoIn, R.drawable.ic_globe, R.string.group_who_in, 0, getString(now.open ? R.string.group_anyone_short : R.string.group_link_only), now.keeper, this::whoIn);
        row(b.lasts, R.drawable.ic_clock, R.string.group_lasts, now.keeper ? R.string.group_lasts_sub : 0, GroupUi.lasts(this, now.hours), now.keeper,
                now.keeper ? this::hours : null);
        row(b.notify, R.drawable.ic_bell, R.string.group_notify, 0, null, false, this::notifyMe);
        b.notify.toggle.setVisibility(View.VISIBLE);
        b.notify.toggle.setChecked(now.notify);
        row(b.report, R.drawable.ic_flag, R.string.group_card_report, 0, null, true, () -> GroupUi.report(this, id, null, null, null));
        b.tell.getRoot().setVisibility(now.keeper ? View.VISIBLE : View.GONE);
        b.whoIn.getRoot().setVisibility(now.keeper ? View.VISIBLE : View.GONE);
        b.report.getRoot().setVisibility(now.keeper ? View.GONE : View.VISIBLE);
        b.end.setVisibility(now.keeper ? View.VISIBLE : View.GONE);
    }

    /** Who sits there and who is awake: only then the ring is drawn again. */
    @NonNull
    private static String who(@NonNull Groups.Whole g) {
        StringBuilder s = new StringBuilder();
        for (Groups.Person p : g.members) s.append(p.id).append(p.awake).append(p.face);
        return s.toString();
    }

    private void row(@NonNull ViewRoomRowBinding r, int icon, int title, int sub, @Nullable String value, boolean arrow, @Nullable Runnable run) {
        r.icon.setImageResource(icon);
        r.icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.text_secondary)));
        r.title.setText(title);
        r.subtitle.setVisibility(sub == 0 ? View.GONE : View.VISIBLE);
        if (sub != 0) r.subtitle.setText(sub);
        r.value.setVisibility(value == null ? View.GONE : View.VISIBLE);
        r.value.setText(value);
        r.chevron.setVisibility(arrow ? View.VISIBLE : View.GONE);
        r.getRoot().setOnClickListener(run == null ? null : v -> run.run());
        r.getRoot().setClickable(run != null);
    }

    private void person(@NonNull Groups.Person p) {
        if (g != null) PersonSheet.show(this, g, p, this::load);
    }

    /** More people than there are places by the fire: all their names. */
    private void everybody() {
        if (g == null) return;
        ChoiceSheet s = ChoiceSheet.with(this).title(R.string.group_everybody).subtitle(GroupUi.people(this, g.people, g.awake, false));
        for (Groups.Person p : g.members) {
            s.option(p.awake ? R.drawable.ic_flame : R.drawable.ic_user, p.name, p.keeper ? getString(R.string.group_keeps) : null, false, () -> person(p));
        }
        s.show();
    }

    private void whoIn() {
        if (g == null) return;
        ChoiceSheet.with(this).title(R.string.group_who_in)
                .option(R.drawable.ic_lock, R.string.group_by_link, R.string.group_by_link_sub, !g.open, () -> repo.open(id, false, whole))
                .option(R.drawable.ic_globe, R.string.group_anyone, R.string.group_anyone_sub, g.open, () -> repo.open(id, true, whole)).show();
    }

    private void hours() {
        if (g != null) hours(this, g, whole);
    }

    static void hours(@NonNull Activity a, @NonNull Groups.Whole g, @NonNull ApiCallback<Groups.Whole> cb) {
        ChoiceSheet s = ChoiceSheet.with(a).title(R.string.dm_timer_title).subtitle(R.string.group_lasts_sub);
        for (int h : HOURS) s.option(0, GroupUi.lasts(a, h), null, g.hours == h, () -> new GroupsRepository().hours(g.id, h, cb));
        s.show();
    }

    private void notifyMe() {
        if (g == null) return;
        boolean on = !g.notify;
        g.notify = on;
        b.notify.toggle.setChecked(on);
        Haptics.tick(this);
        repo.notify(id, on, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject ok) { }
            @Override public void onError(ApiException e) {
                if (isDestroyed() || g == null) return;
                g.notify = !on;
                b.notify.toggle.setChecked(!on);
                Say.bad(AroundFireActivity.this, GroupUi.wrong(AroundFireActivity.this, e));
            }
        });
    }

    private void leave() {
        if (g == null) return;
        ConfessDialog.with(this).icon(R.drawable.ic_log_out).title(R.string.group_leave_title)
                .body(g.keeper && g.people > 1 ? R.string.group_leave_body_keeper : R.string.group_leave_body).danger()
                .primary(R.string.group_leave, d -> {
                    d.busy(true);
                    repo.leave(id, gone(d));
                }).secondary(R.string.action_cancel, null).show();
    }

    private void end() {
        ConfessDialog.with(this).icon(R.drawable.ic_flame).title(R.string.group_end_title).body(R.string.group_end_body).danger()
                .primary(R.string.group_end, d -> {
                    d.busy(true);
                    repo.end(id, gone(d));
                }).secondary(R.string.action_cancel, null).show();
    }

    @NonNull
    private ApiCallback<JsonObject> gone(@NonNull ConfessDialog d) {
        return new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject ok) {
                d.done(() -> {
                    GroupChatActivity.close(id);
                    finish();
                });
            }
            @Override public void onError(ApiException e) { d.error(GroupUi.wrong(AroundFireActivity.this, e)); }
        };
    }
}
