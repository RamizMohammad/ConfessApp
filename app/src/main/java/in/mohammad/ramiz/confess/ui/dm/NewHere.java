package in.mohammad.ramiz.confess.ui.dm;

import android.content.Context;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;

/**
 * An account's first day: it can answer, and whisper to its followers, but not start a chat with anyone
 * else yet (the server's DM_MIN_ACCOUNT_HOURS). This says so, and from when it can: in a note here, as a page in {@link FirstDay}.
 */
public final class NewHere {

    /** The server uses DM_NOT_ALLOWED for every "no"; only its sentence tells this one apart (dm_service.start). */
    private static final Pattern SAYS = Pattern.compile("New accounts .*?(\\d+) hour");

    private NewHere() { }

    /** How many hours a new account waits; 0 when the chat was refused for another reason. */
    static int hours(@NonNull ApiException e) {
        Matcher m = e.is("DM_NOT_ALLOWED") ? SAYS.matcher(e.serverMessage) : null;
        return m != null && m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** The minute my wait of so many hours ends; 0 when this phone can't tell (or its clock is wrong). */
    static long ends(int hours) {
        Me me = SessionManager.get().cachedMe();
        long since = me == null ? 0 : DmUi.ms(me.createdAt), at = since + hours * 3_600_000L;
        return since > 0 && at > System.currentTimeMillis() ? (at + 59_999) / 60_000 * 60_000 : 0;     // never too early
    }

    /** 0: that moment is today, 1: tomorrow, -1: later, or not known. */
    static int day(long ends) {
        if (ends <= 0) return -1;
        LocalDate on = Instant.ofEpochMilli(ends).atZone(ZoneId.systemDefault()).toLocalDate(), today = LocalDate.now();
        return on.equals(today) ? 0 : on.equals(today.plusDays(1)) ? 1 : -1;
    }

    @NonNull
    static String clock(@NonNull Context c, long ends) {
        return DateFormat.getTimeFormat(c).format(new Date(ends));
    }

    /** All of it in a line or two, for a note; null when the chat was refused for another reason. */
    @Nullable
    public static String why(@NonNull Context c, @NonNull ApiException e) {
        int hours = hours(e);
        if (hours == 0) return null;
        long ends = ends(hours);
        int day = day(ends);
        return day < 0 ? c.getResources().getQuantityString(R.plurals.dm_new_hours, hours, hours)
                : c.getString(day == 0 ? R.string.dm_new_today : R.string.dm_new_tomorrow, clock(c, ends));
    }
}
