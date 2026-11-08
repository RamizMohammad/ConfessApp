package in.mohammad.ramiz.confess.data.dm;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.data.api.ApiClient;
import okhttp3.HttpUrl;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * The real-time line for messages, open while a message screen is showing (screens call
 * {@link #acquire} / {@link #release}). Closed apps get pushes instead.
 *
 * Opened with a one-time ticket (POST /dm/ws-ticket). Server → app: inbox (fetch now), typing,
 * conv (timer / accepted), devices, approved, prekeys, revoked. App → server: typing.
 * Reconnects with a growing pause (2 s → 30 s) while someone still holds it.
 */
public final class DmSocket {

    private static final String TAG = "DmSocket";

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final ExecutorService io = Executors.newSingleThreadExecutor(r -> new Thread(r, "dm-socket"));
    private static int holders;
    @Nullable private static WebSocket ws;
    private static boolean connecting;
    private static long backoffMs = 2000;
    @Nullable private static Context app;

    private DmSocket() { }

    public static synchronized void acquire(@NonNull Context ctx) {
        holders++;
        app = ctx.getApplicationContext();
        connect();
    }

    public static synchronized void release() {
        holders = Math.max(0, holders - 1);
        if (holders == 0) close();
    }

    /** Messages just became usable here: connect if a screen wants it. */
    static synchronized void wanted(@NonNull Context ctx) {
        app = ctx.getApplicationContext();
        if (holders > 0) connect();
    }

    static synchronized void stop() {
        close();
    }

    private static synchronized void close() {
        main.removeCallbacksAndMessages(null);
        WebSocket w = ws;
        ws = null;
        if (w != null) w.close(1000, "bye");
    }

    static synchronized void typing(@NonNull String conv, boolean on) {
        WebSocket w = ws;
        if (w == null) return;
        JsonObject o = new JsonObject();
        o.addProperty("t", "typing");
        o.addProperty("c", conv);
        o.addProperty("on", on);
        w.send(o.toString());
    }

    private static synchronized void connect() {
        if (ws != null || connecting || holders == 0 || app == null) return;
        if (DmEvents.currentSetup() != DmEvents.Setup.ACTIVE && DmEvents.currentSetup() != DmEvents.Setup.PENDING) return;
        connecting = true;
        io.execute(() -> {
            try {
                DmModels.Ticket t = DmEngine.call(ApiClient.dm().wsTicket());
                HttpUrl base = HttpUrl.parse(ApiClient.baseUrl());
                if (base == null) throw new IllegalStateException("no server url");
                HttpUrl url = base.newBuilder().encodedPath(t.path == null ? "/api/v2/dm/ws" : t.path)
                        .addQueryParameter("ticket", t.ticket).build();
                WebSocket w = ApiClient.socketClient().newWebSocket(new Request.Builder().url(url).build(), LISTENER);
                synchronized (DmSocket.class) {
                    connecting = false;
                    if (holders == 0) {
                        w.close(1000, "not needed");
                    } else {
                        ws = w;
                    }
                }
            } catch (Exception e) {
                synchronized (DmSocket.class) {
                    connecting = false;
                }
                retryLater();
            }
        });
    }

    private static void retryLater() {
        long wait;
        synchronized (DmSocket.class) {
            if (holders == 0) return;
            wait = backoffMs;
            backoffMs = Math.min(30_000, backoffMs * 2);
        }
        main.postDelayed(DmSocket::connect, wait);
    }

    private static final WebSocketListener LISTENER = new WebSocketListener() {
        @Override
        public void onOpen(@NonNull WebSocket webSocket, @NonNull Response response) {
            synchronized (DmSocket.class) {
                backoffMs = 2000;
            }
            Context c = app;
            if (c != null) DmEngine.get(c).syncNow();             // anything that came while we were away
        }

        @Override
        public void onMessage(@NonNull WebSocket webSocket, @NonNull String text) {
            Context c = app;
            if (c == null) return;
            JsonObject o;
            try {
                o = JsonParser.parseString(text).getAsJsonObject();
            } catch (Exception e) {
                return;
            }
            String t = o.has("t") ? o.get("t").getAsString() : "";
            DmEngine engine = DmEngine.get(c);
            switch (t) {
                case "inbox":
                    engine.syncNow();
                    break;
                case "typing":
                    if (o.has("c")) engine.onTyping(o.get("c").getAsString(), o.has("on") && o.get("on").getAsBoolean());
                    break;
                case "conv":
                    if (o.has("c")) engine.conversation(o.get("c").getAsString(), new DmEngine.Done<DmModels.Conv>() {
                        @Override public void ok(DmModels.Conv v) { DmEvents.changed(); }
                        @Override public void fail(@NonNull in.mohammad.ramiz.confess.data.api.ApiException e) { }
                    });
                    break;
                case "devices":
                case "approved":
                case "revoked":
                    engine.refreshSetup(null);
                    DmEvents.devicesChanged();
                    break;
                case "prekeys":
                    engine.onPrekeysLow();
                    break;
                default:
                    break;
            }
        }

        @Override
        public void onClosed(@NonNull WebSocket webSocket, int code, @NonNull String reason) {
            gone(webSocket, code);
        }

        @Override
        public void onFailure(@NonNull WebSocket webSocket, @NonNull Throwable t, @Nullable Response response) {
            Log.d(TAG, "socket failed: " + t);
            gone(webSocket, 0);
        }
    };

    private static void gone(WebSocket w, int code) {
        synchronized (DmSocket.class) {
            if (ws == w) ws = null;
        }
        if (code == 4403) return;                       // this device was removed: don't come back
        retryLater();
    }
}
