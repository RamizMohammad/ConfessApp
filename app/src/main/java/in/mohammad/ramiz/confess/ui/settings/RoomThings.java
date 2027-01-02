package in.mohammad.ramiz.confess.ui.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.Person;
import in.mohammad.ramiz.confess.data.model.PersonPage;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;

/**
 * What the room shows that only the server knows: the phones I'm signed in on, my close friends, who is blocked. Kept
 * while the app runs, for the account that's signed in, so the room is complete at once the next time. Null = not known
 * yet.
 */
final class RoomThings {

    static final int DEVICES = 0, FRIENDS = 1, BLOCKED = 2;
    private static final long FRESH_MS = 60_000;

    @Nullable private static RoomThings last;

    private final String whose;
    /** When each was asked for last. */
    private final long[] asked = new long[3];
    @Nullable JsonObject devices;
    @Nullable List<Author> friends;
    @Nullable List<Person> blocked;
    /** There are more blocked people than these: from here on. */
    @Nullable String blockedNext;

    private RoomThings(@NonNull String whose) {
        this.whose = whose;
    }

    /** Of the account that's signed in now. */
    @NonNull
    static RoomThings mine() {
        Me me = SessionManager.get().cachedMe();
        String id = me == null || me.id == null ? "" : me.id;
        if (last == null || !last.whose.equals(id)) last = new RoomThings(id);
        return last;
    }

    /** It was asked for a moment ago. */
    boolean fresh(int what) {
        long now = android.os.SystemClock.elapsedRealtime();
        return asked[what] > 0 && now - asked[what] < FRESH_MS;
    }

    void load(int what, @NonNull Runnable came, @NonNull java.util.function.Consumer<ApiException> failed) {
        asked[what] = android.os.SystemClock.elapsedRealtime();
        if (what == DEVICES) {
            Calls.enqueue(ApiClient.api().sessions(), new Answer<JsonObject>(what, came, failed) {
                @Override void take(JsonObject d) { devices = d; }
            });
        } else if (what == FRIENDS) {
            new StoryRepository().closeFriends(new Answer<StoryExtras.CloseFriends>(what, came, failed) {
                @Override void take(StoryExtras.CloseFriends f) { friends = new ArrayList<>(f.people); }
            });
        } else {
            new UserRepository().blocked(null, new Answer<PersonPage>(what, came, failed) {
                @Override void take(PersonPage p) {
                    blocked = new ArrayList<>(p.users);
                    blockedNext = p.nextCursor;
                }
            });
        }
    }

    private abstract class Answer<T> implements ApiCallback<T> {
        private final int what;
        private final Runnable came;
        private final java.util.function.Consumer<ApiException> failed;

        Answer(int what, @NonNull Runnable came, @NonNull java.util.function.Consumer<ApiException> failed) {
            this.what = what;
            this.came = came;
            this.failed = failed;
        }

        abstract void take(T t);

        @Override
        public void onSuccess(T t) {
            take(t);
            came.run();
        }

        @Override
        public void onError(ApiException e) {
            asked[what] = 0;
            failed.accept(e);
        }
    }

    // ── The phones ───────────────────────────────────────────────────────────

    /** Every phone: this one first, then the master, then the others as the server has them. */
    @NonNull
    List<JsonObject> phones() {
        List<JsonObject> first = new ArrayList<>(), master = new ArrayList<>(), others = new ArrayList<>();
        JsonElement all = devices == null ? null : devices.get("sessions");
        JsonArray rows = all != null && all.isJsonArray() ? all.getAsJsonArray() : new JsonArray();
        for (JsonElement e : rows) {
            JsonObject s = e.getAsJsonObject();
            (is(s, "current") ? first : is(s, "master") ? master : others).add(s);
        }
        first.addAll(master);
        first.addAll(others);
        return first;
    }

    /** A key for each of the first few. */
    @NonNull
    List<KeyRack.Key> keys() {
        List<KeyRack.Key> keys = new ArrayList<>();
        for (JsonObject s : phones()) if (keys.size() < KeyRack.MOST) keys.add(new KeyRack.Key(text(s, "id"), is(s, "master")));
        return keys;
    }

    static boolean is(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && !e.isJsonNull() && e.getAsBoolean();
    }

    @NonNull
    static String text(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }
}
