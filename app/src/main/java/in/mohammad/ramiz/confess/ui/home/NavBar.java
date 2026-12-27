package in.mohammad.ramiz.confess.ui.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.ViewBottomBarBinding;

/**
 * The home bottom bar, the reader's way (Settings → Appearance → Bottom bar):
 *
 *   order       — the four tabs in any order; two sit left of the seal, two right (the seal,
 *                 the button one writes with, never moves)
 *   labels      — names under the icons: always · only under the selected tab · never
 *   animations  — the selected tab's icon draws itself in (avd_tab_*), fills with light and hops; off when
 *                 the reader turns it off or the phone has animations off
 *
 *   light       — a small lamp on the edge over the selected tab ({@link DockLight}); follows the finger while
 *                 swiping pages, and goes behind the seal, which glows meanwhile
 *   folding     — reading down closes the bar into the seal ({@link #fold}); the reader can keep it open
 *   style       — floating or docked to the bottom edge
 *   material    — frosted glass (with an opacity slider) or solid
 *
 * Used by Home (floating over the pages) and by the live preview in Appearance (same view_bottom_bar layout).
 */
public final class NavBar {

    /**
     * Every tab is a swipeable Home page (Whispers and Letty too).
     * The bar holds four tabs: Feed and Me always, plus two of Messages · Books · Letty, which the
     * reader picks (Settings → Bottom bar). Books not in the bar → a Books button beside the feed's
     * Everyone / Following toggle instead.
     */
    public static final String FEED = "feed", MESSAGES = "messages", BOOKS = "books", ME = "me", LETTY = "letty";
    /** The old key: an order saved before Messages had the slot still reads correctly. */
    private static final String OLD_SEARCH = "search";
    /** Every tab there is (a view for each in view_bottom_bar), in a stable order for painting. */
    public static final List<String> ALL_TABS = Collections.unmodifiableList(Arrays.asList(FEED, MESSAGES, BOOKS, LETTY, ME));
    /** The bar before Letty: still the default in builds without Letty. */
    public static final List<String> DEFAULT_ORDER = Collections.unmodifiableList(Arrays.asList(FEED, MESSAGES, BOOKS, ME));
    /** With Letty: she takes Whispers' slot and Whispers takes Books' (Books moves beside Everyone / Following). */
    public static final List<String> LETTY_ORDER = Collections.unmodifiableList(Arrays.asList(FEED, LETTY, MESSAGES, ME));
    public static final int SLOTS = 4;

    public static final int LABELS_ALWAYS = 0, LABELS_SELECTED = 1, LABELS_NEVER = 2;
    /** Where the bar sits: floating over the pages, or docked edge to edge at the bottom. */
    public static final int STYLE_FLOATING = 0, STYLE_ATTACHED = 1;
    /** What it's made of: frosted glass (pages blur through) or a solid surface. */
    public static final int MATERIAL_GLASS = 0, MATERIAL_SOLID = 1;
    /** Glass tint opacity in %, the reader's slider (Clear … Dense). */
    public static final int GLASS_MIN = 20, GLASS_MAX = 90, GLASS_DEFAULT = 90;

    private static final String PREFS = "nav_bar";

    private NavBar() { }

    // ── The reader's choices ──────────────────────────────────────────────

    /**
     * Letty is always a tab option: in builds without the real Letty her page says
     * "Confess's own AI · Coming soon" ({@link #lettyReal()}).
     */
    public static boolean lettyAvailable() {
        return true;
    }

    /**
     * The real on-device Letty: internal debug builds with LETTY_BETA. Release builds always get the
     * coming-soon page, even if LETTY_BETA was left on when building them.
     */
    public static boolean lettyReal() {
        return in.mohammad.ramiz.confess.BuildConfig.LETTY_BETA && in.mohammad.ramiz.confess.BuildConfig.DEBUG;
    }

    /** Chat-like pages (Letty, Whispers): Home docks the bar while they're on screen. */
    public static boolean docksBar(@NonNull String tab) {
        return LETTY.equals(tab) || MESSAGES.equals(tab);
    }

    /** The tabs this build can put in the bar. */
    @NonNull
    public static List<String> available() {
        List<String> out = new ArrayList<>(ALL_TABS);
        if (!lettyAvailable()) out.remove(LETTY);
        return out;
    }

    /** The out-of-the-box bar for this build. */
    @NonNull
    public static List<String> defaultOrder() {
        return new ArrayList<>(lettyAvailable() ? LETTY_ORDER : DEFAULT_ORDER);
    }

    /** Four different tabs this build has, with Feed and Me among them. */
    public static boolean valid(@Nullable List<String> order) {
        if (order == null || order.size() != SLOTS) return false;
        if (!order.contains(FEED) || !order.contains(ME)) return false;
        List<String> ok = available();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (String k : order) if (!ok.contains(k) || !seen.add(k)) return false;
        return true;
    }

    /** Always four valid tabs; anything odd saved falls back to this build's default. */
    @NonNull
    public static List<String> order(@NonNull Context c) {
        String raw = prefs(c).getString("order", null);
        if (raw == null) {
            // Never arranged by the reader: a live theme may set the order (data/theme).
            in.mohammad.ramiz.confess.data.theme.Appearance a = in.mohammad.ramiz.confess.data.theme.ThemeTokens.current();
            List<String> themed = a == null ? null : a.bottomBar();
            if (valid(themed)) return new ArrayList<>(themed);
            return defaultOrder();
        }
        List<String> list = new ArrayList<>(Arrays.asList(raw.split(",")));
        int old = list.indexOf(OLD_SEARCH);
        if (old >= 0) list.set(old, MESSAGES);                // Messages sits where Search was
        return valid(list) ? list : defaultOrder();
    }

    public static void setOrder(@NonNull Context c, @NonNull List<String> order) {
        if (!valid(order)) return;
        prefs(c).edit().putString("order", String.join(",", order)).apply();
    }

    /** Is this tab in the reader's bar (e.g. Books → no button beside Everyone / Following). */
    public static boolean inBar(@NonNull Context c, @NonNull String tab) {
        return order(c).contains(tab);
    }

    public static int labels(@NonNull Context c) {
        int m = prefs(c).getInt("labels", LABELS_ALWAYS);
        return m == LABELS_SELECTED || m == LABELS_NEVER ? m : LABELS_ALWAYS;
    }

    public static void setLabels(@NonNull Context c, int mode) {
        prefs(c).edit().putInt("labels", mode).apply();
    }

    /** The reader's switch (on by default). */
    public static boolean animationsOn(@NonNull Context c) {
        return prefs(c).getBoolean("animate", true);
    }

    public static void setAnimationsOn(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean("animate", on).apply();
    }

    public static int style(@NonNull Context c) {
        return prefs(c).getInt("style", STYLE_FLOATING) == STYLE_ATTACHED ? STYLE_ATTACHED : STYLE_FLOATING;
    }

    public static void setStyle(@NonNull Context c, int style) {
        prefs(c).edit().putInt("style", style).apply();
    }

    public static boolean floating(@NonNull Context c) {
        return style(c) == STYLE_FLOATING;
    }

    public static int material(@NonNull Context c) {
        return prefs(c).getInt("material", MATERIAL_GLASS) == MATERIAL_SOLID ? MATERIAL_SOLID : MATERIAL_GLASS;
    }

    public static void setMaterial(@NonNull Context c, int material) {
        prefs(c).edit().putInt("material", material).apply();
    }

    /** Within GLASS_MIN … GLASS_MAX. */
    public static int glassOpacity(@NonNull Context c) {
        int v = prefs(c).getInt("glass_opacity", GLASS_DEFAULT);
        return Math.max(GLASS_MIN, Math.min(GLASS_MAX, v));
    }

    public static void setGlassOpacity(@NonNull Context c, int percent) {
        prefs(c).edit().putInt("glass_opacity", Math.max(GLASS_MIN, Math.min(GLASS_MAX, percent))).apply();
    }

    /** Reading down closes the floating bar into the seal (on by default). */
    public static boolean folds(@NonNull Context c) {
        return prefs(c).getBoolean("fold", true);
    }

    public static void setFolds(@NonNull Context c, boolean on) {
        prefs(c).edit().putBoolean("fold", on).apply();
    }

    /**
     * The reader's look on a bar: floating or docked shape, glass or solid, glass opacity. Placement
     * (margins, height under the navigation bar) is the host's job (HomeActivity / the preview).
     */
    public static void applyLook(@NonNull Context c, @NonNull ViewBottomBarBinding b) {
        boolean glass = material(c) == MATERIAL_GLASS;
        b.glass.setCornerRadius(floating(c) ? c.getResources().getDimension(R.dimen.floating_bar_radius) : 0f);
        b.glass.setFrosted(glass);
        b.glass.setTintAlpha(glass ? glassOpacity(c) / 100f : 1f);
        // Super dark: the wax is the brightest thing on the page, so it goes down with the rest
        b.compose.setColorFilter(in.mohammad.ramiz.confess.data.theme.SuperDark.on(c)
                ? new android.graphics.LightingColorFilter(0xFFB3B3B3, 0) : null);
    }

    private static boolean onHome(@NonNull Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof HomeActivity) return true;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return false;
    }

    /** Room a Home list keeps free at the bottom (above the navigation bar) for the bar. */
    public static int clearance(@NonNull Context c) {
        return floating(c) ? c.getResources().getDimensionPixelSize(R.dimen.floating_bar_clearance) : dockedClearance(c);
    }

    /** The same, under a docked bar (always so on the Letty / Whispers pages). */
    public static int dockedClearance(@NonNull Context c) {
        float dp = c.getResources().getDisplayMetrics().density;
        return c.getResources().getDimensionPixelSize(R.dimen.floating_bar_height) + Math.round(4 * dp);
    }

    /** Should icons animate right now: the reader's switch and the phone's animation setting. */
    public static boolean animate(@NonNull Context c) {
        return animationsOn(c) && ValueAnimator.areAnimatorsEnabled();
    }

    // ── Per tab ───────────────────────────────────────────────────────────

    @DrawableRes
    public static int icon(@NonNull String tab) {
        switch (tab) {
            case MESSAGES: return R.drawable.ic_chats;
            case BOOKS: return R.drawable.ic_book;
            case LETTY: return R.drawable.ic_letty;
            case ME: return R.drawable.ic_user;
            default: return R.drawable.ic_letters;
        }
    }

    /** The same sign, filled with a little light: its page is open. */
    @DrawableRes
    private static int lit(@NonNull String tab) {
        switch (tab) {
            case MESSAGES: return R.drawable.ic_lit_chats;
            case BOOKS: return R.drawable.ic_lit_book;
            case LETTY: return R.drawable.ic_lit_letty;
            case ME: return R.drawable.ic_lit_user;
            default: return R.drawable.ic_lit_letters;
        }
    }

    /** 0 = no drawn-in animation for this tab (Letty): it only hops. */
    @DrawableRes
    private static int animated(@NonNull String tab) {
        switch (tab) {
            case LETTY: return 0;
            case MESSAGES: return R.drawable.avd_tab_messages;
            case BOOKS: return R.drawable.avd_tab_books;
            case ME: return R.drawable.avd_tab_me;
            default: return R.drawable.avd_tab_feed;
        }
    }

    @StringRes
    public static int name(@NonNull String tab) {
        switch (tab) {
            case LETTY: return R.string.tab_letty;
            case MESSAGES: return R.string.tab_messages;
            case BOOKS: return R.string.tab_books;
            case ME: return R.string.tab_me;
            default: return R.string.tab_feed;
        }
    }

    @NonNull
    public static View tab(@NonNull ViewBottomBarBinding b, @NonNull String tab) {
        switch (tab) {
            case LETTY: return b.tabLetty;
            case MESSAGES: return b.tabMessages;
            case BOOKS: return b.tabBooks;
            case ME: return b.tabMe;
            default: return b.tabFeed;
        }
    }

    @NonNull
    private static ImageView iconView(@NonNull ViewBottomBarBinding b, @NonNull String tab) {
        switch (tab) {
            case LETTY: return b.iconLetty;
            case MESSAGES: return b.iconMessages;
            case BOOKS: return b.iconBooks;
            case ME: return b.iconMe;
            default: return b.iconFeed;
        }
    }

    @NonNull
    private static TextView labelView(@NonNull ViewBottomBarBinding b, @NonNull String tab) {
        switch (tab) {
            case LETTY: return b.labelLetty;
            case MESSAGES: return b.labelMessages;
            case BOOKS: return b.labelBooks;
            case ME: return b.labelMe;
            default: return b.labelFeed;
        }
    }

    // ── Painting the bar ──────────────────────────────────────────────────

    /** Lay the tabs out in this order: two, the seal, two. */
    public static void arrange(@NonNull ViewBottomBarBinding b, @NonNull List<String> order) {
        ViewGroup bar = b.row;
        View[] slots = {tab(b, order.get(0)), tab(b, order.get(1)), b.composeSlot, tab(b, order.get(2)), tab(b, order.get(3))};
        boolean same = bar.getChildCount() == slots.length;
        for (int i = 0; same && i < slots.length; i++) same = bar.getChildAt(i) == slots[i];
        if (same) return;
        bar.removeAllViews();
        for (View v : slots) bar.addView(v);              // each keeps its own layout params
    }

    /**
     * Colours, labels and selected state for {@code selected} (null = none). {@code animate}: this is a tab
     * change the reader just made.
     */
    public static void render(@NonNull Context c, @NonNull ViewBottomBarBinding b, @Nullable String selected, boolean animate) {
        boolean motion = animate && animate(c);
        int labels = labels(c);
        if (motion && labels == LABELS_SELECTED) {
            TransitionManager.beginDelayedTransition(b.row, new AutoTransition().setDuration(180));
        }
        int on = ContextCompat.getColor(c, R.color.dock_on), onName = ContextCompat.getColor(c, R.color.dock_on_name);
        int off = ContextCompat.getColor(c, R.color.dock_off);
        face(b);
        for (String key : ALL_TABS) {
            boolean sel = key.equals(selected);
            ImageView icon = iconView(b, key);
            TextView label = labelView(b, key);
            icon.setColorFilter(sel ? on : off);
            label.setTextColor(sel ? onName : off);
            tab(b, key).setSelected(sel);
            label.setVisibility(labels == LABELS_ALWAYS || (labels == LABELS_SELECTED && sel) ? View.VISIBLE : View.GONE);
            still(icon);
            if (sel && motion) {
                play(c, icon, key);
            } else {
                icon.setImageResource(sel ? lit(key) : icon(key));
            }
        }
        placeIndicator(b, selected, motion);
    }

    /** Me is my own face, as soon as it's known. */
    private static void face(@NonNull ViewBottomBarBinding b) {
        in.mohammad.ramiz.confess.data.model.Me me = in.mohammad.ramiz.confess.data.session.SessionManager.get().cachedMe();
        String mine = me == null ? null : me.avatar;
        boolean known = mine != null && !mine.isEmpty();
        b.iconMe.setVisibility(known ? View.INVISIBLE : View.VISIBLE);
        b.faceMe.setVisibility(known ? View.VISIBLE : View.GONE);
        b.ringMe.setVisibility(known ? View.VISIBLE : View.GONE);
        if (known && !mine.equals(b.faceMe.value())) b.faceMe.setAvatar(mine);
    }

    /** How many whispers and requests are waiting, on its tab. */
    public static void waiting(@NonNull ViewBottomBarBinding b, int n) {
        b.messagesCount.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        b.messagesCount.setText(n > 99 ? "99+" : String.valueOf(n));
        androidx.core.view.ViewCompat.setStateDescription(b.tabMessages,
                n > 0 ? b.tabMessages.getContext().getString(R.string.dock_waiting, n) : null);
    }

    // ── The light over the selected tab ───────────────────────────────────

    private static final android.view.animation.Interpolator MOVE = new android.view.animation.PathInterpolator(.4f, 0f, .2f, 1f);

    /** Put the light over {@code key} (null = out), sliding there when {@code animate}. */
    public static void placeIndicator(@NonNull ViewBottomBarBinding b, @Nullable String key, boolean animate) {
        DockLight light = b.light;
        if (key == null) {
            light.animate().cancel();
            light.setVisibility(View.INVISIBLE);
            b.glow.setAlpha(b.light.landing);
            return;
        }
        View t = tab(b, key);
        if (t.getWidth() == 0) {                             // not laid out yet: once it is
            t.post(() -> { if (t.getWidth() > 0) placeIndicator(b, key, false); });
            return;
        }
        fitLabels(b);
        float x = lightX(b, t);
        light.animate().cancel();
        boolean wasOut = light.getVisibility() != View.VISIBLE;
        light.setVisibility(View.VISIBLE);
        if (animate && !wasOut) {
            light.animate().translationX(x).setDuration(420).setInterpolator(MOVE)
                    .setUpdateListener(a -> shine(b)).start();
        } else {
            light.setTranslationX(x);
            shine(b);
        }
    }

    /** While swiping between pages: the light is {@code offset} (0…1) of the way from {@code from}'s tab to {@code to}'s. */
    public static void slideIndicator(@NonNull ViewBottomBarBinding b, @NonNull String from,
                                      @Nullable String to, float offset) {
        View a = tab(b, from);
        if (a.getWidth() == 0) return;
        float x = lightX(b, a);
        if (to != null && offset > 0f) x += (lightX(b, tab(b, to)) - x) * offset;
        light(b, x + b.light.getLayoutParams().width / 2f);
    }

    /** The light's middle is here, in pixels from the bar's left edge. */
    public static void light(@NonNull ViewBottomBarBinding b, float middle) {
        b.light.animate().cancel();
        b.light.setVisibility(View.VISIBLE);
        b.light.setTranslationX(middle - b.light.getLayoutParams().width / 2f);
        shine(b);
    }

    /** It goes behind the seal: the lamp is hidden there, and the seal glows instead. */
    private static void shine(@NonNull ViewBottomBarBinding b) {
        DockLight light = b.light;
        int wide = b.getRoot().getWidth();
        if (wide == 0) return;
        float dp = light.getResources().getDisplayMetrics().density;
        float off = Math.abs(light.getTranslationX() + light.getLayoutParams().width / 2f - wide / 2f) / dp;
        float on = Math.max(0f, Math.min(1f, (off - 26) / 18));
        light.setAlpha(on * clear(b, light.getTranslationX() + light.getLayoutParams().width / 2f));
        b.glow.setAlpha(Math.max(light.landing, (1f - on) * (1f - light.folded)));
    }

    /** Where the light starts (in the bar) to have its middle over {@code tab}. */
    private static float lightX(@NonNull ViewBottomBarBinding b, @NonNull View tab) {
        return b.row.getLeft() + tab.getLeft() + (tab.getWidth() - b.light.getLayoutParams().width) / 2f;
    }

    // ── Closing into the seal ─────────────────────────────────────────────

    /** {@code f}: 0 = the bar is open, 1 = only the seal is left. The tabs go in behind it from both sides. */
    public static void fold(@NonNull ViewBottomBarBinding b, float f) {
        b.light.folded = f;
        b.glass.fold(f);
        float go = 34 * b.light.getResources().getDisplayMetrics().density * f;
        int seal = b.row.indexOfChild(b.composeSlot);
        for (String key : ALL_TABS) {
            View t = tab(b, key);
            int i = b.row.indexOfChild(t);
            boolean here = i >= 0;                           // one that isn't in the bar now may come back later
            float there = clear(b, b.row.getLeft() + t.getLeft() + t.getWidth() / 2f);
            t.setTranslationX(!here ? 0f : i < seal ? go : -go);
            t.setAlpha(here ? there : 1f);
            t.setVisibility(!here || there > 0f ? View.VISIBLE : View.INVISIBLE);     // gone from under the finger too
        }
        b.getRoot().invalidateOutline();
        shine(b);
    }

    /** How much still shows of something with its middle at {@code x}: gone when the closing edge gets there. */
    private static float clear(@NonNull ViewBottomBarBinding b, float x) {
        float f = b.light.folded;
        if (f <= 0f || f >= 1f) return 1f - f;
        int wide = b.getRoot().getWidth();
        float in = f * (wide - 54 * b.light.getResources().getDisplayMetrics().density) / 2f, far = Math.min(x, wide - x);
        return far <= 0f ? 1f - f : Math.max(0f, 1f - in / far);
    }

    /** Close it, or open it again. */
    public static void foldTo(@NonNull ViewBottomBarBinding b, boolean closed, boolean animate) {
        DockLight l = b.light;
        float to = closed ? 1f : 0f;
        if (l.closed == closed && (l.folding != null && animate || l.folded == to)) return;
        l.closed = closed;
        if (l.folding != null) l.folding.cancel();
        l.folding = null;
        if (!animate || !ValueAnimator.areAnimatorsEnabled()) {
            fold(b, to);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(l.folded, to);
        a.setDuration(Math.max(120, Math.round(380 * Math.abs(to - l.folded))));
        a.setInterpolator(MOVE);
        a.addUpdateListener(x -> fold(b, (float) x.getAnimatedValue()));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull android.animation.Animator x) {
                if (l.folding == x) l.folding = null;
            }
        });
        l.folding = a;
        a.start();
    }

    /** Labels too wide for their tab are condensed (down to 78 %) instead of running out of it. */
    private static void fitLabels(@NonNull ViewBottomBarBinding b) {
        float dp = b.getRoot().getResources().getDisplayMetrics().density;
        for (String key : ALL_TABS) {
            View t = tab(b, key);
            TextView label = labelView(b, key);
            if (t.getWidth() == 0) continue;
            float avail = t.getWidth() - 4 * dp;
            float w = textWidth(label);
            label.setTextScaleX(w > avail && w > 0 ? Math.max(0.78f, avail / w) : 1f);
        }
    }

    /** The label's text width as drawn (letter spacing included), at normal scale. */
    private static float textWidth(@NonNull TextView label) {
        CharSequence text = label.getText();
        if (text == null || text.length() == 0) return 0f;
        android.text.TextPaint p = new android.text.TextPaint(label.getPaint());
        p.setTextScaleX(1f);
        return p.measureText(text, 0, text.length());
    }

    /**
     * The splash's seal has fallen into its place: it gives a little and glows, the bar opens out of it, and the
     * light comes on last. A docked bar comes up from below instead.
     */
    public static void landed(@NonNull ViewBottomBarBinding b, boolean floating) {
        View bar = b.getRoot();
        bar.setVisibility(View.VISIBLE);
        DockLight l = b.light;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            fold(b, 0f);
            return;
        }
        b.compose.setScaleX(.9f);
        b.compose.setScaleY(.9f);
        b.compose.animate().scaleX(1f).scaleY(1f).setStartDelay(90).setDuration(300)
                .setInterpolator(in.mohammad.ramiz.confess.ui.util.Motion.SPRING).start();
        ValueAnimator glow = ValueAnimator.ofFloat(1f, 0f);
        glow.setStartDelay(480);
        glow.setDuration(300);
        glow.addUpdateListener(x -> {
            l.landing = (float) x.getAnimatedValue();
            shine(b);
        });
        l.landing = 1f;
        shine(b);
        glow.start();
        if (floating) {
            bar.postDelayed(() -> foldTo(b, false, true), 90);
        } else {
            for (View v : new View[]{b.glass, b.light}) {
                v.setTranslationY(b.glass.getHeight());
                v.animate().translationY(0f).setDuration(380).setInterpolator(MOVE).start();
            }
            for (String key : ALL_TABS) {
                View t = tab(b, key);
                t.setAlpha(0f);
                t.animate().alpha(1f).setStartDelay(180).setDuration(220).start();
            }
        }
    }

    // ── Content under the floating bar ────────────────────────────────────

    /**
     * A scrolling list on a Home page: keep room at the bottom so its last item can scroll clear of
     * the floating bar (and the navigation bar under it). Content still scrolls behind the glass.
     */
    public static void reserveSpace(@NonNull View scrolling) {
        reserveSpace(scrolling, false);
    }

    /** {@code docked}: the page always has the docked bar (Letty, Whispers). */
    public static void reserveSpace(@NonNull View scrolling, boolean docked) {
        final int base = scrolling.getPaddingBottom();
        if (scrolling instanceof ViewGroup) ((ViewGroup) scrolling).setClipToPadding(false);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scrolling, (v, insets) -> {
            int nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            // Floating or docked (re-read on every inset pass); none off Home (e.g. the shelf's own screen).
            int clear = !onHome(v.getContext()) ? 0 : docked ? dockedClearance(v.getContext()) : clearance(v.getContext());
            v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), base + clear + nav);
            return insets;
        });
        androidx.core.view.ViewCompat.requestApplyInsets(scrolling);
    }

    /** Its page opens: the sign draws itself, fills with light and hops once. */
    private static void play(@NonNull Context c, @NonNull ImageView icon, @NonNull String tab) {
        int res = animated(tab);
        Drawable d = ContextCompat.getDrawable(c, res == 0 ? icon(tab) : res), light = ContextCompat.getDrawable(c, lit(tab));
        if (d != null) {
            icon.setImageDrawable(d.mutate());             // the view's colour filter carries over
            if (icon.getDrawable() instanceof Animatable) ((Animatable) icon.getDrawable()).start();
        }
        List<android.animation.Animator> all = new ArrayList<>();
        if (light != null) {
            light = light.mutate();
            light.setTint(ContextCompat.getColor(c, R.color.dock_on));
            light.setAlpha(0);
            icon.setForeground(light);
            android.animation.ObjectAnimator fill = android.animation.ObjectAnimator.ofInt(light, "alpha", 0, 255);
            fill.setDuration(220);
            all.add(fill);
        }
        View box = (View) icon.getParent();
        float dp = c.getResources().getDisplayMetrics().density;
        android.animation.ObjectAnimator hop = android.animation.ObjectAnimator.ofPropertyValuesHolder(box,
                upAndBack(View.TRANSLATION_Y, 0f, -4 * dp), upAndBack(View.SCALE_X, 1f, 1.12f), upAndBack(View.SCALE_Y, 1f, 1.12f));
        hop.setDuration(420);
        hop.setInterpolator(null);
        all.add(hop);
        android.animation.AnimatorSet both = new android.animation.AnimatorSet();
        both.playTogether(all);
        icon.setTag(both);
        both.start();
    }

    @NonNull
    private static android.animation.PropertyValuesHolder upAndBack(@NonNull android.util.Property<View, Float> what, float rest, float up) {
        android.animation.Keyframe a = android.animation.Keyframe.ofFloat(0f, rest), z = android.animation.Keyframe.ofFloat(.35f, up),
                e = android.animation.Keyframe.ofFloat(1f, rest);
        z.setInterpolator(MOVE);
        e.setInterpolator(in.mohammad.ramiz.confess.ui.util.Motion.SPRING);
        return android.animation.PropertyValuesHolder.ofKeyframe(what, a, z, e);
    }

    /** No movement left on this sign. */
    private static void still(@NonNull ImageView icon) {
        if (icon.getTag() instanceof android.animation.Animator) ((android.animation.Animator) icon.getTag()).cancel();
        icon.setTag(null);
        icon.setForeground(null);
        View box = (View) icon.getParent();
        box.setTranslationY(0f);
        box.setScaleX(1f);
        box.setScaleY(1f);
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
