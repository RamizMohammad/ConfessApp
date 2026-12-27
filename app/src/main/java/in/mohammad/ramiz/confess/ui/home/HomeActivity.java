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
import in.mohammad.ramiz.confess.ui.components.Note;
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
public class HomeActivity extends BaseActivity implements in.mohammad.ramiz.confess.core.ScreenRate.Host {

    /** Router: just unlocked, signed in or joined. The feed turns its light on (FeedFragment). */
    public static final String EXTRA_ARRIVED = "arrived";

    /** The account whose Whispers keys were checked (and made if missing) this launch. */
    @androidx.annotation.Nullable private static String dmCheckedFor;

    private static final String TAG_FEED = NavBar.FEED;
    private static final String TAG_BOOKS = NavBar.BOOKS;
    private static final String TAG_ME = NavBar.ME;
    private static final String STATE_TAB = "tab", STATE_PANEL = "panel";

    private ActivityHomeBinding b;
    private HomePages pages;
    private String tab = TAG_FEED;
    /** The splash's seal is still on its way into the dock. */
    @Nullable private in.mohammad.ramiz.confess.ui.components.SealOpening opening;
    /** The reader's finger is moving the pages (vs. a tap on the bar): haptic tick on landing. */
    private boolean dragging;
    private final ActivityResultLauncher<Intent> composer = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            r -> { if (r.getResultCode() == RESULT_OK) onReleased(r.getData()); });
    private final ActivityResultLauncher<String> notificationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) Note.ok(b.pager, R.string.notify_ask_on, Snackbar.LENGTH_SHORT)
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
        in.mohammad.ramiz.confess.data.dm.DmEvents.unread().observe(this, n -> {
            NavBar.waiting(b.bottomBar, n == null ? 0 : n);
            b.panel.setUnread(n == null ? 0 : n);
        });
        // Super dark was switched in the side panel: the screen is redrawn with the panel still open
        if (savedInstanceState != null && savedInstanceState.getBoolean(STATE_PANEL)) b.panel.openAtOnce();
        b.bottomBar.tabBooks.setOnClickListener(v -> select(TAG_BOOKS));
        b.bottomBar.tabLetty.setOnClickListener(v -> select(NavBar.LETTY));
        b.bottomBar.tabMe.setOnClickListener(v -> select(TAG_ME));
        b.bottomBar.compose.setOnClickListener(v -> {
            Haptics.click(this);
            openComposer();
        });

        if (savedInstanceState == null) comeIn();
        Push.sync(this);

        // Back on "Books" / "Me" returns to the feed first, like the old app.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (b.panel.isOpen()) {
                    b.panel.close();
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

    /** From the splash: Home opens out of its seal, which then falls into the dock ({@link NavBar#landed}). */
    private void comeIn() {
        opening = in.mohammad.ramiz.confess.ui.components.SealOpening.take(this);
        if (opening == null) return;
        boolean floating = dockFor(tab) == 0f;
        b.bottomBar.getRoot().setVisibility(View.INVISIBLE);
        if (floating) NavBar.fold(b.bottomBar, 1f);
        opening.home(b.getRoot(), b.bottomBar.compose, () -> NavBar.landed(b.bottomBar, floating), () -> opening = null);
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
                        .letty(t != null && t.done ? R.drawable.letty_pose_wave : R.drawable.letty_pose_sleepy)
                        .title(R.string.exit_title)
                        .onDismiss(() -> leaving = false);
        if (t != null && !t.done) {
            d.body(getString(R.string.exit_body_task, t.title, t.points))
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
        if (opening == null) NavBar.foldTo(b.bottomBar, false, false);
        // A book opened from the side panel: its cover is still over this page, and only fades now
        if (!TAG_BOOKS.equals(tab)) in.mohammad.ramiz.confess.ui.books.BookOpening.back(this, () -> null);
        // Back from What's new: its "Try it" for something on Home
        String fromNews = in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity.pendingAction;
        if (fromNews != null) {
            in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity.pendingAction = null;
            if ("drawer".equals(fromNews)) {
                select(TAG_FEED);
                b.panel.postDelayed(() -> { if (!isFinishing()) b.panel.open(); }, 250);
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
        b.panel.postDelayed(() -> { if (!isFinishing() && !isDestroyed()) b.panel.refresh(); }, 600);   // once this page stands still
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
            String who = DeepLink.consumeAlias();
            String storiesOf = DeepLink.consumeStoriesOf();
            String dmChat = DeepLink.consumeDmConversation();
            boolean letterBox = DeepLink.consumeLetterBox();
            DeepLink.Chapter chapter = DeepLink.consumeChapter();
            String group = DeepLink.consumeGroup(), groupCode = DeepLink.consumeGroupCode();
            Nav.quietly(() -> {                              // nothing here was tapped: they only fade in
                if (link != null) Nav.post(this, link[0], "1".equals(link[1]));
                if (who != null) Nav.profile(this, who);
                if (storiesOf != null) {
                    in.mohammad.ramiz.confess.data.model.Me meNow = SessionManager.get().cachedMe();
                    String whose = storiesOf.isEmpty() ? (meNow != null ? meNow.alias : null) : storiesOf;
                    if (whose != null) Nav.storiesOfAlias(this, whose);
                }
                if (DeepLink.consumeActivity()) Nav.notifications(this);
                if (letterBox) Nav.letterBox(this);
                if (dmChat != null) Nav.chat(this, dmChat, null);
                if (group != null) Nav.groupChat(this, group, false);
                if (DeepLink.consumeDmDevices()) Nav.messageSettings(this);
                if (chapter != null) {
                    if (chapter.edit) Nav.chapterEditor(this, chapter.bookId, chapter.chapterNo);
                    else Nav.reader(this, chapter.bookId, chapter.chapterNo);
                }
            });
            // The feature tour, once per install / update — not over a notification just opened.
            boolean openedLink = link != null || who != null || chapter != null || dmChat != null || storiesOf != null || letterBox
                    || group != null || groupCode != null;
            if (groupCode != null) in.mohammad.ramiz.confess.ui.groups.ComeIn.byCode(this, groupCode);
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
            // Battery saver or a hot phone: the screen runs slower, say why (not over another popup)
            b.getRoot().postDelayed(() -> {
                if (isFinishing() || isDestroyed()) return;
                // A language they noted came with this update
                if (!in.mohammad.ramiz.confess.ui.settings.LanguageWishes.tell(this)) in.mohammad.ramiz.confess.core.ScreenRate.explain(this);
            }, 1200);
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
                if (enable) Note.ok(b.pager, R.string.bio_on_done, Snackbar.LENGTH_SHORT)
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

    /** Back in front after a live theme started or ended: redraw with the new look. */
    @Override
    protected boolean recreateOnThemeChange() {
        return true;
    }

    /** Composer → on release: back to the feed, Latest, scrolled to the new confession. */
    public void openComposer() {
        composer.launch(Nav.composeIntent(this), Nav.composeAnimation(this));
    }

    /** As long as the server waits before it tells anybody about a new confession (POST_ANNOUNCE_DELAY_SECONDS), or a little less. */
    private static final int TAKE_BACK_MS = 9000;

    private void onReleased(@androidx.annotation.Nullable Intent data) {
        b.panel.shut();
        String says = data == null ? null : data.getStringExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_SAYS);
        if (data != null && data.getBooleanExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_CARE, false)) {
            b.getRoot().postDelayed(() -> { if (!isFinishing()) in.mohammad.ramiz.confess.core.Care.tell(this); }, 900);
        }
        if (says != null) {                          // sealed, to a stranger, or only kept: this page doesn't change
            Note.ok(b.pager, says, Snackbar.LENGTH_LONG).setAnchorView(b.bottomBar.getRoot())
                    .setAction(R.string.letterbox_look, v -> Nav.letterBox(this)).show();
            return;
        }
        show(TAG_FEED, false);
        Fragment f = pages.fragment(TAG_FEED);
        if (f instanceof FeedFragment) ((FeedFragment) f).showNewConfession(
                data == null ? null : data.getStringExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_POST_ID));
        String id = data == null ? null : data.getStringExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_POST_ID);
        String words = data == null ? null : data.getStringExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_TEXT);
        if (id == null || words == null) {
            in.mohammad.ramiz.confess.ui.components.PaperToast.show(this, R.string.compose_released);
            return;
        }
        boolean allow = data.getBooleanExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_ALLOW, true);
        boolean spoken = data.getBooleanExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_VOICE, false);
        Runnable back = () -> takeBack(id, words, allow, spoken);
        if (f instanceof FeedFragment && ((FeedFragment) f).showOut(TAKE_BACK_MS, back)) return;     // under Everyone / Following
        Note.undo(b.pager, R.string.compose_released, R.string.take_back, TAKE_BACK_MS, back)
                .setAnchorView(b.bottomBar.getRoot()).show();
    }

    /** Not out there any more: gone from everywhere, and the words are a draft again. A recording is gone. */
    private void takeBack(@NonNull String id, @NonNull String words, boolean allow, boolean spoken) {
        new in.mohammad.ramiz.confess.data.repo.PostRepository().delete(id, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                in.mohammad.ramiz.confess.core.PostEvents.removed(id);
                Me who = SessionManager.get().cachedMe();
                String draft = in.mohammad.ramiz.confess.data.drafts.Drafts.get(HomeActivity.this).save(who == null ? null : who.id, null, words, allow);
                if (isFinishing() || isDestroyed()) return;
                Snackbar said = Note.ok(b.pager, spoken ? R.string.voice_taken_back : R.string.taken_back, Snackbar.LENGTH_LONG).setAnchorView(b.bottomBar.getRoot());
                if (draft != null) said.setAction(R.string.taken_back_open, v -> composer.launch(Nav.composeIntent(HomeActivity.this)
                        .putExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_DRAFT_ID, draft), Nav.composeAnimation(HomeActivity.this)));
                said.show();
            }
            @Override public void onError(ApiException e) {
                if (e.is(in.mohammad.ramiz.confess.data.api.ErrorCode.NOT_FOUND)) onSuccess(null);
                else if (!isFinishing() && !isDestroyed()) Note.bad(b.pager, e.userMessage(HomeActivity.this), Snackbar.LENGTH_LONG)
                        .setAnchorView(b.bottomBar.getRoot()).show();
            }
        });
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
        if (opening == null) open();
        NavBar.render(this, b.bottomBar, which, animate);   // TAG_* are NavBar's tab keys
    }

    private void setUpPager() {
        pages = new HomePages(this, NavBar.order(this));
        b.pager.setAdapter(pages);
        b.pager.setOffscreenPageLimit(4);                    // every page stays alive (scroll positions)
        View inner = b.pager.getChildAt(0);
        if (inner != null) inner.setOverScrollMode(View.OVER_SCROLL_NEVER);
        b.gate.attach(b.pager);
        b.gate.attachPanel(b.panel);
        b.panel.attach(new SidePanel.Host() {
            @Override public void turnTo(@NonNull String which) { show(which, false); }

            @Override public void compose(@Nullable String draftId) {
                Intent page = Nav.composeIntent(HomeActivity.this);
                if (draftId != null) page.putExtra(in.mohammad.ramiz.confess.ui.compose.ComposeActivity.EXTRA_DRAFT_ID, draftId);
                composer.launch(page, Nav.composeAnimation(HomeActivity.this));
            }
        }, b.page, b.gate, b.bottomBar.glass);
        int start = Math.max(0, pages.indexOf(tab));
        b.pager.setCurrentItem(start, false);

        // No page transformer: pages slide at full colour (a dimming one left pages stuck grey).

        b.pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageScrollStateChanged(int state) {
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    dragging = true;
                    if (opening == null) open();             // the light shows where they are going
                } else if (state == ViewPager2.SCROLL_STATE_IDLE) {
                    dragging = false;
                    applyDock(dockFor(tab), false);          // settle exactly…
                    // …then the light, once the settled bar is laid out (its tabs may have moved)
                    b.bottomBar.row.post(() -> NavBar.placeIndicator(b.bottomBar, tab, false));
                }
            }

            @Override
            public void onPageScrolled(int position, float offset, int px) {
                // The bar morphs floating ↔ docked in step (swipes and taps alike).
                String next = pages.keyAfter(position);
                float a = dockFor(pages.key(position)), z = next == null ? a : dockFor(next);
                applyDock(a + (z - a) * offset, false);
                if (!dragging) return;                       // a tap on the bar: render() slides the light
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

    // ── Closing while they read ───────────────────────────────────────────

    /** How far they have moved in one direction, in pixels (down is positive). */
    private int read;

    /**
     * A page of Home moved by {@code dy}, and is {@code y} away from its top (pixels). Down: the dock closes into
     * its seal. A little way up, or near the top: it's open again.
     */
    public static void reading(@Nullable android.app.Activity home, @NonNull String page, int dy, int y) {
        if (home instanceof HomeActivity) ((HomeActivity) home).reading(page, dy, y);
    }

    private void reading(@NonNull String page, int dy, int y) {
        if (b == null || !page.equals(tab) || opening != null || dy == 0) return;
        float dp = getResources().getDisplayMetrics().density;
        read = dy > 0 == read > 0 ? read + dy : dy;
        if (y < 30 * dp || read < -18 * dp) open();
        else if (read > 26 * dp && y > 60 * dp && mayClose()) NavBar.foldTo(b.bottomBar, true, true);
    }

    private void open() {
        read = 0;
        NavBar.foldTo(b.bottomBar, false, true);
    }

    /** Only the floating one, if they like it, and never when someone finds the tabs by touch (TalkBack). */
    private boolean mayClose() {
        if (dock != 0f || !NavBar.folds(this) || !in.mohammad.ramiz.confess.ui.util.Motion.enabled()) return false;
        android.view.accessibility.AccessibilityManager am = getSystemService(android.view.accessibility.AccessibilityManager.class);
        return am == null || !am.isTouchExplorationEnabled();
    }

    // ── Floating ↔ docked ─────────────────────────────────────────────────

    /** The navigation bar's height (gesture pill / buttons), from the last inset pass. */
    private int navInset;
    /** 0 = floating · 1 = docked edge to edge; in between while swiping onto / off Letty, Whispers. */
    private float dock = -1f;

    /** How docked the bar is on this page: the reader's choice, but always docked on Letty / Whispers. */
    private float dockFor(@Nullable String key) {
        if (!NavBar.floating(this)) return 1f;
        return key != null && NavBar.docksBar(key) ? 1f : 0f;
    }

    /** The bar follows the inset pass (navigation bar height); the shape follows {@link #dock}. */
    private void placeBar() {
        View bar = b.bottomBar.getRoot();
        bar.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                b.bottomBar.glass.outline(o);
            }
        });
        bar.setElevation(12 * getResources().getDisplayMetrics().density);
        b.bottomBar.glass.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> bar.invalidateOutline());
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bar, (v, insets) -> {
            navInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            applyDock(dock < 0 ? dockFor(tab) : dock, true);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(bar);
        // Floating ↔ docked changes the bar's width every frame of the morph, so every tab moves.
        // The light follows the selected tab on each of those layouts — also mid-way through a tapped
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
        int in = Math.round((8 + 6 * t) * r.getDisplayMetrics().density);
        row.setPadding(in, 0, in, Math.round(navInset * t));
        b.bottomBar.glass.setCornerRadius(r.getDimension(R.dimen.floating_bar_radius) * u);
        b.foot.setAlpha(.9f * u);
        bar.invalidateOutline();
    }

    /** The feed's top bar: Letty was tapped. */
    public void openPanel() {
        b.panel.open();
    }

    /** Another screen covers this one: the page is back in its place when you return. */
    @Override
    protected void onStop() {
        super.onStop();
        if (opening != null) opening.stop();
        if (!redrawing()) b.panel.shut();
    }

    /** Only being redrawn with another look (Super dark), not left. */
    private boolean redrawing() {
        return isChangingConfigurations() || in.mohammad.ramiz.confess.ui.base.ThemeSwitch.busy();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_TAB, tab);
        out.putBoolean(STATE_PANEL, redrawing() && b.panel.isOpen());
    }
}
