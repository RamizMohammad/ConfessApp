package in.mohammad.ramiz.confess.ui.feed;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.PostEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.ui.components.ConfessToast;

/**
 * Deleting my confession, with a way back: the row folds away at once in every list, a toast offers
 * Undo for five seconds, and only then is the server asked to delete it. Undo puts it back where it was.
 *
 * The clock runs here, not in the toast, so it's also deleted when the screen is left. If the app is
 * closed within those five seconds nothing was deleted, and the confession is there next time.
 * While it waits, lists that load from the server leave it out ({@link #hidden}).
 */
public final class UndoDelete {

    private static final int WAIT_MS = 5000;
    /** Opening the next screen takes a moment: its toast must still have its five seconds. */
    private static final int HANDOVER_MS = 900;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final PostRepository repo = new PostRepository();
    /** Hidden: waiting for Undo, or being deleted right now. */
    private static final Map<String, Post> gone = new HashMap<>();
    private static final Map<String, Runnable> clocks = new HashMap<>();
    /** Deleted on its own page: the screen it returns to shows the toast ({@link #resumed}). */
    @Nullable private static Post handover;

    private UndoDelete() { }

    /** Is this one deleted as far as the lists are concerned? */
    public static boolean hidden(@Nullable String postId) {
        return postId != null && gone.containsKey(postId);
    }

    /** From a list: fold it away here and offer Undo above {@code bar} (null = at the bottom). */
    public static void start(@NonNull Activity a, @NonNull Post post, @Nullable View bar) {
        hide(a, post, WAIT_MS);
        toast(a, post, bar);
    }

    /** From the confession's own page, which is about to close. */
    public static void startAndClose(@NonNull Activity a, @NonNull Post post) {
        handover = post;
        hide(a, post, WAIT_MS + HANDOVER_MS);
    }

    /** BaseActivity.onResume: the page before it. */
    public static void resumed(@NonNull Activity a, @Nullable View bar) {
        Post p = handover;
        if (p == null || a.isFinishing()) return;
        handover = null;
        if (clocks.containsKey(p.postId)) a.getWindow().getDecorView().post(() -> {
            if (!a.isFinishing() && clocks.containsKey(p.postId)) toast(a, p, bar);
        });
    }

    private static void hide(@NonNull Activity a, @NonNull Post post, int ms) {
        Haptics.reject(a);
        gone.put(post.postId, post);
        Runnable old = clocks.remove(post.postId);
        if (old != null) main.removeCallbacks(old);
        Runnable go = () -> commit(post);
        clocks.put(post.postId, go);
        main.postDelayed(go, ms);
        PostEvents.removed(post.postId);
    }

    private static void toast(@NonNull Activity a, @NonNull Post post, @Nullable View bar) {
        View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        ConfessToast.on(root).text(R.string.deleted).above(bar != null && bar.isShown() ? bar : null)
                .action(R.string.action_undo_delete, () -> undo(post)).forMs(WAIT_MS - 200).show();
    }

    private static void undo(@NonNull Post post) {
        Runnable go = clocks.remove(post.postId);
        if (go == null) return;                         // too late, it's on its way
        main.removeCallbacks(go);
        gone.remove(post.postId);
        PostEvents.restored(post);
    }

    private static void commit(@NonNull Post post) {
        clocks.remove(post.postId);
        repo.delete(post.postId, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) { gone.remove(post.postId); }

            @Override public void onError(ApiException e) {
                gone.remove(post.postId);
                if (!e.is(ErrorCode.NOT_FOUND)) PostEvents.notDeleted(post, e);    // it's still there: show it again
            }
        });
    }
}
