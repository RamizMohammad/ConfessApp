package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** POST posts/{id}/comments: words, a GIF, or both (null fields are left out). */
public class CommentRequest {
    public final String text;
    @Nullable public final Gif.In gif;
    /** The response this one answers: its writer hears about it. */
    @Nullable public final String answerTo;

    public CommentRequest(@NonNull String text, @Nullable Gif gif) {
        this(text, gif, null);
    }

    public CommentRequest(@NonNull String text, @Nullable Gif gif, @Nullable String answerTo) {
        this.text = text;
        this.gif = gif == null ? null : new Gif.In(gif);
        this.answerTo = answerTo;
    }
}
