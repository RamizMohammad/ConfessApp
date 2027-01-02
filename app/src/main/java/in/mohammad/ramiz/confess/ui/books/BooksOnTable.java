package in.mohammad.ramiz.confess.ui.books;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.books.ReadingShelf;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.databinding.FragmentBooksBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The books I'm in the middle of, on the table of the reading room: one stands in the lamp's light, the ones beside it
 * stand back in the dark and lean a little. A swipe brings another into the light. What's under it (title, chapter,
 * button) is always that one's. Before I've started any, the latest book to come out with something new stands there.
 */
final class BooksOnTable {

    interface Listener {
        /** Read on (or start): {@code cover} is its cover on screen, for the opening. */
        void onRead(@NonNull String bookId, @Nullable BookCoverView cover);

        /** The book that isn't started was tapped: its own page. */
        void onBook(@NonNull Book book);
    }

    /** In the room's units: a cover, the space between two, how high the row is and where the books start in it. */
    private static final float COVER = 138, GAP = 22, HIGH = 246, TOP = 14;
    private static final float SMALLER = .24f, DARKER = .45f, LEAN = 3f;

    private static final class One {
        final String id, title, alias, where, button;
        final int cover;
        final float read;
        @Nullable final Book fresh;

        One(String id, String title, String alias, String where, String button, int cover, float read, @Nullable Book fresh) {
            this.id = id;
            this.title = title;
            this.alias = alias;
            this.where = where;
            this.button = button;
            this.cover = cover;
            this.read = read;
            this.fresh = fresh;
        }
    }

    private final FragmentBooksBinding b;
    private final Listener listener;
    private final LinearLayoutManager line;
    private final Context c;
    private List<One> items = new ArrayList<>();
    @NonNull private String shown = "";
    private int centre = -1;
    private float u = 1;
    private boolean dark;

    BooksOnTable(@NonNull FragmentBooksBinding b, @NonNull Listener listener) {
        this.b = b;
        this.listener = listener;
        c = b.getRoot().getContext();
        line = new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false);
        b.table.setLayoutManager(line);
        b.table.setItemAnimator(null);
        new PagerSnapHelper().attachToRecyclerView(b.table);
        b.table.setAdapter(new Covers());
        b.table.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(() -> fit(u));
            stand();
        });
        b.table.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                stand();
            }
        });
        b.read.setOnClickListener(v -> {
            if (centre >= 0 && centre < items.size()) listener.onRead(items.get(centre).id, centreCover());
        });
    }

    /** One unit of the room, in pixels. */
    void fit(float unit) {
        u = unit;
        RecyclerView t = b.table;
        int tall = Math.round(HIGH * u), side = Math.max(0, Math.round((t.getWidth() - (COVER + GAP) * u) / 2f)), top = Math.round(TOP * u) - Math.round(COVER * u * .11f);
        boolean other = t.getLayoutParams().height != tall;
        if (other) {
            t.getLayoutParams().height = tall;
            t.requestLayout();
        }
        if (t.getPaddingLeft() == side && t.getPaddingTop() == Math.max(0, top) && !other) return;
        t.setPadding(side, Math.max(0, top), side, 0);               // each can stand in the middle
        if (t.getAdapter() != null) t.getAdapter().notifyDataSetChanged();
        line.scrollToPositionWithOffset(Math.max(0, centre), 0);
    }

    void setDark(boolean on) {
        if (dark == on) return;
        dark = on;
        stand();
    }

    boolean isEmpty() {
        return items.isEmpty();
    }

    /** The books I'm in. {@code latest}: what stands there while there are none; null = nothing. */
    void show(@NonNull List<ReadingShelf.Entry> mine, @Nullable Book latest) {
        List<One> now = new ArrayList<>();
        StringBuilder same = new StringBuilder();
        for (ReadingShelf.Entry e : mine) {
            now.add(new One(e.bookId, e.title, e.alias, c.getString(R.string.books_where, e.chapterIndex, Math.max(e.chapterIndex, e.chapters), e.alias),
                    c.getString(R.string.book_continue, e.chapterNo), e.cover, e.bookProgress(), null));
        }
        if (now.isEmpty() && latest != null) {
            String by = latest.author == null ? "" : latest.author.alias;
            now.add(new One(latest.bookId, latest.title, by, c.getString(R.string.books_latest_by, by), c.getString(R.string.book_start), latest.cover, -1, latest));
        }
        for (One o : now) same.append(o.id).append(o.title).append(o.cover).append(o.read < 0).append('|');
        items = now;
        b.reading.setVisibility(now.isEmpty() ? View.GONE : View.VISIBLE);
        if (!same.toString().equals(shown)) {                        // other books, or another one first: start there
            shown = same.toString();
            centre = -1;
            if (b.table.getAdapter() != null) b.table.getAdapter().notifyDataSetChanged();
            line.scrollToPositionWithOffset(0, 0);
            pick(0, false);
            return;
        }
        for (int i = 0; i < b.table.getChildCount(); i++) {          // the ribbons hang where I am now
            View v = b.table.getChildAt(i);
            int at = b.table.getChildAdapterPosition(v);
            if (at >= 0 && at < items.size()) ((StandingBook) v).setRead(items.get(at).read);
        }
        pick(Math.max(0, Math.min(centre, now.size() - 1)), true);
    }

    /** The cover in the light, while it's laid out. */
    @Nullable
    BookCoverView centreCover() {
        View v = line.findViewByPosition(centre);
        return v instanceof StandingBook ? ((StandingBook) v).cover : null;
    }

    /** Each book's size, lean and light by how far it is from the middle. */
    private void stand() {
        float mid = b.table.getWidth() / 2f, step = (COVER + GAP) * u, best = Float.MAX_VALUE;
        int at = centre;
        for (int i = 0; i < b.table.getChildCount(); i++) {
            StandingBook v = (StandingBook) b.table.getChildAt(i);
            float off = v.getLeft() + COVER * u / 2f - mid, d = Math.abs(off), f = Math.min(1f, d / step);
            v.setPivotX(COVER * u / 2f);
            v.setPivotY(v.getHeight());
            v.setScaleX(1f - SMALLER * f);
            v.setScaleY(1f - SMALLER * f);
            v.setRotation(Math.max(-1f, Math.min(1f, off / step)) * LEAN);
            v.setShade(Math.max(dark ? .28f : 0f, DARKER * f));
            if (d < best) {
                best = d;
                at = b.table.getChildAdapterPosition(v);
            }
        }
        if (at != centre && at >= 0 && at < items.size()) {
            if (centre >= 0) Haptics.tick(c);
            pick(at, false);
        }
    }

    private void pick(int at, boolean again) {
        if (at < 0 || at >= items.size() || at == centre && !again) return;
        boolean fade = centre >= 0 && at != centre && Motion.enabled();
        centre = at;
        One o = items.get(at);
        b.bookTitle.setText(o.title);
        b.where.setText(o.where);
        b.read.setText(o.button);
        if (!fade) return;
        for (View v : new View[]{b.bookTitle, b.where}) {
            v.setAlpha(0f);
            v.animate().alpha(1f).setDuration(200).start();
        }
    }

    private final class Covers extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new RecyclerView.ViewHolder(new StandingBook(c)) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            One o = items.get(position);
            StandingBook v = (StandingBook) h.itemView;
            int wide = Math.round(COVER * u), gap = Math.round(GAP * u / 2f);
            v.size(wide, 14 * c.getResources().getDisplayMetrics().density);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = gap;
            lp.rightMargin = gap - Math.round(wide * .05f);          // the pages stand in the gap
            v.setLayoutParams(lp);
            v.cover.setVisibility(View.VISIBLE);
            v.cover.set(o.cover, o.title, o.alias);
            in.mohammad.ramiz.confess.core.Seen.watch(v.cover, in.mohammad.ramiz.confess.core.Seen.BOOK, o.id, false);   // mine isn't counted by the server
            v.setRead(o.read < 0 ? -1 : o.read);
            v.setContentDescription(o.title);
            v.cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            v.setOnClickListener(x -> {
                int at = h.getBindingAdapterPosition();
                if (at < 0 || at >= items.size()) return;
                One one = items.get(at);
                if (at != centre) b.table.smoothScrollBy(Math.round(v.getLeft() + COVER * u / 2f - b.table.getWidth() / 2f), 0);
                else if (one.fresh != null) listener.onBook(one.fresh);
                else listener.onRead(one.id, v.cover);
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
