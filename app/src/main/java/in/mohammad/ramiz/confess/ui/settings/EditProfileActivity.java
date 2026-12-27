package in.mohammad.ramiz.confess.ui.settings;

/** Settings, opened at my picture ({@link PicturePage}): my face, the line about me, and what only I see. */
public class EditProfileActivity extends SettingsActivity {

    @Override
    protected int opensAt() {
        return RoomView.PICTURE;
    }
}
