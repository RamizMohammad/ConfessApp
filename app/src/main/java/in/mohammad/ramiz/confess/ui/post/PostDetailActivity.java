package in.mohammad.ramiz.confess.ui.post;

import android.content.Intent;
import android.os.Bundle;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.Transition;
import android.transition.TransitionListenerAdapter;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.SharedElementCallback;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.ErrorCode;
import in.mohammad.ramiz.confess.data.model.Comment;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityPostDetailBinding;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.compose.Moderation;
import in.mohammad.ramiz.confess.ui.feed.PostMenu;
import in.mohammad.ramiz.confess.ui.feed.ReportSheet;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * S9 · A confession and its responses. Old: PostDetails (+ comment bottom sheet).
 * Opened with Nav.post(…). From a list, the tapped card itself moves up into this page and back down
 * into its place when the page closes (one shared element, the same card in both); the rest of the page
 * fades in around it in the mood's light, and the responses rise in one after another. If the card
 * can't go back (scrolled away, deleted), the page simply fades.
 *
 * The bar is empty at first: the card says whose confession this is and has the menu. Once it has gone up, the bar
 * says it, and the menu is there.
 */
public class PostDetailActivity extends BaseActivity implements DetailAdapter.Listener {

    public static final int MAX_RESPONSE = 500;           // server COMMENT_MAX
    private static final int COUNTER_FROM = 400;
    private static final int PREFETCH = 3;

    /** Nav: the card moves in from the list. */
    public static final String EXTRA_MOVES = "moves";
    /** The confession as the list showed it, for the page about to open. */
    @Nullable private static Post seed;

    public static void seed(@Nullable Post post) {
        seed = post;
    }

    private ActivityPostDetailBinding b;
    private PostDetailViewModel vm;
    private DetailAdapter adapter;
    private LinearLayoutManager layout;
    private boolean toResponses;
    private boolean firstContent = true;
    @Nullable private PostDetailViewModel.State shown;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        boolean moves = getIntent().getBooleanExtra(EXTRA_MOVES, false);
        Post seen = seed;
        seed = null;
        if (seen != null && !seen.postId.equals(getIntent().getStringExtra(Nav.EXTRA_POST_ID))) seen = null;
        if (moves) setUpMove();
        super.onCreate(savedInstanceState);
        if (moves && savedInstanceState == null && seen != null) holdMove();
        b = ActivityPostDetailBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        setTitle(R.string.detail_title);
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, true);

        String postId = getIntent().getStringExtra(Nav.EXTRA_POST_ID);
        if (postId == null) { finish(); return; }
        toResponses = savedInstanceState == null && getIntent().getBooleanExtra(Nav.EXTRA_TO_RESPONSES, false);

        vm = new ViewModelProvider(this).get(PostDetailViewModel.class);

        adapter = new DetailAdapter(this);
        layout = new LinearLayoutManager(this);
        b.list.setLayoutManager(layout);
        b.list.setAdapter(adapter);
        b.list.setItemAnimator(new in.mohammad.ramiz.confess.ui.dm.WhisperAnimator());      // my answer opens in its place
        if (savedInstanceState == null && Motion.enabled()) riseResponses();
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0) maybeLoadMore();
                follow();
            }
        });

        Me me = SessionManager.get().cachedMe();
        if (me != null) b.myAvatar.setAvatar(me.avatar);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        // Sharing is off for now (button hidden in the layout); share() stays for when it comes back.
        b.more.setOnClickListener(v -> postMenu(v));
        b.whose.setOnClickListener(v -> {
            if (layout.findFirstVisibleItemPosition() > 8) b.list.scrollToPosition(8);
            b.list.smoothScrollToPosition(0);
        });
        b.input.addTextChangedListener(new SimpleTextWatcher(t -> updateInput()));
        b.send.setOnClickListener(v -> send());
        b.gifButton.setOnClickListener(v -> {
            Haptics.tick(this);
            in.mohammad.ramiz.confess.ui.gif.GifPicker.show(this, this::attachGif);
        });
        b.gifThumb.setMaxRatio(1.4f);
        b.gifThumb.setOnClickListener(v -> in.mohammad.ramiz.confess.ui.gif.GifPicker.show(this, this::attachGif));
        b.gifRemove.setOnClickListener(v -> {
            Haptics.tick(this);
            attachGif(null);
        });
        b.noticeClose.setOnClickListener(v -> b.notice.setVisibility(View.GONE));
        updateInput();

        vm.state().observe(this, this::render);
        vm.sending().observe(this, on -> {
            boolean busy = Boolean.TRUE.equals(on);
            b.sending.setVisibility(busy ? View.VISIBLE : View.GONE);
            b.send.setImageAlpha(busy ? 0 : 255);
            b.input.setEnabled(!busy);
            updateInput();
        });
        vm.sent().observe(this, e -> {
            Comment c = e == null ? null : e.consume();
            if (c == null) return;
            Haptics.click(this);
            b.input.setText("");
            attachGif(null);
            b.notice.setVisibility(View.GONE);
            b.list.postDelayed(() -> {
                int pos = adapter.lastResponsePosition();
                if (pos >= 0) b.list.smoothScrollToPosition(pos);
            }, 250);
        });
        vm.sendErrors().observe(this, e -> {
            ApiException err = e == null ? null : e.consume();
            if (err != null) showSendError(err);
        });
        vm.messages().observe(this, e -> {
            PostDetailViewModel.Message m = e == null ? null : e.consume();
            if (m == null) return;
            String text = m.error != null ? m.error.userMessage(this) : getString(m.res);
            (m.error != null ? Note.bad(b.getRoot(), text, Snackbar.LENGTH_LONG) : Note.ok(b.getRoot(), text, Snackbar.LENGTH_SHORT)).setAnchorView(b.bottom).show();
        });
        vm.closed().observe(this, e -> {
            Integer res = e == null ? null : e.consume();
            if (res != null) {
                Say.ok(this, res);
                finish();
            }
        });
        getSupportFragmentManager().setFragmentResultListener(ReportSheet.RESULT, this, (key, result) ->
                ReportSheet.deliver(this, result, new ReportSheet.Outcome() {
                    @Override public void reportPost(@NonNull String postId, @NonNull String reason) { vm.report(reason); }
                    @Override public void commentReported(@NonNull String commentId) { vm.hideComment(commentId); }
                    @Override public void say(@NonNull String text) {
                        if (isFinishing() || isDestroyed()) return;
                        Note.tell(b.getRoot(), text, Snackbar.LENGTH_SHORT).setAnchorView(b.bottom).show();
                    }
                }));

        if (moves) {
            getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() {
                    keepWords();                     // the card closes over them on its way down
                    supportFinishAfterTransition();
                }
            });
        }
        vm.start(postId, seen);
    }

    // ── The move ─────────────────────────────────────────────────────────────

    private static final long MOVE_MS = 420, BACK_MS = 320;
    private static final Interpolator ARRIVE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private boolean held = false;

    /** The card travels; the rest of the page fades in around it. */
    private void setUpMove() {
        Window w = getWindow();
        w.setSharedElementEnterTransition(travel(MOVE_MS));
        w.setSharedElementReturnTransition(travel(BACK_MS));
        w.setEnterTransition(fade(320, 80));
        w.setReturnTransition(fade(140, 0));
        w.setTransitionBackgroundFadeDuration(220);
        ActivityCompat.setEnterSharedElementCallback(this, new SharedElementCallback() {
            @Override
            public void onMapSharedElements(List<String> names, Map<String, View> views) {
                // Going back with the confession scrolled off the top: nothing to move, just fade.
                ItemConfessionCardBinding card = card();
                if (card == null || card.card.getTop() < -card.card.getHeight() / 3) {
                    names.clear();
                    views.clear();
                }
            }
        });
    }

    @NonNull
    private static Transition fade(long ms, long delay) {
        Fade f = new Fade();
        f.setDuration(ms);
        f.setStartDelay(delay);
        f.excludeTarget(android.R.id.statusBarBackground, true);
        f.excludeTarget(android.R.id.navigationBarBackground, true);
        return f;
    }

    @NonNull
    private Transition travel(long ms) {
        ChangeBounds move = new ChangeBounds();
        move.setDuration(ms);
        move.setInterpolator(ARRIVE);
        move.addListener(new TransitionListenerAdapter() {
            @Nullable private ItemConfessionCardBinding card;
            private final ViewTreeObserver.OnPreDrawListener ride = () -> {
                footerRides(card);
                return true;
            };

            @Override public void onTransitionStart(Transition t) {
                card = card();
                if (card == null) return;
                footerRides(card);
                b.list.getViewTreeObserver().addOnPreDrawListener(ride);
            }

            @Override public void onTransitionEnd(Transition t) {
                if (card == null) return;
                b.list.getViewTreeObserver().removeOnPreDrawListener(ride);
                if (isFinishing()) return;           // stays folded until the list's own card is back
                freeWords(card);
            }
        });
        return move;
    }

    /** The confession's card on this page, while it's on screen. */
    @Nullable
    private ItemConfessionCardBinding card() {
        RecyclerView.ViewHolder h = b == null ? null : b.list.findViewHolderForAdapterPosition(0);
        if (!(h instanceof DetailAdapter.Holder)) return null;
        Object v = ((DetailAdapter.Holder<?>) h).b;
        return v instanceof ItemConfessionCardBinding ? (ItemConfessionCardBinding) v : null;
    }

    /**
     * While the card is on its way it can be shorter than its words (a long one shows six lines in the
     * list). They keep their full height and the card opens over them, so no line ever moves or wraps
     * differently.
     */
    private void keepWords() {
        ItemConfessionCardBinding card = card();
        if (card == null) return;
        View words = (View) card.cardFooter.getParent();
        words.getLayoutParams().height = words.getHeight();      // read when the card is measured for the move
    }

    /** Arrived: the card is as tall as what's on it again. */
    private static void freeWords(@NonNull ItemConfessionCardBinding card) {
        View words = (View) card.cardFooter.getParent();
        words.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        words.requestLayout();
        card.cardFooter.setTranslationY(0f);
        card.cardFooter.setBackground(null);
    }

    /** The heart and the counts stay on the card's bottom edge as it opens and closes. */
    private void footerRides(@Nullable ItemConfessionCardBinding card) {
        if (card == null) return;
        float up = Math.min(0, card.card.getHeight() - ((View) card.cardFooter.getParent()).getHeight());
        if (up < 0 && card.cardFooter.getBackground() == null) {
            card.cardFooter.setBackgroundColor(in.mohammad.ramiz.confess.ui.components.PaperTone.paper(this));
        }
        card.cardFooter.setTranslationY(up);
    }

    /** The move starts once the confession is laid out here, and never waits long. */
    private void holdMove() {
        held = true;
        supportPostponeEnterTransition();
        getWindow().getDecorView().postDelayed(this::letMove, 350);
    }

    private void letMove() {
        if (!held) return;
        held = false;
        keepWords();
        supportStartPostponedEnterTransition();
        ItemConfessionCardBinding card = card();
        if (card == null) return;
        b.list.postDelayed(() -> {                   // in case the system skipped the move
            if (!isFinishing()) freeWords(card);
        }, MOVE_MS + 500);
    }

    // ── Responses rising in ──────────────────────────────────────────────────

    private boolean rising = false;

    /** The first responses come up one after another; after that the list moves as it always does. */
    private void riseResponses() {
        RecyclerView.ItemAnimator usual = b.list.getItemAnimator();
        b.list.setItemAnimator(null);                // also: the fresh copy of the confession replaces it without a flash
        rising = true;
        float from = 22 * getResources().getDisplayMetrics().density;
        b.list.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
            private int n = 0;

            @Override public void onChildViewAttachedToWindow(@NonNull View v) {
                if (!rising || b.list.getChildViewHolder(v).getItemViewType() != DetailAdapter.T_RESPONSE) return;
                if (n == 0) {
                    b.list.postDelayed(() -> {
                        rising = false;
                        b.list.setItemAnimator(usual);
                    }, 900);
                }
                Motion.rowUp(v, from, 50L * Math.min(n++, 8), 320);
            }

            @Override public void onChildViewDetachedFromWindow(@NonNull View v) { }      // rowUp puts it right
        });
    }

    /** The mood the page is lit in now ("" = none), so it is only drawn again when it changes. */
    @Nullable private String lit;

    private void light(@Nullable String mood) {
        String key = mood == null ? "" : mood;
        if (key.equals(lit)) return;
        lit = key;
        b.getRoot().setBackground(in.mohammad.ramiz.confess.ui.components.MoodColors.page(this, in.mohammad.ramiz.confess.ui.components.MoodColors.mood(this, mood)));
    }

    /** The card has gone up: whose it is comes into the bar, with the menu that was on the card. */
    private void follow() {
        View card = layout.findViewByPosition(0);
        float dp = getResources().getDisplayMetrics().density;
        float p = card == null ? layout.getChildCount() == 0 ? 0f : 1f : Math.max(0f, Math.min(1f, (74 * dp - card.getBottom()) / (34 * dp)));
        int there = p > 0f ? View.VISIBLE : View.INVISIBLE;
        for (View v : new View[]{b.whose, b.more}) {
            v.setAlpha(p);
            if (v.getVisibility() != there) v.setVisibility(there);
        }
        b.whose.setTranslationY((1f - p) * 10 * dp);
    }

    // ── Render ───────────────────────────────────────────────────────────────

    private void render(@Nullable PostDetailViewModel.State s) {
        if (s == null) return;
        shown = s;
        boolean loading = s.screen == PostDetailViewModel.Screen.LOADING;
        boolean content = s.screen == PostDetailViewModel.Screen.CONTENT && s.post != null;

        b.skeleton.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) b.skeleton.startShimmer(); else b.skeleton.stopShimmer();
        b.list.setVisibility(content ? View.VISIBLE : View.INVISIBLE);
        b.more.setEnabled(content);
        if (content) {                                   // mine → bin (delete) · theirs → flag (report)
            b.more.setIconResource(R.drawable.ic_more);
            b.more.setContentDescription(getString(R.string.cd_card_more));
            light(s.post.mood);
            String alias = s.post.author == null ? null : s.post.author.alias;
            b.whoseFace.setAvatar(s.post.author == null ? null : s.post.author.avatar);
            b.whoseName.setText(alias);
            CharSequence words = in.mohammad.ramiz.confess.ui.feed.PostCardBinder.words(this, s.post);
            b.whoseWords.setVisibility(s.post.sensitive ? View.GONE : View.VISIBLE);      // covered on the card, so not here either
            b.whoseWords.setText(words == null || s.post.sensitive ? "" : words.toString().replace('\n', ' ').trim());
        }

        if (s.screen == PostDetailViewModel.Screen.GONE) {
            showState(R.drawable.ic_mail_open, getString(R.string.detail_gone_title),
                    getString(R.string.detail_gone_body), R.string.detail_back_to_feed, v -> finish());
        } else if (s.screen == PostDetailViewModel.Screen.ERROR) {
            boolean offline = s.error != null && s.error.isOffline();
            showState(offline ? R.drawable.ic_wifi_off : R.drawable.ic_alert, getString(R.string.feed_error_title),
                    s.error != null ? s.error.userMessage(this) : getString(R.string.error_generic),
                    R.string.action_retry, v -> vm.retry());
        } else {
            b.state.setVisibility(View.GONE);
        }

        // Bottom: response bar, or "closed".
        b.bottom.setVisibility(content ? View.VISIBLE : View.GONE);
        if (content) {
            boolean open = s.post.commentsEnabled;
            b.inputBar.setVisibility(open ? View.VISIBLE : View.GONE);
            b.closedBar.setVisibility(open ? View.GONE : View.VISIBLE);
            if (!open) {
                b.counter.setVisibility(View.GONE);
                b.notice.setVisibility(View.GONE);
            }
        }

        adapter.submit(s, vm, () -> {
            if (content && held) {
                b.list.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        b.list.getViewTreeObserver().removeOnPreDrawListener(this);
                        letMove();
                        return true;
                    }
                });
            }
            if (content && firstContent) {
                firstContent = false;
                if (toResponses && s.post.commentsEnabled) focusInput();
            }
            // "Respond" in the list: down to the responses, once they're here to go to
            if (content && toResponses && (!s.comments.isEmpty() || s.footer != PostDetailViewModel.Footer.LOADING)) {
                toResponses = false;
                jumpToResponses(false);
            }
            maybeLoadMore();
            b.list.post(this::follow);
        });
    }

    private void showState(int icon, String title, String body, int action, View.OnClickListener click) {
        b.state.setVisibility(View.VISIBLE);
        b.stateIcon.setImageResource(icon);
        b.stateTitle.setText(title);
        b.stateBody.setText(body);
        b.stateAction.setText(action);
        b.stateAction.setOnClickListener(click);
    }

    private void maybeLoadMore() {
        if (shown == null || shown.screen != PostDetailViewModel.Screen.CONTENT) return;
        int last = layout.findLastVisibleItemPosition();
        if (last != RecyclerView.NO_POSITION && last >= adapter.getItemCount() - PREFETCH) vm.loadMore();
    }

    private void jumpToResponses(boolean focusInput) {
        int header = adapter.headerPosition();
        if (header >= 0) layout.scrollToPositionWithOffset(header, 0);
        if (focusInput) focusInput();
    }

    private void focusInput() {
        b.input.requestFocus();
        WindowCompat.getInsetsController(getWindow(), b.input).show(WindowInsetsCompat.Type.ime());
    }

    // ── Response input ───────────────────────────────────────────────────────

    private String input() {
        return b.input.getText() == null ? "" : b.input.getText().toString();
    }

    /** The GIF going with the next response (null = none). */
    @Nullable private in.mohammad.ramiz.confess.data.model.Gif gif;

    private void attachGif(@Nullable in.mohammad.ramiz.confess.data.model.Gif g) {
        gif = g;
        b.gifAttach.setVisibility(g != null ? View.VISIBLE : View.GONE);
        in.mohammad.ramiz.confess.ui.gif.GifViews.show(b.gifThumb, g, true);
        b.gifButton.setColorFilter(ContextCompat.getColor(this, g != null ? R.color.amber : R.color.text_secondary));
        updateInput();
    }

    private void updateInput() {
        int n = input().trim().length();
        boolean busy = Boolean.TRUE.equals(vm == null ? null : vm.sending().getValue());
        b.send.setEnabled(!busy && (n > 0 || gif != null) && n <= MAX_RESPONSE);
        b.counter.setVisibility(n >= COUNTER_FROM ? View.VISIBLE : View.GONE);
        b.counter.setText(getString(R.string.response_counter, n, MAX_RESPONSE));
        b.counter.setTextColor(ContextCompat.getColor(this, n > MAX_RESPONSE ? R.color.brick_text : R.color.text_muted));
    }

    private void send() {
        String text = input().trim();
        if ((text.isEmpty() && gif == null) || text.length() > MAX_RESPONSE) return;
        b.notice.setVisibility(View.GONE);
        vm.send(text, gif);
    }

    private void showSendError(ApiException e) {
        Haptics.reject(this);
        String message;
        if (e.is(ErrorCode.CONTENT_FLAGGED)) {
            message = Moderation.isEmptyAfterCleaning(e)
                    ? getString(R.string.compose_empty_after_clean)
                    : getString(R.string.response_flagged, getString(Moderation.reason(e)));
        } else if (e.is(ErrorCode.MODERATION_UNAVAILABLE)) {
            message = getString(R.string.response_unavailable);
        } else if (e.is(ErrorCode.COMMENTS_DISABLED)) {
            Note.bad(b.getRoot(), e.userMessage(this), Snackbar.LENGTH_LONG).setAnchorView(b.bottom).show();
            return;
        } else {
            Note.bad(b.getRoot(), e.userMessage(this), Snackbar.LENGTH_LONG).setAnchorView(b.bottom).show();
            return;
        }
        boolean soft = e.is(ErrorCode.MODERATION_UNAVAILABLE);
        b.notice.setBackgroundResource(soft ? R.drawable.bg_plate_amber : R.drawable.bg_plate_error);
        b.noticeIcon.setImageResource(soft ? R.drawable.ic_shield : R.drawable.ic_alert);
        b.noticeIcon.setImageTintList(android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(this, soft ? R.color.amber : R.color.brick_text)));
        b.noticeText.setText(message);
        b.notice.setVisibility(View.VISIBLE);
    }

    // ── Post actions ─────────────────────────────────────────────────────────

    private void postMenu(View anchor) {
        Post post = vm.post();
        if (post == null) return;
        PostMenu.show(anchor, post, new PostMenu.Listener() {
            @Override public void onDelete(@NonNull Post p) {
                DeleteFlow.confession(PostDetailActivity.this, p, () -> vm.gone());
            }
            @Override public void onReportPost(@NonNull Post p) {
                ReportSheet.show(getSupportFragmentManager(), p);
            }
            @Override public void onReportUser(@NonNull Post p, @NonNull String alias) {
                ReportSheet.showUser(getSupportFragmentManager(), alias, p.author.avatar);
            }
            @Override public void onBlocked(@NonNull String alias) {
                if (!isFinishing()) finish();
            }
        });
    }

    private void share() {
        Post post = vm.post();
        if (post == null) return;
        String alias = post.author != null ? "@" + post.author.alias : "";
        String text = "“" + in.mohammad.ramiz.confess.ui.feed.PostCardBinder.words(this, post) + "”\n" + alias + " " + getString(R.string.detail_share_footer);
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, getString(R.string.cd_share)));
    }

    // ── Card + response callbacks ────────────────────────────────────────────

    @Override
    public void onOpen(@NonNull Post post, boolean toResponses) {
        if (toResponses) jumpToResponses(post.commentsEnabled);
    }

    @Override
    public void onAuthor(@NonNull Post post) {
        if (post.author != null && post.author.alias != null) Nav.profile(this, post.author.alias);
    }

    @Override
    public void onResponseAuthor(@NonNull Comment c) {
        if (c.author != null && c.author.alias != null) Nav.profile(this, c.author.alias);
    }

    @Override
    public void onFelt(@NonNull Post post) {
        Haptics.tick(this);
        vm.toggleFelt();
    }

    @Override
    public void onReact(@NonNull Post post, @NonNull String reaction) {
        vm.react(reaction);
    }

    @Override
    public void onVote(@NonNull Post post, int option) {
        vm.vote(option);
    }

    @Override
    public void onMore(@NonNull Post post, @NonNull View anchor) {
        postMenu(anchor);
    }

    @Override
    public void onResponseMore(@NonNull Comment c, @NonNull View anchor) {
        String alias = c.author != null && c.author.alias != null ? c.author.alias : "";
        PostMenu.showResponse(anchor, alias, c.isMine, vm.canDelete(c), new PostMenu.ResponseListener() {
            @Override public void onDelete() {
                ConfessDialog.with(PostDetailActivity.this)
                        .quote(c.isMine ? getString(R.string.pop_your_response) : alias, c.text)
                        .icon(R.drawable.ic_trash)
                        .title(R.string.response_delete_title)
                        .body(R.string.response_delete_body)
                        .danger()
                        .primary(R.string.action_delete, d -> d.letGo(() -> vm.deleteComment(c)))
                        .secondary(R.string.pop_keep_it, null)
                        .show();
            }
            @Override public void onReport() {
                ReportSheet.showComment(getSupportFragmentManager(), c);
            }
            @Override public void onBlock(@NonNull String a) {
                in.mohammad.ramiz.confess.ui.people.BlockFlow.confirm(PostDetailActivity.this, a,
                        c.author == null ? null : c.author.avatar, null);
            }
        });
    }

    // ── What happened next, and me too ───────────────────────────────────────

    private interface Send {
        void go(@NonNull String words, @NonNull ConfessDialog d);
    }

    /** A few words of mine under this confession, on a card of their own. */
    private void ask(@NonNull Post p, int title, int body, int hint, int max, int send, @NonNull Send go) {
        ConfessDialog.with(this)
                .quote(p.isMine ? getString(R.string.pop_your_confession) : p.author == null ? null : p.author.alias, in.mohammad.ramiz.confess.ui.feed.PostCardBinder.words(this, p))
                .title(title)
                .body(body)
                .input(hint, null, android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, max)
                .needs(t -> !t.trim().isEmpty())
                .primary(send, d -> {
                    d.busy(true);
                    go.go(d.text().trim(), d);
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    /** They're out; when they were heavy, a number comes after them. */
    private void out(@NonNull ConfessDialog d, @NonNull String words) {
        d.done(() -> {
            if (!isFinishing() && in.mohammad.ramiz.confess.core.Care.heavy(words)) in.mohammad.ramiz.confess.core.Care.tell(this);
        });
    }

    @Override
    public void onReport(@NonNull Post post) {
        ReportSheet.show(getSupportFragmentManager(), post);
    }

    @Override
    public void onAddNext(@NonNull Post post) {
        ask(post, R.string.next_title, R.string.next_body, R.string.next_hint, 1000, R.string.next_send, (words, d) ->
                vm.addNext(words, new in.mohammad.ramiz.confess.data.api.ApiCallback<in.mohammad.ramiz.confess.data.model.Letters.Update>() {
                    @Override public void onSuccess(in.mohammad.ramiz.confess.data.model.Letters.Update u) { out(d, words); }
                    @Override public void onError(ApiException e) { d.error(Moderation.explain(PostDetailActivity.this, e)); }
                }));
    }

    @Override
    public void onNextMore(@NonNull in.mohammad.ramiz.confess.data.model.Letters.Update u, @NonNull View anchor) {
        new in.mohammad.ramiz.confess.ui.components.MenuCard(this).row(R.drawable.ic_trash, getString(R.string.action_delete), true, false, () ->
                ConfessDialog.with(this).quote(null, u.text).title(R.string.next_delete).body(R.string.next_delete_body).danger()
                        .primary(R.string.action_delete, d -> {
                            d.busy(true);
                            vm.removeNext(u, new in.mohammad.ramiz.confess.data.api.ApiCallback<com.google.gson.JsonObject>() {
                                @Override public void onSuccess(com.google.gson.JsonObject x) { d.done(null); }
                                @Override public void onError(ApiException e) { d.error(e.userMessage(PostDetailActivity.this)); }
                            });
                        })
                        .secondary(R.string.pop_keep_it, null)
                        .show()).show(anchor, false);
    }

    @Override
    public void onEcho(@NonNull Post post) {
        ask(post, R.string.echo_title, R.string.echo_body, R.string.echo_hint, MAX_RESPONSE, R.string.echo_send, (words, d) ->
                vm.addEcho(words, new in.mohammad.ramiz.confess.data.api.ApiCallback<Comment>() {
                    @Override public void onSuccess(Comment c) { out(d, words); }
                    @Override public void onError(ApiException e) { d.error(Moderation.explain(PostDetailActivity.this, e)); }
                }));
    }

    @Override
    public void onRetryMore() {
        vm.retryMore();
    }
}
