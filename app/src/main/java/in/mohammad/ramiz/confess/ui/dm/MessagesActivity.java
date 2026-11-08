package in.mohammad.ramiz.confess.ui.dm;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.dm.DmSocket;
import in.mohammad.ramiz.confess.databinding.ActivityMessagesBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmChatBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmHeaderBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Messages: my chats, newest first (the last line is decrypted on this phone), and a row for
 * requests waiting. With {@link #EXTRA_REQUESTS} it lists those requests instead. Also where
 * messages are turned on for this device, or where it waits for approval.
 *
 * <p>The first row of the list is a tall header (big title, the encrypted line, Letty on a glow,
 * plus the setup card / requests row / empty state) so chats start low, in thumb reach. Once it
 * scrolls away a small title fades into the top bar.
 */
public class MessagesActivity extends BaseActivity {

    public static final String EXTRA_REQUESTS = "requests";

    private ActivityMessagesBinding b;
    private ItemDmHeaderBinding h;
    private DmEngine engine;
    private boolean requestsBox;
    private final List<DmModels.Conv> chats = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    @Nullable private String cursor;
    private boolean loading, ended;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityMessagesBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        // No parent: the list has no LayoutManager yet, and RecyclerView can't make params without one.
        h = ItemDmHeaderBinding.inflate(getLayoutInflater());
        h.getRoot().setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.list, false);
        engine = DmEngine.get(this);
        requestsBox = getIntent().getBooleanExtra(EXTRA_REQUESTS, false);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.settings.setOnClickListener(v -> Nav.messageSettings(this));
        b.settings.setVisibility(requestsBox ? View.GONE : View.VISIBLE);
        b.title.setText(requestsBox ? R.string.dm_requests_title : R.string.dm_title);
        h.bigTitle.setText(requestsBox ? R.string.dm_requests_title : R.string.dm_title);
        if (requestsBox) h.bigTitle.setTextSize(34);
        h.requestsRow.setOnClickListener(v -> Nav.messageRequests(this));
        if (requestsBox) {
            h.stateTitle.setText(R.string.dm_requests_empty_title);
            h.stateBody.setText(R.string.dm_requests_empty_body);
        }

        LinearLayoutManager lm = new LinearLayoutManager(this);
        b.list.setLayoutManager(lm);
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0 && lm.findLastVisibleItemPosition() >= chats.size() + 1 - 5) load(false);
                fadeTopBar(lm);
            }
        });
        b.refresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(this, R.color.surface_high));
        b.refresh.setOnRefreshListener(() -> {
            engine.syncNow();
            load(true);
        });

        DmEvents.setup().observe(this, this::renderSetup);
        DmEvents.changes().observe(this, t -> adapter.notifyDataSetChanged());
        b.loading.setVisibility(View.VISIBLE);
    }

    /** The small top-bar title shows only once the big one has scrolled under the bar. */
    private void fadeTopBar(LinearLayoutManager lm) {
        float a;
        View first = lm.findViewByPosition(0);
        if (first == null) {
            a = 1f;
        } else {
            float d = getResources().getDisplayMetrics().density;
            float gone = -first.getTop() - 150 * d;           // the big title sits ~170dp down
            a = Math.max(0f, Math.min(1f, gone / (48 * d)));
        }
        b.title.setAlpha(a);
        b.topLine.setAlpha(a);
    }

    @Override
    protected void onStart() {
        super.onStart();
        DmSocket.acquire(this);
    }

    @Override
    protected void onStop() {
        DmSocket.release();
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        engine.ensureOn(setupDone);                   // keys are made here the first time, automatically
        engine.syncNow();
        load(true);
    }

    /**
     * Messages set themselves up: no button to make keys. While the keys are being made the card
     * says so; a second device waits for approval; only a failure offers "Try again".
     */
    private void renderSetup(@Nullable DmEvents.Setup s) {
        if (s == null || s == DmEvents.Setup.ACTIVE || s == DmEvents.Setup.UNKNOWN) {
            h.setup.setVisibility(View.GONE);
            return;
        }
        h.setup.setVisibility(View.VISIBLE);
        h.setupAction.setVisibility(View.GONE);
        switch (s) {
            case PENDING:
                h.setupTitle.setText(R.string.dm_pending_title);
                h.setupBody.setText(getString(R.string.dm_pending_body, engine.myApproveCode()));
                break;
            case OFF:
                h.setupTitle.setText(R.string.dm_off_title);
                h.setupBody.setText(R.string.dm_off_body);
                break;
            case FAILED:
                h.setupTitle.setText(R.string.dm_setup_failed_title);
                h.setupBody.setText(R.string.dm_setup_failed_body);
                h.setupAction.setVisibility(View.VISIBLE);
                h.setupAction.setText(R.string.dm_try_again);
                h.setupAction.setOnClickListener(v -> engine.ensureOn(setupDone));
                break;
            default:                                            // NONE / SETTING_UP: happening now
                h.setupTitle.setText(R.string.dm_securing_title);
                h.setupBody.setText(R.string.dm_securing_body);
        }
    }

    private final DmEngine.Done<DmEvents.Setup> setupDone = new DmEngine.Done<DmEvents.Setup>() {
        @Override public void ok(DmEvents.Setup v) {
            renderSetup(v);
            engine.syncNow();
        }
        @Override public void fail(@NonNull ApiException e) {
            if (e.httpStatus != 503) Snackbar.make(b.root, e.userMessage(MessagesActivity.this), Snackbar.LENGTH_LONG).show();
        }
    };

    private void load(boolean fresh) {
        if (loading || (!fresh && (ended || cursor == null))) return;
        loading = true;
        engine.conversations(requestsBox ? "requests" : "chats", fresh ? null : cursor,
                new DmEngine.Done<DmModels.ConvPage>() {
                    @Override public void ok(DmModels.ConvPage page) {
                        loading = false;
                        if (fresh) chats.clear();
                        chats.addAll(page.items);
                        cursor = page.nextCursor;
                        ended = cursor == null;
                        engine.setRequestCount(page.requests);
                        h.requestsRow.setVisibility(!requestsBox && page.requests > 0 ? View.VISIBLE : View.GONE);
                        h.requestsText.setText(getResources().getQuantityString(R.plurals.dm_requests_row,
                                page.requests, page.requests));
                        publish();
                    }
                    @Override public void fail(@NonNull ApiException e) {
                        loading = false;
                        publish();
                        if (e.httpStatus != 503) Snackbar.make(b.root, e.userMessage(MessagesActivity.this), Snackbar.LENGTH_LONG).show();
                    }
                });
    }

    private void publish() {
        b.refresh.setRefreshing(false);
        b.loading.setVisibility(View.GONE);
        h.state.setVisibility(chats.isEmpty() ? View.VISIBLE : View.GONE);
        h.listLabel.setVisibility(!requestsBox && !chats.isEmpty() ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
    }

    // ── List ──────────────────────────────────────────────────────────────────

    private static final int TYPE_HEADER = 0, TYPE_CHAT = 1;

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemViewType(int position) {
            return position == 0 ? TYPE_HEADER : TYPE_CHAT;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_HEADER) {
                if (h.getRoot().getParent() instanceof ViewGroup) {
                    ((ViewGroup) h.getRoot().getParent()).removeView(h.getRoot());
                }
                return new RecyclerView.ViewHolder(h.getRoot()) { };
            }
            return new Holder(ItemDmChatBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof Holder) ((Holder) holder).bind(chats.get(position - 1));
        }

        @Override
        public int getItemCount() {
            return chats.size() + 1;
        }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final ItemDmChatBinding v;

        Holder(ItemDmChatBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void bind(DmModels.Conv c) {
            Context ctx = v.getRoot().getContext();
            String alias = c.with != null ? c.with.alias : "";
            v.avatar.setAvatar(c.with != null ? c.with.avatar : null);
            v.alias.setText("@" + alias);
            v.time.setText(Formats.relative(c.lastMessageAt).toUpperCase(java.util.Locale.getDefault()));
            v.timerIcon.setVisibility(c.timerSeconds > 0 ? View.VISIBLE : View.GONE);
            DmMessage last = engine.lastMessageNow(c.id);
            String preview;
            if (last != null && !last.isNotice()) {
                String line = last.isGif() ? ctx.getString(R.string.dm_preview_gif) : last.preview();
                preview = last.mine ? ctx.getString(R.string.dm_you_prefix, line) : line;
            } else if (!c.accepted() && c.requestedByMe) {
                preview = ctx.getString(R.string.dm_preview_request_sent);
            } else if (c.pending > 0) {
                preview = ctx.getString(R.string.dm_preview_encrypted);
            } else {
                preview = ctx.getString(R.string.dm_preview_none);
            }
            v.preview.setText(preview);
            int unread = engine.unreadNow(c.id);
            v.count.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
            v.count.setText(unread > 99 ? "99+" : Integer.toString(unread));
            v.alias.setTextColor(ContextCompat.getColor(ctx, unread > 0 ? R.color.amber : R.color.text_primary));
            v.row.setOnClickListener(x -> {
                engine.remember(c);
                Nav.chat(ctx, c.id, alias);
            });
        }
    }
}
