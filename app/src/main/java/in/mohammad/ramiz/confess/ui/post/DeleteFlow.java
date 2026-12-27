package in.mohammad.ramiz.confess.ui.post;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.PostEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;

/**
 * Deleting my confession, the same from every page: my own words on a slip of paper, "Delete this
 * confession?", then the words lift away and only after that the card leaves the list behind.
 */
public final class DeleteFlow {

    private DeleteFlow() { }

    /** @param gone after it's deleted and the dialog has left (every list has already dropped the card) */
    public static void confession(@NonNull Context ctx, @NonNull Post post, @Nullable Runnable gone) {
        ConfessDialog.with(ctx)
                .quote(ctx.getString(R.string.pop_your_confession), in.mohammad.ramiz.confess.ui.feed.PostCardBinder.words(ctx, post))
                .icon(R.drawable.ic_trash)
                .title(R.string.delete_title)
                .body(R.string.delete_body)
                .danger()
                .primary(R.string.action_delete, d -> {
                    d.busy(true);
                    new PostRepository().delete(post.postId, new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) {
                            d.done(() -> {
                                PostEvents.removed(post.postId);
                                if (gone != null) gone.run();
                            });
                        }
                        @Override public void onError(ApiException e) {
                            if (e.is(ErrorCode.NOT_FOUND)) onSuccess(null);      // already gone
                            else d.error(e.userMessage(ctx));
                        }
                    });
                })
                .secondary(R.string.pop_keep_it, null)
                .show();
    }
}
