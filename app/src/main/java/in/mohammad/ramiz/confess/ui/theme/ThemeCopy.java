package in.mohammad.ramiz.confess.ui.theme;

import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.Appearance;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;

/**
 * The few app texts a theme may replace (copy.strings): string resource → theme key.
 * Used for text set in XML (ThemeInflaterFactory) and in code (ThemedResources).
 * greeting and meGreeting have no string of their own — ThemeSlot shows them.
 */
public final class ThemeCopy {

    private ThemeCopy() { }

    @Nullable
    static String key(int resId) {
        if (resId == R.string.compose_hint) return "composeHint";
        if (resId == R.string.feed_caught_up) return "caughtUp";
        if (resId == R.string.feed_empty_body) return "feedEmpty";
        if (resId == R.string.books_empty_body) return "booksEmpty";
        return null;
    }

    /** The theme's text for this string, or null to use the app's own. */
    @Nullable
    public static String text(int resId) {
        Appearance a = ThemeTokens.current();
        if (a == null) return null;
        String k = key(resId);
        return k == null ? null : a.copy(k);
    }
}
