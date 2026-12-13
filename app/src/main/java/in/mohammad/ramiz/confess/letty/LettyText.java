package in.mohammad.ramiz.confess.letty;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Text normalisation shared by Core's classifier and the value rules.
 * Port of ConfessModel letty/text.py — must give the same tokens, or the classifier's hashes differ.
 */
public final class LettyText {

    // Python: [^\w\sऀ-ॿ] with Unicode \w  →  letters, numbers, underscore, whitespace, Devanagari
    // Android's regex (ICU) rejects Pattern.UNICODE_CHARACTER_CLASS ("Unsupported flags"), and the desktop JDK's
    // \s is ASCII-only without it. So whitespace is spelled out: exactly Python's str.isspace() set, the same on both.
    private static final String WS = "\\t\\n\\x0B\\f\\r\\x1C-\\x1F \\u0085\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000";
    private static final Pattern PUNCT = Pattern.compile("[^\\p{L}\\p{N}_" + WS + "\\u0900-\\u097F]");
    private static final Pattern SPACE = Pattern.compile("[" + WS + "]+");

    /** Common Roman-Hindi words: reply in Hinglish when the user writes Hinglish. */
    static final Set<String> HINGLISH = new HashSet<>(Arrays.asList((
            "hai hain ho tha thi kar karo kardo karna karde do de dena mera meri mere mujhe mujhko tum tumhe aap "
          + "aapko kya kyu kyun kaise kahan kab nahi nahin mat band chalu thoda bahut zyada kam bada chhota "
          + "badha ghata yaar bhai didi na haan accha acha theek thik lag raha rahi wala wali wale ko ki ka ke se "
          + "mein pe par bhi toh aur ab abhi raat din kuch sab koi kisi apna apni dil mann").split(" ")));

    private LettyText() { }

    public static String normalize(String text) {
        String t = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        t = t.replace("’", "'").replace("'", "");
        t = PUNCT.matcher(t).replaceAll(" ");
        return SPACE.matcher(t).replaceAll(" ").trim();
    }

    public static List<String> tokens(String text) {
        String n = normalize(text);
        if (n.isEmpty()) return Collections.emptyList();
        return new ArrayList<>(Arrays.asList(n.split(" ")));
    }

    public static boolean isHinglish(String text) {
        List<String> toks = tokens(text);
        if (toks.isEmpty()) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 'ऀ' && c <= 'ॿ') return true;
        }
        int hits = 0;
        for (String t : toks) if (HINGLISH.contains(t)) hits++;
        return hits >= 2 || (double) hits / toks.size() >= 0.25;
    }
}
