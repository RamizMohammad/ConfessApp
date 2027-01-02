package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntConsumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.components.FontPicker;
import in.mohammad.ramiz.confess.ui.components.GlideToggleGroup;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * One page of Settings: rows on plates, over the room. The page's thing stands in the room above it ({@link RoomView});
 * a page can also keep something of its own in view there ({@link #front}). SettingsActivity shows one page at a time.
 *
 * Pages are written in code with the few pieces below (group, row, line, choice), so every row looks and works the
 * same, and can be found by its name.
 */
public abstract class RoomPage {

    protected static final float DIM = .42f;

    protected final SettingsActivity a;
    /** One of RoomView's places. */
    final int id;
    final Scroll scroll;
    /** Everything on the page, one under the other. The first one is only room for the room. */
    final LinearLayout column;
    final FrameLayout space;
    protected final float dp;
    private final Map<Integer, View> named = new HashMap<>();

    protected RoomPage(@NonNull SettingsActivity a, int id) {
        this.a = a;
        this.id = id;
        dp = a.getResources().getDisplayMetrics().density;
        scroll = new Scroll(a);
        column = new LinearLayout(a);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(px(20), 0, px(20), 0);
        column.setClipToPadding(false);
        scroll.addView(column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        space = new FrameLayout(a);
        column.addView(space, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
    }

    /** What stays in view over the rows. */
    @Nullable
    protected View front() {
        return null;
    }

    /** How tall it is, in dp. The rows start under it. */
    protected float frontTall() {
        return LookPage.TALL;
    }

    /** Where it stands: {@code bar} is where the title's line ends, {@code start} where the rows begin. */
    protected void placeFront(int bar, int start) {
        View v = front();
        if (v == null) return;
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        if (lp.topMargin == bar + px(10)) return;
        lp.topMargin = bar + px(10);
        v.setLayoutParams(lp);
    }

    /** Where the rows start when nothing stays in view, in the drawing's own units. */
    protected float roomTall() {
        return 272;
    }

    /** The room stays in view above the rows, down to here in the drawing's own units. 0 = it goes as they're scrolled over it. */
    protected float stays() {
        return 0;
    }

    /** Something at the foot of the screen, over the rows. {@code foot}: the phone's bar there. */
    @Nullable
    protected View over() {
        return null;
    }

    protected void placeOver(int foot) { }

    /** What's written over it. */
    @StringRes
    protected int name() {
        return SettingsFind.title(id);
    }

    /** The keyboard's height changed; 0 = it's gone. */
    protected void keyboard(int tall) { }

    /** Something isn't saved yet: Back asks first ({@link #askToLeave}). */
    protected boolean holds() {
        return false;
    }

    protected void askToLeave(@NonNull Runnable leave) {
        leave.run();
    }

    /** What isn't saved yet lives on when the phone makes this screen again. */
    protected void keep(@NonNull Bundle out) { }

    protected void again(@NonNull Bundle kept) { }

    /** It comes out of its thing in the room, or goes back into it. */
    protected void showFront(boolean in, boolean animate) { }

    /** My account as it is now: from this phone first, from the server a moment later. */
    protected void render(@NonNull Me me) { }

    /** Back from another screen, or the page was just made. */
    protected void onResume() { }

    /** One is on the way to it (again), or the screen starts with it. */
    protected void opened() { }

    /** The phones, my close friends or the blocked people are known, or have changed ({@link RoomThings}). */
    protected void came(int what) { }

    /** The rows were scrolled this far. */
    protected void scrolled(int y) { }

    protected final int px(float v) {
        return Math.round(v * dp);
    }

    // ── Pieces ───────────────────────────────────────────────────────────────

    /** The next thing on the page, 14 under the last. */
    protected final void add(@NonNull View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (column.getChildCount() > 1) lp.topMargin = px(14);
        column.addView(v, lp);
    }

    /** A plate for rows. */
    @NonNull
    protected final LinearLayout plate() {
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundResource(R.drawable.bg_room_plate);
        p.setClipToOutline(true);
        add(p);
        return p;
    }

    /** A plate for things that need air around them: a slider, a choice. */
    @NonNull
    protected final LinearLayout airy() {
        LinearLayout p = plate();
        p.setPadding(px(16), px(16), px(16), px(16));
        return p;
    }

    /** A plate with a name over it. They come in together. */
    @NonNull
    protected final LinearLayout group(@StringRes int name) {
        LinearLayout both = new LinearLayout(a);
        both.setOrientation(LinearLayout.VERTICAL);
        both.addView(title(name));
        LinearLayout p = new LinearLayout(a);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackgroundResource(R.drawable.bg_room_plate);
        p.setClipToOutline(true);
        both.addView(p, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        add(both);
        return p;
    }

    /** The name over a group. */
    @NonNull
    protected final TextView title(@StringRes int name) {
        TextView t = text(name, R.style.TextAppearance_Confess_Section, R.color.text_secondary);
        t.setTextSize(14);
        ViewCompat.setAccessibilityHeading(t, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(px(4), px(6), px(4), px(8));
        t.setLayoutParams(lp);
        return t;
    }

    @NonNull
    protected final TextView text(@StringRes int words, int look, int color) {
        TextView t = new TextView(a);
        t.setTextAppearance(look);
        t.setTextColor(ContextCompat.getColor(a, color));
        if (words != 0) t.setText(words);
        return t;
    }

    /** A row that does something when it's tapped. */
    @NonNull
    protected final ViewRoomRowBinding row(@NonNull ViewGroup plate, @DrawableRes int icon, @StringRes int name, @StringRes int under,
                                           @Nullable Runnable tapped) {
        ViewRoomRowBinding r = ViewRoomRowBinding.inflate(LayoutInflater.from(a), plate, true);
        r.icon.setImageResource(icon);
        r.title.setText(name);
        if (under != 0) under(r, under);
        if (tapped != null) r.row.setOnClickListener(v -> tapped.run());
        else r.row.setBackground(null);
        named.put(name, r.row);
        return r;
    }

    /** A row that opens something: an arrow, and how it's set now. */
    @NonNull
    protected final ViewRoomRowBinding door(@NonNull ViewGroup plate, @DrawableRes int icon, @StringRes int name, @StringRes int under,
                                            @NonNull Runnable tapped) {
        ViewRoomRowBinding r = row(plate, icon, name, under, tapped);
        r.chevron.setVisibility(View.VISIBLE);
        return r;
    }

    @NonNull
    protected final ViewRoomRowBinding door(@NonNull ViewGroup plate, @DrawableRes int icon, @StringRes int name, @StringRes int under,
                                            @NonNull Class<?> screen) {
        return door(plate, icon, name, under, () -> a.startActivity(new Intent(a, screen)));
    }

    /** A row with a switch. The tap says what is wanted; {@link #turn} shows it. */
    @NonNull
    protected final ViewRoomRowBinding toggle(@NonNull ViewGroup plate, @DrawableRes int icon, @StringRes int name, @StringRes int under,
                                              @NonNull Runnable tapped) {
        ViewRoomRowBinding r = row(plate, icon, name, under, tapped);
        r.toggle.setVisibility(View.VISIBLE);
        turn(r, false);
        return r;
    }

    protected final void turn(@NonNull ViewRoomRowBinding r, boolean on) {
        r.toggle.setChecked(on);
        ViewCompat.setStateDescription(r.row, a.getString(on ? R.string.room_on : R.string.room_off));
    }

    protected static void under(@NonNull ViewRoomRowBinding r, @StringRes int words) {
        r.subtitle.setVisibility(words == 0 ? View.GONE : View.VISIBLE);
        if (words != 0) r.subtitle.setText(words);
    }

    protected static void value(@NonNull ViewRoomRowBinding r, @Nullable CharSequence words) {
        r.value.setVisibility(words == null ? View.GONE : View.VISIBLE);
        r.value.setText(words);
    }

    protected final void red(@NonNull ViewRoomRowBinding r) {
        int c = ContextCompat.getColor(a, R.color.brick_text);
        r.title.setTextColor(c);
        r.icon.setImageTintList(ColorStateList.valueOf(c));
    }

    /** It only works with something else that's off now. */
    protected static void usable(@NonNull View row, boolean on) {
        row.setEnabled(on);
        if (row.getAlpha() == (on ? 1f : DIM)) return;
        if (row.isAttachedToWindow() && Motion.enabled()) row.animate().alpha(on ? 1f : DIM).setDuration(300).start();
        else {
            row.animate().cancel();
            row.setAlpha(on ? 1f : DIM);
        }
    }

    /** On an airy plate: a name, and under it what it's chosen with. */
    protected final void line(@NonNull LinearLayout plate, @StringRes int name, @NonNull View with) {
        LinearLayout both = new LinearLayout(a);
        both.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(name, R.style.TextAppearance_Confess_Section, R.color.text_primary);
        both.addView(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(10);
        both.addView(with, lp);
        below(plate, both, 18);
        named.put(name, both);
    }

    /** On an airy plate: a name, and what it's set with at the end of the same line. */
    protected final void beside(@NonNull LinearLayout plate, @StringRes int name, @NonNull View with) {
        LinearLayout both = new LinearLayout(a);
        both.setGravity(Gravity.CENTER_VERTICAL);
        both.addView(text(name, R.style.TextAppearance_Confess_Section, R.color.text_primary),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        both.addView(with);
        below(plate, both, 0);
        named.put(name, both);
    }

    /** The typefaces go on to the plate's edges. */
    protected final void typefaces(@NonNull LinearLayout plate, @NonNull FontPicker fonts) {
        line(plate, R.string.room_typeface, fonts);
        ((LinearLayout.LayoutParams) fonts.getLayoutParams()).setMargins(px(-16), px(10), px(-16), 0);
        fonts.setPadding(px(16), 0, px(16), 0);
        ((ViewGroup) fonts.getParent()).setClipChildren(false);
        plate.setClipToPadding(false);
        plate.setClipChildren(false);
    }

    protected final void below(@NonNull LinearLayout plate, @NonNull View v, float gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (plate.getChildCount() > 0) lp.topMargin = px(gap);
        plate.addView(v, lp);
    }

    /** A few answers side by side. {@code picked} hears only what a finger chose. */
    @NonNull
    protected final Choice choice(@NonNull int[] answers, int now, @NonNull IntConsumer picked) {
        return new Choice(a, answers, now, picked);
    }

    /** One of a few. */
    protected static final class Choice {
        public final GlideToggleGroup view;
        private final int[] ids;
        private boolean mine;

        Choice(@NonNull Context c, @NonNull int[] answers, int now, @NonNull IntConsumer picked) {
            LayoutInflater in = LayoutInflater.from(c);
            view = (GlideToggleGroup) in.inflate(R.layout.view_room_choice, new FrameLayout(c), false);
            ids = new int[answers.length];
            for (int i = 0; i < answers.length; i++) {
                MaterialButton b = (MaterialButton) in.inflate(R.layout.view_room_answer, view, false);
                b.setId(ids[i] = View.generateViewId());
                b.setText(answers[i]);
                view.addView(b);
            }
            view.check(ids[now]);
            view.addOnButtonCheckedListener((g, id, on) -> {
                if (!on || mine) return;
                for (int i = 0; i < ids.length; i++) if (ids[i] == id) {
                    Haptics.tick(c);
                    picked.accept(i);
                }
            });
        }

        public void set(int now) {
            mine = true;
            view.check(ids[now]);
            mine = false;
        }

        public void usable(boolean on) {
            view.setEnabled(on);
            for (int i = 0; i < view.getChildCount(); i++) view.getChildAt(i).setEnabled(on);
            view.setAlpha(on ? 1f : DIM);
        }
    }

    /** Can be found by this name, though it isn't one of the pieces above. */
    protected final void name(@StringRes int name, @NonNull View v) {
        named.put(name, v);
    }

    // ── Coming and going ─────────────────────────────────────────────────────

    /** The rows come up one after the other. What's scrolled out of sight is simply there. */
    void enter(boolean animate, long after) {
        scroll.animate().cancel();
        scroll.setAlpha(1f);
        scroll.setVisibility(View.VISIBLE);
        boolean moves = animate && Motion.enabled();
        int n = 0;
        for (int i = 1; i < column.getChildCount(); i++) {
            View v = column.getChildAt(i);
            v.animate().cancel();
            if (!moves || v.getVisibility() != View.VISIBLE || v.isLaidOut() && v.getBottom() < scroll.getScrollY() || n > 6) {
                v.setAlpha(1f);
                v.setTranslationY(0f);
                continue;
            }
            v.setAlpha(0f);
            v.setTranslationY(px(30));
            v.animate().alpha(1f).translationY(0f).setStartDelay(after + 50L * n++).setDuration(500).setInterpolator(Motion.ARRIVE).withLayer().start();
        }
    }

    /** Something that wasn't known when the page came up. */
    protected final void rise(@NonNull View... some) {
        if (!Motion.enabled() || a.at() != id || !scroll.isLaidOut()) return;
        int n = 0;
        for (View v : some) {
            if (v.getVisibility() != View.VISIBLE) continue;
            v.animate().cancel();
            v.setAlpha(0f);
            v.setTranslationY(px(30));
            v.animate().alpha(1f).translationY(0f).setStartDelay(50L * n++).setDuration(500).setInterpolator(Motion.ARRIVE).withLayer().start();
        }
    }

    void leave(boolean animate) {
        scroll.animate().cancel();
        if (!animate || !Motion.enabled()) {
            scroll.setVisibility(View.INVISIBLE);
            return;
        }
        scroll.animate().alpha(0f).setStartDelay(0).setDuration(160).withEndAction(() -> {
            if (a.at() != id) scroll.setVisibility(View.INVISIBLE);
        }).start();
    }

    /** Found by its name: bring it into view and light it for a moment. */
    void point(@StringRes int name) {
        View v = named.get(name);
        if (v != null) point(v);
    }

    final void point(@NonNull View v) {
        scroll.post(() -> {
            int top = 0;
            for (View w = v; w != column && w != null; w = (View) w.getParent()) top += w.getTop();
            int to = top - (scroll.getHeight() - v.getHeight()) / 2;
            if (Motion.enabled()) scroll.smoothScrollTo(0, Math.max(0, to));
            else scroll.scrollTo(0, Math.max(0, to));
            light(v);
        });
        v.postDelayed(() -> v.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED), 700);
    }

    private void light(@NonNull View v) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(ContextCompat.getColor(a, R.color.amber));
        d.setCornerRadius(12 * dp);
        d.setAlpha(0);
        int out = v.getPaddingStart() == 0 ? px(8) : 0;
        d.setBounds(-out, -out, v.getWidth() + out, v.getHeight() + out);
        v.getOverlay().add(d);
        ValueAnimator l = ValueAnimator.ofFloat(0f, 1f);
        l.setStartDelay(Motion.enabled() ? 500 : 0);
        l.setDuration(1800);
        l.addUpdateListener(x -> {
            float t = x.getAnimatedFraction();
            d.setAlpha(Math.round(51 * (t < .25f ? t / .25f : t < .6f ? 1f : (1f - t) / .4f)));
        });
        l.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull android.animation.Animator x) {
                v.getOverlay().remove(d);
            }
        });
        l.start();
    }

    /** The page's own scroller: rows fade away under the title (or under what stays in view), not at the foot. */
    static final class Scroll extends NestedScrollView {
        /** The page itself brings a field into view when it's written in. */
        boolean still;
        /** It can't be scrolled now. */
        boolean held;
        /** One is walking away from it: nothing on it can be touched any more. */
        boolean left;

        Scroll(@NonNull Context c) {
            super(c);
            setVerticalFadingEdgeEnabled(true);
            setFadingEdgeLength(Math.round(22 * c.getResources().getDisplayMetrics().density));
            setVerticalScrollBarEnabled(false);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            return !left && super.dispatchTouchEvent(e);
        }

        @Override
        public boolean onInterceptTouchEvent(@NonNull MotionEvent e) {
            return !held && super.onInterceptTouchEvent(e);
        }

        @Override
        public boolean onTouchEvent(@NonNull MotionEvent e) {
            return !held && super.onTouchEvent(e);
        }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(android.graphics.Rect rect) {
            return still ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
        }

        @Override
        protected float getBottomFadingEdgeStrength() {
            return 0f;
        }
    }
}
