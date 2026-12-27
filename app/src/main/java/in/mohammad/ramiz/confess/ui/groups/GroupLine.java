package in.mohammad.ramiz.confess.ui.groups;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * The live line of one group while its page is open: something is new, somebody writes, it's over. It opens with a
 * one-time ticket and comes back by itself. As long as it isn't there, the page is told to ask every few seconds.
 */
final class GroupLine {

    interface Listener {
        void somethingNew();

        void writes(@NonNull String member);

        /** The group ended, or I was taken out. */
        void over();
    }

    private static final long ASK_MS = 6000;

    private final String group, me;
    private final Listener l;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean wanted, live;
    @Nullable private WebSocket ws;
    private long pause = 2000, typedAt;
    private final Runnable ask = new Runnable() {
        @Override public void run() {
            if (!wanted || live) return;
            l.somethingNew();
            main.postDelayed(this, ASK_MS);
        }
    };

    GroupLine(@NonNull String group, @NonNull String me, @NonNull Listener l) {
        this.group = group;
        this.me = me;
        this.l = l;
    }

    void open() {
        if (wanted) return;
        wanted = true;
        pause = 2000;
        connect();
        main.postDelayed(ask, ASK_MS);
    }

    void close() {
        wanted = live = false;
        main.removeCallbacksAndMessages(null);
        WebSocket w = ws;
        ws = null;
        if (w != null) w.close(1000, "bye");
    }

    /** At most every three seconds. */
    void typing() {
        long now = System.currentTimeMillis();
        if (ws == null || now - typedAt < 3000) return;
        typedAt = now;
        ws.send("{\"t\":\"typing\"}");
    }

    private void connect() {
        if (!wanted || ws != null) return;
        new GroupsRepository().ticket(group, new ApiCallback<Groups.Ticket>() {
            @Override public void onSuccess(Groups.Ticket t) {
                HttpUrl base = HttpUrl.parse(ApiClient.baseUrl());
                if (!wanted || ws != null || base == null) return;
                ws = ApiClient.socketClient().newWebSocket(new Request.Builder().url(base.newBuilder()
                        .encodedPath(t.path == null ? "/api/v2/groups/ws" : t.path).addQueryParameter("ticket", t.ticket).build()).build(), ears);
            }
            @Override public void onError(ApiException e) { later(); }
        });
    }

    private void later() {
        if (!wanted) return;
        main.postDelayed(this::connect, pause);
        pause = Math.min(30_000, pause * 2);
    }

    private void gone(@NonNull WebSocket w, int code) {
        main.post(() -> {
            if (ws != w) return;
            ws = null;
            live = false;
            if (code == 4403 || !wanted) return;                 // over: l.over() has been told
            main.removeCallbacks(ask);
            main.postDelayed(ask, 1000);
            later();
        });
    }

    private final WebSocketListener ears = new WebSocketListener() {
        @Override public void onOpen(@NonNull WebSocket w, @NonNull Response r) {
            main.post(() -> {
                if (ws != w) return;
                live = true;
                pause = 2000;
                l.somethingNew();                                // whatever came in between
            });
        }

        @Override public void onMessage(@NonNull WebSocket w, @NonNull String text) {
            JsonObject o;
            try {
                o = JsonParser.parseString(text).getAsJsonObject();
            } catch (RuntimeException e) {
                return;
            }
            String t = o.has("t") ? o.get("t").getAsString() : "", m = o.has("m") ? o.get("m").getAsString() : "";
            main.post(() -> {
                if (ws != w) return;
                if ("ended".equals(t) || "out".equals(t) && me.equals(m)) l.over();
                else if ("new".equals(t) || "out".equals(t)) l.somethingNew();
                else if ("typing".equals(t) && !me.equals(m)) l.writes(m);
            });
        }

        @Override public void onClosing(@NonNull WebSocket w, int code, @NonNull String reason) {
            w.close(1000, null);
            gone(w, code);
        }

        @Override public void onClosed(@NonNull WebSocket w, int code, @NonNull String reason) { gone(w, code); }

        @Override public void onFailure(@NonNull WebSocket w, @NonNull Throwable t, @Nullable Response r) { gone(w, 0); }
    };
}
