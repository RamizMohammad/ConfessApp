package in.mohammad.ramiz.confess.ui.feed;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.databinding.ItemBurstSliderBinding;
import in.mohammad.ramiz.confess.databinding.ItemBurstStackBinding;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.databinding.ItemFeedFooterBinding;
import in.mohammad.ramiz.confess.ui.components.MoodColors;
import in.mohammad.ramiz.confess.ui.components.PaperTone;

/**
 * Paper cards + one footer row. Old: PostAdapter (notifyDataSetChanged on every page).
 * Uses DiffUtil, and a "felt" payload so a heart tap updates only the button.
 *
 * Bursts ({@link Bursts}): the feed sends one card per burst; it shows as a slider (swipe
 * through them, oldest first — fetched from the server a set at a time as you near the end,
 * see {@link BurstStore}) or, for more than three when the reader chose it, a stack card that
 * opens them full screen. The same adapter, in "pages" mode, fills a slider: plain cards at their
 * own height, no footer. The slider takes the height of the card on screen and grows / shrinks
 * smoothly while you swipe between a short one and a long one (like a photo carousel).
 *
 * Home adds two rows of its own: a note while there is no internet ({@link #setNote}) and, between
 * what's new since last time and what was already there, "That's everything new" ({@link #setSeen}).
 */
public class PostAdapter extends ListAdapter<PostAdapter.Row, RecyclerView.ViewHolder> {

    private static final int TYPE_POST = 1;
    private static final int TYPE_FOOTER = 2;
    private static final int TYPE_SLIDER = 3;
    private static final int TYPE_STACK = 4;
    private static final int TYPE_NOTE = 5;
    private static final int TYPE_MARK = 6;
    private static final int TYPE_GROUP = 7;
    /** Fewer new ones than this need no "That's everything new". */
    private static final int MARK_AFTER = 3;
    private static final String PAYLOAD_FELT = "felt", PAYLOAD_VIEWS = "views";

    /** What a burst row needs from the screen. */
    public interface BurstListener {
        /** The stack card was tapped: read them full screen, oldest first. */
        void onOpenBurst(@NonNull Bursts.Group group);

        /** A burst is on screen (the first time: ask how bursts should look). */
        void onBurstShown();
    }

    /** A list row: a confession, a burst, a line of Home's own, or the footer. */
    public static final class Row {
        @Nullable final Post post;
        @Nullable final Bursts.Group group;
        @Nullable final FeedState.Footer footer;
        /** A line over the first confession. */
        @Nullable final String note;
        /** A group in Whispers somebody told the feed about. */
        @Nullable final in.mohammad.ramiz.confess.data.model.Groups.Card told;

        private Row(@NonNull in.mohammad.ramiz.confess.data.model.Groups.Card told) {
            this.post = null;
            this.group = null;
            this.footer = null;
            this.note = null;
            this.told = told;
        }

        private Row(@Nullable Post post, @Nullable Bursts.Group group, @Nullable FeedState.Footer footer) {
            this(post, group, footer, null);
        }

        private Row(@Nullable Post post, @Nullable Bursts.Group group, @Nullable FeedState.Footer footer, @Nullable String note) {
            this.post = post;
            this.group = group;
            this.footer = footer;
            this.note = note;
            this.told = null;
        }

        /** "That's everything new": a row with nothing in it. */
        boolean mark() {
            return post == null && group == null && footer == null && note == null && told == null;
        }
    }

    private final PostCardBinder.Listener listener;
    private final Runnable onRetryMore;
    /** Pages of a slider: no bursts, no footer, cards fill the slider's height. */
    private final boolean pages;
    private int burstMode = Bursts.SLIDER;
    private String scope = PostRepository.SCOPE_ALL;
    @Nullable private BurstListener bursts;
    /** Which page each slider was left on (by burst), so a rebind doesn't jump back. */
    private final Map<String, Integer> sliderPage = new HashMap<>();
    @Nullable private List<Post> lastPosts;
    private FeedState.Footer lastFooter = FeedState.Footer.NONE;
    @Nullable private String note;
    private long seen;

    public PostAdapter(@NonNull PostCardBinder.Listener listener, @NonNull Runnable onRetryMore) {
        this(listener, onRetryMore, false);
    }

    private PostAdapter(@NonNull PostCardBinder.Listener listener, @NonNull Runnable onRetryMore, boolean pages) {
        super(DIFF);
        this.listener = listener;
        this.onRetryMore = onRetryMore;
        this.pages = pages;
    }

    /** Show bursts (feed only). {@code mode}: {@link Bursts#SLIDER} · STACK · SEPARATE. */
    public void setBursts(int mode, @Nullable BurstListener l) {
        bursts = l;
        setBurstMode(mode);
    }

    /** The reader changed how bursts look: redraw what's shown. */
    public void setBurstMode(int mode) {
        if (mode == burstMode) return;
        burstMode = mode;
        if (lastPosts != null) submit(lastPosts, lastFooter, null);
    }

    /** Everyone / Following: bursts are fetched with the same filter as the feed. */
    public void setScope(@NonNull String s) {
        scope = s;
    }

    /** A line over the first confession, from the next {@link #submit} on; null = none. */
    public void setNote(@Nullable String text) {
        note = text;
    }

    /** When the newest one they had already seen was made (ms), from the next {@link #submit} on; 0 = nothing to mark. */
    public void setSeen(long at) {
        seen = at;
    }

    private List<in.mohammad.ramiz.confess.data.model.Groups.Card> told = new ArrayList<>();
    @Nullable private in.mohammad.ramiz.confess.ui.groups.GroupCards.Listener toldTo;

    /** The groups that stand on the feed (newest first), each where it belongs by its time. */
    public void setTold(@NonNull List<in.mohammad.ramiz.confess.data.model.Groups.Card> groups,
                        @Nullable in.mohammad.ramiz.confess.ui.groups.GroupCards.Listener l) {
        told = groups;
        toldTo = l;
        if (lastPosts != null) submit(lastPosts, lastFooter, null);
    }

    public void submit(@NonNull List<Post> posts, @NonNull FeedState.Footer footer, @Nullable Runnable done) {
        lastPosts = posts;
        lastFooter = footer;
        boolean group = !pages && bursts != null && burstMode != Bursts.SEPARATE;
        List<Row> rows = new ArrayList<>(posts.size() + 3);
        boolean anyBurst = false, marked = seen == 0;
        int fresh = 0, next = 0;
        boolean tells = !pages && PostRepository.SCOPE_ALL.equals(scope);
        if (note != null && !posts.isEmpty()) rows.add(new Row(null, null, null, note));
        for (Post p : posts) {
            while (tells && next < told.size() && Formats.millis(told.get(next).toldAt) >= Formats.millis(p.createdAt)) rows.add(new Row(told.get(next++)));
            if (!marked && Formats.millis(p.createdAt) <= seen) {
                marked = true;
                if (fresh >= MARK_AFTER) rows.add(new Row(null, null, null));
            }
            fresh++;
            Bursts.Group g = group ? Bursts.of(p, scope) : null;
            if (g != null) {
                rows.add(new Row(null, g, null));
                anyBurst = true;
            } else {
                rows.add(new Row(p, null, null));
            }
        }
        if (tells && footer == FeedState.Footer.END) while (next < told.size()) rows.add(new Row(told.get(next++)));
        if (!pages && (footer != FeedState.Footer.NONE || !posts.isEmpty())) rows.add(new Row(null, null, footer));
        submitList(rows, done);
        if (anyBurst && bursts != null) bursts.onBurstShown();
    }

    /** Where the first confession (or burst) stands: 1 while there is a note over it. */
    public int firstPost() {
        return getItemCount() > 0 && getItem(0).note != null ? 1 : 0;
    }

    /** The confession on this row; null for a burst, the footer or no row. */
    @Nullable
    public String postIdAt(int position) {
        if (position < 0 || position >= getItemCount()) return null;
        Row r = getItem(position);
        return r.post == null ? null : r.post.postId;
    }

    @Override
    public int getItemViewType(int position) {
        Row r = getItem(position);
        if (r.post != null) return TYPE_POST;
        if (r.told != null) return TYPE_GROUP;
        if (r.group != null) return Bursts.asStack(r.group, burstMode) ? TYPE_STACK : TYPE_SLIDER;
        return r.note != null ? TYPE_NOTE : r.mark() ? TYPE_MARK : TYPE_FOOTER;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_POST) {
            ItemConfessionCardBinding b = ItemConfessionCardBinding.inflate(inf, parent, false);
            if (pages) {
                ViewGroup.LayoutParams lp = b.getRoot().getLayoutParams();
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;    // its own height, never stretched
            }
            return new PostHolder(b);
        }
        if (viewType == TYPE_SLIDER) return new SliderHolder(ItemBurstSliderBinding.inflate(inf, parent, false), parent);
        if (viewType == TYPE_STACK) return new StackHolder(ItemBurstStackBinding.inflate(inf, parent, false));
        if (viewType == TYPE_GROUP) return new GroupHolder(in.mohammad.ramiz.confess.databinding.ItemGroupCardBinding.inflate(inf, parent, false));
        if (viewType == TYPE_NOTE || viewType == TYPE_MARK) {
            return new PlainHolder(inf.inflate(viewType == TYPE_NOTE ? R.layout.item_feed_note : R.layout.item_feed_mark, parent, false));
        }
        return new FooterHolder(ItemFeedFooterBinding.inflate(inf, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = getItem(position);
        if (holder instanceof PostHolder && row.post != null) {
            PostCardBinder.bind(((PostHolder) holder).b, row.post, listener);
        } else if (holder instanceof SliderHolder && row.group != null) {
            ((SliderHolder) holder).bind(row.group);
        } else if (holder instanceof StackHolder && row.group != null) {
            ((StackHolder) holder).bind(row.group);
        } else if (holder instanceof GroupHolder && row.told != null) {
            in.mohammad.ramiz.confess.ui.groups.GroupCards.bind(((GroupHolder) holder).b, row.told, toldTo);
        } else if (holder instanceof FooterHolder) {
            bindFooter(((FooterHolder) holder).b, row.footer);
        } else if (row.note != null && holder.itemView instanceof android.widget.TextView) {
            ((android.widget.TextView) holder.itemView).setText(row.note);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        Row row = getItem(position);
        boolean felt = payloads.contains(PAYLOAD_FELT);
        if (holder instanceof PostHolder && row.post != null && (felt || payloads.contains(PAYLOAD_VIEWS))) {
            PostHolder h = (PostHolder) holder;
            PostCardBinder.bind(h.b, row.post, listener);         // rebinds click targets to the new Post
            if (felt) PostCardBinder.bindFelt(h.b, row.post, true);
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    // Burst rows follow their burst only while on screen (no leaks, no work off screen).
    @Override
    public void onViewAttachedToWindow(@NonNull RecyclerView.ViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        if (holder instanceof BurstStore.Listener) {
            BurstStore.listen((BurstStore.Listener) holder);
            if (holder instanceof SliderHolder) ((SliderHolder) holder).refresh();
            if (holder instanceof StackHolder) ((StackHolder) holder).refresh();
        }
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof BurstStore.Listener) BurstStore.unlisten((BurstStore.Listener) holder);
        super.onViewDetachedFromWindow(holder);
    }

    private void bindFooter(ItemFeedFooterBinding b, @Nullable FeedState.Footer footer) {
        FeedState.Footer f = footer == null ? FeedState.Footer.NONE : footer;
        b.loading.setVisibility(f == FeedState.Footer.LOADING || f == FeedState.Footer.NONE ? View.VISIBLE : View.GONE);
        b.error.setVisibility(f == FeedState.Footer.ERROR ? View.VISIBLE : View.GONE);
        b.end.setVisibility(f == FeedState.Footer.END ? View.VISIBLE : View.GONE);
        b.retry.setOnClickListener(v -> onRetryMore.run());
    }

    // ── Slider ────────────────────────────────────────────────────────────

    /**
     * A burst you swipe through, oldest first. Until its first set arrives it shows the card the
     * feed sent; then the loaded ones, and the next set is fetched as you near the end.
     */
    /** How long the slider waits after a layout before deciding its height (see SliderHolder.syncToScreen). */
    private static final long HEIGHT_SETTLE_MS = 2;

    final class SliderHolder extends RecyclerView.ViewHolder implements BurstStore.Listener {
        final ItemBurstSliderBinding b;
        final PostAdapter pagesAdapter;
        final LinearLayoutManager layout;
        @Nullable Bursts.Group group;
        @Nullable BurstStore.Entry entry;
        int page = 0;
        private int shownCount = 0;
        /** Each loaded card's height, in slider order. */
        private final List<Integer> pageHeights = new ArrayList<>();
        private final ViewGroup outer;
        @Nullable private ItemConfessionCardBinding probe;
        /** Measured card heights (by confession + what it shows), so each card is measured once. */
        private final Map<String, Integer> heights = new HashMap<>();
        private int measuredWidth = -1;
        /**
         * submitList applies a new list on a background thread, a moment later. Until it lands the
         * slider still shows the previous cards (often another burst's, when this holder was reused),
         * so nothing is measured or jumped to in between: heights read then belong to the wrong cards.
         */
        private boolean committing = false;
        private int submitGen = 0;
        /**
         * The paper / text look its pages were drawn with. The feed redraws its rows when the look
         * changes, but this slider's own adapter gets the same list back and sees "no change", so it
         * would keep pages in the old paper tone beside freshly redrawn cards. Compared on every bind.
         */
        private int lookDrawn = Integer.MIN_VALUE;

        SliderHolder(@NonNull ItemBurstSliderBinding b, @NonNull ViewGroup outer) {
            super(b.getRoot());
            this.b = b;
            this.outer = outer;
            pagesAdapter = new PostAdapter(listener, () -> { }, true);
            layout = new LinearLayoutManager(b.getRoot().getContext(), LinearLayoutManager.HORIZONTAL, false) {
                /** Cards are measured at their full height, not squeezed into the slider's current one
                 *  (mid-swipe the slider is between two heights; the taller card is clipped, not cut). */
                @Override
                public void measureChildWithMargins(@NonNull View child, int widthUsed, int heightUsed) {
                    RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) child.getLayoutParams();
                    int ws = getChildMeasureSpec(getWidth(), getWidthMode(),
                            getPaddingLeft() + getPaddingRight() + lp.leftMargin + lp.rightMargin + widthUsed,
                            lp.width, canScrollHorizontally());
                    int hs = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
                    child.measure(ws, hs);
                }

                /** The real cards are the truth: the off-screen estimate can be off (cold start before
                 *  the width is known, an image that loads late…), leaving a tall gap under a short card. */
                @Override
                public void onLayoutCompleted(RecyclerView.State state) {
                    super.onLayoutCompleted(state);
                    adoptRealHeights();
                    syncToScreen();
                }
            };
            b.pages.setLayoutManager(layout);
            b.pages.setAdapter(pagesAdapter);
            b.pages.setItemAnimator(null);
            b.pages.setNestedScrollingEnabled(false);
            new PagerSnapHelper().attachToRecyclerView(b.pages);
            b.pages.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                    if (dx > 0 && entry != null && layout.findLastVisibleItemPosition() >= shownCount - 2) {
                        BurstStore.want(entry, shownCount + 1);          // the next set, before you get there
                    }
                    // Only mid-swipe. RecyclerView also calls onScrolled(0, 0) after every layout pass,
                    // and pinning a height then (from an estimate) left gaps under / clipped cards at rest.
                    if (rv.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) followHeight();
                }

                @Override
                public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                    if (state != RecyclerView.SCROLL_STATE_IDLE) return;
                    int p = layout.findFirstCompletelyVisibleItemPosition();
                    if (p == RecyclerView.NO_POSITION) p = layout.findFirstVisibleItemPosition();
                    if (p == RecyclerView.NO_POSITION) return;
                    page = p;
                    if (group != null) sliderPage.put(group.id, p);
                    wrapHeight();
                    showPage();
                    syncToScreen();
                }
            });
        }

        /** Replace estimates with the laid-out cards' own heights. True when one changed. */
        boolean adoptRealHeights() {
            if (committing || pagesAdapter.getItemCount() != pageHeights.size()) return false;   // stale cards
            boolean changed = false;
            for (int i = 0; i < layout.getChildCount(); i++) {
                View c = layout.getChildAt(i);
                if (c == null) continue;
                int pos = layout.getPosition(c);
                if (pos < 0 || pos >= pageHeights.size() || pos >= pagesAdapter.getItemCount()) continue;
                ViewGroup.MarginLayoutParams m = c.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                        ? (ViewGroup.MarginLayoutParams) c.getLayoutParams() : null;
                int h = c.getMeasuredHeight() + (m == null ? 0 : m.topMargin + m.bottomMargin);
                if (h <= 0 || pageHeights.get(pos) == h) continue;
                pageHeights.set(pos, h);
                changed = true;
            }
            return changed;
        }

        /**
         * At rest the slider is exactly as tall as the card on screen — read from that card itself,
         * not from the estimates or the page index (either can be stale after the app comes back,
         * which left a tall empty gap under a short card). The counter follows the same card.
         */
        void syncToScreen() {
            // Decide a moment later (HEIGHT_SETTLE_MS), once the layout pass and any late size change
            // (an image, the reader's font) have landed; repeated calls collapse into one decision.
            b.pages.removeCallbacks(decider);
            b.pages.postDelayed(decider, HEIGHT_SETTLE_MS);
        }

        private final Runnable decider = this::decideHeight;

        private void decideHeight() {
            if (committing) return;                                  // the commit decides again
            if (b.pages.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) return;   // IDLE re-syncs
            int p = layout.findFirstCompletelyVisibleItemPosition();
            if (p == RecyclerView.NO_POSITION) p = layout.findFirstVisibleItemPosition();
            if (p == RecyclerView.NO_POSITION) return;
            View c = layout.findViewByPosition(p);
            if (c == null) return;
            ViewGroup.MarginLayoutParams m = c.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                    ? (ViewGroup.MarginLayoutParams) c.getLayoutParams() : null;
            int h = c.getMeasuredHeight() + (m == null ? 0 : m.topMargin + m.bottomMargin);
            if (h <= 0) return;
            if (p < pageHeights.size()) pageHeights.set(p, h);
            if (entry != null && !entry.posts.isEmpty() && p != page) {
                page = p;
                if (group != null) sliderPage.put(group.id, p);
                showPage();
            }
            wrapHeight();
        }

        /** Mid-swipe: between the two cards' heights, in step with the finger. */
        void followHeight() {
            int w = b.pages.getWidth();
            int p = layout.findFirstVisibleItemPosition();
            if (w <= 0 || p == RecyclerView.NO_POSITION) return;
            View v = layout.findViewByPosition(p);
            if (v == null) return;
            float f = Math.max(0f, Math.min(1f, -v.getLeft() / (float) w));
            int a = heightAt(p), z = heightAt(Math.min(p + 1, pageHeights.size() - 1));
            setHeight(Math.round(a + (z - a) * f));
        }

        int heightAt(int p) {
            if (pageHeights.isEmpty()) return 0;
            return pageHeights.get(Math.max(0, Math.min(p, pageHeights.size() - 1)));
        }

        /**
         * At rest the slider wraps the card on screen. Only that card is laid out once a swipe
         * settles, so RecyclerView's own measuring gives exactly its height. It also re-measures by
         * itself when the card changes size later (a GIF arriving, the reader's font, a new count).
         */
        void wrapHeight() {
            ViewGroup.LayoutParams lp = b.pages.getLayoutParams();
            if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                b.pages.setLayoutParams(lp);
            }
        }

        /** Mid-swipe only: a fixed height between the two cards' (see followHeight). */
        void setHeight(int height) {
            if (height <= 0) return;
            ViewGroup.LayoutParams lp = b.pages.getLayoutParams();
            if (lp.height != height) {
                lp.height = height;
                b.pages.setLayoutParams(lp);
            }
        }

        void bind(@NonNull Bursts.Group g) {
            boolean fresh = group == null || !group.id.equals(g.id);
            group = g;
            entry = g.entry();
            b.pages.setContentDescription(itemView.getContext().getString(R.string.cd_burst_pile, g.alias(), g.total));
            int paper = PaperTone.paper(itemView.getContext());
            b.edge1.setCardBackgroundColor(ColorUtils.blendARGB(paper, 0xFF000000, 0.11f));
            b.edge2.setCardBackgroundColor(ColorUtils.blendARGB(paper, 0xFF000000, 0.28f));
            // Paper tone, text tone, super dark or card text changed since these pages were drawn → redraw
            // them (and re-measure: a new text size changes every card's height).
            Context c = itemView.getContext();
            int look = PaperTone.stamp(c) * 1000 + CardText.stamp(c);
            if (lookDrawn != Integer.MIN_VALUE && look != lookDrawn) {
                heights.clear();
                pagesAdapter.notifyDataSetChanged();
            }
            lookDrawn = look;
            if (fresh) {
                Integer saved = sliderPage.get(g.id);
                page = saved == null ? 0 : saved;                       // oldest first
            }
            refresh();                       // jumps to the saved card once the list has landed
            BurstStore.want(entry, BurstStore.SET);
        }

        @Override
        public void onBurstChanged(@NonNull String key) {
            if (entry != null && entry.key.equals(key)) refresh();
        }

        /** What's loaded (or the feed's card until the first set comes), the height, the counter. */
        void refresh() {
            if (group == null || entry == null) return;
            List<Post> list = entry.posts.isEmpty() ? Collections.singletonList(group.head) : new ArrayList<>(entry.posts);
            shownCount = list.size();
            measure(list);                                           // estimates for the new list
            // Only the feed's card so far: it sits at 0 whatever page is saved.
            int target = entry.posts.isEmpty() ? 0 : Math.max(0, Math.min(page, shownCount - 1));
            if (!entry.posts.isEmpty()) page = target;
            wrapHeight();
            showPage();

            final int gen = ++submitGen;
            committing = true;
            pagesAdapter.submit(list, FeedState.Footer.NONE, () -> {
                if (gen != submitGen) return;                        // a newer list is on its way
                committing = false;
                // Now the cards are this burst's: go to the saved one (also when coming back to it),
                // and let the card on screen set the height.
                if (layout.findFirstCompletelyVisibleItemPosition() != target) {
                    layout.scrollToPositionWithOffset(target, 0);
                }
                wrapHeight();
                b.pages.requestLayout();                             // → onLayoutCompleted → real heights
                syncToScreen();
            });
        }

        /** "1 of 3" under the pile ("loading" at the edge of what's loaded). */
        void showPage() {
            if (entry == null || group == null) return;
            Context ctx = itemView.getContext();
            int total = Math.max(entry.total, shownCount);
            String counter = ctx.getString(R.string.burst_counter, Math.min(page + 1, total), total);
            if (entry.loading && page >= shownCount - 2) counter = ctx.getString(R.string.burst_counter_loading, counter);
            b.counter.setText(counter);
        }

        /** Each loaded card's natural height (measured once per card, kept in {@link #pageHeights}). */
        void measure(@NonNull List<Post> posts) {
            int width = b.pages.getWidth() > 0 ? b.pages.getWidth()
                    : outer.getWidth() > 0 ? outer.getWidth()
                    : itemView.getResources().getDisplayMetrics().widthPixels;
            if (width != measuredWidth) {
                heights.clear();
                measuredWidth = width;
            }
            if (probe == null) probe = ItemConfessionCardBinding.inflate(LayoutInflater.from(itemView.getContext()), b.pages, false);
            View card = probe.getRoot();
            ViewGroup.MarginLayoutParams m = card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                    ? (ViewGroup.MarginLayoutParams) card.getLayoutParams() : null;
            int mh = m == null ? 0 : m.leftMargin + m.rightMargin;
            int mv = m == null ? 0 : m.topMargin + m.bottomMargin;
            int ws = View.MeasureSpec.makeMeasureSpec(Math.max(1, width - mh), View.MeasureSpec.EXACTLY);
            int hs = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            pageHeights.clear();
            for (Post p : posts) {
                String key = p.postId + "|" + (p.text == null ? 0 : p.text.length()) + "|" + PostCardBinder.extrasSignature(p);
                Integer known = heights.get(key);
                if (known == null) {
                    PostCardBinder.bind(probe, p, listener);
                    card.measure(ws, hs);
                    known = card.getMeasuredHeight() + mv;
                    heights.put(key, known);
                }
                pageHeights.add(known);
            }
        }
    }

    // ── Stack ─────────────────────────────────────────────────────────────

    /** "@u1 made 217 confessions" + the first lines of the oldest → the burst reader. */
    final class StackHolder extends RecyclerView.ViewHolder implements BurstStore.Listener {
        final ItemBurstStackBinding b;
        @Nullable Bursts.Group group;
        @Nullable BurstStore.Entry entry;

        StackHolder(ItemBurstStackBinding b) {
            super(b.getRoot());
            this.b = b;
        }

        void bind(@NonNull Bursts.Group g) {
            group = g;
            entry = g.entry();
            Context ctx = itemView.getContext();
            Post newest = g.head;
            int paper = PaperTone.paper(ctx);
            b.card.setCardBackgroundColor(paper);
            b.read.setTextColor(MoodColors.accent(ctx));
            b.read.setIconTint(android.content.res.ColorStateList.valueOf(MoodColors.accent(ctx)));
            b.sheet1.setCardBackgroundColor(ColorUtils.blendARGB(paper, 0xFF000000, 0.07f));
            b.sheet2.setCardBackgroundColor(ColorUtils.blendARGB(paper, 0xFF000000, 0.14f));
            String alias = g.alias();
            b.avatar.setAvatar(newest.author != null ? newest.author.avatar : null);
            b.avatar.setStoryAlias(alias);
            b.alias.setText(alias);
            b.time.setText(Formats.ago(ctx, newest.createdAt));
            b.span.setText(R.string.burst_stack_sub);
            View.OnClickListener open = v -> {
                if (bursts != null && group != null) bursts.onOpenBurst(group);
            };
            b.card.setOnClickListener(open);
            b.read.setOnClickListener(open);
            View.OnClickListener author = v -> listener.onAuthor(newest);
            b.avatar.setOnClickListener(author);
            b.alias.setOnClickListener(author);
            refresh();
            BurstStore.want(entry, BurstStore.SET);                 // the oldest, for the preview (and a quick open)
        }

        @Override
        public void onBurstChanged(@NonNull String key) {
            if (entry != null && entry.key.equals(key)) refresh();
        }

        void refresh() {
            if (group == null || entry == null) return;
            Context ctx = itemView.getContext();
            int total = Math.max(entry.total, entry.posts.size());
            if (total <= 0) total = group.total;
            b.count.setText(String.valueOf(total));
            b.title.setText(ctx.getString(R.string.burst_stack_title, group.alias(), total));
            Post first = entry.posts.isEmpty() ? group.head : entry.posts.get(0);
            b.preview.setText(first.text == null ? "" : first.text.trim());
            b.card.setContentDescription(ctx.getString(R.string.cd_burst_stack, group.alias(), total));
            PaperTone.apply(b.card);
        }
    }

    // ── Holders ───────────────────────────────────────────────────────────

    /** A group in Whispers, on the same paper. */
    static final class GroupHolder extends RecyclerView.ViewHolder {
        final in.mohammad.ramiz.confess.databinding.ItemGroupCardBinding b;

        GroupHolder(@NonNull in.mohammad.ramiz.confess.databinding.ItemGroupCardBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    /** The note and the mark: nothing in them changes. */
    static final class PlainHolder extends RecyclerView.ViewHolder {
        PlainHolder(@NonNull View v) {
            super(v);
        }
    }

    static final class PostHolder extends RecyclerView.ViewHolder {
        final ItemConfessionCardBinding b;

        PostHolder(ItemConfessionCardBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    static final class FooterHolder extends RecyclerView.ViewHolder {
        final ItemFeedFooterBinding b;

        FooterHolder(ItemFeedFooterBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    // ── Diff ──────────────────────────────────────────────────────────────

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override
        public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) {
            if (a.post != null && b.post != null) return Objects.equals(a.post.postId, b.post.postId);
            if (a.group != null && b.group != null) return a.group.id.equals(b.group.id);
            if (a.told != null || b.told != null) return a.told != null && b.told != null && a.told.id.equals(b.told.id);
            // The one note, the one mark, the one footer
            return a.post == null && b.post == null && a.group == null && b.group == null
                    && a.mark() == b.mark() && (a.note == null) == (b.note == null);
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) {
            if (a.post != null && b.post != null) return same(a.post, b.post);
            if (a.told != null && b.told != null) return a.told.look().equals(b.told.look());
            if (a.group != null && b.group != null) {
                // What's inside comes from BurstStore; the row only changes with its head or size.
                return a.group.total == b.group.total && Objects.equals(a.group.head.postId, b.group.head.postId)
                        && a.group.scope.equals(b.group.scope);
            }
            return a.footer == b.footer && Objects.equals(a.note, b.note);
        }

        @Nullable
        @Override
        public Object getChangePayload(@NonNull Row a, @NonNull Row b) {
            if (a.post != null && b.post != null && sameExceptFelt(a.post, b.post)) {
                return PostCardBinder.sameFelt(a.post, b.post) ? PAYLOAD_VIEWS : PAYLOAD_FELT;
            }
            return null;
        }

        private boolean same(Post x, Post y) {
            return sameExceptFelt(x, y)
                    && PostCardBinder.sameFelt(x, y)
                    && Objects.equals(x.views, y.views);
        }

        private boolean sameExceptFelt(Post x, Post y) {
            return Objects.equals(x.text, y.text)
                    && PostCardBinder.extrasSignature(x).equals(PostCardBinder.extrasSignature(y))
                    && x.commentsEnabled == y.commentsEnabled
                    && x.commentCount == y.commentCount
                    && x.isMine == y.isMine
                    && Objects.equals(x.createdAt, y.createdAt)
                    && Objects.equals(x.author == null ? null : x.author.alias, y.author == null ? null : y.author.alias)
                    && Objects.equals(x.author == null ? null : x.author.avatar, y.author == null ? null : y.author.avatar);
        }
    };
}
