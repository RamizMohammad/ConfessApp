package in.mohammad.ramiz.confess.ui.nav;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityOptionsCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.activity.NotificationsActivity;
import in.mohammad.ramiz.confess.ui.books.BookActivity;
import in.mohammad.ramiz.confess.ui.books.BookCoverView;
import in.mohammad.ramiz.confess.ui.books.reader.ReaderActivity;
import in.mohammad.ramiz.confess.ui.books.write.BookEditorActivity;
import in.mohammad.ramiz.confess.ui.books.write.BookSetupActivity;
import in.mohammad.ramiz.confess.ui.books.write.ChapterEditorActivity;
import in.mohammad.ramiz.confess.ui.books.write.MyBooksActivity;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.compose.ComposeActivity;
import in.mohammad.ramiz.confess.ui.me.DraftsActivity;
import in.mohammad.ramiz.confess.ui.people.PeopleActivity;
import in.mohammad.ramiz.confess.ui.settings.NotificationSettingsActivity;
import in.mohammad.ramiz.confess.ui.me.LettersActivity;
import in.mohammad.ramiz.confess.ui.me.ReceivedActivity;
import in.mohammad.ramiz.confess.ui.post.PostDetailActivity;
import in.mohammad.ramiz.confess.ui.profile.ProfileActivity;
import in.mohammad.ramiz.confess.ui.search.SearchActivity;
import in.mohammad.ramiz.confess.ui.settings.EditProfileActivity;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;
import in.mohammad.ramiz.confess.ui.stories.StoryComposeActivity;
import in.mohammad.ramiz.confess.ui.stories.StoryOrigin;
import in.mohammad.ramiz.confess.ui.stories.StoryViewerActivity;

/**
 * Every in-app jump goes through here, so screens never hard-code each other.
 */
public final class Nav {

    public static final String EXTRA_POST_ID = "post_id";
    public static final String EXTRA_TO_RESPONSES = "to_responses";
    public static final String EXTRA_ALIAS = "alias";

    /** A push or a link opened it: it fades in and out (BaseActivity). */
    public static final String EXTRA_QUIET = "quiet";

    private static boolean quiet;

    private Nav() { }

    /** Whatever {@code open} opens wasn't tapped on this screen (a push, a link): it only fades. */
    public static void quietly(@NonNull Runnable open) {
        quiet = true;
        try {
            open.run();
        } finally {
            quiet = false;
        }
    }

    /** One step deeper: from the side (Animation.Confess.Screen). */
    private static void go(@NonNull Context ctx, @NonNull Intent page) {
        go(ctx, page, null);
    }

    /** The same, or (when this face or cover was just tapped) the picture travels to the page. */
    private static void go(@NonNull Context ctx, @NonNull Intent page, @Nullable View travels) {
        if (quiet) {
            ctx.startActivity(page.putExtra(EXTRA_QUIET, true),
                    ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.quiet_in, R.anim.stay).toBundle());
            return;
        }
        ActivityOptionsCompat with = travels == null ? null : Travel.pack(ctx, travels, page);
        if (with == null) ctx.startActivity(page);
        else ctx.startActivity(page, with.toBundle());
    }

    /** Picked in the side panel: it comes in where Home's page stands at the side, then over everything. */
    public static void fromPanel(@NonNull Context ctx, @NonNull Intent page) {
        ctx.startActivity(page, ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.panel_open, R.anim.panel_stay).toBundle());
    }

    /** Composer. Home opens it through {@link #composeIntent} to hear back when a confession is released. */
    public static void compose(@NonNull Context ctx) {
        ctx.startActivity(composeIntent(ctx), composeAnimation(ctx).toBundle());
    }

    public static Intent composeIntent(@NonNull Context ctx) {
        return new Intent(ctx, ComposeActivity.class);
    }

    /** Continue a draft (Me → Drafts). */
    public static void composeDraft(@NonNull Context ctx, @NonNull String draftId) {
        ctx.startActivity(composeIntent(ctx).putExtra(ComposeActivity.EXTRA_DRAFT_ID, draftId),
                composeAnimation(ctx).toBundle());
    }

    /** Me, "Letter box": sealed letters, strangers, and what's only mine. */
    public static void letterBox(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.letters.LetterBoxActivity.class));
    }

    // ── Groups in Whispers ───────────────────────────────────────────────────

    public static void groupFind(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.FindGroupActivity.class));
    }

    public static void groupStart(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.StartGroupActivity.class));
    }

    /** I just came in: my place by the fire. */
    public static void groupSit(@NonNull Context ctx, @NonNull String id) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.SitDownActivity.class).putExtra("group", id));
    }

    /** @param hello the box to write in is open at once */
    public static void groupChat(@NonNull Context ctx, @NonNull String id, boolean hello) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.GroupChatActivity.class).putExtra("group", id).putExtra("hello", hello));
    }

    /** @param first right after it was started */
    public static void groupBring(@NonNull Context ctx, @NonNull String id, boolean first) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.BringPeopleActivity.class).putExtra("group", id).putExtra("first", first));
    }

    public static void groupAround(@NonNull Context ctx, @NonNull String id) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.AroundFireActivity.class).putExtra("group", id));
    }

    /** Its fire is out. */
    public static void groupOut(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.groups.FireOutActivity.class));
    }

    public static void drafts(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, DraftsActivity.class));
    }

    /** Me → Followers (true) / Following (false). */
    public static void people(@NonNull Context ctx, boolean followers) {
        go(ctx, new Intent(ctx, PeopleActivity.class).putExtra(PeopleActivity.EXTRA_FOLLOWERS, followers));
    }

    /** Stories viewer, starting at this person in the tray (StoryTrayCache), out of their ring. */
    public static void stories(@NonNull Context ctx, int groupIndex, @NonNull StoryOrigin from) {
        story(ctx, new Intent(ctx, StoryViewerActivity.class).putExtra(StoryViewerActivity.EXTRA_GROUP, groupIndex), from);
    }

    /** Just one person's stories (tapping a ringed avatar anywhere). */
    public static void storiesOf(@NonNull Context ctx, int groupIndex, @NonNull StoryOrigin from) {
        story(ctx, new Intent(ctx, StoryViewerActivity.class)
                .putExtra(StoryViewerActivity.EXTRA_GROUP, groupIndex)
                .putExtra(StoryViewerActivity.EXTRA_SINGLE, true), from);
    }

    private static void story(@NonNull Context ctx, @NonNull Intent viewer, @NonNull StoryOrigin from) {
        boolean grows = from.hand();                 // then the viewer does the opening itself
        ctx.startActivity(viewer.putExtra(StoryViewerActivity.EXTRA_GROWS, grows),
                (grows ? ActivityOptionsCompat.makeCustomAnimation(ctx, 0, 0)
                        : ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.story_open, R.anim.stay)).toBundle());
    }

    /** One person's live stories, fetched (a push, a mention sticker). */
    public static void storiesOfAlias(@NonNull Context ctx, @NonNull String alias) {
        ctx.startActivity(new Intent(ctx, StoryViewerActivity.class).putExtra(StoryViewerActivity.EXTRA_ALIAS, alias),
                ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.story_open, R.anim.stay).toBundle());
    }

    /** An Add yours chain: every live story that added theirs. */
    public static void storyChain(@NonNull Context ctx, @NonNull String chainId) {
        ctx.startActivity(new Intent(ctx, StoryViewerActivity.class).putExtra(StoryViewerActivity.EXTRA_CHAIN, chainId),
                ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.story_open, R.anim.stay).toBundle());
    }

    /** A highlight's kept stories. */
    public static void highlight(@NonNull Context ctx, @NonNull String highlightId, @NonNull StoryOrigin from) {
        story(ctx, new Intent(ctx, StoryViewerActivity.class).putExtra(StoryViewerActivity.EXTRA_HIGHLIGHT, highlightId), from);
    }

    /** New 24-hour story. */
    /** Put a confession on my story: the editor opens with it as a card. */
    public static void addToStory(@NonNull Context ctx, @NonNull String postId) {
        ctx.startActivity(new Intent(ctx, StoryComposeActivity.class)
                .putExtra(StoryComposeActivity.EXTRA_POST_ID, postId), composeAnimation(ctx).toBundle());
    }

    /** Put a book on my story: the editor opens with it as a card. */
    public static void bookToStory(@NonNull Context ctx, @NonNull String bookId) {
        ctx.startActivity(new Intent(ctx, StoryComposeActivity.class)
                .putExtra(StoryComposeActivity.EXTRA_BOOK_ID, bookId), composeAnimation(ctx).toBundle());
    }

    public static void composeStory(@NonNull Context ctx) {
        ctx.startActivity(new Intent(ctx, StoryComposeActivity.class), composeAnimation(ctx).toBundle());
    }

    public static void notificationSettings(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, NotificationSettingsActivity.class));
    }

    /**
     * For the pages where something is made: out of the button that was just pressed (Unfold), or up from
     * the bottom when there was none (a sheet, a menu).
     */
    public static ActivityOptionsCompat composeAnimation(@NonNull Context ctx) {
        if (quiet) return ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.quiet_in, R.anim.stay);
        if (Unfold.hand(ctx)) return ActivityOptionsCompat.makeCustomAnimation(ctx, 0, 0);
        return ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.slide_up_in, R.anim.stay);
    }

    /** A confession and its responses; toResponses scrolls to them (and opens the keyboard). */
    public static void post(@NonNull Context ctx, @NonNull String postId, boolean toResponses) {
        go(ctx, new Intent(ctx, PostDetailActivity.class)
                .putExtra(EXTRA_POST_ID, postId)
                .putExtra(EXTRA_TO_RESPONSES, toResponses));
    }

    /**
     * From a list that shows it: the card itself moves up into the page, and back down into its place
     * when the page closes (PostDetailActivity). The usual way when the top of the card isn't fully on
     * screen, for "respond" (the page opens further down) and when the phone's animations are off.
     */
    public static void post(@NonNull Context ctx, @NonNull in.mohammad.ramiz.confess.data.model.Post post,
                            boolean toResponses,
                            @NonNull in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding card) {
        PostDetailActivity.seed(post);
        android.app.Activity a = activity(ctx);
        android.graphics.Rect seen = new android.graphics.Rect();
        String name = card.card.getTransitionName();
        boolean moves = a != null && !toResponses && name != null
                && in.mohammad.ramiz.confess.ui.util.Motion.enabled()
                && card.more.getGlobalVisibleRect(seen) && seen.height() >= card.more.getHeight()
                && card.textFrame.getGlobalVisibleRect(seen);
        if (!moves) {
            post(ctx, post.postId, toResponses);
            return;
        }
        a.startActivity(new Intent(a, PostDetailActivity.class)
                        .putExtra(EXTRA_POST_ID, post.postId)
                        .putExtra(PostDetailActivity.EXTRA_MOVES, true),
                ActivityOptionsCompat.makeSceneTransitionAnimation(a, card.card, name).toBundle());
    }

    @androidx.annotation.Nullable
    private static android.app.Activity activity(@NonNull Context ctx) {
        Context c = ctx;
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof android.app.Activity) return (android.app.Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** Messages: my chats (requests are a row at the top). */
    public static void messages(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.dm.MessagesActivity.class));
    }

    public static void messageRequests(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.dm.MessagesActivity.class)
                .putExtra(in.mohammad.ramiz.confess.ui.dm.MessagesActivity.EXTRA_REQUESTS, true));
    }

    /** One chat: by id, or (from a profile with no chat yet) by alias — it's opened on the server first. */
    public static void chat(@NonNull Context ctx, @androidx.annotation.Nullable String conversationId,
                            @androidx.annotation.Nullable String alias) {
        Intent i = new Intent(ctx, in.mohammad.ramiz.confess.ui.dm.ChatActivity.class);
        if (conversationId != null) i.putExtra(in.mohammad.ramiz.confess.ui.dm.ChatActivity.EXTRA_CONVERSATION, conversationId);
        if (alias != null) i.putExtra(EXTRA_ALIAS, alias);
        go(ctx, i, Tap.only(ctx, AuraAvatarView.class));
    }

    /** Settings → Messages (who can message me, timer, devices). */
    public static void messageSettings(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.dm.MessageSettingsActivity.class));
    }

    /** Whispers & Echoes (notifications). */
    public static void notifications(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, NotificationsActivity.class));
    }

    /** The Journey: 4 weeks of daily tasks and points. */
    public static void journey(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, in.mohammad.ramiz.confess.ui.journey.JourneyActivity.class));
    }

    /** The icon that was tapped widens into the box to type in (SearchActivity). */
    public static void search(@NonNull Context ctx) {
        Tap t = in.mohammad.ramiz.confess.ui.util.Motion.enabled() ? Tap.recent(ctx) : null;
        if (t == null || t.target.getWidth() > Tap.dp(ctx, 80)) {
            go(ctx, new Intent(ctx, SearchActivity.class));
            return;
        }
        int[] at = new int[2];
        t.target.getLocationOnScreen(at);
        ctx.startActivity(new Intent(ctx, SearchActivity.class)
                        .putExtra(SearchActivity.EXTRA_FROM_X, at[0] + t.target.getWidth() / 2f),
                ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.quiet_in, R.anim.stay).toBundle());
    }

    /** Someone's profile (or mine). */
    public static void profile(@NonNull Context ctx, @NonNull String alias) {
        go(ctx, new Intent(ctx, ProfileActivity.class).putExtra(EXTRA_ALIAS, alias), Tap.only(ctx, AuraAvatarView.class));
    }

    /** All my letters. */
    public static void myLetters(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, LettersActivity.class));
    }

    /** Felt / responses on my letters (mode = ReceivedActivity.MODE_*). */
    public static void received(@NonNull Context ctx, @NonNull String mode) {
        go(ctx, new Intent(ctx, ReceivedActivity.class).putExtra(ReceivedActivity.EXTRA_MODE, mode));
    }

    /** Settings: lock, notifications, account. */
    public static void settings(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, SettingsActivity.class));
    }

    /** Edit aura / about. */
    public static void editProfile(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, EditProfileActivity.class));
    }

    // ── Books ─────────────────────────────────────────────────────────────

    /** A book's page (cover, contents, Add to library). */
    public static void book(@NonNull Context ctx, @NonNull String bookId) {
        go(ctx, new Intent(ctx, BookActivity.class).putExtra(BookActivity.EXTRA_BOOK_ID, bookId),
                Tap.only(ctx, BookCoverView.class));
    }

    /** The e-book reader at a chapter; chapterNo 0 = carry on where I left off. */
    public static void reader(@NonNull Context ctx, @NonNull String bookId, int chapterNo) {
        ctx.startActivity(new Intent(ctx, ReaderActivity.class)
                        .putExtra(ReaderActivity.EXTRA_BOOK_ID, bookId)
                        .putExtra(ReaderActivity.EXTRA_CHAPTER, chapterNo),
                ActivityOptionsCompat.makeCustomAnimation(ctx, R.anim.story_open, R.anim.stay).toBundle());
    }

    /** The same, when the book's cover has just been opened over the page (BookOpening): no animation of its own. */
    public static void readerFromCover(@NonNull Context ctx, @NonNull String bookId, int chapterNo) {
        ctx.startActivity(new Intent(ctx, ReaderActivity.class)
                        .putExtra(ReaderActivity.EXTRA_BOOK_ID, bookId)
                        .putExtra(ReaderActivity.EXTRA_CHAPTER, chapterNo)
                        .putExtra(ReaderActivity.EXTRA_FROM_COVER, true),
                ActivityOptionsCompat.makeCustomAnimation(ctx, 0, 0).toBundle());
    }

    /** Books → Your books. */
    public static void myBooks(@NonNull Context ctx) {
        go(ctx, new Intent(ctx, MyBooksActivity.class));
    }

    /** Start a book (bookId null) or edit its title / blurb / cover. */
    public static void bookSetup(@NonNull Context ctx, @Nullable String bookId) {
        Intent i = new Intent(ctx, BookSetupActivity.class);
        if (bookId != null) i.putExtra(BookSetupActivity.EXTRA_BOOK_ID, bookId);
        ctx.startActivity(i, composeAnimation(ctx).toBundle());
    }

    /** The writer's desk for one of my books. */
    public static void bookEditor(@NonNull Context ctx, @NonNull String bookId) {
        go(ctx, new Intent(ctx, BookEditorActivity.class).putExtra(BookEditorActivity.EXTRA_BOOK_ID, bookId));
    }

    /** Write a new chapter (chapterNo 0) or edit one. */
    public static void chapterEditor(@NonNull Context ctx, @NonNull String bookId, int chapterNo) {
        ctx.startActivity(new Intent(ctx, ChapterEditorActivity.class)
                        .putExtra(ChapterEditorActivity.EXTRA_BOOK_ID, bookId)
                        .putExtra(ChapterEditorActivity.EXTRA_CHAPTER, chapterNo),
                composeAnimation(ctx).toBundle());
    }
}
