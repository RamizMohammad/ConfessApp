package in.mohammad.ramiz.confess.ui.home;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.ViewPager2;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.DeepLink;
import in.mohammad.ramiz.confess.core.ResetNotice;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.ui.auth.Biometrics;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.push.Push;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ActivityHomeBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.books.BooksFragment;
import in.mohammad.ramiz.confess.ui.feed.FeedFragment;
import in.mohammad.ramiz.confess.ui.me.MeFragment;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * Home shell. Old: MainActivity + BottomNavigationView (Home / Add / Profile).
 * A floating glass bar over a ViewPager2 with one page per bar tab (Feed · Letty · Whispers · Me by
 * default; Books when it's in the bar) — swipe left / right between them, or tap the bar; Confess
 * (centre) opens the composer. All pages stay alive so scroll positions survive; only the page on
 * screen is RESUMED, which is how each page knows it's showing (Whispers' socket, Letty's model).
 */
public class HomeActivity extends BaseActivity {

    /** The account whose Whispers keys were checked (and made if missing) this launch. */
    @androidx.annotation.Nullable private static String dmCheckedFor;

    private static final String TAG_FEED = NavBar.FEED;
    private static final String TAG_BOOKS = NavBar.BOOKS;
    private static final String TAG_ME = NavBar.ME;
    private static final String STATE_TAB = "tab";

    private ActivityHomeBinding b;
    private HomePages pages;
    private String tab = TAG_FEED;
    /** The reader's finger is moving the pages (vs. a tap on the bar): haptic tick on landing. */
    private boolean dragging;
    private final ActivityResultLauncher<Intent> composer = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            r -> { if (r.getResultCode() == RESULT_OK) onReleased(); });
    private final ActivityResultLauncher<String> notificationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) Snackbar.make(b.pager, R.string.notify_ask_on, Snackbar.LENGTH_SHORT)
                        .setAnchorView(b.bottomBar.getRoot()).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        placeBar();
        NavBar.applyLook(this, b.bottomBar);
        NavBar.arrange(b.bottomBar, NavBar.order(this));
        b.bottomBar.glass.setBlurSource(b.gate);              // the pages, blurred, through the bar

        if (savedInstanceState != null) tab = savedInstanceState.getString(STATE_TAB, TAG_FEED);
        setUpPager();
        show(tab, false);

        b.bottomBar.tabFeed.setOnClickListener(v -> select(TAG_FEED));
        b.bottomBar.tabMessages.setOnClickListener(v -> select(NavBar.MESSAGES));
        in.mohammad.ramiz.confess.data.dm.DmEvents.unread().observe(this, n -> NavBar.badge(b.bottomBar, n == null ? 0 : n));
        b.bottomBar.tabBooks.setOnClickListener(v -> select(TAG_BOOKS));
        b.bottomBar.tabLetty.setOnClickListener(v -> select(NavBar.LETTY));
        b.bottomBar.tabMe.setOnClickListener(v -> select(TAG_ME));
        b.bottomBar.compose.setOnClickListener(v -> {
            Haptics.click(this);
            openComposer();
        });

        Push.sync(this);

        // Back on "Books" / "Me" returns to the feed first, like the old app.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (b.drawer.isOpen()) {
                    b.drawer.close(true);
                } else if (!TAG_FEED.equals(tab)) {
                    select(TAG_FEED);
                } else {
                    askToLeave(() -> {
                        setEnabled(false);
                        getOnBackPressedDispatcher().onBackPressed();
                        setEnabled(true);
                    });
                }
            }
        });
    }

    private boolean leaving;

    /**
     * Back on the feed: "Leaving already?" — with today's Journey task when it's still open (a nudge
     * to do it), "see you tomorrow" when it's done, a plain check when the Journey isn't loaded.
     */
    private void askToLeave(@NonNull Runnable exit) {
        if (leaving) return;
        in.mohammad.ramiz.confess.data.model.Journey j =
                in.mohammad.ramiz.confess.data.repo.JourneyRepository.last();
        in.mohammad.ramiz.confess.data.model.Journey.Today t = j != null && !j.finished ? j.today : null;
        leaving = true;
        in.mohammad.ramiz.confess.ui.components.ConfessDialog d =
                in.mohammad.ramiz.confess.ui.components.ConfessDialog.with(this)
                        .title(R.string.exit_title)
                        .onDismiss(() -> leaving = false);
        if (t != null && !t.done) {
            d.icon(R.drawable.ic_sparkles)
                    .body(getString(R.string.exit_body_task, t.title, t.points))
                    .primary(R.string.exit_do_task, x -> {
                        x.dismiss();
                        in.mohammad.ramiz.confess.ui.nav.Nav.journey(this);
                    })
                    .secondary(R.string.exit_leave, exit);
        } else if (t != null) {
            d.body(getString(R.string.exit_body_done, Math.min(28, t.day + 1)))
                    .primary(R.string.exit_stay, in.mohammad.ramiz.confess.ui.components.ConfessDialog::dismiss)
                    .secondary(R.string.exit_leave, exit);
        } else {
            d.body(R.string.exit_body_plain)
                    .primary(R.string.exit_stay, in.mohammad.ramiz.confess.ui.components.ConfessDialog::dismiss)
                    .secondary(R.string.exit_leave, exit);
        }
        d.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        in.mohammad.ramiz.confess.ui.avatar.AuraRetirement.check(this);      // still on a retired aura → new avatar
        // Back from Settings → Bottom bar: the reader may have changed the bar.
        NavBar.applyLook(this, b.bottomBar);
        applyDock(dockFor(tab), true);                                  // applyLook set the reader's shape
        androidx.core.view.ViewCompat.requestApplyInsets(b.getRoot());   // floating ↔ docked: bar + list room
        NavBar.arrange(b.bottomBar, NavBar.order(this));
        if (pages.setOrder(NavBar.order(this))) {
            if (pages.indexOf(tab) < 0) tab = TAG_FEED;          // its tab left the bar (e.g. Books)
            b.pager.setCurrentItem(Math.max(0, pages.indexOf(tab)), false);
        }
        NavBar.render(this, b.bottomBar, tab, false);
        // Back from What's new: its "Try it" for something on Home
        String fromNews = in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity.pendingAction;
        if (fromNews != null) {
            in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity.pendingAction = null;
            if ("drawer".equals(fromNews)) {
                select(TAG_FEED);
                b.drawer.postDelayed(() -> { if (!isFinishing()) b.drawer.open(); }, 250);
            } else if ("books".equals(fromNews)) {
                openBooks();
            }
        }
        // Back from the Journey's "Do it": the tab where that task gets done
        String wanted = in.mohammad.ramiz.confess.ui.journey.JourneyActivity.pendingTab;
        if (wanted != null) {
            in.mohammad.ramiz.confess.ui.journey.JourneyActivity.pendingTab = null;
            openTab(wanted);
        }
        // A finished background update → Restart; a required one or one left half-way → Play's screen.
        in.mohammad.ramiz.confess.core.AppUpdates.onHomeResume(this);
        trackTab(tab);
        in.mohammad.ramiz.confess.data.dm.DmEngine.get(this).refreshBadge();   // the Messages tab's dot
        // Whispers is on for everyone: this phone gets its keys right away (once per launch, quietly),
        // not only when the Messages tab is first opened — so anyone can message (or request) you.
        in.mohammad.ramiz.confess.data.model.Me dmMe = SessionManager.get().cachedMe();
        String dmWho = dmMe != null ? dmMe.alias : null;
        if (dmWho != null && !dmWho.equals(dmCheckedFor) && !SessionManager.get().needsUnlock()) {
            dmCheckedFor = dmWho;
            in.mohammad.ramiz.confess.data.dm.DmEngine.get(this).ensureOn(null);
        }
        // Tapped a push: open that confession (only once unlocked).
        if (!SessionManager.get().needsUnlock()) {
            String[] link = DeepLink.consume();
            if (link != null) Nav.post(this, link[0], "1".equals(link[1]));
            String who = DeepLink.consumeAlias();
            if (who != null) Nav.profile(this, who);
            String storiesOf = DeepLink.consumeStoriesOf();
            if (storiesOf != null) {
                in.mohammad.ramiz.confess.data.model.Me meNow = SessionManager.get().cachedMe();
                String whose = storiesOf.isEmpty() ? (meNow != null ? meNow.alias : null) : storiesOf;
                if (whose != null) Nav.storiesOfAlias(this, whose);
            }
            if (DeepLink.consumeActivity()) Nav.notifications(this);
            String dmChat = DeepLink.consumeDmConversation();
            if (dmChat != null) Nav.chat(this, dmChat, null);
            if (DeepLink.consumeDmDevices()) Nav.messageSettings(this);
            DeepLink.Chapter chapter = DeepLink.consumeChapter();
            if (chapter != null) {
                if (chapter.edit) Nav.chapterEditor(this, chapter.bookId, chapter.chapterNo);
                else Nav.reader(this, chapter.bookId, chapter.chapterNo);
            }
            // The feature tour, once per install / update — not over a notification just opened.
            boolean openedLink = link != null || who != null || chapter != null || dmChat != null || storiesOf != null;
            if (!openedLink && in.mohammad.ramiz.confess.ui.tour.Tour.maybeShow(this)) return;
            checkBiometricAfterReset();
            in.mohammad.ramiz.confess.core.GuidelinesReminder.maybeShow(this);
            // An old version: "A new Confess is here" (once per run). Rate Confess: once or twice a
            // day at random, until rated — each waits for any other popup to close.
            // Older accounts with no date of birth yet (DPDP Act 2023): ask, once per run until saved.
            in.mohammad.ramiz.confess.ui.components.DetailsPrompt.maybeShow(this);
            in.mohammad.ramiz.confess.core.AppUpdates.maybePrompt(this);
            in.mohammad.ramiz.confess.core.RateApp.maybeShow(this);
            b.getRoot().postDelayed(() -> maybeAskNotifications(0), 1500);
        }
    }

    /** A password reset switched fingerprint unlock off — offer to set it up again (once per run). */
    private void checkBiometricAfterReset() {
        Me cached = SessionManager.get().cachedMe();          // refreshed by the unlock screen
        if (cached == null || !cached.biometricResetPending) return;
        new UserRepository().me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me me) {
                if (isFinishing() || !me.biometricResetPending || !me.hasPassword) return;
                if (!Biometrics.available(HomeActivity.this)) {
                    clearBiometricNotice(false);             // nothing to set up on this phone
                    return;
                }
                if (!ResetNotice.shouldAskBiometricAgain()) return;
                in.mohammad.ramiz.confess.ui.components.ConfessDialog.with(HomeActivity.this)
                        .icon(R.drawable.ic_fingerprint)
                        .title(R.string.bio_again_title)
                        .body(R.string.bio_again_body)
                        .cancelable(false)
                        .secondary(R.string.bio_again_no, () -> clearBiometricNotice(false))
                        .primary(R.string.bio_again_yes, d -> {
                            d.dismiss();
                            Biometrics.prompt(HomeActivity.this,
                                    getString(R.string.bio_prompt_title), getString(R.string.bio_prompt_subtitle),
                                    new Biometrics.Callback() {
                                        @Override public void onSuccess() { clearBiometricNotice(true); }
                                        @Override public void onFailure(@NonNull CharSequence reason) { }
                                    });
                        })
                        .show();
            }
            @Override public void onError(ApiException e) { }
        });
    }

    private void clearBiometricNotice(boolean enable) {
        new UserRepository().setBiometric(enable, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                if (enable) Snackbar.make(b.pager, R.string.bio_on_done, Snackbar.LENGTH_SHORT)
                        .setAnchorView(b.bottomBar.getRoot()).show();
                new UserRepository().me(new ApiCallback<Me>() {   // refresh the cached flags
                    @Override public void onSuccess(Me me) { }
                    @Override public void onError(ApiException e) { }
                });
            }
            @Override public void onError(ApiException e) { }
        });
    }

    private boolean notifyAskedThisRun;

    /**
     * Android 13+: our own popup first (what notifications are for), then Android's prompt.
     * "Not now" asks again after 3 days, then after a week, then never. If Android has stopped
     * showing its prompt (denied before), the popup offers the phone's notification settings.
     * Waits its turn if another popup (fingerprint re-setup, guidelines) is on screen.
     */
    private void maybeAskNotifications(int tries) {
        if (isFinishing() || isDestroyed() || notifyAskedThisRun) return;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) return;
        SharedPreferences p = getSharedPreferences("home", MODE_PRIVATE);
        int shown = p.getInt("notify_ask_count", 0);
        if (shown >= 3 || System.currentTimeMillis() < p.getLong("notify_ask_next", 0)) return;
        if (!hasWindowFocus()) {                                  // another popup is up: wait for it
            if (tries < 20) b.getRoot().postDelayed(() -> maybeAskNotifications(tries + 1), 1500);
            return;
        }
        notifyAskedThisRun = true;
        long day = 24L * 60 * 60 * 1000;
        p.edit().putInt("notify_ask_count", shown + 1)
                .putLong("notify_ask_next", System.currentTimeMillis() + (shown == 0 ? 3 : 7) * day).apply();

        // Asked before and Android won't show its prompt again → only the settings can turn them on.
        boolean blocked = p.getBoolean("asked_notifications", false)
                && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS);
        ConfessDialog.with(this)
                .icon(R.drawable.ic_bell)
                .title(R.string.notify_ask_title)
                .body(blocked ? R.string.notify_ask_blocked_body : R.string.notify_ask_body)
                .primary(blocked ? R.string.notify_ask_open_settings : R.string.notify_ask_allow, d -> {
                    d.dismiss();
                    if (blocked) {
                        startActivity(new android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName()));
                    } else {
                        p.edit().putBoolean("asked_notifications", true).apply();
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
                    }
                })
                .secondary(R.string.notify_ask_later, null)
                .show();
    }

    /** A theme banner's link to a tab ("feed" · "books" · "me"). */
    public void openTab(String which) {
        if (TAG_BOOKS.equals(which)) openBooks();
        else if (TAG_FEED.equals(which) || TAG_ME.equals(which)) select(which);
    }

    /**
     * Books, from the feed's button beside Everyone / Following (or a banner): its page when Books
     * is in the bar, otherwise the shelf on its own screen.
     */
    public void openBooks() {
        if (pages.indexOf(TAG_BOOKS) >= 0) select(TAG_BOOKS);
        else startActivity(new Intent(this, in.mohammad.ramiz.confess.ui.books.ShelfActivity.class));
    }

    /** The side menu, from the logo in the feed. */
    public void openDrawer() {
        b.drawer.open();
    }

    @Override
    public View toastBar() {
        return b == null ? null : b.bottomBar.getRoot();
    }

    /** Back in front after a live theme started or ended: redraw with the new look. */
    @Override
    protected boolean recreateOnThemeChange() {
        return true;
    }

    /** Composer → on release: back to the feed, Latest, scrolled to the new confession. */
    public void openComposer() {
        composer.launch(Nav.composeIntent(this), Nav.composeAnimation(this));
    }

    private void onReleased() {
        show(TAG_FEED, false);
        Fragment f = pages.fragment(TAG_FEED);
        if (f instanceof FeedFragment) ((FeedFragment) f).showNewConfession();
        Snackbar.make(b.pager, R.string.compose_released, Snackbar.LENGTH_LONG)
                .setAnchorView(b.bottomBar.getRoot())
                .show();
    }

    /** Google Analytics: which home page is on screen (feed · letty · messages · books · me). */
    private void trackTab(String key) {
        in.mohammad.ramiz.confess.core.Analytics.screen("home_" + key, "HomeActivity");
        in.mohammad.ramiz.confess.core.Telemetry.key("tab", key);
    }

    private void select(String next) {
        if (next.equals(tab)) {
            Fragment f = pages.fragment(next);
            if (f instanceof FeedFragment) ((FeedFragment) f).scrollToTop();
            else if (f instanceof BooksFragment) ((BooksFragment) f).scrollToTop();
            else if (f instanceof MeFragment) ((MeFragment) f).scrollToTop();
            else if (f instanceof in.mohammad.ramiz.confess.ui.dm.MessagesFragment) {
                ((in.mohammad.ramiz.confess.ui.dm.MessagesFragment) f).scrollToTop();
            }
            return;
        }
        Haptics.tick(this);
        show(next, true);
    }

    private void show(String which, boolean animate) {
        dragging = false;                                    // a tap, not a finger on the pages
        int at = pages.indexOf(which);
        if (at < 0) { which = TAG_FEED; at = Math.max(0, pages.indexOf(TAG_FEED)); }
        tab = which;
        if (b.pager.getCurrentItem() != at) {
            // Next door: glide over. Further: jump (a 2-page smooth scroll flashes the middle page).
            boolean glide = animate && Math.abs(b.pager.getCurrentItem() - at) == 1 && NavBar.animate(this);
            b.pager.setCurrentItem(at, glide);
        }
        NavBar.render(this, b.bottomBar, which, animate);   // TAG_* are NavBar's tab keys
    }

    private void setUpPager() {
        pages = new HomePages(this, NavBar.order(this));
        b.pager.setAdapter(pages);
        b.pager.setOffscreenPageLimit(4);                    // every page stays alive (scroll positions)
        View inner = b.pager.getChildAt(0);
        if (inner != null) inner.setOverScrollMode(View.OVER_SCROLL_NEVER);
        b.gate.attach(b.pager);
        b.gate.attachDrawer(b.drawer);
        b.drawer.setHost(this::openTab);
        int start = Math.max(0, pages.indexOf(tab));
        b.pager.setCurrentItem(start, false);

        // No page transformer: pages slide at full colour (a dimming one left pages stuck grey).

        b.pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) dragging = true;
                else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    dragging = false;
                    b.bottomBar.indicator.setScaleX(1f);
                    applyDock(dockFor(tab), false);          // settle exactly…
                    // …then the lens, once the settled bar is laid out (its tabs may have moved)
                    b.bottomBar.row.post(() -> NavBar.placeIndicator(b.bottomBar, tab, false));
                }
            }

            @Override
            public void onPageScrolled(int position, float offset, int px) {
                // The bar morphs floating ↔ docked in step (swipes and taps alike).
                String next = pages.keyAfter(position);
                float a = dockFor(pages.key(position)), z = next == null ? a : dockFor(next);
                applyDock(a + (z - a) * offset, false);
                if (!dragging) return;                       // a tap on the bar: render() glides the lens
                NavBar.slideIndicator(b.bottomBar, pages.key(position), pages.keyAfter(position), offset);
            }

            @Override
            public void onPageSelected(int position) {
                String key = pages.key(position);
                trackTab(key);                               // taps and swipes both land here
                if (key.equals(tab)) return;
                tab = key;
                if (dragging) Haptics.tick(HomeActivity.this);
                NavBar.render(HomeActivity.this, b.bottomBar, key, true);
            }
        });
    }

    // ── Floating ↔ docked ─────────────────────────────────────────────────

    /** The navigation bar's height (gesture pill / buttons), from the last inset pass. */
    private int navInset;
    /** 0 = floating pill · 1 = docked edge to edge; in between while swiping onto / off Letty, Whispers. */
    private float dock = -1f;

    /** How docked the bar is on this page: the reader's choice, but always docked on Letty / Whispers. */
    private float dockFor(@Nullable String key) {
        if (!NavBar.floating(this)) return 1f;
        return key != null && NavBar.docksBar(key) ? 1f : 0f;
    }

    /** The bar follows the inset pass (navigation bar height); the shape follows {@link #dock}. */
    private void placeBar() {
        View bar = b.bottomBar.getRoot();
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bar, (v, insets) -> {
            navInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            applyDock(dock < 0 ? dockFor(tab) : dock, true);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(bar);
        // Floating ↔ docked changes the bar's width every frame of the morph, so every tab moves.
        // The lens follows the selected tab on each of those layouts — also mid-way through a tapped
        // switch (e.g. Whispers → Me), where a glide aimed at the old layout would end up half
        // outside the floating bar. A finger swipe moves it itself, frame by frame.
        b.bottomBar.row.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l == or - ol || dragging) return;
            v.post(() -> {
                if (!dragging) NavBar.placeIndicator(b.bottomBar, tab, false);
            });
        });
    }

    /**
     * Shape the bar {@code t} of the way from the floating pill (inset from the sides, rounded, above
     * the navigation bar) to docked (edge to edge, square, reaching down under the navigation bar with
     * the tabs padded above it). Called every frame of a swipe between a floating and a docked page.
     */
    private void applyDock(float t, boolean force) {
        t = Math.max(0f, Math.min(1f, t));
        if (!force && t == dock) return;
        dock = t;
        View bar = b.bottomBar.getRoot();
        android.content.res.Resources r = getResources();
        int side = r.getDimensionPixelSize(R.dimen.floating_bar_margin_h);
        int base = r.getDimensionPixelSize(R.dimen.floating_bar_margin_bottom);
        int height = r.getDimensionPixelSize(R.dimen.floating_bar_height);
        float u = 1f - t;
        int m = Math.round(side * u), bottom = Math.round((base + navInset) * u);
        int h = height + Math.round(navInset * t);
        android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) bar.getLayoutParams();
        if (lp.leftMargin != m || lp.rightMargin != m || lp.bottomMargin != bottom || lp.height != h) {
            lp.leftMargin = m;
            lp.rightMargin = m;
            lp.bottomMargin = bottom;
            lp.height = h;
            bar.setLayoutParams(lp);
        }
        // Docked: the glass fills down to the screen edge; only the tabs stay above the navigation bar.
        View row = b.bottomBar.row;
        row.setPadding(row.getPaddingLeft(), 0, row.getPaddingRight(), Math.round(navInset * t));
        b.bottomBar.glass.setCornerRadius(r.getDimension(R.dimen.floating_bar_radius) * u);
        b.bottomBar.glass.setEdge(t > 0.5f ? in.mohammad.ramiz.confess.ui.components.GlassView.EDGE_TOP
                : in.mohammad.ramiz.confess.ui.components.GlassView.EDGE_OUTLINE);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_TAB, tab);
    }
}
