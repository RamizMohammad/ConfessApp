package in.mohammad.ramiz.confess.letty;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Brain prompt / reply format — exactly as trained (ConfessModel letty/fmt.py).
 *
 *   <bos><start_of_turn>user
 *   [Letty · persona: Didi (elder sister) · calls you: chhote · tone: … · Hinglish: high · emoji: some]
 *   first message<end_of_turn>
 *   <start_of_turn>model
 *   reply
 *   [pose:hug]<end_of_turn>
 *
 * Replies: "<text>\n[pose:x]", "<confession>\n…\n</confession>\n<line>\n[pose:x]", or "<safety/>".
 */
public final class Fmt {

    public static final List<String> POSES = Arrays.asList("wave", "wink", "sleepy", "peek", "hug", "party", "chai", "shush");
    public static final String BOS = "<bos>", SOT = "<start_of_turn>", EOT = "<end_of_turn>";
    public static final int MAX_TURNS = 6;

    public static final class Persona {
        public String id, name, relation, callsUser, tone, hinglish, emoji, style;
    }

    /** One turn: what the user said and (once answered) Brain's raw reply. */
    public static final class Turn {
        public final String user;
        public String model;
        public Turn(String user, String model) { this.user = user; this.model = model; }
    }

    public static final class Reply {
        public final String text, pose, confession;
        public final boolean safety;
        Reply(String text, String pose, String confession, boolean safety) {
            this.text = text; this.pose = pose; this.confession = confession; this.safety = safety;
        }
    }

    private Fmt() { }

    public static Map<String, Persona> parsePersonas(String json) {
        Map<String, Persona> out = new LinkedHashMap<>();
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        for (JsonElement e : root.getAsJsonArray("personas")) {
            JsonObject o = e.getAsJsonObject();
            Persona p = new Persona();
            p.id = o.get("id").getAsString();
            p.name = o.get("name").getAsString();
            p.relation = o.get("relation").getAsString();
            p.callsUser = o.has("calls_user") ? o.get("calls_user").getAsString() : "";
            p.tone = o.get("tone").getAsString();
            p.hinglish = o.get("hinglish").getAsString();
            p.emoji = o.get("emoji").getAsString();
            p.style = o.has("style") ? o.get("style").getAsString() : "";
            out.put(p.id, p);
        }
        return out;
    }

    public static String header(Persona p) {
        StringBuilder b = new StringBuilder("[Letty · persona: ").append(p.name).append(" (").append(p.relation).append(")");
        if (p.callsUser != null && !p.callsUser.isEmpty()) b.append(" · calls you: ").append(p.callsUser);
        b.append(" · tone: ").append(p.tone).append(" · Hinglish: ").append(p.hinglish).append(" · emoji: ").append(p.emoji).append("]");
        return b.toString();
    }

    /** The prompt for the next reply: last MAX_TURNS turns, the newest one unanswered. */
    public static String prompt(Persona p, List<Turn> turns) {
        List<Turn> t = turns.subList(Math.max(0, turns.size() - MAX_TURNS), turns.size());
        StringBuilder b = new StringBuilder(BOS);
        for (int i = 0; i < t.size(); i++) {
            Turn turn = t.get(i);
            String body = i == 0 ? header(p) + "\n" + turn.user : turn.user;
            b.append(SOT).append("user\n").append(body).append(EOT).append("\n").append(SOT).append("model\n");
            if (turn.model != null) b.append(turn.model).append(EOT).append("\n");
        }
        return b.toString();
    }

    private static final Pattern POSE = Pattern.compile("\\[pose:([a-z]+)\\]\\s*$");
    private static final Pattern CONF = Pattern.compile("<confession>\\s*(.*?)\\s*</confession>", Pattern.DOTALL);

    public static Reply parse(String raw) {
        raw = raw.replace(EOT, "").trim();
        if (raw.contains("<safety/>")) return new Reply("", null, null, true);
        String pose = null;
        Matcher m = POSE.matcher(raw);
        if (m.find()) {
            pose = POSES.contains(m.group(1)) ? m.group(1) : null;
            raw = raw.substring(0, m.start()).trim();
        }
        String conf = null;
        Matcher c = CONF.matcher(raw);
        if (c.find()) {
            conf = c.group(1).trim();
            raw = (raw.substring(0, c.start()) + raw.substring(c.end())).trim();
        }
        return new Reply(raw, pose, conf, false);
    }

    /** What to show while a reply streams in: hide the tags, the pose line and the confession block. */
    public static String visible(String partial) {
        String s = partial;
        int conf = s.indexOf("<confession>");
        if (conf >= 0) {
            int end = s.indexOf("</confession>");
            s = end >= 0 ? s.substring(0, conf) + s.substring(end + "</confession>".length()) : s.substring(0, conf);
        }
        int pose = s.indexOf("[pose");
        if (pose >= 0) s = s.substring(0, pose);
        if (s.contains("<safety")) return "";
        return s.replace(EOT, "").trim();
    }
}
