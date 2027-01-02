package in.mohammad.ramiz.confess.ui.settings;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Person;
import in.mohammad.ramiz.confess.data.model.PersonPage;
import in.mohammad.ramiz.confess.data.model.UserSearchResult;
import in.mohammad.ramiz.confess.data.model.UserSummary;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.databinding.ViewRoomPersonBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomSearchBinding;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * The photos on a string: stories shared to "Close friends" reach only these people, and nobody is told they're on (or
 * off) the list. My list, then the people I follow; searching finds anyone. Who is added gets a photo in the room above
 * ({@link FriendString}).
 */
final class FriendsPage extends RoomPage {

    private static final int GREEN = 0xFF86C296, ON_GREEN = 0xFF14231A, ROUND = 0x17FFFFFF;
    private static final long TURN_MS = 260, TYPED_MS = 350;
    /** The next people I follow are asked for when this little is left below, in dp. */
    private static final float AHEAD = 500;

    private final StoryRepository repo = new StoryRepository();
    private final ViewRoomSearchBinding find;
    private final LinearLayout on, off;
    private final TextView none, otherTitle, otherNone;
    private final Rows<Author> onRows, offRows;
    private final List<Author> following = new ArrayList<>(), results = new ArrayList<>();
    @Nullable private String next;
    private boolean asking, followed, shown;
    private String query = "";
    private final Runnable typed = () -> search(query);

    FriendsPage(@NonNull SettingsActivity a) {
        super(a, RoomView.FRIENDS);
        TextView say = text(R.string.room_f_say, R.style.TextAppearance_Confess_Support, R.color.text_soft);
        say.setTextSize(14);
        say.setPadding(px(4), 0, px(4), 0);
        add(say);

        find = ViewRoomSearchBinding.inflate(LayoutInflater.from(a), column, false);
        find.input.addTextChangedListener(new SimpleTextWatcher(t -> {
            find.clear.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
            query = t.trim().replace("@", "");
            scroll.removeCallbacks(typed);
            scroll.postDelayed(typed, query.isEmpty() ? 0 : TYPED_MS);
        }));
        find.input.setOnEditorActionListener((v, action, e) -> {
            hideKeys();
            return true;
        });
        find.clear.setOnClickListener(v -> find.input.setText(""));
        add(find.getRoot());
        find.getRoot().getLayoutParams().height = px(50);

        on = group(R.string.room_friends);
        onRows = new Rows<>(on, FriendsPage::key, look(true));
        none = line(on, R.string.room_f_none);
        off = group(R.string.room_f_follow);
        otherTitle = (TextView) ((ViewGroup) off.getParent()).getChildAt(0);
        offRows = new Rows<>(off, FriendsPage::key, look(false));
        otherNone = line(off, R.string.room_f_follow_none);
        ((View) on.getParent()).setVisibility(View.GONE);
        ((View) off.getParent()).setVisibility(View.GONE);
        show(false);
    }

    /** What a plate says while nobody is on it. */
    @NonNull
    private TextView line(@NonNull LinearLayout plate, @StringRes int words) {
        TextView t = text(words, R.style.TextAppearance_Confess_Support, R.color.text_secondary);
        t.setTextSize(14);
        t.setPadding(px(16), px(18), px(16), px(18));
        plate.addView(t);
        return t;
    }

    @NonNull
    private static String key(@NonNull Author a) {
        return a.alias.toLowerCase(Locale.ROOT);
    }

    private static int find(@Nullable List<Author> list, @NonNull String key) {
        if (list != null) for (int i = 0; i < list.size(); i++) if (key(list.get(i)).equals(key)) return i;
        return -1;
    }

    private boolean close(@NonNull Author x) {
        return find(a.things().friends, key(x)) >= 0;
    }

    // ── Who there is ─────────────────────────────────────────────────────────

    @Override
    protected void opened() {
        a.ask(RoomThings.FRIENDS, e -> {
            if (a.at() == id) say(e);
        });
        if (!followed) more();
    }

    @Override
    protected void came(int what) {
        if (what == RoomThings.FRIENDS) show(true);
    }

    /** The people I follow, page by page. */
    private void more() {
        if (asking || followed && next == null) return;
        asking = true;
        Calls.enqueue(ApiClient.api().following(next), new ApiCallback<PersonPage>() {
            @Override public void onSuccess(PersonPage p) {
                asking = false;
                followed = true;
                next = p.nextCursor;
                for (Person x : p.users) {
                    Author one = new Author();
                    one.alias = x.alias;
                    one.avatar = x.avatar;
                    if (find(following, key(one)) < 0) following.add(one);
                }
                if (!a.isDestroyed()) show(false);
            }

            @Override public void onError(ApiException e) {
                asking = false;
            }
        });
    }

    @Override
    protected void scrolled(int y) {
        if (followed && next != null && query.length() < 2 && column.getHeight() - y - scroll.getHeight() < AHEAD * dp) more();
    }

    private void search(@NonNull String q) {
        results.clear();
        if (q.length() < 2) {
            show(false);
            return;
        }
        Calls.enqueue(ApiClient.api().searchUsers(q, 20), new ApiCallback<UserSearchResult>() {
            @Override public void onSuccess(UserSearchResult r) {
                if (!q.equals(query) || a.isDestroyed()) return;
                results.clear();
                for (UserSummary u : r.users) {
                    Author one = new Author();
                    one.alias = u.alias;
                    one.avatar = u.avatar;
                    results.add(one);
                }
                show(false);
            }

            @Override public void onError(ApiException e) { }
        });
    }

    private void show(boolean animate) {
        List<Author> friends = a.things().friends;
        if (friends == null) return;                               // without my list a plus could be wrong
        boolean searching = query.length() >= 2, moves = animate && shown && a.at() == id;
        ((View) on.getParent()).setVisibility(searching ? View.GONE : View.VISIBLE);
        onRows.set(friends, moves);
        none.setVisibility(friends.isEmpty() ? View.VISIBLE : View.GONE);
        List<Author> rest = new ArrayList<>();
        if (searching) rest.addAll(results);
        else for (Author x : following) if (!close(x)) rest.add(x);
        offRows.set(rest, moves);
        otherTitle.setText(searching ? R.string.room_f_found : R.string.room_f_follow);
        otherNone.setText(searching ? R.string.room_f_no_match : R.string.room_f_follow_none);
        otherNone.setVisibility(rest.isEmpty() ? View.VISIBLE : View.GONE);
        ((View) off.getParent()).setVisibility(searching || !rest.isEmpty() || followed && following.isEmpty() ? View.VISIBLE : View.GONE);
        if (!shown) {
            shown = true;
            rise((View) on.getParent(), (View) off.getParent());
        }
    }

    // ── A person ─────────────────────────────────────────────────────────────

    @NonNull
    private Rows.Look<Author> look(boolean mine) {
        return new Rows.Look<Author>() {
            @NonNull
            @Override
            public View make(@NonNull ViewGroup in) {
                ViewRoomPersonBinding r = ViewRoomPersonBinding.inflate(LayoutInflater.from(a), in, false);
                r.pick.setVisibility(View.VISIBLE);
                return r.getRoot();
            }

            @Override
            public void bind(@NonNull View row, @NonNull Author x) {
                ViewRoomPersonBinding r = ViewRoomPersonBinding.bind(row);
                r.avatar.setAvatar(x.avatar);
                r.alias.setText(x.alias);
                pick(r, mine || close(x), false);
                r.row.setOnClickListener(v -> turn(x, r));
            }
        };
    }

    /** A plus, or a green tick. */
    private void pick(@NonNull ViewRoomPersonBinding r, boolean yes, boolean animate) {
        r.pick.setImageResource(yes ? R.drawable.ic_check : R.drawable.ic_plus);
        r.pick.setImageTintList(ColorStateList.valueOf(yes ? ON_GREEN : ContextCompat.getColor(a, R.color.text_primary)));
        r.pick.setBackgroundTintList(ColorStateList.valueOf(yes ? GREEN : ROUND));
        ViewCompat.setStateDescription(r.row, a.getString(yes ? R.string.room_f_on : R.string.room_f_off));
        ViewCompat.replaceAccessibilityAction(r.row, androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                a.getString(yes ? R.string.room_f_remove : R.string.room_f_add), null);
        r.pick.animate().cancel();
        r.pick.setScaleX(1f);
        r.pick.setScaleY(1f);
        if (!animate || !Motion.enabled()) return;
        r.pick.setScaleX(.7f);
        r.pick.setScaleY(.7f);
        r.pick.animate().scaleX(1f).scaleY(1f).setDuration(TURN_MS).setInterpolator(Motion.SPRING).start();
    }

    private void turn(@NonNull Author x, @NonNull ViewRoomPersonBinding r) {
        List<Author> friends = a.things().friends;
        if (friends == null) return;
        boolean want = !close(x);
        Haptics.tick(a);
        pick(r, want, true);
        int was = find(friends, key(x));
        change(x, want, 0);
        repo.setCloseFriend(x.alias, want, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject d) { }

            @Override public void onError(ApiException e) {
                if (a.isDestroyed()) return;
                change(x, !want, Math.max(0, was));
                say(e);
            }
        });
    }

    /** On the list, or off it. The tick is seen first; then the photo and the row move. */
    private void change(@NonNull Author x, boolean yes, int at) {
        List<Author> friends = a.things().friends;
        if (friends == null) return;
        List<Author> now = new ArrayList<>(friends);
        int i = find(now, key(x));
        if (yes == i >= 0) return;
        if (yes) now.add(Math.min(at, now.size()), x);
        else now.remove(i);
        a.things().friends = now;
        scroll.postDelayed(() -> {
            if (!a.isDestroyed()) a.changed(RoomThings.FRIENDS);
        }, Motion.enabled() ? TURN_MS : 0);
    }

    // ── The keyboard ─────────────────────────────────────────────────────────

    @Override
    protected void keyboard(int tall) {
        if (a.at() != id) tall = 0;
        boolean comes = tall > 0 && scroll.getPaddingBottom() == 0;
        scroll.setPadding(0, 0, 0, tall);
        if (comes && find.input.hasFocus()) scroll.post(() -> scroll.smoothScrollTo(0, find.getRoot().getTop() - px(24)));
    }

    private void hideKeys() {
        find.input.clearFocus();
        WindowCompat.getInsetsController(a.getWindow(), find.input).hide(WindowInsetsCompat.Type.ime());
    }

    @Override
    void leave(boolean animate) {
        if (find.input.hasFocus()) hideKeys();
        scroll.setPadding(0, 0, 0, 0);
        super.leave(animate);
    }

    private void say(@NonNull ApiException e) {
        Note.bad(a.root(), e.userMessage(a), Snackbar.LENGTH_LONG).show();
    }
}
