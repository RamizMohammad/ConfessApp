package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.content.res.ColorStateList;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ViewBottomBarBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomBarBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomTabBinding;
import in.mohammad.ramiz.confess.ui.components.SmoothSlider;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The phone: my bottom bar, over a bit of the feed. The bar up there is the real one: it changes with every choice, a
 * tap shows how a tab looks when it's picked, and a tab that is held moves to where it's wanted. Home picks the
 * changes up when it's back in front.
 */
final class BarPage extends RoomPage {

    private static final String[] EXTRAS = {NavBar.BOOKS, NavBar.MESSAGES, NavBar.LETTY};
    private static final int[] EXTRA_NAMES = {R.string.room_tab_books, R.string.room_whispers, R.string.room_tab_letty};
    private static final int[] NAMES = {NavBar.LABELS_ALWAYS, NavBar.LABELS_SELECTED, NavBar.LABELS_NEVER};
    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);

    private final ViewRoomBarBinding screen;
    private final ViewBottomBarBinding bar;
    private final ViewRoomTabBinding[] extras = new ViewRoomTabBinding[EXTRAS.length];
    private final Choice where, made, names;
    private final SmoothSlider glass;
    private final View glassLine;
    private final ViewRoomRowBinding closes, moves;

    /** Left to right, the Confess button is always in the middle of the four. */
    private final List<String> order = new ArrayList<>();
    /** The tabs beside Feed and Me, the one picked first in front: a third pick takes its place. */
    private final List<String> picked = new ArrayList<>();
    /** The tab shown as picked on the little screen. */
    private String lit = NavBar.FEED;
    private final Map<View, List<Integer>> actions = new HashMap<>();
    @Nullable private ObjectAnimator fading;

    BarPage(@NonNull SettingsActivity a) {
        super(a, RoomView.BAR);
        screen = ViewRoomBarBinding.inflate(LayoutInflater.from(a), new FrameLayout(a), false);
        bar = screen.bar;
        order.addAll(NavBar.order(a));
        for (String k : order) if (beside(k)) picked.add(k);
        bar.compose.setClickable(false);
        bar.compose.setFocusable(false);
        bar.compose.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.glass.setBlurSource(screen.feed);
        bar.glass.hold(true);                                       // it only looks at what's behind it while it's shown
        screen.hand.setOnTouchListener(new Hand());

        LinearLayout p = airy();
        LinearLayout tabs = new LinearLayout(a);
        for (int i = 0; i < EXTRAS.length; i++) {
            String key = EXTRAS[i];
            ViewRoomTabBinding t = extras[i] = ViewRoomTabBinding.inflate(LayoutInflater.from(a), tabs, false);
            t.icon.setImageResource(NavBar.icon(key));
            t.name.setText(EXTRA_NAMES[i]);
            t.tab.setOnClickListener(v -> pick(key));
            if (i > 0) ((LinearLayout.LayoutParams) t.tab.getLayoutParams()).setMarginStart(px(8));
            tabs.addView(t.tab);
        }
        line(p, R.string.room_tabs, tabs);
        below(p, text(R.string.room_tabs_sub, R.style.TextAppearance_Confess_Support, R.color.text_secondary), 12);
        below(p, text(R.string.room_tabs_left_out, R.style.TextAppearance_Confess_Support, R.color.text_secondary), 6);

        p = airy();
        where = choice(new int[]{R.string.room_bar_floating, R.string.room_bar_docked}, NavBar.floating(a) ? 0 : 1, i -> {
            NavBar.setStyle(a, i == 0 ? NavBar.STYLE_FLOATING : NavBar.STYLE_ATTACHED);
            look(true);
        });
        line(p, R.string.room_bar_where, where.view);
        made = choice(new int[]{R.string.room_bar_glass, R.string.room_bar_solid}, NavBar.material(a) == NavBar.MATERIAL_GLASS ? 0 : 1, i -> {
            NavBar.setMaterial(a, i == 0 ? NavBar.MATERIAL_GLASS : NavBar.MATERIAL_SOLID);
            look(false);
        });
        line(p, R.string.room_bar_made, made.view);
        glass = new SmoothSlider(a);
        glass.setContentDescription(a.getString(R.string.room_bar_clear));
        glass.setListener((v, done) -> {
            int to = NavBar.GLASS_MIN + Math.round(v * (NavBar.GLASS_MAX - NavBar.GLASS_MIN));
            if (to == NavBar.glassOpacity(a)) return;
            NavBar.setGlassOpacity(a, to);
            NavBar.applyLook(a, bar);
        });
        LinearLayout ends = new LinearLayout(a);
        ends.setGravity(Gravity.CENTER_VERTICAL);
        ends.addView(text(R.string.room_bar_clear_from, R.style.TextAppearance_Confess_Support, R.color.text_secondary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(px(8));
        lp.setMarginEnd(px(8));
        ends.addView(glass, lp);
        ends.addView(text(R.string.room_bar_clear_to, R.style.TextAppearance_Confess_Support, R.color.text_secondary));
        line(p, R.string.room_bar_clear, ends);
        glassLine = (View) ends.getParent();

        p = airy();
        names = choice(new int[]{R.string.room_bar_names_always, R.string.room_bar_names_selected, R.string.room_bar_names_never},
                NavBar.labels(a), i -> {
                    NavBar.setLabels(a, NAMES[i]);
                    if (Motion.enabled()) TransitionManager.beginDelayedTransition((ViewGroup) bar.getRoot());
                    NavBar.render(a, bar, lit, false);
                });
        line(p, R.string.room_bar_names, names.view);

        p = plate();
        closes = toggle(p, R.drawable.ic_dock, R.string.room_bar_closes, R.string.room_bar_closes_sub, () -> {
            boolean on = !NavBar.folds(a);
            NavBar.setFolds(a, on);
            Haptics.tick(a);
            turn(this.closes(), on);
            if (on) shut();                                         // the little screen shows what it does
        });
        turn(closes, NavBar.folds(a));
        moves = toggle(p, R.drawable.ic_sparkles, R.string.room_bar_moves, R.string.room_bar_moves_sub, () -> {
            boolean on = !NavBar.animationsOn(a);
            NavBar.setAnimationsOn(a, on);
            Haptics.tick(a);
            turn(this.moves(), on);
            NavBar.render(a, bar, lit, true);                       // the lit icon shows it straight away
        });
        turn(moves, NavBar.animationsOn(a));

        LinearLayout foot = new LinearLayout(a);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        MaterialButton back = (MaterialButton) LayoutInflater.from(a).inflate(R.layout.view_room_link, foot, false);
        back.setText(R.string.room_bar_reset);
        back.setTextColor(ContextCompat.getColor(a, R.color.text_secondary));
        back.setOnClickListener(v -> reset());
        foot.addView(back);
        name(R.string.room_bar_reset, back);
        add(foot);

        tabs();
        look(false);
        show();
    }

    @NonNull
    private ViewRoomRowBinding closes() {
        return closes;
    }

    /** The bar closes into the seal, and is back a moment later. */
    private void shut() {
        if (!Motion.enabled()) return;
        NavBar.foldTo(bar, true, true);
        bar.getRoot().postDelayed(() -> NavBar.foldTo(bar, false, true), 1100);
    }

    @NonNull
    private ViewRoomRowBinding moves() {
        return moves;
    }

    private static boolean beside(@NonNull String key) {
        return !NavBar.FEED.equals(key) && !NavBar.ME.equals(key);
    }

    // ── Which tabs, in which order ───────────────────────────────────────────

    /** Two of the three are always in the bar: another one takes the place of the one picked first. */
    private void pick(@NonNull String key) {
        Haptics.tick(a);
        if (order.contains(key)) {
            lit = key;                                              // already there: only show it
            NavBar.render(a, bar, lit, true);
            return;
        }
        String out = null;
        for (String k : picked) if (order.contains(k)) {
            out = k;
            break;
        }
        if (out == null) return;
        order.set(order.indexOf(out), key);
        picked.remove(out);
        picked.add(key);
        if (out.equals(lit)) lit = key;
        NavBar.setOrder(a, order);
        tabs();
        show();
    }

    private void tabs() {
        for (int i = 0; i < EXTRAS.length; i++) {
            boolean on = order.contains(EXTRAS[i]);
            int c = ContextCompat.getColor(a, on ? R.color.paper_ink : R.color.text_secondary);
            extras[i].tab.setSelected(on);
            extras[i].icon.setImageTintList(ColorStateList.valueOf(c));
            extras[i].name.setTextColor(c);
            ViewCompat.setStateDescription(extras[i].tab, a.getString(on ? R.string.room_on : R.string.room_off));
        }
    }

    /** The bar on the little screen: the tabs in their order, the lit one. */
    private void show() {
        NavBar.arrange(bar, order);
        NavBar.render(a, bar, lit, false);
        speak();
    }

    /** TalkBack can't hold and move: it gets "Move left" and "Move right" on every tab. */
    private void speak() {
        for (String key : NavBar.ALL_TABS) {
            View t = NavBar.tab(bar, key);
            List<Integer> had = actions.remove(t);
            if (had != null) for (int id : had) ViewCompat.removeAccessibilityAction(t, id);
            t.setOnClickListener(v -> {
                lit = key;
                NavBar.render(a, bar, lit, true);
            });
            int i = order.indexOf(key);
            if (i < 0) continue;
            List<Integer> now = new ArrayList<>();
            if (i > 0) now.add(ViewCompat.addAccessibilityAction(t, a.getString(R.string.room_tab_left), (v, x) -> shift(key, -1)));
            if (i < order.size() - 1) now.add(ViewCompat.addAccessibilityAction(t, a.getString(R.string.room_tab_right), (v, x) -> shift(key, 1)));
            actions.put(t, now);
        }
    }

    private boolean shift(@NonNull String key, int by) {
        int i = order.indexOf(key), to = i + by;
        if (i < 0 || to < 0 || to >= order.size()) return false;
        order.remove(i);
        order.add(to, key);
        NavBar.setOrder(a, order);
        show();
        return true;
    }

    private void reset() {
        Haptics.tick(a);
        order.clear();
        order.addAll(NavBar.defaultOrder());
        picked.clear();
        for (String k : order) if (beside(k)) picked.add(k);
        lit = NavBar.FEED;
        NavBar.setOrder(a, order);
        NavBar.setStyle(a, NavBar.STYLE_FLOATING);
        NavBar.setMaterial(a, NavBar.MATERIAL_GLASS);
        NavBar.setGlassOpacity(a, NavBar.GLASS_DEFAULT);
        NavBar.setLabels(a, NavBar.LABELS_ALWAYS);
        NavBar.setAnimationsOn(a, true);
        NavBar.setFolds(a, true);
        where.set(0);
        made.set(0);
        names.set(0);
        turn(moves, true);
        turn(closes, true);
        NavBar.foldTo(bar, false, false);
        tabs();
        look(true);
        show();
    }

    // ── How it looks ─────────────────────────────────────────────────────────

    /** Floating or docked, glass or solid. Between floating and docked the bar glides. */
    private void look(boolean glide) {
        boolean pill = NavBar.floating(a), clear = NavBar.material(a) == NavBar.MATERIAL_GLASS;
        if (glide && Motion.enabled() && screen.screen.isLaidOut()) {
            TransitionManager.beginDelayedTransition(screen.screen, new ChangeBounds().setDuration(360).setInterpolator(Motion.ARRIVE));
        }
        NavBar.applyLook(a, bar);
        glass.setValue((NavBar.glassOpacity(a) - NavBar.GLASS_MIN) / (float) (NavBar.GLASS_MAX - NavBar.GLASS_MIN));
        glass.setEnabled(clear);
        usable(glassLine, clear);
        usable(closes.getRoot(), pill);                             // docked, it stays where it is
        if (!pill) NavBar.foldTo(bar, false, false);
        for (View v : new View[]{bar.getRoot(), screen.hand}) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            int m = pill ? px(12) : 0;
            lp.setMargins(m, 0, m, v == screen.hand ? 0 : m);
            v.setLayoutParams(lp);
        }
        bar.getRoot().post(() -> NavBar.placeIndicator(bar, lit, false));
    }

    // ── A finger on the bar ──────────────────────────────────────────────────

    /** A tap lights a tab; a tab that is pulled sideways moves along, and the others make room. */
    private final class Hand implements View.OnTouchListener {

        private final int slop = ViewConfiguration.get(a).getScaledTouchSlop();
        @Nullable private String held;
        private float downX, home;
        private boolean moving, waiting;

        /** The middle of a tab's place in the row, wherever the tab itself is just now. */
        private float middle(@NonNull View tab) {
            return tab.getLeft() + tab.getWidth() / 2f;
        }

        private float inRow(@NonNull MotionEvent e) {
            return e.getX() - bar.row.getLeft();
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held = under(inRow(e));
                    downX = e.getX();
                    moving = false;
                    return held != null;
                case MotionEvent.ACTION_MOVE:
                    if (held == null) return false;
                    if (!moving && Math.abs(e.getX() - downX) > slop) take();
                    if (moving) follow(e.getX() - downX);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (held != null && !moving) {
                        Haptics.tick(a);
                        lit = held;
                        NavBar.render(a, bar, lit, true);
                    }
                    drop();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    drop();
                    return true;
                default:
                    return held != null;
            }
        }

        @Nullable
        private String under(float x) {
            for (String k : order) {
                View t = NavBar.tab(bar, k);
                if (x >= t.getLeft() && x < t.getRight()) return k;
            }
            return null;
        }

        private void take() {
            if (held == null) return;
            moving = true;
            lit = held;
            Haptics.click(a);
            NavBar.render(a, bar, lit, false);
            View t = NavBar.tab(bar, held);
            t.animate().cancel();
            home = middle(t) + t.getTranslationX();
            t.animate().scaleX(1.1f).scaleY(1.1f).setDuration(160).setInterpolator(Motion.SPRING).start();
        }

        /** The tab is where the finger is; the nearest place in the row becomes its own. */
        private void follow(float by) {
            if (held == null || waiting) return;
            View t = NavBar.tab(bar, held);
            float at = Math.max(t.getWidth() / 2f, Math.min(bar.row.getWidth() - t.getWidth() / 2f, home + by));
            t.setTranslationX(at - middle(t));
            lens(t);
            int mine = order.indexOf(held), near = mine;
            float best = Math.abs(at - middle(t));
            for (int i = 0; i < order.size(); i++) {
                float far = Math.abs(at - middle(NavBar.tab(bar, order.get(i))));
                if (far < best - t.getWidth() * .1f) {
                    best = far;
                    near = i;
                }
            }
            if (near == mine) return;

            Map<View, Float> was = new HashMap<>();
            for (String k : order) {
                View o = NavBar.tab(bar, k);
                was.put(o, o.getLeft() + o.getTranslationX());
            }
            order.remove(mine);
            order.add(near, held);
            Haptics.tick(a);
            NavBar.arrange(bar, order);
            waiting = true;
            bar.row.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {                   // laid out in the new order: everyone starts from where they were
                    bar.row.getViewTreeObserver().removeOnPreDrawListener(this);
                    waiting = false;
                    for (Map.Entry<View, Float> o : was.entrySet()) {
                        View x = o.getKey();
                        if (x == t && moving) {
                            x.setTranslationX(at - middle(x));
                            lens(x);
                            continue;
                        }
                        x.animate().cancel();
                        x.setTranslationX(o.getValue() - x.getLeft());
                        x.animate().translationX(0f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(Motion.ARRIVE).start();
                    }
                    if (!moving) NavBar.placeIndicator(bar, lit, true);       // it was let go just then
                    return true;
                }
            });
            bar.row.invalidate();
        }

        /** The light under the tab goes with it. */
        private void lens(@NonNull View t) {
            NavBar.light(bar, bar.row.getLeft() + middle(t) + t.getTranslationX());
        }

        private void drop() {
            String k = held;
            held = null;
            if (!moving || k == null) return;
            moving = false;
            View t = NavBar.tab(bar, k);
            t.animate().cancel();
            t.animate().translationX(0f).scaleX(1f).scaleY(1f).setDuration(Motion.enabled() ? 300 : 0).setInterpolator(Motion.ARRIVE)
                    .setUpdateListener(x -> lens(t)).withEndAction(() -> {
                        t.animate().setUpdateListener(null);
                        NavBar.placeIndicator(bar, lit, false);
                    }).start();
            NavBar.setOrder(a, order);
            speak();
        }
    }

    // ── Out of the phone ─────────────────────────────────────────────────────

    @NonNull
    @Override
    protected View front() {
        return screen.screen;
    }

    /** The phone on the desk grows into the little screen, or stands there again. */
    @Override
    protected void showFront(boolean in, boolean animate) {
        View v = screen.screen;
        bar.glass.hold(!in);
        v.animate().cancel();
        if (fading != null) fading.cancel();
        if (!animate || !Motion.enabled()) {
            v.setTranslationY(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setAlpha(in ? 1f : 0f);
            v.setVisibility(in ? View.VISIBLE : View.INVISIBLE);
            return;
        }
        float small = .3f, y = px(18);
        if (in && v.getVisibility() != View.VISIBLE) {
            v.setTranslationY(y);
            v.setScaleX(small);
            v.setScaleY(small);
            v.setAlpha(0f);
        }
        v.setVisibility(View.VISIBLE);
        v.animate().translationY(in ? 0 : y).scaleX(in ? 1 : small).scaleY(in ? 1 : small).setStartDelay(in ? 160 : 0).setDuration(500)
                .setInterpolator(MOVE).withEndAction(() -> {
                    if (a.at() != id) v.setVisibility(View.INVISIBLE);
                }).start();
        fading = ObjectAnimator.ofFloat(v, View.ALPHA, in ? 1f : 0f);
        fading.setStartDelay(in ? 220 : 0);
        fading.setDuration(in ? 160 : 200);
        fading.start();
    }
}
