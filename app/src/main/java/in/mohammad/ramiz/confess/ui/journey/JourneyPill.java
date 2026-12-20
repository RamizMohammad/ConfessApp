package in.mohammad.ramiz.confess.ui.journey;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.data.repo.JourneyRepository;
import in.mohammad.ramiz.confess.ui.nav.Nav;

/**
 * The "today's task" card (feed, Settings): "Day 3 · Follow 2 people · +15", or "done · N points";
 * gone until it loads and once the Journey is over. Tap → the Journey.
 */
public final class JourneyPill {

    private JourneyPill() { }

    /** Show the saved copy at once, then the fresh one. Call from onResume. */
    public static void bind(@NonNull View pill, @NonNull TextView text, @NonNull TextView points) {
        pill.setOnClickListener(v -> {
            Haptics.tick(v.getContext());
            Nav.journey(v.getContext());
        });
        show(pill, text, points, JourneyRepository.last());
        JourneyRepository.load(new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) {
                if (pill.isAttachedToWindow()) show(pill, text, points, j);
            }
            @Override public void onError(ApiException e) {
                // quiet: the card stays as it was
            }
        });
    }

    private static void show(@NonNull View pill, @NonNull TextView text, @NonNull TextView points,
                             @Nullable Journey j) {
        if (j == null) return;
        Journey.Today t = j.today;
        if (j.finished || t == null) {
            pill.setVisibility(View.GONE);
            return;
        }
        if (t.done) {
            text.setText(pill.getContext().getString(R.string.journey_pill_done, j.points));
            points.setText("✓");
        } else {
            text.setText(pill.getContext().getString(R.string.journey_pill_today, t.day, t.title));
            points.setText("+" + t.points);
        }
        pill.setContentDescription(pill.getContext().getString(R.string.journey_pill_cd, t.title));
        pill.setVisibility(View.VISIBLE);
    }
}
