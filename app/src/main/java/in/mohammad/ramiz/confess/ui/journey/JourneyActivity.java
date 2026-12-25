package in.mohammad.ramiz.confess.ui.journey;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.data.repo.JourneyRepository;
import in.mohammad.ramiz.confess.databinding.ActivityJourneyBinding;
import in.mohammad.ramiz.confess.databinding.ItemJourneyTaskBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The Journey: 4 weeks, 7 tasks a week (one unlocks each day), points for each, a bonus for a full
 * week and for all 28. The server checks tasks against what you actually did, so this screen only
 * shows and points the way ("Do it" opens the right place). Rewards are coming soon — and points
 * are never money.
 */
public class JourneyActivity extends BaseActivity {

    /** A tab for Home to open when we close ("feed" · "books" · "me"); Home takes it on resume. */
    @Nullable public static String pendingTab;

    private ActivityJourneyBinding b;
    @Nullable private Journey journey;
    private int shownWeek = 1;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityJourneyBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padTop(b.content);
        EdgeInsets.padBottom(b.scroll, true);
        b.back.setOnClickListener(v -> finish());
        b.rewards.setOnClickListener(v -> showRewards());

        b.letty.setAlpha(0f);
        b.letty.setTranslationY(-12f * getResources().getDisplayMetrics().density);
        b.letty.animate().alpha(1f).translationY(0f).setStartDelay(120).setDuration(Motion.PAGE).start();

        Journey cached = JourneyRepository.last();
        if (cached != null) show(cached, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Back from doing a task: count it now
        JourneyRepository.load(new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) {
                if (isFinishing() || isDestroyed()) return;
                Journey before = journey;
                show(j, before != null);
                if (before != null && j.points > before.points) {
                    Haptics.click(JourneyActivity.this);
                    Toast.makeText(JourneyActivity.this, getString(R.string.journey_earned, j.points - before.points),
                            Toast.LENGTH_SHORT).show();
                }
            }
            @Override public void onError(ApiException e) {
                if (journey == null && !isFinishing()) {
                    Toast.makeText(JourneyActivity.this, e.userMessage(JourneyActivity.this), Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void show(@NonNull Journey j, boolean animatePoints) {
        boolean first = journey == null;
        journey = j;
        if (first) shownWeek = Math.max(1, Math.min(4, j.week));

        b.chip.setText(j.finished ? getString(R.string.journey_chip_done)
                : getString(R.string.journey_chip, j.week, j.day));
        if (animatePoints) countUp(b.points, j.points);
        else b.points.setText(String.valueOf(j.points));
        b.doneCount.setText(getString(R.string.journey_done_count, j.doneCount));
        int p = j.maxPoints <= 0 ? 0 : Math.round(1000f * j.points / j.maxPoints);
        b.progress.setProgressCompat(p, animatePoints);

        // Today
        Journey.Today t = j.today;
        if (t == null) {
            b.todayKicker.setText(R.string.journey_finished_kicker);
            b.todayTitle.setText(R.string.journey_finished_title);
            b.todayHint.setText(R.string.journey_finished_body);
            b.todayPoints.setVisibility(View.GONE);
            b.todayGo.setVisibility(View.GONE);
        } else {
            b.todayKicker.setText(getString(R.string.journey_today_kicker, t.day));
            b.todayTitle.setText(t.title);
            b.todayHint.setText(t.done ? getString(R.string.journey_today_done) : t.hint);
            b.todayPoints.setVisibility(View.VISIBLE);
            b.todayPoints.setText(t.done ? "✓" : "+" + t.points);
            String key = keyOf(j, t.day);
            boolean canGo = !t.done && key != null && !"visit".equals(key);
            b.todayGo.setVisibility(canGo ? View.VISIBLE : View.GONE);
            if (canGo) b.todayGo.setOnClickListener(v -> go(key));
        }
        tabs();
        week();
    }

    @Nullable
    private static String keyOf(@NonNull Journey j, int day) {
        for (Journey.Week w : j.weeks) for (Journey.Task t : w.tasks) if (t.day == day) return t.key;
        return null;
    }

    // ── Weeks ────────────────────────────────────────────────────────────

    private void tabs() {
        Journey j = journey;
        if (j == null) return;
        b.weekTabs.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        for (Journey.Week w : j.weeks) {
            int done = 0;
            for (Journey.Task t : w.tasks) if (Journey.DONE.equals(t.state)) done++;
            boolean on = w.week == shownWeek;
            boolean locked = w.week > j.week && !j.finished;
            TextView tab = new TextView(this);
            tab.setText(getString(R.string.journey_week_tab, w.week, done));
            tab.setTextSize(13f);
            tab.setTypeface(tab.getTypeface(), on ? Typeface.BOLD : Typeface.NORMAL);
            tab.setTextColor(ContextCompat.getColor(this, on ? R.color.ink : locked ? R.color.text_muted : R.color.text_primary));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(999f);
            bg.setColor(on ? ContextCompat.getColor(this, R.color.amber) : 0x00000000);
            bg.setStroke(Math.round(d), on ? 0 : ContextCompat.getColor(this, R.color.hairline));
            tab.setBackground(bg);
            tab.setPadding(Math.round(14 * d), Math.round(8 * d), Math.round(14 * d), Math.round(8 * d));
            if (w.bonusEarned) {
                tab.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_star_small, 0, 0, 0);
                tab.setCompoundDrawablePadding(Math.round(4 * d));
                tab.setCompoundDrawableTintList(ColorStateList.valueOf(on ? ContextCompat.getColor(this, R.color.ink)
                        : ContextCompat.getColor(this, R.color.amber)));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(Math.round(8 * d));
            tab.setOnClickListener(v -> {
                if (shownWeek == w.week) return;
                Haptics.tick(this);
                shownWeek = w.week;
                tabs();
                week();
            });
            b.weekTabs.addView(tab, lp);
        }
    }

    private void week() {
        Journey j = journey;
        if (j == null || j.weeks.isEmpty()) return;
        Journey.Week w = j.weeks.get(Math.max(0, Math.min(j.weeks.size() - 1, shownWeek - 1)));
        b.weekTheme.setText(getString(R.string.journey_week_theme, w.week, w.theme));
        b.tasks.removeAllViews();
        LayoutInflater li = LayoutInflater.from(this);
        for (Journey.Task t : w.tasks) b.tasks.addView(row(li, t));
        // The week's bonus, as the last row
        ItemJourneyTaskBinding r = ItemJourneyTaskBinding.inflate(li, b.tasks, false);
        badge(r, 0, w.bonusEarned ? Journey.DONE : Journey.LOCKED, true);
        r.title.setText(getString(R.string.journey_week_bonus_title));
        r.hint.setText(w.bonusEarned ? getString(R.string.journey_week_bonus_got) : getString(R.string.journey_week_bonus_hint));
        r.points.setText("+" + w.bonus);
        r.points.setTextColor(ContextCompat.getColor(this, w.bonusEarned ? R.color.amber : R.color.text_muted));
        b.tasks.addView(r.getRoot());
    }

    @NonNull
    private View row(@NonNull LayoutInflater li, @NonNull Journey.Task t) {
        ItemJourneyTaskBinding r = ItemJourneyTaskBinding.inflate(li, b.tasks, false);
        badge(r, t.day, t.state, false);
        r.title.setText(t.title);
        boolean locked = Journey.LOCKED.equals(t.state);
        r.hint.setText(locked ? getString(R.string.journey_unlocks_day, t.day)
                : Journey.MISSED.equals(t.state) ? getString(R.string.journey_missed) : t.hint);
        r.points.setText("+" + t.points);
        boolean done = Journey.DONE.equals(t.state);
        r.points.setTextColor(ContextCompat.getColor(this, done ? R.color.amber
                : Journey.OPEN.equals(t.state) ? R.color.text_primary : R.color.text_muted));
        r.title.setTextColor(ContextCompat.getColor(this, locked || Journey.MISSED.equals(t.state)
                ? R.color.text_muted : R.color.text_primary));
        r.getRoot().setAlpha(locked ? 0.7f : 1f);
        if (Journey.OPEN.equals(t.state) && !"visit".equals(t.key)) {
            r.getRoot().setOnClickListener(v -> go(t.key));
        }
        return r.getRoot();
    }

    /** The round day badge: amber number = open today, ✓ = done, lock = later, – = missed. */
    private void badge(@NonNull ItemJourneyTaskBinding r, int day, @NonNull String state, boolean bonus) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        int amber = ContextCompat.getColor(this, R.color.amber);
        int hair = ContextCompat.getColor(this, R.color.hairline);
        float d = getResources().getDisplayMetrics().density;
        r.dayIcon.setVisibility(View.GONE);
        r.dayNo.setVisibility(View.VISIBLE);
        switch (state) {
            case Journey.DONE:
                bg.setColor(amber);
                icon(r, R.drawable.ic_check, R.color.ink);
                break;
            case Journey.OPEN:
                bg.setColor(0x1FE8A04C);
                bg.setStroke(Math.round(1.5f * d), amber);
                r.dayNo.setText(String.valueOf(day));
                r.dayNo.setTextColor(amber);
                break;
            case Journey.MISSED:
                bg.setColor(0x00000000);
                bg.setStroke(Math.round(d), hair);
                r.dayNo.setText("–");
                r.dayNo.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
                break;
            default:
                bg.setColor(0x00000000);
                bg.setStroke(Math.round(d), hair);
                if (bonus) icon(r, R.drawable.ic_star, R.color.text_muted);
                else icon(r, R.drawable.ic_lock_small, R.color.text_muted);
        }
        r.badge.setBackground(bg);
    }

    private void icon(@NonNull ItemJourneyTaskBinding r, int res, int color) {
        r.dayNo.setVisibility(View.GONE);
        r.dayIcon.setVisibility(View.VISIBLE);
        r.dayIcon.setImageResource(res);
        r.dayIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(this, color)));
    }

    // ── Doing a task ─────────────────────────────────────────────────────

    /** Open the place where the task gets done. */
    private void go(@NonNull String key) {
        Haptics.tick(this);
        switch (key) {
            case "post": Nav.compose(this); break;
            case "story":
            case "story_sticker": Nav.composeStory(this); break;
            case "follow": Nav.search(this); break;
            case "close_friend":
                startActivity(new Intent(this, in.mohammad.ramiz.confess.ui.stories.CloseFriendsActivity.class));
                break;
            case "book_follow":
            case "book_read":
                pendingTab = "books";
                finish();
                break;
            case "highlight":
                pendingTab = "me";
                finish();
                break;
            default:                                         // react · respond · story_view · story_respond
                pendingTab = "feed";
                finish();
        }
    }

    private void showRewards() {
        Haptics.tick(this);
        String note = journey != null && journey.rewards != null && journey.rewards.note != null
                ? journey.rewards.note : getString(R.string.journey_rewards_note);
        ConfessDialog.with(this)
                .icon(R.drawable.ic_gift)
                .title(R.string.journey_rewards_dialog_title)
                .body(note)
                .primary(R.string.journey_rewards_ok, ConfessDialog::dismiss)
                .show();
    }

    private void countUp(@NonNull TextView v, int to) {
        int from;
        try {
            from = Integer.parseInt(v.getText().toString());
        } catch (NumberFormatException e) {
            from = to;
        }
        if (from == to || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            v.setText(String.valueOf(to));
            return;
        }
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofInt(from, to);
        a.setDuration(700);
        a.addUpdateListener(x -> v.setText(String.valueOf((int) x.getAnimatedValue())));
        a.start();
    }
}
