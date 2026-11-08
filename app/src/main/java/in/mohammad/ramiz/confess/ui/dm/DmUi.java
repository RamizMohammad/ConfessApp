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
final class DmUi {

    private DmUi() { }

    static final int[] TIMERS = {21600, 43200, 86400, 259200, 604800, 2592000, 0};
    @StringRes private static final int[] TIMER_LABELS = {R.string.dm_timer_6h, R.string.dm_timer_12h,
            R.string.dm_timer_24h, R.string.dm_timer_3d, R.string.dm_timer_7d, R.string.dm_timer_30d, R.string.dm_timer_off};

    @NonNull
    static String timer(@NonNull Context c, int seconds) {
        for (int i = 0; i < TIMERS.length; i++) if (TIMERS[i] == seconds) return c.getString(TIMER_LABELS[i]);
        if (seconds <= 0) return c.getString(R.string.dm_timer_off);
        long h = Math.max(1, seconds / 3600);
        return h < 48 ? h + " h" : (h / 24) + " d";
    }

    /** The disappearing-timer sheet. */
    static void timerSheet(@NonNull Context c, int current, @NonNull java.util.function.IntConsumer picked) {
        in.mohammad.ramiz.confess.ui.components.ChoiceSheet sheet = in.mohammad.ramiz.confess.ui.components.ChoiceSheet.with(c)
                .title(R.string.dm_timer_title)
                .subtitle(R.string.dm_timer_sheet_sub);
        for (int i = 0; i < TIMERS.length; i++) {
            int secs = TIMERS[i];
            sheet.option(secs == 0 ? R.drawable.ic_eye : R.drawable.ic_clock, c.getString(TIMER_LABELS[i]), null,
                    secs == current, () -> picked.accept(secs));
        }
        sheet.show();
    }

    /** "9:41 PM" today, "Mon 9:41 PM" this week, "Oct 3, 9:41 PM" before. */
    @NonNull
    static String clock(long ms) {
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
