package in.mohammad.ramiz.confess.ui.dm;

import in.mohammad.ramiz.confess.ui.settings.RoomView;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;

/** Settings, starting at "Whispers" ({@link WhispersPage}). Pushes, links and other screens open it by this name. */
public class MessageSettingsActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.WHISPERS;
    }
}
