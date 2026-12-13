package in.mohammad.ramiz.confess.letty;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Letty Core: the settings / intent classifier (fastText-style, int8, ~0.8 MB).
 * Port of ConfessModel letty/core.py — the features and hashing must match exactly.
 *
 * Features of a message (after LettyText.normalize):
 *   "w:<word>", "b:<w1> <w2>", "c:<gram>" (char n-grams of "<word>", n = ngram_min..ngram_max)
 * Each → FNV-1a 32-bit of its UTF-8 bytes → bucket = hash mod buckets (unsigned).
 * Model: mean of bucket rows (int8 × emb_scale) → W·h + b (float16 on disk) → softmax.
 */
public final class CoreModel {

    public static final class Guess {
        public final String label;
        public final float p;
        Guess(String label, float p) { this.label = label; this.p = p; }
        @Override public String toString() { return label + " " + String.format(java.util.Locale.ROOT, "%.2f", p); }
    }

    public final List<String> labels = new ArrayList<>();
    public final int buckets, dim, ngramMin, ngramMax, catalogVersion;
    public final float chatThreshold;
    private final float embScale;
    private final byte[] emb;       // buckets × dim
    private final float[] w;        // labels × dim
    private final float[] b;        // labels

    private CoreModel(JsonObject meta, byte[] bin) {
        JsonArray ls = meta.getAsJsonArray("labels");
        for (int i = 0; i < ls.size(); i++) labels.add(ls.get(i).getAsString());
        buckets = meta.get("buckets").getAsInt();
        dim = meta.get("dim").getAsInt();
        ngramMin = meta.get("ngram_min").getAsInt();
        ngramMax = meta.get("ngram_max").getAsInt();
        embScale = meta.get("emb_scale").getAsFloat();
        catalogVersion = meta.has("catalog_version") ? meta.get("catalog_version").getAsInt() : 0;
        chatThreshold = meta.has("chat_threshold") ? meta.get("chat_threshold").getAsFloat() : 0.45f;
        int c = labels.size();
        int need = buckets * dim + 2 * c * dim + 2 * c;
        if (bin.length != need) throw new IllegalArgumentException("core_model.bin is " + bin.length + " bytes, expected " + need);
        emb = new byte[buckets * dim];
        System.arraycopy(bin, 0, emb, 0, emb.length);
        ByteBuffer bb = ByteBuffer.wrap(bin, emb.length, 2 * c * dim + 2 * c).order(ByteOrder.LITTLE_ENDIAN);
        w = new float[c * dim];
        for (int i = 0; i < w.length; i++) w[i] = halfToFloat(bb.getShort());
        b = new float[c];
        for (int i = 0; i < c; i++) b[i] = halfToFloat(bb.getShort());
    }

    public static CoreModel load(File folder) throws IOException {
        JsonObject meta = JsonParser.parseString(new String(
                Files.readAllBytes(new File(folder, "core_meta.json").toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
        return new CoreModel(meta, Files.readAllBytes(new File(folder, "core_model.bin").toPath()));
    }

    static int fnv1a(String s) {
        int h = 0x811C9DC5;
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            h ^= (x & 0xFF);
            h *= 0x01000193;
        }
        return h;
    }

    List<Integer> features(String text) {
        String n = LettyText.normalize(text);
        String[] words = n.isEmpty() ? new String[0] : n.split(" ");
        List<String> feats = new ArrayList<>();
        for (String wd : words) feats.add("w:" + wd);
        for (int i = 0; i + 1 < words.length; i++) feats.add("b:" + words[i] + " " + words[i + 1]);
        for (String wd : words) {
            int[] g = ("<" + wd + ">").codePoints().toArray();      // Python slices by code point
            for (int k = ngramMin; k <= ngramMax; k++) {
                for (int i = 0; i + k <= g.length; i++) feats.add("c:" + new String(g, i, k));
            }
        }
        if (feats.isEmpty()) feats.add("w:");
        List<Integer> out = new ArrayList<>(feats.size());
        for (String f : feats) out.add(Integer.remainderUnsigned(fnv1a(f), buckets));
        return out;
    }

    public float[] probs(String text) {
        List<Integer> f = features(text);
        float[] h = new float[dim];
        for (int idx : f) {
            int off = idx * dim;
            for (int d = 0; d < dim; d++) h[d] += emb[off + d];
        }
        float scale = embScale / f.size();
        for (int d = 0; d < dim; d++) h[d] *= scale;
        int c = labels.size();
        float[] z = new float[c];
        float max = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < c; i++) {
            float s = b[i];
            int off = i * dim;
            for (int d = 0; d < dim; d++) s += w[off + d] * h[d];
            z[i] = s;
            if (s > max) max = s;
        }
        float sum = 0;
        for (int i = 0; i < c; i++) { z[i] = (float) Math.exp(z[i] - max); sum += z[i]; }
        for (int i = 0; i < c; i++) z[i] /= sum;
        return z;
    }

    public List<Guess> predict(String text, int k) {
        float[] p = probs(text);
        List<Guess> out = new ArrayList<>();
        boolean[] used = new boolean[p.length];
        for (int n = 0; n < Math.min(k, p.length); n++) {
            int best = -1;
            for (int i = 0; i < p.length; i++) if (!used[i] && (best < 0 || p[i] > p[best])) best = i;
            used[best] = true;
            out.add(new Guess(labels.get(best), p[best]));
        }
        return out;
    }

    /** IEEE 754 half → float (Android's Half needs API 26 objects; this is plain and fast). */
    static float halfToFloat(short hbits) {
        int h = hbits & 0xFFFF;
        int sign = (h >>> 15) << 31;
        int exp = (h >>> 10) & 0x1F;
        int mant = h & 0x3FF;
        int bits;
        if (exp == 0) {
            if (mant == 0) bits = sign;
            else {                                   // subnormal
                exp = 1;
                while ((mant & 0x400) == 0) { mant <<= 1; exp--; }
                mant &= 0x3FF;
                bits = sign | ((exp + 112) << 23) | (mant << 13);
            }
        } else if (exp == 31) {
            bits = sign | 0x7F800000 | (mant << 13);
        } else {
            bits = sign | ((exp + 112) << 23) | (mant << 13);
        }
        return Float.intBitsToFloat(bits);
    }
}
