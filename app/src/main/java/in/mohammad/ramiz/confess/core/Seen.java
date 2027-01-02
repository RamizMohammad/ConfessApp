package in.mohammad.ramiz.confess.core;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;

/**
 * Impressions: which confessions and books were really on the screen.
 *
 * A card or a cover says once whose it is ({@link #watch}); it then counts when at least half of it was on the
 * screen for a second, in the window in front. Looked at twice a second while something new is in view, not with
 * every frame, so scrolling costs nothing. What was seen goes to the server many at once (POST /seen), which counts
 * a person once a day. My own are never sent. Nothing is kept on the phone.
 */
public final class Seen {

    public static final String POST = "posts", BOOK = "books";

    private static final long LOOK = 500, REST = 1500, SEND = 10_000;
    /** Looks in a row: a second. */
    private static final int LONG_ENOUGH = 2;
    private static final int AT_ONCE = 80, WAITING_MAX = 400;

    private static final Handler main = new Handler(Looper.getMainLooper());
    /** On a screen and not counted yet. */
    private static final Set<View> watched = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<String> counted = new HashSet<>();
    private static final LinkedHashSet<String> waiting = new LinkedHashSet<>();
    private static final Rect rect = new Rect();

    /** Whose and which day's {@link #counted} is: another account or a new day starts afresh. */
    @NonNull private static String of = "";
    private static int open;
    private static boolean looking, sendLater, sending;

    private Seen() { }

    /** ConfessApp.onCreate: nothing is looked at while the app isn't in front, and what's left goes out then. */
    public static void install(@NonNull Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(@NonNull Activity a) {
                mineNow();
                open++;
                look();
            }

            @Override public void onActivityStopped(@NonNull Activity a) {
                open = Math.max(0, open - 1);
                if (open > 0) return;
                main.removeCallbacks(LOOKING);
                looking = false;
                send();
            }

            @Override public void onActivityCreated(@NonNull Activity a, @Nullable Bundle b) { }
            @Override public void onActivityResumed(@NonNull Activity a) { }
            @Override public void onActivityPaused(@NonNull Activity a) { }
            @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
            @Override public void onActivityDestroyed(@NonNull Activity a) { }
        });
    }

    /** This view shows that confession or book now. Call it with every bind; {@code id} null or mine = don't count. */
    public static void watch(@NonNull View v, @NonNull String kind, @Nullable String id, boolean mine) {
        String what = id == null || mine ? null : kind + ":" + id;
        if (what == null || !what.equals(v.getTag(R.id.seen_what))) v.setTag(R.id.seen_looks, null);
        v.setTag(R.id.seen_what, what);
        if (v.getTag(R.id.seen_on) == null) {
            v.setTag(R.id.seen_on, Boolean.TRUE);
            v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View x) {
                    add(x);
                }

                @Override public void onViewDetachedFromWindow(@NonNull View x) {
                    watched.remove(x);
                    x.setTag(R.id.seen_looks, null);
                }
            });
        }
        if (v.isAttachedToWindow()) add(v);
    }

    /** Opened for reading: no need to look. */
    public static void now(@NonNull String kind, @Nullable String id, boolean mine) {
        if (id != null && !mine) count(kind + ":" + id);
    }

    private static void add(@NonNull View v) {
        Object what = v.getTag(R.id.seen_what);
        if (what == null || counted.contains((String) what)) watched.remove(v);
        else {
            watched.add(v);
            look();
        }
    }

    // ── Looking ──────────────────────────────────────────────────────────────

    private static final Runnable LOOKING = Seen::lookNow;

    private static void look() {
        if (looking || open == 0 || watched.isEmpty()) return;
        looking = true;
        main.postDelayed(LOOKING, LOOK);
    }

    private static void lookNow() {
        looking = false;
        boolean any = false;
        for (View v : new ArrayList<>(watched)) {
            Object what = v.getTag(R.id.seen_what);
            if (what == null || counted.contains((String) what)) {
                watched.remove(v);
                continue;
            }
            if (!inView(v)) {
                v.setTag(R.id.seen_looks, null);
                continue;
            }
            any = true;
            Object before = v.getTag(R.id.seen_looks);
            int looks = before instanceof Integer ? (Integer) before + 1 : 1;
            v.setTag(R.id.seen_looks, looks);
            if (looks <= LONG_ENOUGH) continue;
            watched.remove(v);
            count((String) what);
        }
        if (open == 0 || watched.isEmpty()) return;
        looking = true;
        main.postDelayed(LOOKING, any ? LOOK : REST);
    }

    /** Half of it, or of the screen when it's taller, in a window nothing lies over. */
    private static boolean inView(@NonNull View v) {
        if (!v.isShown() || !v.hasWindowFocus() || v.getHeight() == 0 || v.getAlpha() < .5f || !v.getGlobalVisibleRect(rect)) return false;
        int tall = Math.min(v.getHeight(), v.getRootView().getHeight());
        return rect.height() * 2 >= tall && rect.width() * 2 >= v.getWidth();
    }

    // ── Sending ──────────────────────────────────────────────────────────────

    /** True while somebody is signed in; forgets what another account or another day has seen. Reads the saved profile: not for every look. */
    private static boolean mineNow() {
        Me me = SessionManager.get().cachedMe();
        if (me == null || me.id == null || !SessionManager.get().isSignedIn()) return false;
        String now = me.id + LocalDate.now();
        if (!now.equals(of)) {
            of = now;
            counted.clear();
            waiting.clear();
        }
        return true;
    }

    private static void count(@NonNull String what) {
        if (!counted.add(what)) return;
        waiting.add(what);
        if (waiting.size() >= AT_ONCE) send();
        else if (!sendLater) {
            sendLater = true;
            main.postDelayed(SENDING, SEND);
        }
    }

    private static final Runnable SENDING = Seen::send;

    private static void send() {
        main.removeCallbacks(SENDING);
        sendLater = false;
        if (sending || !mineNow() || waiting.isEmpty()) return;
        List<String> now = new ArrayList<>();
        for (String w : waiting) {
            if (now.size() == AT_ONCE) break;
            now.add(w);
        }
        waiting.removeAll(now);
        JsonArray posts = new JsonArray(), books = new JsonArray();
        for (String w : now) {
            int at = w.indexOf(':');
            (w.startsWith(POST) ? posts : books).add(w.substring(at + 1));
        }
        JsonObject body = new JsonObject();
        body.add(POST, posts);
        body.add(BOOK, books);
        String whose = of;
        sending = true;
        Calls.enqueue(ApiClient.api().seen(body), new ApiCallback<JsonObject>() {
            @Override
            public void onSuccess(JsonObject r) {
                sending = false;
                if (!waiting.isEmpty()) later();
            }

            @Override
            public void onError(ApiException e) {
                sending = false;
                // No network: with the next ones. Anything else (an older server): not worth asking again.
                if (e.isOffline() && whose.equals(of) && waiting.size() < WAITING_MAX) waiting.addAll(now);
            }
        });
    }

    private static void later() {
        if (sendLater) return;
        sendLater = true;
        main.postDelayed(SENDING, SEND);
    }
}
