package in.mohammad.ramiz.confess.letty;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Every Confess setting Letty knows (assets/letty/settings_catalog.json — the same file as
 * ConfessModel data/settings_catalog.json). Port of letty/catalog.py.
 * Values are Integer, String or Boolean.
 */
public final class Catalog {

    public static final class Value {
        public final Object v;
        public final Object code;
        public final String label;
        public final List<String> aliases;
        Value(Object v, Object code, String label, List<String> aliases) {
            this.v = v; this.code = code; this.label = label; this.aliases = aliases;
        }
    }

    public static final class Setting {
        public String id, screen, title, type, letty, unit = "";
        public List<String> namesEn = new ArrayList<>(), namesHi = new ArrayList<>();
        public Integer min, max;
        public int step = 1;
        public Object def;
        public List<Value> values = new ArrayList<>();
        public List<Object> saferOrder = new ArrayList<>();
        public Map<String, Integer> presets = new LinkedHashMap<>();
        public Map<String, Integer> special = new LinkedHashMap<>();
        public String requires;
        public boolean negationMeansOn;

        public Value value(Object v) {
            for (Value x : values) if (Objects.equals(x.v, v)) return x;
            return null;
        }

        /** True if moving a → b keeps or improves privacy (only matters for change_safer). */
        public boolean safer(Object a, Object b) {
            if (saferOrder.isEmpty()) return true;
            int ia = saferOrder.indexOf(a), ib = saferOrder.indexOf(b);
            if (ia < 0 || ib < 0) return false;
            return ib <= ia;
        }

        public String labelOf(Object v) {
            if ("enum".equals(type)) {
                Value x = value(v);
                return x != null ? x.label : String.valueOf(v);
            }
            if ("bool".equals(type)) return Boolean.TRUE.equals(v) ? "on" : "off";
            return String.valueOf(v);
        }

        public boolean openOnly() {
            return "open".equals(letty) || "order".equals(type) || "action".equals(type)
                    || "picker".equals(type) || "help".equals(type);
        }
    }

    public final int version;
    public final Map<String, Setting> settings = new LinkedHashMap<>();

    private Catalog(int version) { this.version = version; }

    public static Catalog parse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        Catalog c = new Catalog(root.get("version").getAsInt());
        JsonArray arr = root.getAsJsonArray("settings");
        Map<String, JsonObject> byId = new LinkedHashMap<>();
        for (JsonElement e : arr) byId.put(e.getAsJsonObject().get("id").getAsString(), e.getAsJsonObject());
        for (JsonObject o : byId.values()) {
            Setting s = new Setting();
            s.id = str(o, "id");
            s.screen = str(o, "screen");
            s.title = str(o, "title");
            s.type = str(o, "type");
            s.letty = str(o, "letty");
            s.unit = o.has("unit") ? str(o, "unit") : "";
            s.namesEn = strings(o, "names_en");
            s.namesHi = strings(o, "names_hi");
            if (o.has("min")) s.min = o.get("min").getAsInt();
            if (o.has("max")) s.max = o.get("max").getAsInt();
            if (o.has("step")) s.step = o.get("step").getAsInt();
            if (o.has("default")) s.def = scalar(o.get("default"));
            JsonArray vals = o.has("values") ? o.getAsJsonArray("values")
                    : o.has("values_from") ? byId.get(str(o, "values_from")).getAsJsonArray("values") : null;
            if (vals != null) {
                for (JsonElement ve : vals) {
                    JsonObject v = ve.getAsJsonObject();
                    s.values.add(new Value(scalar(v.get("v")), scalar(v.get("code")), str(v, "label"), strings(v, "aliases")));
                }
            }
            if (o.has("safer_order")) for (JsonElement x : o.getAsJsonArray("safer_order")) s.saferOrder.add(scalar(x));
            if (o.has("presets")) for (Map.Entry<String, JsonElement> en : o.getAsJsonObject("presets").entrySet())
                s.presets.put(en.getKey(), en.getValue().getAsInt());
            if (o.has("special")) for (Map.Entry<String, JsonElement> en : o.getAsJsonObject("special").entrySet())
                s.special.put(en.getKey(), en.getValue().getAsInt());
            if (o.has("requires")) s.requires = str(o, "requires");
            s.negationMeansOn = o.has("negation_means_on") && o.get("negation_means_on").getAsBoolean();
            c.settings.put(s.id, s);
        }
        return c;
    }

    public Setting get(String id) { return settings.get(id); }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    private static List<String> strings(JsonObject o, String k) {
        if (!o.has(k)) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray(k)) out.add(e.getAsString());
        return out;
    }

    /** JSON scalar → Integer / Boolean / String (like Python's json). */
    static Object scalar(JsonElement e) {
        if (e == null || e.isJsonNull()) return null;
        JsonPrimitive p = e.getAsJsonPrimitive();
        if (p.isBoolean()) return p.getAsBoolean();
        if (p.isNumber()) return p.getAsInt();
        return p.getAsString();
    }
}
