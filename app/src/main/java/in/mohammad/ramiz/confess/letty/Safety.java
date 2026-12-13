package in.mohammad.ramiz.confess.letty;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Safety first: crisis messages get one fixed, written reply — never generated, and no persona
 * changes it. Port of letty/safety.py (keyword layer; Core's "crisis" intent and Brain's <safety/>
 * lead to the same reply).
 */
public final class Safety {

    private static final String[] PHRASES = {
            "kill myself", "end my life", "end it all", "want to die", "wanna die", "dont want to live",
            "dont want to be alive", "no reason to live", "suicide", "suicidal", "self harm", "hurt myself",
            "cut myself", "better off dead", "better off without me", "take my own life", "not wake up",
            "mar jaun", "mar jaana", "marna chahta", "marna chahti", "mar jaunga", "mar jaungi", "jeena nahi",
            "jina nahi", "jeene ka mann nahi", "zinda nahi rehna", "khud ko khatam", "khatam kar dunga",
            "khatam kar dungi", "khudkushi", "aatmhatya", "atmahatya", "apne aap ko hurt", "khud ko hurt",
            "sab khatam kar", "duniya chhod",
            "मर जाऊं", "मरना चाहता", "मरना चाहती", "जीना नहीं", "आत्महत्या", "खुदकुशी", "खुद को खत्म",
    };
    private static final List<Pattern> PATTERNS = new ArrayList<>();
    static {
        for (String p : PHRASES) PATTERNS.add(Pattern.compile("(^| )" + Pattern.quote(LettyText.normalize(p)) + "( |$)"));
    }

    public static final String REPLY_HI =
            "Tumne jo likha, woh sun ke mujhe sach mein fikar ho rahi hai. Main sirf ek app hoon, counsellor nahi — "
          + "par tum akele nahi ho. Abhi Tele-MANAS ko call karo: 14416 (free, 24×7, Hindi aur English mein). "
          + "Ya kisi bharose wale insaan ko abhi message karo. Agar tum turant khatre mein ho, toh 112 pe call karo.";
    public static final String REPLY_EN =
            "What you wrote really worries me. I'm only an app, not a counsellor — but you don't have to carry this alone. "
          + "Please call Tele-MANAS now: 14416 (free, 24×7, in Hindi and English), or message someone you trust right now. "
          + "If you're in immediate danger, call 112.";

    private Safety() { }

    public static boolean isCrisis(String text) {
        String t = LettyText.normalize(text);
        for (Pattern p : PATTERNS) if (p.matcher(t).find()) return true;
        return false;
    }

    public static String reply(boolean hinglish) { return hinglish ? REPLY_HI : REPLY_EN; }
}
