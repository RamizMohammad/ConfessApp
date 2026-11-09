package in.mohammad.ramiz.confess.data.theme;

import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.Query;

/** Live themes (server 4.4). Same stack as ConfessApi: ApiClient.appearance() / appearancePublic(). */
public interface AppearanceApi {

    /** This person's theme. 304 (no body) when the ETag still matches. */
    @GET("api/v2/appearance")
    Call<JsonObject> mine(@Query("platform") String platform, @Query("version") int version,
                          @Header("If-None-Match") @Nullable String etag);

    /** Signed out: only themes for everyone. */
    @GET("api/v2/appearance/public")
    Call<JsonObject> everyone(@Query("platform") String platform, @Query("version") int version,
                              @Header("If-None-Match") @Nullable String etag);

    /** {packId, bannerId} — closed on every device. */
    @POST("api/v2/appearance/banners/dismiss")
    Call<JsonObject> dismiss(@Body JsonObject body);
}
