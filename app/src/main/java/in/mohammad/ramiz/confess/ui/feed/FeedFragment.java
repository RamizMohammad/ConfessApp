package in.mohammad.ramiz.confess.ui.feed;

import android.os.Bundle;
import android.os.Parcelable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.HashMap;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.ActivityEvents;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.FragmentFeedBinding;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.home.HomeActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.StoryTray;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.ui.stories.StoryLook;
import in.mohammad.ramiz.confess.ui.stories.StoryOrigin;
import in.mohammad.ramiz.confess.ui.stories.StoryTrayAdapter;
import in.mohammad.ramiz.confess.ui.stories.StoryTrayCache;

/**
 * S7 · Feed tab. Old: HomeFragment.
 *
 *  - outside, over the valley, at the hour it really is (HomeScene); stories are lamps on a wire
 *    (LampRow, StoryTrayAdapter): lit when there's something new; or simply in a row (StoryLook)
 *  - Everyone / Following are two tabs under them; while the page scrolls they get small and end up
 *    in the bar, beside Letty. Each keeps its own list and scroll position
 *  - the round button at their end picks one mood to read (vent, advice, …); it wears that mood's colour
 *  - paper cards, words first: tap → confession, heart → felt (optimistic), the small arrow or holding
 *    the card → everything else (PostMenu)
 *  - newer ones wait behind "2 new": an envelope brings the note from a lit window
 *  - right after letting go: "Your words are out there now" stands under the tabs with the time left to
 *    take them back, and goes when it has run out ({@link #showOut})
 *  - pull down: the wire gives, and the lamps swing while it loads; shimmer on first load; "That's
 *    everything new" where last time began
 *  - bursts (one writer's confessions close together) come from the server as one card — a
 *    slider, or a stack card for more than 3 — as the reader chose ({@link Bursts}); their
 *    confessions load a set at a time as you swipe ({@link BurstStore}); the chooser with its
 *    little animations opens the first time a burst shows up
 */
public class FeedFragment extends Fragment implements PostCardBinder.Listener {

    private static final int PREFETCH = 4;

    private FragmentFeedBinding b;
    private FeedViewModel vm;
    private PostAdapter adapter;
    /** Paper tone the cards were last drawn with (Settings can change it). */
    private int toneSeen = -1;
    private LinearLayoutManager layout;
    private String sort = PostRepository.SORT_LATEST;
    /** Everyone (all) or only people I follow — remembered across launches. */
    private String scope = PostRepository.SCOPE_ALL;
    private static final String STATE_SCOPE = "scope";
    private static final String PREF_SCOPE = "feed_scope";
    @Nullable private FeedState shown;
    private final Map<String, Parcelable> scrollBySort = new HashMap<>();
    private final Observer<FeedState> stateObserver = this::render;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentFeedBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        if (state == null) feedTrace = in.mohammad.ramiz.confess.core.Telemetry.trace("feed_first_load");
        // The feed is always newest-first; Everyone / Following is the only switch.
        scope = state != null ? state.getString(STATE_SCOPE, PostRepository.SCOPE_ALL)
                : requireContext().getSharedPreferences("feed", android.content.Context.MODE_PRIVATE)
                        .getString(PREF_SCOPE, PostRepository.SCOPE_ALL);
        vm = new ViewModelProvider(this).get(FeedViewModel.class);
        android.content.Intent how = requireActivity().getIntent();
        if (how.getBooleanExtra(in.mohammad.ramiz.confess.ui.home.HomeActivity.EXTRA_ARRIVED, false)) {
            how.removeExtra(in.mohammad.ramiz.confess.ui.home.HomeActivity.EXTRA_ARRIVED);
            arriving = Motion.enabled();
        }
        if (state == null && Motion.enabled()) lightUp();
        EdgeInsets.padTop(b.topBar);
        android.view.WindowInsets known = requireActivity().getWindow().getDecorView().getRootWindowInsets();
        if (known != null) {                                     // from the first frame on, when it's known already
            int status = known.getInsets(android.view.WindowInsets.Type.systemBars()).top;
            fold(status, status + Math.round(48 * getResources().getDisplayMetrics().density));
        }
        in.mohammad.ramiz.confess.ui.home.NavBar.reserveSpace(b.list);   // clears the floating bar

        // List
        adapter = new PostAdapter(this, () -> vm.retryMore(key()));
        adapter.setBursts(Bursts.mode(requireContext()), new PostAdapter.BurstListener() {
            @Override
            public void onOpenBurst(@NonNull Bursts.Group group) {
                BurstReaderActivity.open(requireContext(), group);
            }

            @Override
            public void onBurstShown() {
                askBurstsOnce();
            }
        });
        layout = new LinearLayoutManager(requireContext());
        b.list.setLayoutManager(layout);
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0) maybeLoadMore();
                read(dy);
            }
        });
        int[] was = {0};
        b.appBar.addOnOffsetChangedListener((bar, offset) -> {
            onMove();
            read(was[0] - offset);
            was[0] = offset;
        });
        b.topBar.addOnLayoutChangeListener((v, l, t, right, bt, ol, ot, or, ob) -> {
            if (b != null && bt != barBottom) onBar(bt);
        });

        b.refresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(requireContext(), R.color.surface_high));
        b.refresh.setOnRefreshListener(() -> {
            vm.refresh(key());
            loadStories();
            loadGroups();
        });
        b.refresh.setOnChildScrollUpCallback((parent, child) ->
                b != null && (b.appBar.getTop() < 0 || b.list.canScrollVertically(-1)));

        // Top bar
        // Letty and the wordmark move the page aside (SidePanel)
        View.OnClickListener aside = v -> {
            if (requireActivity() instanceof HomeActivity) ((HomeActivity) requireActivity()).openPanel();
        };
        b.wordmark.setOnClickListener(aside);
        b.title.setOnClickListener(aside);
        b.everyone.setOnClickListener(v -> selectScope(PostRepository.SCOPE_ALL));
        b.following.setOnClickListener(v -> selectScope(PostRepository.SCOPE_FOLLOWING));
        // Large letters, but both names always fit beside each other, and the mood button beside them
        float unit = getResources().getDisplayMetrics().density;
        float letters = Math.min(b.everyone.getTextSize(), 29 * unit);
        android.text.TextPaint pen = new android.text.TextPaint(b.everyone.getPaint());
        pen.setTextSize(letters);
        float names = pen.measureText(getString(R.string.scope_everyone)) + pen.measureText(getString(R.string.scope_following));
        letters *= Math.min(1f, (getResources().getDisplayMetrics().widthPixels - (12 + 32 + 4 + 58) * unit) / names);
        b.everyone.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, letters);
        b.following.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, letters);
        b.mood.setOnClickListener(v -> askMood());
        mood = vm.mood();
        showMood();
        b.news.setOnClickListener(v -> takeNews());
        b.bell.setOnClickListener(v -> Nav.notifications(requireContext()));
        b.search.setOnClickListener(v -> Nav.search(requireContext()));
        ActivityEvents.pings().observe(getViewLifecycleOwner(), t -> vm.refreshUnread());
        vm.unread().observe(getViewLifecycleOwner(), n -> {
            int count = n == null ? 0 : n;
            b.unread.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            b.unread.setText(count > 9 ? "9+" : String.valueOf(count));
            b.bell.setContentDescription(count > 0 ? getString(R.string.cd_notifications_new, count) : getString(R.string.cd_notifications));
        });

        setupStories();

        // Live theme (data/theme): greeting + banners above the stories, the ambient effect,
        // Letty's costume / the theme's mark, header art, and the story tray on or off.
        android.graphics.drawable.Drawable barBg = b.topBar.getBackground();
        in.mohammad.ramiz.confess.ui.theme.ThemeSlot.above(b.stories, "feed_top", "greeting", getViewLifecycleOwner());
        in.mohammad.ramiz.confess.ui.theme.AmbientEffect.attach(b.getRoot(), "feed", getViewLifecycleOwner());
        in.mohammad.ramiz.confess.data.theme.AppearanceRepo.get().live().observe(getViewLifecycleOwner(), a -> {
            in.mohammad.ramiz.confess.ui.theme.ThemeUi.mark(b.wordmark, R.drawable.logo_letty);
            in.mohammad.ramiz.confess.ui.theme.ThemeUi.header(b.topBar, barBg);
            Boolean tray = a == null ? null : a.storyTray();
            b.stories.setVisibility(Boolean.FALSE.equals(tray) ? View.GONE : View.VISIBLE);
        });

        // Messages + report results
        vm.messages().observe(getViewLifecycleOwner(), e -> {
            FeedViewModel.Message m = e == null ? null : e.consume();
            if (m == null) return;
            String text = m.error != null ? m.error.userMessage(requireContext()) : getString(m.res);
            (m.error != null ? Note.bad(b.getRoot(), text, Snackbar.LENGTH_LONG) : Note.ok(b.getRoot(), text, Snackbar.LENGTH_SHORT)).show();
        });
        getChildFragmentManager().setFragmentResultListener(ReportSheet.RESULT, getViewLifecycleOwner(), (key, result) ->
                ReportSheet.deliver(requireContext(), result, new ReportSheet.Outcome() {
                    @Override public void reportPost(@NonNull String postId, @NonNull String reason) { vm.report(postId, reason); }
                    @Override public void say(@NonNull String text) {
                        if (b != null) Note.tell(b.getRoot(), text, Snackbar.LENGTH_SHORT).show();
                    }
                }));

        showSortTabs();
        adapter.setScope(scope);
        adapter.setSeen(mood == null ? seenLastTime(key()) : 0);
        vm.setBursts(Bursts.mode(requireContext()) != Bursts.SEPARATE);
        vm.state(key()).observe(getViewLifecycleOwner(), stateObserver);
        vm.start(key());
    }

    @Override
    public void onResume() {
        super.onResume();
        // Paper / text tone or the confession text settings changed in Appearance → redraw the cards.
        int tone = in.mohammad.ramiz.confess.ui.components.PaperTone.stamp(requireContext()) * 1000
                + CardText.stamp(requireContext());
        if (toneSeen >= 0 && tone != toneSeen) adapter.notifyDataSetChanged();
        toneSeen = tone;
        int burstMode = Bursts.mode(requireContext());              // Settings may have changed it
        adapter.setBurstMode(burstMode);
        vm.setBursts(burstMode != Bursts.SEPARATE);
        vm.refreshUnread();
        loadStories();
        if (android.os.SystemClock.uptimeMillis() - groupsAt > 60_000) loadGroups();
        showHints();
        b.stories.setRope(StoryLook.rope(requireContext()));     // chosen in Settings
        b.getRoot().post(this::onMove);
        b.scene.refresh();                                       // another part of the day, or other colours?
        if (storyAdapter != null) storyAdapter.setLight(b.scene.lampLight());
        b.getRoot().removeCallbacks(looking);
        b.getRoot().postDelayed(looking, 1200);
    }

    @Override
    public void onPause() {
        if (b != null) b.getRoot().removeCallbacks(looking);
        rememberNewest();
        super.onPause();
    }

    /** While Home is on screen: is there anything newer? The answer waits behind "2 new". */
    private final Runnable looking = new Runnable() {
        @Override public void run() {
            if (b == null || !isResumed()) return;
            vm.look(key());
            b.getRoot().postDelayed(this, 180_000);
        }
    };

    /** What's new on the feed, drawn on it (once, for people who updated). */
    private void showHints() {
        if (b == null) return;
        in.mohammad.ramiz.confess.ui.hints.DoodleHints.show(requireActivity(),
                new in.mohammad.ramiz.confess.ui.hints.DoodleHints.Hint("feed_drawer", 30, null, R.string.hint_drawer));
    }

    // ── The page moves ───────────────────────────────────────────────────────

    /** The bottom of the bar: the status bar and 48 under it. */
    private int barBottom;
    /** How far the page is pulled down. */
    private float pulled, peak;
    /** The evening getting light, 0 to 1 (once, when Home opens). */
    private float light = 1f;

    /** The status bar is known: the header folds up to exactly the bar, and the page's colour stands behind it. */
    private void onBar(int bottom) {
        barBottom = bottom;
        b.getRoot().post(() -> {
            if (b != null) fold(b.topBar.getPaddingTop(), bottom);
        });
    }

    private void fold(int statusBar, int bottom) {
        float dp = getResources().getDisplayMetrics().density;
        int soft = Math.round(24 * dp);
        b.scene.setBar(statusBar);
        b.header.setMinimumHeight(bottom);
        b.header.setPadding(0, bottom - Math.round(4 * dp), 0, 0);
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) b.shade.getLayoutParams();
        lp.height = bottom + soft;
        lp.bottomMargin = -soft;
        lp.topMargin = -bottom;                                  // it must never make the header taller
        b.shade.setLayoutParams(lp);
        b.refresh.setBelow(bottom, px -> {
            if (b == null) return;
            if (px > pulled) {
                peak = Math.max(peak, px);
            } else if (peak > 24 * dp && px < peak * .6f) {      // let go: the lamps swing
                b.stories.push(4f);
                peak = 0f;
            }
            pulled = px;
            b.stories.setPull(px);
            onMove();
        });
        b.getRoot().post(this::onMove);
    }

    /** Everything that follows the scroll. Only moves and fades: nothing is laid out or drawn again. */
    /** Down through the confessions the dock closes, a little way up it's back. */
    private void read(int by) {
        if (b == null || by == 0) return;
        in.mohammad.ramiz.confess.ui.home.HomeActivity.reading(getActivity(), in.mohammad.ramiz.confess.ui.home.NavBar.FEED, by,
                b.list.canScrollVertically(-1) ? Integer.MAX_VALUE : -b.appBar.getTop());
    }

    private void onMove() {
        if (b == null || barBottom == 0) return;
        float dp = getResources().getDisplayMetrics().density;
        float range = Math.max(1, b.appBar.getTotalScrollRange()), y = -b.appBar.getTop(), left = range - y;

        b.stories.setAlpha(1f - part(y - 18 * dp, Math.min(52 * dp, range * .3f)));
        float word = 1f - part(y - range * .34f, range * .28f);
        b.title.setAlpha(word);
        b.title.setVisibility(word > 0f ? View.VISIBLE : View.INVISIBLE);     // under it are the tabs, and they need the finger
        b.shade.setAlpha(part(y - range * .62f, range * .28f));
        b.mood.setAlpha(word);                                   // in the bar its place belongs to search and the bell
        b.mood.setVisibility(word > 0f ? View.VISIBLE : View.INVISIBLE);

        // The two tabs end in the bar by themselves; on the last third they get small and make room for Letty
        float in = 1f - part(left, range * .33f), size = 1f - .3f * in;
        b.tabs.setPivotX(8 * dp);
        b.tabs.setPivotY(b.tabs.getHeight() / 2f);
        b.tabs.setScaleX(size);
        b.tabs.setScaleY(size);
        b.tabs.setTranslationX(40 * dp * in);

        b.scene.setTranslationY(-y * .45f);
        b.scene.setPivotX(b.scene.getWidth() / 2f);
        b.scene.setPivotY(0f);
        b.scene.setScaleX(1f + .3f * pulled / Math.max(1, b.scene.getHeight()));
        b.scene.setScaleY(b.scene.getScaleX());
        b.scene.setAlpha((1f - part(y - range * .28f, range * .72f)) * light);

        // The note stands under the tabs, and under the bar once they are in it
        float home = b.appBar.getBottom() + pulled + (outShown ? OUT_ROOM * dp : 0f);
        b.news.setTranslationY(Math.max(home, barBottom) + 6 * dp);
    }

    private static float part(float of, float all) {
        return all <= 0f ? (of > 0f ? 1f : 0f) : Math.max(0f, Math.min(1f, of / all));
    }

    /** The light comes on: first the evening, then the lamps one after another. Without the rope they rise out of the valley. */
    private void lightUp() {
        light = .22f;
        b.scene.setAlpha(light);
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(light, 1f);
        a.setDuration(900);
        a.setInterpolator(Motion.ARRIVE);
        a.addUpdateListener(x -> {
            light = (float) x.getAnimatedValue();
            onMove();
        });
        a.start();
        androidx.core.view.OneShotPreDrawListener.add(b.stories, () -> {
            if (b == null) return;
            for (int i = 0; i < b.stories.getChildCount(); i++) {
                View row = b.stories.getChildAt(i), glow = row.findViewById(R.id.glow), ring = row.findViewById(R.id.ring);
                if (!StoryLook.rope(requireContext())) {
                    rise(row, ring, glow, i);
                    continue;
                }
                on(glow, 0f, i);
                on(ring, .3f, i);
            }
        });
    }

    /** One story comes up out of the valley like a small light; then it shines, and its name appears. */
    private static void rise(@NonNull View row, @Nullable View ring, @Nullable View glow, int place) {
        View name = row.findViewById(R.id.label), plus = row.findViewById(R.id.add);
        if (ring == null || glow == null || name == null || plus == null) return;
        long after = 120 + 80L * place;
        ring.setAlpha(0f);
        ring.setScaleX(.6f);
        ring.setScaleY(.6f);
        ring.setTranslationY(96 * row.getResources().getDisplayMetrics().density);
        ring.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(after).setDuration(950).setInterpolator(Motion.ARRIVE).start();
        float says = name.getAlpha();                            // a name whose stories are all seen is softer
        for (View v : new View[]{glow, name, plus}) {
            v.setAlpha(0f);
            v.animate().alpha(v == name ? says : 1f).setStartDelay(after + 520).setDuration(420).start();
        }
    }

    private static void on(@Nullable View v, float from, int place) {
        if (v == null) return;
        v.setAlpha(from);
        v.animate().alpha(1f).setStartDelay(200 + 80L * place).setDuration(420).start();
    }

    // ── One mood ─────────────────────────────────────────────────────────────

    /** Which confessions Home shows: one of {@link Moods#KEYS}, or null for every one. Back to every one when the app starts again. */
    @Nullable private String mood;

    private void askMood() {
        in.mohammad.ramiz.confess.ui.components.MenuCard m = new in.mohammad.ramiz.confess.ui.components.MenuCard(requireContext());
        m.row(R.drawable.ic_smile, getString(R.string.feed_mood_all), false, mood == null, () -> pickMood(null));
        for (String key : Moods.KEYS) {
            m.row(in.mohammad.ramiz.confess.ui.compose.MoodRow.sign(key),
                    in.mohammad.ramiz.confess.ui.components.MoodColors.moodText(requireContext(), key),
                    getString(Moods.label(key)), false, key.equals(mood), () -> pickMood(key));
        }
        m.show(b.mood, false);
    }

    private void pickMood(@Nullable String key) {
        if (b == null || java.util.Objects.equals(key, mood)) return;
        rememberNewest();
        mood = key;
        showMood();
        if (key != null && Motion.enabled()) {
            b.mood.setScaleX(.8f);
            b.mood.setScaleY(.8f);
            b.mood.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Motion.SPRING).start();
        }
        scrollBySort.clear();
        shown = null;
        listEntered = false;
        showNews(0);
        adapter.setSeen(key == null ? seenLastTime(key()) : 0);
        if (!told.isEmpty()) showGroups(told);
        vm.setMood(key);
        b.list.stopScroll();
        b.list.scrollToPosition(0);
    }

    /** The button: a quiet smile, or the picked mood in its colour. */
    private void showMood() {
        int colour = in.mohammad.ramiz.confess.ui.components.MoodColors.mood(requireContext(), mood);
        b.mood.setImageResource(mood == null ? R.drawable.ic_smile : in.mohammad.ramiz.confess.ui.compose.MoodRow.sign(mood));
        b.mood.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mood == null ? 0x9E181118 : colour | 0xFF000000));
        b.mood.setContentDescription(mood == null ? getString(R.string.feed_mood_cd)
                : getString(R.string.feed_mood_cd_on, getString(Moods.label(mood))));
    }

    // ── Just let go: the time to take it back ────────────────────────────────

    /** What the line under the tabs takes from the confessions while it's there (dp). */
    private static final int OUT_ROOM = 64;
    private boolean outShown;
    @Nullable private android.animation.Animator outMove;
    private final Runnable ranOut = this::closeOut;

    /** "Your words are out there now", with a ring that runs down. False: this page isn't there to show it. */
    public boolean showOut(int ms, @NonNull Runnable takeBack) {
        if (b == null) return false;
        b.getRoot().removeCallbacks(ranOut);
        stopOutMove();
        outShown = true;
        b.outRing.setImageDrawable(Note.ring(requireContext(), ms));
        b.outBack.setOnClickListener(v -> {
            Haptics.tick(requireContext());
            closeOut();
            takeBack.run();
        });
        int room = Math.round(OUT_ROOM * getResources().getDisplayMetrics().density);
        b.list.setPadding(b.list.getPaddingLeft(), room, b.list.getPaddingRight(), b.list.getPaddingBottom());
        b.list.scrollToPosition(0);
        b.out.animate().cancel();
        b.out.setVisibility(View.VISIBLE);
        if (Motion.enabled()) {
            b.out.setAlpha(0f);
            b.out.setTranslationY(-room / 4f);
            b.out.animate().alpha(1f).translationY(0f).setStartDelay(160).setDuration(320).setInterpolator(Motion.ARRIVE).start();
            moveList(-room, 0f, 380, Motion.ARRIVE, null);
        } else {
            b.out.setAlpha(1f);
            b.out.setTranslationY(0f);
            b.list.setTranslationY(0f);
        }
        onMove();
        b.getRoot().postDelayed(ranOut, ms);
        return true;
    }

    /** The time ran out, or they were taken back: the confessions move up into its place. */
    private void closeOut() {
        if (b == null || !outShown) return;
        b.getRoot().removeCallbacks(ranOut);
        stopOutMove();
        outShown = false;
        int room = b.list.getPaddingTop();
        View line = b.out;
        line.animate().cancel();
        line.animate().alpha(0f).translationY(-room / 4f).setStartDelay(0).setDuration(Motion.enabled() ? 200 : 0)
                .withEndAction(() -> line.setVisibility(View.GONE)).start();
        if (Motion.enabled() && !b.list.canScrollVertically(-1)) moveList(b.list.getTranslationY(), -room, 300, Motion.BACK, this::giveRoomBack);
        else giveRoomBack();
        onMove();
    }

    /** The list starts right under the tabs again; nothing moves, it already stands there. */
    private void giveRoomBack() {
        if (b == null) return;
        View list = b.list;
        list.setPadding(list.getPaddingLeft(), 0, list.getPaddingRight(), list.getPaddingBottom());
        androidx.core.view.OneShotPreDrawListener.add(list, () -> list.setTranslationY(0f));
    }

    private void moveList(float from, float to, long ms, @NonNull android.view.animation.Interpolator how, @Nullable Runnable end) {
        b.list.setTranslationY(from);
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(b.list, View.TRANSLATION_Y, from, to);
        a.setDuration(ms);
        a.setInterpolator(how);
        if (end != null) {
            a.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(@NonNull android.animation.Animator x) { end.run(); }
            });
        }
        outMove = a;
        a.start();
    }

    private void stopOutMove() {
        if (outMove == null) return;
        outMove.removeAllListeners();
        outMove.cancel();
        outMove = null;
    }

    // ── "2 new" ──────────────────────────────────────────────────────────────

    /** What the note says now; 0 = no note. */
    private int newsShown;
    @Nullable private android.animation.ValueAnimator flight;

    private void showNews(int n) {
        if (n == newsShown) return;
        boolean first = newsShown == 0;
        newsShown = n;
        if (n == 0) {
            if (flight != null) flight.cancel();
            flight = null;
            b.envelope.setVisibility(View.GONE);
            if (b.news.getVisibility() == View.VISIBLE) {
                b.news.animate().alpha(0f).setDuration(160).withEndAction(() -> {
                    if (b != null && newsShown == 0) b.news.setVisibility(View.GONE);
                }).start();
            }
            return;
        }
        String count = n >= 20 ? "20+" : String.valueOf(n);
        b.newsText.setText(getString(R.string.feed_new, count));
        b.news.setContentDescription(getString(R.string.cd_feed_new, count));
        if (!first) return;
        onMove();
        if (Motion.enabled() && b.appBar.getTop() == 0 && pulled == 0f && isResumed()) fly();
        else noteIn();
    }

    private void noteIn() {
        b.news.animate().cancel();
        b.news.setAlpha(0f);
        b.news.setVisibility(View.VISIBLE);
        b.news.animate().alpha(1f).setDuration(200).start();
        b.news.announceForAccessibility(b.news.getContentDescription());
    }

    /** A letter leaves a lit window, flies over the lamps and becomes the note. */
    private void fly() {
        float dp = getResources().getDisplayMetrics().density;
        float[] from = b.scene.window();
        b.news.setVisibility(View.INVISIBLE);
        b.news.post(() -> {
            if (b == null || newsShown == 0) return;
            View e = b.envelope;
            float toX = b.news.getLeft() + 12 * dp - 2 * dp, toY = b.news.getTranslationY() + 10 * dp;
            float fromX = from[0] - e.getLayoutParams().width / 2f, fromY = from[1] - e.getLayoutParams().height / 2f;
            e.setAlpha(0f);
            e.setVisibility(View.VISIBLE);
            flight = android.animation.ValueAnimator.ofFloat(0f, 1f);
            flight.setDuration(1000);
            flight.setInterpolator(new android.view.animation.DecelerateInterpolator(1.2f));
            flight.addUpdateListener(x -> {
                float p = (float) x.getAnimatedValue(), arc = (float) Math.sin(Math.PI * p);
                e.setTranslationX(fromX + (toX - fromX) * p);
                e.setTranslationY(fromY + (toY - fromY) * p - 104 * dp * arc);
                e.setRotation(-26 * arc);
                e.setScaleX(.35f + .52f * p);
                e.setScaleY(.35f + .52f * p);
                e.setAlpha(Math.min(1f, p * 12));
            });
            flight.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean stopped;
                @Override public void onAnimationCancel(@NonNull android.animation.Animator x) { stopped = true; }
                @Override public void onAnimationEnd(@NonNull android.animation.Animator x) {
                    if (b == null) return;
                    b.envelope.setVisibility(View.GONE);
                    if (!stopped && newsShown > 0) noteIn();
                }
            });
            flight.start();
        });
    }

    /** Tapped: up to the top, and the newest comes down into its place. */
    private void takeNews() {
        Haptics.tick(requireContext());
        b.appBar.setExpanded(true, true);
        b.list.stopScroll();
        b.list.scrollToPosition(0);
        // Three or more: "That's everything new" goes where the list began until now
        if (shown != null && !shown.posts.isEmpty()) {
            adapter.setSeen(in.mohammad.ramiz.confess.core.Formats.millis(shown.posts.get(0).createdAt));
        }
        if (!vm.takeNew(key())) return;
        String id = shown == null || shown.posts.isEmpty() ? null : shown.posts.get(0).postId;
        if (id != null && Motion.enabled()) land(id, 60);
    }

    // ── What was already there last time ─────────────────────────────────────

    private static final String PREF_SEEN = "feed_seen:";

    private long seenLastTime(@NonNull String key) {
        return requireContext().getSharedPreferences("feed", android.content.Context.MODE_PRIVATE).getLong(PREF_SEEN + key, 0);
    }

    /** Leaving Home: the newest one on the list is where "That's everything new" goes next time. */
    private void rememberNewest() {
        if (mood != null) return;                                // the newest of one mood says nothing about the others
        if (shown == null || shown.screen != FeedState.Screen.CONTENT || shown.posts.isEmpty() || shown.savedAt > 0) return;
        long at = in.mohammad.ramiz.confess.core.Formats.millis(shown.posts.get(0).createdAt);
        if (at > seenLastTime(key())) {
            requireContext().getSharedPreferences("feed", android.content.Context.MODE_PRIVATE).edit()
                    .putLong(PREF_SEEN + key(), at).apply();
        }
    }

    /** From when what's shown is: "8:40", or the day when it isn't from today. */
    @NonNull
    private String from(long at) {
        return android.text.format.DateUtils.formatDateTime(requireContext(), at, android.text.format.DateUtils.isToday(at)
                ? android.text.format.DateUtils.FORMAT_SHOW_TIME
                : android.text.format.DateUtils.FORMAT_SHOW_DATE | android.text.format.DateUtils.FORMAT_ABBREV_MONTH
                        | android.text.format.DateUtils.FORMAT_SHOW_TIME);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && vm != null) {
            vm.refreshUnread();
            loadStories();
        }
    }

    // ── Bursts ───────────────────────────────────────────────────────────────

    private boolean burstAskPending = false;

    /** The first burst on screen: let the reader pick how bursts look (once). */
    private void askBurstsOnce() {
        if (burstAskPending || b == null || Bursts.asked(requireContext())) return;
        burstAskPending = true;
        b.list.postDelayed(() -> {                               // let the feed settle first
            if (b == null || !isResumed() || Bursts.asked(requireContext())) {
                burstAskPending = false;
                return;
            }
            Bursts.markAsked(requireContext());
            BurstChooser.show(requireContext(), mode -> {
                if (adapter != null) adapter.setBurstMode(mode);
                if (vm != null) vm.setBursts(mode != Bursts.SEPARATE);
            });
        }, 900);
    }

    // ── Sort ─────────────────────────────────────────────────────────────────

    private void selectScope(String next) {
        if (next.equals(scope)) {
            scrollToTop();
            return;
        }
        requireContext().getSharedPreferences("feed", android.content.Context.MODE_PRIVATE)
                .edit().putString(PREF_SCOPE, next).apply();
        switchTo(sort, next);
    }

    private void switchTo(String nextSort, String nextScope) {
        Haptics.tick(requireContext());
        Parcelable pos = layout.onSaveInstanceState();
        if (pos != null) scrollBySort.put(key(), pos);
        rememberNewest();
        vm.state(key()).removeObserver(stateObserver);

        sort = nextSort;
        scope = nextScope;
        adapter.setScope(nextScope);
        adapter.setSeen(mood == null ? seenLastTime(key()) : 0);
        shown = null;
        listEntered = false;
        side = PostRepository.SCOPE_FOLLOWING.equals(nextScope) ? 1 : -1;
        showNews(0);
        showSortTabs();
        vm.state(key()).observe(getViewLifecycleOwner(), stateObserver);
        vm.start(key());
    }

    // ── Stories ──────────────────────────────────────────────────────────────

    private final StoryRepository stories = new StoryRepository();
    @Nullable private StoryTrayAdapter storyAdapter;
    @Nullable private retrofit2.Call<StoryTray> storyCall;

    private void setupStories() {
        storyAdapter = new StoryTrayAdapter(new StoryTrayAdapter.Listener() {
            @Override public void onOpenStories(int groupIndex, @NonNull View ring) {
                Nav.stories(requireContext(), groupIndex, StoryOrigin.of(ring, new StoryOrigin.Rings() {
                    @Nullable @Override public View of(@Nullable String alias) {
                        return b == null || storyAdapter == null ? null : storyAdapter.ringOf(b.stories, alias);
                    }
                    @Override public void follow(@Nullable String alias) {
                        int at = b == null || storyAdapter == null ? -1 : storyAdapter.positionOf(alias);
                        if (at >= 0) b.stories.scrollToPosition(at);
                    }
                }));
            }
            @Override public void onAddStory() {
                Nav.composeStory(requireContext());
            }
        });
        b.stories.setLayoutManager(new LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false));
        b.stories.setAdapter(storyAdapter);
        androidx.recyclerview.widget.DefaultItemAnimator slide = new androidx.recyclerview.widget.DefaultItemAnimator();
        slide.setSupportsChangeAnimations(false);
        slide.setMoveDuration(320);
        b.stories.setItemAnimator(slide);
        b.stories.setRope(StoryLook.rope(requireContext()));
        storyAdapter.setLight(b.scene.lampLight());
        // Show what we had (e.g. after the viewer marked some seen) while the fresh tray loads.
        storyAdapter.submit(SessionManager.get().cachedMe(), StoryTrayCache.get());
    }

    /** When the groups on the feed were last asked for (uptime ms; long ago at first). */
    private long groupsAt = -60_001;

    /** Groups somebody told the feed about: at most three, between the confessions by their time. */
    private void loadGroups() {
        if (!in.mohammad.ramiz.confess.data.repo.GroupsRepository.available()) return;
        groupsAt = android.os.SystemClock.uptimeMillis();
        new in.mohammad.ramiz.confess.data.repo.GroupsRepository().told(new ApiCallback<in.mohammad.ramiz.confess.data.model.Groups.Cards>() {
            @Override
            public void onSuccess(in.mohammad.ramiz.confess.data.model.Groups.Cards told) {
                if (b != null) showGroups(told.groups);
            }

            @Override
            public void onError(ApiException error) { }            // the feed is whole without them
        });
    }

    /** What the feed was told about, whatever mood is picked. */
    private java.util.List<in.mohammad.ramiz.confess.data.model.Groups.Card> told = new java.util.ArrayList<>();

    private void showGroups(@NonNull java.util.List<in.mohammad.ramiz.confess.data.model.Groups.Card> groups) {
        told = groups;
        java.util.List<in.mohammad.ramiz.confess.data.model.Groups.Card> fits = new java.util.ArrayList<>(groups);
        if (mood != null) fits.removeIf(g -> !mood.equals(g.mood));
        adapter.setTold(fits, new in.mohammad.ramiz.confess.ui.groups.GroupCards.Listener() {
            @Override
            public void comeIn(@NonNull in.mohammad.ramiz.confess.data.model.Groups.Card g) {
                groupsAt = -60_001;                                // as it is now when they come back
                in.mohammad.ramiz.confess.ui.groups.ComeIn.ask(requireActivity(), g, null);
            }

            @Override
            public void menu(@NonNull in.mohammad.ramiz.confess.data.model.Groups.Card g, @NonNull View anchor) {
                in.mohammad.ramiz.confess.ui.groups.GroupCards.menu(requireActivity(), g, anchor, () -> {
                    if (b == null) return;
                    java.util.List<in.mohammad.ramiz.confess.data.model.Groups.Card> left = new java.util.ArrayList<>(groups);
                    left.remove(g);
                    showGroups(left);
                });
            }
        });
    }

    /** Reload the tray (on resume, on pull-to-refresh). */
    private void loadStories() {
        if (b == null || storyAdapter == null) return;
        storyAdapter.submit(SessionManager.get().cachedMe(), StoryTrayCache.get());
        if (storyCall != null) storyCall.cancel();
        com.google.firebase.perf.metrics.Trace trayTrace = in.mohammad.ramiz.confess.core.Telemetry.trace("story_tray_load");
        storyCall = stories.tray(new ApiCallback<StoryTray>() {
            @Override public void onSuccess(StoryTray tray) {
                in.mohammad.ramiz.confess.core.Telemetry.stop(trayTrace, "ok");
                storyCall = null;
                StoryTrayCache.set(tray.people);
                if (b != null && storyAdapter != null) {
                    storyAdapter.submit(SessionManager.get().cachedMe(), tray.people);
                }
            }
            @Override public void onError(ApiException e) {
                in.mohammad.ramiz.confess.core.Telemetry.stop(trayTrace, "error");
                storyCall = null;                     // the feed itself shows connection problems
            }
        });
    }

    /** ViewModel tab for the current sort + scope. */
    private String key() {
        return FeedViewModel.key(sort, scope);
    }

    private void showSortTabs() {
        boolean everyone = PostRepository.SCOPE_ALL.equals(scope);
        b.everyone.setSelected(everyone);
        b.following.setSelected(!everyone);
    }

    /** Everyone ↔ Following: which side the other list comes from (1 = right, -1 = left, 0 = not switching). */
    private int side;

    /** The other list slides in from its side. */
    private void slideIn() {
        int from = side;
        side = 0;
        if (from == 0 || !Motion.enabled()) return;
        b.list.animate().cancel();
        b.list.setTranslationX(70 * from * getResources().getDisplayMetrics().density);
        b.list.setAlpha(0f);
        b.list.animate().translationX(0f).alpha(1f).setDuration(420).setInterpolator(Motion.ARRIVE).withLayer().start();
    }

    // ── Render ───────────────────────────────────────────────────────────────

    /** Performance: from the feed opening to its first page on screen. */
    @Nullable private com.google.firebase.perf.metrics.Trace feedTrace;

    /** Waiting for fresh ones after a pull: the lamps keep swinging. */
    private boolean asking;
    /** The first page eases in once; later updates don't animate. */
    private boolean listEntered = false;
    /** Just unlocked, signed in or joined: the light comes on and the confessions come up from below. */
    private boolean arriving;

    /** The confessions on screen come up one after another. */
    private void cardsUp() {
        RecyclerView list = b.list;
        androidx.core.view.OneShotPreDrawListener.add(list, () -> {
            float from = 48 * list.getResources().getDisplayMetrics().density;
            int n = list.getChildCount();
            for (int i = 0; i < n; i++) Motion.rowUp(list.getChildAt(i), from, 180 + 70L * i, 500);
            // Fresh confessions often come in right now: they take their place without moving the others too
            RecyclerView.ItemAnimator usual = list.getItemAnimator();
            list.setItemAnimator(null);
            list.postDelayed(() -> {
                if (list.getItemAnimator() == null) list.setItemAnimator(usual);
            }, 700 + 70L * n);
        });
    }

    private void render(@Nullable FeedState s) {
        if (s == null || b == null) return;
        boolean firstForSort = shown == null;
        shown = s;

        boolean loading = s.screen == FeedState.Screen.LOADING;
        if (!loading && feedTrace != null) {                 // the first real page (or empty / error)
            in.mohammad.ramiz.confess.core.Telemetry.stop(feedTrace,
                    s.screen == FeedState.Screen.ERROR ? "error" : "ok");
            feedTrace = null;
        }
        b.skeleton.setVisibility(loading ? View.VISIBLE : View.GONE);
        if (loading) b.skeleton.startShimmer(); else b.skeleton.stopShimmer();

        if (s.refreshing != asking) {
            asking = s.refreshing;
            b.stories.sway(asking);
        }
        b.refresh.setRefreshing(s.refreshing);
        showNews(s.screen == FeedState.Screen.CONTENT ? s.fresh : 0);
        adapter.setNote(s.savedAt > 0 ? getString(R.string.feed_offline, from(s.savedAt)) : null);
        b.refresh.setEnabled(s.screen != FeedState.Screen.LOADING);
        b.list.setVisibility(s.screen == FeedState.Screen.CONTENT ? View.VISIBLE : View.INVISIBLE);

        switch (s.screen) {
            case EMPTY: showEmpty(); break;
            case ERROR: showError(s); break;
            default: b.state.setVisibility(View.GONE);
        }

        boolean atTop = !b.list.canScrollVertically(-1);
        adapter.submit(s.posts, s.footer, () -> {
            if (b == null) return;
            // New ones came in above while they were at the top: stay at the top, under the stories
            if (atTop && !firstForSort && b.list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) {
                layout.scrollToPositionWithOffset(0, 0);
            }
            if (firstForSort) {
                Parcelable saved = scrollBySort.remove(key());
                if (saved != null) layout.onRestoreInstanceState(saved);
                else layout.scrollToPosition(0);
            }
            if (!listEntered && s.screen == FeedState.Screen.CONTENT && !s.posts.isEmpty()) {
                listEntered = true;
                if (arriving) {
                    cardsUp();
                } else if (side != 0) {
                    slideIn();
                } else {
                    Motion.enterList(b.list);
                }
                arriving = false;
            }
            maybeLoadMore();              // short page that doesn't fill the screen
        });
    }

    private void showEmpty() {
        boolean latest = PostRepository.SORT_LATEST.equals(sort);
        b.state.setVisibility(View.VISIBLE);
        if (mood != null) {
            b.stateIcon.setImageResource(R.drawable.letty_pose_peek);
            b.stateTitle.setText(getString(R.string.feed_mood_none, getString(Moods.label(mood))));
            b.stateBody.setText(R.string.feed_mood_none_body);
            b.stateAction.setText(R.string.feed_mood_all);
            b.stateAction.setIconResource(R.drawable.ic_smile);
            b.stateAction.setOnClickListener(v -> pickMood(null));
            return;
        }
        if (PostRepository.SCOPE_FOLLOWING.equals(scope)) {
            Me me = SessionManager.get().cachedMe();
            boolean followsNobody = me == null || me.following == 0;
            b.stateIcon.setImageResource(followsNobody ? R.drawable.letty_pose_wave : R.drawable.letty_pose_sleepy);
            b.stateTitle.setText(followsNobody ? R.string.feed_following_none_title : R.string.feed_following_empty_title);
            b.stateBody.setText(followsNobody ? R.string.feed_following_none_body : R.string.feed_following_empty_body);
            b.stateAction.setText(R.string.feed_following_find);
            b.stateAction.setIconResource(R.drawable.ic_search);
            b.stateAction.setOnClickListener(v -> Nav.search(requireContext()));
            return;
        }
        b.stateIcon.setImageResource(R.drawable.letty_pose_peek);
        b.stateTitle.setText(latest ? R.string.feed_empty_title : R.string.feed_empty_top);
        b.stateBody.setText(R.string.feed_empty_body);
        b.stateAction.setText(R.string.feed_empty_action);
        b.stateAction.setIconResource(R.drawable.ic_compose);
        b.stateAction.setOnClickListener(v -> {
            if (requireActivity() instanceof HomeActivity) ((HomeActivity) requireActivity()).openComposer();
            else Nav.compose(requireContext());
        });
    }

    private void showError(FeedState s) {
        b.state.setVisibility(View.VISIBLE);
        boolean offline = s.error != null && s.error.isOffline();
        b.stateIcon.setImageResource(offline ? R.drawable.letty_pose_sleepy : R.drawable.letty_pose_shush);
        b.stateTitle.setText(R.string.feed_error_title);
        b.stateBody.setText(s.error != null ? s.error.userMessage(requireContext()) : getString(R.string.error_generic));
        b.stateAction.setText(R.string.action_retry);
        b.stateAction.setIconResource(R.drawable.ic_refresh);
        b.stateAction.setOnClickListener(v -> vm.refresh(key()));
    }

    private void maybeLoadMore() {
        if (shown == null || shown.screen != FeedState.Screen.CONTENT) return;
        int last = layout.findLastVisibleItemPosition();
        if (last != RecyclerView.NO_POSITION && last >= adapter.getItemCount() - PREFETCH) vm.loadMore(key());
    }

    /** Just released from the composer: show Latest from the top (the new one is first). */
    public void showNewConfession(@Nullable String postId) {
        if (b == null) return;
        pickMood(null);                              // it may have another mood than the picked one
        if (!PostRepository.SORT_LATEST.equals(sort) || !PostRepository.SCOPE_ALL.equals(scope)) {
            scrollBySort.remove(PostRepository.SORT_LATEST);
            switchTo(PostRepository.SORT_LATEST, PostRepository.SCOPE_ALL);
        }
        b.appBar.setExpanded(true, false);
        b.list.scrollToPosition(0);
        // The new card is inserted by an async diff; follow it up once it lands.
        b.list.postDelayed(() -> { if (b != null) b.list.smoothScrollToPosition(0); }, 350);
        if (postId != null && in.mohammad.ramiz.confess.ui.util.Motion.enabled()) land(postId, 60);
    }

    /** The end of letting go: the new card comes down into its place, once the list has made it. */
    private void land(@NonNull String postId, int tries) {
        if (b == null || tries == 0) return;
        int at = adapter.firstPost();
        RecyclerView.ViewHolder h = b.list.findViewHolderForAdapterPosition(at);
        if (h == null || !postId.equals(adapter.postIdAt(at))) {
            b.list.postOnAnimation(() -> land(postId, tries - 1));
            return;
        }
        View card = h.itemView;                       // the list itself fades it in (its item animator)
        float dp = getResources().getDisplayMetrics().density;
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder(card,
                android.animation.PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, -34 * dp, 0f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 0.93f, 1f),
                android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.93f, 1f));
        a.setStartDelay(180);
        a.setDuration(520);
        a.setInterpolator(new android.view.animation.OvershootInterpolator(0.9f));
        a.start();
    }

    /** Wordmark tap / re-selecting the Feed tab: back to the newest. */
    public void scrollToTop() {
        if (b == null) return;
        b.appBar.setExpanded(true, true);          // bring the stories back too
        if (layout.findFirstVisibleItemPosition() > 8) b.list.scrollToPosition(8);
        b.list.smoothScrollToPosition(0);
    }

    // ── Card actions ─────────────────────────────────────────────────────────

    @Override
    public void onOpen(@NonNull Post post, boolean toResponses) {
        Nav.post(requireContext(), post.postId, toResponses);
    }

    @Override
    public void onOpenFrom(@NonNull Post post, boolean toResponses,
                           @NonNull in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding card) {
        Nav.post(requireContext(), post, toResponses, card);
    }

    @Override
    public void onAuthor(@NonNull Post post) {
        if (post.author != null && post.author.alias != null) Nav.profile(requireContext(), post.author.alias);
    }

    @Override
    public void onFelt(@NonNull Post post) {
        Haptics.tick(requireContext());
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
            @Override public void onDelete(@NonNull Post p) { confirmDelete(p); }
            @Override public void onReportPost(@NonNull Post p) { ReportSheet.show(getChildFragmentManager(), p); }
            @Override public void onReportUser(@NonNull Post p, @NonNull String alias) {
                ReportSheet.showUser(getChildFragmentManager(), alias, p.author.avatar);
            }
            @Override public void onBlocked(@NonNull String alias) { loadStories(); }
        });
    }

    private void confirmDelete(Post post) {
        in.mohammad.ramiz.confess.ui.post.DeleteFlow.confession(requireContext(), post, () -> {
            if (b != null) Note.ok(b.getRoot(), R.string.deleted, Snackbar.LENGTH_SHORT).show();
        });
    }

    // ── Lifecycle ────────────────────────────────────────────────────────────

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_SCOPE, scope);
    }

    @Override
    public void onDestroyView() {
        if (storyCall != null) storyCall.cancel();
        storyCall = null;
        storyAdapter = null;
        if (flight != null) flight.cancel();
        flight = null;
        b.getRoot().removeCallbacks(ranOut);
        stopOutMove();
        outShown = false;
        newsShown = 0;
        asking = false;
        barBottom = 0;
        pulled = 0f;
        super.onDestroyView();
        b = null;
        shown = null;
    }
}
