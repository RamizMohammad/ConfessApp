package in.mohammad.ramiz.confess.ui.me;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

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
 * The Me page, the reader's way (Settings → Appearance → Me page): the sections under the
 * header in any order, and any of them hidden. Letters · Drafts and Felt · Responses share a plate
 * each (rows), so the page stays short. Settings is not a section — it's the only way into
 * Settings, so it always stays, last, in one plate with "Arrange this page".
 */
public final class MePage {

    public static final String PEOPLE = "people", MAP = "map", GRAPH = "graph", LETTERS = "letters", DRAFTS = "drafts",
            FELT = "felt", RESPONSES = "responses";
    /** MAP (Confess Map) joins just above the graph — also for pages arranged before it existed. */
    public static final List<String> DEFAULT_ORDER =
            Collections.unmodifiableList(Arrays.asList(PEOPLE, MAP, GRAPH, LETTERS, DRAFTS, FELT, RESPONSES));

    private static final String PREFS = "me_page";

    private MePage() { }

    // ── The reader's choices ──────────────────────────────────────────────

    /** Every section once; a section added in a later version joins at its default position. */
    @NonNull
    public static List<String> order(@NonNull Context c) {
        String raw = prefs(c).getString("order", null);
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String k : raw.split(",")) if (DEFAULT_ORDER.contains(k) && !out.contains(k)) out.add(k);
        } else {
            // Never arranged by the reader: a live theme may set the order (data/theme).
            in.mohammad.ramiz.confess.data.theme.Appearance a = in.mohammad.ramiz.confess.data.theme.ThemeTokens.current();
            List<String> themed = a == null ? null : a.meOrder();
            if (themed != null) for (String k : themed) if (DEFAULT_ORDER.contains(k) && !out.contains(k)) out.add(k);
        }
        for (int i = 0; i < DEFAULT_ORDER.size(); i++) {
            String k = DEFAULT_ORDER.get(i);
            if (!out.contains(k)) out.add(Math.min(i, out.size()), k);
        }
        return out;
    }

    public static void setOrder(@NonNull Context c, @NonNull List<String> order) {
        prefs(c).edit().putString("order", String.join(",", order)).apply();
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

    // ── Per section ───────────────────────────────────────────────────────

    @DrawableRes
    public static int icon(@NonNull String key) {
        switch (key) {
            case MAP: return R.drawable.ic_map_pin;
            case GRAPH: return R.drawable.ic_flame;
            case LETTERS: return R.drawable.ic_letters;
            case DRAFTS: return R.drawable.ic_pencil;
            case FELT: return R.drawable.ic_heart;
            case RESPONSES: return R.drawable.ic_message;
            default: return R.drawable.ic_users;
        }
    }

    @StringRes
    public static int name(@NonNull String key) {
        switch (key) {
            case MAP: return R.string.map_title;
            case GRAPH: return R.string.me_card_graph;
            case LETTERS: return R.string.me_card_letters;
            case DRAFTS: return R.string.me_card_drafts;
            case FELT: return R.string.me_card_felt;
            case RESPONSES: return R.string.me_card_responses;
            default: return R.string.mepage_people;
        }
    }

    @NonNull
    private static View view(@NonNull FragmentMeBinding b, @NonNull String key) {
        switch (key) {
            case MAP: return b.cardMap;
            case GRAPH: return b.cardGraph;
            case LETTERS: return b.cardLetters;
            case DRAFTS: return b.cardDrafts;
            case FELT: return b.cardFelt;
            case RESPONSES: return b.cardResponses;
            default: return b.sectionPeople;
        }
    }

    // ── Laying out the page ───────────────────────────────────────────────

    /** Sections that share one plate (rows with hairlines between), to keep the page short. */
    @androidx.annotation.Nullable
    private static ViewGroup group(@NonNull FragmentMeBinding b, @NonNull String key) {
        switch (key) {
            case LETTERS: case DRAFTS: return b.groupWriting;
            case FELT: case RESPONSES: return b.groupActivity;
            default: return null;
        }
    }

    private static final Object DIVIDER = new Object();

    /**
     * Sections in the reader's order (hidden ones gone), then the Settings plate (Settings +
     * "Arrange this page"). Grouped sections (Letters · Drafts, Felt · Responses) share a plate:
     * the plate takes the place of its first shown member, its rows follow the reader's order
     * with hairlines between, and it disappears when all its rows are hidden.
     * The edit buttons under the header stay first; the first plate gets the roomier gap.
     */
    public static void apply(@NonNull Context c, @NonNull FragmentMeBinding b) {
        ViewGroup content = b.content;
        String state = String.join(",", order(c)) + "|" + new java.util.TreeSet<>(hidden(c));
        if (state.equals(content.getTag(R.id.me_page_state))) return;   // nothing changed: don't touch the page
        content.setTag(R.id.me_page_state, state);

        List<View> blocks = new ArrayList<>();               // the plates, in page order
        for (String key : order(c)) {
            ViewGroup g = group(b, key);
            View v = g != null ? g : view(b, key);
            if (!blocks.contains(v)) blocks.add(v);
        }
        for (View v : blocks) content.removeView(v);
        content.removeView(b.groupEnd);

        // Rows inside each group, in order, with hairlines between the shown ones.
        float dp = c.getResources().getDisplayMetrics().density;
        for (ViewGroup g : new ViewGroup[]{b.groupWriting, b.groupActivity}) {
            g.removeAllViews();
            boolean any = false;
            for (String key : order(c)) {
                if (group(b, key) != g) continue;
                View row = view(b, key);
                boolean show = shown(c, key);
                row.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show && any) {
                    View line = new View(c);
                    line.setTag(DIVIDER);
                    line.setBackgroundColor(0x12FFFFFF);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            Math.max(1, Math.round(dp)));
                    lp.setMarginStart(Math.round(66 * dp));
                    g.addView(line, lp);
                }
                g.addView(row);
                any |= show;
            }
            g.setVisibility(any ? View.VISIBLE : View.GONE);
        }

        int roomy = c.getResources().getDimensionPixelSize(R.dimen.space_lg);
        int close = c.getResources().getDimensionPixelSize(R.dimen.space_12);
        boolean first = true;
        for (String key : order(c)) {
            ViewGroup g = group(b, key);
            View v = g != null ? g : view(b, key);
            if (v.getParent() == content) continue;          // a group already placed
            boolean show = g != null ? g.getVisibility() == View.VISIBLE : shown(c, key);
            v.setVisibility(show ? View.VISIBLE : View.GONE);
            setTop(v, first && show ? roomy : close);
            if (show) first = false;
            content.addView(v);
        }
        setTop(b.groupEnd, first ? roomy : close);
        content.addView(b.groupEnd);
    }

    private static void setTop(@NonNull View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) lp).topMargin = px;
            v.setLayoutParams(lp);
        }
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
