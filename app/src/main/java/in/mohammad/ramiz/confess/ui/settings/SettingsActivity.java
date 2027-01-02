package in.mohammad.ramiz.confess.ui.settings;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.gson.JsonObject;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.push.Push;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ActivitySettingsBinding;
import in.mohammad.ramiz.confess.ui.auth.GoogleAuth;
import in.mohammad.ramiz.confess.ui.avatar.AvatarStudioActivity;
import in.mohammad.ramiz.confess.ui.avatar.ConmojiActivity;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.base.Router;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.dm.WhispersPage;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Settings: a room at night ({@link RoomView}) with the pages over it ({@link RoomPage}). It's one screen, so that one
 * can walk up to the lamp, the door or the bell and back again:
 *
 *   {@link MainPage}      me, every row with how it's set, sign out, delete my account
 *   {@link LookPage}      the lamp and the paper      {@link BarPage}        the phone
 *   {@link LockPage}      the door                    {@link WhispersPage}   the candle
 *   {@link BellPage}      the bell                    {@link HelpPage}       Letty
 *   {@link BookPage}      the books on the shelf      {@link LanguagePage}   the window
 *   {@link PicturePage}   my picture on the wall    {@link DevicesPage}    the key rack
 *   {@link FriendsPage}   photos on a string        {@link BlockedPage}    the sign on the door
 *   {@link PasswordPage}  three bolts on the door
 *
 * Other screens, pushes and links open one page straight away: AppearanceActivity, SecurityActivity,
 * NotificationSettingsActivity, NavBarSettingsActivity, MessageSettingsActivity, LanguageActivity, EditProfileActivity,
 * DevicesActivity, CloseFriendsActivity, BlockedActivity and PasswordActivity are this screen, starting there ({@link #opensAt}); Back leaves it. SettingsFind looks for a setting by its name.
 */
public class SettingsActivity extends BaseActivity {

    /** The Confess website: privacy policy, guidelines, child safety, delete account. */
    public static final String WEBSITE_URL = "https://www.confessapp.in/";

    private static final String STATE_PAGE = "room_page", STATE_SCROLL = "room_scroll";
    /** The room is gone when the rows are scrolled this far; how high the title's line is. */
    private static final float GONE = 170, BAR = 48;
    private static final long LEAVES = 140;

    private ActivitySettingsBinding b;
    private final RoomPage[] pages = new RoomPage[RoomView.PAGES];
    private final UserRepository users = new UserRepository();
    @Nullable private Me me;
    @Nullable private SettingsFind find;
    private final RoomThings things = RoomThings.mine();
    private int now, top, foot, keys;
    /** The page one came from, when that wasn't the first one (Lock and privacy to the key rack). -1 = none. */
    private int before = -1;
    /** The room has made this much space for a page that keeps it in view, on a small phone with the keyboard open. */
    private int lifted;
    private float dp;
    private boolean ready, resumed;

    /** Asked for by the bell's page; they have to be known before the screen starts. */
    final ActivityResultLauncher<Intent> phoneSound = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            r -> ((BellPage) page(RoomView.BELL)).phonePicked(r));
    final ActivityResultLauncher<String[]> soundFile = registerForActivityResult(new ActivityResultContracts.OpenDocument(),
            f -> ((BellPage) page(RoomView.BELL)).filePicked(f));
    /** A face made in the avatar studio, or from a photo. */
    final ActivityResultLauncher<Intent> studio = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            r -> made(r, AvatarStudioActivity.EXTRA_SPEC));
    final ActivityResultLauncher<Intent> conmoji = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
            r -> made(r, ConmojiActivity.EXTRA_SPEC));

    private void made(@NonNull ActivityResult r, @NonNull String key) {
        String face = r.getResultCode() != RESULT_OK || r.getData() == null ? null : r.getData().getStringExtra(key);
        if (AvatarSpec.isSpec(face)) ((PicturePage) page(RoomView.PICTURE)).made(face);
    }

    private final OnBackPressedCallback inside = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (find != null && find.isOpen()) find.close();
            else if (page(now).holds()) page(now).askToLeave(SettingsActivity.this::leave);
            else leave();
        }
    };

    /** To the page it started with, or away. */
    void leave() {
        int to = before >= 0 ? before : opensAt();
        if (now != to) go(to);
        else finish();
    }

    /** The page it starts with, and leaves from. */
    protected int opensAt() {
        return RoomView.MAIN;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        dp = getResources().getDisplayMetrics().density;
        getOnBackPressedDispatcher().addCallback(this, inside);
        // Rows of every page have the same names inside; each page fills itself
        b.pages.setSaveFromParentEnabled(false);
        b.front.setSaveFromParentEnabled(false);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.find.setOnClickListener(v -> {
            if (find == null) find = new SettingsFind(this, b.root);
            find.open();
        });
        ViewCompat.setOnApplyWindowInsetsListener(b.root, (v, all) -> {
            Insets bars = all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            if (top != bars.top || foot != bars.bottom) {
                top = bars.top;
                foot = bars.bottom;
                place();
            }
            int tall = all.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            if (keys != tall) {
                keys = tall;
                if (ready) page(now).keyboard(tall);
            }
            return all;
        });
        b.root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(this::place);
        });

        now = state == null ? opensAt() : state.getInt(STATE_PAGE, opensAt());
        me = SessionManager.get().cachedMe();
        boolean dark = ThemeTokens.superDark();
        b.room.setDark(dark, false);
        b.room.setTone(in.mohammad.ramiz.confess.ui.components.PaperTone.get(this) / 100f);
        if (me != null) {
            b.room.setFace(me.avatar);
            b.room.setLocked(me.hasPassword, false);
            b.room.setQuiet(!me.pushEnabled, false);
        }
        for (int what = 0; what < 3; what++) hang(what, false);
        RoomPage first = page(now);
        if (state != null) first.again(state);
        b.room.go(now, false);
        first.showFront(true, false);
        first.opened();
        b.title.setText(first.name());
        search(now, false);
        ready = true;
        backs();
        // The room is dark when one comes in; then the lamp goes on and the rows come up
        if (state == null && Motion.enabled()) {
            boolean lamp = now == RoomView.MAIN && !dark;
            boolean far = now == RoomView.PICTURE;                 // the last steps to the picture are walked
            if (lamp) b.room.setLamp(false, false);
            if (far) b.room.near(now);
            OneShotPreDrawListener.add(b.root, () -> {
                if (far) b.room.go(now, true);
                first.enter(true, LEAVES);
                if (lamp) b.room.postDelayed(() -> b.room.setLamp(true, true), 380);
            });
        } else {
            first.enter(false, 0);
        }
        if (now == RoomView.MAIN) {
            AppLanguage.lookUp(this);
            b.root.postDelayed(ahead, 1300);
        }
        if (state != null) {
            int y = state.getInt(STATE_SCROLL, 0);
            first.scroll.post(() -> first.scroll.scrollTo(0, y));
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_PAGE, now);
        out.putInt(STATE_SCROLL, page(now).scroll.getScrollY());
        page(now).keep(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        for (RoomPage p : pages) if (p != null) p.onResume();
        refresh();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    /** My account again from the server: a password set on the next screen, a switch turned on another phone. */
    public void refresh() {
        users.me(new ApiCallback<Me>() {
            @Override public void onSuccess(Me m) {
                if (!isDestroyed()) show(m);
            }

            @Override public void onError(ApiException e) { }
        });
    }

    /** The password lock is on from now on; the server is asked as well. */
    void locked() {
        if (me != null) {
            me.hasPassword = true;
            SessionManager.get().cacheMe(me);
            show(me);
        }
        refresh();
    }

    /** Every page and the room show this. */
    void show(@NonNull Me m) {
        me = m;
        b.room.setFace(m.avatar);
        b.room.setLocked(m.hasPassword, resumed);
        b.room.setQuiet(!m.pushEnabled, resumed);
        for (RoomPage p : pages) if (p != null) p.render(m);
    }

    @NonNull
    public RoomView room() {
        return b.room;
    }

    /** Where a word said to the person appears (Note). */
    @NonNull
    public View root() {
        return b.root;
    }

    void applySecure() {
        applySecureFlag();
    }

    // ── From page to page ────────────────────────────────────────────────────

    /** The page that's shown. */
    public int at() {
        return now;
    }

    /** Pages are made when they're first needed. */
    @NonNull
    private RoomPage page(int id) {
        RoomPage p = pages[id];
        if (p != null) return p;
        switch (id) {
            case RoomView.LOOK: p = new LookPage(this); break;
            case RoomView.LOCK: p = new LockPage(this); break;
            case RoomView.BELL: p = new BellPage(this); break;
            case RoomView.BAR: p = new BarPage(this); break;
            case RoomView.WHISPERS: p = new WhispersPage(this); break;
            case RoomView.HELP: p = new HelpPage(this); break;
            case RoomView.BOOK: p = new BookPage(this); break;
            case RoomView.LANGUAGE: p = new LanguagePage(this); break;
            case RoomView.PICTURE: p = new PicturePage(this); break;
            case RoomView.DEVICES: p = new DevicesPage(this); break;
            case RoomView.FRIENDS: p = new FriendsPage(this); break;
            case RoomView.BLOCKED: p = new BlockedPage(this); break;
            case RoomView.PASSWORD: p = new PasswordPage(this); break;
            default: p = new MainPage(this);
        }
        pages[id] = p;
        p.scroll.setVisibility(View.INVISIBLE);
        b.pages.addView(p.scroll, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View front = p.front();
        if (front != null) {
            front.setVisibility(View.INVISIBLE);
            b.front.addView(front);
        }
        View over = p.over();
        if (over != null) b.pages.addView(over);
        RoomPage made = p;
        p.scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> {
            if (now == made.id && made.front() == null && made.stays() == 0) fade(y, false);
            made.scrolled(y);
        });
        if (me != null) p.render(me);
        if (resumed) p.onResume();
        place();
        return p;
    }

    /**
     * The other pages are made while nothing else happens, one at a time, so that a tap only has to walk. Not the
     * whispers: opening them makes this phone's keys.
     */
    private final Runnable ahead = new Runnable() {
        @Override public void run() {
            if (isDestroyed() || !resumed) return;
            for (int id : new int[]{RoomView.LOOK, RoomView.LOCK, RoomView.BELL, RoomView.BAR, RoomView.HELP, RoomView.BOOK, RoomView.LANGUAGE,
                    RoomView.PICTURE, RoomView.DEVICES, RoomView.FRIENDS, RoomView.BLOCKED}) {
                if (pages[id] != null) continue;
                page(id);
                b.root.postDelayed(this, 200);
                return;
            }
        }
    };

    /** Walk to a page: its thing comes close, its rows come up. */
    public void go(int to) {
        if (!ready || to == now) return;
        RoomPage from = page(now), next = page(to);
        now = to;
        before = -1;
        from.leave(true);
        from.showFront(false, true);
        if (to != RoomView.MAIN) next.scroll.scrollTo(0, 0);
        else next.onResume();                                      // how things are set now
        next.opened();
        b.room.go(to, true);
        next.enter(true, LEAVES);
        next.showFront(true, true);
        fade(next.front() == null && next.stays() == 0 ? next.scroll.getScrollY() : 0, true);
        if (lifted != 0) {
            lifted = 0;
            b.room.setTranslationY(0f);
            place();
        }
        title(next.name());
        search(to, true);
        backs();
        ViewCompat.setAccessibilityPaneTitle(next.scroll, getString(next.name()));
    }

    /** Walk to a page from another one; Back returns there. */
    void visit(int to) {
        int here = now;
        go(to);
        before = here;
    }

    // ── Phones, close friends, blocked people ────────────────────────────────

    @NonNull
    RoomThings things() {
        return things;
    }

    /** Ask the server again. {@code failed} hears why it didn't work; null = nobody waits for it. */
    void ask(int what, @Nullable java.util.function.Consumer<ApiException> failed) {
        things.load(what, () -> {
            if (!isDestroyed()) changed(what);
        }, e -> {
            if (!isDestroyed() && failed != null) failed.accept(e);
        });
    }

    /** They're known, or they have changed: the room and the pages show it. */
    void changed(int what) {
        hang(what, true);
        for (RoomPage p : pages) if (p != null) p.came(what);
    }

    private void hang(int what, boolean animate) {
        if (what == RoomThings.DEVICES && things.devices != null) b.room.setKeys(things.keys(), animate);
        if (what == RoomThings.FRIENDS && things.friends != null) b.room.setFriends(things.friends, animate);
        if (what == RoomThings.BLOCKED && things.blocked != null) b.room.setOutside(things.blocked.size(), things.blockedNext != null, animate);
    }

    /** Found by its name. */
    void point(int page, @StringRes int name) {
        RoomPage p = page(page);
        p.scroll.postDelayed(() -> {
            if (now == page) p.point(name);
        }, Motion.enabled() ? 240 : 0);
    }

    /** A language found by its name (the search on the Language page). */
    void language(@NonNull String tag) {
        ((LanguagePage) page(RoomView.LANGUAGE)).found(tag);
    }

    /** Back closes the search, then goes back to where this screen started, then leaves. */
    void backs() {
        inside.setEnabled(find != null && find.isOpen() || now != opensAt() || page(now).holds());
    }

    private void title(@StringRes int name) {
        b.title.animate().cancel();
        b.titleWas.animate().cancel();
        b.titleWas.setText(b.title.getText());
        b.title.setText(name);
        if (!Motion.enabled()) {
            b.titleWas.setAlpha(0f);
            b.title.setAlpha(1f);
            b.title.setTranslationX(0f);
            return;
        }
        b.titleWas.setAlpha(1f);
        b.titleWas.animate().alpha(0f).setDuration(200).start();
        b.title.setAlpha(0f);
        b.title.setTranslationX(14 * dp);
        b.title.animate().alpha(1f).translationX(0f).setStartDelay(120).setDuration(400).setInterpolator(Motion.ARRIVE).start();
    }

    /** One can look for a setting on the first page, and for a language on its page. */
    private static boolean searched(int page) {
        return page == RoomView.MAIN || page == RoomView.LANGUAGE;
    }

    private void search(int page, boolean animate) {
        boolean there = searched(page);
        if (there) b.find.setContentDescription(getString(page == RoomView.LANGUAGE ? R.string.room_lang_find : R.string.room_find_cd));
        b.find.animate().cancel();
        b.find.setEnabled(there);
        if (!animate || !Motion.enabled()) {
            b.find.setAlpha(there ? 1f : 0f);
            b.find.setVisibility(there ? View.VISIBLE : View.INVISIBLE);
            return;
        }
        b.find.setVisibility(View.VISIBLE);
        b.find.animate().alpha(there ? 1f : 0f).setDuration(200).withEndAction(() -> {
            if (!searched(now)) b.find.setVisibility(View.INVISIBLE);
        }).start();
    }

    /** The room goes as the rows are scrolled over it. */
    private void fade(int scrolled, boolean animate) {
        float to = 1f - Math.min(1f, scrolled / (GONE * dp));
        b.room.animate().cancel();
        if (animate && Motion.enabled() && b.room.getAlpha() != to) {
            b.room.setVisibility(View.VISIBLE);
            b.room.animate().alpha(to).setDuration(300).withEndAction(() -> b.room.setVisibility(b.room.getAlpha() > 0f ? View.VISIBLE : View.INVISIBLE)).start();
            return;
        }
        b.room.setAlpha(to);
        b.room.setVisibility(to > 0f ? View.VISIBLE : View.INVISIBLE);    // the flame rests while nobody sees it
    }

    /**
     * Everything has its place under the title: the rows start where the desk ends; a page that keeps something in
     * view starts under that. Again when the phone's bars or the width change.
     */
    private void place() {
        int w = b.root.getWidth() > 0 ? b.root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        float u = Math.min(w / RoomView.WIDE, dp * 1.25f);
        int bar = top + Math.round(BAR * dp), drop = Math.max(0, bar - Math.round(92 * u));
        pad(b.topBar, top);
        b.room.setDrop(drop);
        for (RoomPage p : pages) {
            if (p == null) continue;
            View front = p.front();
            int start = bar + Math.round((front == null ? -4 : 12 + p.frontTall()) * dp);
            int first = front == null ? drop + Math.round(p.roomTall() * u) : start + Math.round(26 * dp);
            if (p.stays() > 0) {
                start = drop + Math.round(p.stays() * u) - (p.id == now ? lifted : 0);
                first = start + Math.round(14 * u);
            }
            margin(p.scroll, start);
            p.space.getLayoutParams().height = Math.max(Math.round((p.stays() > 0 ? 12 : 22) * dp), first - start);
            p.space.requestLayout();
            p.column.setPadding(p.column.getPaddingLeft(), 0, p.column.getPaddingRight(), foot + Math.round(34 * dp));
            p.placeFront(bar, start);
            p.placeOver(foot);
        }
        MainPage main = (MainPage) pages[RoomView.MAIN];
        if (main == null) return;
        if (b.room.isLaidOut()) main.place(b.room, bar - Math.round(4 * dp));
        else b.room.post(() -> main.place(b.room, bar - Math.round(4 * dp)));
    }

    /**
     * The keyboard is open over a page that keeps the room in view: {@code need} pixels have to be free between the two.
     * When they aren't, the room goes up behind the title.
     */
    void lift(int keys, int need) {
        RoomPage p = page(now);
        if (p.stays() == 0) return;
        int w = b.root.getWidth(), bar = top + Math.round(BAR * dp);
        float u = Math.min(w / RoomView.WIDE, dp * 1.25f);
        int start = Math.max(0, bar - Math.round(92 * u)) + Math.round(p.stays() * u);
        int to = keys == 0 ? 0 : Math.max(0, Math.min(start - bar, need - (b.root.getHeight() - keys - start)));
        if (to == lifted) return;
        int by = to - lifted;
        lifted = to;
        place();
        if (Motion.enabled()) {
            p.scroll.setTranslationY(by);
            p.scroll.animate().translationY(0f).setDuration(220).setInterpolator(Motion.ARRIVE).start();
        }
        b.room.animate().cancel();
        float seen = 1f - Math.min(1f, to / (120 * dp));
        b.room.setVisibility(View.VISIBLE);
        if (Motion.enabled()) b.room.animate().translationY(-to).alpha(seen).setDuration(220).setInterpolator(Motion.ARRIVE).withEndAction(null).start();
        else {
            b.room.setTranslationY(-to);
            b.room.setAlpha(seen);
        }
    }

    /** Set a password, or change it: at the door. */
    void password(boolean change) {
        ((PasswordPage) page(RoomView.PASSWORD)).start(change);
        visit(RoomView.PASSWORD);
    }

    private static void pad(@NonNull View v, int above) {
        if (v.getPaddingTop() != above) v.setPaddingRelative(v.getPaddingStart(), above, v.getPaddingEnd(), v.getPaddingBottom());
    }

    private static void margin(@NonNull View v, int above) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        if (lp.topMargin == above) return;
        lp.topMargin = above;
        v.setLayoutParams(lp);
    }

    // ── My account ───────────────────────────────────────────────────────────

    void confirmSignOut() {
        ConfessDialog.with(this)
                .icon(R.drawable.ic_log_out)
                .title(R.string.signout_title)
                .body(R.string.signout_body)
                .danger()
                .primary(R.string.signout_confirm, d -> {
                    d.dismiss();
                    Push.signOut(this);
                    Router.toWelcome(this);
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    /** Type your alias, then hold. */
    void confirmDelete() {
        if (me == null) return;
        String alias = me.alias, userId = me.id;
        ConfessDialog.with(this)
                .title(R.string.delete_account_title)
                .body(getString(R.string.settings_delete_body) + "\n\n" + getString(R.string.delete_account_body, alias))
                .input(R.string.delete_account_hint, null, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0)
                .needs(t -> {
                    String typed = t.trim();
                    if (typed.startsWith("@")) typed = typed.substring(1);
                    return typed.equalsIgnoreCase(alias);
                })
                .hold()
                .primary(R.string.pop_hold_delete, d -> {
                    d.busy(true);
                    users.deleteAccount(new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject data) {
                            Drafts.get(SettingsActivity.this).clearAll(userId);
                            in.mohammad.ramiz.confess.data.drafts.KeptLetters.get(SettingsActivity.this).clearAll(userId);
                            GoogleAuth.signOut(SettingsActivity.this);
                            d.done(() -> {
                                Say.ok(SettingsActivity.this, R.string.delete_account_done);
                                Router.toWelcome(SettingsActivity.this);
                            });
                        }

                        @Override public void onError(ApiException e) {
                            d.error(e.userMessage(SettingsActivity.this));
                        }
                    });
                })
                .secondary(R.string.pop_keep_account, null)
                .show();
    }

    /** A page of the Confess website in the browser. */
    void openWeb(@NonNull String path) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(WEBSITE_URL + path)));
        } catch (android.content.ActivityNotFoundException e) {
            Say.ok(this, WEBSITE_URL + path);
        }
    }
}
