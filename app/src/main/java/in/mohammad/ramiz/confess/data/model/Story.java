package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One story (24 h): the old text card (text + style) or, from the editor, a {@link #canvas}.
 * viewCount only on my own. Stories opened from a highlight are copies: {@link #highlightItem}.
 */
public class Story {
    public String id;
    /** The words (a canvas story's words, or the text card). */
    public String text;
    public int style;
    /** Null for a text card. */
    @Nullable public StoryCanvas canvas;
    /** everyone · followers · close */
    @Nullable public String audience;
    /** Its interactive stickers, by kind (poll · slider · question · countdown · addyours · react). */
    @Nullable public Map<String, StorySticker> stickers;
    @Nullable public String editedAt;
    public boolean seen;
    public String createdAt;
    public String expiresAt;
    @Nullable public Integer viewCount;
    /** Mine only: how many viewers reacted. */
    @Nullable public Integer reactionCount;
    /** Others' only: my reaction (felt · hug · same · strength · tears) or null. */
    @Nullable public String myReaction;

    /** Set on the app side for a story kept in a highlight (its item id) — read-only, nothing is sent. */
    @Nullable public transient String highlightItem;

    /** The stickers map, never null (made on first use). */
    @NonNull
    public Map<String, StorySticker> stickerMap() {
        if (stickers == null) stickers = new LinkedHashMap<>();
        return stickers;
    }

    @Nullable
    public StorySticker sticker(@NonNull String kind) {
        return stickers == null ? null : stickers.get(kind);
    }

    public boolean isCanvas() {
        return canvas != null && !canvas.isEmpty();
    }
}
