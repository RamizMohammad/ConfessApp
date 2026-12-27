package in.mohammad.ramiz.confess.ui.books;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.databinding.ItemBooksStateBinding;

/** The shelves under the table: boards with three books each | an empty one with what to do | boards still being filled. */
final class ShelfAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    interface Listener {
        void onBook(@NonNull Book book);

        void onStateAction();
    }

    private static final int SHELF = 0, STATE = 1, LOADING = 2;

    /** Letty on an empty board, and why it is empty. */
    static final class State {
        @DrawableRes final int letty;
        @StringRes final int title, body, action;

        State(@DrawableRes int letty, @StringRes int title, @StringRes int body, @StringRes int action) {
            this.letty = letty;
            this.title = title;
            this.body = body;
            this.action = action;
        }
    }

    private final Listener listener;
    private final List<Book> books = new ArrayList<>();
    /** The one that stands on the table isn't on the shelf right under it too. */
    @Nullable private String onTable;
    private List<Book> shelved = new ArrayList<>();
    @Nullable private State state;
    private boolean loading, dark;

    ShelfAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    void setDark(boolean on) {
        if (dark == on) return;
        dark = on;
        notifyDataSetChanged();
    }

    void setOnTable(@Nullable String bookId) {
        if (java.util.Objects.equals(onTable, bookId)) return;
        onTable = bookId;
        shelve();
        notifyDataSetChanged();
    }

    void setBooks(@NonNull List<Book> list, boolean append) {
        int was = boards();
        boolean waited = loading;
        if (!append) books.clear();
        books.addAll(list);
        state = null;
        shelve();
        if (append && !waited && was > 0) {                          // the last board gets the rest of its books
            notifyItemChanged(was - 1);
            notifyItemRangeInserted(was, boards() - was);
        } else {
            notifyDataSetChanged();
        }
    }

    void setState(@Nullable State s) {
        state = s;
        if (s != null) books.clear();
        shelve();
        notifyDataSetChanged();
    }

    void setLoading(boolean on) {
        if (loading == on) return;
        loading = on;
        int at = boards() + (state != null ? 1 : 0);
        if (on) notifyItemInserted(at);
        else notifyItemRemoved(at);
    }

    private void shelve() {
        shelved = new ArrayList<>(books);
        if (onTable != null && !shelved.isEmpty() && onTable.equals(shelved.get(0).bookId)) shelved.remove(0);
    }

    private int boards() {
        return (shelved.size() + ShelfRow.BOOKS - 1) / ShelfRow.BOOKS;
    }

    @Override
    public int getItemCount() {
        return boards() + (state != null ? 1 : 0) + (loading ? 1 : 0);
    }

    @Override
    public int getItemViewType(int position) {
        if (position < boards()) return SHELF;
        return state != null && position == boards() ? STATE : LOADING;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater in = LayoutInflater.from(parent.getContext());
        if (type == STATE) {
            ItemBooksStateBinding b = ItemBooksStateBinding.inflate(in, parent, false);
            return new Holder(b.getRoot(), b);
        }
        if (type == LOADING) return new Holder(in.inflate(R.layout.item_books_loading, parent, false), null);
        ShelfRow row = new ShelfRow(parent.getContext());
        row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return new Holder(row, null);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder.itemView instanceof ShelfRow) {
            ((ShelfRow) holder.itemView).show(shelved, position * ShelfRow.BOOKS, dark, listener::onBook);
            return;
        }
        ItemBooksStateBinding b = ((Holder) holder).state;
        if (b == null || state == null) return;
        b.letty.setImageResource(state.letty);
        b.title.setText(state.title);
        b.body.setText(state.body);
        b.action.setVisibility(state.action != 0 ? View.VISIBLE : View.GONE);
        if (state.action != 0) b.action.setText(state.action);
        b.action.setOnClickListener(v -> listener.onStateAction());
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        @Nullable final ItemBooksStateBinding state;

        Holder(@NonNull View v, @Nullable ItemBooksStateBinding state) {
            super(v);
            this.state = state;
        }
    }
}
