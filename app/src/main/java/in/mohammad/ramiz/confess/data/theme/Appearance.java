package in.mohammad.ramiz.confess.data.theme;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One theme pack as the server sent it for this phone (GET /appearance → theme / next).
 * Only overrides: anything missing means "the app as it ships". Everything is read defensively —
 * unknown keys are ignored and a bad value just falls back to the default.
 */
public final class Appearance {

    /** A theme image / animation: {sha, type, w, h, path, url}. */
    public static final class Asset {
        @NonNull public final String sha;
        @NonNull public final String type;      // png · webp · svg · json
        @NonNull public final String path;      // /api/v2/appearance/assets/<sha>.<ext>
        public final int w, h;

        Asset(@NonNull String sha, @NonNull String type, @NonNull String path, int w, int h) {
            this.sha = sha; this.type = type; this.path = path; this.w = w; this.h = h;
        }

        /** Android draws PNG / WebP; SVG and Lottie are skipped (the built-in look shows instead). */
        public boolean drawable() {
            return "png".equals(type) || "webp".equals(type);
        }

        @Nullable
        static Asset of(@Nullable JsonElement e) {
            if (e == null || !e.isJsonObject()) return null;
            JsonObject o = e.getAsJsonObject();
            String sha = str(o, "sha"), type = str(o, "type"), path = str(o, "path");
            if (sha == null || type == null || path == null || !sha.matches("[0-9a-f]{64}")) return null;
            return new Asset(sha, type, path, num(o, "w", 0), num(o, "h", 0));
        }
    }

    public static final class Banner {
        @NonNull public final String id, slot, title;
        @Nullable public final String subtitle, link, cta;
        @Nullable public final Asset image;
        @Nullable public final Integer background, textColor;
        public final boolean dismissible;
        public final long startsAt, endsAt;     // 0 = open

        Banner(JsonObject o) {
            id = nz(str(o, "id"));
            slot = nz(str(o, "slot"));
            title = nz(str(o, "title"));
            subtitle = str(o, "subtitle");
            link = str(o, "link");
            cta = str(o, "cta");
            image = Asset.of(o.get("image"));
            background = color(str(o, "background"));
            textColor = color(str(o, "textColor"));
            dismissible = !o.has("dismissible") || bool(o, "dismissible", true);
            startsAt = time(str(o, "startsAt"));
            endsAt = time(str(o, "endsAt"));
        }

        public boolean showingAt(long now) {
            return (startsAt == 0 || startsAt <= now) && (endsAt == 0 || endsAt > now);
        }
    }

    @NonNull private final JsonObject raw;
    @NonNull public final String id;
    public final int version;
    public final int priority;
    public final long startsAt, endsAt;          // epoch ms, 0 = open

    private Appearance(@NonNull JsonObject raw) {
        this.raw = raw;
        id = nz(str(raw, "id"));
        version = num(raw, "version", 0);
        priority = num(raw, "priority", 0);
        startsAt = time(str(raw, "startsAt"));
        endsAt = time(str(raw, "endsAt"));
    }

    @Nullable
    public static Appearance of(@Nullable JsonElement e) {
        if (e == null || !e.isJsonObject()) return null;
        Appearance a = new Appearance(e.getAsJsonObject());
        return a.id.isEmpty() ? null : a;
    }

    /** Changes whenever the pack (or its contents) changes. */
    @NonNull
    public String stamp() {
        return id + ":" + version;
    }

    public boolean liveAt(long now) {
        return (startsAt == 0 || startsAt <= now) && (endsAt == 0 || endsAt > now);
    }

    // ── Sections ──────────────────────────────────────────────────────────

    @Nullable
    private JsonObject sec(String name) {
        JsonElement e = raw.get(name);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
    }

    /** token (camelCase, e.g. "amber") → colour. */
    @NonNull
    public Map<String, Integer> palette() {
        Map<String, Integer> out = new HashMap<>();
        JsonObject p = sec("palette");
        JsonElement c = p == null ? null : p.get("colors");
        if (c != null && c.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : c.getAsJsonObject().entrySet()) {
                Integer v = e.getValue().isJsonPrimitive() ? color(e.getValue().getAsString()) : null;
                if (v != null) out.put(e.getKey(), v);
            }
        }
        return out;
    }

    @NonNull
    public String costume() {
        JsonObject a = sec("art");
        String v = a == null ? null : str(a, "lettyCostume");
        return v == null ? "none" : v;
    }

    @Nullable
    public Asset art(@NonNull String key) {          // splash · feedHeader · appBarMark
        JsonObject a = sec("art");
        return a == null ? null : Asset.of(a.get(key));
    }

    @NonNull
    public List<Banner> banners(@NonNull String slot, long now) {
        JsonElement items = raw.get("banners");
        if (items == null || !items.isJsonArray()) return Collections.emptyList();
        List<Banner> out = new ArrayList<>();
        for (JsonElement e : items.getAsJsonArray()) {
            if (!e.isJsonObject()) continue;
            Banner b = new Banner(e.getAsJsonObject());
            if (slot.equals(b.slot) && !b.id.isEmpty() && !b.title.isEmpty() && b.showingAt(now)) out.add(b);
        }
        return out;
    }

    @NonNull
    public List<Asset> assets() {
        List<Asset> out = new ArrayList<>();
        for (String k : new String[]{"splash", "feedHeader", "appBarMark"}) {
            Asset a = art(k);
            if (a != null) out.add(a);
        }
        JsonElement items = raw.get("banners");
        if (items != null && items.isJsonArray()) {
            for (JsonElement e : items.getAsJsonArray()) {
                if (e.isJsonObject()) {
                    Asset a = Asset.of(e.getAsJsonObject().get("image"));
                    if (a != null) out.add(a);
                }
            }
        }
        return out;
    }

    @NonNull
    public String ornament() {
        JsonObject c = sec("cards");
        String v = c == null ? null : str(c, "ornament");
        return v == null ? "none" : v;
    }

    @NonNull
    public String burst() {
        JsonObject c = sec("cards");
        String v = c == null ? null : str(c, "burst");
        return v == null ? "heart" : v;
    }

    @NonNull
    public String ambient() {
        JsonObject f = sec("effects");
        String v = f == null ? null : str(f, "ambient");
        return v == null ? "none" : v;
    }

    @NonNull
    public String intensity() {
        JsonObject f = sec("effects");
        String v = f == null ? null : str(f, "intensity");
        return v == null ? "low" : v;
    }

    public boolean effectOn(@NonNull String screen) {
        if ("none".equals(ambient())) return false;
        JsonObject f = sec("effects");
        List<String> screens = f == null ? null : strings(f.get("screens"));
        return screens == null ? "feed".equals(screen) : screens.contains(screen);
    }

    @Nullable
    public List<String> bottomBar() {
        JsonObject l = sec("layout");
        return l == null ? null : strings(l.get("bottomBar"));
    }

    @Nullable
    public List<String> meOrder() {
        JsonObject l = sec("layout");
        return l == null ? null : strings(l.get("meOrder"));
    }

    @Nullable
    public List<String> meHidden() {
        JsonObject l = sec("layout");
        return l == null ? null : strings(l.get("meHidden"));
    }

    /** null = the app's default. */
    @Nullable
    public Boolean storyTray() {
        JsonObject l = sec("layout");
        JsonElement e = l == null ? null : l.get("storyTray");
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : null;
    }

    @Nullable
    public String copy(@NonNull String key) {
        JsonObject c = sec("copy");
        JsonElement s = c == null ? null : c.get("strings");
        if (s == null || !s.isJsonObject()) return null;
        String v = str(s.getAsJsonObject(), key);
        return v == null || v.trim().isEmpty() ? null : v;
    }

    // ── JSON helpers ──────────────────────────────────────────────────────

    @Nullable
    static String str(@NonNull JsonObject o, @NonNull String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    static int num(@NonNull JsonObject o, @NonNull String k, int def) {
        try {
            JsonElement e = o.get(k);
            return e != null && e.isJsonPrimitive() ? e.getAsInt() : def;
        } catch (RuntimeException ex) {
            return def;
        }
    }

    static boolean bool(@NonNull JsonObject o, @NonNull String k, boolean def) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : def;
    }

    @Nullable
    static List<String> strings(@Nullable JsonElement e) {
        if (e == null || !e.isJsonArray()) return null;
        List<String> out = new ArrayList<>();
        for (JsonElement x : (JsonArray) e) if (x.isJsonPrimitive()) out.add(x.getAsString());
        return out;
    }

    /** "#RRGGBB" → opaque colour, anything else → null. */
    @Nullable
    static Integer color(@Nullable String hex) {
        if (hex == null || !hex.matches("#[0-9a-fA-F]{6}")) return null;
        return 0xFF000000 | Integer.parseInt(hex.substring(1), 16);
    }

    static long time(@Nullable String iso) {
        if (iso == null || iso.isEmpty()) return 0;
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (RuntimeException e) {
            try {
                return java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli();
            } catch (RuntimeException e2) {
                return 0;
            }
        }
    }

    @NonNull
    private static String nz(@Nullable String s) {
        return s == null ? "" : s;
    }
}
