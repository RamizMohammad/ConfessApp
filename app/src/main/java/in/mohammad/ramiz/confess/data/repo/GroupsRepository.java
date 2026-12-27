package in.mohammad.ramiz.confess.data.repo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import retrofit2.Call;

/** Groups in Whispers. What was loaded last stays in memory, so the next page has something to show at once. */
public final class GroupsRepository {

    private static final Map<String, Groups.Whole> KNOWN = new HashMap<>();
    @Nullable private static Groups.Cards mine;

    /** Switched on at the server. */
    public static boolean available() {
        Me me = SessionManager.get().cachedMe();
        return me != null && me.groups;
    }

    @Nullable
    public static Groups.Whole known(@Nullable String id) { return id == null ? null : KNOWN.get(id); }

    @Nullable
    public static Groups.Cards mineKnown() { return mine; }

    /** Signed out: nothing of it stays. */
    public static void forget() {
        KNOWN.clear();
        mine = null;
    }

    private static <T> ApiCallback<T> then(@NonNull java.util.function.Consumer<T> first, @NonNull ApiCallback<T> cb) {
        return new ApiCallback<T>() {
            @Override public void onSuccess(T data) {
                first.accept(data);
                cb.onSuccess(data);
            }
            @Override public void onError(in.mohammad.ramiz.confess.data.api.ApiException e) { cb.onError(e); }
        };
    }

    private static ApiCallback<Groups.Whole> keep(@NonNull ApiCallback<Groups.Whole> cb) {
        return then(g -> KNOWN.put(g.id, g), cb);
    }

    public Call<Groups.Cards> mine(@NonNull ApiCallback<Groups.Cards> cb) {
        return Calls.enqueue(ApiClient.api().groups(), then(c -> mine = c, cb));
    }

    public Call<Groups.Cards> find(@Nullable String mood, @NonNull ApiCallback<Groups.Cards> cb) {
        return Calls.enqueue(ApiClient.api().findGroups(mood), cb);
    }

    public Call<Groups.Cards> told(@NonNull ApiCallback<Groups.Cards> cb) {
        return Calls.enqueue(ApiClient.api().toldGroups(), cb);
    }

    public Call<Groups.Card> byCode(@NonNull String code, @NonNull ApiCallback<Groups.Card> cb) {
        return Calls.enqueue(ApiClient.api().groupByCode(code), cb);
    }

    public Call<Groups.Names> names(@Nullable String code, @NonNull ApiCallback<Groups.Names> cb) {
        return Calls.enqueue(ApiClient.api().groupNames(code), cb);
    }

    public Call<Groups.Whole> start(@NonNull Groups.Start body, @NonNull ApiCallback<Groups.Whole> cb) {
        return Calls.enqueue(ApiClient.api().startGroup(body), keep(cb));
    }

    public Call<Groups.Whole> join(@NonNull String id, @NonNull Groups.AsWhom as, @NonNull ApiCallback<Groups.Whole> cb) {
        return Calls.enqueue(ApiClient.api().joinGroup(id, as), keep(cb));
    }

    public Call<Groups.Whole> one(@NonNull String id, @NonNull ApiCallback<Groups.Whole> cb) {
        return Calls.enqueue(ApiClient.api().group(id), keep(cb));
    }

    public Call<Groups.Whole> open(@NonNull String id, boolean open, @NonNull ApiCallback<Groups.Whole> cb) {
        JsonObject body = new JsonObject();
        body.addProperty("open", open);
        return Calls.enqueue(ApiClient.api().changeGroup(id, body), keep(cb));
    }

    public Call<Groups.Whole> hours(@NonNull String id, int hours, @NonNull ApiCallback<Groups.Whole> cb) {
        JsonObject body = new JsonObject();
        body.addProperty("hours", hours);
        return Calls.enqueue(ApiClient.api().changeGroup(id, body), keep(cb));
    }

    public Call<Groups.Whole> tell(@NonNull String id, @NonNull ApiCallback<Groups.Whole> cb) {
        return Calls.enqueue(ApiClient.api().tellFeed(id), keep(cb));
    }

    public Call<JsonObject> leave(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().leaveGroup(id), then(x -> KNOWN.remove(id), cb));
    }

    public Call<JsonObject> end(@NonNull String id, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().endGroup(id), then(x -> KNOWN.remove(id), cb));
    }

    public Call<JsonObject> notify(@NonNull String id, boolean on, @NonNull ApiCallback<JsonObject> cb) {
        JsonObject body = new JsonObject();
        body.addProperty("on", on);
        return Calls.enqueue(ApiClient.api().notifyGroup(id, body), cb);
    }

    public Call<Groups.Ticket> ticket(@NonNull String id, @NonNull ApiCallback<Groups.Ticket> cb) {
        return Calls.enqueue(ApiClient.api().groupTicket(id), cb);
    }

    /** @param before older than this one; null = the newest (which then count as read) */
    public Call<Groups.Page> messages(@NonNull String id, @Nullable Long before, @NonNull ApiCallback<Groups.Page> cb) {
        return Calls.enqueue(ApiClient.api().groupMessages(id, before), cb);
    }

    public Call<Groups.Sent> say(@NonNull String id, @NonNull Groups.Say body, @NonNull ApiCallback<Groups.Sent> cb) {
        return Calls.enqueue(ApiClient.api().sayInGroup(id, body), cb);
    }

    public Call<JsonObject> unsay(@NonNull String id, @NonNull String message, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().unsayInGroup(id, message), cb);
    }

    /** @param emoji null = take mine back */
    public Call<JsonObject> heart(@NonNull String id, @NonNull String message, @Nullable String emoji, @NonNull ApiCallback<JsonObject> cb) {
        if (emoji == null) return Calls.enqueue(ApiClient.api().unheartInGroup(id, message), cb);
        JsonObject body = new JsonObject();
        body.addProperty("emoji", emoji);
        return Calls.enqueue(ApiClient.api().heartInGroup(id, message, body), cb);
    }

    public Call<JsonObject> hide(@NonNull String id, @NonNull String member, boolean hide, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(hide ? ApiClient.api().hideInGroup(id, member) : ApiClient.api().unhideInGroup(id, member), cb);
    }

    public Call<JsonObject> takeOut(@NonNull String id, @NonNull String member, @NonNull ApiCallback<JsonObject> cb) {
        return Calls.enqueue(ApiClient.api().takeOutOfGroup(id, member), cb);
    }

    public Call<JsonObject> report(@NonNull String id, @NonNull String reason, @Nullable String message, @Nullable String member,
                                   @NonNull ApiCallback<JsonObject> cb) {
        Groups.Report r = new Groups.Report();
        r.reason = reason;
        r.messageId = message;
        r.memberId = member;
        return Calls.enqueue(ApiClient.api().reportGroup(id, r), cb);
    }
}
