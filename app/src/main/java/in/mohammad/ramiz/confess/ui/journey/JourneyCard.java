package in.mohammad.ramiz.confess.ui.journey;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.data.repo.JourneyRepository;
import in.mohammad.ramiz.confess.databinding.ViewJourneyCardBinding;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * The Journey's progress card on the Me page: points, the whole-journey bar, this week's 7 days and
 * today's task. Stays up after the 4 weeks ("complete"), so the points are always one look away.
 */
public final class JourneyCard {

    private JourneyCard() { }

    /** Saved copy at once, then the fresh one. Call from onResume. */
    public static void bind(@NonNull ViewJourneyCardBinding c) {
        c.getRoot().setOnClickListener(v -> {
            Haptics.tick(v.getContext());
            Nav.journey(v.getContext());
        });
        show(c, JourneyRepository.last(), false);
        JourneyRepository.load(new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) {
                if (c.getRoot().isAttachedToWindow()) show(c, j, true);
            }
            @Override public void onError(ApiException e) {
                // quiet: the card stays as it was
            }
        });
    }

    private static void show(@NonNull ViewJourneyCardBinding c, @Nullable Journey j, boolean animate) {
        if (j == null) return;
        Context ctx = c.getRoot().getContext();
        c.getRoot().setVisibility(View.VISIBLE);
        c.jcWhen.setText(j.finished ? ctx.getString(R.string.journey_chip_done)
                : ctx.getString(R.string.journey_chip, j.week, j.day));
        c.jcPoints.setText(String.valueOf(j.points));
        int p = j.maxPoints <= 0 ? 0 : Math.round(1000f * j.points / j.maxPoints);
        c.jcProgress.setProgressCompat(p, animate);

        Journey.Today t = j.finished ? null : j.today;
        if (t == null) {
            c.jcToday.setText(ctx.getString(R.string.journey_card_done, j.doneCount));
            c.jcTodayPoints.setVisibility(View.GONE);
        } else {
            c.jcToday.setText(t.done ? ctx.getString(R.string.journey_card_today_done)
                    : ctx.getString(R.string.journey_card_today, t.title));
            c.jcTodayPoints.setVisibility(View.VISIBLE);
            c.jcTodayPoints.setText(t.done ? "✓" : "+" + t.points);
        }
        days(c, j);
        c.getRoot().setContentDescription(ctx.getString(R.string.journey_card_cd, j.points,
                t != null ? t.title : ctx.getString(R.string.journey_chip_done)));
    }

    /** This week's 7 days as dots, the day number under each. */
    private static void days(@NonNull ViewJourneyCardBinding c, @NonNull Journey j) {
        LinearLayout row = c.jcDays;
        row.removeAllViews();
        if (j.weeks.isEmpty()) return;
        int wi = Math.max(0, Math.min(j.weeks.size() - 1, (j.finished ? j.weeks.size() : j.week) - 1));
        Journey.Week w = j.weeks.get(wi);
        Context ctx = row.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        int amber = ContextCompat.getColor(ctx, R.color.amber);
        int hair = ContextCompat.getColor(ctx, R.color.hairline);
        for (Journey.Task task : w.tasks) {
            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);

            View dot = new View(ctx);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            String st = task.state == null ? Journey.LOCKED : task.state;
            switch (st) {
                case Journey.DONE:
                    bg.setColor(amber);
                    break;
                case Journey.OPEN:
                    bg.setColor(0x1FE8A04C);
                    bg.setStroke(Math.round(2 * d), amber);
                    break;
                case Journey.MISSED:
                    bg.setColor(0x00000000);
                    bg.setStroke(Math.round(d), hair, 3 * d, 2 * d);
                    break;
                default:
                    bg.setColor(0x00000000);
                    bg.setStroke(Math.round(d), hair);
            }
            dot.setBackground(bg);
            int s = Math.round(18 * d);
            col.addView(dot, new LinearLayout.LayoutParams(s, s));

            TextView n = new TextView(ctx);
            n.setText(String.valueOf(task.day));
            n.setTextSize(10f);
            n.setTextColor(ContextCompat.getColor(ctx, Journey.OPEN.equals(st) ? R.color.amber : R.color.text_muted));
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            nl.topMargin = Math.round(4 * d);
            col.addView(n, nl);

            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
    }
}
