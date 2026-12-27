package in.mohammad.ramiz.confess.ui.groups;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Html;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.gson.JsonObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.dm.DmUi;

/** What the group pages share: how many people, what a group is for, faces in a row, what went wrong. */
final class GroupUi {

    private GroupUi() { }

    /** "12 people, 5 awake now"; {@code brief}: "12 people, 5 awake". */
    @NonNull
    static String people(@NonNull Context c, int people, int awake, boolean brief) {
        String all = c.getResources().getQuantityString(R.plurals.group_people, people, people);
        return awake <= 0 ? all : c.getString(brief ? R.string.group_people_awake_short : R.string.group_people_awake, all, awake);
    }

    @StringRes
    static int mood(@Nullable String key) {
        switch (key == null ? "" : key) {
            case "advice": return R.string.group_mood_advice;
            case "listen": return R.string.group_mood_listen;
            case "happy": return R.string.group_mood_happy;
            case "heartbreak": return R.string.group_mood_heartbreak;
            default: return R.string.group_mood_vent;
        }
    }

    /** Small faces that lie over each other's edge. */
    static void faces(@NonNull LinearLayout box, @Nullable List<String> faces, int size, int edge) {
        box.removeAllViews();
        int n = faces == null ? 0 : Math.min(4, faces.size());
        box.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        float dp = box.getResources().getDisplayMetrics().density;
        int line = Math.round(2 * dp);
        for (int i = 0; i < n; i++) {
            AuraAvatarView v = new AuraAvatarView(box.getContext());
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(edge);
            v.setBackground(ring);
            v.setPadding(line, line, line, line);
            v.setAvatar(faces.get(i));
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(size * dp), Math.round(size * dp));
            if (i > 0) lp.setMarginStart(-Math.round(size * .3f * dp));
            box.addView(v, lp);
        }
    }

    /** How long words last here: "24 hours". */
    @NonNull
    static String lasts(@NonNull Context c, int hours) {
        return DmUi.timer(c, hours * 3600);
    }

    /** "today", "yesterday", "Tuesday", "3 Oct". */
    @NonNull
    static String since(@NonNull Context c, @Nullable String iso) {
        LocalDate day = Instant.ofEpochMilli(DmUi.ms(iso)).atZone(ZoneId.systemDefault()).toLocalDate(), today = LocalDate.now();
        if (!day.isBefore(today)) return c.getString(R.string.group_today);
        if (day.equals(today.minusDays(1))) return c.getString(R.string.group_yesterday);
        return day.format(DateTimeFormatter.ofPattern(day.isAfter(today.minusDays(7)) ? "EEEE" : "d MMM", Locale.getDefault()));
    }

    /** A line of ours with somebody's name in it (the name can't bring its own tags). */
    @NonNull
    static CharSequence named(@NonNull Context c, @StringRes int line, @NonNull String name) {
        return Html.fromHtml(c.getString(line, TextUtils.htmlEncode(name)), Html.FROM_HTML_MODE_COMPACT);
    }

    /** It ended, or it was never there. */
    static boolean out(@NonNull ApiException e) {
        return e.is("GROUP_ENDED") || e.httpStatus == 404;
    }

    @NonNull
    static String wrong(@NonNull Context c, @NonNull ApiException e) {
        switch (e.code) {
            case "GROUPS_OFF": return c.getString(R.string.group_err_off);
            case "GROUP_ENDED": return c.getString(R.string.group_out);
            case "GROUP_FULL": return c.getString(R.string.group_full);
            case "GROUP_NOT_IN": return c.getString(R.string.group_err_not_in);
            case "GROUP_TOO_MANY": return c.getString(R.string.group_err_many);
            case "GROUP_TOO_NEW": return c.getString(R.string.group_err_new);
            case "GROUP_CONTACT": return c.getString(R.string.group_err_contact);
            case "GROUP_STOPPED": return c.getString(R.string.group_err_stopped);
            case "FORBIDDEN": return c.getString(R.string.group_err_back);
            case "CONTENT_FLAGGED": return c.getString(R.string.group_err_flagged);
            default: return e.userMessage(c);
        }
    }

    static boolean alive(@Nullable Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    /** Asked first, like every report: why? */
    static void report(@NonNull Activity a, @NonNull String group, @Nullable String message, @Nullable String member, @Nullable Runnable done) {
        String[] keys = {"harassment", "sexual", "minor", "threat", "self_harm", "spam", "hate", "other"};
        int[] says = {R.string.dm_reason_harassment, R.string.dm_reason_sexual, R.string.dm_reason_minor, R.string.dm_reason_threat,
                R.string.dm_reason_self_harm, R.string.dm_reason_spam, R.string.dm_reason_hate, R.string.dm_reason_other};
        ChoiceSheet s = ChoiceSheet.with(a).title(R.string.dm_report_title).subtitle(R.string.group_report_sub);
        for (int say : says) s.option(0, a.getString(say), null, false, null);
        s.confirm(R.string.dm_report_send, true, i -> new GroupsRepository().report(group, keys[i], message, member, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject ok) {
                if (!alive(a)) return;
                Say.ok(a, R.string.dm_reported);
                if (done != null) done.run();
            }
            @Override public void onError(ApiException e) {
                if (alive(a)) Say.bad(a, wrong(a, e));
            }
        })).show();
    }
}
