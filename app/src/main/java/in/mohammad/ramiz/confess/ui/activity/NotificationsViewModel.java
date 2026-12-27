package in.mohammad.ramiz.confess.ui.activity;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.core.ActivityEvents;
import in.mohammad.ramiz.confess.core.Event;
import in.mohammad.ramiz.confess.core.FollowEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.local.LocalStore;
import in.mohammad.ramiz.confess.data.model.Comment;
import in.mohammad.ramiz.confess.data.model.FollowState;
import in.mohammad.ramiz.confess.data.model.Notification;
import in.mohammad.ramiz.confess.data.model.NotificationPage;
import in.mohammad.ramiz.confess.data.repo.ActivityRepository;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import retrofit2.Call;

/**
 * Activity list (server-side now; the old app kept a local Room table of pushes).
 * Newest first, cursor paging, read state per item, filter by kind on device.
 * People who felt the same confession are one {@link Echo}. I can answer and follow back from here.
 * Saved on the phone (per Everyone / Following): it opens at once with what came last time,
 * or, when that is older than 20 s, together with what's new ({@link #hold}).
 */
public class NotificationsViewModel extends ViewModel {

    public enum Screen { LOADING, CONTENT, EMPTY, ERROR }

    public enum Footer { NONE, LOADING, ERROR, END }

    public enum Filter { ALL, FELT, RESPONSES, FOLLOWS }

    /** One row: a notification, or everybody who felt the same confession. */
    public static final class Echo {
        @NonNull public final String key;
        /** Newest first; more than one only for felt. */
        @NonNull public final List<Notification> all = new ArrayList<>();
        /** What I answered from here. */
        @Nullable public String answer;

        Echo(@NonNull String key) {
            this.key = key;
        }

        @NonNull public Notification first() { return all.get(0); }

        @NonNull public String type() { return first().type; }

        public boolean isNew() {
            for (Notification n : all) if (!n.read) return true;
            return false;
        }

        /** Everybody who felt it, also those on pages that aren't loaded. */
        public int people() {
            Integer total = first().feltTotal;
            return Math.max(all.size(), total == null ? 0 : total);
        }

        /** Changes when the row has to be drawn again. */
        @NonNull String look() {
            Notification n = first();
            return n.id + isNew() + people() + all.size() + n.followedByMe + answer;
        }
    }

    public static final class State {
        @NonNull public final Screen screen;
        /** Already filtered. */
        @NonNull public final List<Echo> items;
        /** Rows that are new (whatever the filter), and whether there may be more of them further down. */
        public final int fresh;
        public final boolean moreFresh;
        /** The newest rows of every kind: who stands in the windows. */
        @NonNull public final List<Echo> everyone;
        @NonNull public final Footer footer;
        @NonNull public final Filter filter;
        public final boolean refreshing;
        public final boolean anyUnread;
        @Nullable public final ApiException error;

        State(@NonNull Screen screen, @NonNull List<Echo> items, @NonNull List<Echo> everyone, boolean moreFresh, @NonNull Footer footer,
              @NonNull Filter filter, boolean refreshing, boolean anyUnread, @Nullable ApiException error) {
            this.screen = screen;
            this.items = Collections.unmodifiableList(items);
            this.everyone = Collections.unmodifiableList(everyone);
            this.moreFresh = moreFresh;
            int f = 0;
            for (Echo e : everyone) if (e.isNew()) f++;
            fresh = f;
            this.footer = footer;
            this.filter = filter;
            this.refreshing = refreshing;
            this.anyUnread = anyUnread;
            this.error = error;
        }
    }

    private static final long FRESH_MS = 20_000;
    /** What was saved waits this long for what's new, so both come up together. */
    private static final long HOLD_MS = 700;

    private final ActivityRepository repo = new ActivityRepository();
    @Nullable private final LocalStore local = LocalStore.get();
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private final MutableLiveData<Event<ApiException>> errors = new MutableLiveData<>();
    private final MutableLiveData<Event<Answered>> answered = new MutableLiveData<>();
    private final Map<String, String> answers = new HashMap<>();

    /** How an answer went. */
    public static final class Answered {
        @NonNull public final String key;
        @Nullable public final ApiException error;

        Answered(@NonNull String key, @Nullable ApiException error) {
            this.key = key;
            this.error = error;
        }
    }

    private final List<Notification> all = new ArrayList<>();
    private Screen screen = Screen.LOADING;
    private Footer footer = Footer.NONE;
    private Filter filter = Filter.ALL;
    /** PostRepository.SCOPE_ALL or SCOPE_FOLLOWING (only activity by people I follow). */
    private String scope = PostRepository.SCOPE_ALL;
    private boolean refreshing, loaded, holding;
    private final Handler handler = new Handler(Looper.getMainLooper());
    @Nullable private String cursor;
    @Nullable private ApiException error;
    @Nullable private Call<NotificationPage> firstCall, moreCall;

    public LiveData<State> state() { return state; }
    public LiveData<Event<ApiException>> errors() { return errors; }
    public LiveData<Event<Answered>> answered() { return answered; }

    public void start() {
        if (loaded || firstCall != null) return;
        if (restore()) {
            if (local == null || local.ageMs(storeKey()) > FRESH_MS) hold(); else publish();
            return;
        }
        screen = Screen.LOADING;
        publish();
        loadFirst();
    }

    /** Looks for what's new first; the saved list comes up with it, or alone when that takes too long. */
    private void hold() {
        holding = true;
        publish();
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> {
            if (!holding) return;
            holding = false;
            publish();
        }, HOLD_MS);
        loadFirst();
    }

    @NonNull
    private String storeKey() {
        return "activity/" + scope;
    }

    private boolean restore() {
        if (local == null) return false;
        NotificationPage saved = local.read(storeKey(), NotificationPage.class);
        if (saved == null || saved.notifications == null || saved.notifications.isEmpty()) return false;
        all.clear();
        addUnique(saved.notifications);
        cursor = saved.nextCursor;
        loaded = true;
        footer = cursor == null ? Footer.END : Footer.NONE;
        screen = Screen.CONTENT;
        error = null;
        return true;
    }

    private void persist() {
        if (local == null || !loaded) return;
        NotificationPage page = new NotificationPage();
        int n = Math.min(all.size(), 100);
        page.notifications = new ArrayList<>(all.subList(0, n));
        page.nextCursor = n == all.size() ? cursor : null;
        local.write(storeKey(), page);
    }

    public void refresh() {
        if (firstCall != null) return;
        if (screen == Screen.ERROR) screen = Screen.LOADING; else refreshing = true;
        publish();
        loadFirst();
    }

    /** Something came in while the page is open: look again, without the pull-to-refresh sign. */
    public void look() {
        if (firstCall != null || !loaded) return;
        loadFirst();
    }

    private void loadFirst() {
        if (moreCall != null) { moreCall.cancel(); moreCall = null; }
        firstCall = repo.notifications(scope, null, new ApiCallback<NotificationPage>() {
            @Override
            public void onSuccess(NotificationPage page) {
                firstCall = null;
                holding = false;
                loaded = true;
                refreshing = false;
                all.clear();
                addUnique(page.notifications);
                cursor = page.nextCursor;
                footer = cursor == null ? Footer.END : Footer.NONE;
                error = null;
                screen = Screen.CONTENT;
                publish();
                persist();
            }

            @Override
            public void onError(ApiException e) {
                firstCall = null;
                holding = false;
                refreshing = false;
                if (all.isEmpty()) { screen = Screen.ERROR; error = e; }
                else errors.setValue(new Event<>(e));
                publish();
            }
        });
    }

    public void loadMore() {
        if (!loaded || cursor == null || moreCall != null || firstCall != null || footer == Footer.ERROR) return;
        footer = Footer.LOADING;
        publish();
        moreCall = repo.notifications(scope, cursor, new ApiCallback<NotificationPage>() {
            @Override
            public void onSuccess(NotificationPage page) {
                moreCall = null;
                addUnique(page.notifications);
                cursor = page.nextCursor;
                footer = cursor == null ? Footer.END : Footer.NONE;
                publish();
                persist();
            }

            @Override
            public void onError(ApiException e) {
                moreCall = null;
                footer = Footer.ERROR;
                publish();
            }
        });
    }

    public void retryMore() {
        if (footer == Footer.ERROR) footer = Footer.NONE;
        loadMore();
    }

    /** Everyone / Following: a different list from the server, so start over. */
    public void setScope(@NonNull String next) {
        if (next.equals(scope)) return;
        scope = next;
        if (firstCall != null) { firstCall.cancel(); firstCall = null; }
        if (moreCall != null) { moreCall.cancel(); moreCall = null; }
        holding = false;
        all.clear();
        cursor = null;
        loaded = false;
        error = null;
        refreshing = false;
        footer = Footer.NONE;
        if (restore()) {
            hold();
            return;
        }
        screen = Screen.LOADING;
        publish();
        loadFirst();
    }

    @NonNull
    public String scope() {
        return scope;
    }

    public void setFilter(@NonNull Filter f) {
        if (f == filter) return;
        filter = f;
        publish();
    }

    // ── Answering, following back ─────────────────────────────────────────────

    /** My words under theirs, on the same confession; they hear about it. */
    public void answer(@NonNull Echo e, @NonNull String text) {
        String post = e.first().postId;
        if (post == null) return;
        new PostRepository().answer(post, e.first().commentId, text, new ApiCallback<Comment>() {
            @Override public void onSuccess(Comment c) {
                answers.put(e.key, text);
                answered.setValue(new Event<>(new Answered(e.key, null)));
                markRead(e);
                publish();
            }

            @Override public void onError(ApiException error) {
                answered.setValue(new Event<>(new Answered(e.key, error)));
            }
        });
    }

    public void follow(@NonNull String alias, boolean on) {
        following(alias, on);
        new UserRepository().setFollowing(alias, on, new ApiCallback<FollowState>() {
            @Override public void onSuccess(FollowState s) {
                following(alias, s.following);
                FollowEvents.changed(alias, s.following, s.followers);
                persist();
            }

            @Override public void onError(ApiException e) {
                following(alias, !on);
                errors.setValue(new Event<>(e));
            }
        });
    }

    /** Followed or not, from here or from their profile. */
    public void following(@NonNull String alias, boolean on) {
        boolean changed = false;
        for (int i = 0; i < all.size(); i++) {
            Notification n = all.get(i);
            if (n.actor == null || !alias.equals(n.actor.alias) || n.followedByMe == null || n.followedByMe == on) continue;
            Notification c = copy(n);
            c.followedByMe = on;
            all.set(i, c);
            changed = true;
        }
        if (changed) publish();
    }

    // ── Read state ───────────────────────────────────────────────────────────

    public boolean anyUnread() {
        for (Notification n : all) if (!n.read) return true;
        return false;
    }

    /** Tapped one: mark it read here and on the server (best effort). */
    public void markRead(@NonNull Echo e) {
        List<String> ids = new ArrayList<>();
        for (Notification n : e.all) if (!n.read) ids.add(n.id);
        if (ids.isEmpty()) return;
        for (String id : ids) setRead(id);
        publish();
        persist();
        repo.markRead(ids, ignore());
    }

    /** "Mark all read" (and quietly when leaving the screen). */
    public void markAllRead(boolean publishNow) {
        if (!anyUnread()) return;
        for (int i = 0; i < all.size(); i++) if (!all.get(i).read) setRead(all.get(i).id);
        if (publishNow) publish();
        persist();
        repo.markRead(null, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) { ActivityEvents.ping(); }   // home's bell re-checks
            @Override public void onError(ApiException e) { }
        });
    }

    private void setRead(String id) {
        for (int i = 0; i < all.size(); i++) {
            Notification n = all.get(i);
            if (id.equals(n.id) && !n.read) {
                Notification c = copy(n);
                c.read = true;
                all.set(i, c);                     // new object so the list diff sees the change
            }
        }
    }

    private static Notification copy(Notification n) {
        Notification c = new Notification();
        c.id = n.id;
        c.type = n.type;
        c.actor = n.actor;
        c.postId = n.postId;
        c.postExcerpt = n.postExcerpt;
        c.commentExcerpt = n.commentExcerpt;
        c.commentId = n.commentId;
        c.reason = n.reason;
        c.followedByMe = n.followedByMe;
        c.feltTotal = n.feltTotal;
        c.read = n.read;
        c.createdAt = n.createdAt;
        return c;
    }

    private static ApiCallback<JsonObject> ignore() {
        return new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) { }
            @Override public void onError(ApiException e) { }
        };
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private void addUnique(List<Notification> incoming) {
        outer:
        for (Notification n : incoming) {
            if (n == null || n.id == null) continue;
            for (Notification have : all) if (have.id.equals(n.id)) continue outer;
            all.add(n);
        }
    }

    private void publish() {
        Map<String, Echo> echoes = new LinkedHashMap<>();
        for (Notification n : all) {
            if (!NotificationKind.known(n.type)) continue;           // a kind this app can't tell about yet
            String key = Notification.TYPE_LIKE.equals(n.type) && n.postId != null ? "felt:" + n.postId : n.id;
            Echo e = echoes.get(key);
            if (e == null) echoes.put(key, e = new Echo(key));
            e.all.add(n);
            e.answer = answers.get(key);
        }
        List<Echo> everyone = new ArrayList<>(echoes.values()), shown = new ArrayList<>();
        for (Echo e : everyone) {
            Notification n = e.first();
            boolean keep;
            switch (filter) {
                case FELT: keep = Notification.TYPE_LIKE.equals(n.type); break;
                case RESPONSES: keep = NotificationKind.reply(n.type); break;
                case FOLLOWS: keep = Notification.TYPE_FOLLOW.equals(n.type); break;
                default: keep = true;
            }
            if (keep) shown.add(e);
        }
        boolean moreFresh = cursor != null && !all.isEmpty() && !all.get(all.size() - 1).read;
        Screen s = holding ? Screen.LOADING : screen == Screen.CONTENT && all.isEmpty() ? Screen.EMPTY : screen;
        state.setValue(new State(s, shown, everyone, moreFresh, s == Screen.CONTENT ? footer : Footer.NONE, filter,
                refreshing, anyUnread(), error));
    }

    @Override
    protected void onCleared() {
        handler.removeCallbacksAndMessages(null);
        if (firstCall != null) firstCall.cancel();
        if (moreCall != null) moreCall.cancel();
    }
}
