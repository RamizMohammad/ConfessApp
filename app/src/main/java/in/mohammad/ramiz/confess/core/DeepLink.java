package in.mohammad.ramiz.confess.core;

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A confession to open once the user is in (tapped push → launcher → [unlock] → home).
 * Kept in memory only: survives the launcher/unlock hops, not a process restart.
 */
public final class DeepLink {

    public static final String EXTRA_POST_ID = "deeplink_post_id";
    public static final String EXTRA_TO_RESPONSES = "deeplink_to_responses";
    /** "X started following you" → their profile. */
    public static final String EXTRA_ALIAS = "deeplink_alias";
    /** Open this person's stories ("" = mine) — story mention / answer / countdown / add yours pushes. */
    public static final String EXTRA_STORIES_OF = "deeplink_stories_of";

    /** "While you were away" → the activity screen. */
    public static final String EXTRA_ACTIVITY = "deeplink_activity";

    /** "📖 New chapter of …" → the reader; "Chapter n wasn't released" → that chapter's editor. */
    public static final String EXTRA_BOOK_ID = "deeplink_book_id";
    public static final String EXTRA_CHAPTER_NO = "deeplink_chapter_no";
    public static final String EXTRA_BOOK_EDIT = "deeplink_book_edit";
    /** A chat to open (from a message notification). */
    public static final String EXTRA_DM_CONVERSATION = "deeplink_dm_conversation";
    /** Settings → Messages → devices (a new device waits for approval). */
    public static final String EXTRA_DM_DEVICES = "deeplink_dm_devices";

    /** A book chapter to open. */
    public static final class Chapter {
        public final String bookId;
        public final int chapterNo;
        public final boolean edit;

        Chapter(String bookId, int chapterNo, boolean edit) {
            this.bookId = bookId;
            this.chapterNo = chapterNo;
            this.edit = edit;
        }
    }

    @Nullable private static Chapter chapter;

    @Nullable private static String postId;
    private static boolean activity;
    @Nullable private static String alias;
    @Nullable private static String storiesOf;
    private static boolean toResponses;
    @Nullable private static String dmConversation;
    private static boolean dmDevices;
    private static boolean letterBox;
    /** A letter from a stranger, an answer, or a sealed letter that opened: the letter box. */
    public static final String EXTRA_LETTER_BOX = "deeplink_letter_box";

    /** A group in Whispers with new words in it. */
    public static final String EXTRA_GROUP_ID = "deeplink_group_id";
    @Nullable private static String groupId, groupCode;

    private DeepLink() { }

    /** A group's link was tapped (LinkActivity). */
    public static void group(@NonNull String code) {
        groupCode = code;
    }

    /** A group to open (from a notification), cleared on read. */
    @Nullable
    public static String consumeGroup() {
        String g = groupId;
        groupId = null;
        return g;
    }

    /** The end of a group's link, cleared on read. */
    @Nullable
    public static String consumeGroupCode() {
        String g = groupCode;
        groupCode = null;
        return g;
    }

    /** Remember the target from the launcher's intent, if any. */
    public static void capture(@Nullable Intent intent) {
        if (intent == null) return;
        captureChapter(intent);
        String conv = intent.getStringExtra(EXTRA_DM_CONVERSATION);
        if (conv != null) dmConversation = conv;
        if (intent.getBooleanExtra(EXTRA_DM_DEVICES, false)) dmDevices = true;
        // Our own notifications use EXTRA_*; ones Android shows while the app is closed carry the raw
        // FCM data keys ("type", "postId", "alias") as extras instead.
        String type = intent.getStringExtra("type");
        if (intent.getBooleanExtra(EXTRA_ACTIVITY, false) || "digest".equals(type)) activity = true;
        if (intent.getBooleanExtra(EXTRA_LETTER_BOX, false) || "stranger".equals(type)
                || "sealed_opened".equals(type) && intent.getStringExtra("postId") == null) letterBox = true;
        String group = intent.getStringExtra(EXTRA_GROUP_ID);
        if (group == null && "group".equals(type)) group = intent.getStringExtra("groupId");
        if (group != null) groupId = group;
        String stories = intent.getStringExtra(EXTRA_STORIES_OF);
        if (stories == null && type != null && type.startsWith("story_") && !"story_reaction".equals(type)) {
            // Shown by Android while the app was closed: the raw FCM keys.
            stories = "story_answer".equals(type) ? "" : intent.getStringExtra("alias");
        }
        if (stories != null) storiesOf = stories;
        String who = intent.getStringExtra(EXTRA_ALIAS);
        if (who == null && "follow".equals(type)) who = intent.getStringExtra("alias");
        if (who != null) alias = who;
        String id = intent.getStringExtra(EXTRA_POST_ID);
        boolean responses = intent.getBooleanExtra(EXTRA_TO_RESPONSES, false);
        if (id == null) {
            id = intent.getStringExtra("postId");
            responses = "comment".equals(type);
        }
        if (id == null) return;
        postId = id;
        toResponses = responses;
    }

    /** A push or a link is waiting to be opened: no opening before it. */
    public static boolean waiting() {
        return postId != null || activity || alias != null || storiesOf != null || dmConversation != null || dmDevices || letterBox || chapter != null
                || groupId != null || groupCode != null;
    }

    /** The pending target as {postId, "1"|"0"}, cleared on read; null if none. */
    @Nullable
    public static String[] consume() {
        if (postId == null) return null;
        String[] r = {postId, toResponses ? "1" : "0"};
        postId = null;
        toResponses = false;
        return r;
    }

    /** The activity screen should open (from a digest push), cleared on read. */
    public static boolean consumeActivity() {
        boolean a = activity;
        activity = false;
        return a;
    }

    private static void captureChapter(@NonNull Intent intent) {
        String type = intent.getStringExtra("type");
        String book = intent.getStringExtra(EXTRA_BOOK_ID);
        int no = intent.getIntExtra(EXTRA_CHAPTER_NO, 0);
        boolean edit = intent.getBooleanExtra(EXTRA_BOOK_EDIT, false);
        if (book == null && ("book_chapter".equals(type) || "book_release_failed".equals(type))) {
            // Shown by Android while the app was closed: the raw FCM data keys are the extras.
            book = intent.getStringExtra("bookId");
            try {
                no = Integer.parseInt(String.valueOf(intent.getStringExtra("chapterNo")));
            } catch (NumberFormatException e) {
                no = 0;
            }
            edit = "book_release_failed".equals(type);
        }
        if (book != null) chapter = new Chapter(book, no, edit && no > 0);
    }

    /** A book chapter to open (from a book push), cleared on read. */
    @Nullable
    public static Chapter consumeChapter() {
        Chapter c = chapter;
        chapter = null;
        return c;
    }

    /** A chat to open (from a message notification), cleared on read. */
    @Nullable
    public static String consumeDmConversation() {
        String c = dmConversation;
        dmConversation = null;
        return c;
    }

    /** Open message devices (a device waits for approval), cleared on read. */
    public static boolean consumeDmDevices() {
        boolean d = dmDevices;
        dmDevices = false;
        return d;
    }

    /** The letter box should open, cleared on read. */
    public static boolean consumeLetterBox() {
        boolean l = letterBox;
        letterBox = false;
        return l;
    }

    /** A profile to open (from a follow push), cleared on read. */
    @Nullable
    public static String consumeAlias() {
        String a = alias;
        alias = null;
        return a;
    }

    /** Stories to open ("" = mine), cleared on read. */
    @Nullable
    public static String consumeStoriesOf() {
        String s = storiesOf;
        storiesOf = null;
        return s;
    }
}
