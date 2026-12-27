package in.mohammad.ramiz.confess.ui.books;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.ChapterEntry;
import in.mohammad.ramiz.confess.databinding.ItemContentsRowBinding;
import in.mohammad.ramiz.confess.ui.compose.Moderation;

/** Small shared bits for the Books screens. */
public final class BookUi {

    private BookUi() { }

    /** "The first night", or "Chapter 3" when the writer gave it no title. */
    @NonNull
    public static String chapterTitle(@NonNull Context ctx, int no, @Nullable String title) {
        return title != null && !title.trim().isEmpty() ? title : ctx.getString(R.string.chapter_default, no);
    }

    /**
     * Error text for Books calls: the specific moderation reason for 451, and the server's own
     * sentence for rule errors (e.g. "Chapter 3 has to come out before chapter 4 …").
     */
    @NonNull
    public static String error(@NonNull Context ctx, @NonNull ApiException e) {
        if (e.is(ErrorCode.CONTENT_FLAGGED)) return ctx.getString(Moderation.reason(e));
        if (e.is(ErrorCode.VALIDATION_ERROR) && e.fieldMessage == null && !e.serverMessage.isEmpty()
                && !"Invalid request body".equals(e.serverMessage)) {
            return e.serverMessage;
        }
        return e.userMessage(ctx);
    }

    /** "Sat 18 Oct · 9:00 pm" in the phone's time zone and locale. */
    @NonNull
    public static String when(@Nullable String iso) {
        OffsetDateTime t = Formats.parse(iso);
        if (t == null) return "";
        ZonedDateTime z = t.atZoneSameInstant(ZoneId.systemDefault());
        String day = z.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()));
        String time = z.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()));
        return day + " · " + time;
    }

    /**
     * One chapter row (book page, reader's contents sheet).
     *
     * @param read I've opened it
     * @param here 0–1 through it when it's the one I'm in, else -1
     */
    @NonNull
    public static View contentsRow(@NonNull LayoutInflater inf, @NonNull ViewGroup parent, @NonNull ChapterEntry c,
                                   boolean read, boolean current, float here, @NonNull View.OnClickListener onClick) {
        Context ctx = parent.getContext();
        ItemContentsRowBinding r = ItemContentsRowBinding.inflate(inf, parent, false);
        boolean fresh = !read && !current && isNew(c);
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        r.number.setText(ctx.getString(R.string.chapter_number, c.chapterNo));
        r.number.setTextColor(current || fresh ? amber : ContextCompat.getColor(ctx, R.color.text_secondary));
        r.title.setText(chapterTitle(ctx, c.chapterNo, c.title));
        r.title.setTextColor(ContextCompat.getColor(ctx, read && !current ? R.color.text_secondary : R.color.text_primary));

        String meta;
        if (current) {
            meta = ctx.getString(R.string.book_here);
        } else {
            meta = c.releasedAt == null ? "" : Formats.dayTime(c.releasedAt).split(" · ")[0];
            if (c.likeCount > 0) {
                meta += (meta.isEmpty() ? "" : ", ") + ctx.getString(R.string.book_chapter_felt, Formats.count(c.likeCount));
            }
        }
        r.meta.setText(meta);
        r.meta.setTextColor(current ? amber : ContextCompat.getColor(ctx, R.color.text_secondary));
        r.meta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);
        r.mark.setVisibility(read && !current ? View.VISIBLE : View.GONE);
        r.here.setVisibility(current && here >= 0 ? View.VISIBLE : View.GONE);
        r.here.setProgressCompat(Math.round(Math.max(0f, here) * 100), false);
        r.fresh.setVisibility(fresh ? View.VISIBLE : View.GONE);
        if (current) r.row.setBackgroundColor(ColorUtils.setAlphaComponent(amber, 26));
        r.row.setOnClickListener(onClick);
        return r.getRoot();
    }

    /** Came out in the last three days. */
    private static boolean isNew(@NonNull ChapterEntry c) {
        OffsetDateTime t = Formats.parse(c.releasedAt);
        return t != null && t.isAfter(OffsetDateTime.now().minusDays(3));
    }
}
