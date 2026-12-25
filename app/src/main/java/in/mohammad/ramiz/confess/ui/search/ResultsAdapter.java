package in.mohammad.ramiz.confess.ui.search;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.SearchResult;
import in.mohammad.ramiz.confess.data.model.UserSummary;
import in.mohammad.ramiz.confess.databinding.ItemPersonBinding;
import in.mohammad.ramiz.confess.databinding.ItemSearchBookBinding;
import in.mohammad.ramiz.confess.databinding.ItemSearchConfessionBinding;
import in.mohammad.ramiz.confess.databinding.ItemSearchHeaderBinding;
import in.mohammad.ramiz.confess.databinding.ItemSearchTopicBinding;
import in.mohammad.ramiz.confess.ui.feed.Moods;

/**
 * Search results, Instagram-style: section headers with "See all" (Top), people, topics (moods /
 * letters), books, and confessions with the searched words in amber.
 */
final class ResultsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface Listener {
        void onPerson(@NonNull UserSummary u);
        void onTopic(@NonNull SearchResult.Topic t);
        void onBook(@NonNull Book b);
        void onConfession(@NonNull Post p);
        void onSeeAll(@NonNull String type);
    }

    static final int HEADER = 0, PERSON = 1, TOPIC = 2, BOOK = 3, POST = 4;

    /** One line: a header (title + the tab "See all" opens) or a result. */
    static final class Row {
        final int type;
        @Nullable final Object item;
        @Nullable final String title, seeAll;

        private Row(int type, @Nullable Object item, @Nullable String title, @Nullable String seeAll) {
            this.type = type;
            this.item = item;
            this.title = title;
            this.seeAll = seeAll;
        }

        static Row header(@NonNull String title, @Nullable String seeAll) { return new Row(HEADER, null, title, seeAll); }
        static Row of(int type, @NonNull Object item) { return new Row(type, item, null, null); }
    }

    private final Listener listener;
    private final List<Row> rows = new ArrayList<>();
    /** The words to light up in confession text. */
    private String query = "";

    ResultsAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    void set(@NonNull List<Row> list, @NonNull String q) {
        rows.clear();
        rows.addAll(list);
        query = q;
        notifyDataSetChanged();
    }

    void append(@NonNull List<Row> more) {
        int at = rows.size();
        rows.addAll(more);
        notifyItemRangeInserted(at, more.size());
    }

    boolean isEmpty() {
        return rows.isEmpty();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (type) {
            case HEADER: return new VH<>(ItemSearchHeaderBinding.inflate(inf, parent, false));
            case PERSON: return new VH<>(ItemPersonBinding.inflate(inf, parent, false));
            case TOPIC: return new VH<>(ItemSearchTopicBinding.inflate(inf, parent, false));
            case BOOK: return new VH<>(ItemSearchBookBinding.inflate(inf, parent, false));
            default: return new VH<>(ItemSearchConfessionBinding.inflate(inf, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row r = rows.get(position);
        Object b = ((VH<?>) holder).b;
        Context ctx = holder.itemView.getContext();
        switch (r.type) {
            case HEADER: {
                ItemSearchHeaderBinding h = (ItemSearchHeaderBinding) b;
                h.title.setText(r.title);
                h.seeAll.setVisibility(r.seeAll == null ? View.GONE : View.VISIBLE);
                h.seeAll.setOnClickListener(v -> { if (r.seeAll != null) listener.onSeeAll(r.seeAll); });
                break;
            }
            case PERSON: {
                ItemPersonBinding h = (ItemPersonBinding) b;
                UserSummary u = (UserSummary) r.item;
                h.avatar.setAvatar(u.avatar);
                h.avatar.setStoryAlias(u.alias);
                h.alias.setText("@" + u.alias);
                boolean about = u.about != null && !u.about.trim().isEmpty();
                h.about.setVisibility(about ? View.VISIBLE : View.GONE);
                h.about.setText(about ? u.about.trim() : "");
                h.row.setOnClickListener(v -> listener.onPerson(u));
                break;
            }
            case TOPIC: {
                ItemSearchTopicBinding h = (ItemSearchTopicBinding) b;
                SearchResult.Topic t = (SearchResult.Topic) r.item;
                boolean mood = SearchResult.Topic.MOOD.equals(t.kind) && t.mood != null;
                h.badge.setText(mood ? Moods.emoji(t.mood) : "✉");
                h.title.setText(t.label);
                h.subtitle.setText(ctx.getString(mood ? R.string.search_topic_count : R.string.search_letters_count, t.count));
                h.row.setOnClickListener(v -> listener.onTopic(t));
                break;
            }
            case BOOK: {
                ItemSearchBookBinding h = (ItemSearchBookBinding) b;
                Book bk = (Book) r.item;
                String alias = bk.author != null ? bk.author.alias : "";
                h.cover.set(bk.cover, bk.title, alias);
                h.title.setText(bk.title);
                h.meta.setText(ctx.getString(R.string.search_book_meta, alias, bk.chapterCount));
                h.row.setOnClickListener(v -> listener.onBook(bk));
                break;
            }
            default: {
                ItemSearchConfessionBinding h = (ItemSearchConfessionBinding) b;
                Post p = (Post) r.item;
                String alias = p.author != null ? p.author.alias : "";
                h.avatar.setAvatar(p.author != null ? p.author.avatar : null);
                h.alias.setText(alias);
                h.time.setText(Formats.relative(p.createdAt));
                boolean mood = p.mood != null && !p.mood.isEmpty();
                h.mood.setVisibility(mood ? View.VISIBLE : View.GONE);
                if (mood) {
                    h.mood.setText(Moods.label(p.mood));
                    int c = in.mohammad.ramiz.confess.ui.components.PageLightView.moodText(p.mood);
                    h.mood.setTextColor(ContextCompat.getColor(ctx, c == 0 ? R.color.text_secondary : c));
                }
                boolean letter = p.letterTo != null && !p.letterTo.isEmpty();
                h.to.setVisibility(letter ? View.VISIBLE : View.GONE);
                if (letter) h.to.setText(highlight(ctx, ctx.getString(R.string.search_letter_to, p.letterTo)));
                if (p.sensitive && !p.isMine) {
                    h.text.setText(R.string.search_sensitive);
                    h.text.setTextColor(ContextCompat.getColor(ctx, R.color.text_muted));
                } else {
                    h.text.setText(highlight(ctx, p.text == null ? "" : p.text));
                    h.text.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
                }
                h.row.setOnClickListener(v -> listener.onConfession(p));
            }
        }
    }

    /** The searched words in bold amber, every time they appear. */
    @NonNull
    private CharSequence highlight(@NonNull Context ctx, @NonNull String text) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.length() < 2) return text;
        String low = text.toLowerCase(Locale.ROOT);
        SpannableString out = new SpannableString(text);
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        for (int i = low.indexOf(q); i >= 0; i = low.indexOf(q, i + q.length())) {
            out.setSpan(new ForegroundColorSpan(amber), i, i + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new StyleSpan(Typeface.BOLD), i, i + q.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    static final class VH<B extends androidx.viewbinding.ViewBinding> extends RecyclerView.ViewHolder {
        final B b;

        VH(@NonNull B b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
