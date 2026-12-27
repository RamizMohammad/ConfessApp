package in.mohammad.ramiz.confess.ui.letters;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import in.mohammad.ramiz.confess.core.Formats;

/** Days as they stand on a letter: "27 June 2027", in the reader's language. */
public final class LetterWords {

    private LetterWords() { }

    @NonNull
    public static String day(@Nullable String iso) {
        OffsetDateTime t = Formats.parse(iso);
        return t == null ? "" : day(t.toInstant().toEpochMilli());
    }

    @NonNull
    static String day(long at) {
        return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault()));
    }

    /** The first words, on one line. */
    @NonNull
    static String start(@Nullable String text) {
        String t = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        return t.length() > 160 ? t.substring(0, 160) : t;
    }
}
