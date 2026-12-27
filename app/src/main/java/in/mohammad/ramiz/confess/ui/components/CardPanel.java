package in.mohammad.ramiz.confess.ui.components;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Where the panel and the paper card stand on the evening's pages (joining, unlock). The panel is as
 * high as its page wants, higher when the keyboard is up or the words are large, and never over the
 * top bar. The card floats above it, and gets out of the way when there is no room for it.
 */
public final class CardPanel {

    /** How one page wants them, in dp on an 844 high screen. */
    public static final class Stand {
        final float top, card, scale, turn;

        /** @param card how far the card's top is above the panel's; below 0: no card on this page */
        public Stand(float top, float card, float scale, float turn) {
            this.top = top;
            this.card = card;
            this.scale = scale;
            this.turn = turn;
        }
    }

    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f), LEAVE = new PathInterpolator(.3f, 0f, 1f, 1f);
    /** Somewhere else while it's still moving: it goes on from the speed it has instead of starting over. */
    private static final PathInterpolator ON = new PathInterpolator(.2f, .5f, .3f, 1f);
    /** Coming up for the first time: its first layout is done before anything moves. */
    private static final long READY = 40;

    private final View panel, steps, card;
    private final float dp;
    /** The top bar's height under the status bar (0: none). */
    private final int bar;
    private int statusBar, below, keyboard;
    @Nullable private Stand stand;
    @Nullable private View column, bottom;
    /** Down below the screen, waiting. */
    private boolean away = true;
    /** Where the panel stood before, to move the buttons along with it. */
    private int tall;
    /** The screen it was last placed on. */
    private int high, broad;
    /** Where it's going or stands already, and when it's there (uptime ms). */
    @Nullable private Stand goal;
    private float goalTop, goalRoof;
    private long until;

    public CardPanel(@NonNull View panel, @NonNull View steps, @NonNull View card, int barDp) {
        this.panel = panel;
        this.steps = steps;
        this.card = card;
        dp = panel.getResources().getDisplayMetrics().density;
        bar = Math.round(barDp * dp);
        panel.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || r - l != or - ol) v.post(() -> {
                if (v.getHeight() != high || v.getWidth() != broad) place(0);
            });
        });
    }

    /** The system bars and the keyboard, in pixels. */
    public void insets(int status, int navigation, int ime) {
        boolean moved = ime != keyboard;
        if (!moved && status == statusBar && navigation == below) return;
        statusBar = status;
        below = navigation;
        keyboard = ime;
        place(moved ? 260 : 0);
    }

    /** Stand like this for a page: {@code column} is what it says (it may scroll), {@code bottom} its buttons. */
    public void stand(@NonNull Stand to, @NonNull View column, @NonNull View bottom, boolean animate) {
        stand = to;
        this.column = column;
        this.bottom = bottom;
        place(animate ? 520 : 0);
    }

    /** Something on the page came or went. */
    public void again() {
        place(260);
    }

    public boolean keyboardUp() {
        return keyboard > below;
    }

    /** The panel goes down out of sight; the card stays. */
    public void leave() {
        stand = null;
        away = true;
        until = 0;
        panel.animate().cancel();
        panel.animate().translationY(panel.getHeight()).setInterpolator(LEAVE).setStartDelay(0).setDuration(ms(320))
                .withEndAction(() -> panel.setVisibility(View.INVISIBLE)).start();
    }

    private void place(long ms) {
        int h = panel.getHeight(), w = panel.getWidth();
        Stand s = stand;
        if (s == null || h == 0 || column == null || bottom == null) return;
        boolean sameScreen = high == h && broad == w;
        high = h;
        broad = w;
        int free = h - Math.max(below, keyboard);
        int wide = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        column.measure(wide, any);
        bottom.measure(wide, any);
        int need = column.getMeasuredHeight() + bottom.getMeasuredHeight() + Math.round(8 * dp);
        float roof = statusBar + bar + 8 * dp;
        float top = s.top * dp + Math.max(0f, statusBar - 44 * dp) + Math.max(0f, Math.min(64f, (h / dp - 844) * .5f)) * dp;
        top = Math.max(roof, Math.min(top, free - need));

        int now = Math.max(1, Math.round(free - top)), before = tall == 0 ? now : tall;
        tall = now;
        ViewGroup.LayoutParams lp = steps.getLayoutParams();
        lp.height = now;
        steps.setLayoutParams(lp);                           // measured above with other limits: always lay out again

        if (!away && sameScreen && s == goal && before == now && top == goalTop && roof == goalRoof) return;   // on its way there already
        long time = android.os.SystemClock.uptimeMillis();
        boolean moving = time < until;
        if (moving) ms = Math.max(ms, until - time);
        PathInterpolator curve = moving ? ON : MOVE;
        long after = away && ms(ms) > 0 ? READY : 0, cardMs = ms == 520 ? 600 : ms;
        goal = s;
        goalTop = top;
        goalRoof = roof;
        until = ms(ms) == 0 ? 0 : time + after + cardMs;
        if (away) {
            panel.setTranslationY(ms > 0 ? h : top);
            before = now;
            away = false;
        }
        panel.setVisibility(View.VISIBLE);
        panel.animate().cancel();
        bottom.animate().cancel();
        if (ms(ms) == 0) {
            panel.setTranslationY(top);
            bottom.setTranslationY(0f);
        } else {
            panel.animate().translationY(top).setInterpolator(curve).setStartDelay(after).setDuration(ms).start();
            if (before != now) {                             // the buttons glide too instead of jumping to the new end
                bottom.setTranslationY(bottom.getTranslationY() + before - now);
            }
            if (bottom.getTranslationY() != 0f) {
                bottom.animate().translationY(0f).setInterpolator(curve).setDuration(ms).start();
            }
        }
        card(s, top, roof, w, cardMs, curve);
    }

    private void card(@NonNull Stand s, float top, float roof, int w, long ms, @NonNull PathInterpolator curve) {
        if (s.card < 0) return;
        float tallCard = 146 * dp, y = top - s.card * dp, scale = s.scale;
        if (y + tallCard * (1 - scale) / 2 < roof) {         // not enough room: smaller, right under the bar
            scale = Math.min(scale, (top + 10 * dp - roof) / tallCard);
            y = roof - tallCard * (1 - scale) / 2;
        }
        boolean fits = scale >= .55f;
        float x = (w - 262 * dp) / 2;
        card.animate().cancel();
        if (ms(ms) == 0 || card.getVisibility() != View.VISIBLE) {
            card.setTranslationX(x);
            card.setTranslationY(y);
            card.setRotation(s.turn);
            card.setScaleX(Math.max(.55f, scale));
            card.setScaleY(Math.max(.55f, scale));
            card.setAlpha(fits ? 1f : 0f);
            return;
        }
        card.animate().translationX(x).translationY(y).rotation(s.turn).scaleX(Math.max(.55f, scale)).scaleY(Math.max(.55f, scale))
                .alpha(fits ? 1f : 0f).setInterpolator(curve).setStartDelay(0).setDuration(ms).start();
    }

    /** The card comes out for the first time: up from the panel's edge. */
    public void deal() {
        float x = card.getTranslationX(), y = card.getTranslationY(), turn = card.getRotation(), scale = card.getScaleX(), alpha = card.getAlpha();
        card.setVisibility(View.VISIBLE);
        if (ms(1) == 0) return;
        card.setTranslationX(x + 56 * dp);
        card.setTranslationY(y + 190 * dp);
        card.setRotation(-14f);
        card.setScaleX(.6f);
        card.setScaleY(.6f);
        card.setAlpha(0f);
        until = Math.max(until, android.os.SystemClock.uptimeMillis() + READY + 600);
        card.animate().translationX(x).translationY(y).rotation(turn).scaleX(scale).scaleY(scale).alpha(alpha)
                .setInterpolator(MOVE).setStartDelay(READY).setDuration(600).start();
    }

    private static long ms(long wanted) {
        return ValueAnimator.areAnimatorsEnabled() ? wanted : 0;
    }
}
