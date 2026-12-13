package in.mohammad.ramiz.confess.ui.letty;

import android.os.Bundle;

import androidx.fragment.app.FragmentContainerView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;

/**
 * Letty on her own screen (Settings → Letty). The screen itself is {@link LettyFragment} — the same
 * one Home shows as its swipeable Letty page. Closing this screen forgets the chat.
 */
public class LettyActivity extends BaseActivity {

    private static final String TAG = "letty";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FragmentContainerView box = new FragmentContainerView(this);
        box.setId(R.id.letty_container);
        box.setBackgroundColor(getColor(R.color.ink));
        setContentView(box);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .setReorderingAllowed(true)
                    .add(R.id.letty_container, LettyFragment.standalone(), TAG)
                    .commit();
        }
    }
}
