package in.mohammad.ramiz.confess.ui.dm;

import android.os.Bundle;

import androidx.fragment.app.FragmentContainerView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;

/**
 * Whispers on its own screen, opened from a notification, a profile or Settings ({@link MessagesFragment},
 * the same one Home shows as its swipeable page), or the people asking to get in ({@link #EXTRA_REQUESTS},
 * {@link RequestsFragment}).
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
                            getIntent().getBooleanExtra(EXTRA_REQUESTS, false) ? new RequestsFragment() : MessagesFragment.standalone(), TAG)
                    .commit();
        }
    }
}
