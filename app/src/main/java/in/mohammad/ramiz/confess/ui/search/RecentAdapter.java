package in.mohammad.ramiz.confess.ui.search;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.search.SearchHistory;
import in.mohammad.ramiz.confess.databinding.ItemSearchRecentBinding;

/**
 * Recent searches, each with ✕: people (aura · @alias · about), words (magnifier · text · "Search"),
 * books (book icon · title · "Book · by @alias") and topics (mood emoji or ✉ · label · "Topic").
 */
final class RecentAdapter extends RecyclerView.Adapter<RecentAdapter.Holder> {

    interface Listener {
        void onRecent(@NonNull SearchHistory.Entry e);
        void onRemove(@NonNull SearchHistory.Entry e);
    }

    private final Listener listener;
    private final List<SearchHistory.Entry> items = new ArrayList<>();

    RecentAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    void set(@NonNull List<SearchHistory.Entry> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    /** ✕: slide that row out, keep the rest in place. */
    void removeAt(int position) {
        if (position < 0 || position >= items.size()) return;
        items.remove(position);
        notifyItemRemoved(position);
    }

    int count() {
        return items.size();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemSearchRecentBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        SearchHistory.Entry e = items.get(position);
        h.b.emojiBadge.setVisibility(View.GONE);
        h.b.queryIcon.setImageResource(R.drawable.ic_search);
        if (SearchHistory.BOOK.equals(e.kind)) {
            h.b.avatar.setVisibility(View.GONE);
            h.b.queryIcon.setVisibility(View.VISIBLE);
            h.b.queryIcon.setImageResource(R.drawable.ic_book);
            h.b.title.setText(e.title);
            h.b.subtitle.setVisibility(View.VISIBLE);
            h.b.subtitle.setText(h.b.getRoot().getContext().getString(R.string.search_recent_book_sub,
                    e.alias == null ? "" : e.alias));
        } else if (SearchHistory.TOPIC.equals(e.kind)) {
            h.b.avatar.setVisibility(View.GONE);
            h.b.queryIcon.setVisibility(View.GONE);
            h.b.emojiBadge.setVisibility(View.VISIBLE);
            h.b.emojiBadge.setText(e.mood != null ? in.mohammad.ramiz.confess.ui.feed.Moods.emoji(e.mood) : "✉");
            h.b.title.setText(e.label);
            h.b.subtitle.setVisibility(View.VISIBLE);
            h.b.subtitle.setText(R.string.search_recent_topic_sub);
        } else if (e.isPerson()) {
            h.b.avatar.setVisibility(View.VISIBLE);
            h.b.queryIcon.setVisibility(View.GONE);
            h.b.avatar.setAvatar(e.avatar);
            h.b.avatar.setStoryAlias(e.alias);
            h.b.title.setText("@" + e.alias);
            boolean about = e.about != null && !e.about.trim().isEmpty();
            h.b.subtitle.setVisibility(about ? View.VISIBLE : View.GONE);
            h.b.subtitle.setText(about ? e.about.trim() : "");
        } else {
            h.b.avatar.setVisibility(View.GONE);
            h.b.queryIcon.setVisibility(View.VISIBLE);
            h.b.title.setText(e.text);
            h.b.subtitle.setVisibility(View.VISIBLE);
            h.b.subtitle.setText(R.string.search_recent_query_sub);
        }
        h.b.row.setOnClickListener(v -> listener.onRecent(e));
        h.b.remove.setOnClickListener(v -> {
            int at = h.getBindingAdapterPosition();
            if (at == RecyclerView.NO_POSITION) return;
            listener.onRemove(e);
            removeAt(at);
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemSearchRecentBinding b;

        Holder(ItemSearchRecentBinding b) {
            super(b.getRoot());
            this.b = b;
        }
    }
}
