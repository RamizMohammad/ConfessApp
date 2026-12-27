package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.Nullable;

/**
 * In-app activity: someone felt (like) or responded to (comment) your confession,
 * followed you (follow — no post), or someone you follow wrote a new letter (post).
 */
public class Notification {
    public static final String TYPE_LIKE = "like";
    public static final String TYPE_COMMENT = "comment";
    /** Someone answered my response on another person's confession. */
    public static final String TYPE_ANSWER = "answer";
    public static final String TYPE_FOLLOW = "follow";
    public static final String TYPE_POST = "post";
    /** Someone tagged you (@alias) in a confession. */
    public static final String TYPE_MENTION = "mention";
    /** Someone said "me too" under my confession, in their own words. */
    public static final String TYPE_ECHO = "echo";
    /** What happened next, on a confession I felt or answered. */
    public static final String TYPE_UPDATE = "update";
    /** The review of my own confession: it's behind a cover now, or it was taken down (no post any more). */
    public static final String TYPE_COVERED = "post_sensitive";
    public static final String TYPE_REMOVED = "post_removed";

    public String id;
    public String type;
    public Author actor;
    @Nullable public String postId;
    @Nullable public String postExcerpt;
    @Nullable public String commentExcerpt;
    /** The response it's about. Null from a server that doesn't say. */
    @Nullable public String commentId;
    /** Taken down: the rule it broke (a label from the server). */
    @Nullable public String reason;
    /** Do I follow the person already? Null from a server that doesn't say. */
    @Nullable public Boolean followedByMe;
    /** Felt: how many people felt this confession. Null from a server that doesn't say. */
    @Nullable public Integer feltTotal;
    public boolean read;
    public String createdAt;
}
