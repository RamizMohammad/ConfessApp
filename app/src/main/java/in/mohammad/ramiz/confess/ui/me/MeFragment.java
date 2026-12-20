package in.mohammad.ramiz.confess.ui.me;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.FollowEvents;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.PostEvents;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.ConfessionGraph;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.FragmentMeBinding;
import in.mohammad.ramiz.confess.ui.components.Banner;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.profile.BannerSheet;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * S11 · Me tab. Old: ProfileFragment (profile + a grid of setting buttons).
 *
 * Profile header, then four cards stacked vertically:
 *   Graph      → my confessions per day (last 6 months) + my streak
 *   Letters    → all my letters
 *   Felt       → given · received   → who felt each letter (expand per letter)
 *   Responses  → made · received    → responses on each letter (expand per letter)
 *   Settings
 */
public class MeFragment extends Fragment {

    private FragmentMeBinding b;
    @Nullable private in.mohammad.ramiz.confess.ui.map.MapCardPreview mapPreview;
    private final UserRepository users = new UserRepository();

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
        b.topGlass.setBlurSource(b.refresh);                              // the page, frosted, under the top bar
        setUpBanner();

        b.feltGiven.label.setText(R.string.me_given);
        b.feltReceived.label.setText(R.string.me_received);
        b.feltReceived.value.setTextColor(ContextCompat.getColor(requireContext(), R.color.amber));
        b.responsesMade.label.setText(R.string.me_made);
        b.responsesReceived.label.setText(R.string.me_received);
        b.responsesReceived.value.setTextColor(ContextCompat.getColor(requireContext(), R.color.amber));

        b.refresh.setColorSchemeColors(ContextCompat.getColor(requireContext(), R.color.amber));
        b.refresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(requireContext(), R.color.surface_high));
        b.refresh.setOnRefreshListener(this::refresh);

        b.cardLetters.setOnClickListener(v -> Nav.myLetters(requireContext()));
        b.statLetters.setOnClickListener(v -> Nav.myLetters(requireContext()));
        b.cardDrafts.setOnClickListener(v -> Nav.drafts(requireContext()));
        b.cardFollowing.setOnClickListener(v -> Nav.people(requireContext(), false));
        b.cardFollowers.setOnClickListener(v -> Nav.people(requireContext(), true));
        // Followed / unfollowed someone anywhere → my "following" number changes.
        FollowEvents.changes().observe(getViewLifecycleOwner(), c -> { if (c != null && isResumed()) refresh(); });
        b.cardFelt.setOnClickListener(v -> Nav.received(requireContext(), ReceivedActivity.MODE_FELT));
        b.cardResponses.setOnClickListener(v -> Nav.received(requireContext(), ReceivedActivity.MODE_RESPONSES));
        b.cardSettings.setOnClickListener(v -> Nav.settings(requireContext()));
        b.graph.setOnDayTap(this::onGraphDay);
        b.graphCustomize.setOnClickListener(v -> openGraphStyle());
        b.graphHeader.setOnClickListener(v -> toggleGraph());
        b.graphExpand.setOnClickListener(v -> toggleGraph());
        b.graphDay.setOnClickListener(v -> { if (b != null && b.graph.isWeekOnly()) toggleGraph(); });
        applyGraphOpen(graphOpen(), false);
        // Confess Map: opens the map (the first time it asks whether to join).
        in.mohammad.ramiz.confess.ui.map.MapCardPreview.roundClip(b.cardMap, 22f);
        mapPreview = new in.mohammad.ramiz.confess.ui.map.MapCardPreview();
        b.cardMap.setOnClickListener(v -> startActivity(new android.content.Intent(requireContext(),
                in.mohammad.ramiz.confess.ui.map.ConfessMapActivity.class)));
        b.meShare.setOnClickListener(v -> startActivity(new android.content.Intent(requireContext(),
                in.mohammad.ramiz.confess.ui.invite.ShareInviteActivity.class)));
        b.meArrange.setOnClickListener(v -> startActivity(
                new android.content.Intent(requireContext(), in.mohammad.ramiz.confess.ui.settings.AppearanceActivity.class)
                        .putExtra(in.mohammad.ramiz.confess.ui.settings.AppearanceActivity.EXTRA_SECTION,
                                in.mohammad.ramiz.confess.ui.settings.AppearanceActivity.SECTION_ME)));
        MePage.apply(requireContext(), b);
        // Live theme (data/theme): greeting + banners at the top of the page, the ambient effect,
        // and the theme's section order / hidden sections when the reader never arranged the page.
        if (b.content.getChildCount() > 0) {
            in.mohammad.ramiz.confess.ui.theme.ThemeSlot.above(b.content.getChildAt(0), "me_top", "meGreeting",
                    getViewLifecycleOwner());
        }
        in.mohammad.ramiz.confess.ui.theme.AmbientEffect.attach(b.getRoot(), "me", getViewLifecycleOwner());
        in.mohammad.ramiz.confess.data.theme.AppearanceRepo.get().live().observe(getViewLifecycleOwner(),
                a -> MePage.apply(requireContext(), b));
        b.editProfile.setOnClickListener(v -> Nav.editProfile(requireContext()));   // aura + about
        b.about.setOnClickListener(v -> Nav.editProfile(requireContext()));

        // Posting / deleting / felt anywhere changes my counters.
        PostEvents.changes().observe(getViewLifecycleOwner(), c -> {
            if (c != null && c.kind != PostEvents.Kind.UPDATED && isResumed()) refresh();
        });

        render(SessionManager.get().cachedMe());       // fresh numbers come in onResume (the page on screen)
    }

    /** The cards ease in the first time Me is actually on screen (Home's pager resumes only that page). */
    private boolean cardsEntered = false;

    /** The Journey card: right under Following · Letters · Followers, wherever the page puts them. */
    private void placeJourneyCard() {
        if (b == null) return;
        View card = b.journeyCard.getRoot();
        android.view.ViewGroup content = b.content;
        if (card.getParent() == content && b.sectionPeople.getParent() == content) {
            int want = content.indexOfChild(b.sectionPeople) + 1;
            if (content.indexOfChild(card) != want) {
                content.removeView(card);
                content.addView(card, Math.min(content.indexOfChild(b.sectionPeople) + 1, content.getChildCount()));
            }
        }
        in.mohammad.ramiz.confess.ui.journey.JourneyCard.bind(b.journeyCard);
        in.mohammad.ramiz.confess.ui.hints.DoodleHints.show(requireActivity(),
                new in.mohammad.ramiz.confess.ui.hints.DoodleHints.Hint("me_journey", 30, () -> b != null ? b.journeyCard.getRoot() : null, R.string.hint_me_journey));
    }

    private void enterCards() {
        if (cardsEntered || b == null) return;
        cardsEntered = true;
        Motion.enterStack(b.content);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && b != null) {
            enterCards();
            refresh();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        loadInviteCount();
        if (b != null) MePage.apply(requireContext(), b);   // back from Appearance → Me page
        placeJourneyCard();
        renderMapCard();
        Me cached = SessionManager.get().cachedMe();
        if (cached != null) renderDrafts(cached.id);
        enterCards();
        refresh();
    }

    private void refresh() {
        loadGraph();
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

    private void render(@Nullable Me me) {
        if (me == null || b == null) return;
        b.banner.setBanner(Banner.resolve(me.banner, me.avatar, me.alias));
        b.avatar.setAvatar(me.avatar);
        b.avatar.setStoryAlias(me.alias);
        b.highlights.load(me.alias);
        b.alias.setText("@" + me.alias);

        boolean hasAbout = me.about != null && !me.about.trim().isEmpty();
        b.about.setText(hasAbout ? "“" + me.about.trim() + "”" : getString(R.string.profile_add_about));
        b.about.setTextColor(ContextCompat.getColor(requireContext(), hasAbout ? R.color.text_secondary : R.color.amber));

        String since = Formats.monthYear(me.createdAt);
        b.since.setVisibility(since.isEmpty() ? View.GONE : View.VISIBLE);
        b.since.setText(since);                                   // calendar icon + "Oct 2026"
        b.since.setContentDescription(getString(R.string.me_since, since));

        b.letterCount.setText(Formats.count(me.postCount));
        b.statLettersCount.setText(Formats.count(me.postCount));
        b.followingCount.setText(Formats.count(me.following));
        b.followersCount.setText(Formats.count(me.followers));
        renderDrafts(me.id);
        b.feltGiven.value.setText(Formats.count(me.likesGiven));
        b.feltReceived.value.setText(Formats.count(me.likesReceived));
        b.responsesMade.value.setText(Formats.count(me.commentsMade));
        b.responsesReceived.value.setText(Formats.count(me.commentsReceived));
        if (me.streak != null) {                        // the chip right away; the graph follows
            b.graphStreak.setText(me.streak.days > 0 ? getResources().getQuantityString(R.plurals.graph_streak, me.streak.days, me.streak.days)
                    : getString(R.string.graph_streak_start));
        }
    }

    // ── Confession graph ─────────────────────────────────────────────────────

    private static final int GRAPH_WEEKS = 26;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault());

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
            applyGraphStyle(chosen);
        });
    }

    private void applyGraphStyle(@NonNull GraphStyle style) {
        b.graph.setGraphStyle(style);
        style.paintLegend(b.graphLegend);
    }

    private void loadGraph() {
        if (!MePage.shown(requireContext(), MePage.GRAPH)) return;
        users.confessionGraph(GRAPH_WEEKS, new ApiCallback<ConfessionGraph>() {
            @Override public void onSuccess(ConfessionGraph g) {
                if (b != null) renderGraph(g);
            }
            @Override public void onError(ApiException e) { }
        });
    }

    private void renderGraph(@NonNull ConfessionGraph g) {
        if (g.start == null || g.days == null) return;
        lastGraph = g;
        applyGraphStyle(GraphStyle.parse(g.style));
        try {
            b.graph.setData(LocalDate.parse(g.start), g.days);
        } catch (Exception e) {
            return;
        }
        String total = getResources().getQuantityString(R.plurals.graph_total, g.total, g.total);
        int best = g.streak != null ? g.streak.best : 0;
        b.graphSub.setText(total);
        int streak = g.streak != null ? g.streak.days : 0;
        b.graphStreak.setText(streak > 0 ? getResources().getQuantityString(R.plurals.graph_streak, streak, streak) : getString(R.string.graph_streak_start));
        bestStreak = best;
        renderGraphHint();
        b.graph.setContentDescription(getString(R.string.graph_cd, total, b.graphStreak.getText()));
    }

    // ── Open (six months) / closed (this week) ───────────────────────────────

    private int bestStreak;

    private boolean graphOpen() {
        return requireContext().getSharedPreferences("me_page", android.content.Context.MODE_PRIVATE)
                .getBoolean("graph_open", false);
    }

    private void toggleGraph() {
        if (b == null) return;
        boolean open = !graphOpen();
        requireContext().getSharedPreferences("me_page", android.content.Context.MODE_PRIVATE)
                .edit().putBoolean("graph_open", open).apply();
        in.mohammad.ramiz.confess.core.Haptics.tick(requireContext());
        applyGraphOpen(open, true);
    }

    /** Closed: just this week, big cells, no legend. Open: the months + legend. */
    private void applyGraphOpen(boolean open, boolean animate) {
        if (b == null) return;
        if (animate && Motion.enabled()) {
            android.transition.AutoTransition t = new android.transition.AutoTransition();
            t.setDuration(260);
            t.setInterpolator(new android.view.animation.DecelerateInterpolator());
            android.transition.TransitionManager.beginDelayedTransition(b.content, t);
            b.graph.setAlpha(0f);
            b.graph.animate().alpha(1f).setStartDelay(120).setDuration(220).start();
            b.graphExpand.animate().rotation(open ? 180f : 0f).setDuration(260).start();
        } else {
            b.graphExpand.setRotation(open ? 180f : 0f);
        }
        b.graph.setWeekOnly(!open);
        b.graphLegend.setVisibility(open ? View.VISIBLE : View.GONE);
        b.graphExpand.setContentDescription(getString(open ? R.string.graph_collapse : R.string.graph_expand));
        renderGraphHint();
    }

    private void renderGraphHint() {
        if (b == null) return;
        if (b.graph.isWeekOnly()) {
            int week = b.graph.weekTotal();
            b.graphDay.setText(getResources().getQuantityString(R.plurals.graph_week_total, week, week));
        } else {
            b.graphDay.setText(bestStreak > 1 ? getString(R.string.graph_hint_best, bestStreak) : getString(R.string.graph_hint));
        }
    }

    private void onGraphDay(@NonNull LocalDate day, int count) {
        if (b == null) return;
        String d = day.format(DAY);
        b.graphDay.setText(count > 0 ? getResources().getQuantityString(R.plurals.graph_day, count, count, d)
                : getString(R.string.graph_day_none, d));
    }

    // ── Banner ───────────────────────────────────────────────────────────────

    /**
     * The banner runs edge to edge under the status bar and the (clear) top bar, behind the whole
     * header (avatar · @alias · about · since). Scrolling moves it at half speed and frosts the top bar (glass).
     */
    private void setUpBanner() {
        float dp = getResources().getDisplayMetrics().density;
        b.banner.setAnimated(true);
        b.banner.setFadeStart(0.72f);
        b.topBar.setBackgroundColor(0);
        b.topGlass.setAlpha(0f);
        b.topBar.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (b == null || bt - t == ob - ot) return;
            int top = bt - t;                                // the header starts below the top bar
            ViewGroup.LayoutParams glp = b.topGlass.getLayoutParams();
            glp.height = top;                                // the glass sits exactly behind the bar
            b.topGlass.setLayoutParams(glp);
            b.headerContent.setPadding(b.headerContent.getPaddingLeft(), top + Math.round(12 * dp),
                    b.headerContent.getPaddingRight(), b.headerContent.getPaddingBottom());
            b.refresh.setProgressViewOffset(false, top - Math.round(24 * dp), top + Math.round(40 * dp));
        });
        // Stretch the banner down behind the stats tiles (when they're the first section), else the header.
        View.OnLayoutChangeListener stretch = (v, l, t, r, bt, ol, ot, or, ob) -> {
            if (b != null) b.banner.post(this::stretchBanner);
        };
        b.bannerBox.addOnLayoutChangeListener(stretch);
        b.content.addOnLayoutChangeListener(stretch);
        b.scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, x, y, ox, oy) -> onScrolled(y));
        View.OnClickListener edit = v -> BannerSheet.show(requireContext(), SessionManager.get().cachedMe(),
                spec -> {
                    Me cached = SessionManager.get().cachedMe();
                    if (cached != null) render(cached);
                    refresh();
                });
        b.bannerBox.setOnClickListener(edit);
        b.bannerEdit.setOnClickListener(edit);
    }

    /** Banner height: down to the bottom of the stats tiles + a little, when they come first; else the header. */
    private void stretchBanner() {
        if (b == null) return;
        View firstShown = null;
        for (int i = 0; i < b.content.getChildCount(); i++) {
            View c = b.content.getChildAt(i);
            if (c.getVisibility() == View.VISIBLE && c.getHeight() > 0) { firstShown = c; break; }
        }
        int h = b.bannerBox.getHeight();
        if (firstShown == b.sectionPeople) {
            h = b.content.getTop() + b.sectionPeople.getBottom()
                    + getResources().getDimensionPixelSize(R.dimen.space_lg);
        }
        if (h <= 0) return;
        ViewGroup.LayoutParams lp = b.banner.getLayoutParams();
        if (lp.height != h) {
            lp.height = h;
            b.banner.setLayoutParams(lp);
        }
    }

    private void onScrolled(int y) {
        if (b == null) return;
        float range = Math.max(1, b.banner.getHeight() - b.topBar.getHeight());
        float f = Math.max(0f, Math.min(1f, y / range));
        b.topGlass.setAlpha(f);                                  // clear over the banner → frosted glass
        b.banner.setTranslationY(Math.min(y, b.banner.getHeight()) * 0.45f);      // parallax
    }

    /** Drafts live on the phone, so their count is read locally (also when coming back from the composer). */
    private void renderDrafts(@Nullable String userId) {
        if (b == null) return;
        b.draftCount.setText(Formats.count(Drafts.get(requireContext()).count(userId)));
    }

    /** Re-selecting the Me tab. */
    public void scrollToTop() {
        if (b != null) b.scroll.smoothScrollTo(0, 0);
    }

    @Override
    public void onDestroyView() {
        if (mapPreview != null) { mapPreview.release(); mapPreview = null; }
        super.onDestroyView();
        b = null;
    }

    /** The map card's line: off · on (who can see me) · ghost — from the local copy of my settings. */
    private void renderMapCard() {
        if (b == null) return;
        if (mapPreview != null && MePage.shown(requireContext(), MePage.MAP)) mapPreview.load(b.mapPreview);
        in.mohammad.ramiz.confess.data.model.MapModels.Settings m =
                in.mohammad.ramiz.confess.data.map.MapRepository.cached();
        boolean live = m.enabled && !m.ghost;                       // a little amber dot when I'm on the map
        b.mapSub.setCompoundDrawablesRelativeWithIntrinsicBounds(live ? R.drawable.dot_amber : 0, 0, 0, 0);
        b.mapSub.setTextColor(ContextCompat.getColor(requireContext(), live ? R.color.text_secondary : R.color.text_muted));
        if (!m.enabled) b.mapSub.setText(R.string.map_me_sub_off);
        else if (m.ghost) b.mapSub.setText(R.string.map_me_sub_ghost);
        else b.mapSub.setText(getString(R.string.map_me_sub_on,
                getString(in.mohammad.ramiz.confess.ui.map.ConfessMapActivity.audienceName(m.audience))));
    }

    /** "3 friends joined with your card" under Share with friends (quietly: the row works without it). */
    private static int inviteJoined = -1;
    private static long inviteFetchedAt;

    private void loadInviteCount() {
        if (inviteJoined > 0 && b != null) {
            b.meShareSub.setText(getResources().getQuantityString(R.plurals.invite_row_joined, inviteJoined, inviteJoined));
        }
        long now = android.os.SystemClock.uptimeMillis();
        if (inviteFetchedAt != 0 && now - inviteFetchedAt < 60_000) return;   // at most once a minute
        inviteFetchedAt = now;
        in.mohammad.ramiz.confess.data.api.Calls.enqueue(in.mohammad.ramiz.confess.data.api.ApiClient.api().myInvites(),
                new ApiCallback<in.mohammad.ramiz.confess.data.model.InviteInfo>() {
                    @Override public void onSuccess(in.mohammad.ramiz.confess.data.model.InviteInfo data) {
                        if (data != null) inviteJoined = data.joined;
                        if (b == null || !isAdded() || data == null) return;
                        if (data.joined > 0) {
                            b.meShareSub.setText(getResources().getQuantityString(
                                    R.plurals.invite_row_joined, data.joined, data.joined));
                        } else {
                            b.meShareSub.setText(R.string.invite_row_sub);
                        }
                    }
                    @Override public void onError(ApiException error) { inviteFetchedAt = 0; }
                });
    }
}
