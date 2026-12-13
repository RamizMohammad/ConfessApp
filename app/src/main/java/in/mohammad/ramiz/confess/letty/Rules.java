package in.mohammad.ramiz.confess.letty;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Value rules: once Core knows WHICH setting, these work out WHAT value. No model — plain rules.
 * Port of ConfessModel letty/rules.py; must pass the same table (tests/test_rules.py).
 */
public final class Rules {

    /** What to do. op: set | ask | open | noop. */
    public static final class Plan {
        public final String op;
        public Object value;
        public int dir;
        public List<Object> suggest = Collections.emptyList();
        public String reason;
        public Integer asked;
        public boolean limit;
        Plan(String op) { this.op = op; }
        static Plan set(Object v) { Plan p = new Plan("set"); p.value = v; return p; }
        static Plan noop(Object v) { Plan p = new Plan("noop"); p.value = v; return p; }
        @Override public String toString() {
            return "{op=" + op + (value != null ? ", value=" + value : "") + ("ask".equals(op) ? ", dir=" + dir + ", suggest=" + suggest : "")
                    + (reason != null ? ", reason=" + reason : "") + (limit ? ", limit, asked=" + asked : "") + "}";
        }
    }

    static final Map<String, Integer> NUM_WORDS = new HashMap<>();
    static {
        Object[] n = {
            "one", 1, "two", 2, "three", 3, "four", 4, "five", 5, "six", 6, "seven", 7, "eight", 8, "nine", 9,
            "ten", 10, "eleven", 11, "twelve", 12, "thirteen", 13, "fourteen", 14, "fifteen", 15, "sixteen", 16,
            "seventeen", 17, "eighteen", 18, "nineteen", 19, "twenty", 20, "thirty", 30, "fifty", 50, "hundred", 100,
            "ek", 1, "teen", 3, "chaar", 4, "char", 4, "paanch", 5, "panch", 5, "chhe", 6, "saat", 7, "aath", 8,
            "nau", 9, "das", 10, "gyarah", 11, "barah", 12, "baarah", 12, "terah", 13, "chaudah", 14, "pandrah", 15,
            "solah", 16, "satrah", 17, "atharah", 18, "athaarah", 18, "unnees", 19, "unees", 19, "bees", 20,
            "ikkis", 21, "ikkees", 21, "baais", 22, "bais", 22, "pachchis", 25, "tees", 30, "pachaas", 50, "sau", 100,
        };
        for (int i = 0; i < n.length; i += 2) NUM_WORDS.put((String) n[i], (Integer) n[i + 1]);
    }

    static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }

    static final Set<String> UP = set("bigger", "big", "bada", "badi", "bade", "large", "larger", "increase", "more", "zyada",
            "jyada", "badha", "badhao", "badhaa", "up", "higher", "high", "raise", "max", "maximum");
    static final Set<String> DOWN = set("smaller", "small", "chhota", "chota", "chhoti", "choti", "chhote", "chote", "decrease",
            "less", "kam", "ghata", "ghatao", "down", "lower", "low", "reduce", "min", "minimum", "tiny");
    static final Map<String, Set<String>[]> DIR_OVERRIDES = new HashMap<>();
    @SuppressWarnings("unchecked")
    private static void override(String id, Set<String> up, Set<String> down) {
        DIR_OVERRIDES.put(id, new Set[]{up, down});
    }
    static {
        override("paper_tone", set("dark", "darker", "dim", "dimmer", "andhera", "dhundhla", "charcoal"),
                set("bright", "brighter", "light", "lighter", "chamak", "chamakta", "roshan", "white"));
        override("text_tone", set("light", "lighter", "halka", "halki", "faded"), set("dark", "darker", "gehra", "gehri", "bold"));
        override("reader_brightness", set("bright", "brighter", "roshni", "chamak"), set("dim", "dimmer", "dark", "darker", "andhera"));
    }
    static final Set<String> REQUEST_AFTER = set("kar", "karo", "kardo", "karde", "karna", "kariye", "karein", "please", "pls", "do", "de");
    static final Set<String> REQUEST_BEFORE = set("make", "set", "turn", "want", "change", "keep", "it", "go", "a", "little", "bit",
            "thoda", "thodi", "aur", "more", "slightly", "zara");
    static final Set<String> COMPLAINT_BEFORE = set("too", "very", "so", "bahut", "kaafi", "kafi", "itna", "itni", "zyada", "jyada", "really");
    static final Set<String> COMPLAINT_AFTER = set("lag", "lagta", "lagti", "hai", "hain", "is", "are", "feels", "looks", "seems");
    static final Set<String> IMPERATIVE = set("increase", "decrease", "badhao", "ghatao", "reduce", "raise");
    static final Set<String> ON = set("on", "chalu", "enable", "start", "show", "dikhao", "dikhaye", "allow", "lagao", "activate", "yes", "haan");
    static final Set<String> OFF = set("off", "band", "bandh", "disable", "stop", "hide", "hata", "hatao", "mat", "remove", "mute", "dont",
            "no", "nahi", "nahin", "never", "chupao", "chhupao");
    static final Set<String> RESET = set("default", "auto", "automatic", "system", "reset", "pehle", "original", "normal");
    static final Set<String> NEGATION = set("na", "nahi", "nahin", "mat", "dont", "stop", "no", "never", "koi nahi");
    static final Set<String> REFER = set("it", "that", "this", "isko", "ise", "usko", "use", "isse", "usse", "woh", "wo", "ye", "yeh", "isey", "same");

    private Rules() { }

    static boolean isDigits(String t) {
        if (t.isEmpty()) return false;
        for (int i = 0; i < t.length(); i++) if (!Character.isDigit(t.charAt(i))) return false;
        return true;
    }

    static List<Integer> numbersOf(List<String> toks) {
        List<Integer> out = new ArrayList<>();
        for (String t : toks) {
            if (isDigits(t)) {
                try { out.add(Integer.parseInt(t)); } catch (NumberFormatException ignored) { out.add(Integer.MAX_VALUE); }
            } else if (NUM_WORDS.containsKey(t)) out.add(NUM_WORDS.get(t));
        }
        return out;
    }

    public static List<Integer> numbers(String text) { return numbersOf(LettyText.tokens(text)); }

    private static Set<String> window(List<String> toks, int from, int to) {
        return new HashSet<>(toks.subList(Math.max(0, from), Math.min(toks.size(), Math.max(0, to))));
    }

    private static boolean meets(Set<String> a, Set<String> b) {
        for (String x : a) if (b.contains(x)) return true;
        return false;
    }

    /** +1 / -1 / 0. Complaints flip: "too big" means make it smaller. */
    public static int direction(String settingId, String text) {
        List<String> toks = LettyText.tokens(text);
        Set<String> up = new HashSet<>(UP), down = new HashSet<>(DOWN);
        Set<String>[] ov = DIR_OVERRIDES.get(settingId);
        if (ov != null) { up.addAll(ov[0]); down.addAll(ov[1]); }
        double votes = 0;
        for (int i = 0; i < toks.size(); i++) {
            String t = toks.get(i);
            int d = up.contains(t) ? 1 : down.contains(t) ? -1 : 0;
            if (d == 0) continue;
            Set<String> before = window(toks, i - 3, i);
            Set<String> after = window(toks, i + 1, i + 4);
            boolean reqAfter = meets(after, REQUEST_AFTER), reqBefore = meets(before, REQUEST_BEFORE);
            boolean request = reqAfter || reqBefore || IMPERATIVE.contains(t);
            boolean complaint = meets(before, COMPLAINT_BEFORE) || meets(after, COMPLAINT_AFTER);
            if (request && !(complaint && !reqAfter && !reqBefore)) votes += 2 * d;
            else if (complaint) votes -= d;
            else votes += d;
        }
        return votes > 0 ? 1 : votes < 0 ? -1 : 0;
    }

    public static Boolean onOff(String text) {
        Set<String> s = new HashSet<>(LettyText.tokens(text));
        if (meets(s, set("mat", "dont", "nahi", "nahin", "never")) && !meets(s, set("on", "chalu"))) return false;
        int on = 0, off = 0;
        for (String x : s) { if (ON.contains(x)) on++; if (OFF.contains(x)) off++; }
        if (on > off) return true;
        if (off > on) return false;
        return null;
    }

    public static Object enumValue(Catalog.Setting s, String text) {
        String norm = " " + LettyText.normalize(text) + " ";
        Object best = null;
        int bestLen = 0;
        Object skip = null;
        if (!s.saferOrder.isEmpty() && meets(new HashSet<>(Arrays.asList(norm.trim().split(" "))), NEGATION)) {
            skip = s.saferOrder.get(s.saferOrder.size() - 1);
        }
        for (Catalog.Value v : s.values) {
            if (Objects.equals(v.v, skip)) continue;
            List<String> names = new ArrayList<>();
            names.add(v.label);
            names.add(String.valueOf(v.v));
            names.addAll(v.aliases);
            for (String a : names) {
                String an = LettyText.normalize(a);
                if (!an.isEmpty() && norm.contains(" " + an + " ") && an.length() > bestLen) {
                    best = v.v;
                    bestLen = an.length();
                }
            }
        }
        return best;
    }

    static int clamp(Catalog.Setting s, int v) { return Math.max(s.min, Math.min(s.max, v)); }

    static List<Object> suggest(Catalog.Setting s, Object current, int d) {
        int cur = current instanceof Integer ? (Integer) current
                : s.def instanceof Integer ? (Integer) s.def : (s.min + s.max) / 2;
        List<Object> out = new ArrayList<>();
        if (d == 0) {
            for (int x : new LinkedHashSet<>(Arrays.asList(clamp(s, cur - s.step), clamp(s, cur + s.step))))
                if (x != cur) out.add(x);
            return out;
        }
        int[] c = {clamp(s, cur + d * s.step), clamp(s, cur + 2 * d * s.step)};
        for (int i = 0; i < c.length; i++) {
            if (c[i] == cur) continue;
            boolean seen = false;
            for (int j = 0; j < i; j++) if (c[j] == c[i]) seen = true;
            if (!seen) out.add(c[i]);
        }
        return out;
    }

    public static Plan plan(Catalog.Setting s, String text, Object current) {
        if (s.openOnly()) return new Plan("open");
        Object target = null;
        List<String> toks = LettyText.tokens(text);
        Set<String> tokSet = new HashSet<>(toks);

        if ("int".equals(s.type)) {
            List<Integer> raw = numbersOf(toks);
            List<Integer> nums = new ArrayList<>(), outOfRange = new ArrayList<>();
            for (int n : raw) {
                if (n >= s.min && n <= s.max) nums.add(n);
                else if (n < 1000) outOfRange.add(n);
            }
            if (nums.isEmpty() && !outOfRange.isEmpty()) {
                int asked = outOfRange.get(outOfRange.size() - 1);
                Plan p = Objects.equals(clamp(s, asked), current) ? Plan.noop(clamp(s, asked)) : Plan.set(clamp(s, asked));
                p.asked = asked;
                p.limit = true;
                return p;
            }
            for (Map.Entry<String, Integer> pr : s.presets.entrySet()) {
                int i = toks.indexOf(pr.getKey());
                if (i >= 0 && !meets(window(toks, i - 2, i), COMPLAINT_BEFORE)) target = pr.getValue();
            }
            if (!nums.isEmpty()) target = nums.get(nums.size() - 1);
            else if (target == null && meets(tokSet, RESET)) target = s.def;
            if (target == null) {
                int d = direction(s.id, text);
                Plan p = new Plan("ask");
                p.dir = d;
                p.suggest = suggest(s, current, d);
                return p;
            }
        } else if ("enum".equals(s.type)) {
            target = enumValue(s, text);
            if (target == null && meets(tokSet, RESET) && s.def != null) target = s.def;
            if (target == null) {
                Plan p = new Plan("ask");
                List<Object> sg = new ArrayList<>();
                for (Catalog.Value v : s.values) if (!Objects.equals(v.v, current) && sg.size() < 4) sg.add(v.v);
                p.suggest = sg;
                return p;
            }
        } else if ("bool".equals(s.type)) {
            Boolean t = onOff(text);
            if (Boolean.FALSE.equals(t) && s.negationMeansOn) {
                String nt = " " + LettyText.normalize(text) + " ";
                boolean named = false;
                List<String> names = new ArrayList<>();
                names.add(s.title);
                if (!s.namesEn.isEmpty()) names.add(s.namesEn.get(0));
                for (String n : names) if (nt.contains(" " + LettyText.normalize(n) + " ")) named = true;
                if (!named) t = true;
            }
            target = t != null ? t : !Boolean.TRUE.equals(current);
        }

        if (Objects.equals(target, current)) return Plan.noop(target);
        if ("change_safer".equals(s.letty) && !s.safer(current, target)) {
            Plan p = new Plan("open");
            p.reason = "less_private";
            return p;
        }
        return Plan.set(target);
    }

    /** Reply to Letty's "which one?": "17", "dusra wala", "haan", an option name; out-of-range → clamped. */
    public static Object answerValue(Catalog.Setting s, String text, List<Object> suggest) {
        List<String> toks = LettyText.tokens(text);
        if ("int".equals(s.type)) {
            List<Integer> raw = numbersOf(toks);
            Integer inRange = null;
            for (int n : raw) if (n >= s.min && n <= s.max) inRange = n;
            if (inRange != null) return inRange;
            if (!raw.isEmpty() && raw.get(raw.size() - 1) < 1000) return clamp(s, raw.get(raw.size() - 1));
        }
        if ("enum".equals(s.type)) {
            Object v = enumValue(s, text);
            if (v != null) return v;
        }
        Map<String, Integer> ord = new HashMap<>();
        for (String w : new String[]{"first", "pehla", "pehle", "1st"}) ord.put(w, 0);
        for (String w : new String[]{"second", "doosra", "dusra", "2nd"}) ord.put(w, 1);
        for (String t : toks) if (ord.containsKey(t) && ord.get(t) < suggest.size()) return suggest.get(ord.get(t));
        if (!suggest.isEmpty() && toks.size() <= 4
                && meets(new HashSet<>(toks), set("haan", "han", "yes", "ok", "okay", "theek", "thik", "sure", "kar", "karo")))
            return suggest.get(0);
        return null;
    }

    public static boolean mentionsValue(Catalog.Setting s, String text) {
        if ("int".equals(s.type)) return !numbers(text).isEmpty() || direction(s.id, text) != 0;
        if ("enum".equals(s.type)) return enumValue(s, text) != null;
        if ("bool".equals(s.type)) return onOff(text) != null;
        return false;
    }

    public static boolean refersBack(String text) {
        List<String> toks = LettyText.tokens(text);
        return meets(new HashSet<>(toks), REFER) || toks.size() <= 4;
    }

    public static Boolean yesNo(String text) {
        Set<String> s = new HashSet<>(LettyText.tokens(text));
        if (meets(s, set("haan", "han", "ha", "yes", "yeah", "yup", "ok", "okay", "theek", "thik", "sure", "apply", "kar", "karo", "kardo", "done"))
                && !meets(s, set("nahi", "nahin", "no", "mat", "cancel", "rehne"))) return true;
        if (meets(s, set("nahi", "nahin", "no", "nope", "mat", "cancel", "rehne", "chhodo", "undo"))) return false;
        return null;
    }
}
