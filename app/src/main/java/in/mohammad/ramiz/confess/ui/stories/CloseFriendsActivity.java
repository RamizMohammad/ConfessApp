package in.mohammad.ramiz.confess.ui.stories;

import in.mohammad.ramiz.confess.ui.settings.RoomView;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;

/** Settings, starting at "Close friends". The story editor, the Journey and other screens open it by this name. */
public class CloseFriendsActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.FRIENDS;
    }
}
