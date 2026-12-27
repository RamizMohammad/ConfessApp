package in.mohammad.ramiz.confess.ui.settings;

/** Settings, starting at "Lock and privacy" ({@link LockPage}). Pushes, links and other screens open it by this name. */
public class SecurityActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.LOCK;
    }
}
