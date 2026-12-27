package in.mohammad.ramiz.confess.ui.books;

import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.books.ReadingShelf;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.BookPage;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.BookRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.FragmentBooksBinding;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import retrofit2.Call;

/**
 * Books tab, the reading room: a small library at night ({@link ReadingRoom}) with the page over it.
 *   on the table      the books I'm in ({@link BooksOnTable}; my place is kept on this phone). One tap opens the cover
 *                     and I'm reading ({@link BookOpening})
 *   Library           books I added (a push when a chapter comes out). A slip sticks out of one with a new chapter
 *   Updated, New      every book that's out, by latest chapter / by first release
 * The names of the shelves end in the bar when the page is scrolled. The writer's desk (the books I write) is behind the
 * feather in the bar.
 */
public class BooksFragment extends Fragment implements ShelfAdapter.Listener, BooksOnTable.Listener {

    private static final String PREFS = "books_tab";
    private static final String KEY_TAB = "tab";
    private static final long STALE_MS = 60_000;
    private static final String[] SHELVES = {BookRepository.TAB_LIBRARY, BookRepository.TAB_UPDATED, BookRepository.TAB_NEW};

    /** The lamp goes on the first time one comes in; after that it's on. */
    private static boolean beenHere;
    private boolean unlit, arriving;

    private FragmentBooksBinding b;
    private ShelfAdapter adapter;
    private BooksOnTable table;
    private final BookRepository books = new BookRepository();
    @Nullable private Call<BookPage> inFlight;
    @NonNull private String tab = BookRepository.TAB_UPDATED;
    @Nullable private String cursor;
    private boolean end = false;
    private boolean loading = false;
    private long loadedAt = 0;
    private boolean animatedIn = false;
    /** The state under the shelves' names is a load error (its button retries). */
    private boolean errorShown = false;
    /** The latest book to come out with something new: on the table while I haven't started any. */
    @Nullable private Book latest;
    private float dp;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentBooksBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        dp = getResources().getDisplayMetrics().density;
        table = new BooksOnTable(b, this);
        dark();
        EdgeInsets.padTop(b.topBar);
        android.view.WindowInsets known = requireActivity().getWindow().getDecorView().getRootWindowInsets();
        if (known != null) {                                       // from the first frame on, when it's known already
            fold(known.getInsets(android.view.WindowInsets.Type.systemBars()).top + Math.round(48 * dp));
        }
        b.topBar.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (b != null && (bt != barBottom || r - l != or - ol)) v.post(() -> {
                if (b != null) fold(b.topBar.getHeight());
            });
        });
        in.mohammad.ramiz.confess.ui.home.NavBar.reserveSpace(b.list);   // clears the floating bar
        tab = requireContext().getSharedPreferences(PREFS, 0).getString(KEY_TAB, BookRepository.TAB_UPDATED);
        // Live theme (data/theme): banners under the table + the ambient effect.
        in.mohammad.ramiz.confess.ui.theme.ThemeSlot.above(b.banner, "books_top", null, getViewLifecycleOwner());
        in.mohammad.ramiz.confess.ui.theme.AmbientEffect.attach(b.getRoot(), "books", getViewLifecycleOwner());

        adapter = new ShelfAdapter(this);
        adapter.setDark(ThemeTokens.superDark());
        LinearLayoutManager boards = new LinearLayoutManager(requireContext());
        b.list.setLayoutManager(boards);
        b.list.setAdapter(adapter);
        b.list.setItemAnimator(null);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0 && !loading && !end && boards.findLastVisibleItemPosition() >= adapter.getItemCount() - 3) load(false);
                read(dy);
            }
        });
        int[] was = {0};
        b.appBar.addOnOffsetChangedListener((bar, offset) -> {
            onMove();
            read(was[0] - offset);
            was[0] = offset;
        });

        b.refresh.setOnRefreshListener(() -> {
            renderContinuing();
            load(true);
            b.room.sway(4);
        });
        b.refresh.setOnChildScrollUpCallback((parent, child) -> b != null && (b.appBar.getTop() < 0 || b.list.canScrollVertically(-1)));
        b.write.setOnClickListener(v -> Nav.myBooks(requireContext()));
        b.search.setOnClickListener(v -> Nav.search(requireContext()));
        TextView[] names = names();
        for (int i = 0; i < names.length; i++) {
            String to = SHELVES[i];
            // Large letters, but all three names always fit beside each other, in the bar too
            names[i].setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.min(names[i].getTextSize(), 27 * dp));
            names[i].setOnClickListener(v -> {
                if (to.equals(tab)) scrollToTop();
                else onTab(to);
            });
        }
        showTab(false);

        unlit = !beenHere && state == null && Motion.enabled();
        if (unlit) {                                               // dark until one is in it
            b.room.unlit();
            b.table.setAlpha(0f);
            b.reading.setAlpha(0f);
        }
        BookPage updated = BookRepository.savedShelf(BookRepository.TAB_UPDATED);
        if (updated != null) latest = updated.books.get(0);
        renderContinuing();
        showSaved();
        load(true);
    }

    /** The shelf as it was last time, at once (the fresh one replaces it). */
    private boolean showingSaved = false;

    private void showSaved() {
        BookPage saved = BookRepository.savedShelf(tab);
        showingSaved = saved != null;
        if (saved == null) return;
        adapter.setBooks(saved.books, false);
        enter();
    }

    /** The first books of a shelf: they come up, or in from the side of the name that was tapped. */
    private void enter() {
        if (side != 0) {
            slideIn();
        } else if (!animatedIn) {
            Motion.enterList(b.list);
        }
        animatedIn = true;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (b == null || isHidden()) return;
        dark();
        arrive();
        renderContinuing();                                        // back from the reader: new place
        BookOpening.back(requireActivity(), () -> b == null ? null : table.centreCover());   // and the book closes into its cover
        if (SystemClock.elapsedRealtime() - loadedAt > STALE_MS) load(true);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && b != null) {
            renderContinuing();
            if (SystemClock.elapsedRealtime() - loadedAt > STALE_MS) load(true);
        }
    }

    /** Home: tapping the Books tab again. */
    public void scrollToTop() {
        if (b == null) return;
        b.appBar.setExpanded(true, true);
        b.list.smoothScrollToPosition(0);
    }

    private void dark() {
        boolean on = ThemeTokens.superDark();
        b.room.setDark(on);
        table.setDark(on);
        if (adapter != null) adapter.setDark(on);
    }

    /** One comes in: the lamp goes on, and the books are put on the table. */
    private void arrive() {
        beenHere = true;
        if (!unlit || arriving) return;
        arriving = true;
        b.room.lightUp();
        b.table.setTranslationY(-26 * dp);
        b.table.animate().alpha(1f).translationY(0f).setStartDelay(200).setDuration(700).setInterpolator(Motion.ARRIVE).withLayer().withEndAction(() -> {
            unlit = false;
            onMove();
        }).start();
        b.reading.animate().alpha(1f).setStartDelay(400).setDuration(400).start();
    }

    // ── The page moves ───────────────────────────────────────────────────────

    /** The bottom of the bar: the status bar and 48 under it. */
    private int barBottom;
    /** How far the page is pulled down. */
    private float pulled, peak;

    /** The bar's height is known: the table's books go where the room has its table, and the header folds up to the bar. */
    private void fold(int bottom) {
        int w = b.getRoot().getWidth() > 0 ? b.getRoot().getWidth() : getResources().getDisplayMetrics().widthPixels;
        float u = ReadingRoom.unit(w, dp);
        int drop = ReadingRoom.drop(bottom, u), soft = Math.round(24 * dp);
        barBottom = bottom;
        b.room.setDrop(drop);
        table.fit(u);
        int top = drop + Math.round(92 * u);                         // where the books' row starts, in the room's own units
        if (b.above.getPaddingTop() != top) b.above.setPadding(0, top, 0, 0);
        b.header.setMinimumHeight(bottom);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) b.shade.getLayoutParams();
        if (lp.height != bottom + soft) {
            lp.height = bottom + soft;
            lp.bottomMargin = -soft;
            lp.topMargin = -bottom;                                  // it must never make the header taller
            b.shade.setLayoutParams(lp);
        }
        b.refresh.setBelow(bottom, px -> {
            if (b == null) return;
            if (px > pulled) {
                peak = Math.max(peak, px);
            } else if (peak > 24 * dp && px < peak * .6f) {          // let go: the lamp swings
                b.room.sway(6);
                peak = 0f;
            }
            pulled = px;
            onMove();
        });
        b.getRoot().post(this::onMove);
    }

    /** Everything that follows the scroll. Only moves and fades: nothing is laid out or drawn again. */
    /** Down along the shelves the dock closes, a little way up it's back. */
    private void read(int by) {
        if (b == null || by == 0) return;
        in.mohammad.ramiz.confess.ui.home.HomeActivity.reading(getActivity(), in.mohammad.ramiz.confess.ui.home.NavBar.BOOKS, by,
                b.list.canScrollVertically(-1) ? Integer.MAX_VALUE : -b.appBar.getTop());
    }

    private void onMove() {
        if (b == null || barBottom == 0) return;
        float range = Math.max(1, b.appBar.getTotalScrollRange()), y = -b.appBar.getTop(), left = range - y;

        b.room.setTranslationY(-y * .5f);
        b.room.setPivotX(b.room.getWidth() / 2f);
        b.room.setPivotY(0f);
        b.room.setScaleX(1f + .0012f * pulled / dp);
        b.room.setScaleY(b.room.getScaleX());
        float seen = 1f - part(y - range * .13f, range * .67f);
        b.room.setAlpha(seen);
        b.room.setVisibility(seen > 0f ? View.VISIBLE : View.INVISIBLE);
        // The books go out under the bar
        if (!unlit) b.table.setAlpha(1f - part(y - 20 * dp, 150 * dp));
        b.words.setAlpha(1f - part(y - (b.words.getTop() + b.reading.getTop() - barBottom - 46 * dp), 40 * dp));
        b.read.setAlpha(1f - part(y - (b.read.getTop() + b.reading.getTop() - barBottom - 46 * dp), 40 * dp));

        float word = 1f - part(146 * dp - left, 60 * dp);
        b.title.setAlpha(word);
        b.title.setVisibility(word > 0f ? View.VISIBLE : View.INVISIBLE);
        b.shade.setAlpha(part(96 * dp - left, 70 * dp));

        // The three names end in the bar by themselves; on the last bit they get small
        float in = part(86 * dp - left, 86 * dp), size = 1f - .22f * in;
        b.tabs.setPivotX(8 * dp);
        b.tabs.setPivotY(b.tabs.getHeight() / 2f);
        b.tabs.setScaleX(size);
        b.tabs.setScaleY(size);
    }

    private static float part(float of, float all) {
        return all <= 0f ? (of > 0f ? 1f : 0f) : Math.max(0f, Math.min(1f, of / all));
    }

    // ── On the table ─────────────────────────────────────────────────────────

    private void renderContinuing() {
        Me me = SessionManager.get().cachedMe();
        List<ReadingShelf.Entry> list = ReadingShelf.get(requireContext(), me == null ? null : me.id).recent();
        if (list.size() > 10) list = list.subList(0, 10);
        table.show(list, latest);
        if (adapter != null) adapter.setOnTable(list.isEmpty() && latest != null && BookRepository.TAB_UPDATED.equals(tab) ? latest.bookId : null);
    }

    @Override
    public void onRead(@NonNull String bookId, @Nullable BookCoverView cover) {
        Haptics.click(requireContext());
        BookOpening.read(requireActivity(), cover, bookId, 0);
    }

    // ── The shelves ──────────────────────────────────────────────────────────

    private void load(boolean reset) {
        if (b == null) return;
        if (reset) {
            if (inFlight != null) inFlight.cancel();
            cursor = null;
            end = false;
        } else if (loading || end) {
            return;
        }
        loading = true;
        adapter.setLoading(!b.refresh.isRefreshing() && !(reset && showingSaved));
        final String forTab = tab;
        inFlight = books.list(forTab, reset ? null : cursor, new ApiCallback<BookPage>() {
            @Override
            public void onSuccess(BookPage page) {
                if (b == null || !forTab.equals(tab)) return;
                loading = false;
                loadedAt = SystemClock.elapsedRealtime();
                b.refresh.setRefreshing(false);
                errorShown = false;
                boolean first = reset && !showingSaved;
                if (reset) {
                    showingSaved = false;
                    BookRepository.saveShelf(forTab, page);
                    if (BookRepository.TAB_UPDATED.equals(forTab)) {
                        latest = page.books.isEmpty() ? null : page.books.get(0);
                        renderContinuing();
                    }
                }
                cursor = page.nextCursor;
                end = page.nextCursor == null;
                adapter.setLoading(false);
                if (reset && page.books.isEmpty()) {
                    adapter.setState(emptyState());
                } else {
                    adapter.setBooks(page.books, !reset);
                }
                if (first) enter();
            }

            @Override
            public void onError(ApiException e) {
                if (b == null || !forTab.equals(tab)) return;
                loading = false;
                b.refresh.setRefreshing(false);
                adapter.setLoading(false);
                if (reset && showingSaved) {
                    // Offline: keep the saved shelf (pull to try again).
                } else if (reset) {
                    errorShown = true;
                    adapter.setState(new ShelfAdapter.State(R.drawable.letty_pose_sleepy, R.string.books_away_title,
                            e.isOffline() ? R.string.books_away_offline : R.string.error_generic, R.string.action_retry));
                    if (side != 0) slideIn();
                }
            }
        });
    }

    @NonNull
    private ShelfAdapter.State emptyState() {
        if (BookRepository.TAB_LIBRARY.equals(tab)) {
            return new ShelfAdapter.State(R.drawable.letty_pose_chai, R.string.books_shelf_empty, R.string.books_shelf_empty_body, R.string.books_see_updated);
        }
        return new ShelfAdapter.State(R.drawable.letty_pose_peek, R.string.books_empty_title, R.string.books_empty_body, R.string.books_empty_write);
    }

    @Override
    public void onBook(@NonNull Book book) {
        Nav.book(requireContext(), book.bookId);
    }

    @NonNull
    private TextView[] names() {
        return new TextView[]{b.tabLibrary, b.tabUpdated, b.tabNew};
    }

    private static int place(@NonNull String tab) {
        for (int i = 0; i < SHELVES.length; i++) if (SHELVES[i].equals(tab)) return i;
        return 1;
    }

    /** The chosen name is lit, and the ladder stands at its shelf. */
    private void showTab(boolean animate) {
        int at = place(tab);
        TextView[] names = names();
        for (int i = 0; i < names.length; i++) names[i].setSelected(i == at);
        b.room.ladderTo(at, animate);
    }

    /** Which side the other shelf comes from: 1 = right, -1 = left, 0 = not switching. */
    private int side;

    private void onTab(@NonNull String next) {
        Haptics.tick(requireContext());
        side = place(next) > place(tab) ? 1 : -1;
        tab = next;
        requireContext().getSharedPreferences(PREFS, 0).edit().putString(KEY_TAB, next).apply();
        showTab(true);
        b.list.stopScroll();
        b.list.scrollToPosition(0);
        errorShown = false;
        adapter.setLoading(false);
        adapter.setBooks(java.util.Collections.emptyList(), false);
        renderContinuing();
        showSaved();
        load(true);
    }

    private void slideIn() {
        int from = side;
        side = 0;
        if (!Motion.enabled()) return;
        b.list.animate().cancel();
        b.list.setTranslationX(70 * dp * from);
        b.list.setAlpha(0f);
        b.list.animate().translationX(0f).alpha(1f).setDuration(460).setInterpolator(Motion.ARRIVE).withLayer().start();
    }

    @Override
    public void onStateAction() {
        if (errorShown) {
            load(true);                                            // "Try again"
        } else if (BookRepository.TAB_LIBRARY.equals(tab)) {
            onTab(BookRepository.TAB_UPDATED);                     // empty library: what's updated
        } else {
            Nav.myBooks(requireContext());
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (inFlight != null) inFlight.cancel();
        b = null;
    }
}
