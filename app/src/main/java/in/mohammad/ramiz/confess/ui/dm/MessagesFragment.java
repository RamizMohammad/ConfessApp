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
import androidx.fragment.app.Fragment;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Whispers (Messages): my chats, newest first (the last line is decrypted on this phone), and a row for
 * requests waiting. With {@link #EXTRA_REQUESTS} it lists those requests instead. Also where
 * messages are turned on for this device, or where it waits for approval.
 *
 * <p>The first row of the list is a tall header (big title, the encrypted line, Letty on a glow,
 * plus the setup card / requests row / empty state) so chats start low, in thumb reach. Once it
 * scrolls away a small title fades into the top bar.
 *
 * <p>A fragment so it can be a swipeable page on Home ({@link #embedded()}: no back button, room for
 * the floating bar) as well as its own screen (MessagesActivity: the requests box, links from
 * notifications / Settings). The live socket and syncing run only while the page is on screen
 * (RESUMED) — Home keeps its pages alive, but only the one showing is resumed.
 */
public class MessagesFragment extends Fragment {

    private static final String ARG_REQUESTS = "requests";
    private static final String ARG_EMBEDDED = "embedded";

    /** Home's Whispers page. */
    @NonNull
    public static MessagesFragment embedded() {
        return make(false, true);
    }

    /** On its own screen (MessagesActivity), optionally as the requests box. */
    @NonNull
    public static MessagesFragment standalone(boolean requests) {
        return make(requests, false);
    }

    private static MessagesFragment make(boolean requests, boolean embedded) {
        MessagesFragment f = new MessagesFragment();
        Bundle a = new Bundle();
        a.putBoolean(ARG_REQUESTS, requests);
        a.putBoolean(ARG_EMBEDDED, embedded);
        f.setArguments(a);
        return f;
    }

    private ActivityMessagesBinding b;
    private ItemDmHeaderBinding h;
    private DmEngine engine;
    private boolean requestsBox;
    private final List<DmModels.Conv> chats = new ArrayList<>();
    /** What the list shows: the chats, filtered by the search pill (on this phone, by alias). */
    private final List<DmModels.Conv> shown = new ArrayList<>();
    private String filter = "";
    private final Adapter adapter = new Adapter();
    @Nullable private String cursor;
    private boolean loading, ended;
    /** When the list last came from the server (uptime ms); coming back sooner skips the refresh. */
    private long fetchedAt;
    /** Opening the page again within this re-uses the list (new messages still arrive live). */
    private static final long FRESH_MS = 30_000;
    private boolean backFromChat;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = ActivityMessagesBinding.inflate(inflater, container, false);
        // No parent: the list has no LayoutManager yet, and RecyclerView can't make params without one.
        h = ItemDmHeaderBinding.inflate(inflater);
        h.getRoot().setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        boolean embedded = requireArguments().getBoolean(ARG_EMBEDDED, false);
        requestsBox = requireArguments().getBoolean(ARG_REQUESTS, false);
        EdgeInsets.padTop(b.topBar);
        if (embedded) in.mohammad.ramiz.confess.ui.home.NavBar.reserveSpace(b.list, true);   // clears the docked bar
        else EdgeInsets.padBottom(b.list, false);
        engine = DmEngine.get(requireContext());

        b.back.setVisibility(embedded ? View.GONE : View.VISIBLE);          // a Home page: no way "back"
        b.back.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        b.settings.setOnClickListener(v -> Nav.messageSettings(requireContext()));
        b.settings.setVisibility(requestsBox ? View.GONE : View.VISIBLE);
        b.title.setText(requestsBox ? R.string.dm_requests_title : R.string.dm_title);
        h.bigTitle.setText(requestsBox ? R.string.dm_requests_title : R.string.dm_title);
        if (requestsBox) h.bigTitle.setTextSize(34);
        h.requestsRow.setOnClickListener(v -> Nav.messageRequests(requireContext()));
        h.chatSearch.setText(filter);
        h.chatSearch.addTextChangedListener(new in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher(t -> {
            filter = t == null ? "" : t.toString().trim().replace("@", "").toLowerCase(java.util.Locale.ROOT);
            h.chatSearchClear.setVisibility(filter.isEmpty() ? View.GONE : View.VISIBLE);
            publish();
        }));
        h.chatSearchClear.setOnClickListener(v -> h.chatSearch.setText(""));
        if (requestsBox) {
            h.stateTitle.setText(R.string.dm_requests_empty_title);
            h.stateBody.setText(R.string.dm_requests_empty_body);
        }

        LinearLayoutManager lm = new LinearLayoutManager(requireContext());
        b.list.setLayoutManager(lm);
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0 && lm.findLastVisibleItemPosition() >= chats.size() + 1 - 5) load(false);
                fadeTopBar(lm);
            }
        });
        b.refresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(requireContext(), R.color.surface_high));
        b.refresh.setOnRefreshListener(() -> {
            engine.syncNow();
            load(true);                                      // pulling always asks the server
        });

        DmEvents.setup().observe(getViewLifecycleOwner(), this::renderSetup);
        DmEvents.changes().observe(getViewLifecycleOwner(), t -> adapter.notifyDataSetChanged());
        // The saved list first (instant); skeleton rows only while there's nothing saved yet.
        skeleton(true);
        engine.cachedConversations(box(), new DmEngine.Done<DmModels.ConvPage>() {
            @Override public void ok(@Nullable DmModels.ConvPage page) {
                if (b == null || !isAdded() || page == null || !chats.isEmpty()) return;   // the server won the race
                apply(page, true);
            }
            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    private String box() {
        return requestsBox ? "requests" : "chats";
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

    /** The live socket only while this page / screen is actually showing. */
    private boolean socketHeld;

    @Override
    public void onPause() {
        if (socketHeld) {
            DmSocket.release();
            socketHeld = false;
        }
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        h.skeleton.stopShimmer();
        b.list.setAdapter(null);
        b = null;
        super.onDestroyView();
    }

    /** Home: tapping the Whispers tab again. */
    public void scrollToTop() {
        if (b != null) b.list.smoothScrollToPosition(0);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!socketHeld) {
            DmSocket.acquire(requireContext());
            socketHeld = true;
        }
        engine.ensureOn(setupDone);                   // keys are made here the first time, automatically
        engine.syncNow();
        // In the background: the saved list is already showing. Swiping back within FRESH_MS re-uses it.
        // Back from a chat: always (a sent message moves that chat to the top).
        if (backFromChat || fetchedAt == 0 || android.os.SystemClock.uptimeMillis() - fetchedAt > FRESH_MS) load(true);
        backFromChat = false;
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
            if (b == null) return;
            renderSetup(v);
            engine.syncNow();
        }
        @Override public void fail(@NonNull ApiException e) {
            if (b != null && e.httpStatus != 503) Snackbar.make(b.root, e.userMessage(requireContext()), Snackbar.LENGTH_LONG).show();
        }
    };

    private void load(boolean fresh) {
        if (loading || (!fresh && (ended || cursor == null))) return;
        loading = true;
        engine.conversations(box(), fresh ? null : cursor,
                new DmEngine.Done<DmModels.ConvPage>() {
                    @Override public void ok(DmModels.ConvPage page) {
                        loading = false;
                        if (fresh) fetchedAt = android.os.SystemClock.uptimeMillis();
                        if (b == null || !isAdded()) return;              // left while loading
                        apply(page, fresh);
                    }
                    @Override public void fail(@NonNull ApiException e) {
                        loading = false;
                        if (b == null || !isAdded()) return;
                        boolean hadList = !chats.isEmpty();
                        boolean pulled = b.refresh.isRefreshing();
                        publish();
                        // With the saved list on screen, a failed background refresh stays quiet
                        // (offline, server busy); a pull-to-refresh or an empty page still says why.
                        if (e.httpStatus != 503 && (!hadList || pulled || !fresh)) {
                            Snackbar.make(b.root, e.userMessage(requireContext()), Snackbar.LENGTH_LONG).show();
                        }
                    }
                });
    }

    /** A page of chats → the list (a fresh one replaces it), the requests row, the badge. */
    private void apply(@NonNull DmModels.ConvPage page, boolean fresh) {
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

    /** Shimmering chat rows in the header, where the chats will appear (instead of a spinner). */
    private void skeleton(boolean on) {
        b.loading.setVisibility(View.GONE);
        if (on) {
            h.state.setVisibility(View.GONE);
            h.searchBox.setVisibility(View.GONE);
            h.skeleton.setVisibility(View.VISIBLE);
            h.skeleton.startShimmer();
        } else if (h.skeleton.getVisibility() == View.VISIBLE) {
            h.skeleton.stopShimmer();
            h.skeleton.setVisibility(View.GONE);
        }
    }

    private void publish() {
        if (b == null) return;
        b.refresh.setRefreshing(false);
        skeleton(false);
        shown.clear();
        for (DmModels.Conv c : chats) {
            String alias = c.with != null && c.with.alias != null ? c.with.alias.toLowerCase(java.util.Locale.ROOT) : "";
            if (filter.isEmpty() || alias.contains(filter)) shown.add(c);
        }
        // The search pill only once there's something to search.
        h.searchBox.setVisibility(chats.isEmpty() && filter.isEmpty() ? View.GONE : View.VISIBLE);
        boolean none = shown.isEmpty();
        h.state.setVisibility(none ? View.VISIBLE : View.GONE);
        if (none && !filter.isEmpty()) {
            h.stateTitle.setText(getString(R.string.dm_search_none, filter));
            h.stateBody.setText("");
        } else if (none) {
            h.stateTitle.setText(requestsBox ? R.string.dm_requests_empty_title : R.string.dm_empty_title);
            h.stateBody.setText(requestsBox ? R.string.dm_requests_empty_body : R.string.dm_empty_body);
        }
        h.listLabel.setVisibility(!requestsBox && !shown.isEmpty() ? View.VISIBLE : View.GONE);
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
            if (holder instanceof Holder) ((Holder) holder).bind(shown.get(position - 1));
        }

        @Override
        public int getItemCount() {
            return shown.size() + 1;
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
            // Unread: amber name, a ring on the aura, the last line bold and bright.
            boolean fresh = unread > 0;
            v.alias.setTextColor(ContextCompat.getColor(ctx, fresh ? R.color.amber : R.color.text_primary));
            v.avatar.setAuraSelected(fresh);
            v.unreadDot.setVisibility(fresh ? View.VISIBLE : View.GONE);
            v.preview.setTextColor(ContextCompat.getColor(ctx, fresh ? R.color.text_primary : R.color.text_secondary));
            v.preview.setTypeface(null, fresh ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            v.time.setTextColor(ContextCompat.getColor(ctx, fresh ? R.color.amber : R.color.text_muted));
            v.row.setOnClickListener(x -> {
                backFromChat = true;
                engine.remember(c);
                Nav.chat(ctx, c.id, alias);
            });
        }
    }
}
