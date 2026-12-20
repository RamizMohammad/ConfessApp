package in.mohammad.ramiz.confess.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Journey;

/**
 * The Journey, plus the last copy we saw — the feed's "today's task" pill and the exit prompt show it
 * at once, without waiting on the network.
 */
public final class JourneyRepository {

    @Nullable private static volatile Journey last;

    private JourneyRepository() { }

    @Nullable
    public static Journey last() {
        return last;
    }

    public static void load(@Nullable ApiCallback<Journey> cb) {
        Calls.enqueue(ApiClient.api().journey(), new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) {
                last = j;
                if (cb != null) cb.onSuccess(j);
            }
            @Override public void onError(@NonNull ApiException e) {
                if (cb != null) cb.onError(e);
            }
        });
    }

    /** Signed out: forget it. */
    public static void clear() {
        last = null;
    }
}
