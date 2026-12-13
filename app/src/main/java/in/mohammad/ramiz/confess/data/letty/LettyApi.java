package in.mohammad.ramiz.confess.data.letty;

import com.google.gson.JsonObject;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;

/** Letty model downloads (server 4.5). Same stack as ConfessApi: ApiClient.letty(). Chats never go here. */
public interface LettyApi {

    /** The signed manifest exactly as the Mac signed it. */
    @GET("api/v2/letty/manifest")
    Call<JsonObject> manifest();

    /** {pack, version, path, platform, appVersion} → {url, expiresAt, size, sha256, source}. */
    @POST("api/v2/letty/download")
    Call<JsonObject> download(@Body JsonObject body);

    /** {pack, version, platform, appVersion} — after the signature + SHA-256 checks passed. */
    @POST("api/v2/letty/installed")
    Call<JsonObject> installed(@Body JsonObject body);

    /** {packs: [...]} */
    @POST("api/v2/letty/removed")
    Call<JsonObject> removed(@Body JsonObject body);
}
