package in.mohammad.ramiz.confess.data.api;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.core.Analytics;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;

/**
 * Turns successful API calls into Google Analytics events (see core/Analytics), so no screen has
 * to remember to log anything. Only the action and a few fixed labels are sent — never text,
 * aliases, ids from the URL, search words or locations. Failed calls (non-2xx, no network) log nothing.
 */
public final class AnalyticsInterceptor implements Interceptor {

    private static final String V2 = "/api/v2/";
    private static final long MAX_BODY = 64 * 1024;

    private static final Pattern POST_ACTION = Pattern.compile("posts/[^/]+/(comments|like|vote|report)");
    private static final Pattern STORY_ACTION = Pattern.compile("stories/[^/]+/(react|report)");
    private static final Pattern USER_ACTION = Pattern.compile("users/(?!me/)[^/]+/(follow|block|report)");
    private static final Pattern BOOK_ACTION = Pattern.compile("books/[^/]+/(chapters|follow|report)");
    private static final Pattern COMMENT_REPORT = Pattern.compile("comments/[^/]+/report");
    private static final Pattern DM_REQUEST = Pattern.compile("dm/conversations/[^/]+/(accept|decline)");

    @NonNull
    @Override
    public Response intercept(@NonNull Chain chain) throws IOException {
        Request req = chain.request();
        Response res = chain.proceed(req);
        if (!res.isSuccessful()) return res;
        try {
            log(req);
        } catch (RuntimeException ignored) { }                // analytics must never break a call
        return res;
    }

    private static void log(@NonNull Request req) {
        String path = req.url().encodedPath();
        int at = path.indexOf(V2);
        if (at < 0) return;
        String p = path.substring(at + V2.length());
        String m = req.method();

        if ("DELETE".equals(m)) {
            if (p.equals("users/me")) Analytics.event("account_delete");
            else if (p.matches("posts/[^/]+/like")) Analytics.event("react_remove");
            return;
        }
        if (!"POST".equals(m)) return;

        switch (p) {
            case "auth/register": Analytics.event(FirebaseAnalytics.Event.SIGN_UP, method()); return;
            case "auth/login": Analytics.event(FirebaseAnalytics.Event.LOGIN, method()); return;
            case "posts": confession(body(req)); return;
            case "stories": Analytics.event("story_post"); return;
            case "books": Analytics.event("book_create"); return;
            case "dm/conversations": Analytics.event("whisper_start"); return;
            case "dm/messages": {
                JsonObject b = body(req);
                if (b == null || !bool(b, "silent")) Analytics.event("whisper_send");   // not receipts / control
                return;
            }
            case "map/settings": mapSettings(body(req)); return;
            case "feedback/feature": Analytics.event("feature_request"); return;
            case "feedback/submit": Analytics.event("bug_report"); return;
            case "letty/installed": Analytics.event("letty_install"); return;
            case "letty/removed": Analytics.event("letty_remove"); return;
            case "users/me/password/set": Analytics.event("password_lock_on"); return;
            case "users/me/password/remove": Analytics.event("password_lock_off"); return;
            case "users/me/avatar": Analytics.event("avatar_change"); return;
            case "users/me/banner": Analytics.event("banner_change"); return;
            default: break;
        }

        java.util.regex.Matcher x;
        if ((x = POST_ACTION.matcher(p)).matches()) {
            switch (x.group(1)) {
                case "comments": Analytics.event("response_post"); break;
                case "vote": Analytics.event("poll_vote"); break;
                case "report": report("confession"); break;
                default: {                                    // like: which reaction
                    JsonObject b = body(req);
                    Analytics.event("react", label("reaction", str(b, "reaction"), "felt"));
                }
            }
        } else if ((x = STORY_ACTION.matcher(p)).matches()) {
            if ("react".equals(x.group(1))) Analytics.event("story_react");
            else report("story");
        } else if ((x = USER_ACTION.matcher(p)).matches()) {
            if ("report".equals(x.group(1))) report("person");
            else Analytics.event(x.group(1));                 // follow · block
        } else if ((x = BOOK_ACTION.matcher(p)).matches()) {
            switch (x.group(1)) {
                case "chapters": Analytics.event("chapter_publish"); break;
                case "follow": Analytics.event("book_library_add"); break;
                default: report("book");
            }
        } else if (COMMENT_REPORT.matcher(p).matches()) {
            report("response");
        } else if ((x = DM_REQUEST.matcher(p)).matches()) {
            Analytics.event("whisper_request_" + x.group(1));
        }
    }

    /** Which kind of confession: text · poll · letter · gif, its mood, responses on/off. */
    private static void confession(@Nullable JsonObject b) {
        String kind = "text";
        if (has(b, "poll")) kind = "poll";
        else if (has(b, "gif")) kind = "gif";
        else if (has(b, "letterTo")) kind = "letter";
        Bundle params = label("kind", kind, "text");
        params.putString("mood", safe(str(b, "mood"), "none"));
        params.putString("responses", b != null && b.has("commentsEnabled") && !bool(b, "commentsEnabled") ? "off" : "on");
        Analytics.event("confession_post", params);
    }

    private static void mapSettings(@Nullable JsonObject b) {
        if (b == null) return;
        if (b.has("enabled") && !b.get("enabled").isJsonNull()) Analytics.event(bool(b, "enabled") ? "map_join" : "map_leave");
        if (b.has("ghost") && !b.get("ghost").isJsonNull()) Analytics.event(bool(b, "ghost") ? "map_ghost_on" : "map_ghost_off");
        if (b.has("audience") && !b.get("audience").isJsonNull()) {
            Analytics.event("map_audience", label("audience", str(b, "audience"), "everyone"));
        }
        if (b.has("mood") && !b.get("mood").isJsonNull()) {
            String mood = str(b, "mood");
            Analytics.event("map_mood", label("mood", mood == null || mood.isEmpty() ? "cleared" : mood, "cleared"));
        }
    }

    private static void report(@NonNull String target) {
        Analytics.event("report", label("target", target, target));
    }

    @NonNull
    private static Bundle method() {
        return label(FirebaseAnalytics.Param.METHOD, "google", "google");
    }

    /** A fixed label: short, lowercase, letters / digits / _ only (anything else → fallback). */
    @NonNull
    private static Bundle label(@NonNull String key, @Nullable String value, @NonNull String fallback) {
        Bundle b = new Bundle();
        b.putString(key, safe(value, fallback));
        return b;
    }

    @NonNull
    private static String safe(@Nullable String v, @NonNull String fallback) {
        if (v == null) return fallback;
        String s = v.trim().toLowerCase(java.util.Locale.ROOT);
        return s.matches("[a-z0-9_]{1,30}") ? s : fallback;
    }

    @Nullable
    private static JsonObject body(@NonNull Request req) {
        RequestBody rb = req.body();
        try {
            if (rb == null || rb.contentLength() > MAX_BODY || rb.isOneShot()) return null;
            Buffer buf = new Buffer();
            rb.writeTo(buf);
            JsonElement e = JsonParser.parseString(buf.readUtf8());
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean has(@Nullable JsonObject b, @NonNull String k) {
        return b != null && b.has(k) && !b.get(k).isJsonNull();
    }

    private static boolean bool(@Nullable JsonObject b, @NonNull String k) {
        try {
            return has(b, k) && b.get(k).getAsBoolean();
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Nullable
    private static String str(@Nullable JsonObject b, @NonNull String k) {
        try {
            return has(b, k) ? b.get(k).getAsString() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
