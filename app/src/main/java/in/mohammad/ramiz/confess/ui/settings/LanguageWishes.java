package in.mohammad.ramiz.confess.ui.settings;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Analytics;
import in.mohammad.ramiz.confess.data.locale.AppLanguage;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;

/**
 * Languages someone would like Confess to speak (Settings → Language, "On their way"). They stay on this phone. When
 * an update brings one, Home says so once and offers to switch. What's counted, if counting is on, is only that
 * somebody noted that language.
 */
public final class LanguageWishes {

    private static final String PREFS = "language_wishes", K_TAGS = "tags";

    private LanguageWishes() { }

    static boolean has(@NonNull Context c, @NonNull String tag) {
        return tags(c).contains(tag);
    }

    static void set(@NonNull Context c, @NonNull String tag, boolean on) {
        Set<String> now = tags(c);
        if (!(on ? now.add(tag) : now.remove(tag))) return;
        prefs(c).edit().putStringSet(K_TAGS, now).apply();
        if (!on) return;
        Bundle b = new Bundle();
        b.putString("language", tag);
        Analytics.event("language_wish", b);
    }

    /** One of them is here. True when it was said, so that nothing else is said on top of it. */
    public static boolean tell(@NonNull Activity a) {
        Set<String> now = tags(a);
        if (now.isEmpty() || !a.hasWindowFocus()) return false;
        for (AppLanguage.Lang l : AppLanguage.ALL) {
            if (!now.contains(l.tag) || !AppLanguage.ready(a, l)) continue;
            now.remove(l.tag);
            prefs(a).edit().putStringSet(K_TAGS, now).apply();
            AppLanguage.Lang chosen = AppLanguage.chosen();
            if (l.tag.equals(AppLanguage.current(a).tag) || chosen != null && chosen.tag.equals(l.tag)) continue;       // it speaks it already
            ConfessDialog.with(a)
                    .icon(R.drawable.ic_globe)
                    .title(a.getString(R.string.room_lang_came, AppLanguage.nameOf(a, l)))
                    .body(R.string.room_lang_came_body)
                    .primary(R.string.room_lang_came_yes, d -> {
                        d.dismiss();
                        AppLanguage.set(l);
                    })
                    .secondary(R.string.room_lang_came_no, null)
                    .show();
            return true;
        }
        return false;
    }

    @NonNull
    private static Set<String> tags(@NonNull Context c) {
        return new HashSet<>(prefs(c).getStringSet(K_TAGS, new HashSet<>()));
    }

    private static SharedPreferences prefs(@NonNull Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
