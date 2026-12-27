package in.mohammad.ramiz.confess.ui.profile;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.databinding.ViewProfileBinding;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.feed.PostMenu;
import in.mohammad.ramiz.confess.ui.feed.ReportSheet;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Wires view_profile to a {@link ProfileViewModel}. Used by the Me tab and by
 * {@link ProfileActivity}, so both behave the same.
 */
public final class ProfileScreen implements ProfileAdapter.Listener {

    /** What the host screen decides. */
    public interface Host {
        /** Me tab: the gear button. */
        void onSettings(@NonNull View anchor);

        /** Edit aura / about (Section 10). */
        void onEditProfile();
    }

    private static final int PREFETCH = 3;

    private final Context ctx;
    private final ViewProfileBinding b;
    private final ProfileViewModel vm;
    private final FragmentManager fm;
    private final Host host;
    private final ProfileAdapter adapter;
    private final LinearLayoutManager layout;
    @Nullable private ProfileViewModel.State shown;

    public ProfileScreen(@NonNull Context ctx, @NonNull ViewProfileBinding b, @NonNull LifecycleOwner owner,
                         @NonNull ProfileViewModel vm, @NonNull FragmentManager fm, @NonNull Host host) {
        this(ctx, b, owner, vm, fm, host, true);
    }

    public ProfileScreen(@NonNull Context ctx, @NonNull ViewProfileBinding b, @NonNull LifecycleOwner owner,
                         @NonNull ProfileViewModel vm, @NonNull FragmentManager fm, @NonNull Host host,
                         boolean withHeader) {
        this.ctx = ctx;
        this.b = b;
        this.vm = vm;
        this.fm = fm;
        this.host = host;

        adapter = new ProfileAdapter(this, withHeader);
        layout = new LinearLayoutManager(ctx);
        b.list.setLayoutManager(layout);
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0) maybeLoadMore();
                shadeBar();
            }
        });
        this.withHeader = withHeader;
        b.skeletonHead.setVisibility(withHeader ? View.VISIBLE : View.GONE);
        if (withHeader) b.tag.setAlpha(0f);                  // the name comes in once the big one has scrolled away
        b.topBar.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            int bar = bt - t;
            if (bar != ob - ot) v.post(() -> placeBar(bar));
        });
        b.refresh.setColorSchemeColors(ContextCompat.getColor(ctx, R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(ctx, R.color.surface_high));
        b.refresh.setOnRefreshListener(vm::refresh);
        if (withHeader) {                                    // the banner grows with the pull
            b.refresh.setStretch(() -> {
                View head = layout.findViewByPosition(0);
                return head == null ? null : head.findViewById(R.id.banner);
            });
        }
        b.action.setOnClickListener(host::onSettings);
        b.stateAction.setOnClickListener(v -> vm.refresh());

        vm.state().observe(owner, this::render);
        vm.messages().observe(owner, e -> {
            ProfileViewModel.Message m = e == null ? null : e.consume();
            if (m == null) return;
            String text = m.error != null ? m.error.userMessage(ctx) : ctx.getString(m.res);
            (m.error != null ? Note.bad(b.getRoot(), text, Snackbar.LENGTH_LONG) : Note.ok(b.getRoot(), text, Snackbar.LENGTH_SHORT)).show();
        });
        fm.setFragmentResultListener(ReportSheet.RESULT, owner, (key, result) ->
                ReportSheet.deliver(ctx, result, new ReportSheet.Outcome() {
                    @Override public void reportPost(@NonNull String postId, @NonNull String reason) { vm.report(postId, reason); }
                    @Override public void say(@NonNull String text) {
                        Note.tell(b.getRoot(), text, Snackbar.LENGTH_SHORT).show();
                    }
                }));
    }

    // ── The top bar over the banner ──────────────────────────────────────────

    private final boolean withHeader;
    private final android.graphics.drawable.ColorDrawable barFill = new android.graphics.drawable.ColorDrawable();

    /** On a profile the bar lies over the banner; on My letters everything starts under it. */
    private void placeBar(int height) {
        if (!withHeader) {
            b.body.setPadding(0, height, 0, 0);
            return;
        }
        adapter.setBar(height);
        float dp = ctx.getResources().getDisplayMetrics().density;
        b.refresh.setProgressViewOffset(false, height - Math.round(24 * dp), height + Math.round(40 * dp));
        barFill.setColor(ContextCompat.getColor(ctx, R.color.ink));
        b.topBar.setBackground(barFill);
        shadeBar();
    }

    /** Clear over the banner, the page's colour once it has scrolled past, with their name in it. */
    private void shadeBar() {
        if (!withHeader) return;
        View head = layout.findViewByPosition(0);
        float below = ctx.getResources().getDimension(R.dimen.me_banner_below_bar);
        float y = head == null ? (adapter.getItemCount() == 0 ? 0f : Float.MAX_VALUE) : -head.getTop();
        barFill.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, y / below))));
        b.tag.setAlpha(Math.max(0f, Math.min(1f, (y - 2 * below) / below)));
    }

    private boolean listEntered = false;

    /** A face travels here from the page before (ui.nav.Travel): nothing else may move the header meanwhile. */
    public void arrive(@NonNull in.mohammad.ramiz.confess.ui.nav.Travel.Carried from) {
        listEntered = true;
        adapter.lend(from.still);
        from.onGo = () -> { for (View v : aroundFace()) in.mohammad.ramiz.confess.ui.nav.Travel.rise(v, 26, 380); };
        from.onBack = () -> { for (View v : aroundFace()) in.mohammad.ramiz.confess.ui.nav.Travel.sink(v, 20); };
        // The header keeps its row when it's filled in, so the face stays the same view
        if (b.list.getItemAnimator() instanceof androidx.recyclerview.widget.SimpleItemAnimator) {
            ((androidx.recyclerview.widget.SimpleItemAnimator) b.list.getItemAnimator()).setSupportsChangeAnimations(false);
        }
    }

    /** Everything under the face; the face has its own way to go. */
    private java.util.List<View> aroundFace() {
        java.util.List<View> all = new java.util.ArrayList<>();
        for (int i = 0; i < b.list.getChildCount(); i++) {
            View row = b.list.getChildAt(i);
            android.view.ViewGroup page = row.findViewById(R.id.page);
            if (page == null) all.add(row);
            else for (int k = 1; k < page.getChildCount(); k++) all.add(page.getChildAt(k));   // 0 is the face
        }
        return all;
    }

    /** The big face, once it's where it stays. */
    @Nullable
    public View face() {
        View head = adapter.placed() ? layout.findViewByPosition(0) : null;
        return head == null ? null : head.findViewById(R.id.avatar);
    }

    private void render(@Nullable ProfileViewModel.State s) {
        if (s == null) return;
        shown = s;
        boolean loading = s.screen == ProfileViewModel.Screen.LOADING;
        boolean content = s.screen == ProfileViewModel.Screen.CONTENT && s.header != null;
        b.skeleton.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) b.skeleton.startShimmer(); else b.skeleton.stopShimmer();
        b.refresh.setRefreshing(s.refreshing);
        b.refresh.setEnabled(content);
        b.list.setVisibility(content ? View.VISIBLE : View.INVISIBLE);

        if (s.screen == ProfileViewModel.Screen.GONE) {
            showState(R.drawable.ic_user, ctx.getString(R.string.profile_gone_title),
                    ctx.getString(R.string.profile_gone_body), false);
        } else if (s.screen == ProfileViewModel.Screen.ERROR) {
            boolean offline = s.error != null && s.error.isOffline();
            showState(offline ? R.drawable.ic_wifi_off : R.drawable.ic_alert, ctx.getString(R.string.feed_error_title),
                    s.error != null ? s.error.userMessage(ctx) : ctx.getString(R.string.error_generic), true);
        } else {
            b.state.setVisibility(View.GONE);
        }
        adapter.submit(s, () -> {
            if (!listEntered && s.screen == ProfileViewModel.Screen.CONTENT) {
                listEntered = true;
                Motion.enterList(b.list);
            }
            maybeLoadMore();
        });
    }

    private void showState(int icon, String title, String body, boolean retry) {
        b.state.setVisibility(View.VISIBLE);
        b.stateIcon.setImageResource(icon);
        b.stateTitle.setText(title);
        b.stateBody.setText(body);
        b.stateAction.setVisibility(retry ? View.VISIBLE : View.GONE);
        b.stateAction.setText(R.string.action_retry);
    }

    private void maybeLoadMore() {
        if (shown == null || shown.screen != ProfileViewModel.Screen.CONTENT) return;
        int last = layout.findLastVisibleItemPosition();
        if (last == RecyclerView.NO_POSITION || last >= adapter.getItemCount() - PREFETCH) vm.loadMore();
    }

    public void scrollToTop() {
        b.list.smoothScrollToPosition(0);
    }

    // ── Adapter callbacks ────────────────────────────────────────────────────

    @Override
    public void onOpen(@NonNull Post post, boolean toResponses) {
        Nav.post(ctx, post.postId, toResponses);
    }

    @Override
    public void onOpenFrom(@NonNull Post post, boolean toResponses,
                           @NonNull in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding card) {
        Nav.post(ctx, post, toResponses, card);
    }

    @Override
    public void onFelt(@NonNull Post post) {
        Haptics.tick(ctx);
        vm.toggleFelt(post);
    }

    @Override
    public void onReact(@NonNull Post post, @NonNull String reaction) {
        vm.react(post, reaction);
    }

    @Override
    public void onVote(@NonNull Post post, int option) {
        vm.vote(post, option);
    }

    @Override
    public void onMore(@NonNull Post post, @NonNull View anchor) {
        PostMenu.show(anchor, post, new PostMenu.Listener() {
            @Override public void onDelete(@NonNull Post p) {
                in.mohammad.ramiz.confess.ui.post.DeleteFlow.confession(ctx, p, () ->
                        Note.ok(b.getRoot(), R.string.deleted, Snackbar.LENGTH_SHORT).show());
            }
            @Override public void onReportPost(@NonNull Post p) { ReportSheet.show(fm, p); }
            @Override public void onReportUser(@NonNull Post p, @NonNull String alias) { ReportSheet.showUser(fm, alias, p.author.avatar); }
        });
    }

    @Override
    public void onUnblock(@NonNull String alias) {
        Haptics.tick(ctx);
        vm.unblock();
    }

    /** Someone else's profile: the flag in the top bar → Report / Block / Unblock. */
    public void personMenu(@NonNull View anchor, @NonNull String alias) {
        PostMenu.showPerson(anchor, alias, vm.blocked(), new PostMenu.PersonListener() {
            @Override public void onReportUser(@NonNull String a) { ReportSheet.showUser(fm, a, vm.avatar()); }
            @Override public void onBlock(@NonNull String a) { in.mohammad.ramiz.confess.ui.people.BlockFlow.confirm(ctx, a, vm.avatar(), null); }
            @Override public void onUnblock(@NonNull String a) { vm.unblock(); }
        });
    }

    @Override
    public void onEditProfile() {
        host.onEditProfile();
    }

    @Override
    public void onEditBanner() {
        BannerEditor.show(ctx, in.mohammad.ramiz.confess.data.session.SessionManager.get().cachedMe(), spec -> vm.refresh());
    }

    @Override
    public void onRetryMore() {
        vm.retryMore();
    }

    /** Message: open the chat (or start one — the first message may be a request). */
    @Override
    public void onMessage(@NonNull String alias, @androidx.annotation.Nullable String conversationId) {
        Haptics.tick(ctx);
        in.mohammad.ramiz.confess.ui.nav.Nav.chat(ctx, conversationId, alias);
    }

    /** Follow at once; unfollowing asks first (it's easy to tap by accident). */
    @Override
    public void onFollow(boolean currentlyFollowing, @NonNull String alias) {
        Haptics.tick(ctx);
        if (!currentlyFollowing) {
            vm.toggleFollow();
            return;
        }
        ConfessDialog.with(ctx)
                .avatar(vm.avatar())
                .icon(R.drawable.ic_user)
                .title(ctx.getString(R.string.unfollow_title, alias))
                .body(R.string.unfollow_body)
                .primary(R.string.unfollow_confirm, d -> {
                    d.dismiss();
                    vm.toggleFollow();
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }
}
