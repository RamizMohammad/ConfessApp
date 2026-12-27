package in.mohammad.ramiz.confess.ui.settings;

/** Settings, starting at "Bottom bar" ({@link BarPage}). Pushes, links and other screens open it by this name. */
public class NavBarSettingsActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.BAR;
    }
}
