package in.mohammad.ramiz.confess.ui.settings;

/** Settings, starting at "Language" ({@link LanguagePage}). Links and other screens open it by this name. */
public class LanguageActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.LANGUAGE;
    }
}
