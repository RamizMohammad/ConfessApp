package in.mohammad.ramiz.confess.ui.dm;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.model.Gif;

/** Small shared bits for the message screens. */
public final class DmUi {

    private DmUi() { }

    static final int[] TIMERS = {21600, 43200, 86400, 259200, 604800, 2592000, 0};
    @StringRes private static final int[] TIMER_LABELS = {R.string.dm_timer_6h, R.string.dm_timer_12h,
            R.string.dm_timer_24h, R.string.dm_timer_3d, R.string.dm_timer_7d, R.string.dm_timer_30d, R.string.dm_timer_off};

    @NonNull
    public static String timer(@NonNull Context c, int seconds) {
        for (int i = 0; i < TIMERS.length; i++) if (TIMERS[i] == seconds) return c.getString(TIMER_LABELS[i]);
        if (seconds <= 0) return c.getString(R.string.dm_timer_off);
        long h = Math.max(1, seconds / 3600);
        return h < 48 ? h + " h" : (h / 24) + " d";
    }

    /** How long words last: the candle and its choices. */
    static void timerSheet(@NonNull Context c, int current, @NonNull java.util.function.IntConsumer picked) {
        WordsLast.ask(c, current, picked);
    }

    /** How tall a small candle stands for a chat's timer (below 0: words stay, it isn't lit). */
    public static float candle(int timerSeconds) {
        if (timerSeconds <= 0) return -.35f;
        int i = 0;
        while (i < TIMERS.length - 2 && TIMERS[i] < timerSeconds) i++;
        return .3f + .14f * i;
    }

    /** What's left of a message's candle, 0 to 1; below 0 when it doesn't burn. */
    static float left(@NonNull DmMessage m) {
        if (m.expiresAt <= 0) return -1f;
        long whole = m.data.ttl > 0 ? m.data.ttl * 1000L : Math.max(1L, m.expiresAt - m.sentAt);
        return Math.max(0f, Math.min(1f, (m.expiresAt - System.currentTimeMillis()) / (float) whole));
    }

    /** "40 min", "8 h", "6 days": the time until {@code ms}. */
    @NonNull
    public static String until(@NonNull Context c, long ms) {
        long min = Math.max(1, (ms - System.currentTimeMillis() + 59_000) / 60_000), h = Math.round(min / 60d);
        if (min < 60) return c.getString(R.string.dm_min, min);
        if (h < 48) return c.getString(R.string.dm_hours, h);
        int d = (int) Math.round(h / 24d);
        return c.getResources().getQuantityString(R.plurals.dm_days, d, d);
    }

    /** The server's time as milliseconds; 0 when there is none. */
    public static long ms(@Nullable String iso) {
        java.time.OffsetDateTime at = in.mohammad.ramiz.confess.core.Formats.parse(iso);
        return at == null ? 0 : at.toInstant().toEpochMilli();
    }

    /** "Now", "12 min", "2 h", "Yesterday", "Sunday", "3 Oct": when a chat last had words in it. */
    @NonNull
    public static String when(@NonNull Context c, long ms) {
        if (ms <= 0) return "";
        ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        long min = Math.max(0, (System.currentTimeMillis() - ms) / 60_000);
        LocalDate today = LocalDate.now(), day = t.toLocalDate();
        if (min < 1) return c.getString(R.string.dm_now);
        if (min < 60) return c.getString(R.string.dm_min, min);
        if (min < 60 * 12 || day.equals(today)) return c.getString(R.string.dm_hours, min / 60);
        if (day.equals(today.minusDays(1))) return c.getString(R.string.dm_yesterday);
        String pattern = day.isAfter(today.minusDays(7)) ? "EEEE" : day.getYear() == today.getYear() ? "d MMM" : "d MMM yyyy";
        return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
    }

    /** "12 minutes ago" in the phone's language. */
    @NonNull
    static CharSequence ago(@NonNull Context c, long ms) {
        long now = System.currentTimeMillis();
        if (ms <= 0) return "";
        return now - ms < 60_000 ? c.getString(R.string.dm_now)
                : android.text.format.DateUtils.getRelativeTimeSpanString(ms, now, android.text.format.DateUtils.MINUTE_IN_MILLIS);
    }

    // ── Bubbles ──────────────────────────────────────────────────────────────

    /**
     * A bubble: mine on plain paper, theirs on a dark plate. Where words by the same person come right
     * before ({@code up}) or after ({@code down}), the corner on their side is tucked in.
     */
    @NonNull
    public static android.graphics.drawable.GradientDrawable bubble(@NonNull Context c, boolean mine, boolean up, boolean down) {
        float dp = c.getResources().getDisplayMetrics().density, r = 22 * dp, small = 8 * dp, t = up ? small : r, b = down ? small : r;
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(androidx.core.content.ContextCompat.getColor(c, mine ? R.color.paper : R.color.whisper_theirs));
        g.setCornerRadii(mine ? new float[]{r, r, t, t, b, b, r, r} : new float[]{t, t, r, r, r, r, b, b});
        return g;
    }

    // ── Reporting ────────────────────────────────────────────────────────────

    private static final String[] REASONS = {"harassment", "sexual", "minor", "threat", "self_harm", "spam", "hate", "other"};
    private static final int[] REASON_LABELS = {R.string.dm_reason_harassment, R.string.dm_reason_sexual,
            R.string.dm_reason_minor, R.string.dm_reason_threat, R.string.dm_reason_self_harm, R.string.dm_reason_spam,
            R.string.dm_reason_hate, R.string.dm_reason_other};

    static void report(@NonNull Context c, @NonNull in.mohammad.ramiz.confess.data.dm.DmModels.Conv conv, @NonNull DmMessage m) {
        in.mohammad.ramiz.confess.ui.components.ChoiceSheet sheet = in.mohammad.ramiz.confess.ui.components.ChoiceSheet.with(c)
                .title(R.string.dm_report_title).subtitle(R.string.dm_report_sub);
        for (int i = 0; i < REASONS.length; i++) sheet.option(0, c.getString(REASON_LABELS[i]), null, false, null);
        sheet.confirm(R.string.dm_report_send, true, index -> in.mohammad.ramiz.confess.data.dm.DmEngine.get(c).report(conv, m, REASONS[index],
                new in.mohammad.ramiz.confess.data.dm.DmEngine.Done<Integer>() {
                    @Override public void ok(Integer n) {
                        in.mohammad.ramiz.confess.ui.components.Say.ok(c, R.string.dm_reported);
                    }
                    @Override public void fail(@NonNull in.mohammad.ramiz.confess.data.api.ApiException e) {
                        in.mohammad.ramiz.confess.ui.components.Say.bad(c, e.userMessage(c));
                    }
                })).show();
    }

    /** Someone new I don't want: block them, or show what they wrote to the moderators. */
    static void blockOrReport(@NonNull Context c, @NonNull in.mohammad.ramiz.confess.data.dm.DmModels.Conv conv,
                              @Nullable DmMessage theirs, @NonNull Runnable blocked) {
        String alias = conv.with != null ? conv.with.alias : "";
        in.mohammad.ramiz.confess.ui.components.ChoiceSheet s = in.mohammad.ramiz.confess.ui.components.ChoiceSheet.with(c)
                .title(alias);
        if (theirs != null) {
            s.option(R.drawable.ic_flag, c.getString(R.string.dm_menu_report), null, false, () -> report(c, conv, theirs));
        }
        s.danger(R.drawable.ic_ban, c.getString(R.string.dm_info_block, alias), null, () ->
                in.mohammad.ramiz.confess.ui.people.BlockFlow.confirm(c, alias, conv.with != null ? conv.with.avatar : null, blocked)).show();
    }

    /** "9:41 PM" today, "Mon 9:41 PM" this week, "Oct 3, 9:41 PM" before. */
    @NonNull
    public static String clock(long ms) {
        ZonedDateTime t = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        LocalDate today = LocalDate.now();
        String pattern = t.toLocalDate().equals(today) ? "h:mm a"
                : t.toLocalDate().isAfter(today.minusDays(6)) ? "EEE h:mm a" : "MMM d, h:mm a";
        return t.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()));
    }

    /** A GIPHY GIF from just its id (links built here — never taken from a message). */
    @Nullable
    static Gif gif(@NonNull DmMessage m) {
        if (!m.isGif()) return null;
        String base = "https://media.giphy.com/media/" + m.data.gifId + "/";
        return new Gif(m.data.gifId, Math.max(1, m.data.gifW), Math.max(1, m.data.gifH),
                base + "giphy.webp", base + "200w.webp", base + "200w_s.gif");
    }

    /** What a notice line says. */
    @NonNull
    static String notice(@NonNull Context c, @NonNull DmMessage m) {
        String n = m.data.notice == null ? "" : m.data.notice;
        String arg = m.data.noticeArg == null ? "" : m.data.noticeArg;
        switch (n) {
            case "timer_me": {
                int secs = parse(arg);
                return secs == 0 ? c.getString(R.string.dm_notice_timer_me_off)
                        : c.getString(R.string.dm_notice_timer_me, timer(c, secs));
            }
            case "timer_them": {
                String[] parts = arg.split("\\|", 2);
                String who = parts[0];
                int secs = parts.length > 1 ? parse(parts[1]) : 0;
                return secs == 0 ? c.getString(R.string.dm_notice_timer_them_off, who)
                        : c.getString(R.string.dm_notice_timer_them, who, timer(c, secs));
            }
            case "code_changed":
                return c.getString(R.string.dm_notice_code_changed, arg);
            case "undecryptable":
                return c.getString(R.string.dm_notice_undecryptable, arg);
            default:
                return "";
        }
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
