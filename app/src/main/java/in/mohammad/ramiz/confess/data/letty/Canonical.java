package in.mohammad.ramiz.confess.data.letty;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The bytes the Mac signs (ConfessModel scripts/p1_package.py) and the server checks:
 *   json.dumps(manifest_without_signature, sort_keys=True, separators=(",", ":"), ensure_ascii=False)
 * Must match Python byte for byte, or every signature check fails.
 */
public final class Canonical {

    private Canonical() { }

    public static byte[] bytesWithoutSignature(JsonObject manifest) {
        JsonObject body = new JsonObject();
        for (String k : manifest.keySet()) if (!"signature".equals(k)) body.add(k, manifest.get(k));
        StringBuilder sb = new StringBuilder();
        write(body, sb);
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    static void write(JsonElement e, StringBuilder sb) {
        if (e == null || e.isJsonNull()) {
            sb.append("null");
        } else if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            List<String> keys = new ArrayList<>(o.keySet());
            Collections.sort(keys);                       // ASCII keys: same order as Python
            sb.append('{');
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) sb.append(',');
                string(keys.get(i), sb);
                sb.append(':');
                write(o.get(keys.get(i)), sb);
            }
            sb.append('}');
        } else if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            sb.append('[');
            for (int i = 0; i < a.size(); i++) {
                if (i > 0) sb.append(',');
                write(a.get(i), sb);
            }
            sb.append(']');
        } else {
            JsonPrimitive p = e.getAsJsonPrimitive();
            if (p.isBoolean()) sb.append(p.getAsBoolean() ? "true" : "false");
            else if (p.isNumber()) number(p, sb);
            else string(p.getAsString(), sb);
        }
    }

    private static void number(JsonPrimitive p, StringBuilder sb) {
        String raw = p.getAsNumber().toString();
        // The manifest only has integers; write them the way Python does (no ".0", no exponent).
        try {
            sb.append(new java.math.BigDecimal(raw).toBigIntegerExact().toString());
        } catch (ArithmeticException notInteger) {
            sb.append(raw);
        }
    }

    private static void string(String s, StringBuilder sb) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
    }
}
