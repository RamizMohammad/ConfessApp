package in.mohammad.ramiz.confess.data.api;

import androidx.annotation.Nullable;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.data.model.AboutRequest;
import in.mohammad.ramiz.confess.data.model.AliasAvailability;
import in.mohammad.ramiz.confess.data.model.AuthResponse;
import in.mohammad.ramiz.confess.data.model.AvatarRequest;
import in.mohammad.ramiz.confess.data.model.BannerRequest;
import in.mohammad.ramiz.confess.data.model.BookDetail;
import in.mohammad.ramiz.confess.data.model.BurstPage;
import in.mohammad.ramiz.confess.data.model.BookDownload;
import in.mohammad.ramiz.confess.data.model.BookPage;
import in.mohammad.ramiz.confess.data.model.BookRequest;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.ChapterRead;
import in.mohammad.ramiz.confess.data.model.ChapterRequest;
import in.mohammad.ramiz.confess.data.model.ChangePasswordRequest;
import in.mohammad.ramiz.confess.data.model.Comment;
import in.mohammad.ramiz.confess.data.model.CommentPage;
import in.mohammad.ramiz.confess.data.model.CreatePostRequest;
import in.mohammad.ramiz.confess.data.model.CreateStoryRequest;
import in.mohammad.ramiz.confess.data.model.EnabledRequest;
import in.mohammad.ramiz.confess.data.model.FeatureRequest;
import in.mohammad.ramiz.confess.data.model.FollowState;
import in.mohammad.ramiz.confess.data.model.GoogleTokenRequest;
import in.mohammad.ramiz.confess.data.model.IntegrityNonce;
import in.mohammad.ramiz.confess.data.model.LikeRequest;
import in.mohammad.ramiz.confess.data.model.VoteRequest;
import in.mohammad.ramiz.confess.data.model.LikeState;
import in.mohammad.ramiz.confess.data.model.LikerPage;
import in.mohammad.ramiz.confess.data.model.MarkReadRequest;
import in.mohammad.ramiz.confess.data.model.MatchResult;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.NotificationPage;
import in.mohammad.ramiz.confess.data.model.NotificationPrefs;
import in.mohammad.ramiz.confess.data.model.PasswordRequest;
import in.mohammad.ramiz.confess.data.model.PersonPage;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.PostPage;
import in.mohammad.ramiz.confess.data.model.PublicProfile;
import in.mohammad.ramiz.confess.data.model.PushTokenRequest;
import in.mohammad.ramiz.confess.data.model.RefreshRequest;
import in.mohammad.ramiz.confess.data.model.RegisterRequest;
import in.mohammad.ramiz.confess.data.model.ReportRequest;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.data.model.StoryTray;
import in.mohammad.ramiz.confess.data.model.StoryViewers;
import in.mohammad.ramiz.confess.data.model.TextRequest;
import in.mohammad.ramiz.confess.data.model.UnreadCount;
import in.mohammad.ramiz.confess.data.model.UserSearchResult;
import in.mohammad.ramiz.confess.data.session.SessionSnapshot;
import okhttp3.MultipartBody;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.Multipart;
import retrofit2.http.PATCH;
import retrofit2.http.PUT;
import retrofit2.http.Part;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;
import retrofit2.http.Tag;

/**
 * Confess API v2 (server 3.x). Mirrors API_V2.md in the server repo one-to-one.
 * Response types are the INNER "data" object — EnvelopeConverterFactory unwraps it.
 * The x-api-key and Bearer headers are added by ApiClient's interceptors.
 * Sensitive actions take X-Integrity-* headers (a Play Integrity step-up; null = omitted).
 */
public interface ConfessApi {

    // ── System ────────────────────────────────────────────────────────────
    /** Postgres + Redis reachable. No auth. */
    @GET("ready")
    Call<JsonObject> ready();

    // ── Auth & onboarding ─────────────────────────────────────────────────
    @POST("api/v2/auth/login")
    Call<AuthResponse> login(@Body GoogleTokenRequest body);

    @POST("api/v2/auth/register")
    Call<AuthResponse> register(@Body RegisterRequest body);

    /** Single-use nonce for a Play Integrity request (API key only). */
    @POST("api/v2/auth/integrity-nonce")
    Call<IntegrityNonce> integrityNonce();

    /** Rotate the refresh token. Use ApiClient.authApi() (no auth interceptor). */
    @POST("api/v2/auth/refresh")
    Call<AuthResponse> refresh(@Body RefreshRequest body);

    /** Revoke this device's session. Credentials passed explicitly: sign-out clears them first. */
    @POST("api/v2/auth/logout")
    Call<JsonObject> logout(@Header("Authorization") String bearer, @Tag SessionSnapshot session);

    @POST("api/v2/auth/forgot-password")
    Call<JsonObject> forgotPassword();

    @GET("api/v2/users/alias-available")
    Call<AliasAvailability> aliasAvailable(@Query("alias") String alias);

    // ── Me / settings ─────────────────────────────────────────────────────
    @GET("api/v2/users/me")
    Call<Me> me();

    /** My confessions per day for the Me page graph (1–53 weeks) + my streak. */
    @GET("api/v2/users/me/graph")
    Call<in.mohammad.ramiz.confess.data.model.ConfessionGraph> confessionGraph(@Query("weeks") int weeks);

    @POST("api/v2/users/me/graph")
    Call<JsonObject> updateGraph(@Body in.mohammad.ramiz.confess.data.model.GraphStyleRequest body);

    /** Someone's confession graph — {hidden: true} when they keep it to themselves. */
    @GET("api/v2/users/{alias}/graph")
    Call<in.mohammad.ramiz.confess.data.model.ConfessionGraph> userGraph(@Path("alias") String alias,
                                                                        @Query("weeks") int weeks);

    // ── Confess Map (server 4.8) ──────────────────────────────────────────
    @GET("api/v2/map/settings")
    Call<in.mohammad.ramiz.confess.data.model.MapModels.Settings> mapSettings();

    @POST("api/v2/map/settings")
    Call<in.mohammad.ramiz.confess.data.model.MapModels.Settings> saveMapSettings(
            @Body in.mohammad.ramiz.confess.data.model.MapModels.SettingsRequest body);

    @POST("api/v2/map/location")
    Call<in.mohammad.ramiz.confess.data.model.MapModels.Settings> mapLocation(
            @Body in.mohammad.ramiz.confess.data.model.MapModels.LocationRequest body);

    @GET("api/v2/invites/me")
    Call<in.mohammad.ramiz.confess.data.model.InviteInfo> myInvites();

    @GET("api/v2/map/friends")
    Call<in.mohammad.ramiz.confess.data.model.MapModels.Friends> mapFriends();

    @GET("api/v2/map/area")
    Call<in.mohammad.ramiz.confess.data.model.MapModels.AreaPosts> mapArea(
            @Query("lat") double lat, @Query("lng") double lng, @Query("km") double km);

    @GET("api/v2/map/view")
    Call<in.mohammad.ramiz.confess.data.model.MapModels.View> mapView(
            @Query("minLat") double minLat, @Query("minLng") double minLng,
            @Query("maxLat") double maxLat, @Query("maxLng") double maxLng, @Query("zoom") double zoom);

    /** Date of birth (once, 18+) and phone (optional) → my profile. */
    @POST("api/v2/users/me/details")
    Call<Me> saveDetails(@Body in.mohammad.ramiz.confess.data.model.DetailsRequest body);

    @POST("api/v2/users/me/about")
    Call<JsonObject> updateAbout(@Body AboutRequest body);

    /** Profile photo (JPEG bytes, already shrunk on the phone). Use ApiClient.uploads(). */
    @Multipart
    @POST("api/v2/users/me/avatar/upload")
    Call<JsonObject> uploadAvatar(@Part MultipartBody.Part file);

    @POST("api/v2/users/me/avatar")
    Call<JsonObject> updateAvatar(@Body AvatarRequest body);

    @POST("api/v2/users/me/banner")
    Call<JsonObject> updateBanner(@Body BannerRequest body);

    /** Scanned Conmoji face numbers (JSON). */
    @POST("api/v2/users/me/conmoji")
    Call<JsonObject> updateConmoji(@Body in.mohammad.ramiz.confess.data.model.ConmojiRequest body);

    @POST("api/v2/users/me/password/verify")
    Call<MatchResult> verifyPassword(@Body PasswordRequest body);

    @POST("api/v2/users/me/password/set")
    Call<JsonObject> setPassword(@Body PasswordRequest body,
                                 @Header("X-Integrity-Token") @Nullable String integrityToken, @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    @POST("api/v2/users/me/password/change")
    Call<JsonObject> changePassword(@Body ChangePasswordRequest body,
                                    @Header("X-Integrity-Token") @Nullable String integrityToken, @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    @POST("api/v2/users/me/password/remove")
    Call<JsonObject> removePassword(@Body PasswordRequest body,
                                    @Header("X-Integrity-Token") @Nullable String integrityToken, @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    // ── Mentions ──────────────────────────────────────────────────────────

    /** Who to offer after "@": people I follow whose alias starts with q. {users: [{alias, about, avatar}]} */
    @GET("api/v2/users/me/mention-suggestions")
    Call<JsonObject> mentionSuggestions(@Query("q") String q, @Query("limit") int limit);

    // ── Signed-in devices · master device (Settings → Devices) ───────────

    @GET("api/v2/users/me/sessions")
    Call<JsonObject> sessions();

    /** {action} → {nonce, sessionId, expiresIn}. */
    @POST("api/v2/users/me/sessions/master/challenge")
    Call<JsonObject> masterChallenge(@Body JsonObject body);

    /** {proof, publicKey?}: become master, or (already master) register a new key. */
    @POST("api/v2/users/me/sessions/master")
    Call<JsonObject> claimMaster(@Body JsonObject body);

    @POST("api/v2/users/me/sessions/master/release")
    Call<JsonObject> releaseMaster(@Body JsonObject body);

    /** The master's way to sign out another device ({proof}). */
    @POST("api/v2/users/me/sessions/{id}/sign-out")
    Call<JsonObject> signOutDevice(@Path("id") String sessionId, @Body JsonObject body);

    /** While there's no master (or for this device itself). */
    @DELETE("api/v2/users/me/sessions/{id}")
    Call<JsonObject> deleteSession(@Path("id") String sessionId);

    /** {proof?} — needs proof once there's a master. */
    @POST("api/v2/users/me/sessions/revoke-others")
    Call<JsonObject> signOutOthers(@Body JsonObject body);

    @POST("api/v2/users/me/biometric")
    Call<JsonObject> setBiometric(@Body EnabledRequest body,
                                  @Header("X-Integrity-Token") @Nullable String integrityToken, @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    @DELETE("api/v2/users/me")
    Call<JsonObject> deleteAccount(@Header("X-Integrity-Token") @Nullable String integrityToken, @Header("X-Integrity-Nonce") @Nullable String integrityNonce);

    // ── People ────────────────────────────────────────────────────────────
    @GET("api/v2/users/search")
    Call<UserSearchResult> searchUsers(@Query("q") String query, @Query("limit") @Nullable Integer limit);

    /** One search for everything (server 4.6): type top · people · confessions · books · topics. */
    @GET("api/v2/search")
    Call<in.mohammad.ramiz.confess.data.model.SearchResult> search(@Query("q") String query, @Query("type") String type,
                                                                   @Query("mood") @Nullable String mood,
                                                                   @Query("letters") @Nullable Boolean letters,
                                                                   @Query("cursor") @Nullable String cursor,
                                                                   @Query("limit") @Nullable Integer limit);

    @GET("api/v2/users/{alias}")
    Call<PublicProfile> profile(@Path("alias") String alias);

    @POST("api/v2/users/{alias}/follow")
    Call<FollowState> follow(@Path("alias") String alias);

    @DELETE("api/v2/users/{alias}/follow")
    Call<FollowState> unfollow(@Path("alias") String alias);

    @POST("api/v2/users/{alias}/report")
    Call<JsonObject> reportUser(@Path("alias") String alias, @Body ReportRequest body);

    @POST("api/v2/users/{alias}/block")
    Call<JsonObject> block(@Path("alias") String alias);

    @DELETE("api/v2/users/{alias}/block")
    Call<JsonObject> unblock(@Path("alias") String alias);

    /** People I blocked: users = [{alias, avatar, blockedAt}] (read as Person). */
    @GET("api/v2/users/me/blocked")
    Call<PersonPage> blocked(@Query("cursor") @Nullable String cursor);

    @GET("api/v2/users/me/followers")
    Call<PersonPage> followers(@Query("cursor") @Nullable String cursor);

    @GET("api/v2/users/me/following")
    Call<PersonPage> following(@Query("cursor") @Nullable String cursor);

    /** Partial: only non-null switches change. Returns all six. */
    @POST("api/v2/users/me/notifications")
    Call<NotificationPrefs> setNotificationPrefs(@Body NotificationPrefs body);

    @GET("api/v2/users/{alias}/posts")
    Call<PostPage> postsByAlias(@Path("alias") String alias,
                                @Query("cursor") @Nullable String cursor,
                                @Query("limit") @Nullable Integer limit);

    // ── Confessions ───────────────────────────────────────────────────────
    @POST("api/v2/posts")
    Call<Post> createPost(@Body CreatePostRequest body);

    @POST("api/v2/posts/{postId}/vote")
    Call<Post> vote(@Path("postId") String postId, @Body VoteRequest body);

    /** sort: "latest" | "top" (most felt, last 7 days) · scope: "all" | "following". */
    /** bursts=true: one card per burst (its newest, with {@code burst: {id, count}}) · mood: only these; null = every one. */
    @GET("api/v2/posts/feed")
    Call<PostPage> feed(@Query("sort") String sort,
                        @Query("scope") String scope,
                        @Query("cursor") @Nullable String cursor,
                        @Query("limit") @Nullable Integer limit,
                        @Query("bursts") @Nullable Boolean bursts,
                        @Query("mood") @Nullable String mood);

    /** One burst, oldest first, a set at a time (the slider / the burst reader). */
    @GET("api/v2/posts/bursts/{id}")
    Call<BurstPage> burst(@Path("id") String burstId,
                          @Query("scope") String scope,
                          @Query("cursor") @Nullable String cursor,
                          @Query("limit") int limit);

    @GET("api/v2/posts/mine")
    Call<PostPage> myPosts(@Query("cursor") @Nullable String cursor,
                           @Query("limit") @Nullable Integer limit);

    /** A confession's translation into lang (everyone's, else this reader's own phone's); translation null if none. */
    @GET("api/v2/posts/{postId}/translation")
    Call<in.mohammad.ramiz.confess.data.model.PostTranslation> postTranslation(
            @Path("postId") String postId, @Query("lang") String lang);

    /** Share this phone's translation (ML Kit) of a confession. */
    @PUT("api/v2/posts/{postId}/translation")
    Call<in.mohammad.ramiz.confess.data.model.PostTranslation> sharePostTranslation(
            @Path("postId") String postId, @Body in.mohammad.ramiz.confess.data.model.PostTranslation.Request body);

    @GET("api/v2/posts/{postId}")
    Call<Post> post(@Path("postId") String postId);

    @DELETE("api/v2/posts/{postId}")
    Call<JsonObject> deletePost(@Path("postId") String postId);

    @POST("api/v2/posts/{postId}/like")
    Call<LikeState> like(@Path("postId") String postId, @Body LikeRequest body);

    @DELETE("api/v2/posts/{postId}/like")
    Call<LikeState> unlike(@Path("postId") String postId);

    @GET("api/v2/posts/{postId}/likes")
    Call<LikerPage> likers(@Path("postId") String postId, @Query("cursor") @Nullable String cursor);

    @POST("api/v2/posts/{postId}/report")
    Call<JsonObject> report(@Path("postId") String postId, @Body ReportRequest body);

    // ── Responses ─────────────────────────────────────────────────────────
    @GET("api/v2/posts/{postId}/comments")
    Call<CommentPage> comments(@Path("postId") String postId,
                               @Query("cursor") @Nullable String cursor,
                               @Query("limit") @Nullable Integer limit);

    @POST("api/v2/posts/{postId}/comments")
    Call<Comment> addComment(@Path("postId") String postId, @Body in.mohammad.ramiz.confess.data.model.CommentRequest body);

    @POST("api/v2/comments/{commentId}/report")
    Call<JsonObject> reportComment(@Path("commentId") String commentId, @Body ReportRequest body);

    @DELETE("api/v2/comments/{commentId}")
    Call<JsonObject> deleteComment(@Path("commentId") String commentId);

    // ── Journey (4 weeks of daily tasks, points) ──────────────────────────
    @GET("api/v2/journey")
    Call<in.mohammad.ramiz.confess.data.model.Journey> journey();

    // ── Stories ───────────────────────────────────────────────────────────
    @GET("api/v2/stories")
    Call<StoryTray> storyTray();

    @POST("api/v2/stories")
    Call<Story> createStory(@Body CreateStoryRequest body);

    @POST("api/v2/stories/{id}/view")
    Call<JsonObject> viewStory(@Path("id") String id);

    @DELETE("api/v2/stories/{id}")
    Call<JsonObject> deleteStory(@Path("id") String id);

    @GET("api/v2/stories/{id}/viewers")
    Call<StoryViewers> storyViewers(@Path("id") String id, @Query("cursor") @Nullable String cursor);

    @POST("api/v2/stories/{id}/react")
    Call<JsonObject> reactStory(@Path("id") String id, @Body LikeRequest body);

    @DELETE("api/v2/stories/{id}/react")
    Call<JsonObject> unreactStory(@Path("id") String id);

    @POST("api/v2/stories/{id}/report")
    Call<JsonObject> reportStory(@Path("id") String id, @Body ReportRequest body);

    // Story editor (server 4.12): edit · stickers · one person / a chain · close friends · highlights
    @retrofit2.http.PATCH("api/v2/stories/{id}")
    Call<Story> editStory(@Path("id") String id, @Body CreateStoryRequest.Edit body);

    @POST("api/v2/stories/{id}/respond")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.Answered> respondStory(
            @Path("id") String id, @Body CreateStoryRequest.Respond body);

    @DELETE("api/v2/stories/{id}/respond")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.Answered> unrespondStory(
            @Path("id") String id, @Query("kind") String kind);

    @GET("api/v2/stories/{id}/responses")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.Responses> storyResponses(
            @Path("id") String id, @Query("kind") String kind, @Query("cursor") @Nullable String cursor);

    @DELETE("api/v2/stories/{id}/answers/{answerId}")
    Call<JsonObject> deleteStoryAnswer(@Path("id") String id, @Path("answerId") String answerId);

    @GET("api/v2/stories/of/{alias}")
    Call<StoryTray> storiesOf(@Path("alias") String alias);

    @GET("api/v2/stories/chains/{id}")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.Chain> storyChain(@Path("id") String id);

    @GET("api/v2/stories/close-friends")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.CloseFriends> closeFriends();

    @retrofit2.http.PUT("api/v2/stories/close-friends/{alias}")
    Call<JsonObject> addCloseFriend(@Path("alias") String alias);

    @DELETE("api/v2/stories/close-friends/{alias}")
    Call<JsonObject> removeCloseFriend(@Path("alias") String alias);

    @GET("api/v2/highlights/of/{alias}")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.Highlights> highlightsOf(@Path("alias") String alias);

    @GET("api/v2/highlights/{id}")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.HighlightDetail> highlight(@Path("id") String id);

    @POST("api/v2/highlights")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.Highlight> createHighlight(
            @Body in.mohammad.ramiz.confess.data.model.StoryExtras.HighlightCreate body);

    @POST("api/v2/highlights/{id}/items")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.HighlightAdded> addToHighlight(
            @Path("id") String id, @Body in.mohammad.ramiz.confess.data.model.StoryExtras.HighlightAdd body);

    @retrofit2.http.PATCH("api/v2/highlights/{id}")
    Call<JsonObject> renameHighlight(@Path("id") String id,
                                     @Body in.mohammad.ramiz.confess.data.model.StoryExtras.HighlightRename body);

    @DELETE("api/v2/highlights/{id}")
    Call<JsonObject> deleteHighlight(@Path("id") String id);

    @DELETE("api/v2/highlights/{id}/items/{itemId}")
    Call<in.mohammad.ramiz.confess.data.model.StoryExtras.HighlightRemoved> removeFromHighlight(
            @Path("id") String id, @Path("itemId") String itemId);

    @POST("api/v2/highlights/items/{itemId}/report")
    Call<JsonObject> reportHighlightItem(@Path("itemId") String itemId, @Body ReportRequest body);

    // ── Groups in Whispers ────────────────────────────────────────────────
    @GET("api/v2/groups")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Cards> groups();

    @POST("api/v2/groups")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Whole> startGroup(@Body in.mohammad.ramiz.confess.data.model.Groups.Start body);

    @GET("api/v2/groups/names")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Names> groupNames(@Query("code") String code);

    @GET("api/v2/groups/find")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Cards> findGroups(@Query("mood") String mood);

    @GET("api/v2/groups/told")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Cards> toldGroups();

    @GET("api/v2/groups/code/{code}")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Card> groupByCode(@Path("code") String code);

    @GET("api/v2/groups/{id}")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Whole> group(@Path("id") String id);

    /** {open?, hours?}: only whoever looks after it. */
    @PATCH("api/v2/groups/{id}")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Whole> changeGroup(@Path("id") String id, @Body JsonObject body);

    @DELETE("api/v2/groups/{id}")
    Call<JsonObject> endGroup(@Path("id") String id);

    @POST("api/v2/groups/{id}/join")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Whole> joinGroup(@Path("id") String id, @Body in.mohammad.ramiz.confess.data.model.Groups.AsWhom body);

    @POST("api/v2/groups/{id}/leave")
    Call<JsonObject> leaveGroup(@Path("id") String id);

    @POST("api/v2/groups/{id}/tell")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Whole> tellFeed(@Path("id") String id);

    @PUT("api/v2/groups/{id}/notify")
    Call<JsonObject> notifyGroup(@Path("id") String id, @Body JsonObject body);

    @POST("api/v2/groups/{id}/ws-ticket")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Ticket> groupTicket(@Path("id") String id);

    @GET("api/v2/groups/{id}/messages")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Page> groupMessages(@Path("id") String id, @Query("before") Long before);

    @POST("api/v2/groups/{id}/messages")
    Call<in.mohammad.ramiz.confess.data.model.Groups.Sent> sayInGroup(@Path("id") String id, @Body in.mohammad.ramiz.confess.data.model.Groups.Say body);

    @DELETE("api/v2/groups/{id}/messages/{message}")
    Call<JsonObject> unsayInGroup(@Path("id") String id, @Path("message") String message);

    @PUT("api/v2/groups/{id}/messages/{message}/heart")
    Call<JsonObject> heartInGroup(@Path("id") String id, @Path("message") String message, @Body JsonObject body);

    @DELETE("api/v2/groups/{id}/messages/{message}/heart")
    Call<JsonObject> unheartInGroup(@Path("id") String id, @Path("message") String message);

    @POST("api/v2/groups/{id}/members/{member}/hide")
    Call<JsonObject> hideInGroup(@Path("id") String id, @Path("member") String member);

    @DELETE("api/v2/groups/{id}/members/{member}/hide")
    Call<JsonObject> unhideInGroup(@Path("id") String id, @Path("member") String member);

    @DELETE("api/v2/groups/{id}/members/{member}")
    Call<JsonObject> takeOutOfGroup(@Path("id") String id, @Path("member") String member);

    @POST("api/v2/groups/{id}/report")
    Call<JsonObject> reportGroup(@Path("id") String id, @Body in.mohammad.ramiz.confess.data.model.Groups.Report body);

    // ── Voice confessions ─────────────────────────────────────────────────
    @POST("api/v2/posts/voice/agree")
    Call<JsonObject> agreeVoice(@Body JsonObject body);

    @Multipart
    @POST("api/v2/posts/voice")
    Call<Post> createVoice(@Part("payload") okhttp3.RequestBody payload, @Part MultipartBody.Part file);

    /** The recording itself. */
    @GET("api/v2/posts/{postId}/voice")
    Call<okhttp3.ResponseBody> voice(@Path("postId") String postId);

    // ── Sealed letters, letters to a stranger, what happened next, me too ──
    @GET("api/v2/sealed")
    Call<in.mohammad.ramiz.confess.data.model.Letters.SealedList> sealed();

    @POST("api/v2/sealed")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Sealed> seal(@Body in.mohammad.ramiz.confess.data.model.Letters.Seal body);

    @DELETE("api/v2/sealed/{id}")
    Call<JsonObject> throwSealed(@Path("id") String id);

    @GET("api/v2/strangers")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Box> strangers();

    @PUT("api/v2/strangers")
    Call<JsonObject> takePart(@Body JsonObject body);

    @POST("api/v2/strangers")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Stranger> toStranger(@Body in.mohammad.ramiz.confess.data.model.TextRequest body);

    @POST("api/v2/strangers/{id}/open")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Stranger> openStranger(@Path("id") String id);

    @POST("api/v2/strangers/{id}/answer")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Stranger> answerStranger(@Path("id") String id,
                                                                               @Body in.mohammad.ramiz.confess.data.model.TextRequest body);

    @POST("api/v2/strangers/{id}/report")
    Call<JsonObject> reportStranger(@Path("id") String id, @Body ReportRequest body);

    /** never: and nothing from this person again. */
    @DELETE("api/v2/strangers/{id}")
    Call<JsonObject> putStrangerAway(@Path("id") String id, @Query("never") boolean never);

    @GET("api/v2/posts/{postId}/updates")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Updates> updates(@Path("postId") String postId);

    @POST("api/v2/posts/{postId}/updates")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Update> addUpdate(@Path("postId") String postId,
                                                                       @Body in.mohammad.ramiz.confess.data.model.TextRequest body);

    @DELETE("api/v2/posts/{postId}/updates/{id}")
    Call<JsonObject> removeUpdate(@Path("postId") String postId, @Path("id") String id);

    @GET("api/v2/posts/{postId}/echoes")
    Call<in.mohammad.ramiz.confess.data.model.Letters.Echoes> echoes(@Path("postId") String postId, @Query("limit") int limit);

    @POST("api/v2/posts/{postId}/echoes")
    Call<Comment> addEcho(@Path("postId") String postId, @Body in.mohammad.ramiz.confess.data.model.TextRequest body);

    // ── Notifications ─────────────────────────────────────────────────────
    @GET("api/v2/notifications")
    Call<NotificationPage> notifications(@Query("scope") String scope,
                                         @Query("cursor") @Nullable String cursor,
                                         @Query("limit") @Nullable Integer limit,
                                         @Query("include") @Nullable String include,
                                         @Query("answers") boolean answers,
                                         @Query("more") boolean more);

    @GET("api/v2/notifications/unread-count")
    Call<UnreadCount> unreadCount(@Query("include") @Nullable String include, @Query("answers") boolean answers,
                                  @Query("more") boolean more);

    @POST("api/v2/notifications/read")
    Call<JsonObject> markRead(@Body MarkReadRequest body);

    // ── Push ──────────────────────────────────────────────────────────────
    @POST("api/v2/push/token")
    Call<JsonObject> registerPushToken(@Body PushTokenRequest body);

    /** Auth passed explicitly: sign-out clears the session before this request runs. */
    @POST("api/v2/push/token/remove")
    Call<JsonObject> removePushToken(@Header("Authorization") String bearer, @Body PushTokenRequest body,
                                     @Tag SessionSnapshot session);

    @POST("api/v2/push/enabled")
    Call<JsonObject> setPushEnabled(@Body EnabledRequest body);

    // ── Feedback ──────────────────────────────────────────────────────────
    /** An idea or a bug report: `payload` (JSON) + up to 3 JPEG `files`. Use ApiClient.uploads(). */
    @Multipart
    @POST("api/v2/feedback/submit")
    Call<JsonObject> submitFeedback(@Part("payload") okhttp3.RequestBody payload, @Part java.util.List<MultipartBody.Part> files);

    @POST("api/v2/feedback/feature")
    Call<JsonObject> requestFeature(@Body FeatureRequest body);

    // ── Books (server 3.6) ────────────────────────────────────────────────
    /** Impressions (server 4.22): these were on my screen. {posts: [id], books: [id]}, at most 100 each (core/Seen). */
    @POST("api/v2/seen")
    Call<JsonObject> seen(@Body JsonObject body);

    /** tab: updated · new · following; alias = one writer's books. */
    @GET("api/v2/books")
    Call<BookPage> books(@Query("tab") String tab, @Query("alias") @Nullable String alias,
                         @Query("cursor") @Nullable String cursor, @Query("limit") @Nullable Integer limit);

    @GET("api/v2/books/mine")
    Call<BookPage> myBooks();

    @POST("api/v2/books")
    Call<BookDetail> createBook(@Body BookRequest body);

    @GET("api/v2/books/{id}")
    Call<BookDetail> book(@Path("id") String bookId);

    @PATCH("api/v2/books/{id}")
    Call<BookDetail> updateBook(@Path("id") String bookId, @Body BookRequest body);

    @DELETE("api/v2/books/{id}")
    Call<JsonObject> deleteBook(@Path("id") String bookId);

    @POST("api/v2/books/{id}/chapters")
    Call<BookDetail> addChapters(@Path("id") String bookId, @Body ChapterRequest.Batch body);

    @PATCH("api/v2/books/{id}/chapters/{no}")
    Call<BookDetail> updateChapter(@Path("id") String bookId, @Path("no") int chapterNo, @Body ChapterRequest body);

    @DELETE("api/v2/books/{id}/chapters/{no}")
    Call<BookDetail> deleteChapter(@Path("id") String bookId, @Path("no") int chapterNo);

    @PUT("api/v2/books/{id}/order")
    Call<BookDetail> reorderChapters(@Path("id") String bookId, @Body ChapterRequest.Order body);

    /** Also remembers my furthest chapter on the server. */
    @GET("api/v2/books/{id}/chapters/{no}")
    Call<ChapterRead> chapter(@Path("id") String bookId, @Path("no") int chapterNo);

    /** Every released chapter in full, in one answer: the book is kept on the phone once I start reading it. */
    @GET("api/v2/books/{id}/download")
    Call<BookDownload> downloadBook(@Path("id") String bookId);

    /** Reading ahead: the same chapter, but the server doesn't count it as reached. */
    @GET("api/v2/books/{id}/chapters/{no}?peek=true")
    Call<ChapterRead> peekChapter(@Path("id") String bookId, @Path("no") int chapterNo);

    @POST("api/v2/books/{id}/follow")
    Call<Book> followBook(@Path("id") String bookId);

    @DELETE("api/v2/books/{id}/follow")
    Call<Book> unfollowBook(@Path("id") String bookId);

    @POST("api/v2/books/{id}/report")
    Call<JsonObject> reportBook(@Path("id") String bookId, @Body ReportRequest body);
}
