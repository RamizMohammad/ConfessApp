package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/** POST stories — the editor sends canvas + audience (text + style is the old card). */
public class CreateStoryRequest {
    @Nullable public final String text;
    public final int style;
    @Nullable public final StoryCanvas canvas;
    @NonNull public final String audience;

    public CreateStoryRequest(@NonNull String text, int style) {
        this.text = text;
        this.style = style;
        this.canvas = null;
        this.audience = "everyone";
    }

    public CreateStoryRequest(@NonNull StoryCanvas canvas, @NonNull String audience) {
        this.text = null;
        this.style = canvas.bg.style != null ? canvas.bg.style : 0;
        this.canvas = canvas;
        this.audience = audience;
    }

    /** PATCH stories/{id}: only what's set changes. */
    public static class Edit {
        @Nullable public final StoryCanvas canvas;
        @Nullable public final String audience;

        public Edit(@Nullable StoryCanvas canvas, @Nullable String audience) {
            this.canvas = canvas;
            this.audience = audience;
        }
    }

    /** POST stories/{id}/respond: poll → option · slider → value · question → text · countdown / react → nothing. */
    public static class Respond {
        /** Which sticker (a story can have up to five, one of each kind). */
        @Nullable public String kind;
        @Nullable public Integer option;
        @Nullable public Float value;
        @Nullable public String text;
    }
}
