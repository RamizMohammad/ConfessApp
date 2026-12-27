package in.mohammad.ramiz.confess.ui.search;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.SearchResult;
import in.mohammad.ramiz.confess.data.model.UserSummary;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.search.SearchHistory;
import in.mohammad.ramiz.confess.databinding.ActivitySearchBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.feed.Moods;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;
import retrofit2.Call;

/**
 * S11b · Search everything, Instagram-style (server 4.6 · GET /search). Old: User_LookUp.
 *
 *   empty field   recent searches — people, words, books and topics you opened from here (kept only
 *                 on this phone, {@link SearchHistory}), each with ✕, plus "Clear all"
 *   typing        tabs Top · People · Confessions · Books · Topics (debounced). Top shows a few of each
 *                 with "See all"; the other tabs page as you scroll
 *   a topic       a mood ("dil" → 💔 Heartbreak) or letters to someone: its confessions, with a chip
 *                 whose ✕ goes back to the words
 */
public class SearchActivity extends BaseActivity implements ResultsAdapter.Listener, RecentAdapter.Listener {

    /** Nav: the middle of the search icon that was tapped, on screen. */
    public static final String EXTRA_FROM_X = "from_x";
    @androidx.annotation.Nullable private SearchOpening opening;

    private static final long DEBOUNCE_MS = 350;
    private static final String TOP = "top", PEOPLE = "people", CONFESSIONS = "confessions",
            BOOKS = "books", TOPICS = "topics";
    private static final String[] TYPES = {TOP, PEOPLE, CONFESSIONS, BOOKS, TOPICS};
    private static final int[] TAB_NAMES = {R.string.search_tab_top, R.string.search_tab_people,
            R.string.search_tab_confessions, R.string.search_tab_books, R.string.search_tab_topics};

    private ActivitySearchBinding b;
    private final UserRepository users = new UserRepository();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ResultsAdapter results;
    private RecentAdapter recents;
    @Nullable private Call<SearchResult> pending;
    private final Runnable run = () -> search(true);

    /** What's showing: the tab, and an open topic (mood, or letters to the words). */
    private String type = TOP;
    @Nullable private SearchResult.Topic topic;
    @Nullable private String nextCursor;
    private boolean loadingMore;
    /** Changing tabs from code shouldn't count as the reader's tap. */
    private boolean tabsFromCode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivitySearchBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.list, true);

        results = new ResultsAdapter(this);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        b.list.setLayoutManager(lm);
        b.list.setAdapter(results);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0 && nextCursor != null && !loadingMore
                        && lm.findLastVisibleItemPosition() >= results.getItemCount() - 5) loadMore();
            }
        });

        recents = new RecentAdapter(this);
        b.recents.setLayoutManager(new LinearLayoutManager(this));
        b.recents.setAdapter(recents);
        EdgeInsets.padBottom(b.recents, true);
        b.clearAll.setOnClickListener(v -> confirmClear());

        for (int name : TAB_NAMES) b.tabs.addTab(b.tabs.newTab().setText(name));
        b.tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) {
                if (tabsFromCode) return;
                Haptics.tick(SearchActivity.this);
                type = TYPES[tab.getPosition()];
                if (!CONFESSIONS.equals(type)) topic = null;     // a topic lives in Confessions
                search(true);
            }
            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { b.list.smoothScrollToPosition(0); }
        });
        b.filterChip.setOnClickListener(v -> {                    // ✕ on the topic: back to the words
            topic = null;
            selectTab(TOP);
            search(true);
        });

        float fromX = getIntent().getFloatExtra(EXTRA_FROM_X, -1f);
        if (savedInstanceState == null && fromX >= 0) {
            opening = new SearchOpening(b, fromX);
            getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() { finish(); }
            });
        }
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.clear.setOnClickListener(v -> b.input.setText(""));
        b.input.addTextChangedListener(new SimpleTextWatcher(t -> {
            b.clear.setVisibility(query().isEmpty() ? View.GONE : View.VISIBLE);
            if (topic != null) {                                  // new words close the topic
                topic = null;
                selectTab(TOP);
            }
            handler.removeCallbacks(run);
            handler.postDelayed(run, DEBOUNCE_MS);
        }));
        b.input.setOnEditorActionListener((v, action, e) -> {
            boolean go = action == EditorInfo.IME_ACTION_SEARCH
                    || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER);
            if (go) {
                handler.removeCallbacks(run);
                SearchHistory.addQuery(this, query());           // remembered on this phone only
                search(true);
            }
            return go;
        });

        showEmptyField();
        if (savedInstanceState == null) {
            b.input.postDelayed(() -> {
                b.input.requestFocus();
                WindowCompat.getInsetsController(getWindow(), b.input).show(WindowInsetsCompat.Type.ime());
            }, 250);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (query().isEmpty() && topic == null) showEmptyField();   // back from a profile: it moved up
    }

    @Override
    public void finish() {
        SearchOpening o = opening;
        opening = null;
        if (o == null || !hasWindowFocus() || !in.mohammad.ramiz.confess.ui.util.Motion.enabled()) {
            super.finish();
            return;
        }
        o.close(this, () -> {
            super.finish();
            overridePendingTransition(R.anim.stay, R.anim.quiet_out);
        });
    }

    /** "@moon" → "moon". */
    private String query() {
        String q = b.input.getText() == null ? "" : b.input.getText().toString().trim();
        while (q.startsWith("@")) q = q.substring(1);
        return q;
    }

    private void selectTab(@NonNull String t) {
        type = t;
        int i = java.util.Arrays.asList(TYPES).indexOf(t);
        TabLayout.Tab tab = b.tabs.getTabAt(Math.max(0, i));
        if (tab != null && !tab.isSelected()) {
            tabsFromCode = true;
            tab.select();
            tabsFromCode = false;
        }
    }

    // ── Searching ─────────────────────────────────────────────────────────

    private void search(boolean fresh) {
        String q = query();
        if (pending != null) { pending.cancel(); pending = null; }
        boolean moodTopic = topic != null && SearchResult.Topic.MOOD.equals(topic.kind);
        boolean openTopic = moodTopic || (topic != null && topic.to != null && !topic.to.isEmpty());
        if (q.isEmpty() && !openTopic) {
            topic = null;
            b.progress.setVisibility(View.INVISIBLE);
            showEmptyField();
            return;
        }
        showResultsChrome();
        if (fresh) {
            nextCursor = null;
            b.list.scrollToPosition(0);
        }
        b.progress.setVisibility(View.VISIBLE);
        // A mood topic lists that mood (the words only found it); letters keep the words as "To:".
        String words = moodTopic ? "" : (topic != null && topic.to != null ? topic.to : q);
        String mood = moodTopic ? topic.mood : null;
        boolean letters = topic != null && SearchResult.Topic.LETTERS.equals(topic.kind);
        final String asked = type;
        pending = users.searchAll(words, type, mood, letters, fresh ? null : nextCursor, new ApiCallback<SearchResult>() {
            @Override
            public void onSuccess(SearchResult r) {
                pending = null;
                loadingMore = false;
                if (isFinishing() || !asked.equals(type)) return;
                b.progress.setVisibility(View.INVISIBLE);
                nextCursor = TOP.equals(asked) || TOPICS.equals(asked) ? null : r.nextCursor;
                List<ResultsAdapter.Row> rows = rows(asked, r);
                if (fresh) results.set(rows, moodTopic ? "" : words); else results.append(rows);
                if (fresh && results.isEmpty()) {
                    showState(R.drawable.ic_search, getString(R.string.search_nothing_title, words.isEmpty() && topic != null
                            ? topic.label : words), getString(R.string.search_nothing_body));
                } else {
                    b.state.setVisibility(View.GONE);
                }
            }

            @Override
            public void onError(ApiException e) {
                pending = null;
                loadingMore = false;
                if (isFinishing()) return;
                b.progress.setVisibility(View.INVISIBLE);
                if (!fresh) return;                              // a later page: keep what's there
                results.set(new ArrayList<>(), "");
                showState(e.isOffline() ? R.drawable.ic_wifi_off : R.drawable.ic_alert,
                        getString(R.string.feed_error_title), e.userMessage(SearchActivity.this));
            }
        });
    }

    private void loadMore() {
        if (pending != null) return;
        loadingMore = true;
        search(false);
    }

    /** Top: sections with "See all"; the other tabs: just their items. */
    @NonNull
    private List<ResultsAdapter.Row> rows(@NonNull String t, @NonNull SearchResult r) {
        List<ResultsAdapter.Row> out = new ArrayList<>();
        if (TOP.equals(t)) {
            section(out, R.string.search_tab_people, PEOPLE, ResultsAdapter.PERSON, r.people);
            section(out, R.string.search_tab_topics, null, ResultsAdapter.TOPIC, r.topics);
            section(out, R.string.search_tab_books, BOOKS, ResultsAdapter.BOOK, r.books);
            section(out, R.string.search_tab_confessions, CONFESSIONS, ResultsAdapter.POST, r.confessions);
            return out;
        }
        switch (t) {
            case PEOPLE: for (UserSummary u : r.people) out.add(ResultsAdapter.Row.of(ResultsAdapter.PERSON, u)); break;
            case TOPICS: for (SearchResult.Topic x : r.topics) out.add(ResultsAdapter.Row.of(ResultsAdapter.TOPIC, x)); break;
            case BOOKS: for (Book x : r.books) out.add(ResultsAdapter.Row.of(ResultsAdapter.BOOK, x)); break;
            default: for (Post x : r.confessions) out.add(ResultsAdapter.Row.of(ResultsAdapter.POST, x));
        }
        return out;
    }

    private void section(@NonNull List<ResultsAdapter.Row> out, int title, @Nullable String seeAll, int kind,
                         @Nullable List<?> items) {
        if (items == null || items.isEmpty()) return;
        out.add(ResultsAdapter.Row.header(getString(title), seeAll));
        for (Object o : items) out.add(ResultsAdapter.Row.of(kind, o));
    }

    // ── What shows ────────────────────────────────────────────────────────

    /** Empty field: recent searches if there are any, otherwise the intro. */
    private void showEmptyField() {
        b.tabs.setVisibility(View.GONE);
        b.tabsLine.setVisibility(View.GONE);
        b.filterRow.setVisibility(View.GONE);
        b.list.setVisibility(View.GONE);
        selectTab(TOP);
        List<SearchHistory.Entry> list = SearchHistory.list(this);
        recents.set(list);
        if (list.isEmpty()) {
            b.recentBox.setVisibility(View.GONE);
            showState(R.drawable.ic_search, getString(R.string.search_intro_title), getString(R.string.search_intro_body));
        } else {
            b.state.setVisibility(View.GONE);
            b.recentBox.setVisibility(View.VISIBLE);
        }
    }

    private void showResultsChrome() {
        b.recentBox.setVisibility(View.GONE);
        b.list.setVisibility(View.VISIBLE);
        b.tabs.setVisibility(topic == null ? View.VISIBLE : View.GONE);
        b.tabsLine.setVisibility(topic == null ? View.VISIBLE : View.GONE);
        b.filterRow.setVisibility(topic == null ? View.GONE : View.VISIBLE);
        if (topic != null) {
            boolean mood = SearchResult.Topic.MOOD.equals(topic.kind) && topic.mood != null;
            b.filterChip.setText((mood ? Moods.emoji(topic.mood) : "✉") + "  " + topic.label);
        }
    }

    private void showState(int icon, String title, String body) {
        b.state.setVisibility(View.VISIBLE);
        b.stateIcon.setImageResource(icon);
        b.stateTitle.setText(title);
        b.stateBody.setText(body);
    }

    // ── Results tapped ────────────────────────────────────────────────────

    @Override
    public void onPerson(@NonNull UserSummary user) {
        SearchHistory.addPerson(this, user);                     // remembered on this phone only
        Nav.profile(this, user.alias);
    }

    @Override
    public void onTopic(@NonNull SearchResult.Topic t) {
        Haptics.tick(this);
        SearchHistory.addTopic(this, t);
        topic = t;
        selectTab(CONFESSIONS);
        search(true);
    }

    @Override
    public void onBook(@NonNull Book book) {
        SearchHistory.addBook(this, book);
        Nav.book(this, book.bookId);
    }

    @Override
    public void onConfession(@NonNull Post p) {
        Nav.post(this, p.postId, false);
    }

    @Override
    public void onSeeAll(@NonNull String t) {
        Haptics.tick(this);
        selectTab(t);
        search(true);
    }

    // ── Recents ───────────────────────────────────────────────────────────

    @Override
    public void onRecent(@NonNull SearchHistory.Entry e) {
        switch (e.kind) {
            case SearchHistory.PERSON: {
                UserSummary u = new UserSummary();
                u.alias = e.alias;
                u.avatar = e.avatar;
                u.about = e.about;
                onPerson(u);
                break;
            }
            case SearchHistory.BOOK: {
                if (e.bookId == null) return;
                Book bk = new Book();
                bk.bookId = e.bookId;
                bk.title = e.title;
                bk.cover = e.cover;
                bk.author = new in.mohammad.ramiz.confess.data.model.Author();
                bk.author.alias = e.alias;
                onBook(bk);
                break;
            }
            case SearchHistory.TOPIC: {
                SearchResult.Topic t = new SearchResult.Topic();
                t.kind = e.mood != null ? SearchResult.Topic.MOOD : SearchResult.Topic.LETTERS;
                t.mood = e.mood;
                t.to = e.text;
                t.label = e.label;
                handler.removeCallbacks(run);
                onTopic(t);
                break;
            }
            default:
                if (e.text == null) return;
                SearchHistory.addQuery(this, e.text);            // back to the top
                b.input.setText(e.text);
                b.input.setSelection(b.input.length());
                handler.removeCallbacks(run);
                search(true);
        }
    }

    @Override
    public void onRemove(@NonNull SearchHistory.Entry e) {
        SearchHistory.remove(this, e);
        b.recents.post(() -> {
            if (recents.count() == 0 && query().isEmpty() && topic == null) showEmptyField();
        });
    }

    private void confirmClear() {
        in.mohammad.ramiz.confess.ui.components.ConfessDialog.with(this)
                .icon(R.drawable.ic_trash)
                .title(R.string.search_clear_title)
                .body(R.string.search_clear_body)
                .primary(R.string.search_clear_yes, d -> {
                    d.dismiss();
                    SearchHistory.clear(this);
                    Haptics.tick(this);
                    showEmptyField();
                })
                .secondary(R.string.search_clear_no, null)
                .show();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(run);
        if (pending != null) pending.cancel();
        super.onDestroy();
    }
}
