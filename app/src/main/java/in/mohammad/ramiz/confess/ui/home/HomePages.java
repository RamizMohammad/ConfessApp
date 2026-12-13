package in.mohammad.ramiz.confess.ui.home;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.ui.books.BooksFragment;
import in.mohammad.ramiz.confess.ui.feed.FeedFragment;
import in.mohammad.ramiz.confess.ui.me.MeFragment;

/**
 * Home's swipeable pages, one per bar tab in the reader's order (Settings → Bottom bar): Feed,
 * Whispers, Books, Letty, Me — each a real page. Stable ids per tab, so reordering keeps each page
 * alive. Whispers' socket and Letty's model run only while their page is the one on screen (RESUMED).
 */
final class HomePages extends FragmentStateAdapter {

    private final FragmentActivity activity;
    private final List<String> keys = new ArrayList<>();

    HomePages(@NonNull FragmentActivity activity, @NonNull List<String> barOrder) {
        super(activity);
        this.activity = activity;
        keys.addAll(pagesOf(barOrder));
    }

    /** Every bar tab is a page. */
    @NonNull
    static List<String> pagesOf(@NonNull List<String> barOrder) {
        return new ArrayList<>(barOrder);
    }

    /** True if the order changed (the caller re-selects its tab afterwards). */
    boolean setOrder(@NonNull List<String> barOrder) {
        List<String> next = pagesOf(barOrder);
        if (next.equals(keys)) return false;
        keys.clear();
        keys.addAll(next);
        notifyDataSetChanged();
        return true;
    }

    @NonNull
    String key(int position) {
        return keys.get(Math.max(0, Math.min(position, keys.size() - 1)));
    }

    int indexOf(@NonNull String key) {
        return keys.indexOf(key);
    }

    @Nullable
    String keyAfter(int position) {
        return position + 1 < keys.size() ? keys.get(position + 1) : null;
    }

    /** The live fragment for a tab (FragmentStateAdapter tags them "f" + item id). */
    @Nullable
    Fragment fragment(@NonNull String key) {
        return activity.getSupportFragmentManager().findFragmentByTag("f" + idOf(key));
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        switch (key(position)) {
            case NavBar.BOOKS: return new BooksFragment();
            case NavBar.MESSAGES: return in.mohammad.ramiz.confess.ui.dm.MessagesFragment.embedded();
            case NavBar.LETTY: return NavBar.lettyReal()
                    ? in.mohammad.ramiz.confess.ui.letty.LettyFragment.embedded()
                    : new in.mohammad.ramiz.confess.ui.letty.LettySoonFragment();   // release builds
            case NavBar.ME: return new MeFragment();
            default: return new FeedFragment();
        }
    }

    @Override
    public int getItemCount() {
        return keys.size();
    }

    @Override
    public long getItemId(int position) {
        return idOf(key(position));
    }

    @Override
    public boolean containsItem(long itemId) {
        for (String k : keys) if (idOf(k) == itemId) return true;
        return false;
    }

    private static long idOf(@NonNull String key) {
        switch (key) {
            case NavBar.BOOKS: return 2;
            case NavBar.ME: return 3;
            case NavBar.MESSAGES: return 4;
            case NavBar.LETTY: return 5;
            default: return 1;
        }
    }
}
