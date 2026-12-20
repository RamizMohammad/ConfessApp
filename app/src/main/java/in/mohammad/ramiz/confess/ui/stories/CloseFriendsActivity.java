package in.mohammad.ramiz.confess.ui.stories;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.data.model.Person;
import in.mohammad.ramiz.confess.data.model.PersonPage;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.model.UserSearchResult;
import in.mohammad.ramiz.confess.data.model.UserSummary;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.databinding.ActivityCloseFriendsBinding;
import in.mohammad.ramiz.confess.databinding.ItemCloseFriendBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Close friends: stories shared to "Close friends" reach only these people. Nobody is told they're on
 * (or off) the list. Same page style as Whispers and Books: the lamp, a big italic title with Letty,
 * a chip with the count; the list in a card, then the people I follow — search finds anyone.
 */
public class CloseFriendsActivity extends BaseActivity {

    private final StoryRepository repo = new StoryRepository();
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** alias (lower case) → person, in the order shown. */
    private final Map<String, Author> close = new LinkedHashMap<>();
    private final List<Author> following = new ArrayList<>();
    private final List<Author> results = new ArrayList<>();
    private ActivityCloseFriendsBinding b;
    private String query = "";
    private boolean loaded;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityCloseFriendsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padTop(b.content);
        EdgeInsets.padBottom(b.scroll, true);
        b.back.setOnClickListener(v -> finish());

        // Letty drifts in, like on Whispers
        b.letty.setAlpha(0f);
        b.letty.setTranslationY(-12f * getResources().getDisplayMetrics().density);
        b.letty.animate().alpha(1f).translationY(0f).setStartDelay(120).setDuration(420).start();

        b.search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable s) {
                b.searchClear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                handler.removeCallbacksAndMessages(null);
                String q = s.toString().trim().replace("@", "");
                handler.postDelayed(() -> search(q), q.isEmpty() ? 0 : 350);
            }
        });
        b.searchClear.setOnClickListener(v -> b.search.setText(""));

        render();
        repo.closeFriends(new ApiCallback<StoryExtras.CloseFriends>() {
            @Override public void onSuccess(StoryExtras.CloseFriends cf) {
                for (Author a : cf.people) close.put(key(a), a);
                loaded = true;
                render();
            }
            @Override public void onError(ApiException e) {
                Toast.makeText(CloseFriendsActivity.this, e.userMessage(CloseFriendsActivity.this), Toast.LENGTH_SHORT).show();
            }
        });
        Calls.enqueue(ApiClient.api().following(null), new ApiCallback<PersonPage>() {
            @Override public void onSuccess(PersonPage p) {
                for (Person x : p.users) {
                    Author a = new Author();
                    a.alias = x.alias;
                    a.avatar = x.avatar;
                    following.add(a);
                }
                render();
            }
            @Override public void onError(ApiException e) { }
        });
    }

    @NonNull
    private static String key(@NonNull Author a) {
        return a.alias.toLowerCase(Locale.ROOT);
    }

    private void search(@NonNull String q) {
        query = q;
        results.clear();
        if (q.length() < 2) {
            render();
            return;
        }
        Calls.enqueue(ApiClient.api().searchUsers(q, 20), new ApiCallback<UserSearchResult>() {
            @Override public void onSuccess(UserSearchResult r) {
                if (!q.equals(query)) return;
                results.clear();
                for (UserSummary u : r.users) {
                    Author a = new Author();
                    a.alias = u.alias;
                    a.avatar = u.avatar;
                    results.add(a);
                }
                render();
            }
            @Override public void onError(ApiException e) { }
        });
    }

    private void render() {
        int n = close.size();
        b.chip.setText(getResources().getQuantityString(R.plurals.close_friends_count, n, n));
        boolean searching = query.length() >= 2;

        // On your list (hidden while searching)
        b.onCard.removeAllViews();
        for (Author a : close.values()) b.onCard.addView(row(a, b.onCard));
        b.onLabel.setVisibility(searching ? View.GONE : View.VISIBLE);
        b.onCard.setVisibility(!searching && n > 0 ? View.VISIBLE : View.GONE);
        b.onEmpty.setVisibility(!searching && n == 0 && loaded ? View.VISIBLE : View.GONE);

        // People I follow who aren't on it — or the search results
        List<Author> rows = new ArrayList<>();
        if (searching) rows.addAll(results);
        else for (Author a : following) if (!close.containsKey(key(a))) rows.add(a);
        b.otherList.removeAllViews();
        for (Author a : rows) b.otherList.addView(row(a, b.otherList));
        b.otherLabel.setText(searching ? R.string.close_friends_results_label : R.string.close_friends_follow_label);
        b.otherLabel.setVisibility(rows.isEmpty() && !searching ? View.GONE : View.VISIBLE);
        b.otherEmpty.setText(searching ? R.string.close_friends_no_match : R.string.close_friends_empty);
        b.otherEmpty.setVisibility(rows.isEmpty() && (searching || following.isEmpty() && loaded && n == 0)
                ? View.VISIBLE : View.GONE);
    }

    @NonNull
    private View row(@NonNull Author a, @NonNull ViewGroup parent) {
        ItemCloseFriendBinding r = ItemCloseFriendBinding.inflate(LayoutInflater.from(this), parent, false);
        boolean on = close.containsKey(key(a));
        r.avatar.setAvatar(a.avatar);
        r.alias.setText("@" + a.alias);
        r.sub.setText(on ? R.string.close_friends_row_on : R.string.close_friends_row_off);
        r.sub.setTextColor(ContextCompat.getColor(this, on ? R.color.amber : R.color.text_secondary));
        r.badge.setVisibility(on ? View.VISIBLE : View.GONE);
        style(r, on);
        r.toggle.setOnClickListener(v -> toggle(a, r));
        r.row.setOnClickListener(v -> toggle(a, r));
        return r.getRoot();
    }

    /** Added: filled amber with a tick. Add: an amber outline with a plus. */
    private void style(@NonNull ItemCloseFriendBinding r, boolean on) {
        int amber = ContextCompat.getColor(this, R.color.amber);
        int ink = ContextCompat.getColor(this, R.color.ink);
        r.toggle.setText(on ? R.string.close_friends_added : R.string.close_friends_add);
        r.toggle.setIconResource(on ? R.drawable.ic_check : R.drawable.ic_plus);
        r.toggle.setBackgroundTintList(ColorStateList.valueOf(on ? amber : 0x00000000));
        r.toggle.setTextColor(on ? ink : amber);
        r.toggle.setIconTint(ColorStateList.valueOf(on ? ink : amber));
        r.toggle.setStrokeColor(ColorStateList.valueOf(amber));
        r.toggle.setStrokeWidth(on ? 0 : Math.round(getResources().getDisplayMetrics().density * 1.5f));
        r.toggle.setContentDescription(getString(on ? R.string.close_friends_remove : R.string.close_friends_add));
    }

    private void toggle(@NonNull Author a, @NonNull ItemCloseFriendBinding r) {
        boolean want = !close.containsKey(key(a));
        Haptics.tick(this);
        // A little pop on the button, then the row moves to its list
        r.toggle.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).withEndAction(() ->
                r.toggle.animate().scaleX(1f).scaleY(1f).setDuration(160).start()).start();
        style(r, want);
        if (want) close.put(key(a), a);
        else close.remove(key(a));
        handler.postDelayed(this::render, 260);
        repo.setCloseFriend(a.alias, want, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject d) { }
            @Override public void onError(ApiException e) {
                if (want) close.remove(key(a));
                else close.put(key(a), a);
                render();
                Toast.makeText(CloseFriendsActivity.this, e.userMessage(CloseFriendsActivity.this), Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
