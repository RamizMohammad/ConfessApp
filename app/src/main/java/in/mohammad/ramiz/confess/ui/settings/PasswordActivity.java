package in.mohammad.ramiz.confess.ui.settings;

/**
 * Settings, starting at the password ({@link PasswordPage}). Letty and links open it by this name; without a mode it
 * changes the password there is, or sets the first one.
 */
public class PasswordActivity extends SettingsActivity {

    public static final String EXTRA_MODE = "mode";
    public static final String MODE_SET = "set";
    public static final String MODE_CHANGE = "change";

    @Override
    protected int opensAt() {
        return RoomView.PASSWORD;
    }
}
