package in.mohammad.ramiz.confess.data.dm;

import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

/** Direct messages (server 4.0). Same stack as ConfessApi: ApiClient.dm(). */
public interface DmApi {

    @GET("api/v2/dm/settings")
    Call<DmModels.Settings> settings();

    @PATCH("api/v2/dm/settings")
    Call<DmModels.Settings> updateSettings(@Body DmModels.SettingsPatch body);

    // ── Devices ───────────────────────────────────────────────────────────────

    @GET("api/v2/dm/devices")
    Call<DmModels.DeviceList> devices();

    @POST("api/v2/dm/devices")
    Call<DmModels.Registered> register(@Body DmModels.Register body,
                                       @Header("X-Integrity-Token") @Nullable String integrityToken,
                                       @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    @PATCH("api/v2/dm/devices/me")
    Call<DmModels.Device> updateDevice(@Body DmModels.DeviceUpdate body);

    @POST("api/v2/dm/devices/{id}/approve")
    Call<DmModels.Device> approve(@Path("id") String deviceId, @Body DmModels.Approve body,
                                  @Header("X-Integrity-Token") @Nullable String integrityToken,
                                  @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    @DELETE("api/v2/dm/devices/{id}")
    Call<JsonObject> removeDevice(@Path("id") String deviceId);

    @POST("api/v2/dm/reset")
    Call<JsonObject> reset(@Header("X-Integrity-Token") @Nullable String integrityToken,
                           @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    @GET("api/v2/dm/prekeys")
    Call<DmModels.PrekeyCount> prekeyCount();

    @POST("api/v2/dm/prekeys")
    Call<DmModels.PrekeyCount> uploadPrekeys(@Body DmModels.PrekeyUpload body);

    // ── Chats ─────────────────────────────────────────────────────────────────

    @GET("api/v2/dm/conversations")
    Call<DmModels.ConvPage> conversations(@Query("box") String box, @Query("cursor") @Nullable String cursor,
                                          @Query("limit") int limit);

    @GET("api/v2/dm/requests/count")
    Call<DmModels.RequestCount> requestCount();

    @POST("api/v2/dm/conversations")
    Call<DmModels.Conv> start(@Body DmModels.Start body);

    @GET("api/v2/dm/conversations/{id}")
    Call<DmModels.Conv> conversation(@Path("id") String id);

    @POST("api/v2/dm/conversations/{id}/accept")
    Call<DmModels.Conv> accept(@Path("id") String id);

    @POST("api/v2/dm/conversations/{id}/decline")
    Call<JsonObject> decline(@Path("id") String id);

    @PATCH("api/v2/dm/conversations/{id}")
    Call<DmModels.Conv> setTimer(@Path("id") String id, @Body DmModels.Timer body);

    @DELETE("api/v2/dm/conversations/{id}")
    Call<JsonObject> deleteConversation(@Path("id") String id);

    @GET("api/v2/dm/conversations/{id}/keys")
    Call<DmModels.Bundles> keys(@Path("id") String id, @Query("devices") @Nullable String devices);

    @GET("api/v2/dm/conversations/{id}/devices")
    Call<DmModels.DeviceLists> deviceLists(@Path("id") String id);

    // ── Messages ──────────────────────────────────────────────────────────────

    @POST("api/v2/dm/messages")
    Call<DmModels.Sent> send(@Body DmModels.Send body);

    @DELETE("api/v2/dm/messages/{clientId}")
    Call<JsonObject> unsend(@Path("clientId") String clientId);

    @GET("api/v2/dm/inbox")
    Call<DmModels.Inbox> inbox(@Query("after") long after, @Query("limit") int limit);

    @POST("api/v2/dm/inbox/ack")
    Call<JsonObject> ack(@Body DmModels.Ack body);

    @POST("api/v2/dm/reports")
    Call<JsonObject> report(@Body DmModels.Report body);

    @POST("api/v2/dm/ws-ticket")
    Call<DmModels.Ticket> wsTicket();
}
