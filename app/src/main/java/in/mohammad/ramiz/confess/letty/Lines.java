package in.mohammad.ramiz.confess.letty;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/** Letty's written lines (Core), picked by intent, Hinglish or English. Port of letty/lines.py. */
public final class Lines {

    private static final Map<String, String[][]> L = new HashMap<>();   // key → {hi[], en[]}

    private static void put(String key, String[] hi, String[] en) { L.put(key, new String[][]{hi, en}); }

    static {
        put("ask_int",
                new String[]{"Kitna {dir_word}? Abhi {cur} hai — {opts}?", "Thik hai! Kaunsa size? Abhi {cur} hai — {opts}?"},
                new String[]{"How {dir_word_en}? It's {cur} now — {opts}?", "Sure! Which size? It's {cur} now — {opts}?"});
        put("ask_int_neutral",
                new String[]{"Kaunsa size? Abhi {cur} hai — {opts}? ({min}–{max} tak ho sakta hai)"},
                new String[]{"Which size? It's {cur} now — {opts}? (it goes from {min} to {max})"});
        put("limit",
                new String[]{"{asked} nahi ho sakta — {title} {min} se {max} tak hi jaata hai. {new} kar doon?"},
                new String[]{"{asked} isn't possible — {title} goes from {min} to {max}. Make it {new}?"});
        put("limit_noop",
                new String[]{"{title} {min}–{max} tak hi jaata hai, aur abhi already {new} hai 🙂"},
                new String[]{"{title} only goes from {min} to {max}, and it's already {new} 🙂"});
        put("ask_enum",
                new String[]{"Kaunsa chahiye? {opts}", "{title}: {opts} — kaunsa lagaun?"},
                new String[]{"Which one? {opts}", "{title}: {opts} — which one?"});
        put("confirm",
                new String[]{"{title} → {new}. Lagaun?", "{title} ko {new} kar doon?"},
                new String[]{"{title} → {new}. Apply?", "Change {title} to {new}?"});
        put("done",
                new String[]{"Ho gaya! {title} ab {new} hai. Pasand nahi aaya toh Undo dabao.", "Done! {title}: {new}. Undo bhi hai, tension mat lo."},
                new String[]{"Done! {title} is {new} now. Tap Undo if you don't like it.", "All set — {title}: {new}. Undo is right there."});
        put("noop", new String[]{"{title} pehle se hi {new} hai 🙂"}, new String[]{"{title} is already {new} 🙂"});
        put("open",
                new String[]{"Yeh main khud nahi karti, par tumhe wahan le chalti hoon 👉 {title}", "Chalo, {title} khol deti hoon."},
                new String[]{"I don't change that one myself, but I'll take you right there 👉 {title}", "Opening {title} for you."});
        put("open_less_private",
                new String[]{"Isse tumhari privacy kam hogi, toh yeh tum khud karo — {title} khol deti hoon."},
                new String[]{"That makes things less private, so I'll let you do it yourself — opening {title}."});
        put("needs", new String[]{"Iske liye pehle {req} on karna padega. Wahan le chalun?"},
                new String[]{"That needs {req} on first. Want me to take you there?"});
        put("cancel", new String[]{"Theek hai, kuch nahi badla."}, new String[]{"Okay, nothing changed."});
        put("undo", new String[]{"Wapas pehle jaisa kar diya."}, new String[]{"Undone — back to how it was."});
        put("nothing_to_undo", new String[]{"Abhi undo karne ko kuch nahi hai."}, new String[]{"Nothing to undo right now."});
        put("greet",
                new String[]{"Hey! Main Letty 💌 Settings dhoondhne aur badalne mein madad karti hoon — aur thodi baatein bhi.", "Hii! Bolo, kya karna hai?"},
                new String[]{"Hey! I'm Letty 💌 I help you find and change settings — and I'm up for a little chat.", "Hi! What can I do for you?"});
        put("what_can_you_do",
                new String[]{"Main settings badal sakti hoon (jaise \"font chhota karo\" ya \"raat ko notification band\"), sahi screen khol sakti hoon, thodi baatein kar sakti hoon, aur hamari baat ko confession bana sakti hoon ✨"},
                new String[]{"I can change settings (\"make the text smaller\", \"no notifications at night\"), open the right screen, chat a little, and turn our chat into a confession ✨"});
        put("thanks", new String[]{"Koi baat nahi 💛", "Hamesha! 😊"}, new String[]{"Anytime 💛", "Happy to help! 😊"});
        put("bye", new String[]{"Bye! Apna khayal rakhna 🌙"}, new String[]{"Bye! Take care 🌙"});
        put("chat_no_brain",
                new String[]{"Main abhi sirf settings mein madad kar sakti hoon. Baatein karne ke liye Letty Brain download karo (Settings → Letty)."},
                new String[]{"Right now I can only help with settings. Download Letty Brain to chat (Settings → Letty)."});
        put("not_sure",
                new String[]{"Hmm, samjhi nahi. Settings ki baat hai? Jaise \"font bada karo\" ya \"notifications band\"."},
                new String[]{"Hmm, I didn't get that. Is it about a setting? Like \"bigger text\" or \"turn off notifications\"."});
        put("post",
                new String[]{"Composer khol rahi hoon — dekh lo, phir Publish. ✨"},
                new String[]{"Opening the composer with it — check it, then Publish. ✨"});
    }

    private Lines() { }

    public static String say(String key, boolean hinglish, Random r, Object... kv) {
        String[] opts = L.get(key)[hinglish ? 0 : 1];
        String line = opts[r.nextInt(opts.length)];
        for (int i = 0; i + 1 < kv.length; i += 2) line = line.replace("{" + kv[i] + "}", String.valueOf(kv[i + 1]));
        return line;
    }

    public static String fmtValue(Catalog.Setting s, Object v) {
        if ("int".equals(s.type)) {
            for (Map.Entry<String, Integer> e : s.special.entrySet()) if (Objects.equals(e.getValue(), v)) return e.getKey();
            return String.valueOf(v);
        }
        return s.labelOf(v);
    }

    public static String optsText(Catalog.Setting s, List<Object> values, boolean hinglish) {
        if (values.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) b.append(i == values.size() - 1 ? (hinglish ? " ya " : " or ") : ", ");
            b.append(fmtValue(s, values.get(i)));
        }
        return b.toString();
    }
}
