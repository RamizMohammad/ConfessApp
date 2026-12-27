package in.mohammad.ramiz.confess.data.repo;

import androidx.annotation.NonNull;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Comment;
import in.mohammad.ramiz.confess.data.model.Letters;
import in.mohammad.ramiz.confess.data.model.ReportRequest;
import in.mohammad.ramiz.confess.data.model.TextRequest;
import retrofit2.Call;

/** Sealed letters, letters to a stranger, what happened next, me too. (What's only for me never leaves the phone: KeptLetters.) */
public final class LettersRepository {

    // ── Sealed ───────────────────────────────────────────────────────────────

    public Call<Letters.SealedList> sealed(@NonNull ApiCallback<Letters.SealedList> cb) {
        return Calls.enqueue(ApiClient.api().sealed(), cb);
    }

    public Call<Letters.Sealed> seal(@NonNull Letters.Seal letter, @NonNull ApiCallback<Letters.Sealed> cb) {
        return Calls.enqueue(ApiClient.api().seal(letter), cb);
    }

    public Call<JsonObject> throwSealed(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().throwSealed(id), cb);
    }

    // ── A stranger ───────────────────────────────────────────────────────────

    public Call<Letters.Box> box(@NonNull ApiCallback<Letters.Box> cb) {
        return Calls.enqueue(ApiClient.api().strangers(), cb);
    }

    public Call<JsonObject> takePart(boolean on, @NonNull ApiCallback<JsonObject> cb) {
        JsonObject body = new JsonObject();
        body.addProperty("on", on);
        return Calls.enqueue(ApiClient.api().takePart(body), cb);
    }

    public Call<Letters.Stranger> toStranger(@NonNull String text, @NonNull ApiCallback<Letters.Stranger> cb) {
        return Calls.enqueue(ApiClient.api().toStranger(new TextRequest(text)), cb);
    }

    /** The one I got, or the answer to the one I wrote: it's open now. */
    public Call<Letters.Stranger> open(@NonNull String id, @NonNull ApiCallback<Letters.Stranger> cb) {
        return Calls.enqueue(ApiClient.api().openStranger(id), cb);
    }

    public Call<Letters.Stranger> answer(@NonNull String id, @NonNull String text, @NonNull ApiCallback<Letters.Stranger> cb) {
        return Calls.enqueue(ApiClient.api().answerStranger(id, new TextRequest(text)), cb);
    }

    public Call<JsonObject> report(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().reportStranger(id, new ReportRequest("")), cb);
    }

    public Call<JsonObject> putAway(@NonNull String id, boolean never, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().putStrangerAway(id, never), cb);
    }

    // ── Under a confession ───────────────────────────────────────────────────

    public Call<Letters.Updates> updates(@NonNull String postId, @NonNull ApiCallback<Letters.Updates> cb) {
        return Calls.enqueue(ApiClient.api().updates(postId), cb);
    }

    public Call<Letters.Update> addUpdate(@NonNull String postId, @NonNull String text, @NonNull ApiCallback<Letters.Update> cb) {
        return Calls.enqueue(ApiClient.api().addUpdate(postId, new TextRequest(text)), cb);
    }

    public Call<JsonObject> removeUpdate(@NonNull String postId, @NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().removeUpdate(postId, id), cb);
    }

    public Call<Letters.Echoes> echoes(@NonNull String postId, @NonNull ApiCallback<Letters.Echoes> cb) {
        return Calls.enqueue(ApiClient.api().echoes(postId, 50), cb);
    }

    public Call<Comment> addEcho(@NonNull String postId, @NonNull String text, @NonNull ApiCallback<Comment> cb) {
        return Calls.enqueue(ApiClient.api().addEcho(postId, new TextRequest(text)), cb);
    }
}
