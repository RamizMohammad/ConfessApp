package in.mohammad.ramiz.confess.ui.dm;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.databinding.ViewFirstDayBinding;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The chat of an account on its first day, which can't start new chats yet. The candle is the wait: it
 * burns down with it, and when it's out the chat opens. Below it, from when, why, and who can hear from
 * them already.
 */
final class FirstDay {

    /** The candle's wax in dp: nearly there, and a whole wait. */
    private static final float SHORT = 34, TALL = 214;

    private final Context ctx;
    private final ViewFirstDayBinding v;
    private final View glow;
    private final int hours;
    private final long ends;
    private final Runnable over;
    private final float dp;
    private final Runnable tick = this::tick;
    private boolean shown;

    /**
     * @param glow  the chat's candlelight: it moves behind this flame
     * @param over  the wait is done
     */
    FirstDay(@NonNull ViewFirstDayBinding v, @NonNull View glow, @NonNull String alias, int hours, @NonNull Runnable over) {
        this.v = v;
        this.glow = glow;
        this.hours = hours;
        this.over = over;
        ctx = v.getRoot().getContext();
        dp = ctx.getResources().getDisplayMetrics().density;
        ends = NewHere.ends(hours);
        int day = NewHere.day(ends);
        v.dayTitle.setText(day < 0 ? ctx.getResources().getQuantityString(R.plurals.dm_first_hours, hours, alias, hours)
                : ctx.getString(day == 0 ? R.string.dm_first_today : R.string.dm_first_tomorrow, alias, NewHere.clock(ctx, ends)));
        v.dayLeft.setVisibility(ends > 0 ? View.VISIBLE : View.GONE);
        Me me = SessionManager.get().cachedMe();
        boolean followed = me != null && me.followers > 0;
        v.dayFollowers.setVisibility(followed ? View.VISIBLE : View.GONE);
        if (!followed) v.dayWords.setPadding(v.dayWords.getPaddingLeft(), v.dayWords.getPaddingTop(), v.dayWords.getPaddingRight(), Math.round(84 * dp));
        v.dayFollowers.setOnClickListener(x -> Nav.people(ctx, true));

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glow.getLayoutParams();
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, 0, 0, 0);
        glow.setLayoutParams(lp);
        glow.animate().cancel();
        glow.setAlpha(0f);
        v.dayCandle.setLit(false);
        v.dayRoom.addOnLayoutChangeListener((x, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot || t != ot) v.dayRoom.post(this::stand);
        });
    }

    /** The page is in front: the candle has burned on meanwhile. */
    void start() {
        tick();
    }

    void stop() {
        v.getRoot().removeCallbacks(tick);
    }

    private void tick() {
        stop();
        if (ends <= 0) return;
        long left = ends - System.currentTimeMillis();
        if (left <= 0) {
            over.run();
            return;
        }
        long min = (left + 59_999) / 60_000, h = min / 60;
        String time = h == 0 ? ctx.getString(R.string.dm_min, min) : min % 60 == 0 ? ctx.getString(R.string.dm_hours, h)
                : ctx.getString(R.string.dm_hours, h) + " " + ctx.getString(R.string.dm_min, min % 60);
        v.dayLeft.setText(ctx.getString(R.string.dm_first_left, time));
        if (shown) stand();
        v.getRoot().postDelayed(tick, left - (min - 1) * 60_000 + 50);          // when the next minute is up
    }

    /** As tall as the time that's left, as far as there's room; its light behind the flame. */
    private void stand() {
        int room = v.dayRoom.getHeight();
        if (room == 0 || !v.dayRoom.isAttachedToWindow()) return;
        boolean fits = room > 130 * dp;                       // very large text on a small phone: the words come first
        v.dayCandle.setVisibility(fits ? View.VISIBLE : View.INVISIBLE);
        float share = ends <= 0 ? .6f : Math.min(1f, (ends - System.currentTimeMillis()) / (hours * 3_600_000f));
        float most = Math.min(TALL, room / dp - 12 - 72), wax = Math.max(Math.min(SHORT, most), most * share);
        v.dayCandle.setWax(wax, shown);
        int[] at = new int[2], page = new int[2];
        v.dayRoom.getLocationInWindow(at);
        ((View) glow.getParent()).getLocationInWindow(page);
        float flame = at[1] - page[1] + room - (12 + wax + 34) * dp;
        glow.setTranslationY(flame - glow.getHeight() / 2f);
        if (shown) return;
        shown = true;
        v.dayCandle.light();
        if (!Motion.enabled()) {
            glow.setAlpha(1f);
            return;
        }
        glow.setScaleX(.5f);
        glow.setScaleY(.5f);
        glow.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(900).setInterpolator(Motion.ARRIVE).withLayer().start();
        Motion.rise(v.dayWords);
        if (v.dayFollowers.getVisibility() == View.VISIBLE) Motion.rowUp(v.dayFollowers, 26 * dp, 200, 460);
    }
}
