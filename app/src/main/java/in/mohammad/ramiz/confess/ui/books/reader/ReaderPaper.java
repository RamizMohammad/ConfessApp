package in.mohammad.ramiz.confess.ui.books.reader;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

/** The colour of the reader's page right now (Paper, Sepia or Night, with the paper tone), for the way in. */
public final class ReaderPaper {

    private ReaderPaper() { }

    @ColorInt
    public static int color(@NonNull Context ctx) {
        return new ReaderStyle(ctx, ReaderPrefs.load(ctx), 0, 0).background;
    }
}
