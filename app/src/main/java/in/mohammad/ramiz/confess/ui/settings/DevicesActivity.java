package in.mohammad.ramiz.confess.ui.settings;

/** Settings, starting at "Your devices" ({@link DevicesPage}). Links and other screens open it by this name. */
public class DevicesActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.DEVICES;
    }
}
