package in.mohammad.ramiz.confess.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.io.File;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Post;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Call;

/** Voice confessions: agreeing to their rules, sending one, hearing one. */
public final class VoiceRepository {

    public Call<JsonObject> agree(int version, @NonNull ApiCallback<JsonObject> cb) {
        JsonObject body = new JsonObject();
        body.addProperty("version", version);
        return Calls.enqueue(ApiClient.api().agreeVoice(body), cb);
    }

    /** @param words what it's about (at most 100 letters, checked like any confession), or "" */
    public Call<Post> create(@NonNull File sound, @NonNull String wave, @NonNull String words, boolean allow, @Nullable String mood,
                             @NonNull ApiCallback<Post> cb) {
        JsonObject body = new JsonObject();
        body.addProperty("wave", wave);
        body.addProperty("text", words);
        body.addProperty("commentsEnabled", allow);
        if (mood != null) body.addProperty("mood", mood);
        return Calls.enqueue(ApiClient.uploads().createVoice(
                RequestBody.create(body.toString(), MediaType.get("application/json; charset=utf-8")),
                MultipartBody.Part.createFormData("file", "voice.m4a", RequestBody.create(sound, MediaType.get("audio/mp4")))), cb);
    }

    public Call<ResponseBody> sound(@NonNull String postId, @NonNull ApiCallback<ResponseBody> cb) {
        return Calls.enqueue(ApiClient.api().voice(postId), cb);
    }
}
