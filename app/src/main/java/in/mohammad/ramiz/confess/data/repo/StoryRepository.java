package in.mohammad.ramiz.confess.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.CreateStoryRequest;
import in.mohammad.ramiz.confess.data.model.LikeRequest;
import in.mohammad.ramiz.confess.data.model.ReportRequest;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.model.StoryTray;
import in.mohammad.ramiz.confess.data.model.StoryViewers;
import retrofit2.Call;

/** 24-hour stories: the tray, sharing (text card or editor canvas), editing, stickers, close friends. */
public final class StoryRepository {

    public static final int MAX_CHARS = 100;

    public static final String EVERYONE = "everyone", FOLLOWERS = "followers", CLOSE = "close";

    public Call<StoryTray> tray(@NonNull ApiCallback<StoryTray> cb) {
        return Calls.enqueue(ApiClient.api().storyTray(), cb);
    }

    /** One person's live stories (a push, a mention sticker). */
    public Call<StoryTray> of(@NonNull String alias, @NonNull ApiCallback<StoryTray> cb) {
        return Calls.enqueue(ApiClient.api().storiesOf(alias), cb);
    }

    public Call<StoryExtras.Chain> chain(@NonNull String chainId, @NonNull ApiCallback<StoryExtras.Chain> cb) {
        return Calls.enqueue(ApiClient.api().storyChain(chainId), cb);
    }

    /** 451 CONTENT_FLAGGED / 503 MODERATION_UNAVAILABLE like letters; 422 when 10 are live. */
    public Call<Story> create(@NonNull String text, int style, @NonNull ApiCallback<Story> cb) {
        return Calls.enqueue(ApiClient.api().createStory(new CreateStoryRequest(text, style)), cb);
    }

    /** The editor's canvas, shared to everyone · followers · close. */
    public Call<Story> create(@NonNull StoryCanvas canvas, @NonNull String audience, @NonNull ApiCallback<Story> cb) {
        return Calls.enqueue(ApiClient.api().createStory(new CreateStoryRequest(canvas, audience)), cb);
    }

    /** Edit my live story; either may be null (unchanged). */
    public Call<Story> edit(@NonNull String id, @Nullable StoryCanvas canvas, @Nullable String audience,
                            @NonNull ApiCallback<Story> cb) {
        return Calls.enqueue(ApiClient.api().editStory(id, new CreateStoryRequest.Edit(canvas, audience)), cb);
    }

    public Call<JsonObject> markSeen(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().viewStory(id), cb);
    }

    public Call<JsonObject> delete(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().deleteStory(id), cb);
    }

    public Call<StoryViewers> viewers(@NonNull String id, @Nullable String cursor, @NonNull ApiCallback<StoryViewers> cb) {
        return Calls.enqueue(ApiClient.api().storyViewers(id, cursor), cb);
    }

    /** reaction null → take mine back. Reacting also marks the story seen on the server. */
    public Call<JsonObject> react(@NonNull String id, @Nullable String reaction, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(reaction != null
                ? ApiClient.api().reactStory(id, new LikeRequest(reaction))
                : ApiClient.api().unreactStory(id), cb);
    }

    public Call<JsonObject> report(@NonNull String id, @NonNull String reason, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().reportStory(id, new ReportRequest(reason)), cb);
    }

    // ── Stickers ─────────────────────────────────────────────────────────────

    public Call<StoryExtras.Answered> vote(@NonNull String id, int option, @NonNull ApiCallback<StoryExtras.Answered> cb) {
        CreateStoryRequest.Respond r = new CreateStoryRequest.Respond();
        r.kind = StoryCanvas.POLL;
        r.option = option;
        return Calls.enqueue(ApiClient.api().respondStory(id, r), cb);
    }

    public Call<StoryExtras.Answered> slide(@NonNull String id, float value, @NonNull ApiCallback<StoryExtras.Answered> cb) {
        CreateStoryRequest.Respond r = new CreateStoryRequest.Respond();
        r.kind = StoryCanvas.SLIDER;
        r.value = Math.max(0f, Math.min(1f, value));
        return Calls.enqueue(ApiClient.api().respondStory(id, r), cb);
    }

    public Call<StoryExtras.Answered> answer(@NonNull String id, @NonNull String text, @NonNull ApiCallback<StoryExtras.Answered> cb) {
        CreateStoryRequest.Respond r = new CreateStoryRequest.Respond();
        r.kind = StoryCanvas.QUESTION;
        r.text = text;
        return Calls.enqueue(ApiClient.api().respondStory(id, r), cb);
    }

    /** Countdown "Remind me" / quick reaction (kind): on = send, off = take back. */
    public Call<StoryExtras.Answered> toggle(@NonNull String id, @NonNull String kind, boolean on,
                                             @NonNull ApiCallback<StoryExtras.Answered> cb) {
        CreateStoryRequest.Respond r = new CreateStoryRequest.Respond();
        r.kind = kind;
        return Calls.enqueue(on ? ApiClient.api().respondStory(id, r) : ApiClient.api().unrespondStory(id, kind), cb);
    }

    /** My story's results for one of its stickers (+ question answers). */
    public Call<StoryExtras.Responses> responses(@NonNull String id, @NonNull String kind, @Nullable String cursor,
                                                 @NonNull ApiCallback<StoryExtras.Responses> cb) {
        return Calls.enqueue(ApiClient.api().storyResponses(id, kind, cursor), cb);
    }

    public Call<JsonObject> deleteAnswer(@NonNull String id, @NonNull String answerId, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().deleteStoryAnswer(id, answerId), cb);
    }

    // ── Close friends ────────────────────────────────────────────────────────

    public Call<StoryExtras.CloseFriends> closeFriends(@NonNull ApiCallback<StoryExtras.CloseFriends> cb) {
        return Calls.enqueue(ApiClient.api().closeFriends(), cb);
    }

    public Call<JsonObject> setCloseFriend(@NonNull String alias, boolean on, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(on ? ApiClient.api().addCloseFriend(alias) : ApiClient.api().removeCloseFriend(alias), cb);
    }
}
