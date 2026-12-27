package in.mohammad.ramiz.confess.ui.dm;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.dm.DmSocket;
import in.mohammad.ramiz.confess.databinding.ActivityMessagesBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmChatBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmHeaderBinding;
import in.mohammad.ramiz.confess.ui.components.MiniCandle;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * Whispers: my chats by candlelight, newest first. Their last words are read on this phone.
 *
 * <p>The first row of the list is the header ({@code item_dm_header}): the title and the candle, the
 * setup plate (only while keys are made, or a new phone waits), the newest whisper I haven't read as a
 * sealed letter (its words don't show; that chat isn't repeated below), and who's asking to get in
 * ({@link RequestsFragment}). Each row has a small candle as tall as the time its last words have left.
 *
 * <p>Under the title stand two words, "Two of you" and "Groups" ({@code GroupsTab}): the second half of the page.
 *
 * <p>The search icon opens into a box; it looks through chats and requests by name, on this phone.
 *
 * <p>A fragment so it can be a swipeable page on Home ({@link #embedded()}: no back button, room for
 * the bottom bar) as well as its own screen (MessagesActivity). The live socket and syncing run only
 * while the page is on screen (RESUMED): Home keeps its pages alive, but only the one showing is resumed.
 */
public class MessagesFragment extends Fragment {

    private static final String ARG_EMBEDDED = "embedded";

    /** Home's Whispers page. */
    @NonNull
    public static MessagesFragment embedded() {
        return make(true);
    }

    /** On its own screen (MessagesActivity). */
    @NonNull
    public static MessagesFragment standalone() {
        return make(false);
    }

    private static MessagesFragment make(boolean embedded) {
        MessagesFragment f = new MessagesFragment();
        Bundle a = new Bundle();
        a.putBoolean(ARG_EMBEDDED, embedded);
        f.setArguments(a);
        return f;
    }

    /** One chat as the list shows it. {@code look} changes when it has to be drawn again. */
    private static final class Row {
        @NonNull final DmModels.Conv c;
        @Nullable DmMessage last;
        long at;
        int unread;
        boolean writing;
        @NonNull String look = "";

        Row(@NonNull DmModels.Conv c) {
            this.c = c;
        }

        @NonNull
        String alias() {
            return c.with != null && c.with.alias != null ? c.with.alias : "";
        }
    }

    /** Opening the page again within this re-uses the list (new messages still arrive live). */
    private static final long FRESH_MS = 30_000;
    private static final long WRITING_MS = 6000;

    private ActivityMessagesBinding b;
    private ItemDmHeaderBinding h;
    private DmEngine engine;
    private LinearLayoutManager layout;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<DmModels.Conv> chats = new ArrayList<>(), asking = new ArrayList<>();
    private Map<String, DmEngine.Glance> glances = new HashMap<>();
    /** Chats somebody is writing in, and until when that counts. */
    private final Map<String, Long> writing = new HashMap<>();
    /** The rows under the header. */
    private List<Row> rows = new ArrayList<>();
    /** The chat that lies on top as a sealed letter. */
    @Nullable private Row letter;
    @NonNull private String filter = "";
    private final Adapter adapter = new Adapter();
    @Nullable private String cursor;
    private boolean loading, ended, known, came, lit, opening, finding;
    private int waiting;
    /** When the list last came from the server (uptime ms); coming back sooner skips the refresh. */
    private long fetchedAt;
    private boolean backFromChat;
    /** "Two of you" / "Groups": the other half of this page. */
    private in.mohammad.ramiz.confess.ui.groups.GroupsTab tab;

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
        EdgeInsets.padTop(b.topBar);
        if (embedded) NavBar.reserveSpace(b.list, true);        // clears the docked bar
        else EdgeInsets.padBottom(b.list, false);
        if (embedded) NavBar.reserveSpace(b.groupBar, true);
        else EdgeInsets.padBottom(b.groupBar, false);
        engine = DmEngine.get(requireContext());
        came = lit = opening = known = finding = false;                    // a new view: nothing has come in yet
        letter = null;
        rows = new ArrayList<>();
        filter = "";

        b.back.setVisibility(embedded ? View.GONE : View.VISIBLE);          // a Home page: no way "back"
        b.back.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());
        b.settings.setOnClickListener(v -> Nav.messageSettings(requireContext()));
        b.search.setOnClickListener(v -> searching(true));
        b.searchClose.setOnClickListener(v -> searching(false));
        b.searchClear.setOnClickListener(v -> b.searchInput.setText(""));
        b.searchInput.addTextChangedListener(new SimpleTextWatcher(t -> {
            String now = t.trim().replace("@", "").toLowerCase(Locale.ROOT);
            b.searchClear.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
            if (now.equals(filter)) return;
            filter = now;
            render();
        }));
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), closeSearch);
        h.requestsRow.setOnClickListener(v -> {
            backFromChat = true;                                 // who was let in is a chat now
            Nav.messageRequests(requireContext());
        });
        h.stateAction.setOnClickListener(v -> Nav.search(requireContext()));
        h.letter.setOnClickListener(v -> open());
        h.letterSeal.set(false);
        h.candle.setWax(46, false);
        h.candle.setLit(false);
        b.glow.setAlpha(0f);
        tab = new in.mohammad.ramiz.confess.ui.groups.GroupsTab(this, b, h, () -> {
            if (!tab.on()) renderSetup(DmEvents.currentSetup());
            render();
        });

        layout = new LinearLayoutManager(requireContext());
        b.list.setLayoutManager(layout);
        b.list.setItemAnimator(null);                            // until the first chats are in their places
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0 && layout.findLastVisibleItemPosition() >= rows.size() + 1 - 5) load(false);
                followScroll();
            }
        });
        b.refresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(requireContext(), R.color.surface_high));
        b.refresh.setOnRefreshListener(() -> {
            if (tab.on()) {
                tab.load();
                return;
            }
            engine.syncNow();
            load(true);                                          // pulling always asks the server
        });

        DmEvents.setup().observe(getViewLifecycleOwner(), this::renderSetup);
        DmEvents.changes().observe(getViewLifecycleOwner(), t -> look());
        DmEvents.typing().observe(getViewLifecycleOwner(), this::onTyping);
        // The saved list first (instant); skeleton rows only while there's nothing saved yet.
        skeleton(true);
        engine.cachedConversations("chats", new DmEngine.Done<DmModels.ConvPage>() {
            @Override public void ok(@Nullable DmModels.ConvPage page) {
                if (b == null || !isAdded() || page == null || known) return;   // the server won the race
                apply(page, true);
            }
            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    /** The light goes up with the header, the small title comes in once the big one is under the bar. */
    private void followScroll() {
        float dp = getResources().getDisplayMetrics().density;
        if (layout.getChildCount() == 0) return;
        View first = layout.findViewByPosition(0);
        float gone = first == null ? 9999 * dp : -first.getTop();
        b.glow.setTranslationY(-Math.min(gone, 460 * dp));
        b.topFade.setAlpha(Math.max(0f, Math.min(1f, gone / (20 * dp))));
        b.title.setAlpha(searchOpen() ? 0f : Math.max(0f, Math.min(1f, (gone - 24 * dp) / (22 * dp))));
    }

    /** The live socket only while this page / screen is actually showing. */
    private boolean socketHeld;

    @Override
    public void onResume() {
        super.onResume();
        if (!socketHeld) {
            DmSocket.acquire(requireContext());
            socketHeld = true;
        }
        closeSearch.setEnabled(searchOpen());
        lightUp();
        engine.ensureOn(setupDone);                   // keys are made here the first time, automatically
        engine.syncNow();
        // In the background: the saved list is already showing. Swiping back within FRESH_MS re-uses it.
        // Back from a chat: always (a sent message moves that chat to the top).
        if (backFromChat || fetchedAt == 0 || SystemClock.uptimeMillis() - fetchedAt > FRESH_MS) load(true);
        else look();                                  // times and candles have moved on
        backFromChat = false;
        opening = false;
        if (letter != null) h.letterSeal.set(true);   // it was broken, but its words are still unread
        tab.resume();
        render();
    }

    @Override
    public void onPause() {
        if (socketHeld) {
            DmSocket.release();
            socketHeld = false;
        }
        closeSearch.setEnabled(false);
        tab.pause();
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        handler.removeCallbacksAndMessages(null);
        h.skeleton.stopShimmer();
        b.list.setAdapter(null);
        b = null;
        super.onDestroyView();
    }

    /** Home: tapping the Whispers tab again. */
    public void scrollToTop() {
        if (b != null) b.list.smoothScrollToPosition(0);
    }

    // ── The candle, and setting up ────────────────────────────────────────────

    /** The candle is lit, and its light opens over the page: once each time the page is made. */
    private void lightUp() {
        if (lit || b == null || tab.on()) return;
        DmEvents.Setup s = DmEvents.currentSetup();
        if (s != null && s != DmEvents.Setup.ACTIVE && s != DmEvents.Setup.UNKNOWN && s != DmEvents.Setup.PENDING) {
            h.candle.setLit(false);
            b.glow.setAlpha(0f);
            return;
        }
        lit = true;
        b.glow.setAlpha(1f);
        if (!Motion.enabled()) {
            h.candle.setLit(true);
            return;
        }
        h.candle.light();
        b.glow.setAlpha(0f);
        b.glow.setScaleX(.5f);
        b.glow.setScaleY(.5f);
        b.glow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(900).setInterpolator(Motion.ARRIVE).withLayer().start();
    }

    /**
     * Whispers set themselves up: no button to make keys. While the keys are being made the plate says so
     * and the candle isn't lit yet; a new phone waits for the old one; only a failure offers "Try again".
     */
    private void renderSetup(@Nullable DmEvents.Setup s) {
        if (b == null) return;
        if (tab.on()) {                                         // groups need no keys
            h.setup.setVisibility(View.GONE);
            return;
        }
        boolean making = s == DmEvents.Setup.NONE || s == DmEvents.Setup.SETTING_UP;
        h.subtitle.setText(making ? R.string.dm_lighting : R.string.dm_e2e_chip);
        if (s == null || s == DmEvents.Setup.ACTIVE || s == DmEvents.Setup.UNKNOWN) {
            h.setup.setVisibility(View.GONE);
            if (isResumed()) lightUp();
            return;
        }
        if (s != DmEvents.Setup.PENDING) {
            lit = false;
            h.candle.setLit(false);
            b.glow.animate().cancel();
            b.glow.setAlpha(0f);
        } else if (isResumed()) {
            lightUp();
        }
        h.setup.setVisibility(View.VISIBLE);
        h.setupAction.setVisibility(View.GONE);
        h.setupCode.setVisibility(View.GONE);
        h.setupRing.setVisibility(making ? View.VISIBLE : View.GONE);
        switch (s) {
            case PENDING:
                h.setupTitle.setText(R.string.dm_pending_title);
                h.setupBody.setText(R.string.dm_pending_body);
                code(engine.myApproveCode());
                break;
            case OFF:
                h.setupTitle.setText(R.string.dm_off_title);
                h.setupBody.setText(R.string.dm_off_body);
                break;
            case FAILED:
                h.setupTitle.setText(R.string.dm_setup_failed_title);
                h.setupBody.setText(R.string.dm_setup_failed_body);
                h.setupAction.setVisibility(View.VISIBLE);
                h.setupAction.setOnClickListener(v -> engine.ensureOn(setupDone));
                break;
            default:                                            // NONE / SETTING_UP: happening now
                h.setupTitle.setText(R.string.dm_securing_title);
                h.setupBody.setText(R.string.dm_securing_body);
        }
    }

    /** The code of a new phone, one number on each piece of paper. */
    private void code(@Nullable String digits) {
        if (digits == null || digits.isEmpty()) return;
        h.setupCode.setVisibility(View.VISIBLE);
        h.setupCode.setContentDescription(digits.replaceAll("(.)", "$1 ").trim());
        h.setupCode.removeAllViews();
        int gap = Math.round(3 * getResources().getDisplayMetrics().density);
        for (int i = 0; i < digits.length(); i++) {
            TextView t = new TextView(requireContext());
            t.setTextAppearance(R.style.TextAppearance_Confess_PopTitle);
            t.setTextColor(ContextCompat.getColor(requireContext(), R.color.paper_ink));
            t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 25);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundResource(R.drawable.bg_code_tile);
            t.setText(digits.substring(i, i + 1));
            t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMargins(gap, 0, gap, 0);
            h.setupCode.addView(t, lp);
        }
    }

    private final DmEngine.Done<DmEvents.Setup> setupDone = new DmEngine.Done<DmEvents.Setup>() {
        @Override public void ok(DmEvents.Setup v) {
            if (b == null) return;
            renderSetup(v);
            engine.syncNow();
        }
        @Override public void fail(@NonNull ApiException e) {
            if (b != null && isAdded() && e.httpStatus != 503) {
                Note.bad(b.root, e.userMessage(requireContext()), Snackbar.LENGTH_LONG).show();
            }
        }
    };

    // ── Loading ───────────────────────────────────────────────────────────────

    private void load(boolean fresh) {
        if (loading || (!fresh && (ended || cursor == null))) return;
        loading = true;
        engine.conversations("chats", fresh ? null : cursor, new DmEngine.Done<DmModels.ConvPage>() {
            @Override public void ok(DmModels.ConvPage page) {
                loading = false;
                if (fresh) fetchedAt = SystemClock.uptimeMillis();
                if (b == null || !isAdded()) return;              // left while loading
                b.refresh.setRefreshing(false);
                apply(page, fresh);
            }
            @Override public void fail(@NonNull ApiException e) {
                loading = false;
                if (b == null || !isAdded()) return;
                boolean hadList = !chats.isEmpty(), pulled = b.refresh.isRefreshing();
                b.refresh.setRefreshing(false);
                known = true;
                look();
                // With the saved list on screen, a failed background refresh stays quiet
                // (offline, server busy); a pull-to-refresh or an empty page still says why.
                if (e.httpStatus != 503 && (!hadList || pulled || !fresh)) {
                    Note.bad(b.root, e.userMessage(requireContext()), Snackbar.LENGTH_LONG).show();
                }
            }
        });
    }

    /** A page of chats: a fresh one replaces the list. */
    private void apply(@NonNull DmModels.ConvPage page, boolean fresh) {
        if (fresh) chats.clear();
        chats.addAll(page.items);
        cursor = page.nextCursor;
        ended = cursor == null;
        known = true;
        engine.setRequestCount(page.requests);
        if (page.requests == 0) {
            asking.clear();
        } else if (page.requests != waiting || asking.size() < Math.min(2, page.requests)) {
            whoAsks();
        }
        waiting = page.requests;
        look();
    }

    /** The people behind the number: two faces on the plate, and names to search through. */
    private void whoAsks() {
        engine.conversations("requests", null, new DmEngine.Done<DmModels.ConvPage>() {
            @Override public void ok(DmModels.ConvPage page) {
                if (b == null || !isAdded()) return;
                asking.clear();
                asking.addAll(page.items);
                look();
            }
            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    private void onTyping(@Nullable DmEvents.Typing t) {
        if (t == null || b == null) return;
        long until = t.at + WRITING_MS, left = until - System.currentTimeMillis();
        if (t.on && left > 0) {
            writing.put(t.conv, until);
            handler.postDelayed(this::render, left + 50);
        } else if (writing.remove(t.conv) == null) {
            return;
        }
        render();
    }

    /** Read the chats' last words on this phone (off the main thread), then draw. */
    private void look() {
        if (b == null || !known) return;
        List<String> ids = new ArrayList<>(chats.size());
        for (DmModels.Conv c : chats) ids.add(c.id);
        engine.glances(ids, now -> {
            if (b == null || !isAdded()) return;
            glances = now;
            render();
        });
    }

    // ── Drawing ───────────────────────────────────────────────────────────────

    /** Shimmering chat rows in the header, where the chats will appear (instead of a spinner). */
    private void skeleton(boolean on) {
        if (on) {
            h.state.setVisibility(View.GONE);
            h.skeleton.setVisibility(View.VISIBLE);
            h.skeleton.startShimmer();
        } else if (h.skeleton.getVisibility() == View.VISIBLE) {
            h.skeleton.stopShimmer();
            h.skeleton.setVisibility(View.GONE);
        }
    }

    private void render() {
        if (b == null) return;
        tab.show(searchOpen());
        if (tab.on()) {
            chatsAway();
            return;
        }
        if (!known) {
            skeleton(true);
            return;
        }
        skeleton(false);
        boolean looking = searchOpen();
        long now = System.currentTimeMillis();
        List<Row> all = new ArrayList<>();
        for (DmModels.Conv c : chats) all.add(row(c, now));
        Collections.sort(all, (x, y) -> Long.compare(y.at, x.at));

        // The newest whisper I haven't read lies on top, sealed; while looking for someone it's a row like the others
        Row top = null;
        if (!looking) for (Row r : all) if (r.unread > 0 && r.c.accepted()) { top = r; break; }
        if (top != null) all.remove(top);
        if (looking && !filter.isEmpty()) {
            for (DmModels.Conv c : asking) all.add(row(c, now));
            all.removeIf(r -> !r.alias().toLowerCase(Locale.ROOT).contains(filter));
        }
        for (Row r : all) r.look = look(r);

        seal(top);
        boolean askers = waiting > 0 && !looking;
        h.requestsRow.setVisibility(askers ? View.VISIBLE : View.GONE);
        if (askers) {
            h.requestsText.setText(getResources().getQuantityString(R.plurals.dm_requests_row, waiting, waiting));
            h.requestFaces.setVisibility(asking.isEmpty() ? View.GONE : View.VISIBLE);
            if (!asking.isEmpty()) h.requestFace1.setAvatar(asking.get(0).with != null ? asking.get(0).with.avatar : null);
            h.requestFace2.setVisibility(asking.size() > 1 ? View.VISIBLE : View.GONE);
            if (asking.size() > 1) h.requestFace2.setAvatar(asking.get(1).with != null ? asking.get(1).with.avatar : null);
        }
        h.hero.setVisibility(looking ? View.GONE : View.VISIBLE);
        boolean nobody = all.isEmpty() && top == null && (!looking || !filter.isEmpty());
        h.state.setVisibility(nobody ? View.VISIBLE : View.GONE);
        if (nobody) {
            h.stateLetty.setVisibility(looking ? View.GONE : View.VISIBLE);
            h.stateAction.setVisibility(looking ? View.GONE : View.VISIBLE);
            h.stateBody.setVisibility(looking ? View.GONE : View.VISIBLE);
            h.stateTitle.setText(looking ? getString(R.string.dm_search_none, filter) : getString(R.string.dm_empty_title));
        }

        List<Row> before = rows;
        rows = all;
        if (!came) {
            adapter.notifyDataSetChanged();
            if (!all.isEmpty() || top != null || nobody) comeIn();
        } else {
            DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return before.size() + 1; }
                @Override public int getNewListSize() { return all.size() + 1; }
                @Override public boolean areItemsTheSame(int a, int z) {
                    return a == 0 || z == 0 ? a == z : before.get(a - 1).c.id.equals(all.get(z - 1).c.id);
                }
                @Override public boolean areContentsTheSame(int a, int z) {
                    return a == 0 || before.get(a - 1).look.equals(all.get(z - 1).look);
                }
            }).dispatchUpdatesTo(adapter);
        }
        b.list.post(() -> {
            if (b != null) followScroll();
        });
    }

    /** Groups are chosen: everything that belongs to two steps aside. */
    private void chatsAway() {
        opening = false;
        seal(null);
        for (View v : new View[]{h.setup, h.requestsRow, h.state}) v.setVisibility(View.GONE);
        h.hero.setVisibility(View.VISIBLE);
        int n = rows.size();
        rows = new ArrayList<>();
        if (n > 0) adapter.notifyItemRangeRemoved(1, n);
        b.list.post(() -> {
            if (b != null) followScroll();
        });
    }

    @NonNull
    private Row row(@NonNull DmModels.Conv c, long now) {
        Row r = new Row(c);
        DmEngine.Glance g = glances.get(c.id);
        if (g != null) {
            r.last = g.last;
            r.unread = g.unread;
        }
        r.at = Math.max(DmUi.ms(c.lastMessageAt), r.last != null ? r.last.sentAt : 0);
        Long until = writing.get(c.id);
        r.writing = until != null && until > now;
        return r;
    }

    /** What a row says under the name. New words are only counted here, never shown. */
    @NonNull
    private String preview(@NonNull Row r) {
        if (r.writing) return getString(R.string.dm_typing);
        if (r.unread > 0) return getResources().getQuantityString(R.plurals.dm_new, r.unread, r.unread);
        if (r.c.incomingRequest()) return getString(R.string.dm_wants_in);
        if (r.last != null && !r.last.isNotice()) {
            String line = r.last.isGif() ? getString(R.string.dm_preview_gif) : r.last.preview();
            return r.last.mine ? getString(R.string.dm_you_prefix, line) : line;
        }
        if (!r.c.accepted() && r.c.requestedByMe) return getString(R.string.dm_preview_request_sent);
        if (r.c.pending > 0) {
            return getString(DmEvents.currentSetup() == DmEvents.Setup.PENDING ? R.string.dm_preview_after_approve : R.string.dm_preview_encrypted);
        }
        return getString(R.string.dm_preview_none);
    }

    private boolean burns(@NonNull Row r) {
        return r.last != null && r.last.expiresAt > 0 && !r.last.isNotice();
    }

    @NonNull
    private String look(@NonNull Row r) {
        Context c = requireContext();
        return preview(r) + "|" + r.unread + "|" + r.writing + "|" + DmUi.when(c, r.at) + "|"
                + (burns(r) ? DmUi.until(c, r.last.expiresAt) : "") + "|" + r.alias() + "|" + filter
                + "|" + (r.c.with != null ? String.valueOf(r.c.with.avatar) : "");
    }

    // ── The sealed letter ─────────────────────────────────────────────────────

    private void seal(@Nullable Row top) {
        Row was = letter;
        if (opening && top != null) return;                      // its seal is breaking right now
        letter = top;
        if (top == null) {
            h.letter.setVisibility(View.GONE);
            h.letterSeal.set(false);
            return;
        }
        boolean comes = was == null || !was.c.id.equals(top.c.id);
        String n = getResources().getQuantityString(R.plurals.dm_whispers, top.unread, top.unread);
        String when = getString(R.string.dm_letter_when, n, DmUi.ago(requireContext(), top.at));
        h.letterFace.setAvatar(top.c.with != null ? top.c.with.avatar : null);
        h.letterName.setText(top.alias());
        h.letterCount.setText(when);
        h.letter.setContentDescription(getString(R.string.cd_dm_letter, top.alias(), when));
        h.letter.setVisibility(View.VISIBLE);
        h.letterFront.setRotation(-1f);
        if (!comes) return;
        if (!Motion.enabled() || !isResumed()) {
            h.letterSeal.set(true);
            return;
        }
        // It slides in, and then it gets its seal
        h.letterSeal.set(false);
        float up = 44 * getResources().getDisplayMetrics().density;
        long after = came ? 60 : 420;
        for (View v : new View[]{h.letterUnder, h.letterFront}) {
            float rest = v == h.letterUnder ? 7 * getResources().getDisplayMetrics().density : 0f;
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(rest + up);
            v.animate().alpha(1f).translationY(rest).setStartDelay(after).setDuration(540).setInterpolator(Motion.ARRIVE).start();
        }
        handler.postDelayed(() -> {
            if (b == null || letter != top && (letter == null || !letter.c.id.equals(top.c.id)) || opening) return;
            h.letterSeal.press(() -> {
                if (b != null && isResumed()) Haptics.tick(requireContext());
            });
        }, after + 420);
    }

    /** The seal breaks, the letter comes up a little, and the chat opens (the face travels to its top). */
    private void open() {
        Row r = letter;
        if (r == null || opening) return;
        backFromChat = true;
        engine.remember(r.c);
        if (!Motion.enabled()) {
            Nav.chat(requireContext(), r.c.id, r.alias());
            return;
        }
        opening = true;
        Haptics.click(requireContext());
        h.letterSeal.crack(() -> { });
        h.letterFront.animate().rotation(0f).scaleX(1.03f).scaleY(1.03f).setStartDelay(0).setDuration(400)
                .setInterpolator(Motion.ARRIVE).withEndAction(() -> {
                    h.letterFront.setScaleX(1f);
                    h.letterFront.setScaleY(1f);
                }).start();
        handler.postDelayed(() -> {
            if (b != null && isResumed()) Nav.chat(requireContext(), r.c.id, r.alias());
            else opening = false;
        }, 430);
    }

    /** The first time there's something to show: the rows come up one after another. */
    private void comeIn() {
        came = true;
        RecyclerView list = b.list;
        DefaultItemAnimator usual = new DefaultItemAnimator();
        usual.setSupportsChangeAnimations(false);
        if (!Motion.enabled() || !isResumed()) {
            list.setItemAnimator(usual);
            return;
        }
        float from = 26 * getResources().getDisplayMetrics().density;
        OneShotPreDrawListener.add(list, () -> {
            int n = 0;
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                if (list.getChildAdapterPosition(row) > 0) Motion.rowUp(row, from, 100 + 50L * Math.min(8, n++), 460);
            }
            list.postDelayed(() -> list.setItemAnimator(usual), 620 + 50L * n);
        });
    }

    // ── Looking for someone ───────────────────────────────────────────────────

    private final OnBackPressedCallback closeSearch = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            searching(false);
        }
    };

    private boolean searchOpen() {
        return b != null && finding;
    }

    /** The icon opens into the box, and the box goes back into it. */
    private void searching(boolean open) {
        if (b == null || open == searchOpen()) return;
        View box = b.searchRow;
        finding = open;
        closeSearch.setEnabled(open);
        if (open) {
            b.title.setAlpha(0f);
            box.setVisibility(View.VISIBLE);
            box.setAlpha(1f);
            b.searchInput.requestFocus();
            WindowCompat.getInsetsController(requireActivity().getWindow(), b.searchInput).show(WindowInsetsCompat.Type.ime());
        } else {
            WindowCompat.getInsetsController(requireActivity().getWindow(), b.searchInput).hide(WindowInsetsCompat.Type.ime());
            b.searchInput.clearFocus();
            b.searchInput.setText("");
        }
        filter = "";
        render();
        b.list.scrollToPosition(0);
        if (!Motion.enabled()) {
            box.setVisibility(open ? View.VISIBLE : View.GONE);
            return;
        }
        box.post(() -> {
            if (b == null || !box.isAttachedToWindow() || box.getWidth() == 0 || searchOpen() != open) {
                if (b != null && !searchOpen()) box.setVisibility(View.GONE);
                return;
            }
            int x = b.tools.getLeft() + b.search.getLeft() + b.search.getWidth() / 2 - box.getLeft(), y = box.getHeight() / 2;
            float far = (float) Math.hypot(Math.max(x, box.getWidth() - x), y), near = b.search.getWidth() / 3f;
            Animator a = ViewAnimationUtils.createCircularReveal(box, x, y, open ? near : far, open ? far : near);
            a.setDuration(open ? 340 : 240);
            a.setInterpolator(open ? Motion.ARRIVE : Motion.BACK);
            a.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(@NonNull Animator animation) {
                    if (!finding) box.setVisibility(View.GONE);
                }
            });
            a.start();
        });
    }

    /** The letters I typed, in amber. */
    @NonNull
    private CharSequence found(@NonNull String alias) {
        int at = filter.isEmpty() ? -1 : alias.toLowerCase(Locale.ROOT).indexOf(filter);
        if (at < 0) return alias;
        SpannableString s = new SpannableString(alias);
        s.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.amber_light)),
                at, Math.min(alias.length(), at + filter.length()), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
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
            if (holder instanceof Holder) ((Holder) holder).bind(rows.get(position - 1));
        }

        @Override
        public int getItemCount() {
            return rows.size() + 1;
        }
    }

    private final class Holder extends RecyclerView.ViewHolder {
        final ItemDmChatBinding v;

        Holder(ItemDmChatBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void bind(Row r) {
            Context ctx = v.getRoot().getContext();
            boolean fresh = r.unread > 0;
            v.avatar.setAvatar(r.c.with != null ? r.c.with.avatar : null);
            v.alias.setText(found(r.alias()));
            v.time.setText(DmUi.when(ctx, r.at));
            v.newSeal.setVisibility(fresh ? View.VISIBLE : View.GONE);
            v.newSeal.set(fresh);
            v.preview.setPassing(r.writing);
            v.preview.setText(preview(r));
            v.preview.setTextColor(ContextCompat.getColor(ctx, fresh && !r.writing ? R.color.text_primary : R.color.text_secondary));
            v.preview.setTypeface(android.graphics.Typeface.create(v.alias.getTypeface(), fresh ? 700 : 500, false));
            boolean burns = burns(r);
            v.left.setVisibility(burns ? View.VISIBLE : View.GONE);
            if (burns) {
                v.left.setText(DmUi.until(ctx, r.last.expiresAt));
                v.left.setCompoundDrawablesRelativeWithIntrinsicBounds(new MiniCandle(ctx, DmUi.left(r.last), 17, 1f), null, null, null);
                v.left.setContentDescription(getString(R.string.dm_gone_in, DmUi.until(ctx, r.last.expiresAt)));
            }
            v.row.setOnClickListener(x -> {
                backFromChat = true;
                engine.remember(r.c);
                Nav.chat(ctx, r.c.id, r.alias());
            });
        }
    }
}
