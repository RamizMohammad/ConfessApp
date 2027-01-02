package in.mohammad.ramiz.confess.ui.profile;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.databinding.ItemProfileHeaderBinding;
import in.mohammad.ramiz.confess.databinding.ItemResponsesFooterBinding;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.feed.PostCardBinder;

/** Profile header, the letters (paper cards), and a footer (loading / empty / end). */
public class ProfileAdapter extends ListAdapter<ProfileAdapter.Row, RecyclerView.ViewHolder> {

    public interface Listener extends PostCardBinder.Listener {
        /** My own profile: Edit profile. */
        void onEditProfile();

        /** Follow / Following button on someone else's profile. */
        void onFollow(boolean currentlyFollowing, @NonNull String alias);

        void onRetryMore();

        /** The Unblock button on a profile I blocked. */
        default void onUnblock(@NonNull String alias) { }

        /** My own profile: the banner was tapped. */
        default void onEditBanner() { }

        /** Someone else's profile: the Message button. */
        default void onMessage(@NonNull String alias, @Nullable String conversationId) { }
    }

    private static final int T_HEADER = 1, T_POST = 2, T_FOOTER = 3;
    private static final String PAYLOAD_FELT = "felt", PAYLOAD_VIEWS = "views";

    static final class Row {
        final int type;
        @Nullable final ProfileViewModel.Header header;
        @Nullable final Post post;
        @Nullable final ProfileViewModel.Footer footer;
        final int count;

        Row(int type, @Nullable ProfileViewModel.Header header, @Nullable Post post,
            @Nullable ProfileViewModel.Footer footer, int count) {
            this.type = type;
            this.header = header;
            this.post = post;
            this.footer = footer;
            this.count = count;
        }
    }

    private final Listener listener;
    private final boolean withHeader;
    @Nullable private ProfileViewModel.Header lastHeader;

    /** withHeader = false → just the letters (the "My letters" screen). */
    public ProfileAdapter(@NonNull Listener listener, boolean withHeader) {
        super(DIFF);
        this.listener = listener;
        this.withHeader = withHeader;
    }

    /** The top bar's height (it lies over the banner): the avatar sits a little below it. */
    private int bar;

    /** The face as it was where they were tapped, until this page has drawn its own (ui.nav.Travel). */
    @Nullable private android.graphics.Bitmap lent;

    public void lend(@Nullable android.graphics.Bitmap face) {
        lent = face;
    }

    /** The header sits where it stays. */
    public boolean placed() {
        return bar > 0;
    }

    public void setBar(int px) {
        if (bar == px) return;
        bar = px;
        if (withHeader && getItemCount() > 0) notifyItemChanged(0);
    }

    public void submit(@NonNull ProfileViewModel.State s, @Nullable Runnable done) {
        List<Row> rows = new ArrayList<>();
        if (s.header != null) {
            lastHeader = s.header;
            if (withHeader) rows.add(new Row(T_HEADER, s.header, null, null, 0));
            if (!s.header.partial) {
                for (Post p : s.posts) rows.add(new Row(T_POST, null, p, null, 0));
                rows.add(new Row(T_FOOTER, null, null, s.footer, s.posts.size()));
            }
        }
        submitList(rows, done);
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (type == T_HEADER) {
            ItemProfileHeaderBinding b = ItemProfileHeaderBinding.inflate(inf, parent, false);
            b.banner.setLongFade();
            b.banner.setPaintsBehind(true);
            // Its height follows the texts above the buttons
            b.page.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> v.post(() -> fitBanner(b)));
            return new Holder<>(b);
        }
        if (type == T_POST) return new Holder<>(ItemConfessionCardBinding.inflate(inf, parent, false));
        return new Holder<>(ItemResponsesFooterBinding.inflate(inf, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = getItem(position);
        Object b = ((Holder<?>) holder).b;
        if (row.type == T_HEADER && row.header != null) {
            bindHeader((ItemProfileHeaderBinding) b, row.header);
        } else if (row.type == T_POST && row.post != null) {
            PostCardBinder.bind((ItemConfessionCardBinding) b, row.post, listener);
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
            PostCardBinder.bind(b, row.post, listener);
            if (felt) PostCardBinder.bindFelt(b, row.post, true);
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    /** The banner ends at the middle of Follow and Whisper, or of Edit profile on my own. */
    private static void fitBanner(ItemProfileHeaderBinding b) {
        View to = b.editProfile.getVisibility() == View.VISIBLE ? b.editProfile : b.theirActions;
        if (to.getHeight() == 0) return;
        android.graphics.Rect at = new android.graphics.Rect(0, 0, to.getWidth(), to.getHeight());
        b.page.offsetDescendantRectToMyCoords(to, at);
        height(b.banner, b.page.getTop() + at.centerY());
    }

    private static void height(View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height == px) return;
        lp.height = px;
        v.setLayoutParams(lp);
    }

    private void bindHeader(ItemProfileHeaderBinding b, ProfileViewModel.Header h) {
        Context ctx = b.getRoot().getContext();
        b.banner.setAnimated(true);
        if (bar > 0) {
            int tall = bar + ctx.getResources().getDimensionPixelSize(R.dimen.me_banner_below_bar);
            height(b.bannerTap, tall);
            b.page.setPadding(0, tall - ctx.getResources().getDimensionPixelSize(R.dimen.me_avatar_over), 0, 0);
        }
        b.banner.setBanner(Banner.resolve(h.banner, h.avatar, h.alias));
        b.bannerTap.setVisibility(h.isMe ? View.VISIBLE : View.GONE);
        b.bannerTap.setOnClickListener(h.isMe ? v -> listener.onEditBanner() : null);
        if (lent != null) b.avatar.borrow(lent);
        lent = null;
        b.avatar.setAvatar(h.avatar);
        b.avatar.setStoryAlias(h.alias);
        b.highlights.load(h.blocked || h.partial ? null : h.alias);
        rest(b, h.partial);
        b.alias.setText(h.alias);

        boolean hasAbout = h.about != null && !h.about.trim().isEmpty();
        if (hasAbout) {
            b.about.setVisibility(View.VISIBLE);
            b.about.setText(h.about.trim());
            b.about.setTextColor(ctx.getColor(R.color.text_soft));
            b.about.setOnClickListener(h.isMe ? v -> listener.onEditProfile() : null);
            b.about.setClickable(h.isMe);
        } else if (h.isMe) {
            b.about.setVisibility(View.VISIBLE);
            b.about.setText(R.string.profile_add_about);
            b.about.setTextColor(ctx.getColor(R.color.amber));
            b.about.setOnClickListener(v -> listener.onEditProfile());
            b.about.setClickable(true);
        } else {
            b.about.setVisibility(View.GONE);
        }

        String since = Formats.monthYear(h.createdAt);
        b.since.setVisibility(since.isEmpty() ? View.GONE : View.VISIBLE);
        b.since.setText(ctx.getString(R.string.me_since, since));

        b.editProfile.setVisibility(h.isMe ? View.VISIBLE : View.GONE);
        b.editProfile.setOnClickListener(v -> listener.onEditProfile());
        b.theirActions.setVisibility(h.isMe ? View.GONE : View.VISIBLE);
        if (!h.isMe && h.blocked) {
            b.followBtn.setVisibility(View.VISIBLE);
            b.followingBtn.setVisibility(View.GONE);
            b.followBtn.setText(R.string.unblock_btn);
            b.followBtn.setOnClickListener(v -> listener.onUnblock(h.alias));
        } else if (!h.isMe) {
            b.followBtn.setText(R.string.follow);
            b.followBtn.setVisibility(h.isFollowing ? View.GONE : View.VISIBLE);
            b.followingBtn.setVisibility(h.isFollowing ? View.VISIBLE : View.GONE);
            b.followBtn.setOnClickListener(v -> listener.onFollow(false, h.alias));
            b.followingBtn.setOnClickListener(v -> listener.onFollow(true, h.alias));
        }
        b.messageBtn.setVisibility(!h.isMe && !h.blocked && h.canMessage ? View.VISIBLE : View.GONE);
        b.messageBtn.setOnClickListener(v -> listener.onMessage(h.alias, h.conversationId));

        b.statLetters.label.setText(R.string.me_card_letters);
        b.statFollowers.label.setText(R.string.me_followers);
        b.statFollowing.label.setText(R.string.me_following);
        b.statLetters.value.setText(Formats.count(h.postCount));
        b.statFollowers.value.setText(Formats.count(h.followers));
        b.statFollowing.value.setText(Formats.count(h.following));
        bindGraph(b, h);
    }

    /** Everything but the face and the name: away while it's loading, then it fades in. */
    private static void rest(ItemProfileHeaderBinding b, boolean loading) {
        boolean was = Boolean.TRUE.equals(b.getRoot().getTag(R.id.banner));
        if (loading == was) return;
        b.getRoot().setTag(R.id.banner, loading);
        for (View v : new View[]{b.banner, b.about, b.since, (View) b.stats.getParent()}) {
            if (loading) v.setAlpha(0f);
            else v.animate().alpha(1f).setDuration(240).withLayer().start();
        }
    }

    /** Their confession graph in their own look — only when they show it (never their streak). */
    private void bindGraph(ItemProfileHeaderBinding b, ProfileViewModel.Header h) {
        in.mohammad.ramiz.confess.data.model.ConfessionGraph g = h.isMe || h.blocked ? null : h.graph;
        if (g == null || g.start == null || g.days == null) {
            b.graphCard.setVisibility(View.GONE);
            return;
        }
        Context ctx = b.getRoot().getContext();
        java.time.LocalDate start;
        try {
            start = java.time.LocalDate.parse(g.start);
        } catch (Exception e) {
            b.graphCard.setVisibility(View.GONE);
            return;
        }
        b.graphCard.setVisibility(View.VISIBLE);
        in.mohammad.ramiz.confess.ui.me.GraphStyle style = in.mohammad.ramiz.confess.ui.me.GraphStyle.parse(g.style);
        b.graph.setGraphStyle(style);
        style.paintLegend(b.graphLegend);
        b.graph.setOnShown((n, weeks) -> b.graphSub.setText(ctx.getResources().getQuantityString(R.plurals.me_graph_total,
                n, n, Math.max(1, Math.round(weeks * 7 / 30.4f)))));
        b.graph.setData(start, g.days);
        b.graphDay.setText("");
        java.time.format.DateTimeFormatter day =
                java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM", java.util.Locale.getDefault());
        b.graph.setOnDayTap(new in.mohammad.ramiz.confess.ui.me.ConfessionGraphView.OnDayTap() {
            @Override public void onDay(@NonNull java.time.LocalDate d, int n) {
                String ds = d.format(day);
                b.graphDay.setText(n > 0 ? ctx.getResources().getQuantityString(R.plurals.graph_day, n, n, ds)
                        : ctx.getString(R.string.graph_day_none, ds));
            }

            @Override public void onCleared() { b.graphDay.setText(""); }
        });
    }

    private void bindFooter(ItemResponsesFooterBinding b, Row row) {
        Context ctx = b.getRoot().getContext();
        ProfileViewModel.Footer f = row.footer == null ? ProfileViewModel.Footer.NONE : row.footer;
        b.loading.setVisibility(f == ProfileViewModel.Footer.LOADING || f == ProfileViewModel.Footer.NONE
                ? View.VISIBLE : View.GONE);
        b.error.setVisibility(f == ProfileViewModel.Footer.ERROR ? View.VISIBLE : View.GONE);
        b.end.setVisibility(f == ProfileViewModel.Footer.END ? View.VISIBLE : View.GONE);
        b.errorText.setText(R.string.feed_more_failed);
        b.retry.setOnClickListener(v -> listener.onRetryMore());
        if (f != ProfileViewModel.Footer.END) return;

        boolean me = lastHeader != null && lastHeader.isMe;
        if (row.count == 0 && lastHeader != null && lastHeader.blocked) {
            b.endTitle.setText(R.string.profile_blocked_title);
            b.endBody.setText(ctx.getString(R.string.profile_blocked_body, "@" + lastHeader.alias));
            b.endBody.setVisibility(View.VISIBLE);
        } else if (row.count == 0) {
            b.endTitle.setText(me ? R.string.profile_no_letters_me : R.string.profile_no_letters);
            b.endBody.setText(me ? ctx.getString(R.string.profile_no_letters_me_body)
                    : ctx.getString(R.string.profile_no_letters_body, lastHeader != null ? "@" + lastHeader.alias : ""));
            b.endBody.setVisibility(View.VISIBLE);
        } else {
            b.endTitle.setText(R.string.profile_all_letters);
            b.endBody.setVisibility(View.GONE);
        }
    }

    static final class Holder<B extends ViewBinding> extends RecyclerView.ViewHolder {
        final B b;

        Holder(B b) {
            super(b.getRoot());
            this.b = b;
        }
    }

    private static final DiffUtil.ItemCallback<Row> DIFF = new DiffUtil.ItemCallback<Row>() {
        @Override
        public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) {
            if (a.type != b.type) return false;
            if (a.type == T_POST && a.post != null && b.post != null) return Objects.equals(a.post.postId, b.post.postId);
            return true;
        }

        @Override
        public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) {
            switch (a.type) {
                case T_HEADER:
                    return a.header == b.header;               // a new Header object means it changed
                case T_POST:
                    return a.post != null && b.post != null && same(a.post, b.post)
                            && PostCardBinder.sameFelt(a.post, b.post) && Objects.equals(a.post.views, b.post.views);
                default:
                    return a.footer == b.footer && a.count == b.count;
            }
        }

        @Nullable
        @Override
        public Object getChangePayload(@NonNull Row a, @NonNull Row b) {
            if (a.type == T_POST && a.post != null && b.post != null && same(a.post, b.post)) {
                return PostCardBinder.sameFelt(a.post, b.post) ? PAYLOAD_VIEWS : PAYLOAD_FELT;
            }
            return null;
        }

        private boolean same(Post x, Post y) {
            return Objects.equals(x.text, y.text) && x.commentsEnabled == y.commentsEnabled
                    && x.commentCount == y.commentCount
                    && PostCardBinder.extrasSignature(x).equals(PostCardBinder.extrasSignature(y));
        }
    };
}
