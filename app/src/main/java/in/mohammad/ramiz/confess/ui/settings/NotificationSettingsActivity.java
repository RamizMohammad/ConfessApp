package in.mohammad.ramiz.confess.ui.settings;

/** Settings, starting at "Notifications" ({@link BellPage}). Pushes, links and other screens open it by this name. */
public class NotificationSettingsActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.BELL;
    }
}
