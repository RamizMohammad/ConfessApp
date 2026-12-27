package in.mohammad.ramiz.confess.ui.me;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.FollowEvents;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.PostEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.local.LocalStore;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.data.model.BookPage;
import in.mohammad.ramiz.confess.data.model.ConfessionGraph;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.PostPage;
import in.mohammad.ramiz.confess.data.repo.BookRepository;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.FragmentMeBinding;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.profile.BannerEditor;
import in.mohammad.ramiz.confess.ui.settings.MeArrangeActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Me: you and your letters. My scene with my picture and my name in it, and right under them my newest
 * letters ({@link LettersPile}). Below, things show themselves instead of being named:
 *   The Journey      the day, four weeks, today's task
 *   Still with you   drafts and books on one ledge ({@link MeShelf})
 *   What came back   who felt them, the newest answer ({@link CameBack})
 *   Map and graph    {@link CityCard}
 * then sharing and "Arrange this page". {@link MePage} orders and hides the parts; one with nothing in
 * it isn't there. While the page scrolls, picture and name move up into the bar ({@link #onMove}).
 */
public class MeFragment extends Fragment {

    private FragmentMeBinding b;
    @Nullable private CityCard city;
    @Nullable private MeShelf shelf;
    @Nullable private CameBack back;
    private final UserRepository users = new UserRepository();
    private final PostRepository posts = new PostRepository();

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        b = FragmentMeBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        EdgeInsets.padTop(b.topBar);
        in.mohammad.ramiz.confess.ui.home.NavBar.reserveSpace(b.scroll);  // clears the floating bar
        setUpTop();
        setUpLetters();

        b.followers.setOnClickListener(v -> {
            if (alone) Nav.search(requireContext()); else Nav.people(requireContext(), true);
        });
        b.following.setOnClickListener(v -> Nav.people(requireContext(), false));
        b.about.setOnClickListener(v -> Nav.editProfile(requireContext()));
        b.editProfile.setOnClickListener(v -> Nav.editProfile(requireContext()));
        b.settings.setOnClickListener(v -> Nav.settings(requireContext()));
        b.highlights.setOnlyWhenAny(true);
        b.share.setOnClickListener(v -> startActivity(
                new Intent(requireContext(), in.mohammad.ramiz.confess.ui.invite.ShareInviteActivity.class)));
        shelf = new MeShelf(b.shelf, b.shelfScroll, b.ledge);
        back = new CameBack(b.back);
        city = new CityCard(b.cityCard, this::openGraphStyle);

        // Arranging: the line at the end, or holding a part
        View.OnLongClickListener hold = v -> {
            Haptics.click(requireContext());
            openArrange();
            return true;
        };
        for (View part : new View[]{b.allLetters, b.letterBox, b.journeyCard.getRoot(), b.shelfTitle, b.backTitle, b.back.feltRow,
                b.back.answerRow, b.share}) part.setOnLongClickListener(hold);
        b.arrange.setOnClickListener(v -> openArrange());
        arrange();

        // Live theme (data/theme): greeting + banners at the top of the page, the ambient effect,
        // and the theme's order / hidden parts when the reader never arranged the page.
        in.mohammad.ramiz.confess.ui.theme.ThemeSlot.above(b.content.getChildAt(0), "me_top", "meGreeting", getViewLifecycleOwner());
        in.mohammad.ramiz.confess.ui.theme.AmbientEffect.attach(b.getRoot(), "me", getViewLifecycleOwner());
        in.mohammad.ramiz.confess.data.theme.AppearanceRepo.get().live().observe(getViewLifecycleOwner(), a -> arrange());

        // Followed / unfollowed someone anywhere → my "following" number changes.
        FollowEvents.changes().observe(getViewLifecycleOwner(), c -> { if (c != null && isResumed()) refresh(); });
        PostEvents.changes().observe(getViewLifecycleOwner(), this::letterChanged);

        render(SessionManager.get().cachedMe());       // fresh numbers come in onResume (the page on screen)
    }

    private void openArrange() {
        startActivity(new Intent(requireContext(), MeArrangeActivity.class).putExtra(Nav.EXTRA_QUIET, true),
                androidx.core.app.ActivityOptionsCompat.makeCustomAnimation(requireContext(), R.anim.quiet_in, R.anim.stay).toBundle());
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && b != null) {
            comeIn();
            refresh();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        int tone = PaperTone.stamp(requireContext()) * 1000 + CardText.stamp(requireContext());
        if (toneSeen != null && toneSeen != tone) b.pile.redraw();   // paper or text changed in Settings
        toneSeen = tone;
        loadInviteCount();
        arrange();                                       // back from arranging, or from the map
        bindJourney();
        loadBooks();
        comeIn();
        if (landing) {                                   // I let go of one meanwhile: it comes down on top
            landing = false;
            b.pile.land();
        }
        refresh();
    }

    @Nullable private Integer toneSeen;

    private long boxAt;

    /** How many letters and answers from strangers wait to be opened. */
    private void loadBox() {
        long t = android.os.SystemClock.uptimeMillis();
        if (boxAt != 0 && t - boxAt < LETTERS_MS) return;
        boxAt = t;
        new in.mohammad.ramiz.confess.data.repo.LettersRepository().box(new ApiCallback<in.mohammad.ramiz.confess.data.model.Letters.Box>() {
            @Override public void onSuccess(in.mohammad.ramiz.confess.data.model.Letters.Box box) {
                if (b == null) return;
                int n = box == null ? 0 : box.unopened();
                on(b.letterBoxNew, n > 0);
                if (n > 0) b.letterBoxNew.setText(getString(R.string.letterbox_new, n));
            }
            @Override public void onError(ApiException e) { }
        });
    }

    private void refresh() {
        loadGraph();
        loadBox();
        loadLetters(false);
        users.me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me me) {
                if (b == null) return;
                b.refresh.setRefreshing(false);
                render(me);
            }
            @Override public void onError(ApiException e) {
                if (b != null) b.refresh.setRefreshing(false);
            }
        });
    }

    /** Nobody follows me and I follow nobody: one line that helps instead of two zeros. */
    private boolean alone;

    private void render(@Nullable Me me) {
        if (me == null || b == null) return;
        b.banner.setBanner(Banner.resolve(me.banner, me.avatar, me.alias));
        b.avatar.setAvatar(me.avatar);
        b.avatar.setStoryAlias(me.alias);
        b.highlights.load(me.alias);
        b.alias.setText(me.alias);

        boolean hasAbout = me.about != null && !me.about.trim().isEmpty();
        b.about.setText(hasAbout ? me.about.trim() : getString(R.string.profile_add_about));

        alone = me.followers + me.following == 0;
        b.followers.setText(alone ? getString(R.string.me_find_people) : number(me.followers,
                getResources().getQuantityString(R.plurals.me_people_followers, me.followers, Formats.count(me.followers))));
        b.following.setVisibility(alone ? View.GONE : View.VISIBLE);
        b.following.setText(number(me.following, getString(R.string.me_people_following, Formats.count(me.following))));

        String since = Formats.monthYear(me.createdAt);
        b.since.setVisibility(since.isEmpty() ? View.GONE : View.VISIBLE);
        b.since.setText(getString(R.string.me_here_since, since));

        letterCount = me.postCount;
        showLetters();
        parts(me);
        if (city == null) return;
        if (me.streak != null) city.setStreak(me.streak.days);    // right away; the graph follows
        city.showMap();                                           // a new avatar shows on the pin too
    }

    /** "128 followers": the number stands out. */
    @NonNull
    private static CharSequence number(int n, @NonNull String line) {
        String is = Formats.count(n);
        int at = line.indexOf(is);
        if (at < 0) return line;
        SpannableString s = new SpannableString(line);
        s.setSpan(new StyleSpan(Typeface.BOLD), at, at + is.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    // ── The parts of the page ────────────────────────────────────────────────

    /** The reader's order, and what of it is on the page. */
    private void arrange() {
        if (b == null || city == null) return;
        android.content.Context c = requireContext();
        MePage.apply(c, b);
        on(b.sectionLetters, MePage.shown(c, MePage.LETTERS));
        on(b.sectionJourney, MePage.shown(c, MePage.JOURNEY));
        on(b.share, MePage.shown(c, MePage.SHARE));
        on(b.cityCard.getRoot(), MePage.partShown(c, MePage.CITY));
        city.arrange(MePage.shown(c, MePage.MAP), MePage.shown(c, MePage.GRAPH));
        parts(SessionManager.get().cachedMe());
    }

    /** Those that are only there while there is something in them. */
    private void parts(@Nullable Me me) {
        if (b == null || me == null || shelf == null || back == null) return;
        android.content.Context c = requireContext();
        List<Drafts.Draft> drafts = MePage.shown(c, MePage.DRAFTS) ? Drafts.get(c).list(me.id) : new ArrayList<>();
        List<Book> mine = !MePage.shown(c, MePage.BOOKS) ? null : me.id != null && me.id.equals(booksOf) ? books : new ArrayList<>();
        on(b.sectionShelf, shelf.show(drafts, mine));
        on(b.sectionBack, back.show(me, MePage.shown(c, MePage.FELT), MePage.shown(c, MePage.RESPONSES)));
    }

    private static void on(@NonNull View v, boolean shown) {
        int to = shown ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != to) v.setVisibility(to);
    }

    private void bindJourney() {
        if (b == null) return;
        in.mohammad.ramiz.confess.ui.journey.JourneyCard.bind(b.journeyCard);
        in.mohammad.ramiz.confess.ui.hints.DoodleHints.show(requireActivity(),
                new in.mohammad.ramiz.confess.ui.hints.DoodleHints.Hint("me_journey", 30, () -> b != null ? b.journeyCard.getRoot() : null, R.string.hint_me_journey));
    }

    // ── My letters ───────────────────────────────────────────────────────────

    /** My newest letters, saved on the phone: they are there at once, also without internet. */
    private static final String SAVED = "me/letters";
    private static final long LETTERS_MS = 30_000;

    private final List<Post> letters = new ArrayList<>();
    @Nullable private String lettersCursor;
    @Nullable private retrofit2.Call<PostPage> lettersCall;
    private int letterCount = -1;
    private boolean lettersKnown, landing;
    private long lettersAt;

    private void setUpLetters() {
        b.pile.setListener(new LettersPile.Listener() {
            @Override public void onOpen(@NonNull Post post) {
                Nav.post(requireContext(), post.postId, false);
            }
            @Override public void onWrite() {
                Nav.compose(requireContext());
            }
            @Override public void onNearEnd() {
                moreLetters();
            }
        });
        b.allLetters.setOnClickListener(v -> Nav.myLetters(requireContext()));
        b.letterBox.setOnClickListener(v -> {
            boxAt = 0;                                        // they may be opened now
            Nav.letterBox(requireContext());
        });
        LocalStore l = LocalStore.get();
        PostPage saved = lettersKnown || l == null ? null : l.read(SAVED, PostPage.class);
        if (saved != null && saved.posts != null && !saved.posts.isEmpty()) {
            take(saved, true);
            lettersAt = 0;                                    // still asks for fresh ones
        }
    }

    private void loadLetters(boolean now) {
        long t = android.os.SystemClock.uptimeMillis();
        if (lettersCall != null || !now && lettersAt != 0 && t - lettersAt < LETTERS_MS) return;
        if (!MePage.shown(requireContext(), MePage.LETTERS)) return;
        lettersCall = posts.myPosts(null, new ApiCallback<PostPage>() {
            @Override public void onSuccess(PostPage page) {
                lettersCall = null;
                if (page == null || page.posts == null) return;
                lettersAt = android.os.SystemClock.uptimeMillis();
                take(page, true);
                LocalStore l = LocalStore.get();
                if (l != null) l.write(SAVED, page);
                showLetters();
            }
            @Override public void onError(ApiException e) {
                lettersCall = null;                           // what was there stays
            }
        });
    }

    private void moreLetters() {
        if (lettersCursor == null || lettersCall != null) return;
        lettersCall = posts.myPosts(lettersCursor, new ApiCallback<PostPage>() {
            @Override public void onSuccess(PostPage page) {
                lettersCall = null;
                if (page == null || page.posts == null) return;
                take(page, false);
                showLetters();
            }
            @Override public void onError(ApiException e) {
                lettersCall = null;
            }
        });
    }

    private void take(@NonNull PostPage page, boolean fromTop) {
        if (fromTop) letters.clear();
        for (Post p : page.posts) if (p != null && p.postId != null && indexOf(p.postId) < 0) letters.add(p);
        lettersCursor = page.nextCursor;
        lettersKnown = true;
    }

    private int indexOf(@NonNull String postId) {
        for (int i = 0; i < letters.size(); i++) if (postId.equals(letters.get(i).postId)) return i;
        return -1;
    }

    private void showLetters() {
        if (b == null) return;
        int n = Math.max(letterCount, letters.size());
        if (letters.isEmpty() && (!lettersKnown && letterCount != 0)) b.pile.waiting();
        else b.pile.show(letters, n);
        on(b.allLetters, n > 0);
        if (n > 0) b.allLettersText.setText(getResources().getQuantityString(R.plurals.me_letters_all, n, Formats.count(n)));
    }

    /** Written, deleted, felt or answered anywhere in the app. */
    private void letterChanged(@Nullable PostEvents.Change c) {
        if (c == null || b == null || c.kind == PostEvents.Kind.BLOCKED) return;
        int at = indexOf(c.postId);
        if (c.kind == PostEvents.Kind.UPDATED) {
            if (at < 0 || c.post == null) return;
            letters.set(at, c.post);
            showLetters();
            return;
        }
        if (c.kind == PostEvents.Kind.REMOVED && at >= 0) {
            letters.remove(at);
            letterCount = Math.max(0, letterCount - 1);
            showLetters();
        } else if (c.kind == PostEvents.Kind.CREATED && at < 0 && c.post != null && c.post.isMine && recent(c.post)) {
            letters.add(0, c.post);
            lettersKnown = true;
            letterCount = Math.max(0, letterCount) + 1;
            showLetters();
            if (isResumed()) b.pile.land(); else landing = true;
        } else {
            return;
        }
        lettersAt = 0;
        if (isResumed()) refresh();
    }

    /** The last change is told again to a page that is made later: only a letter from just now lands. */
    private static boolean recent(@NonNull Post p) {
        return System.currentTimeMillis() - Formats.millis(p.createdAt) < 10 * 60_000L;
    }

    // ── Confession graph ─────────────────────────────────────────────────────

    private static final int GRAPH_WEEKS = 26;

    @Nullable private ConfessionGraph lastGraph;

    private void openGraphStyle() {
        Me me = SessionManager.get().cachedMe();
        GraphStyle style = GraphStyle.parse(lastGraph != null ? lastGraph.style : me != null ? me.graphStyle : null);
        boolean isPublic = lastGraph != null ? lastGraph.isPublic : me == null || me.graphPublic;
        GraphStyleSheet.show(requireContext(), lastGraph, style, isPublic, (chosen, pub) -> {
            if (b == null) return;
            if (lastGraph != null) {
                lastGraph.style = chosen.spec();
                lastGraph.isPublic = pub;
            }
            if (city != null) city.setStyle(chosen);
        });
    }

    private void loadGraph() {
        if (!MePage.shown(requireContext(), MePage.GRAPH)) return;
        users.confessionGraph(GRAPH_WEEKS, new ApiCallback<ConfessionGraph>() {
            @Override public void onSuccess(ConfessionGraph g) {
                if (city == null || g.start == null || g.days == null) return;
                lastGraph = g;
                city.setGraph(g);
            }
            @Override public void onError(ApiException e) { }
        });
    }

    // ── The top: scene, picture, name, bar ───────────────────────────────────

    /** Heights in the design, under a status bar: bar 48, picture from 16, name from 112. */
    private static final float BAR_DP = 48, FACE_TOP_DP = 12, NAME_TOP_DP = 112, SCENE_DP = 416;
    private int statusBar;
    /** How far the page is pulled down, and how much of the light is on (0 to 1). */
    private float pulled, light = 1f, face = 1f;

    private void setUpTop() {
        b.banner.setAnimated(true);
        b.banner.setPaintsBehind(true);
        b.banner.setFadeStart(.54f);
        b.sceneShade.setBackground(new SideShade());
        if (in.mohammad.ramiz.confess.data.theme.ThemeTokens.superDark()) {
            b.sceneBox.setForeground(new android.graphics.drawable.ColorDrawable(0x85000000));
        }
        android.view.WindowInsets known = requireActivity().getWindow().getDecorView().getRootWindowInsets();
        fold(known == null ? 0 : known.getInsets(android.view.WindowInsets.Type.systemBars()).top);
        b.topBar.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (v.getPaddingTop() == statusBar) return;
            v.post(() -> {                                   // what it is by then: it is often told twice while Me opens
                if (b != null && b.topBar.getPaddingTop() != statusBar) fold(b.topBar.getPaddingTop());
            });
        });
        b.alias.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> onMove());
        b.scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> {
            onMove();
            in.mohammad.ramiz.confess.ui.home.HomeActivity.reading(getActivity(), in.mohammad.ramiz.confess.ui.home.NavBar.ME, y - oy, y);
        });

        b.refresh.setOnRefreshListener(() -> {
            loadLetters(true);
            refresh();
        });

        View.OnClickListener edit = v -> BannerEditor.show(requireContext(), SessionManager.get().cachedMe(), spec -> {
            Me cached = SessionManager.get().cachedMe();
            if (cached != null) render(cached);
            refresh();
        });
        b.sceneTap.setOnClickListener(edit);
        b.bannerEdit.setOnClickListener(edit);
        // My story, when I have one; otherwise my picture is what I'd want to change
        b.seeMe.setOnClickListener(v -> {
            if (!b.avatar.performClick()) Nav.editProfile(requireContext());
        });
    }

    /** The status bar is known: everything starts under it. */
    private void fold(int status) {
        statusBar = status;
        float dp = density();
        b.page.setPadding(0, status, 0, 0);
        height(b.sceneBox, status + Math.round(SCENE_DP * dp));
        height(b.sceneShade, status + Math.round(286 * dp));
        height(b.topShade, status + Math.round((BAR_DP + 24) * dp));
        b.refresh.setBelow(status + Math.round(BAR_DP * dp), px -> {
            if (b == null) return;
            pulled = px;
            onMove();
        });
        onMove();
    }

    /** Everything that follows the scroll. Only moves, scales and fades: nothing is laid out or drawn again. */
    private void onMove() {
        if (b == null) return;
        float dp = density(), y = b.scroll.getScrollY();
        int h = b.alias.getHeight();

        // My name goes up with the page until it stands in the bar, slides in beside the picture and stays
        float way = (NAME_TOP_DP - BAR_DP / 2f) * dp + h / 2f, up = part(y, way), aside = part(y - 42 * dp, 32 * dp);
        b.alias.setPivotX(0f);
        b.alias.setPivotY(h / 2f);
        b.alias.setTranslationX(46 * dp * aside);
        b.alias.setTranslationY(statusBar + NAME_TOP_DP * dp - way * up + pulled);
        b.alias.setScaleX(1f - .24f * up);
        b.alias.setScaleY(1f - .24f * up);
        b.alias.setAlpha(face);

        // My picture gets there first: 88 to 36, in the first 50
        float small = part(y, 50 * dp), size = (1f - .59f * small) * (.7f + .3f * face);
        b.me.setTranslationX(-26 * dp * small);
        b.me.setTranslationY(statusBar + (FACE_TOP_DP - 36 * small) * dp);
        b.me.setScaleX(size);
        b.me.setScaleY(size);
        b.me.setAlpha(Math.min(1f, face * 1.6f));
        b.pencil.setAlpha(Math.max(0f, 1f - 1.6f * small));

        b.about.setAlpha((1f - part(y - 50 * dp, 36 * dp)) * face);
        b.people.setAlpha((1f - part(y - 80 * dp, 36 * dp)) * face);
        b.topShade.setAlpha(part(y - 84 * dp, 56 * dp));

        // The scene moves slower than the page and is gone once the letters are read
        float seen = Math.min(1f, 1.15f - y / (140 * dp)) * light;
        b.sceneBox.setVisibility(seen > 0f ? View.VISIBLE : View.INVISIBLE);
        b.sceneBox.setAlpha(Math.max(0f, seen));
        b.sceneBox.setTranslationY(-.4f * y);
        b.sceneBox.setPivotX(b.sceneBox.getWidth() / 2f);
        b.sceneBox.setPivotY(0f);
        float grown = 1f + pulled / Math.max(1, b.sceneBox.getLayoutParams().height);
        b.sceneBox.setScaleX(grown);
        b.sceneBox.setScaleY(grown);
    }

    private static float part(float of, float all) {
        return all <= 0f ? (of > 0f ? 1f : 0f) : Math.max(0f, Math.min(1f, of / all));
    }

    /** Me comes in the first time it is really on screen (Home's pager resumes only that page). */
    private boolean cameIn;

    /** The scene gets light, my picture settles in its place, the letters and the rest rise one after another. */
    private void comeIn() {
        if (cameIn || b == null) return;
        cameIn = true;
        if (!Motion.enabled()) return;
        light = .12f;
        face = 0f;
        onMove();
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(700);
        a.setInterpolator(null);
        a.addUpdateListener(x -> {
            if (b == null) return;
            float t = (float) x.getAnimatedValue();
            light = .12f + .88f * Motion.ARRIVE.getInterpolation(t);
            face = Motion.ARRIVE.getInterpolation(t);
            onMove();
        });
        a.start();
        int n = 0;
        for (int i = 0; i < b.content.getChildCount() && n < 6; i++) {
            View v = b.content.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE) Motion.rowUp(v, 44 * density(), 120 + 70L * n++, 550);
        }
    }

    private float density() {
        return getResources().getDisplayMetrics().density;
    }

    private static void height(@NonNull View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.height == px) return;
        lp.height = px;
        v.setLayoutParams(lp);
    }

    /** Re-selecting the Me tab. */
    public void scrollToTop() {
        if (b != null) b.scroll.smoothScrollTo(0, 0);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (city != null) city.release();
        if (lettersCall != null) lettersCall.cancel();
        lettersCall = null;
        city = null;
        shelf = null;
        back = null;
        toneSeen = null;
        cameIn = true;                                       // coming back to it isn't coming in
        light = face = 1f;
        pulled = 0f;
        b = null;
    }

    // ── Books and invites (quietly: the page works without them) ─────────────

    @Nullable private static String booksOf;
    private static List<Book> books = new ArrayList<>();
    private static long booksFetchedAt;

    private void loadBooks() {
        Me me = SessionManager.get().cachedMe();
        if (b == null || me == null || me.id == null || !MePage.shown(requireContext(), MePage.BOOKS)) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (me.id.equals(booksOf) && now - booksFetchedAt < 60_000) return;   // at most once a minute
        new BookRepository().mine(new ApiCallback<BookPage>() {
            @Override public void onSuccess(BookPage page) {
                if (page == null || page.books == null) return;
                booksOf = me.id;
                books = new ArrayList<>(page.books);
                booksFetchedAt = now;
                if (b != null && isAdded()) parts(SessionManager.get().cachedMe());
            }
            @Override public void onError(ApiException e) { }
        });
    }

    /** "3 friends joined with your card" under Share. */
    private static int inviteJoined = -1;
    private static long inviteFetchedAt;

    private void loadInviteCount() {
        showJoined();
        long now = android.os.SystemClock.uptimeMillis();
        if (inviteFetchedAt != 0 && now - inviteFetchedAt < 60_000) return;   // at most once a minute
        inviteFetchedAt = now;
        in.mohammad.ramiz.confess.data.api.Calls.enqueue(in.mohammad.ramiz.confess.data.api.ApiClient.api().myInvites(),
                new ApiCallback<in.mohammad.ramiz.confess.data.model.InviteInfo>() {
                    @Override public void onSuccess(in.mohammad.ramiz.confess.data.model.InviteInfo data) {
                        if (data != null) inviteJoined = data.joined;
                        if (isAdded()) showJoined();
                    }
                    @Override public void onError(ApiException error) { inviteFetchedAt = 0; }
                });
    }

    private void showJoined() {
        if (b == null) return;
        b.shareSub.setText(inviteJoined > 0 ? getResources().getQuantityString(R.plurals.invite_row_joined, inviteJoined, inviteJoined)
                : getString(R.string.invite_row_sub));
    }
}
