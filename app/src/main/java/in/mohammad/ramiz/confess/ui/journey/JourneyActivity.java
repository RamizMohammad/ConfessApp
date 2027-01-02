package in.mohammad.ramiz.confess.ui.journey;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.data.repo.JourneyRepository;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ActivityJourneyBinding;
import in.mohammad.ramiz.confess.databinding.ItemJourneyDayBinding;
import in.mohammad.ramiz.confess.databinding.ViewJourneyWeekBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.stories.CloseFriendsActivity;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The Journey: 4 weeks, 7 tasks a week (one unlocks each day), points for each, a bonus for a full
 * week and for all 28. The server checks tasks against what you actually did, so this screen only
 * shows and points the way (its button opens the right place). Rewards are coming soon, and points
 * are never money.
 *
 * It's outside, in Home's valley: a lantern for every day ({@link WayView}), and the page over it. Back from doing
 * today's task its lantern goes on and the card says so.
 */
public class JourneyActivity extends BaseActivity {

    /** A tab for Home to open when we close ("feed" · "books" · "me"); Home takes it on resume. */
    @Nullable public static String pendingTab;

    private static final String STATE_WEEK = "journey_week";
    private static final float BAR = 48, TABS = 46, GONE = 250;

    private ActivityJourneyBinding b;
    @Nullable private Journey journey;
    private final TextView[] tabs = new TextView[WayView.WEEKS];
    private final ViewJourneyWeekBinding[] weeks = new ViewJourneyWeekBinding[WayView.WEEKS];
    /** 1 to 4; 0 = not known yet. */
    private int shown;
    private int top, foot, points;
    private float dp;
    private boolean entered;
    @Nullable private ValueAnimator counting;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        b = ActivityJourneyBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        dp = getResources().getDisplayMetrics().density;
        b.sky.onlyFar();
        b.way.setSky(b.sky);
        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        boolean dark = ThemeTokens.superDark();
        b.card.setBackgroundResource(dark ? R.drawable.bg_panel_card_dark : R.drawable.bg_panel_card);
        if (dark) {
            for (TextView t : new TextView[]{b.words, b.doneWords}) t.setTextColor(0xFFF3EDE2);
            for (TextView t : new TextView[]{b.kind, b.hint, b.doneHint}) t.setTextColor(0xFFA29EAA);
        }
        Drawable star = ContextCompat.getDrawable(this, R.drawable.ic_star);
        if (star != null) {
            star = star.mutate();
            star.setTint(0xFFFFD28A);
            star.setBounds(0, 0, px(16), px(16));
            b.purse.setCompoundDrawablesRelative(star, null, null, null);
        }
        for (int i = 0; i < tabs.length; i++) {
            int week = i + 1;
            TextView t = tabs[i] = (TextView) getLayoutInflater().inflate(R.layout.view_journey_tab, b.tabs, false);
            t.setText(getString(R.string.journey_week, week));
            t.setOnClickListener(v -> week(week, true));
            b.tabs.addView(t);
        }
        b.scroll.setOnWeek(by -> {
            if (shown > 0) week(shown + by, true);
        });
        b.scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> {
            b.scene.setTranslationY(-.5f * y);
            b.way.setVeil(y / (GONE * dp) - .15f);
        });

        b.plate.setClipToOutline(true);
        gift(b.rewards);

        ViewCompat.setOnApplyWindowInsetsListener(b.root, (v, all) -> {
            Insets bars = all.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            top = bars.top;
            foot = bars.bottom;
            place();
            return all;
        });
        b.root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol) v.post(this::place);
        });

        shown = state == null ? 0 : state.getInt(STATE_WEEK, 0);
        entered = state != null;
        Journey cached = JourneyRepository.last();
        if (cached != null) came(cached);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_WEEK, shown);
    }

    @Override
    protected void onResume() {
        super.onResume();
        b.sky.refresh();                                           // maybe it's evening by now
        b.way.refresh();
        load();
    }

    /** Opened, or back from doing a task: the server counts it now. */
    private void load() {
        JourneyRepository.load(new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) {
                if (!isFinishing() && !isDestroyed()) came(j);
            }

            @Override public void onError(ApiException e) {
                if (journey == null && !isFinishing() && !isDestroyed()) trouble(e);
            }
        });
    }

    /** Everything under the title stands where the real status bar lets it. */
    private void place() {
        int wide = b.root.getWidth() > 0 ? b.root.getWidth() : getResources().getDisplayMetrics().widthPixels;
        b.sky.setBar(top);
        b.sky.setTranslationY(-b.sky.above(34, wide));
        b.way.setBar(top);
        b.topBar.setPadding(b.topBar.getPaddingLeft(), top, b.topBar.getPaddingRight(), 0);
        above(b.tabs, top + px(BAR));
        int start = top + px(BAR + TABS);
        above(b.scroll, start);
        // The card lies at the edge of the valley. (setBar above is already known to down())
        b.content.setPadding(b.content.getPaddingLeft(), Math.max(px(40), Math.round(b.way.down(WayView.CARD, wide)) - start), b.content.getPaddingRight(),
                foot + px(36));
    }

    private static void above(@NonNull View v, int margin) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        if (lp.topMargin == margin) return;
        lp.topMargin = margin;
        v.setLayoutParams(lp);
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    // ── What the server says ─────────────────────────────────────────────────

    private void came(@NonNull Journey j) {
        Journey before = journey;
        journey = j;
        boolean first = before == null;
        int now = Math.max(1, Math.min(WayView.WEEKS, j.week));
        // Today's task was open a moment ago and is done now: that is worth seeing
        boolean justDone = !first && before.today != null && !before.today.done && j.today != null && j.today.done && j.today.day == before.today.day;
        if (first) {
            if (shown == 0) shown = now;
            show(shown, false);
            b.way.go(shown, false);
            today(j, false);
            fill(j);
            b.way.set(j);
            number(j.points, false);
            arrive();
            return;
        }
        if (!justDone) {
            today(j, false);
            fill(j);
            b.way.set(j);
            number(j.points, j.points > before.points);
        } else {
            b.scroll.smoothScrollTo(0, 0);
            if (shown != now) week(now, true);
            b.root.postDelayed(() -> {
                if (isDestroyed()) return;
                today(j, true);
                fill(j);
                b.way.set(j);
                b.way.celebrate();
                number(j.points, true);
                Haptics.click(this);
            }, Motion.enabled() ? 420 : 0);
        }
        if (j.points > before.points) Say.ok(this, getString(R.string.journey_earned, j.points - before.points));
    }

    /** The lanterns go on one after the other, and the page comes up. */
    private void arrive() {
        View[] parts = {b.card, b.weeks, b.soFar};
        for (View v : parts) v.setVisibility(View.VISIBLE);
        b.purse.setVisibility(View.VISIBLE);
        boolean moves = !entered && Motion.enabled();
        entered = true;
        if (!moves) return;
        b.way.putOut(shown);
        for (View v : parts) {
            v.setAlpha(0f);
            v.setTranslationY(px(34));
        }
        OneShotPreDrawListener.add(b.root, () -> {
            for (int i = 0; i < parts.length; i++) {
                parts[i].animate().alpha(1f).translationY(0f).setStartDelay(120 + 70L * i).setDuration(600).setInterpolator(Motion.ARRIVE).start();
            }
            b.root.postDelayed(() -> {
                if (!isDestroyed()) b.way.light(shown);
            }, 260);
        });
    }

    /** No Journey yet, and it can't be fetched: the card says why. */
    private void trouble(@NonNull ApiException e) {
        b.card.setVisibility(View.VISIBLE);
        b.kind.setVisibility(View.GONE);
        b.hint.setVisibility(View.GONE);
        b.words.setText(e.userMessage(this));
        b.go.setVisibility(View.VISIBLE);
        b.go.setText(R.string.action_retry);
        b.go.setOnClickListener(v -> load());
    }

    // ── Today ────────────────────────────────────────────────────────────────

    private void today(@NonNull Journey j, boolean animate) {
        Journey.Today t = j.today;
        boolean over = j.finished || t == null, done = !over && t.done;
        b.kind.setVisibility(View.VISIBLE);
        b.hint.setVisibility(View.VISIBLE);
        b.go.setVisibility(View.GONE);
        if (over) {
            b.kind.setText(R.string.journey_over);
            b.words.setText(j.doneCount >= WayView.WEEKS * WayView.DAYS ? R.string.journey_over_all : R.string.journey_over_some);
            b.hint.setText(getString(R.string.journey_over_hint, j.points));
        } else {
            b.kind.setText(getString(R.string.journey_today, t.day));
            b.words.setText(t.title);
            b.hint.setText(getString(R.string.journey_today_hint, t.hint, t.points));
            String key = key(j, t.day);
            if (key != null && !"visit".equals(key)) {
                // Done: the button goes with the words, so that the card keeps its height while they change
                b.go.setVisibility(done && !animate ? View.GONE : View.VISIBLE);
                b.go.setText(words(key));
                b.go.setOnClickListener(v -> go(key));
                b.go.setEnabled(!done);
            }
            b.doneHint.setText(t.day < WayView.WEEKS * WayView.DAYS ? getString(R.string.journey_done_next, t.day + 1) : getString(R.string.journey_done_last));
        }
        b.task.animate().cancel();
        b.done.animate().cancel();
        b.tick.animate().cancel();
        if (!done || !animate || !Motion.enabled()) {
            b.task.setVisibility(done ? View.INVISIBLE : View.VISIBLE);
            b.done.setVisibility(done ? View.VISIBLE : View.INVISIBLE);
            for (View v : new View[]{b.task, b.done}) {
                v.setAlpha(1f);
                v.setTranslationY(0f);
            }
            b.tick.setScaleX(1f);
            b.tick.setScaleY(1f);
            return;
        }
        b.task.animate().alpha(0f).translationY(-px(16)).setDuration(250).withEndAction(() -> b.task.setVisibility(View.INVISIBLE)).start();
        b.done.setVisibility(View.VISIBLE);
        b.done.setAlpha(0f);
        b.done.setTranslationY(px(16));
        b.done.animate().alpha(1f).translationY(0f).setStartDelay(80).setDuration(450).setInterpolator(Motion.ARRIVE).start();
        b.tick.setScaleX(.4f);
        b.tick.setScaleY(.4f);
        b.tick.animate().scaleX(1f).scaleY(1f).setStartDelay(180).setDuration(450).setInterpolator(Motion.SPRING).start();
        b.card.announceForAccessibility(getString(R.string.journey_done_today));
    }

    @Nullable
    private static String key(@NonNull Journey j, int day) {
        for (Journey.Week w : j.weeks) for (Journey.Task t : w.tasks) if (t.day == day) return t.key;
        return null;
    }

    /** What the button says: where the task gets done (the side menu says it the same way). */
    @StringRes
    private static int words(@NonNull String key) {
        switch (key) {
            case "post": return R.string.panel_task_post;
            case "story":
            case "story_sticker": return R.string.panel_task_story;
            case "follow": return R.string.panel_task_people;
            case "close_friend": return R.string.panel_task_friend;
            case "book_follow":
            case "book_read": return R.string.panel_task_books;
            case "highlight": return R.string.panel_task_me;
            default: return R.string.panel_task_feed;
        }
    }

    /** Points, at the top and below. */
    private void number(int to, boolean animate) {
        if (counting != null) counting.cancel();
        int from = points;
        points = to;
        b.purse.setContentDescription(getString(R.string.journey_points_cd, to));
        if (!animate || !Motion.enabled() || from == to) {
            write(to);
            return;
        }
        ValueAnimator a = counting = ValueAnimator.ofInt(from, to);
        a.setDuration(700);
        a.setInterpolator(Motion.ARRIVE);
        a.addUpdateListener(v -> write((int) v.getAnimatedValue()));
        a.start();
    }

    private void write(int n) {
        String t = String.valueOf(n);
        b.purse.setText(t);
        b.points.setText(t);
    }

    // ── The weeks ────────────────────────────────────────────────────────────

    private void week(int to, boolean animate) {
        if (journey == null || to < 1 || to > WayView.WEEKS || to == shown || weeks[to - 1] == null) return;
        Haptics.tick(this);
        int from = shown;
        shown = to;
        b.way.go(to, animate);
        show(to, animate);
        View was = weeks[from - 1].getRoot(), now = weeks[to - 1].getRoot();
        was.animate().cancel();
        now.animate().cancel();
        was.setVisibility(View.INVISIBLE);
        now.setVisibility(View.VISIBLE);
        now.setAlpha(1f);
        now.setTranslationX(0f);
        if (!animate || !Motion.enabled()) return;
        now.setAlpha(0f);
        now.setTranslationX(px(to > from ? 44 : -44));
        now.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(Motion.ARRIVE).start();
    }

    /** Its name is the lighter, bigger one. */
    private void show(int week, boolean animate) {
        for (int i = 0; i < tabs.length; i++) {
            TextView t = tabs[i];
            boolean on = i == week - 1;
            float size = on ? 1.14f : 1f;
            t.setTextColor(on ? 0xFFFFF8EE : 0xFFBFAEB2);
            t.setSelected(on);
            t.animate().cancel();
            if (animate && Motion.enabled()) t.animate().scaleX(size).scaleY(size).setDuration(300).setInterpolator(Motion.ARRIVE).start();
            else {
                t.setScaleX(size);
                t.setScaleY(size);
            }
        }
    }

    /** All four weeks, and what stands under them. */
    private void fill(@NonNull Journey j) {
        b.days.setText(String.valueOf(j.doneCount));
        LayoutInflater in = getLayoutInflater();
        for (int i = 0; i < weeks.length && i < j.weeks.size(); i++) {
            Journey.Week w = j.weeks.get(i);
            if (weeks[i] == null) {
                weeks[i] = ViewJourneyWeekBinding.inflate(in, b.weeks, false);
                weeks[i].plate.setClipToOutline(true);
                weeks[i].getRoot().setVisibility(i == shown - 1 ? View.VISIBLE : View.INVISIBLE);
                b.weeks.addView(weeks[i].getRoot(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            ViewJourneyWeekBinding v = weeks[i];
            int done = 0;
            for (Journey.Task t : w.tasks) if (Journey.DONE.equals(t.state)) done++;
            v.theme.setText(w.theme);
            v.count.setText(getString(R.string.journey_of_seven, done));
            while (v.plate.getChildCount() < w.tasks.size() + 1) ItemJourneyDayBinding.inflate(in, v.plate, true);
            for (int k = 0; k < w.tasks.size(); k++) day(ItemJourneyDayBinding.bind(v.plate.getChildAt(k)), w.tasks.get(k));
            bonus(ItemJourneyDayBinding.bind(v.plate.getChildAt(w.tasks.size())), w);
        }
    }

    private void day(@NonNull ItemJourneyDayBinding r, @NonNull Journey.Task t) {
        boolean done = Journey.DONE.equals(t.state), open = Journey.OPEN.equals(t.state), missed = Journey.MISSED.equals(t.state), visit = "visit".equals(t.key);
        r.title.setText(t.title);
        r.hint.setText(done ? getString(R.string.journey_state_done) : missed ? getString(visit ? R.string.journey_state_missed : R.string.journey_state_over)
                : open ? t.hint : getString(R.string.journey_state_opens, t.day));
        r.worth.setText(getString(R.string.journey_worth, t.points));
        r.number.setText(String.valueOf(t.day));
        look(r, done ? R.drawable.ic_check : missed ? R.drawable.ic_minus : open ? 0 : R.drawable.ic_lock_small, done, open);
        boolean goes = open && !visit;
        r.chevron.setVisibility(goes ? View.VISIBLE : View.INVISIBLE);
        r.row.setOnClickListener(goes ? v -> go(t.key) : null);
        r.row.setClickable(goes);
    }

    private void bonus(@NonNull ItemJourneyDayBinding r, @NonNull Journey.Week w) {
        r.title.setText(R.string.journey_all_seven);
        r.hint.setText(w.bonusEarned ? R.string.journey_light_on : R.string.journey_light_off);
        r.worth.setText(getString(R.string.journey_worth, w.bonus));
        look(r, w.bonusEarned ? R.drawable.ic_check : R.drawable.ic_gift, w.bonusEarned, false);
        if (!w.bonusEarned) r.icon.setImageTintList(ColorStateList.valueOf(0xFFC9A27A));
        r.chevron.setVisibility(View.INVISIBLE);
        r.row.setClickable(false);
    }

    /** The round badge: a tick on amber = done, the day's number = open, a dash = missed, a lock = later. */
    private void look(@NonNull ItemJourneyDayBinding r, @DrawableRes int icon, boolean done, boolean open) {
        int quiet = ContextCompat.getColor(this, R.color.text_muted), amber = ContextCompat.getColor(this, R.color.amber_light);
        r.badge.setBackgroundTintList(ColorStateList.valueOf(done ? ContextCompat.getColor(this, R.color.amber) : open ? 0x2EE8A04C : 0x12FFFFFF));
        r.icon.setVisibility(icon == 0 ? View.GONE : View.VISIBLE);
        r.number.setVisibility(icon == 0 ? View.VISIBLE : View.GONE);
        if (icon != 0) r.icon.setImageResource(icon);
        r.icon.setImageTintList(ColorStateList.valueOf(done ? 0xFF1B1A20 : quiet));
        r.number.setTextColor(amber);
        boolean bright = done || open;
        r.title.setTextColor(ContextCompat.getColor(this, bright ? R.color.text_primary : R.color.text_secondary));
        r.hint.setTextColor(bright ? ContextCompat.getColor(this, R.color.text_secondary) : quiet);
        r.worth.setTextColor(done ? amber : open ? ContextCompat.getColor(this, R.color.text_soft) : quiet);
    }

    private void gift(@NonNull ItemJourneyDayBinding r) {
        r.title.setText(R.string.journey_rewards_title);
        r.hint.setText(R.string.journey_rewards_sub);
        r.number.setVisibility(View.GONE);
        r.icon.setVisibility(View.VISIBLE);
        r.icon.setImageResource(R.drawable.ic_gift);
        r.icon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, R.color.amber_light)));
        r.badge.setBackgroundTintList(ColorStateList.valueOf(0x24E8A04C));
        r.worth.setVisibility(View.GONE);
        r.row.setOnClickListener(v -> showRewards());
    }

    // ── Doing a task ─────────────────────────────────────────────────────────

    /** Open the place where the task gets done. */
    private void go(@NonNull String key) {
        Haptics.tick(this);
        switch (key) {
            case "post": Nav.compose(this); break;
            case "story":
            case "story_sticker": Nav.composeStory(this); break;
            case "follow": Nav.search(this); break;
            case "close_friend": startActivity(new Intent(this, CloseFriendsActivity.class)); break;
            case "book_follow":
            case "book_read":
                pendingTab = "books";
                finish();
                break;
            case "highlight":
                pendingTab = "me";
                finish();
                break;
            default:                                               // react, respond, story_view, story_respond
                pendingTab = "feed";
                finish();
        }
    }

    private void showRewards() {
        Haptics.tick(this);
        Journey.Rewards r = journey == null ? null : journey.rewards;
        // While they're still coming we say it ourselves, in the reader's language
        String note = r == null || r.note == null || "coming_soon".equals(r.status) ? getString(R.string.journey_rewards_note) : r.note;
        ConfessDialog.with(this)
                .icon(R.drawable.ic_gift)
                .title(R.string.journey_rewards_dialog_title)
                .body(note)
                .single()
                .primary(R.string.journey_rewards_ok, ConfessDialog::dismiss)
                .show();
    }

    @Override
    protected void onDestroy() {
        if (counting != null) counting.cancel();
        super.onDestroy();
    }
}
