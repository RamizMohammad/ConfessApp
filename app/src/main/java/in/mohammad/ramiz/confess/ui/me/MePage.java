package in.mohammad.ramiz.confess.ui.me;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.databinding.FragmentMeBinding;

/**
 * The Me page, the reader's way ("Arrange this page"): its parts in any order, and any of them off the page.
 * Drafts and books are one part ("Still with you"), so are felt and responses ("What came back"), and the
 * Confess Map and the graph (one card, but each can be hidden). They are saved one by one, as earlier
 * versions of the app did. Followers and following stand under the name, always; "Arrange this page" is
 * always last.
 */
public final class MePage {

    public static final String PEOPLE = "people", MAP = "map", GRAPH = "graph", LETTERS = "letters", DRAFTS = "drafts",
            BOOKS = "books", FELT = "felt", RESPONSES = "responses", JOURNEY = "journey", SHARE = "share";
    /** Two things that are one part: only in {@link #sections}, never saved. */
    public static final String CITY = "city", STILL = "still", BACK = "back";
    public static final List<String> DEFAULT_ORDER = Collections.unmodifiableList(
            Arrays.asList(PEOPLE, LETTERS, JOURNEY, DRAFTS, BOOKS, FELT, RESPONSES, MAP, GRAPH, SHARE));
    /** The order before the page was made new: whoever has it saved never really chose one. */
    private static final String FIRST_ORDER = "people,map,graph,letters,drafts,books,felt,responses";

    private static final String PREFS = "me_page";

    private MePage() { }

    // ── The reader's choices ──────────────────────────────────────────────

    /** Every part once; one added in a later version joins at its default position. */
    @NonNull
    public static List<String> order(@NonNull Context c) {
        String raw = prefs(c).getString("order", null);
        if (FIRST_ORDER.equals(raw)) raw = null;
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String k : raw.split(",")) if (DEFAULT_ORDER.contains(k) && !out.contains(k)) out.add(k);
        } else {
            // Never arranged by the reader: a live theme may set the order (data/theme).
            in.mohammad.ramiz.confess.data.theme.Appearance a = in.mohammad.ramiz.confess.data.theme.ThemeTokens.current();
            List<String> themed = a == null ? null : a.meOrder();
            if (themed != null) for (String k : themed) if (DEFAULT_ORDER.contains(k) && !out.contains(k)) out.add(k);
        }
        if (!out.isEmpty()) {
            if (!out.contains(JOURNEY)) out.add(out.indexOf(PEOPLE) + 1, JOURNEY);   // it always stood right under the counts
            if (!out.contains(SHARE)) out.add(SHARE);
        }
        for (int i = 0; i < DEFAULT_ORDER.size(); i++) {
            String k = DEFAULT_ORDER.get(i);
            if (!out.contains(k)) out.add(Math.min(i, out.size()), k);
        }
        return out;
    }

    /** What the reader arranges, and what stands on the page: the order with the pairs as one part each. */
    @NonNull
    public static List<String> sections(@NonNull Context c) {
        List<String> out = new ArrayList<>();
        for (String k : order(c)) {
            String part = part(k);
            if (!PEOPLE.equals(k) && !out.contains(part)) out.add(part);
        }
        return out;
    }

    @NonNull
    private static String part(@NonNull String k) {
        switch (k) {
            case MAP: case GRAPH: return CITY;
            case DRAFTS: case BOOKS: return STILL;
            case FELT: case RESPONSES: return BACK;
            default: return k;
        }
    }

    /** The things a part is made of. */
    @NonNull
    public static String[] halves(@NonNull String part) {
        switch (part) {
            case CITY: return new String[]{MAP, GRAPH};
            case STILL: return new String[]{DRAFTS, BOOKS};
            case BACK: return new String[]{FELT, RESPONSES};
            default: return new String[]{part};
        }
    }

    /** Saves {@link #sections} back as an order. */
    public static void setSections(@NonNull Context c, @NonNull List<String> sections) {
        List<String> order = new ArrayList<>();
        order.add(PEOPLE);
        for (String k : sections) order.addAll(Arrays.asList(halves(k)));
        prefs(c).edit().putString("order", String.join(",", order)).apply();
    }

    /** Anything of this part on the page? */
    public static boolean partShown(@NonNull Context c, @NonNull String part) {
        for (String k : halves(part)) if (shown(c, k)) return true;
        return false;
    }

    public static void setPartShown(@NonNull Context c, @NonNull String part, boolean shown) {
        for (String k : halves(part)) setShown(c, k, shown);
    }

    public static boolean shown(@NonNull Context c, @NonNull String key) {
        return !hidden(c).contains(key);
    }

    public static void setShown(@NonNull Context c, @NonNull String key, boolean shown) {
        Set<String> h = new HashSet<>(hidden(c));
        if (shown) h.remove(key); else h.add(key);
        prefs(c).edit().putStringSet("hidden", h).apply();
    }

    /** Back to the original page: every section, original order. */
    public static void reset(@NonNull Context c) {
        prefs(c).edit().clear().apply();
    }

    @NonNull
    private static Set<String> hidden(@NonNull Context c) {
        if (!prefs(c).contains("hidden")) {
            // Never hidden anything themselves: a live theme may hide sections (data/theme).
            in.mohammad.ramiz.confess.data.theme.Appearance a = in.mohammad.ramiz.confess.data.theme.ThemeTokens.current();
            List<String> themed = a == null ? null : a.meHidden();
            if (themed != null) return new HashSet<>(themed);
        }
        return prefs(c).getStringSet("hidden", Collections.emptySet());
    }

    // ── Per part ──────────────────────────────────────────────────────────

    @DrawableRes
    public static int icon(@NonNull String key) {
        switch (key) {
            case MAP: return R.drawable.ic_map_pin;
            case GRAPH: return R.drawable.ic_flame;
            case LETTERS: return R.drawable.ic_mail_open;
            case STILL: return R.drawable.ic_book;
            case BACK: return R.drawable.ic_heart;
            case SHARE: return R.drawable.ic_gift;
            default: return R.drawable.ic_sparkles;
        }
    }

    @StringRes
    public static int name(@NonNull String key) {
        switch (key) {
            case MAP: return R.string.map_title;
            case GRAPH: return R.string.me_card_graph;
            case LETTERS: return R.string.me_part_letters;
            case STILL: return R.string.me_still;
            case BACK: return R.string.me_back;
            case SHARE: return R.string.me_part_share;
            default: return R.string.journey_title;
        }
    }

    // ── Laying out the page ───────────────────────────────────────────────

    @NonNull
    private static View view(@NonNull FragmentMeBinding b, @NonNull String part) {
        switch (part) {
            case CITY: return b.cityCard.getRoot();
            case LETTERS: return b.sectionLetters;
            case STILL: return b.sectionShelf;
            case BACK: return b.sectionBack;
            case SHARE: return b.share;
            default: return b.sectionJourney;
        }
    }

    /**
     * The parts in the reader's order, then the last lines. Highlights stay with the letters. What is
     * hidden is up to MeFragment: some parts are also away while there is nothing in them.
     */
    public static void apply(@NonNull Context c, @NonNull FragmentMeBinding b) {
        ViewGroup content = b.content;
        List<String> parts = sections(c);
        String state = String.join(",", parts);
        if (state.equals(content.getTag(R.id.me_page_state))) return;   // nothing changed: don't touch the page
        content.setTag(R.id.me_page_state, state);
        List<View> views = new ArrayList<>();
        for (String k : parts) {
            views.add(view(b, k));
            if (LETTERS.equals(k)) views.add(b.highlights);
        }
        views.add(b.ending);
        for (View v : views) content.removeView(v);
        for (View v : views) content.addView(v);
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
