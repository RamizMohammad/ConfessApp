package in.mohammad.ramiz.confess.ui.people;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.util.Iterator;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.PostEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.StoryGroup;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.stories.StoryTrayCache;

/**
 * "Block @alias?" → block on the server → their confessions leave every list I have open,
 * their stories leave the tray. The other person is never told.
 */
public final class BlockFlow {

    private BlockFlow() { }

    public static void confirm(@NonNull Context ctx, @NonNull String alias, @Nullable Runnable onBlocked) {
        confirm(ctx, alias, null, onBlocked);
    }

    /** @param avatar their face, so it's clear who this is about (null = a plain icon) */
    public static void confirm(@NonNull Context ctx, @NonNull String alias, @Nullable String avatar, @Nullable Runnable onBlocked) {
        ConfessDialog.with(ctx)
                .avatar(avatar)
                .icon(R.drawable.ic_ban)
                .title(ctx.getString(R.string.block_title, alias))
                .body(R.string.block_body)
                .danger()
                .primary(R.string.block_confirm, d -> block(d, ctx, alias, onBlocked))
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private static void block(@NonNull ConfessDialog d, @NonNull Context ctx, @NonNull String alias, @Nullable Runnable onBlocked) {
        Context app = ctx.getApplicationContext();
        d.busy(true);
        new UserRepository().setBlocked(alias, true, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject r) {
                d.done(() -> {
                    dropStories(alias);
                    PostEvents.blocked(alias);
                    Say.ok(app, app.getString(R.string.blocked_toast, alias));
                    if (onBlocked != null) onBlocked.run();
                });
            }
            @Override public void onError(ApiException e) {
                d.error(e.userMessage(app));
            }
        });
    }

    private static void dropStories(@NonNull String alias) {
        List<StoryGroup> groups = StoryTrayCache.get();
        boolean changed = false;
        synchronized (StoryTrayCache.class) {
            for (Iterator<StoryGroup> it = groups.iterator(); it.hasNext(); ) {
                StoryGroup g = it.next();
                if (g.author != null && alias.equalsIgnoreCase(g.author.alias)) { it.remove(); changed = true; }
            }
        }
        if (changed) StoryTrayCache.changed();
    }
}
