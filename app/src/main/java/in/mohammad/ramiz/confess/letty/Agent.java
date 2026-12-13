package in.mohammad.ramiz.confess.letty;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Letty's message pipeline (port of ConfessModel letty/agent.py):
 *
 *   safety → open question (17 / dusra / haan / nahi) → context ("isko 16") → Core
 *   → value rules → ask / confirm / Apply / Undo  · or →  Brain (persona chat, <confession>, <safety/>)
 *
 * Runs on a background thread; events go to {@link Listener}. Nothing here touches Android, so the
 * same code is tested on a desktop JVM against the Python reference.
 */
public final class Agent {

    /** Current values of the real settings (the app) or a map (tests). */
    public interface SettingsStore {
        Object get(String id);
        /** Change it; returns false if it couldn't (the agent then opens the screen instead). */
        boolean set(String id, Object value);
        /** Can Letty change this one here? (false → she opens its screen instead of asking to Apply) */
        default boolean canChange(String id) { return true; }
    }

    /** Letty Brain (llama.cpp on the phone). */
    public interface Brain {
        interface Sink { void piece(String text); }
        /** Generates the reply to the last (unanswered) turn; returns the raw text. */
        Result generate(Fmt.Persona persona, List<Fmt.Turn> turns, float temperature, Sink sink);
        final class Result {
            public final String raw;
            public final long msFirst;
            public final float tokPerSec;
            public Result(String raw, long msFirst, float tokPerSec) { this.raw = raw; this.msFirst = msFirst; this.tokPerSec = tokPerSec; }
        }
    }

    public interface Listener {
        default void letty(String text) { }
        default void debug(String text) { }
        default void confirm(String title, String newValue) { }
        default void applied(String id, Object value, boolean undoable) { }
        default void open(Catalog.Setting s) { }
        default void streamStart() { }
        default void stream(String visibleSoFar) { }
        default void reply(Fmt.Reply r, Brain.Result stats) { }
        default void confession(String text) { }
        default void post(String text) { }
        default void read(String text) { }
    }

    static final Set<String> META = new HashSet<>(Arrays.asList(
            "greet", "thanks", "bye", "what_can_you_do", "undo", "make_confession", "read_aloud", "post_it", "chat", "crisis"));

    private final Catalog catalog;
    private final CoreModel core;
    private final SettingsStore store;
    private final Random rng = new Random();
    private Brain brain;
    private Fmt.Persona persona;

    private final Deque<Object[]> undo = new ArrayDeque<>();     // {id, oldValue}
    private Pending pending;
    private final List<Fmt.Turn> turns = new ArrayList<>();
    private String draft;
    private boolean lastHi;
    private String lastSetting;
    private int lastAge = 99;
    public volatile float temperature = 0.7f;
    public volatile boolean brainOnly = false;

    private static final class Pending {
        final String setting;
        final Object value;               // set → waiting for Apply / Cancel
        final List<Object> suggest;       // set → waiting for "which one?"
        Pending(String setting, Object value, List<Object> suggest) { this.setting = setting; this.value = value; this.suggest = suggest; }
        boolean confirm() { return suggest == null; }
    }

    public Agent(Catalog catalog, CoreModel core, SettingsStore store, Fmt.Persona persona) {
        this.catalog = catalog;
        this.core = core;
        this.store = store;
        this.persona = persona;
    }

    public synchronized void setBrain(Brain b) { this.brain = b; }
    public synchronized boolean hasBrain() { return brain != null; }
    public synchronized void setPersona(Fmt.Persona p) { this.persona = p; }
    public synchronized Fmt.Persona persona() { return persona; }
    public synchronized String draft() { return draft; }
    public synchronized boolean canUndo() { return !undo.isEmpty(); }
    public synchronized boolean awaitingConfirm() { return pending != null && pending.confirm(); }

    public synchronized void resetChat() {
        turns.clear();
        pending = null;
        draft = null;
        lastSetting = null;
        lastAge = 99;
    }

    // ── actions from buttons ────────────────────────────────────────────────

    public synchronized void applyPending(Listener l) {
        if (pending == null || !pending.confirm()) return;
        Catalog.Setting s = catalog.get(pending.setting);
        Object v = pending.value;
        pending = null;
        apply(s, v, lastHi, l);
    }

    public synchronized void cancelPending(Listener l) {
        if (pending != null) {
            pending = null;
            l.letty(Lines.say("cancel", lastHi, rng));
        }
    }

    public synchronized void undo(Listener l) {
        if (undo.isEmpty()) {
            l.letty(Lines.say("nothing_to_undo", lastHi, rng));
            return;
        }
        Object[] u = undo.pop();
        store.set((String) u[0], u[1]);
        l.letty(Lines.say("undo", lastHi, rng));
        l.applied((String) u[0], u[1], !undo.isEmpty());
    }

    private void apply(Catalog.Setting s, Object v, boolean hi, Listener l) {
        Object old = store.get(s.id);
        if (!store.set(s.id, v)) {
            l.letty(Lines.say("open", hi, rng, "title", s.title));
            l.open(s);
            return;
        }
        undo.push(new Object[]{s.id, old});
        l.letty(Lines.say("done", hi, rng, "title", s.title, "new", Lines.fmtValue(s, v)));
        l.applied(s.id, v, true);
    }

    // ── one message ─────────────────────────────────────────────────────────

    public void handle(String msg, Listener l) {
        Brain b;
        synchronized (this) {
            boolean hi = LettyText.isHinglish(msg) || (lastHi && msg.trim().split("\\s+").length <= 3);
            lastHi = hi;
            if (!handleCore(msg, hi, l)) return;     // fully handled without Brain
            b = brain;
            if (b == null) return;
            turns.add(new Fmt.Turn(msg, null));
        }
        runBrain(b, msg, l);                        // outside the lock: generation takes a moment
    }

    /** @return true if the message should go to Brain. */
    private boolean handleCore(String msg, boolean hi, Listener l) {
        if (Safety.isCrisis(msg)) {
            pending = null;
            l.letty(Safety.reply(hi));
            return false;
        }
        if (brainOnly && brain != null) return true;

        if (pending != null) {
            List<CoreModel.Guess> g0 = core.predict(msg, 1);
            if (msg.trim().split("\\s+").length > 3 && !g0.get(0).label.equals(pending.setting)
                    && g0.get(0).p >= 0.6f && !"chat".equals(g0.get(0).label)) {
                l.debug("new request (" + g0.get(0) + ") — dropping the open question");
                pending = null;
            }
        }
        if (pending != null) {
            Catalog.Setting s = catalog.get(pending.setting);
            if (pending.confirm()) {
                Boolean yn = Rules.yesNo(msg);
                if (Boolean.TRUE.equals(yn)) { applyPending(l); return false; }
                if (Boolean.FALSE.equals(yn)) { cancelPending(l); return false; }
            } else {
                Object v = Rules.answerValue(s, msg, pending.suggest);
                List<Integer> nums = Rules.numbers(msg);
                if (v != null && "int".equals(s.type) && !nums.isEmpty() && !v.equals(nums.get(nums.size() - 1))) {
                    pending = null;
                    limit(s, nums.get(nums.size() - 1), v, hi, l);
                    return false;
                }
                if (v != null) { pending = null; apply(s, v, hi, l); return false; }
                if (Boolean.FALSE.equals(Rules.yesNo(msg))) { cancelPending(l); return false; }
            }
            pending = null;
        }

        lastAge++;
        List<CoreModel.Guess> top = core.predict(msg, 2);
        String label = top.get(0).label;
        float p = top.get(0).p;
        if (lastSetting != null && lastAge <= 3) {
            Catalog.Setting ls = catalog.get(lastSetting);
            boolean otherConfident = catalog.get(label) != null && !label.equals(ls.id) && p >= 0.8f;
            if (!otherConfident && Rules.mentionsValue(ls, msg) && Rules.refersBack(msg)) {
                l.debug("context: still about " + ls.id + " (Core said " + top.get(0) + ")");
                setting(ls, msg, 1f, hi, l);
                return false;
            }
        }
        if (p < core.chatThreshold && !"chat".equals(label)) {
            l.debug("Core unsure: " + top.get(0) + " vs " + top.get(1) + " → chat");
            label = "chat";
        }
        if ("crisis".equals(label)) { l.letty(Safety.reply(hi)); return false; }
        Catalog.Setting s = catalog.get(label);
        if (s != null) { setting(s, msg, p, hi, l); return false; }
        if (!"chat".equals(label)) l.debug("Core: " + label + " " + String.format(java.util.Locale.ROOT, "%.2f", p));

        switch (label) {
            case "undo": undo(l); return false;
            case "read_aloud": if (draft != null) { l.read(draft); return false; } break;
            case "post_it": if (draft != null) { l.letty(Lines.say("post", hi, rng)); l.post(draft); return false; } break;
            default: break;
        }
        if (Arrays.asList("greet", "thanks", "bye", "what_can_you_do").contains(label) && !(brain != null && !turns.isEmpty())) {
            l.letty(Lines.say(label, hi, rng));
            return false;
        }
        if (brain == null) {
            l.letty(Lines.say("chat".equals(label) || "make_confession".equals(label) ? "chat_no_brain" : "not_sure", hi, rng));
            return false;
        }
        return true;
    }

    private void limit(Catalog.Setting s, int asked, Object v, boolean hi, Listener l) {
        Object[] kw = {"asked", asked, "title", s.title, "min", s.min, "max", s.max, "new", Lines.fmtValue(s, v)};
        if (v.equals(store.get(s.id))) {
            l.letty(Lines.say("limit_noop", hi, rng, kw));
            return;
        }
        l.letty(Lines.say("limit", hi, rng, kw));
        pending = new Pending(s.id, v, null);
        l.confirm(s.title, Lines.fmtValue(s, v));
    }

    private void setting(Catalog.Setting s, String msg, float p, boolean hi, Listener l) {
        lastSetting = s.id;
        lastAge = 0;
        Object cur = store.get(s.id);
        Rules.Plan plan = Rules.plan(s, msg, cur);
        l.debug("Core: " + s.id + " " + String.format(java.util.Locale.ROOT, "%.2f", p) + " → " + plan);
        if (!s.openOnly() && !store.canChange(s.id)) {           // e.g. stored on the server in this build
            l.letty(Lines.say("open", hi, rng, "title", s.title));
            l.open(s);
        } else if (plan.limit) {
            limit(s, plan.asked, plan.value, hi, l);
        } else if (s.requires != null && !Boolean.TRUE.equals(store.get(s.requires)) && "set".equals(plan.op)) {
            l.letty(Lines.say("needs", hi, rng, "req", catalog.get(s.requires).title));
        } else if ("set".equals(plan.op)) {
            String nv = Lines.fmtValue(s, plan.value);
            l.letty(Lines.say("confirm", hi, rng, "title", s.title, "new", nv));
            pending = new Pending(s.id, plan.value, null);
            l.confirm(s.title, nv);
        } else if ("ask".equals(plan.op)) {
            String curText = Lines.fmtValue(s, cur);
            String opts = Lines.optsText(s, plan.suggest, hi);
            if ("int".equals(s.type) && plan.dir == 0) {
                l.letty(Lines.say("ask_int_neutral", hi, rng, "cur", curText, "opts", opts, "min", s.min, "max", s.max));
            } else if ("int".equals(s.type)) {
                l.letty(Lines.say("ask_int", hi, rng, "cur", curText, "opts", opts,
                        "dir_word", plan.dir > 0 ? "bada" : "chhota", "dir_word_en", plan.dir > 0 ? "bigger" : "smaller"));
            } else {
                l.letty(Lines.say("ask_enum", hi, rng, "title", s.title, "opts", opts));
            }
            pending = new Pending(s.id, null, plan.suggest);
        } else if ("noop".equals(plan.op)) {
            l.letty(Lines.say("noop", hi, rng, "title", s.title, "new", Lines.fmtValue(s, plan.value)));
        } else {
            l.letty(Lines.say("less_private".equals(plan.reason) ? "open_less_private" : "open", hi, rng, "title", s.title));
            l.open(s);
        }
    }

    private void runBrain(Brain b, String msg, Listener l) {
        Fmt.Persona per;
        List<Fmt.Turn> snapshot;
        synchronized (this) {
            per = persona;
            snapshot = new ArrayList<>(turns);
        }
        l.streamStart();
        StringBuilder acc = new StringBuilder();
        Brain.Result res = b.generate(per, snapshot, temperature, piece -> {
            acc.append(piece);
            l.stream(Fmt.visible(acc.toString()));
        });
        Fmt.Reply r = Fmt.parse(res.raw);
        boolean hi;
        synchronized (this) {
            if (!turns.isEmpty()) turns.get(turns.size() - 1).model = res.raw;
            if (r.confession != null) draft = r.confession;
            hi = lastHi;
        }
        l.reply(r, res);
        if (r.safety) l.letty(Safety.reply(hi));
        if (r.confession != null) l.confession(r.confession);
    }
}
