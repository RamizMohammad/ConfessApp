package in.mohammad.ramiz.confess.ui.post;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Care;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.model.Comment;
import in.mohammad.ramiz.confess.data.model.Letters;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.databinding.ItemAnswerBinding;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.databinding.ItemDetailLineBinding;
import in.mohammad.ramiz.confess.databinding.ItemNextBinding;
import in.mohammad.ramiz.confess.databinding.ItemResponsesFooterBinding;
import in.mohammad.ramiz.confess.databinding.ItemResponsesHeaderBinding;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.dm.DmUi;
import in.mohammad.ramiz.confess.ui.dm.WhisperAnimator;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.feed.PostCardBinder;

/**
 * The letter (paper card), a number to call when its writer seems to be in danger, what happened next, the me-toos,
 * how many responses there are, the responses (a face and words, no boxes; the confession's writer answers on paper),
 * and a footer.
 */
public class DetailAdapter extends ListAdapter<DetailAdapter.Row, RecyclerView.ViewHolder> {

    public interface Listener extends PostCardBinder.Listener {
        void onResponseMore(@NonNull Comment c, @NonNull View anchor);

        void onResponseAuthor(@NonNull Comment c);

        void onRetryMore();

        /** Mine: say what happened next. */
        void onAddNext(@NonNull Post post);

        void onReport(@NonNull Post post);

        void onNextMore(@NonNull Letters.Update u, @NonNull View anchor);

        /** Me too, in my own words. */
        void onEcho(@NonNull Post post);
    }

    static final int T_POST = 1, T_HEADER = 2, T_RESPONSE = 3, T_FOOTER = 4,
            T_CARE = 5, T_NEXT = 6, T_ADD_NEXT = 7, T_ECHOES = 8, T_ECHO = 9, T_VOICE = 10;
    /** The server's most (next_service.MOST); and a confession is an hour old before it asks what came of it. */
    private static final int NEXT_MOST = 5;
    private static final long SETTLED_MS = 3_600_000L;

    static final class Row {
        final int type;
        @Nullable final Post post;
        @Nullable final Comment comment;
        final int count;
        @Nullable final PostDetailViewModel.Footer footer;
        final boolean closed;
        final boolean deletable;
        @Nullable Letters.Update update;

        Row(int type, @Nullable Post post, @Nullable Comment comment, int count,
            @Nullable PostDetailViewModel.Footer footer, boolean closed, boolean deletable) {
            this.type = type;
            this.post = post;
            this.comment = comment;
            this.count = count;
            this.footer = footer;
            this.closed = closed;
            this.deletable = deletable;
        }
    }

    private final Listener listener;

    public DetailAdapter(@NonNull Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    public void submit(@NonNull PostDetailViewModel.State s, @NonNull PostDetailViewModel vm, @Nullable Runnable done) {
        List<Row> rows = new ArrayList<>();
        if (s.post != null) {
            rows.add(new Row(T_POST, s.post, null, 0, null, false, false));
            if (s.post.voice != null && !s.post.isMine) rows.add(new Row(T_VOICE, s.post, null, 0, null, false, false));
            if (s.post.care) rows.add(new Row(T_CARE, s.post, null, 0, null, false, false));
            for (Letters.Update u : s.updates) {
                Row r = new Row(T_NEXT, s.post, null, 0, null, false, s.post.isMine);
                r.update = u;
                rows.add(r);
            }
            boolean chapter = s.post.chapter != null;
            if (s.post.isMine && !chapter && s.post.updateCount < NEXT_MOST
                    && System.currentTimeMillis() - Formats.millis(s.post.createdAt) > SETTLED_MS) {
                rows.add(new Row(T_ADD_NEXT, s.post, null, s.post.updateCount, null, false, false));
            }
            // Me too: a way to say it, or how many did. Nothing on my own while nobody has
            boolean may = !s.post.isMine && s.post.commentsEnabled && !s.echoed;
            if (!chapter && (may || s.post.echoCount > 0)) {
                rows.add(new Row(T_ECHOES, s.post, null, s.post.echoCount, null, !may, false));
                for (Comment c : s.echoes) rows.add(new Row(T_ECHO, null, c, 0, null, false, vm.canDelete(c)));
            }
            if (s.post.commentCount > 0 || !s.comments.isEmpty()) rows.add(new Row(T_HEADER, null, null, Math.max(s.post.commentCount, s.comments.size()), null, false, false));
            for (Comment c : s.comments) rows.add(new Row(T_RESPONSE, null, c, 0, null, false, vm.canDelete(c)));
            rows.add(new Row(T_FOOTER, null, null, s.comments.size(), s.footer, !s.post.commentsEnabled, false));
        }
        submitList(rows, done);
    }

    /** Adapter position of the last response (for scrolling to a new one). */
    public int lastResponsePosition() {
        for (int i = getItemCount() - 1; i >= 0; i--) if (getItem(i).type == T_RESPONSE) return i;
        return -1;
    }

    /** Position of the line over the responses; -1 while there are none. */
    public int headerPosition() {
        for (int i = 0; i < getItemCount(); i++) if (getItem(i).type == T_HEADER) return i;
        return -1;
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        switch (type) {
            case T_POST: return new Holder<>(ItemConfessionCardBinding.inflate(inf, parent, false));
            case T_HEADER: return new Holder<>(ItemResponsesHeaderBinding.inflate(inf, parent, false));
            case T_NEXT: return new Holder<>(ItemNextBinding.inflate(inf, parent, false));
            case T_CARE:
            case T_VOICE:
            case T_ADD_NEXT:
            case T_ECHOES: return new Holder<>(ItemDetailLineBinding.inflate(inf, parent, false));
            case T_ECHO:
            case T_RESPONSE: return new AnswerHolder(ItemAnswerBinding.inflate(inf, parent, false));
            default: return new Holder<>(ItemResponsesFooterBinding.inflate(inf, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = getItem(position);
        Object b = ((Holder<?>) holder).b;
        if (row.type == T_POST && row.post != null) {
            PostCardBinder.bindDetail((ItemConfessionCardBinding) b, row.post, listener);
        } else if (row.type == T_HEADER) {
            ItemResponsesHeaderBinding h = (ItemResponsesHeaderBinding) b;
            h.title.setText(h.getRoot().getResources().getQuantityString(R.plurals.detail_responses, row.count, Formats.count(row.count)));
            h.order.setVisibility(row.count > 1 ? View.VISIBLE : View.GONE);
        } else if (row.type == T_NEXT && row.update != null && row.post != null) {
            bindNext((ItemNextBinding) b, row.post, row.update, row.deletable);
        } else if (row.type == T_CARE || row.type == T_VOICE || row.type == T_ADD_NEXT || row.type == T_ECHOES) {
            bindLine((ItemDetailLineBinding) b, row);
        } else if ((row.type == T_RESPONSE || row.type == T_ECHO) && row.comment != null) {
            bindResponse((AnswerHolder) holder, row.comment);
        } else if (row.type == T_FOOTER) {
            bindFooter((ItemResponsesFooterBinding) b, row);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        Row row = getItem(position);
        boolean felt = payloads.contains(PAYLOAD_FELT);
        if (row.type == T_POST && row.post != null && (felt || payloads.contains(PAYLOAD_VIEWS))) {
            ItemConfessionCardBinding b = (ItemConfessionCardBinding) ((Holder<?>) holder).b;
            PostCardBinder.bindDetail(b, row.post, listener);
            if (felt) PostCardBinder.bindFelt(b, row.post, true);
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    private void bindNext(@NonNull ItemNextBinding b, @NonNull Post post, @NonNull Letters.Update u, boolean mine) {
        Context c = b.getRoot().getContext();
        b.next.setBackgroundTintList(ColorStateList.valueOf(PaperTone.paper(c)));
        int meta = PaperTone.meta(c);
        b.nextWhen.setTextColor(meta);
        b.nextWhen.setText(c.getString(R.string.next_when, later(c, post.createdAt, u.createdAt)));
        CardText.apply(b.nextWords);
        b.nextWords.setTextColor(PaperTone.ink(c));
        b.nextWords.setText(u.text);
        b.nextMore.setVisibility(mine ? View.VISIBLE : View.GONE);
        b.nextMore.setImageTintList(ColorStateList.valueOf(meta));
        b.nextMore.setOnClickListener(v -> listener.onNextMore(u, v));
    }

    /** "the same day", "3 days later", "2 weeks later": counted from the confession. */
    @NonNull
    private static String later(@NonNull Context c, @Nullable String from, @Nullable String to) {
        long days = Math.max(0, (Formats.millis(to) - Formats.millis(from)) / 86_400_000L);
        android.content.res.Resources r = c.getResources();
        if (days == 0) return r.getString(R.string.next_same_day);
        if (days < 14) return r.getQuantityString(R.plurals.next_days, (int) days, (int) days);
        if (days < 60) return r.getQuantityString(R.plurals.next_weeks, (int) (days / 7), (int) (days / 7));
        return r.getQuantityString(R.plurals.next_months, (int) (days / 30), (int) (days / 30));
    }

    private void bindLine(@NonNull ItemDetailLineBinding b, @NonNull Row row) {
        Context c = b.getRoot().getContext();
        Post post = row.post;
        if (post == null) return;
        if (row.type == T_CARE) {
            String n = Care.number(c);
            b.lineIcon.setImageResource(R.drawable.ic_heart);
            b.lineText.setText(post.isMine ? n == null ? c.getString(R.string.care_mine_find) : c.getString(R.string.care_mine, n)
                    : n == null ? c.getString(R.string.care_theirs_find) : c.getString(R.string.care_theirs, n));
            b.lineAction.setText(n == null ? R.string.care_open : R.string.care_dial);
            b.lineAction.setOnClickListener(v -> Care.reach(c));
        } else if (row.type == T_VOICE) {
            b.lineIcon.setImageResource(R.drawable.ic_eye_off);
            b.lineText.setText(R.string.voice_unchecked);
            b.lineAction.setText(R.string.letter_report);
            b.lineAction.setOnClickListener(v -> listener.onReport(post));
        } else if (row.type == T_ADD_NEXT) {
            b.lineIcon.setImageResource(R.drawable.ic_feather);
            b.lineText.setText(row.count == 0 ? R.string.next_ask : R.string.next_ask_again);
            b.lineAction.setText(R.string.next_add);
            b.lineAction.setOnClickListener(v -> listener.onAddNext(post));
        } else {
            b.lineIcon.setImageResource(R.drawable.ic_users);
            b.lineText.setText(row.count == 0 ? c.getString(R.string.echo_ask)
                    : c.getResources().getQuantityString(R.plurals.echo_count, row.count, Formats.count(row.count)));
            b.lineAction.setText(R.string.echo_say);
            b.lineAction.setOnClickListener(v -> listener.onEcho(post));
        }
        b.lineAction.setVisibility(row.type == T_ECHOES && row.closed ? View.GONE : View.VISIBLE);
    }

    private void bindResponse(@NonNull AnswerHolder h, @NonNull Comment c) {
        ItemAnswerBinding b = h.b;
        h.c = c;
        Context ctx = b.getRoot().getContext();
        String alias = c.author != null && c.author.alias != null ? c.author.alias : "";
        b.avatar.setAvatar(c.author != null ? c.author.avatar : null);
        b.avatar.setStoryAlias(alias);
        b.alias.setText(alias);
        String when = DmUi.when(ctx, Formats.millis(c.createdAt));
        b.time.setText(c.isMine ? ctx.getString(R.string.answer_mine, when) : when);
        b.text.setText(c.text);
        boolean words = c.text != null && !c.text.trim().isEmpty(), gif = c.gif != null && c.gif.id != null;
        b.text.setVisibility(words ? View.VISIBLE : View.GONE);
        b.gif.setVisibility(gif ? View.VISIBLE : View.GONE);
        in.mohammad.ramiz.confess.ui.gif.GifViews.show(b.gif, gif ? c.gif : null, true);
        // Whoever wrote the confession goes on writing on its paper
        boolean paper = c.isPostAuthor;
        float dp = ctx.getResources().getDisplayMetrics().density;
        b.words.setBackgroundResource(paper ? R.drawable.bg_answer_paper : 0);
        b.words.setBackgroundTintList(paper ? ColorStateList.valueOf(PaperTone.paper(ctx)) : null);
        int side = paper ? Math.round(16 * dp) : 0;
        b.words.setPadding(side, paper ? Math.round(10 * dp) : 0, side, paper ? Math.round(13 * dp) : 0);
        ((ViewGroup.MarginLayoutParams) b.words.getLayoutParams()).topMargin = paper ? Math.round(5 * dp) : 0;
        b.authorTag.setVisibility(paper ? View.VISIBLE : View.GONE);
        b.authorTag.setTextColor(PaperTone.meta(ctx));
        b.text.setTextColor(paper ? PaperTone.ink(ctx) : ContextCompat.getColor(ctx, R.color.text_primary));
        b.avatar.setOnClickListener(v -> listener.onResponseAuthor(c));
        b.alias.setOnClickListener(v -> listener.onResponseAuthor(c));
        // Everyone gets the menu: delete (mine / on my confession), report and block (anyone else's).
        b.more.setOnClickListener(v -> listener.onResponseMore(c, v));
        b.row.setOnLongClickListener(v -> {
            listener.onResponseMore(c, b.more);
            return true;
        });
    }

    /** One answer. Mine opens in its place the moment it's sent; the others just make room. */
    static final class AnswerHolder extends Holder<ItemAnswerBinding> implements WhisperAnimator.Comes {
        @Nullable Comment c;

        AnswerHolder(ItemAnswerBinding b) {
            super(b);
        }

        @Override
        public int comes() {
            return c != null && c.isMine && Math.abs(System.currentTimeMillis() - Formats.millis(c.createdAt)) < 60_000 ? FROM_FLAME : USUAL;
        }
    }

    private void bindFooter(ItemResponsesFooterBinding b, Row row) {
        PostDetailViewModel.Footer f = row.footer == null ? PostDetailViewModel.Footer.LOADING : row.footer;
        b.loading.setVisibility(f == PostDetailViewModel.Footer.LOADING ? View.VISIBLE : View.GONE);
        b.error.setVisibility(f == PostDetailViewModel.Footer.ERROR ? View.VISIBLE : View.GONE);
        b.end.setVisibility(f == PostDetailViewModel.Footer.END ? View.VISIBLE : View.GONE);
        b.retry.setOnClickListener(v -> listener.onRetryMore());
        if (f != PostDetailViewModel.Footer.END) return;

        boolean none = row.count == 0;
        b.endLetty.setVisibility(none ? View.VISIBLE : View.GONE);
        if (none) b.endLetty.setImageResource(row.closed ? R.drawable.letty_pose_shush : R.drawable.letty_pose_hug);
        b.endTitle.setVisibility(none && !row.closed ? View.VISIBLE : View.GONE);
        b.endTitle.setText(R.string.responses_empty_title);
        b.endBody.setText(row.closed ? R.string.responses_closed_end : none ? R.string.responses_empty_body : R.string.responses_kindness);
        b.endBody.setVisibility(b.endBody.getText().length() == 0 ? View.GONE : View.VISIBLE);
    }

    static class Holder<B extends androidx.viewbinding.ViewBinding> extends RecyclerView.ViewHolder {
        final B b;

        Holder(B b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    private static final String PAYLOAD_FELT = "felt", PAYLOAD_VIEWS = "views";

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override
        public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) {
            if (a.type != b.type) return false;
            if (a.type == T_NEXT) return a.update != null && b.update != null && Objects.equals(a.update.id, b.update.id);
            if ((a.type == T_RESPONSE || a.type == T_ECHO) && a.comment != null && b.comment != null) {
                return Objects.equals(a.comment.commentId, b.comment.commentId);
            }
            return true;                       // one post, one header, one footer
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) {
            switch (a.type) {
                case T_POST:
                    return a.post != null && b.post != null && samePostExceptFelt(a.post, b.post)
                            && PostCardBinder.sameFelt(a.post, b.post) && Objects.equals(a.post.views, b.post.views);
                case T_HEADER:
                    return a.count == b.count;
                case T_NEXT:
                    return true;                           // it can't be changed, only taken away
                case T_CARE:
                case T_VOICE:
                case T_ADD_NEXT:
                case T_ECHOES:
                    return a.count == b.count && a.closed == b.closed;
                case T_ECHO:
                case T_RESPONSE:
                    return a.deletable == b.deletable && a.comment != null && b.comment != null
                            && Objects.equals(a.comment.text, b.comment.text);
                default:
                    return a.footer == b.footer && a.count == b.count && a.closed == b.closed;
            }
        }

        @Nullable
        @Override
        public Object getChangePayload(@NonNull Row a, @NonNull Row b) {
            if (a.type == T_POST && a.post != null && b.post != null && samePostExceptFelt(a.post, b.post)) {
                return PostCardBinder.sameFelt(a.post, b.post) ? PAYLOAD_VIEWS : PAYLOAD_FELT;
            }
            return null;
        }

        private boolean samePostExceptFelt(Post x, Post y) {
            return Objects.equals(x.text, y.text) && x.commentsEnabled == y.commentsEnabled
                    && x.commentCount == y.commentCount && x.isMine == y.isMine
                    && PostCardBinder.extrasSignature(x).equals(PostCardBinder.extrasSignature(y));
        }
    };
}
