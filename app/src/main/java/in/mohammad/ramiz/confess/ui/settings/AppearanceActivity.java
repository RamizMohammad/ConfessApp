package in.mohammad.ramiz.confess.ui.settings;

/** Settings, starting at "Paper and text" ({@link LookPage}). Pushes, links and other screens open it by this name. */
public class AppearanceActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.LOOK;
    }
}
