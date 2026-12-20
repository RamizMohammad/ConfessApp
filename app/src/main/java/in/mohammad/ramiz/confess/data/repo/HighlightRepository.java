package in.mohammad.ramiz.confess.data.repo;

import androidx.annotation.NonNull;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.ReportRequest;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import retrofit2.Call;

/** Highlights: kept stories on a profile (server 4.12). */
public final class HighlightRepository {

    public static final int TITLE_MAX = 20;

    public Call<StoryExtras.Highlights> of(@NonNull String alias, @NonNull ApiCallback<StoryExtras.Highlights> cb) {
        return Calls.enqueue(ApiClient.api().highlightsOf(alias), cb);
    }

    public Call<StoryExtras.HighlightDetail> get(@NonNull String id, @NonNull ApiCallback<StoryExtras.HighlightDetail> cb) {
        return Calls.enqueue(ApiClient.api().highlight(id), cb);
    }

    public Call<StoryExtras.Highlight> create(@NonNull String title, @NonNull String storyId,
                                              @NonNull ApiCallback<StoryExtras.Highlight> cb) {
        return Calls.enqueue(ApiClient.api().createHighlight(new StoryExtras.HighlightCreate(title, storyId)), cb);
    }

    public Call<StoryExtras.HighlightAdded> add(@NonNull String id, @NonNull String storyId,
                                                @NonNull ApiCallback<StoryExtras.HighlightAdded> cb) {
        return Calls.enqueue(ApiClient.api().addToHighlight(id, new StoryExtras.HighlightAdd(storyId)), cb);
    }

    public Call<JsonObject> rename(@NonNull String id, @NonNull String title, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().renameHighlight(id, new StoryExtras.HighlightRename(title)), cb);
    }

    public Call<JsonObject> delete(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().deleteHighlight(id), cb);
    }

    public Call<StoryExtras.HighlightRemoved> remove(@NonNull String id, @NonNull String itemId,
                                                     @NonNull ApiCallback<StoryExtras.HighlightRemoved> cb) {
        return Calls.enqueue(ApiClient.api().removeFromHighlight(id, itemId), cb);
    }

    public Call<JsonObject> report(@NonNull String itemId, @NonNull String reason, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().reportHighlightItem(itemId, new ReportRequest(reason)), cb);
    }
}
