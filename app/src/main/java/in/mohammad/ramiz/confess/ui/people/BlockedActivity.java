package in.mohammad.ramiz.confess.ui.people;

import in.mohammad.ramiz.confess.ui.settings.RoomView;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;

/** Settings, starting at "Blocked people". Links and other screens open it by this name. */
public class BlockedActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.BLOCKED;
    }
}
