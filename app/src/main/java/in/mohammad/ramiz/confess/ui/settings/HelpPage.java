package in.mohammad.ramiz.confess.ui.settings;

import android.content.Intent;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.AppUpdates;
import in.mohammad.ramiz.confess.core.RateApp;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.ui.entry.GuidelinesActivity;
import in.mohammad.ramiz.confess.ui.home.NavBar;
import in.mohammad.ramiz.confess.ui.letty.LettyActivity;
import in.mohammad.ramiz.confess.ui.tour.Tour;
import in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity;

/** Letty: what's new, the tour, updates, telling us something, and the rules. */
final class HelpPage extends RoomPage {

    HelpPage(@NonNull SettingsActivity a) {
        super(a, RoomView.HELP);
        LinearLayout p = group(R.string.room_group_new);
        ViewRoomRowBinding fresh = door(p, R.drawable.ic_sparkles, R.string.room_new, 0, () -> WhatsNewActivity.open(a, true));
        value(fresh, BuildConfig.VERSION_NAME);
        door(p, R.drawable.ic_compass, R.string.room_tour, R.string.room_tour_sub, () -> Tour.open(a));
        door(p, R.drawable.ic_refresh, R.string.room_updates, 0, () -> AppUpdates.checkNow(a, a.root()));

        p = group(R.string.room_group_tell);
        door(p, R.drawable.ic_lightbulb, R.string.room_idea, 0, FeatureRequestActivity.class);
        door(p, R.drawable.ic_bug, R.string.room_broken, R.string.room_broken_sub, () -> a.startActivity(FeatureRequestActivity.bug(a)));
        door(p, R.drawable.ic_star, R.string.room_rate, 0, () -> RateApp.openStore(a));

        p = group(R.string.room_group_rules);
        door(p, R.drawable.ic_shield, R.string.room_guidelines, 0, GuidelinesActivity.class);
        door(p, R.drawable.ic_lock, R.string.room_privacy, 0, () -> a.openWeb("privacy"));

        if (!NavBar.lettyReal()) return;                   // only in our own test builds
        door(plate(), R.drawable.ic_letty, R.string.letty_row, R.string.letty_row_sub, () -> a.startActivity(new Intent(a, LettyActivity.class)));
    }
}
