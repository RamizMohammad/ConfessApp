package in.mohammad.ramiz.confess.ui.dm;

import android.os.Bundle;

import androidx.fragment.app.FragmentContainerView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;

/**
 * Whispers on its own screen: the requests box ({@link #EXTRA_REQUESTS}), and Messages opened from
 * a notification, a profile or Settings. The screen itself is {@link MessagesFragment} — the same
 * one Home shows as its swipeable Whispers page.
 */
public class MessagesActivity extends BaseActivity {

    public static final String EXTRA_REQUESTS = "requests";
    private static final String TAG = "messages";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FragmentContainerView box = new FragmentContainerView(this);
        box.setId(R.id.messages_container);
        box.setBackgroundColor(getColor(R.color.ink));
        setContentView(box);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .setReorderingAllowed(true)
                    .add(R.id.messages_container,
                            MessagesFragment.standalone(getIntent().getBooleanExtra(EXTRA_REQUESTS, false)), TAG)
                    .commit();
        }
    }
}
