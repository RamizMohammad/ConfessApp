package in.mohammad.ramiz.confess.ui.journey;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.data.repo.JourneyRepository;
import in.mohammad.ramiz.confess.databinding.ViewJourneyCardBinding;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * The Journey on the Me page: the day, the four weeks, today's task and the points. Stays up after the 4 weeks
 * ("Journey complete"), so the points are always one look away.
 */
public final class JourneyCard {

    private JourneyCard() { }

    /** Saved copy at once, then the fresh one. Call from onResume. */
    public static void bind(@NonNull ViewJourneyCardBinding c) {
        c.getRoot().setOnClickListener(v -> {
            Haptics.tick(v.getContext());
            Nav.journey(v.getContext());
        });
        show(c, JourneyRepository.last());
        JourneyRepository.load(new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) {
                if (c.getRoot().isAttachedToWindow()) show(c, j);
            }
            @Override public void onError(ApiException e) {
                // quiet: the line stays as it was
            }
        });
    }

    private static void show(@NonNull ViewJourneyCardBinding c, @Nullable Journey j) {
        if (j == null) return;
        Context ctx = c.getRoot().getContext();
        c.getRoot().setVisibility(View.VISIBLE);
        c.jcTitle.setText(j.finished ? ctx.getString(R.string.journey_chip_done) : ctx.getString(R.string.me_journey_of, j.day));
        c.jcPoints.setText(ctx.getResources().getQuantityString(R.plurals.me_journey_points, j.points, j.points));
        c.jcBar.set(j.day, j.finished);
        Journey.Today t = j.finished ? null : j.today;
        String all = ctx.getString(R.string.me_journey_all, j.doneCount);
        c.jcToday.setText(t == null ? all : t.done ? ctx.getString(R.string.me_journey_today_done) : t.title);
        c.jcWorth.setText(t == null ? "" : t.done ? all : ctx.getResources().getQuantityString(R.plurals.me_journey_worth, t.points, t.points));
        c.jcWorth.setVisibility(t == null ? View.GONE : View.VISIBLE);
        c.getRoot().setContentDescription(ctx.getString(R.string.journey_card_cd, j.points,
                t != null ? t.title : ctx.getString(R.string.journey_chip_done)));
    }
}
