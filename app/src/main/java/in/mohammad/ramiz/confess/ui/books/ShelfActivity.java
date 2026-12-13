package in.mohammad.ramiz.confess.ui.books;

import android.os.Bundle;

import androidx.fragment.app.FragmentContainerView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;

/**
 * The Books shelf on its own screen — opened by the book button beside the feed's Everyone /
 * Following toggle when the reader has taken Books out of the bottom bar (Settings → Bottom bar).
 * Same {@link BooksFragment} as Home's Books page; back returns to the feed.
 */
public class ShelfActivity extends BaseActivity {

    private static final String TAG = "shelf";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FragmentContainerView box = new FragmentContainerView(this);
        box.setId(R.id.shelf_container);
        box.setBackgroundColor(getColor(R.color.ink));
        setContentView(box);
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .setReorderingAllowed(true)
                    .add(R.id.shelf_container, new BooksFragment(), TAG)
                    .commit();
        }
    }
}
