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
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.databinding.ViewBottomBarBinding;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The home bottom bar, the reader's way (Settings → Appearance → Bottom bar):
 *
 *   order       — the four tabs in any order; two sit left of the Confess button, two right
 *                 (Confess itself never moves)
 *   labels      — names under the icons: always · only under the selected tab · never
 *   animations  — the selected tab's icon draws itself in (avd_tab_*) and pops; off when the
 *                 reader turns it off or the phone has animations off
 *
 *   light       — a soft amber light behind the selected tab; follows the finger while swiping pages
 *   style       — docked to the bottom edge with a thin line (the default), or a floating pill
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
    /** Where the bar sits: a pill floating over the pages, or docked edge to edge at the bottom. */
    public static final int STYLE_FLOATING = 0, STYLE_ATTACHED = 1;
    /** What it's made of: frosted glass (pages blur through) or a solid surface. */
    public static final int MATERIAL_GLASS = 0, MATERIAL_SOLID = 1;
    /** Glass tint opacity in %, the reader's slider (Clear … Dense). */
    public static final int GLASS_MIN = 20, GLASS_MAX = 90, GLASS_DEFAULT = 55;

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
        return prefs(c).getInt("style", STYLE_ATTACHED) == STYLE_FLOATING ? STYLE_FLOATING : STYLE_ATTACHED;
    }

    /**
     * Once per install, at app start: docked is the default now, but someone who already had Confess
     * and never picked a style keeps the floating bar they know.
     */
    public static void keepStyleOnUpdate(@NonNull Context c) {
        SharedPreferences p = prefs(c);
        if (p.getBoolean("style_settled", false)) return;
        SharedPreferences.Editor e = p.edit().putBoolean("style_settled", true);
        if (!p.contains("style")) {
            try {
                android.content.pm.PackageInfo me = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                if (me.lastUpdateTime > me.firstInstallTime) e.putInt("style", STYLE_FLOATING);
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                // our own package is always there
            }
        }
        e.apply();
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

    /** Snapped to the slider's 5 % steps, within GLASS_MIN … GLASS_MAX. */
    public static int glassOpacity(@NonNull Context c) {
        int v = prefs(c).getInt("glass_opacity", GLASS_DEFAULT);
        v = Math.round(v / 5f) * 5;
        return Math.max(GLASS_MIN, Math.min(GLASS_MAX, v));
    }

    public static void setGlassOpacity(@NonNull Context c, int percent) {
        prefs(c).edit().putInt("glass_opacity", Math.max(GLASS_MIN, Math.min(GLASS_MAX, percent))).apply();
    }

    /**
     * The reader's look on a bar: pill or docked shape, glass or solid, glass opacity. Placement
     * (margins, height under the navigation bar) is the host's job (HomeActivity / the preview).
     */
    public static void applyLook(@NonNull Context c, @NonNull ViewBottomBarBinding b) {
        boolean pill = floating(c);
        boolean glass = material(c) == MATERIAL_GLASS;
        b.glass.setCornerRadius(pill ? c.getResources().getDimension(R.dimen.floating_bar_radius) : 0f);
        b.glass.setEdge(pill ? in.mohammad.ramiz.confess.ui.components.GlassView.EDGE_OUTLINE
                : in.mohammad.ramiz.confess.ui.components.GlassView.EDGE_TOP);
        b.glass.setFrosted(glass);
        b.glass.setTintAlpha(glass ? glassOpacity(c) / 100f : 1f);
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
        return c.getResources().getDimensionPixelSize(R.dimen.floating_bar_height) + Math.round(8 * dp);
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

    /** 0 = no drawn-in animation for this tab (Letty): it only pops. */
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

    /** Lay the tabs out in this order: two, the Confess button, two. */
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
     * Colours, labels and selected state for {@code selected} (null = none, e.g. Messages never
     * stays selected). {@code animate}: this is a tab change the reader just made.
     */
    public static void render(@NonNull Context c, @NonNull ViewBottomBarBinding b, @Nullable String selected, boolean animate) {
        boolean motion = animate && animate(c);
        int labels = labels(c);
        if (motion && labels == LABELS_SELECTED) {
            TransitionManager.beginDelayedTransition(b.row, new AutoTransition().setDuration(Motion.SMALL));
        }
        int on = ContextCompat.getColor(c, R.color.amber);
        int off = ContextCompat.getColor(c, R.color.text_secondary);
        for (String key : ALL_TABS) {
            boolean sel = key.equals(selected);
            ImageView icon = iconView(b, key);
            TextView label = labelView(b, key);
            icon.setColorFilter(sel ? on : off);
            label.setTextColor(sel ? on : off);
            tab(b, key).setSelected(sel);
            label.setVisibility(labels == LABELS_ALWAYS || (labels == LABELS_SELECTED && sel) ? View.VISIBLE : View.GONE);
            if (sel && motion) {
                play(c, icon, key);
            } else {
                icon.animate().cancel();
                icon.setScaleX(1f);
                icon.setScaleY(1f);
                icon.setImageResource(icon(key));
            }
        }
        b.labelCompose.setVisibility(View.GONE);            // the amber button speaks for itself
        // The light sits on the icon: a little lower when there are no names under the icons.
        b.indicator.setTranslationY(labels == LABELS_NEVER ? 9 * c.getResources().getDisplayMetrics().density : 0f);
        placeIndicator(b, selected, motion);
    }

    /** Unread whispers and requests, as a number on the tab (0 = none). */
    public static void badge(@NonNull ViewBottomBarBinding b, int count) {
        boolean was = b.messagesBadge.getVisibility() == View.VISIBLE;
        b.messagesBadge.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        Context c = b.getRoot().getContext();
        String name = c.getString(R.string.dm_title);
        b.tabMessages.setContentDescription(count > 0 ? name + ", " + count : name);
        if (count <= 0) return;
        b.messagesBadge.setText(Formats.badge(count));
        if (!was) Motion.pop(b.messagesBadge);
    }

    // ── The light behind the selected tab ───────────────────────────────────

    /** Put the lens under {@code key} (null = hide it), gliding there when {@code animate}. */
    public static void placeIndicator(@NonNull ViewBottomBarBinding b, @Nullable String key, boolean animate) {
        View lens = b.indicator;
        if (key == null) {
            lens.animate().cancel();
            lens.setVisibility(View.INVISIBLE);
            return;
        }
        View t = tab(b, key);
        if (t.getWidth() == 0) {                             // not laid out yet: once it is
            t.post(() -> { if (t.getWidth() > 0) placeIndicator(b, key, false); });
            return;
        }
        sizeLens(b, t);
        float x = lensX(b, t);
        lens.animate().cancel();
        boolean wasHidden = lens.getVisibility() != View.VISIBLE;
        lens.setVisibility(View.VISIBLE);
        if (animate && !wasHidden) {
            lens.animate().translationX(x).setDuration(Motion.PAGE).setInterpolator(Motion.arrive()).start();
        } else {
            lens.setTranslationX(x);
        }
    }

    /**
     * While swiping between pages: the lens sits {@code offset} (0…1) of the way from {@code from}'s
     * tab to {@code to}'s, stretching a little mid-way like a drop of glass.
     */
    public static void slideIndicator(@NonNull ViewBottomBarBinding b, @NonNull String from,
                                      @Nullable String to, float offset) {
        View a = tab(b, from);
        if (a.getWidth() == 0) return;
        View lens = b.indicator;
        lens.animate().cancel();
        lens.setVisibility(View.VISIBLE);
        sizeLens(b, a);
        float x = lensX(b, a);
        if (to != null && offset > 0f) {
            View z = tab(b, to);
            x += (lensX(b, z) - x) * offset;
            lens.setScaleX(1f + 0.22f * (float) Math.sin(Math.PI * offset));
        } else {
            lens.setScaleX(1f);
        }
        lens.setTranslationX(x);
    }

    private static void sizeLens(@NonNull ViewBottomBarBinding b, @NonNull View tab) {
        float dp = tab.getResources().getDisplayMetrics().density;
        fitLabels(b);
        int w = Math.max(Math.round(40 * dp), tab.getWidth() - Math.round(6 * dp));
        // A label wider than the tab (WHISPERS on a narrow / docked bar) still sits inside the lens:
        // it grows to the label plus a margin, a little past the tab if it must.
        TextView label = labelFor(b, tab);
        if (label != null && label.getVisibility() == View.VISIBLE) {
            int need = Math.round(textWidth(label) * label.getTextScaleX() + 20 * dp);
            w = Math.max(w, Math.min(need, tab.getWidth() + Math.round(12 * dp)));
        }
        ViewGroup.LayoutParams lp = b.indicator.getLayoutParams();
        if (lp.width != w) {
            lp.width = w;
            b.indicator.setLayoutParams(lp);
        }
    }

    /** Labels too wide for their tab are condensed (down to 78 %) instead of running out of it. */
    private static void fitLabels(@NonNull ViewBottomBarBinding b) {
        float dp = b.getRoot().getResources().getDisplayMetrics().density;
        for (String key : ALL_TABS) {
            View t = tab(b, key);
            TextView label = labelView(b, key);
            if (t.getWidth() == 0) continue;
            float avail = t.getWidth() - 10 * dp;
            float w = textWidth(label);
            label.setTextScaleX(w > avail && w > 0 ? Math.max(0.78f, avail / w) : 1f);
        }
    }

    /** The label's text width as drawn (all caps, letter spacing included), at normal scale. */
    private static float textWidth(@NonNull TextView label) {
        CharSequence text = label.getText();
        if (text == null || text.length() == 0) return 0f;
        String drawn = label.isAllCaps() ? text.toString().toUpperCase(java.util.Locale.getDefault()) : text.toString();
        android.text.TextPaint p = new android.text.TextPaint(label.getPaint());
        p.setTextScaleX(1f);
        return p.measureText(drawn);
    }

    @Nullable
    private static TextView labelFor(@NonNull ViewBottomBarBinding b, @NonNull View tab) {
        for (String key : ALL_TABS) if (tab(b, key) == tab) return labelView(b, key);
        return null;
    }

    /** Lens left edge (in the bar) that centres it under {@code tab}. */
    private static float lensX(@NonNull ViewBottomBarBinding b, @NonNull View tab) {
        int w = b.indicator.getLayoutParams().width;
        return b.row.getLeft() + tab.getLeft() + (tab.getWidth() - w) / 2f;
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

    /** A tab that opens a screen instead of staying selected (Messages): just the flourish. */
    public static void bump(@NonNull Context c, @NonNull ViewBottomBarBinding b, @NonNull String tab) {
        if (animate(c)) play(c, iconView(b, tab), tab);
    }

    private static void play(@NonNull Context c, @NonNull ImageView icon, @NonNull String tab) {
        int res = animated(tab);
        Drawable d = res == 0 ? null : ContextCompat.getDrawable(c, res);
        if (d != null) {
            d = d.mutate();
            icon.setImageDrawable(d);                      // the view's colour filter carries over
            if (d instanceof Animatable) ((Animatable) d).start();
        }
        Motion.pop(icon);
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
