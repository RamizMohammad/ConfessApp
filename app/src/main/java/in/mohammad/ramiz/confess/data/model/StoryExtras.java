package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The smaller story payloads of server 4.12: sticker answers, Add yours chains, close friends, highlights. */
public final class StoryExtras {

    private StoryExtras() { }

    /** POST/DELETE stories/{id}/respond: the sticker that was answered, as it stands now. */
    public static class Answered {
        @Nullable public String kind;
        @Nullable public StorySticker sticker;
    }

    /** GET stories/{id}/responses?kind= (mine). */
    public static class Responses {
        @Nullable public String kind;
        @Nullable public StorySticker sticker;
        public List<Answer> answers = new ArrayList<>();
        @Nullable public String nextCursor;
    }

    /** One answer to my question sticker — never who sent it. */
    public static class Answer {
        public String id;
        public String text;
        public String createdAt;
    }

    /** GET stories/chains/{id}. */
    public static class Chain {
        public ChainInfo chain;
        public List<StoryGroup> people = new ArrayList<>();
    }

    public static class ChainInfo {
        public String id;
        public String prompt;
        public int entries;
        public boolean startedByMe;
    }

    /** GET stories/close-friends. */
    public static class CloseFriends {
        public List<Author> people = new ArrayList<>();
        public int max = 300;
    }

    /** A highlight on a profile. */
    public static class Highlight {
        public String id;
        public String title;
        public int count;
        @Nullable public HighlightItem cover;
        public String updatedAt;
    }

    /** A story kept in a highlight (a copy; its sticker's results frozen when it was added). */
    public static class HighlightItem {
        public String id;
        public String storyId;
        public String text;
        public int style;
        @Nullable public StoryCanvas canvas;
        /** Its stickers' results when it was added, by kind (frozen). */
        @Nullable public java.util.Map<String, StorySticker> results;
        @Nullable public String audience;
        public String createdAt;
        public String addedAt;

        /** As a Story the viewer can play (read-only). */
        public Story asStory() {
            Story s = new Story();
            s.id = storyId;
            s.highlightItem = id;
            s.text = text;
            s.style = style;
            s.canvas = canvas;
            s.stickers = results;
            s.audience = audience;
            s.createdAt = createdAt;
            s.expiresAt = null;
            s.seen = true;
            return s;
        }
    }

    /** GET highlights/of/{alias}. */
    public static class Highlights {
        public List<Highlight> highlights = new ArrayList<>();
        public boolean isMe;
    }

    /** GET highlights/{id}. */
    public static class HighlightDetail {
        public Highlight highlight;
        public Author author;
        public boolean isMe;
        public List<HighlightItem> items = new ArrayList<>();
    }

    /** POST highlights/{id}/items. */
    public static class HighlightAdded {
        public boolean added;
        public Highlight highlight;
    }

    /** DELETE highlights/{id}/items/{itemId}. */
    public static class HighlightRemoved {
        public boolean removed;
        public boolean highlightDeleted;
    }

    public static class HighlightCreate {
        public final String title;
        public final String storyId;

        public HighlightCreate(String title, String storyId) {
            this.title = title;
            this.storyId = storyId;
        }
    }

    public static class HighlightAdd {
        public final String storyId;

        public HighlightAdd(String storyId) {
            this.storyId = storyId;
        }
    }

    public static class HighlightRename {
        public final String title;

        public HighlightRename(String title) {
            this.title = title;
        }
    }
}
