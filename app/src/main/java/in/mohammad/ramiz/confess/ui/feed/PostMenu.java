package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.ui.components.MenuCard;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.people.BlockFlow;

/**
 * The menu behind a card's small arrow (or holding the card): our own popup, not the system's.
 *   any    → Add to your story, Copy the words, its sensitivity when it was scored
 *   mine   → Delete confession
 *   theirs → Report confession, Report @alias, Block @alias
 * plus {@link #showPerson} for a profile's flag: Report @alias · Block / Unblock @alias.
 * Opens beside the button (above it when there's no room below) and right-aligned to it.
 */
public final class PostMenu {

    public interface Listener {
        void onDelete(@NonNull Post post);

        void onReportPost(@NonNull Post post);

        void onReportUser(@NonNull Post post, @NonNull String alias);

        /** After a successful block (the lists have already dropped their confessions). */
        default void onBlocked(@NonNull String alias) { }
    }

    /** A response's menu. */
    public interface ResponseListener {
        void onDelete();

        void onReport();

        void onBlock(@NonNull String alias);
    }

    /** A profile's flag menu. */
    public interface PersonListener {
        void onReportUser(@NonNull String alias);

        void onBlock(@NonNull String alias);

        void onUnblock(@NonNull String alias);
    }

    /** From this sensitivity on, the server has a confession blurred for others (SENSITIVE_THRESHOLD). */
    private static final int SCORE_BLUR = 85;

    private PostMenu() { }

    public static void show(@NonNull View anchor, @NonNull Post post, @NonNull Listener l) {
        Context ctx = anchor.getContext();
        MenuCard m = new MenuCard(ctx);
        String alias = post.author != null ? post.author.alias : null;
        // Not for a burst (it stands for several), a voice (a story can't play it) or someone else's sensitive one
        if (post.postId != null && post.burst == null && post.voice == null && (!post.sensitive || post.isMine)) {
            m.row(R.drawable.ic_story_add, ctx.getString(R.string.cd_add_to_story), false, false,
                    () -> Nav.addToStory(ctx, post.postId));
        }
        if (post.text != null && !post.text.trim().isEmpty() && !Sensitive.hidden(post)) {
            m.row(R.drawable.ic_copy, ctx.getString(R.string.menu_copy), false, false, () -> PostCardBinder.copy(ctx, post.text));
        }
        if (post.riskScore != null) {
            int s = post.riskScore;
            m.row(R.drawable.ic_shield, ctx.getString(R.string.menu_score, s), false, false,
                    () -> Say.tell(ctx, ctx.getString(s >= SCORE_BLUR ? R.string.score_explain_blurred : R.string.score_explain, s, SCORE_BLUR)));
        }
        if (post.isMine) {
            m.row(R.drawable.ic_trash, ctx.getString(R.string.menu_delete), true, false, () -> l.onDelete(post));
        } else {
            m.row(R.drawable.ic_flag, ctx.getString(R.string.menu_report_post), false, false, () -> l.onReportPost(post));
            if (alias != null && !alias.isEmpty()) {
                m.row(R.drawable.ic_user, ctx.getString(R.string.menu_report_user, alias), false, false,
                        () -> l.onReportUser(post, alias));
                m.row(R.drawable.ic_ban, ctx.getString(R.string.menu_block_user, alias), true, false,
                        () -> BlockFlow.confirm(ctx, alias, post.author.avatar, () -> l.onBlocked(alias)));
            }
        }
        m.show(anchor, false);
    }

    public static void showPerson(@NonNull View anchor, @NonNull String alias, boolean blocked,
                                  @NonNull PersonListener l) {
        Context ctx = anchor.getContext();
        MenuCard m = new MenuCard(ctx);
        m.row(R.drawable.ic_flag, ctx.getString(R.string.menu_report_user, alias), false, false, () -> l.onReportUser(alias));
        if (blocked) m.row(R.drawable.ic_ban, ctx.getString(R.string.menu_unblock_user, alias), false, false, () -> l.onUnblock(alias));
        else m.row(R.drawable.ic_ban, ctx.getString(R.string.menu_block_user, alias), true, false, () -> l.onBlock(alias));
        m.show(anchor, false);
    }

    /** mine → Delete · on my confession → Report + Block + Delete · otherwise → Report + Block. */
    public static void showResponse(@NonNull View anchor, @NonNull String alias, boolean mine, boolean canDelete,
                                    @NonNull ResponseListener l) {
        Context ctx = anchor.getContext();
        MenuCard m = new MenuCard(ctx);
        if (!mine) {
            m.row(R.drawable.ic_flag, ctx.getString(R.string.menu_report_response), false, false, l::onReport);
            if (!alias.isEmpty()) {
                m.row(R.drawable.ic_ban, ctx.getString(R.string.menu_block_user, alias), true, false, () -> l.onBlock(alias));
            }
        }
        if (canDelete) m.row(R.drawable.ic_trash, ctx.getString(R.string.response_delete), true, false, l::onDelete);
        m.show(anchor, false);
    }
}
