package in.mohammad.ramiz.confess.data.locale;

import android.content.Context;
import android.content.res.Configuration;
import android.os.LocaleList;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.app.LocaleManagerCompat;
import androidx.core.os.LocaleListCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import in.mohammad.ramiz.confess.R;

/**
 * The app's own language (Settings → Language), apart from the phone's.
 *
 * Uses Android's per-app language: on Android 13+ it's the same setting as System settings → Apps
 * → Confess → Language; on older phones AppCompat keeps it (autoStoreLocales in the manifest).
 * Changing it redraws every open screen in the new language by itself.
 *
 * A language is "ready" once its translation is in the app: each translated folder carries
 * {@code lang_ready = 1} (the translation script sets it). Others are "on their way": people can note
 * one ({@code LanguageWishes}) and hear when it's here.
 */
public final class AppLanguage {

    /** One language: its tag, its name in itself, in English, and whether it reads right-to-left. */
    public static final class Lang {
        @NonNull public final String tag, nativeName, englishName;
        public final boolean rtl;

        Lang(@NonNull String tag, @NonNull String nativeName, @NonNull String englishName, boolean rtl) {
            this.tag = tag;
            this.nativeName = nativeName;
            this.englishName = englishName;
            this.rtl = rtl;
        }
    }

    /**
     * Every language Confess offers, Indian languages first, then the world's most used.
     * Keep in step with res/xml/locales_config.xml, the translation script's list and LanguagePlaces (its place on the map).
     */
    public static final List<Lang> ALL = Collections.unmodifiableList(java.util.Arrays.asList(
            new Lang("en", "English", "English", false),
            new Lang("hi", "हिन्दी", "Hindi", false),
            new Lang("bn", "বাংলা", "Bengali", false),
            new Lang("mr", "मराठी", "Marathi", false),
            new Lang("ta", "தமிழ்", "Tamil", false),
            new Lang("te", "తెలుగు", "Telugu", false),
            new Lang("kn", "ಕನ್ನಡ", "Kannada", false),
            new Lang("gu", "ગુજરાતી", "Gujarati", false),
            new Lang("ml", "മലയാളം", "Malayalam", false),
            new Lang("pa", "ਪੰਜਾਬੀ", "Punjabi", false),
            new Lang("ur", "اردو", "Urdu", true),
            new Lang("es-419", "Español (Latinoamérica)", "Spanish (Latin America)", false),
            new Lang("es", "Español (España)", "Spanish (Spain)", false),
            new Lang("pt-BR", "Português (Brasil)", "Portuguese (Brazil)", false),
            new Lang("fr", "Français", "French", false),
            new Lang("de", "Deutsch", "German", false),
            new Lang("it", "Italiano", "Italian", false),
            new Lang("nl", "Nederlands", "Dutch", false),
            new Lang("pl", "Polski", "Polish", false),
            new Lang("ru", "Русский", "Russian", false),
            new Lang("uk", "Українська", "Ukrainian", false),
            new Lang("tr", "Türkçe", "Turkish", false),
            new Lang("ar", "العربية", "Arabic", true),
            new Lang("fa", "فارسی", "Persian", true),
            new Lang("id", "Bahasa Indonesia", "Indonesian", false),
            new Lang("ms", "Bahasa Melayu", "Malay", false),
            new Lang("fil", "Filipino", "Filipino", false),
            new Lang("vi", "Tiếng Việt", "Vietnamese", false),
            new Lang("th", "ไทย", "Thai", false),
            new Lang("ja", "日本語", "Japanese", false),
            new Lang("ko", "한국어", "Korean", false),
            new Lang("zh-Hans", "简体中文", "Chinese (Simplified)", false),
            new Lang("zh-Hant", "繁體中文", "Chinese (Traditional)", false),
            new Lang("sw", "Kiswahili", "Swahili", false)));

    private static final Map<String, Boolean> readyCache = new ConcurrentHashMap<>();

    private AppLanguage() { }

    /** The language chosen in Confess, or null when it follows the phone. */
    @Nullable
    public static Lang chosen() {
        LocaleListCompat l = AppCompatDelegate.getApplicationLocales();
        if (l.isEmpty() || l.get(0) == null) return null;
        return match(l.get(0));
    }

    /** The language the app is showing right now (the chosen one, or the phone's if it has it). */
    @NonNull
    public static Lang current(@NonNull Context c) {
        Lang l = chosen();
        if (l != null) return l;
        Locale phone = LocaleList.getDefault().get(0);
        Lang m = phone != null ? match(phone) : null;
        return m != null && ready(c, m) ? m : ALL.get(0);
    }

    /** Switch the app's language (null = follow the phone). Every open screen redraws itself. */
    public static void set(@Nullable Lang lang) {
        AppCompatDelegate.setApplicationLocales(lang == null
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(lang.tag));
    }

    /** Whether Confess has been translated into it (English always is). */
    public static boolean ready(@NonNull Context c, @NonNull Lang lang) {
        if ("en".equals(lang.tag)) return true;
        Boolean got = readyCache.get(lang.tag);
        if (got != null) return got;
        boolean ok;
        try {
            Configuration conf = new Configuration(c.getResources().getConfiguration());
            conf.setLocale(Locale.forLanguageTag(lang.tag));
            ok = "1".equals(c.createConfigurationContext(conf).getString(R.string.lang_ready));
        } catch (RuntimeException e) {
            ok = false;
        }
        readyCache.put(lang.tag, ok);
        return ok;
    }

    /** Look all of them up ahead, away from the screen: asking for one reads its resources. */
    public static void lookUp(@NonNull Context c) {
        if (readyCache.size() >= ALL.size() - 1) return;
        Context app = c.getApplicationContext();
        new Thread(() -> {
            for (Lang l : ALL) ready(app, l);
        }, "languages").start();
    }

    /** The phone's languages that Confess offers (for "Suggested"), in the phone's order. */
    @NonNull
    public static List<Lang> phoneLanguages() {
        List<Lang> out = new ArrayList<>();
        LocaleList l = LocaleList.getDefault();
        for (int i = 0; i < l.size(); i++) {
            Lang m = match(l.get(i));
            if (m != null && !out.contains(m)) out.add(m);
        }
        return out;
    }

    /** The language of the phone itself, whatever is chosen in Confess. */
    @NonNull
    public static Locale phoneLocale(@NonNull Context c) {
        LocaleListCompat l = LocaleManagerCompat.getSystemLocales(c);
        Locale first = l.isEmpty() ? null : l.get(0);
        return first != null ? first : Locale.getDefault();
    }

    /** What the app speaks when it follows the phone: the phone's language if Confess has it, or English. */
    @NonNull
    public static Lang phone(@NonNull Context c) {
        Lang m = match(phoneLocale(c));
        return m != null && ready(c, m) ? m : ALL.get(0);
    }

    @Nullable
    public static Lang byTag(@Nullable String tag) {
        return tag == null ? null : find(tag);
    }

    /** Its name in the language the app speaks now: "Tamil", "तमिल". */
    @NonNull
    public static String nameOf(@NonNull Context c, @NonNull Lang lang) {
        Locale here = c.getResources().getConfiguration().getLocales().get(0);
        if ("en".equals(here.getLanguage())) return lang.englishName;
        String n = Locale.forLanguageTag(lang.tag).getDisplayName(here);
        return n.isEmpty() ? lang.englishName : n;
    }

    /** For the server (Accept-Language): what the app shows, as a BCP 47 tag. */
    @NonNull
    public static String headerTag() {
        LocaleListCompat l = AppCompatDelegate.getApplicationLocales();
        Locale loc = !l.isEmpty() && l.get(0) != null ? l.get(0) : LocaleList.getDefault().get(0);
        return loc != null ? loc.toLanguageTag() : "en";
    }

    /** Closest offered language: exact tag, then script / region rules, then the bare language. */
    @Nullable
    public static Lang match(@NonNull Locale loc) {
        String lang = loc.getLanguage();
        if ("in".equals(lang)) lang = "id";                     // old Java code for Indonesian
        if ("tl".equals(lang)) lang = "fil";
        String full = loc.toLanguageTag();
        for (Lang l : ALL) if (l.tag.equalsIgnoreCase(full)) return l;
        if ("zh".equals(lang)) {
            String s = loc.getScript(), r = loc.getCountry();
            boolean trad = "Hant".equals(s) || "TW".equals(r) || "HK".equals(r) || "MO".equals(r);
            return find(trad ? "zh-Hant" : "zh-Hans");
        }
        if ("es".equals(lang)) return find("ES".equals(loc.getCountry()) || loc.getCountry().isEmpty() ? "es" : "es-419");
        if ("pt".equals(lang)) return find("pt-BR");
        return find(lang);
    }

    @Nullable
    private static Lang find(@NonNull String tag) {
        for (Lang l : ALL) if (l.tag.equals(tag)) return l;
        return null;
    }
}
