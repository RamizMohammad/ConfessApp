package in.mohammad.ramiz.confess.ui.components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * The illustrated banner scenes (Banner patterns 10–25): layered landscapes with depth, haze,
 * light and reflections, all tinted by the banner's colour, drawn in code (nothing to download or
 * moderate). Each scene paints its still layers once into bitmaps (sky + far, near silhouettes) and
 * only the moving parts every frame, so a banner costs two bitmaps and a few dozen shapes a frame.
 *
 * Time {@code t} runs 0 → 1 once per loop; every motion is periodic in it, so loops never jump.
 * Shapes come from a fixed seed per scene and are placed in fractions of the size: the same banner
 * looks the same on every phone, at any aspect ratio (thumbnails, the picker, the Me header).
 */
final class BannerScenes {

    private BannerScenes() { }

    static boolean isScene(int pattern) {
        return pattern >= Banner.AURORA;
    }

    /** The colours a scene paints with (already toned), and the pattern strength. */
    static final class Palette {
        final int glow, mid, base, mid2, base2;
        final float boost;

        Palette(int glow, int mid, int base, int mid2, int base2, float boost) {
            this.glow = glow;
            this.mid = mid;
            this.base = base;
            this.mid2 = mid2;
            this.base2 = base2;
            this.boost = boost;
        }
    }

    @NonNull
    static Scene create(int pattern, @NonNull Palette k, int w, int h, float dp) {
        Scene s;
        switch (pattern) {
            case Banner.AURORA: s = new NorthernLights(k, w, h, dp); break;
            case Banner.CITY: s = new CityNight(k, w, h, dp); break;
            case Banner.LANTERNS: s = new Lanterns(k, w, h, dp); break;
            case Banner.BLOSSOM: s = new BlossomHill(k, w, h, dp); break;
            case Banner.BEACH: s = new BeachSunset(k, w, h, dp); break;
            case Banner.RETRO: s = new Retro(k, w, h, dp); break;
            case Banner.MOUNTAINS: s = new MountainLake(k, w, h, dp); break;
            case Banner.CLOUDS: s = new AboveClouds(k, w, h, dp); break;
            case Banner.FOREST: s = new ForestNight(k, w, h, dp); break;
            case Banner.CONFESS: s = new ConfessDusk(k, w, h, dp); break;
            case Banner.RAINY_WINDOW: s = new RainyWindow(k, w, h, dp); break;
            case Banner.CANDLELIGHT: s = new Candlelight(k, w, h, dp); break;
            case Banner.FOLDED_LETTER: s = new FoldedLetter(k, w, h, dp); break;
            case Banner.SILK: s = new Silk(k, w, h, dp); break;
            case Banner.PLAIN: s = new PlainColour(k, w, h, dp); break;
            default: s = new MilkyWay(k, w, h, dp); break;
        }
        s.build();
        return s;
    }

    // ── Base ─────────────────────────────────────────────────────────────────

    abstract static class Scene {
        final Palette k;
        final int w, h;
        final float dp, u;            // u: a "unit" that follows the banner's size (thumbnails stay in proportion)
        final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
        final Path path = new Path();
        Bitmap back, front;

        Scene(Palette k, int w, int h, float dp) {
            this.k = k;
            this.w = w;
            this.h = h;
            this.dp = dp;
            this.u = Math.max(w, h * 1.6f) / 400f;
            fill.setStyle(Paint.Style.FILL);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
        }

        void build() {
            back = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            drawBack(new Canvas(back));
            if (hasFront()) {
                front = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                drawFront(new Canvas(front));
            }
        }

        void draw(@NonNull Canvas c, float t) {
            c.drawBitmap(back, 0, 0, bmp);
            mid(c, t);
            if (front != null) c.drawBitmap(front, 0, 0, bmp);
            top(c, t);
        }

        void release() {
            if (back != null) back.recycle();
            if (front != null) front.recycle();
            back = front = null;
        }

        abstract void drawBack(Canvas c);

        boolean hasFront() { return false; }

        void drawFront(Canvas c) { }

        void mid(Canvas c, float t) { }

        void top(Canvas c, float t) { }

        // ── helpers ──

        int a(int c, float alpha) {
            return alphaOf(c, Math.round(alpha * k.boost));
        }

        void vgrad(Canvas c, float y0, float y1, int[] cols, float[] pos) {
            fill.setShader(new LinearGradient(0, y0, 0, y1, cols, pos, Shader.TileMode.CLAMP));
            c.drawRect(0, y0, w, y1, fill);
            fill.setShader(null);
        }

        void glow(Canvas c, float x, float y, float r, int col, int alpha) {
            if (r <= 0) return;
            fill.setShader(new RadialGradient(x, y, r, new int[]{alphaOf(col, alpha), alphaOf(col, alpha / 3), alphaOf(col, 0)},
                    new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, fill);
            fill.setShader(null);
        }

        /** A field of small stars in [0, maxY), a few of them bright with a soft halo. */
        void stars(Canvas c, Random r, int n, float maxY, int col, float alphaMul) {
            for (int i = 0; i < n; i++) {
                float x = r.nextFloat() * w, y = (float) Math.pow(r.nextFloat(), 1.4) * maxY;
                float s = (0.35f + r.nextFloat() * r.nextFloat() * 1.1f) * u;
                fill.setColor(alphaOf(col, Math.round((40 + r.nextFloat() * 180) * alphaMul * k.boost)));
                c.drawCircle(x, y, s, fill);
                if (r.nextInt(40) == 0) glow(c, x, y, s * 7, col, Math.round(70 * k.boost));
            }
        }

        /** Midpoint displacement: a natural ridge line, values 0–1. */
        static float[] ridge(Random r, int pow, float rough) {
            int n = (1 << pow) + 1;
            float[] v = new float[n];
            v[0] = r.nextFloat();
            v[n - 1] = r.nextFloat();
            float amp = 1f;
            for (int step = n - 1; step > 1; step /= 2) {
                for (int i = step / 2; i < n; i += step) {
                    v[i] = (v[i - step / 2] + v[i + step / 2]) / 2f + (r.nextFloat() * 2 - 1) * amp;
                }
                amp *= rough;
            }
            float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (float x : v) { lo = Math.min(lo, x); hi = Math.max(hi, x); }
            for (int i = 0; i < n; i++) v[i] = (v[i] - lo) / Math.max(1e-4f, hi - lo);
            return v;
        }

        /** A filled range: the ridge from left to right at base - v·amp, down to {@code bottom}. */
        Path range(float[] v, float base, float amp, float bottom) {
            Path p = new Path();
            p.moveTo(0, bottom);
            for (int i = 0; i < v.length; i++) p.lineTo(w * i / (float) (v.length - 1), base - v[i] * amp);
            p.lineTo(w, bottom);
            p.close();
            return p;
        }

        /** A pine: trunk and stacked tiers, pointing up from (x, baseY). */
        Path pine(float x, float baseY, float tall) {
            Path p = new Path();
            float wid = tall * 0.36f;
            int tiers = 4;
            for (int i = 0; i < tiers; i++) {
                float top = baseY - tall + tall * 0.2f * i, bot = baseY - tall * 0.12f - tall * (0.62f - 0.17f * i);
                float half = wid * (0.45f + 0.18f * i);
                p.moveTo(x, top);
                p.lineTo(x + half, bot + tall * 0.06f);
                p.lineTo(x - half, bot + tall * 0.06f);
                p.close();
            }
            p.addRect(x - tall * 0.025f, baseY - tall * 0.14f, x + tall * 0.025f, baseY, Path.Direction.CW);
            return p;
        }

        /** A row of pines along a baseline (with jitter), as one path. */
        Path forest(Random r, float baseY, float minH, float maxH, float spacing, float jitterY) {
            Path p = new Path();
            for (float x = -spacing; x < w + spacing; x += spacing * (0.55f + r.nextFloat() * 0.6f)) {
                float tall = minH + (maxH - minH) * (float) Math.pow(r.nextFloat(), 1.3);
                p.addPath(pine(x, baseY + r.nextFloat() * jitterY, tall));
            }
            p.addRect(0, baseY - maxH * 0.16f, w, h, Path.Direction.CW);     // undergrowth hides the trunks
            return p;
        }

        /** Draws {@code layer} mirrored under the horizon (a still-water reflection), dimmed. */
        void reflect(Canvas c, Bitmap layer, float horizon, int alpha) {
            c.save();
            c.clipRect(0, horizon, w, h);
            c.scale(1, -1, 0, horizon);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setAlpha(alpha);
            c.drawBitmap(layer, 0, 0, p);
            c.restore();
        }

        Bitmap layer() {
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
    }

    // ── 10 · Northern lights: aurora curtains over snowy peaks and a still lake ──

    static final class NorthernLights extends Scene {
        final float horizon;
        final Shader[] curtain = new Shader[2];
        final Matrix m = new Matrix();
        final Paint ray = new Paint();

        NorthernLights(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            horizon = h * 0.66f;
            int c1 = mix(k.glow, 0xFF6CFFB0, 0.6f), c2 = mix(k.glow, 0xFFB896FF, 0.55f);
            int[] cols = {c1, c2};
            for (int i = 0; i < 2; i++) {
                int c = cols[i];
                curtain[i] = new LinearGradient(0, 0, 0, 1,
                        new int[]{alphaOf(c, 0), alphaOf(c, 60), alphaOf(lighten(c, 0.2f), 200), alphaOf(lighten(c, 0.6f), 235), alphaOf(c, 0)},
                        new float[]{0f, 0.35f, 0.78f, 0.9f, 1f}, Shader.TileMode.CLAMP);
            }
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.55f), mid = mix(k.base, k.mid, 0.55f), hz = mix(k.mid2, k.glow, 0.22f);
            vgrad(c, 0, horizon, new int[]{top, mid, hz}, new float[]{0f, 0.6f, 1f});
            stars(c, new Random(101), Math.round(w * h / (900f * u * u) + 80), horizon * 0.9f, 0xFFFFFFFF, 1f);
            vgrad(c, horizon, h, new int[]{mix(k.mid, k.base, 0.55f), shade(k.base, 0.55f)}, null);
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            Random r = new Random(102);
            Bitmap land = layer();
            Canvas lc = new Canvas(land);
            int rock = mix(k.mid, k.base, 0.6f), snow = mix(0xFFE6EEF6, k.mid, 0.35f);
            float[] far = ridge(r, 7, 0.55f);
            Path farP = range(far, horizon - h * 0.02f, h * 0.24f, horizon);
            fill.setColor(snow);
            lc.drawPath(farP, fill);
            lc.save();                                         // rock below a ragged snow line
            lc.clipPath(range(ridge(new Random(104), 6, 0.62f), horizon - h * 0.07f, h * 0.12f, horizon));
            fill.setColor(rock);
            lc.drawPath(farP, fill);
            lc.restore();
            fill.setShader(new LinearGradient(0, horizon - h * 0.26f, 0, horizon,
                    alphaOf(k.mid, 0), alphaOf(shade(k.base, 0.7f), 150), Shader.TileMode.CLAMP));
            lc.drawPath(farP, fill);                           // shade the lower slopes
            fill.setShader(null);
            float[] near = ridge(r, 6, 0.5f);
            fill.setColor(shade(k.base, 0.55f));
            lc.drawPath(range(near, horizon + h * 0.005f, h * 0.09f, horizon + h * 0.01f), fill);
            fill.setColor(shade(k.base, 0.4f));
            lc.drawPath(forest(r, horizon + h * 0.004f, h * 0.025f, h * 0.06f, 5 * u, h * 0.008f), fill);
            c.drawBitmap(land, 0, 0, bmp);
            reflect(c, land, horizon, 110);
            land.recycle();
            fill.setColor(shade(k.base, 0.3f));                // the shore line keeps the water from melting into the land
            c.drawRect(0, horizon, w, horizon + Math.max(1, 0.8f * u), fill);
            vgrad(c, horizon, h, new int[]{alphaOf(k.base, 0), alphaOf(shade(k.base, 0.5f), 200)}, null);
        }

        private void aurora(Canvas c, float t, float alphaMul) {
            float tau = (float) (Math.PI * 2), step = Math.max(1.5f, 2.2f * u);
            for (int j = 0; j < 2; j++) {
                float baseY = h * (0.36f + 0.07f * j), tall = h * (0.26f - 0.05f * j), amp = h * 0.05f;
                ray.setShader(curtain[j]);
                for (float x = 0; x < w; x += step) {
                    float fx = x / w;
                    float yb = baseY + amp * (float) Math.sin(tau * (fx * (1.2f + 0.4f * j) + t * (j == 0 ? 1 : -1)) + j * 2)
                            + amp * 0.4f * (float) Math.sin(tau * (fx * 3.1f - t * 2) + j);
                    float streak = 0.55f + 0.45f * (float) Math.sin(fx * 90f + j * 4 + tau * t * 3)
                            * (float) Math.sin(fx * 23f - tau * t);
                    float edge = Math.min(1f, Math.min(fx, 1 - fx) * 6f);
                    m.setScale(1, tall);
                    m.postTranslate(0, yb - tall);
                    curtain[j].setLocalMatrix(m);
                    ray.setAlpha(clamp255(Math.round(255 * streak * edge * alphaMul * k.boost)));
                    c.drawRect(x, yb - tall, x + step + 0.5f, yb + tall * 0.02f, ray);
                }
            }
        }

        @Override void mid(Canvas c, float t) {
            aurora(c, t, 0.9f);
            c.save();                                          // and its reflection in the lake
            c.clipRect(0, horizon, w, h);
            c.scale(1, -0.75f, 0, horizon);
            aurora(c, t, 0.32f);
            c.restore();
        }

        @Override void top(Canvas c, float t) {
            Random r = new Random(103);
            line.setStrokeWidth(Math.max(1, 0.7f * u));
            for (int i = 0; i < 26; i++) {
                float y = horizon + h * 0.02f + (float) Math.pow(r.nextFloat(), 1.5) * (h - horizon) * 0.8f;
                float x = ((r.nextFloat() + t * (1 + r.nextInt(2))) % 1f) * w, len = (6 + r.nextFloat() * 18) * u;
                float pulse = 0.5f + 0.5f * (float) Math.sin(Math.PI * 2 * (t * 2 + r.nextFloat()));
                line.setColor(a(mix(k.glow, 0xFF9CFFD0, 0.5f), 70 * pulse));
                c.drawLine(x, y, x + len, y, line);
            }
        }
    }

    // ── 11 · City at night: layered skyline, a river full of reflections ──

    static final class CityNight extends Scene {
        final float horizon;
        float[] beaconX = new float[0], beaconY = new float[0];
        float[] glowX = new float[0];

        CityNight(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            horizon = h * 0.76f;
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.55f), mid = mix(k.base, k.mid, 0.5f), hz = mix(k.mid2, k.glow, 0.5f);
            vgrad(c, 0, horizon, new int[]{top, mid, hz}, new float[]{0f, 0.55f, 1f});
            Random r = new Random(111);
            stars(c, r, 70, horizon * 0.45f, 0xFFFFFFFF, 0.6f);
            float mx = w * 0.8f, my = h * 0.2f, mr = 11 * u;
            glow(c, mx, my, mr * 8, lighten(k.glow, 0.5f), Math.round(90 * k.boost));
            fill.setColor(lighten(k.glow, 0.75f));
            c.drawCircle(mx, my, mr, fill);
            // the far city, almost lost in its own glow
            skyline(c, r, horizon, h * 0.06f, h * 0.2f, 7 * u, 16 * u, mix(k.mid, k.glow, 0.3f), false, null);
            vgrad(c, horizon - h * 0.12f, horizon, new int[]{alphaOf(hz, 0), alphaOf(hz, 150)}, null);
            vgrad(c, horizon, h, new int[]{mix(k.mid, k.base, 0.5f), shade(k.base, 0.45f)}, null);
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            Random r = new Random(112);
            Bitmap city = layer();
            Canvas cc = new Canvas(city);
            skyline(cc, r, horizon, h * 0.12f, h * 0.32f, 9 * u, 22 * u, mix(k.base, k.mid, 0.3f), true, null);
            java.util.List<float[]> beacons = new java.util.ArrayList<>();
            skyline(cc, r, horizon, h * 0.16f, h * 0.44f, 14 * u, 32 * u, shade(k.base, 0.5f), true, beacons);
            beaconX = new float[beacons.size()];
            beaconY = new float[beacons.size()];
            for (int i = 0; i < beacons.size(); i++) { beaconX[i] = beacons.get(i)[0]; beaconY[i] = beacons.get(i)[1]; }
            c.drawBitmap(city, 0, 0, bmp);
            // reflections: the city smeared down into the river
            for (int i = 0; i < 2; i++) {
                c.save();
                c.clipRect(0, horizon, w, h);
                c.translate(i * 0.8f * u, i * 2f * u);
                c.scale(1, -0.9f, 0, horizon);
                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                p.setAlpha(55);
                c.drawBitmap(city, 0, 0, p);
                c.restore();
            }
            city.recycle();
            fill.setColor(shade(k.base, 0.3f));                // embankment
            c.drawRect(0, horizon - 1.2f * u, w, horizon + 1.6f * u, fill);
            vgrad(c, horizon, h, new int[]{alphaOf(k.base, 0), alphaOf(shade(k.base, 0.45f), 170)}, null);
            Random g = new Random(113);
            glowX = new float[14];
            for (int i = 0; i < glowX.length; i++) glowX[i] = g.nextFloat() * w;
        }

        /** One layer of buildings; lit windows if {@code windows}; collects antenna tips in {@code beacons}. */
        private void skyline(Canvas c, Random r, float ground, float minH, float maxH, float minW, float maxW, int col,
                             boolean windows, java.util.List<float[]> beacons) {
            int warm = mix(0xFFFFD08A, k.glow, 0.3f), cool = mix(0xFFDDEBFF, k.glow, 0.2f);
            float x = -r.nextFloat() * maxW;
            while (x < w) {
                float bw = minW + r.nextFloat() * (maxW - minW), bh = minH + (float) Math.pow(r.nextFloat(), 1.6) * (maxH - minH);
                float top = ground - bh;
                fill.setColor(col);
                c.drawRect(x, top, x + bw, ground, fill);
                int roof = r.nextInt(5);
                if (roof == 0) {                               // stepped top
                    c.drawRect(x + bw * 0.2f, top - bh * 0.08f, x + bw * 0.8f, top, fill);
                    c.drawRect(x + bw * 0.35f, top - bh * 0.14f, x + bw * 0.65f, top, fill);
                } else if (roof == 1) {                        // spire
                    path.reset();
                    path.moveTo(x + bw * 0.3f, top);
                    path.lineTo(x + bw * 0.5f, top - bh * 0.22f);
                    path.lineTo(x + bw * 0.7f, top);
                    path.close();
                    c.drawPath(path, fill);
                } else if (roof == 2 && beacons != null) {     // antenna with a light
                    float ax = x + bw * (0.3f + r.nextFloat() * 0.4f);
                    c.drawRect(ax - 0.6f * u, top - bh * 0.18f, ax + 0.6f * u, top, fill);
                    beacons.add(new float[]{ax, top - bh * 0.18f});
                }
                if (windows) {
                    float cell = Math.max(2.2f * u, 3f * dp), win = cell * 0.5f;
                    for (float wy = top + cell; wy < ground - cell; wy += cell) {
                        for (float wx = x + cell * 0.6f; wx < x + bw - cell * 0.6f; wx += cell) {
                            if (r.nextFloat() < 0.32f) {
                                fill.setColor(alphaOf(r.nextInt(5) == 0 ? cool : warm, 150 + r.nextInt(100)));
                                c.drawRect(wx, wy, wx + win, wy + win * 1.3f, fill);
                            }
                        }
                    }
                    fill.setColor(col);
                }
                x += bw + r.nextFloat() * 2 * u;
            }
        }

        @Override void top(Canvas c, float t) {
            float tau = (float) (Math.PI * 2);
            for (int i = 0; i < beaconX.length; i++) {         // antenna lights blink in turn
                float on = Math.max(0f, (float) Math.sin(tau * (t * 4 + i * 0.37f)));
                glow(c, beaconX[i], beaconY[i], 5 * u, 0xFFFF4A4A, Math.round(200 * on));
            }
            Random r = new Random(114);
            line.setStrokeWidth(Math.max(1, 0.9f * u));
            int warm = mix(0xFFFFD08A, k.glow, 0.3f);
            for (int i = 0; i < 40; i++) {                     // light dancing on the water
                float x0 = glowX[i % glowX.length] + (r.nextFloat() - 0.5f) * 24 * u;
                float y = horizon + 3 * u + (float) Math.pow(r.nextFloat(), 1.3) * (h - horizon) * 0.9f;
                float dx = 4 * u * (float) Math.sin(tau * (t * (1 + r.nextInt(3)) + r.nextFloat()));
                float len = (3 + r.nextFloat() * 10) * u;
                line.setColor(a(warm, 60 + 80 * (0.5f + 0.5f * (float) Math.sin(tau * (t * 2 + i * 0.13f)))));
                c.drawLine(x0 + dx, y, x0 + dx + len, y, line);
            }
        }
    }

    // ── 12 · Lanterns: sky lanterns rising over a lake at dusk ──

    static final class Lanterns extends Scene {
        final float horizon;
        final int warm;

        Lanterns(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            horizon = h * 0.72f;
            warm = mix(0xFFFFB04D, k.glow, 0.25f);
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.6f), mid = mix(k.base, k.mid, 0.6f), hz = mix(k.mid2, 0xFFFF9C5A, 0.45f);
            vgrad(c, 0, horizon, new int[]{top, mid, hz}, new float[]{0f, 0.55f, 1f});
            stars(c, new Random(121), 90, horizon * 0.5f, 0xFFFFFFFF, 0.7f);
            glow(c, w * 0.5f, horizon, w * 0.55f, 0xFFFFA65A, Math.round(90 * k.boost));
            Random r = new Random(122);
            for (int i = 0; i < 3; i++) {                      // hills, fading into the haze
                int col = mix(hz, shade(k.base, 0.55f), 0.3f + 0.25f * i);
                fill.setColor(col);
                c.drawPath(range(ridge(r, 6, 0.45f), horizon + h * 0.005f, h * (0.12f - 0.03f * i), horizon + 1), fill);
            }
            vgrad(c, horizon, h, new int[]{mix(hz, k.base, 0.55f), shade(k.base, 0.5f)}, null);
            line.setStrokeWidth(Math.max(1, 0.7f * u));
            Random s = new Random(123);
            for (int i = 0; i < 18; i++) {                     // ripples
                float y = horizon + 2 * u + s.nextFloat() * (h - horizon) * 0.9f, x = s.nextFloat() * w;
                line.setColor(alphaOf(hz, 40 + s.nextInt(40)));
                c.drawLine(x, y, x + (10 + s.nextFloat() * 30) * u, y, line);
            }
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            Random r = new Random(124);
            int dark = shade(k.base, 0.35f);
            fill.setColor(dark);
            path.reset();                                      // shores at both sides
            path.moveTo(0, h);
            path.lineTo(0, horizon - h * 0.06f);
            path.cubicTo(w * 0.12f, horizon - h * 0.07f, w * 0.2f, horizon + h * 0.02f, w * 0.32f, h);
            path.close();
            c.drawPath(path, fill);
            path.reset();
            path.moveTo(w, h);
            path.lineTo(w, horizon - h * 0.08f);
            path.cubicTo(w * 0.86f, horizon - h * 0.08f, w * 0.8f, horizon + h * 0.04f, w * 0.7f, h);
            path.close();
            c.drawPath(path, fill);
            for (int i = 0; i < 9; i++) {                      // round trees on the shores
                boolean left = i < 4;
                float x = left ? r.nextFloat() * w * 0.16f : w * (0.84f + r.nextFloat() * 0.16f);
                float y = horizon - h * 0.05f, s = (8 + r.nextFloat() * 10) * u;
                c.drawCircle(x, y - s, s, fill);
                c.drawCircle(x + s * 0.6f, y - s * 0.6f, s * 0.7f, fill);
                c.drawRect(x - 0.8f * u, y - s * 0.4f, x + 0.8f * u, y + 4 * u, fill);
            }
        }

        @Override void mid(Canvas c, float t) {
            Random r = new Random(125);
            float tau = (float) (Math.PI * 2);
            for (int i = 0; i < 26; i++) {
                float depth = r.nextFloat();                   // 0 far · 1 near
                float s = (2.2f + depth * depth * 7f) * u;
                int laps = 1 + (depth > 0.6f ? 1 : 0);
                float p = (r.nextFloat() + t * laps) % 1f;    // 0 just lit … 1 gone
                float y = horizon - h * 0.04f - p * (horizon + 10 * s);
                float x = r.nextFloat() * w + 6 * u * (float) Math.sin(tau * (t * 2 + r.nextFloat()));
                float fade = Math.min(1f, p * 6f) * Math.min(1f, (1 - p) * 3f);
                lantern(c, x, y, s, fade * (0.45f + 0.55f * depth));
                float ry = 2 * horizon - y;                    // its reflection
                if (ry < h) glow(c, x, ry, s * 2.4f, warm, Math.round(70 * fade * depth * k.boost));
            }
        }

        private void lantern(Canvas c, float x, float y, float s, float alpha) {
            glow(c, x, y, s * 4f, warm, Math.round(110 * alpha * k.boost));
            path.reset();
            path.moveTo(x - s * 0.55f, y - s);
            path.lineTo(x + s * 0.55f, y - s);
            path.lineTo(x + s * 0.42f, y + s * 0.6f);
            path.quadTo(x, y + s * 0.8f, x - s * 0.42f, y + s * 0.6f);
            path.close();
            fill.setShader(new LinearGradient(0, y - s, 0, y + s * 0.8f,
                    alphaOf(mix(warm, 0xFFFF7A2E, 0.4f), Math.round(255 * alpha)), alphaOf(0xFFFFEBB0, Math.round(255 * alpha)),
                    Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            fill.setShader(null);
        }
    }

    // ── 13 · Blossom hill: a cherry tree on a hill at sunset, petals on the wind ──

    static final class BlossomHill extends Scene {
        final float sunX, sunY;
        float treeX, treeY;

        BlossomHill(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            sunX = w * 0.3f;
            sunY = h * 0.6f;
        }

        @Override void drawBack(Canvas c) {
            int top = mix(k.base, k.mid, 0.5f), mid = mix(k.mid2, 0xFFFF9EB0, 0.35f), hz = mix(k.glow, 0xFFFFD2B0, 0.55f);
            vgrad(c, 0, h, new int[]{top, mid, hz, mix(hz, k.mid2, 0.4f)}, new float[]{0f, 0.45f, 0.72f, 1f});
            glow(c, sunX, sunY, w * 0.5f, 0xFFFFE2C0, Math.round(130 * k.boost));
            fill.setColor(lighten(hz, 0.55f));
            c.drawCircle(sunX, sunY, 18 * u, fill);
            Random r = new Random(131);
            for (int i = 0; i < 7; i++) {                      // thin sunset clouds, lit from below
                float cy = h * (0.18f + r.nextFloat() * 0.35f), cx = r.nextFloat() * w, cw = (60 + r.nextFloat() * 120) * u;
                fill.setShader(new LinearGradient(0, cy - 3 * u, 0, cy + 4 * u,
                        alphaOf(mid, 120), alphaOf(lighten(hz, 0.3f), 170), Shader.TileMode.CLAMP));
                c.drawOval(new RectF(cx - cw / 2, cy - 3 * u, cx + cw / 2, cy + 4 * u), fill);
                fill.setShader(null);
            }
            for (int i = 0; i < 2; i++) {                      // distant mountains in the haze
                fill.setColor(mix(hz, k.mid2, 0.35f + 0.25f * i));
                c.drawPath(range(ridge(r, 6, 0.5f), h * (0.7f + 0.03f * i), h * (0.16f - 0.04f * i), h), fill);
            }
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            int dark = shade(mix(k.base, k.base2, 0.4f), 0.45f);
            fill.setColor(dark);
            path.reset();                                      // the hill
            path.moveTo(0, h);
            path.lineTo(0, h * 0.86f);
            path.cubicTo(w * 0.35f, h * 0.84f, w * 0.55f, h * 0.7f, w * 0.75f, h * 0.68f);
            path.cubicTo(w * 0.9f, h * 0.67f, w, h * 0.72f, w, h * 0.74f);
            path.lineTo(w, h);
            path.close();
            c.drawPath(path, fill);
            treeX = w * 0.7f;
            treeY = h * 0.695f;
            Random r = new Random(132);
            java.util.List<float[]> tips = new java.util.ArrayList<>();
            line.setColor(dark);
            branch(c, r, treeX, treeY, -90, Math.min(h * 0.13f, w * 0.12f), 7 * u, 7, tips);
            int pink = mix(0xFFFFB3C7, k.glow, 0.2f);
            for (float[] tip : tips) {                         // blossom clusters
                for (int i = 0; i < 6; i++) {
                    float bx = tip[0] + (r.nextFloat() - 0.5f) * 12 * u, by = tip[1] + (r.nextFloat() - 0.6f) * 9 * u;
                    float shadeF = r.nextFloat();
                    fill.setColor(alphaOf(mix(shade(pink, 0.75f), lighten(pink, 0.35f), shadeF), 200 + r.nextInt(55)));
                    c.drawCircle(bx, by, (1.3f + r.nextFloat() * 2.2f) * u, fill);
                }
            }
            for (int i = 0; i < 70; i++) {                     // petals on the grass
                float x = treeX + (r.nextFloat() - 0.5f) * w * 0.5f, y = treeY + r.nextFloat() * (h - treeY) * 0.6f + 2 * u;
                fill.setColor(alphaOf(pink, 90 + r.nextInt(100)));
                c.drawCircle(x, y, (0.6f + r.nextFloat()) * u, fill);
            }
        }

        private void branch(Canvas c, Random r, float x, float y, float angle, float len, float width, int depth,
                            java.util.List<float[]> tips) {
            float rad = (float) Math.toRadians(angle);
            float x2 = x + (float) Math.cos(rad) * len, y2 = y + (float) Math.sin(rad) * len;
            line.setStrokeWidth(width);
            c.drawLine(x, y, x2, y2, line);
            if (depth == 0 || len < 3 * u) {
                tips.add(new float[]{x2, y2});
                return;
            }
            int kids = depth > 5 ? 2 : 2 + r.nextInt(2);
            float lean = (-90 - angle) * 0.25f;                // pull branches back towards upright: a rounder crown
            for (int i = 0; i < kids; i++) {
                float spread = 24 + r.nextFloat() * 22;
                float na = angle + lean + (i - (kids - 1) / 2f) * spread + (r.nextFloat() - 0.5f) * 14;
                branch(c, r, x2, y2, na, len * (0.68f + r.nextFloat() * 0.12f), width * 0.66f, depth - 1, tips);
            }
            if (depth <= 3) tips.add(new float[]{x2, y2});
        }

        @Override void top(Canvas c, float t) {
            Random r = new Random(133);
            int pink = mix(0xFFFFB3C7, k.glow, 0.2f);
            float tau = (float) (Math.PI * 2);
            for (int i = 0; i < 30; i++) {
                float p = (r.nextFloat() + t * (1 + r.nextInt(2))) % 1f;   // drifts from the tree, down and left
                float x = treeX + (r.nextFloat() - 0.4f) * w * 0.3f - p * w * 0.75f;
                float y = treeY - h * 0.25f + r.nextFloat() * h * 0.15f + p * h * 0.45f
                        + 6 * u * (float) Math.sin(tau * (p * 3 + r.nextFloat()));
                float s = (1.4f + r.nextFloat() * 1.4f) * u, fade = Math.min(1f, (1 - p) * 4f) * Math.min(1f, p * 8f);
                fill.setColor(a(lighten(pink, 0.2f), 220 * fade));
                c.save();
                c.translate(x, y);
                c.rotate(360f * (t * (1 + r.nextInt(3)) + r.nextFloat()));
                c.drawOval(new RectF(-s, -s * 0.5f, s, s * 0.5f), fill);
                c.restore();
            }
        }
    }

    // ── 14 · Beach sunset: the sun on the sea, palms and birds ──

    static final class BeachSunset extends Scene {
        final float horizon, sunX, sunR;

        BeachSunset(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            horizon = h * 0.62f;
            sunX = w * 0.42f;
            sunR = 20 * u;
        }

        @Override void drawBack(Canvas c) {
            int top = mix(k.base, k.mid, 0.4f), mid = mix(k.mid2, 0xFFFF7A6A, 0.4f), hz = mix(k.glow, 0xFFFFC27A, 0.6f);
            vgrad(c, 0, horizon, new int[]{top, mid, hz, lighten(hz, 0.25f)}, new float[]{0f, 0.45f, 0.85f, 1f});
            glow(c, sunX, horizon, w * 0.6f, 0xFFFFD49A, Math.round(150 * k.boost));
            c.save();
            c.clipRect(0, 0, w, horizon);
            fill.setColor(lighten(hz, 0.6f));
            c.drawCircle(sunX, horizon - sunR * 0.25f, sunR, fill);
            c.restore();
            Random r = new Random(141);
            for (int i = 0; i < 8; i++) {                      // long streaky clouds, gold underneath
                float cy = h * (0.1f + r.nextFloat() * 0.38f), cx = r.nextFloat() * w, cw = (80 + r.nextFloat() * 160) * u;
                float ch = (2 + r.nextFloat() * 3) * u;
                fill.setShader(new LinearGradient(0, cy - ch, 0, cy + ch,
                        alphaOf(shade(mid, 0.8f), 160), alphaOf(lighten(hz, 0.4f), 200), Shader.TileMode.CLAMP));
                c.drawOval(new RectF(cx - cw / 2, cy - ch, cx + cw / 2, cy + ch), fill);
                fill.setShader(null);
            }
            vgrad(c, horizon, h, new int[]{mix(hz, k.mid2, 0.45f), mix(k.mid, k.base, 0.5f), shade(k.base, 0.55f)},
                    new float[]{0f, 0.4f, 1f});
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            int dark = shade(k.base, 0.3f);
            fill.setColor(shade(mix(k.mid, k.base, 0.6f), 0.55f));
            path.reset();                                      // the beach
            path.moveTo(0, h);
            path.lineTo(0, h * 0.84f);
            path.cubicTo(w * 0.25f, h * 0.83f, w * 0.5f, h * 0.9f, w * 0.75f, h);
            path.close();
            c.drawPath(path, fill);
            fill.setColor(dark);
            palm(c, w * 0.86f, h * 1.02f, h * 0.55f, -14);
            palm(c, w * 0.96f, h * 1.02f, h * 0.42f, -4);
            palm(c, w * 0.08f, h * 1.02f, h * 0.36f, 10);
        }

        private void palm(Canvas c, float x, float y, float tall, float lean) {
            float rad = (float) Math.toRadians(lean);
            float tx = x + (float) Math.sin(rad) * tall, ty = y - tall;
            path.reset();                                      // a curved trunk, thick at the foot
            float bw = tall * 0.035f, tw = tall * 0.016f;
            path.moveTo(x - bw, y);
            path.quadTo(x + (tx - x) * 0.2f - bw, y - tall * 0.5f, tx - tw, ty);
            path.lineTo(tx + tw, ty);
            path.quadTo(x + (tx - x) * 0.2f + bw, y - tall * 0.5f, x + bw, y);
            path.close();
            c.drawPath(path, fill);
            for (int i = 0; i < 8; i++) {                      // fronds: curved blades drooping out
                float ang = (float) Math.toRadians(-170 + i * 24 + lean);
                float len = tall * (0.32f + 0.06f * (i % 3));
                float ex = tx + (float) Math.cos(ang) * len, ey = ty + (float) Math.sin(ang) * len * 0.55f + len * 0.35f;
                float cx = tx + (float) Math.cos(ang) * len * 0.5f, cy = ty + (float) Math.sin(ang) * len * 0.5f - len * 0.12f;
                path.reset();
                path.moveTo(tx, ty);
                path.quadTo(cx, cy - len * 0.06f, ex, ey);
                path.quadTo(cx, cy + len * 0.08f, tx, ty + len * 0.03f);
                path.close();
                c.drawPath(path, fill);
            }
            c.drawCircle(tx, ty + tall * 0.01f, tall * 0.03f, fill);
        }

        @Override void mid(Canvas c, float t) {
            float tau = (float) (Math.PI * 2);
            int gold = lighten(mix(k.glow, 0xFFFFC27A, 0.6f), 0.4f);
            line.setStrokeWidth(Math.max(1, 1.1f * u));
            Random r = new Random(142);
            for (float y = horizon + 2 * u; y < h; y += 2.6f * u) { // the sun's path on the water
                float near = (y - horizon) / (h - horizon);
                float half = sunR * (0.5f + near * 2.2f) * (0.6f + 0.4f * r.nextFloat());
                float wob = 3 * u * (float) Math.sin(tau * (t * 2 + near * 3 + r.nextFloat() * 0.2f));
                float on = 0.45f + 0.55f * (float) Math.sin(tau * (t * 3 + r.nextFloat()));
                line.setColor(a(gold, 170 * on * (1 - near * 0.6f)));
                c.drawLine(sunX - half + wob, y, sunX + half * (0.4f + r.nextFloat() * 0.6f) + wob, y, line);
            }
            line.setStrokeWidth(Math.max(1, 0.7f * u));
            for (int i = 0; i < 22; i++) {                     // little wave crests
                float y = horizon + 4 * u + (float) Math.pow(r.nextFloat(), 1.2) * (h - horizon) * 0.85f;
                float x = ((r.nextFloat() + t * (1 + r.nextInt(2))) % 1f) * w;
                line.setColor(a(lighten(gold, 0.2f), 60));
                c.drawLine(x, y, x + (4 + r.nextFloat() * 10) * u, y, line);
            }
        }

        @Override void top(Canvas c, float t) {
            float tau = (float) (Math.PI * 2);
            line.setStrokeWidth(Math.max(1, 1.1f * u));
            line.setColor(shade(k.base, 0.3f));
            Random r = new Random(143);
            for (int i = 0; i < 4; i++) {                      // birds gliding across, flapping now and then
                float p = (r.nextFloat() + t) % 1f;
                float x = -10 * u + p * (w + 20 * u), y = h * (0.2f + r.nextFloat() * 0.2f) + 4 * u * (float) Math.sin(tau * p * 2);
                float s = (3 + r.nextFloat() * 2) * u, flap = 0.5f + 0.5f * (float) Math.sin(tau * (t * 8 + i));
                path.reset();
                path.moveTo(x - s, y - s * 0.3f * flap);
                path.quadTo(x - s * 0.4f, y - s * 0.5f * flap, x, y);
                path.quadTo(x + s * 0.4f, y - s * 0.5f * flap, x + s, y - s * 0.3f * flap);
                c.drawPath(path, line);
            }
        }
    }

    // ── 15 · Retro sun: synthwave — striped sun, neon mountains, a grid rolling on ──

    static final class Retro extends Scene {
        final float horizon;
        final int neon;

        Retro(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            horizon = h * 0.64f;
            neon = mix(k.glow, 0xFFFF5FA8, 0.45f);
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.5f), mid = mix(k.base, k.mid, 0.6f), hz = mix(k.mid2, 0xFFFF5FA8, 0.5f);
            vgrad(c, 0, horizon, new int[]{top, mid, hz}, new float[]{0f, 0.6f, 1f});
            stars(c, new Random(151), 110, horizon * 0.7f, 0xFFFFFFFF, 0.8f);
            float r = Math.min(w * 0.2f, h * 0.3f), cx = w * 0.5f, cy = horizon - r * 0.25f;
            glow(c, cx, cy, r * 2.4f, neon, Math.round(140 * k.boost));
            Path sun = new Path();
            sun.addCircle(cx, cy, r, Path.Direction.CW);
            Path cuts = new Path();
            for (int i = 0; i < 6; i++) {
                float y = cy - r * (0.35f - i * 0.14f), gap = r * (0.02f + i * 0.016f);
                cuts.addRect(cx - r, y, cx + r, y + gap, Path.Direction.CW);
            }
            sun.op(cuts, Path.Op.DIFFERENCE);
            fill.setShader(new LinearGradient(0, cy - r, 0, cy + r, lighten(mix(k.glow, 0xFFFFE07A, 0.6f), 0.4f),
                    mix(neon, 0xFFFF3D7F, 0.5f), Shader.TileMode.CLAMP));
            c.drawPath(sun, fill);
            fill.setShader(null);
            Random rr = new Random(152);                       // neon-edged mountains in front of the sun
            for (int i = 0; i < 2; i++) {
                float[] v = ridge(rr, 5, 0.6f);
                Path m = range(v, horizon, h * (0.16f - 0.05f * i), horizon);
                fill.setColor(shade(k.base, 0.55f - 0.15f * i));
                c.drawPath(m, fill);
                line.setStrokeWidth(Math.max(1, 1.2f * u));
                line.setColor(alphaOf(neon, 170 - 60 * i));
                Path edge = new Path();
                for (int j = 0; j < v.length; j++) {
                    float x = w * j / (float) (v.length - 1), y = horizon - v[j] * h * (0.16f - 0.05f * i);
                    if (j == 0) edge.moveTo(x, y); else edge.lineTo(x, y);
                }
                c.drawPath(edge, line);
            }
            vgrad(c, horizon, h, new int[]{shade(k.base, 0.45f), shade(k.base, 0.25f)}, null);
        }

        @Override void mid(Canvas c, float t) {
            float cx = w * 0.5f;
            line.setStrokeWidth(Math.max(1, 1.1f * u));
            for (int i = 0; i < 12; i++) {                     // rows coming towards you
                float p = (i + (t * 4) % 1f) / 12f;
                float y = horizon + (h - horizon) * p * p;
                line.setColor(a(neon, 40 + 190 * p));
                c.drawLine(0, y, w, y, line);
            }
            for (int j = -12; j <= 12; j++) {
                line.setColor(a(neon, 150));
                c.drawLine(cx + j * w * 0.025f, horizon, cx + j * w * 0.2f, h, line);
            }
            vgrad(c, horizon, horizon + (h - horizon) * 0.3f,
                    new int[]{alphaOf(shade(k.base, 0.45f), 220), alphaOf(shade(k.base, 0.45f), 0)}, null);
            line.setStrokeWidth(Math.max(1.5f, 1.6f * u));
            line.setColor(a(lighten(neon, 0.4f), 230));
            c.drawLine(0, horizon, w, horizon, line);
        }
    }

    // ── 16 · Mountain lake: ridges fading into haze, a pine shore, the lake mirroring it all ──

    static final class MountainLake extends Scene {
        final float horizon;

        MountainLake(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            horizon = h * 0.68f;
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.6f), mid = mix(k.base, k.mid, 0.6f), hz = mix(k.mid2, k.glow, 0.45f);
            vgrad(c, 0, horizon, new int[]{top, mid, hz}, new float[]{0f, 0.55f, 1f});
            stars(c, new Random(161), 60, horizon * 0.4f, 0xFFFFFFFF, 0.5f);
            glow(c, w * 0.62f, horizon - h * 0.1f, w * 0.5f, lighten(k.glow, 0.3f), Math.round(120 * k.boost));
            vgrad(c, horizon, h, new int[]{mix(hz, k.base, 0.5f), shade(k.base, 0.5f)}, null);
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            int hz = mix(k.mid2, k.glow, 0.45f);
            Random r = new Random(162);
            Bitmap land = layer();
            Canvas lc = new Canvas(land);
            for (int i = 0; i < 4; i++) {                      // far → near, each darker and lower
                float base = horizon - h * (0.1f - 0.025f * i), amp = h * (0.26f - 0.05f * i);
                fill.setColor(mix(hz, shade(k.base, 0.45f), 0.25f + 0.2f * i));
                lc.drawPath(range(ridge(r, 7, 0.52f), base, amp, horizon + 1), fill);
                if (i < 3) {                                   // mist pooling at its foot
                    fill.setShader(new LinearGradient(0, base - h * 0.06f, 0, base + h * 0.01f,
                            alphaOf(hz, 0), alphaOf(hz, 110), Shader.TileMode.CLAMP));
                    lc.drawRect(0, base - h * 0.06f, w, horizon + 1, fill);
                    fill.setShader(null);
                }
            }
            fill.setColor(shade(k.base, 0.32f));
            lc.drawPath(forest(r, horizon, h * 0.025f, h * 0.08f, 4.5f * u, h * 0.006f), fill);
            c.drawBitmap(land, 0, 0, bmp);
            reflect(c, land, horizon, 120);
            land.recycle();
            vgrad(c, horizon, h, new int[]{alphaOf(k.base, 30), alphaOf(shade(k.base, 0.45f), 210)}, null);
        }

        @Override void top(Canvas c, float t) {
            float tau = (float) (Math.PI * 2);
            int hz = mix(k.mid2, k.glow, 0.45f);
            for (int i = 0; i < 2; i++) {                      // mist drifting over the far ridges
                float x = ((t * (i + 1) + i * 0.5f) % 1f) * (w * 1.6f) - w * 0.3f;
                fill.setShader(new RadialGradient(x, horizon - h * (0.08f + 0.05f * i), w * 0.35f,
                        alphaOf(hz, Math.round(55 * k.boost)), alphaOf(hz, 0), Shader.TileMode.CLAMP));
                c.drawOval(new RectF(x - w * 0.35f, horizon - h * (0.13f + 0.05f * i), x + w * 0.35f,
                        horizon - h * (0.03f + 0.05f * i)), fill);
                fill.setShader(null);
            }
            Random r = new Random(163);
            line.setStrokeWidth(Math.max(1, 0.7f * u));
            for (int i = 0; i < 24; i++) {                     // shimmer on the lake
                float y = horizon + 3 * u + (float) Math.pow(r.nextFloat(), 1.4) * (h - horizon) * 0.85f;
                float x = ((r.nextFloat() + t * (1 + r.nextInt(2))) % 1f) * w, len = (5 + r.nextFloat() * 16) * u;
                float pulse = 0.5f + 0.5f * (float) Math.sin(tau * (t * 2 + r.nextFloat()));
                line.setColor(a(lighten(hz, 0.4f), 80 * pulse));
                c.drawLine(x, y, x + len, y, line);
            }
        }
    }

    // ── 17 · Above the clouds: a sea of clouds at golden hour, peaks breaking through ──

    static final class AboveClouds extends Scene {
        final Bitmap[] bands = new Bitmap[3];
        final float[] bandY = {0.57f, 0.66f, 0.77f};

        AboveClouds(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        @Override void build() {
            super.build();
            Random r = new Random(171);
            int lit = lighten(mix(k.glow, 0xFFFFD9A8, 0.5f), 0.45f);
            for (int i = 0; i < bands.length; i++) {
                bands[i] = layer();
                Canvas c = new Canvas(bands[i]);
                float baseY = h * bandY[i], rMin = (8 + 5 * i) * u, rMax = (20 + 10 * i) * u;
                int shadow = mix(mix(k.mid, k.base, 0.35f), lit, 0.15f + 0.2f * i);
                int top = mix(lit, k.mid, 0.25f - 0.08f * i);
                float x = 0;
                java.util.List<float[]> puffs = new java.util.ArrayList<>();
                while (x < w) {
                    float rad = rMin + r.nextFloat() * (rMax - rMin);
                    puffs.add(new float[]{x, baseY + r.nextFloat() * rad * 0.9f - rad * 0.2f, rad});
                    x += rad * (0.45f + r.nextFloat() * 0.4f);
                }
                for (int pass = 0; pass < 2; pass++) {         // shadowed body, then the sunlit tops
                    for (float[] p : puffs) {
                        for (int off = -1; off <= 1; off++) {  // wrap, so the band tiles seamlessly
                            float px = p[0] + off * w;
                            if (pass == 0) {
                                fill.setColor(shadow);
                                c.drawCircle(px, p[1], p[2], fill);
                            } else {
                                fill.setShader(new LinearGradient(0, p[1] - p[2], 0, p[1] + p[2] * 0.4f,
                                        top, alphaOf(shadow, 0), Shader.TileMode.CLAMP));
                                c.drawCircle(px, p[1] - p[2] * 0.12f, p[2] * 0.92f, fill);
                                fill.setShader(null);
                            }
                        }
                    }
                }
                // the cloud body under the puffs: lit near its top, deepening below (no flat slab)
                fill.setShader(new LinearGradient(0, baseY + rMax * 0.2f, 0, h,
                        mix(top, shadow, 0.55f), shade(shadow, 0.92f), Shader.TileMode.CLAMP));
                c.drawRect(0, baseY + rMax * 0.6f, w, h, fill);
                fill.setShader(null);
            }
        }

        @Override void drawBack(Canvas c) {
            int top = mix(k.base, k.mid, 0.55f), mid = mix(k.mid2, 0xFFFFB07A, 0.3f), hz = lighten(mix(k.glow, 0xFFFFD2A0, 0.5f), 0.25f);
            vgrad(c, 0, h, new int[]{top, mid, hz, hz}, new float[]{0f, 0.35f, 0.6f, 1f});
            float sx = w * 0.7f, sy = h * 0.46f;
            fill.setColor(alphaOf(0xFFFFF0D0, Math.round(22 * k.boost)));
            for (int i = 0; i < 14; i++) {                     // soft rays
                double a0 = Math.PI * 2 * i / 14, a1 = a0 + 0.09;
                path.reset();
                path.moveTo(sx, sy);
                path.lineTo(sx + (float) Math.cos(a0) * w * 1.4f, sy + (float) Math.sin(a0) * w * 1.4f);
                path.lineTo(sx + (float) Math.cos(a1) * w * 1.4f, sy + (float) Math.sin(a1) * w * 1.4f);
                path.close();
                c.drawPath(path, fill);
            }
            glow(c, sx, sy, w * 0.45f, 0xFFFFE6B8, Math.round(170 * k.boost));
            fill.setColor(0xFFFFF6E4);
            c.drawCircle(sx, sy, 14 * u, fill);
            Random r = new Random(172);                        // peaks breaking through, snow lit gold
            float[] noise = ridge(r, 6, 0.55f), v = new float[noise.length];
            for (int i = 0; i < v.length; i++) {               // two summits, with a rough ridge line
                float x = i / (float) (v.length - 1);
                float m = Math.max(1f - Math.abs(x - 0.32f) * 3.4f, 0.78f * (1f - Math.abs(x - 0.6f) * 3f));
                v[i] = Math.max(0f, (float) Math.pow(Math.max(0f, m), 1.25)) * 0.85f + noise[i] * 0.16f;
            }
            Path peaks = range(v, h * 0.62f, h * 0.36f, h);
            fill.setShader(new LinearGradient(0, h * 0.26f, 0, h * 0.56f,   // sunlit snow on top, rock below
                    new int[]{mix(0xFFFFF0DC, hz, 0.3f), mix(0xFFFFF0DC, hz, 0.45f), mix(k.mid, hz, 0.4f)},
                    new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(peaks, fill);
            fill.setShader(null);
            fill.setShader(new LinearGradient(0, h * 0.3f, 0, h * 0.6f, alphaOf(hz, 0), alphaOf(hz, 150), Shader.TileMode.CLAMP));
            c.drawPath(peaks, fill);                           // haze at their feet
            fill.setShader(null);
        }

        @Override void mid(Canvas c, float t) {
            for (int i = 0; i < bands.length; i++) {           // each band drifts at its own speed
                float off = ((t * (i + 1)) % 1f) * w;
                c.drawBitmap(bands[i], -off, 0, bmp);
                c.drawBitmap(bands[i], w - off, 0, bmp);
            }
        }

        @Override void release() {
            super.release();
            for (int i = 0; i < bands.length; i++) {
                if (bands[i] != null) bands[i].recycle();
                bands[i] = null;
            }
        }
    }

    // ── 18 · Forest night: a big moon over misty pine ridges, fireflies in the dark ──

    static final class ForestNight extends Scene {
        ForestNight(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.5f), mid = mix(k.base, k.mid, 0.5f), hz = mix(k.mid2, k.glow, 0.3f);
            vgrad(c, 0, h, new int[]{top, mid, hz, hz}, new float[]{0f, 0.45f, 0.72f, 1f});
            stars(c, new Random(181), 140, h * 0.55f, 0xFFFFFFFF, 0.8f);
            float mx = w * 0.66f, my = h * 0.3f, mr = 24 * u;
            glow(c, mx, my, mr * 7, lighten(k.glow, 0.5f), Math.round(110 * k.boost));
            fill.setColor(lighten(mix(k.glow, 0xFFFFF6DE, 0.6f), 0.4f));
            c.drawCircle(mx, my, mr, fill);
            fill.setColor(alphaOf(shade(k.glow, 0.8f), 40));   // a few soft marks on the moon
            c.drawCircle(mx - mr * 0.3f, my - mr * 0.2f, mr * 0.22f, fill);
            c.drawCircle(mx + mr * 0.25f, my + mr * 0.3f, mr * 0.16f, fill);
            Random r = new Random(182);
            for (int i = 0; i < 4; i++) {                      // ridges of pines, fog between them
                float baseY = h * (0.6f + i * 0.1f);
                fill.setColor(mix(hz, shade(k.base, 0.3f), 0.3f + 0.22f * i));
                c.drawPath(forest(r, baseY, h * (0.06f + 0.03f * i), h * (0.14f + 0.07f * i), (5 + 3 * i) * u, h * 0.02f), fill);
                if (i < 3) {
                    fill.setShader(new LinearGradient(0, baseY - h * 0.02f, 0, baseY + h * 0.07f,
                            alphaOf(hz, 0), alphaOf(hz, 120), Shader.TileMode.CLAMP));
                    c.drawRect(0, baseY - h * 0.02f, w, h, fill);
                    fill.setShader(null);
                }
            }
        }

        @Override void top(Canvas c, float t) {
            Random r = new Random(183);
            float tau = (float) (Math.PI * 2);
            int col = mix(0xFFFFE27A, k.glow, 0.25f);
            for (int i = 0; i < 30; i++) {
                float x = r.nextFloat() * w + 14 * u * (float) Math.sin(tau * (t * (1 + r.nextInt(2)) + r.nextFloat()));
                float y = h * (0.62f + r.nextFloat() * 0.36f) + 8 * u * (float) Math.cos(tau * (t + r.nextFloat()));
                float blink = Math.max(0f, (float) Math.sin(tau * (t * (2 + r.nextInt(3)) + r.nextFloat())));
                glow(c, x, y, 7 * u, col, Math.round(120 * blink * k.boost));
                fill.setColor(a(lighten(col, 0.5f), 255 * blink));
                c.drawCircle(x, y, 1.1f * u, fill);
            }
        }
    }

    // ── 19 · Milky Way: the galaxy's band over a ridge and a lone tree, a shooting star ──

    static final class MilkyWay extends Scene {
        float[] twX = new float[0], twY = new float[0];

        MilkyWay(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        @Override void drawBack(Canvas c) {
            int top = shade(k.base, 0.42f), mid = mix(shade(k.base, 0.7f), k.mid, 0.35f), hz = mix(k.mid2, k.glow, 0.3f);
            vgrad(c, 0, h, new int[]{top, mid, hz}, new float[]{0f, 0.6f, 1f});
            Random r = new Random(191);
            float x0 = -0.1f * w, y0 = h * 0.95f, x1 = w * 1.1f, y1 = h * 0.02f;
            float len = (float) Math.hypot(x1 - x0, y1 - y0), nx = -(y1 - y0) / len, ny = (x1 - x0) / len;
            int[] tints = {lighten(k.glow, 0.5f), mix(k.glow, 0xFFFFB27A, 0.5f), mix(k.glow, 0xFFB79CFF, 0.5f)};
            for (int i = 0; i < 22; i++) {                     // the soft glow of the band
                float p = r.nextFloat(), off = (r.nextFloat() - 0.5f) * h * 0.18f;
                float x = x0 + (x1 - x0) * p + nx * off, y = y0 + (y1 - y0) * p + ny * off;
                glow(c, x, y, w * (0.1f + r.nextFloat() * 0.14f), tints[i % 3], Math.round((36 + r.nextInt(40)) * k.boost));
            }
            int dust = shade(k.base, 0.35f);
            for (int i = 0; i < 10; i++) {                     // dark dust lanes along it
                float p = 0.1f + r.nextFloat() * 0.8f, off = (r.nextFloat() - 0.3f) * h * 0.06f;
                float x = x0 + (x1 - x0) * p + nx * off, y = y0 + (y1 - y0) * p + ny * off;
                glow(c, x, y, w * (0.04f + r.nextFloat() * 0.06f), dust, 90);
            }
            int n = Math.round(w * h / (60f * u * u));         // stars crowding the band
            for (int i = 0; i < n; i++) {
                float p = r.nextFloat(), g = (float) (r.nextGaussian() * 0.07 * h);
                float x = x0 + (x1 - x0) * p + nx * g, y = y0 + (y1 - y0) * p + ny * g;
                fill.setColor(alphaOf(0xFFFFFFFF, Math.round((30 + r.nextFloat() * 150) * k.boost)));
                c.drawCircle(x, y, (0.25f + r.nextFloat() * r.nextFloat() * 0.8f) * u, fill);
            }
            stars(c, r, 160, h * 0.8f, 0xFFFFFFFF, 1f);
            twX = new float[24];
            twY = new float[24];
            for (int i = 0; i < 24; i++) { twX[i] = r.nextFloat() * w; twY[i] = r.nextFloat() * h * 0.7f; }
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            Random r = new Random(192);
            int dark = shade(k.base, 0.25f);
            fill.setColor(dark);
            c.drawPath(range(ridge(r, 6, 0.45f), h * 0.86f, h * 0.08f, h), fill);
            line.setColor(dark);                               // a lone bare tree on the ridge
            tree(c, r, w * 0.24f, h * 0.84f, -90, h * 0.11f, 4.5f * u, 6);
        }

        private void tree(Canvas c, Random r, float x, float y, float angle, float len, float width, int depth) {
            float rad = (float) Math.toRadians(angle);
            float x2 = x + (float) Math.cos(rad) * len, y2 = y + (float) Math.sin(rad) * len;
            line.setStrokeWidth(width);
            c.drawLine(x, y, x2, y2, line);
            if (depth == 0) return;
            for (int i = 0; i < 2; i++) {
                float na = angle + (i == 0 ? -1 : 1) * (18 + r.nextFloat() * 22);
                tree(c, r, x2, y2, na, len * (0.7f + r.nextFloat() * 0.1f), width * 0.65f, depth - 1);
            }
        }

        @Override void top(Canvas c, float t) {
            float tau = (float) (Math.PI * 2);
            for (int i = 0; i < twX.length; i++) {             // a few stars breathing
                float b = 0.5f + 0.5f * (float) Math.sin(tau * (t * (2 + i % 3) + i * 0.29f));
                glow(c, twX[i], twY[i], 4 * u, 0xFFFFFFFF, Math.round(110 * b * k.boost));
            }
            float p = (t - 0.6f) / 0.12f;                      // one shooting star a loop
            if (p > 0 && p < 1) {
                float sx = w * 0.15f + p * w * 0.4f, sy = h * 0.12f + p * h * 0.16f;
                line.setStrokeWidth(Math.max(1, 1.2f * u));
                line.setShader(new LinearGradient(sx - w * 0.12f, sy - h * 0.05f, sx, sy,
                        alphaOf(0xFFFFFFFF, 0), alphaOf(0xFFFFFFFF, Math.round(230 * (1 - p))), Shader.TileMode.CLAMP));
                c.drawLine(sx - w * 0.12f, sy - h * 0.05f, sx, sy, line);
                line.setShader(null);
            }
        }
    }

    // ── 20 · Confess: an evening valley, the wax seal for a sun, letters leaving the postbox ──

    /** The Confess "C" for the seal (189 x 211 units), set once by BannerView. */
    static Path letterC;

    static final class ConfessDusk extends Scene {
        final float cx, cy, sr, boxX, boxY;

        ConfessDusk(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            cx = w * 0.6f;
            cy = h * 0.33f;
            sr = Math.min(h * 0.125f, w * 0.105f);
            boxX = w * 0.87f;
            boxY = hill(0.87f) + h * 0.006f;
        }

        /** The near hill's edge at {@code f} of the width: low on the left, a knoll on the right. */
        private float hill(float f) {
            float s = Math.max(0f, Math.min(1f, (f - 0.12f) / 0.66f));
            float rise = s * s * (3f - 2f * s);
            return h * (0.83f - 0.185f * rise + 0.008f * (float) Math.sin(f * 17f) + 0.02f * Math.max(0f, f - 0.86f) * 5f);
        }

        /** The hill behind it, with the village. */
        private float field(float f) {
            return h * (0.665f + 0.03f * (float) Math.sin(f * 4.2f + 0.7f) + 0.012f * (float) Math.sin(f * 9f));
        }

        private int sky() {
            return mix(k.mid2, k.glow, 0.42f);
        }

        @Override void drawBack(Canvas c) {
            int top = mix(shade(k.base, 0.7f), 0xFF20163A, 0.45f), high = mix(k.base2, k.mid2, 0.5f);
            int low = mix(k.mid2, k.glow, 0.3f), hz = lighten(mix(k.mid, k.glow, 0.62f), 0.14f);
            vgrad(c, 0, h, new int[]{top, high, low, hz, hz}, new float[]{0f, 0.24f, 0.42f, 0.58f, 1f});
            Random r = new Random(201);
            stars(c, r, Math.round(w * h / (1500f * u * u) + 30), h * 0.3f, 0xFFFFF4DE, 0.85f);
            glow(c, cx, cy, Math.max(w * 0.5f, h * 0.46f), lighten(k.glow, 0.2f), Math.round(165 * k.boost));
            glow(c, cx, h * 0.58f, w * 0.6f, lighten(hz, 0.3f), Math.round(110 * k.boost));
            for (int i = 0; i < 11; i++) {                     // long clouds, lit from below
                float y = h * (0.1f + r.nextFloat() * 0.4f), x = r.nextFloat() * w, cw = (60 + r.nextFloat() * 150) * u;
                float th = (2f + r.nextFloat() * 2.4f) * u;
                fill.setShader(new LinearGradient(0, y - th, 0, y + th,
                        alphaOf(high, 110), alphaOf(lighten(mix(low, k.glow, 0.4f), 0.3f), 150), Shader.TileMode.CLAMP));
                c.drawOval(new RectF(x - cw / 2, y - th, x + cw / 2, y + th), fill);
                c.drawOval(new RectF(x - cw * 0.2f, y - th * 1.9f, x + cw * 0.3f, y + th * 0.5f), fill);
                fill.setShader(null);
            }
            seal(c);
            for (int i = 0; i < 3; i++) {                      // mountains, each a little nearer and darker
                int rock = mix(hz, mix(k.mid2, k.base2, 0.35f), 0.4f + 0.22f * i);
                float base = h * (0.6f + 0.022f * i), amp = h * (0.17f - 0.04f * i);
                fill.setShader(new LinearGradient(0, base - amp, 0, base + h * 0.03f, rock, mix(rock, hz, 0.55f), Shader.TileMode.CLAMP));
                c.drawPath(range(ridge(r, 7, 0.48f), base, amp, h), fill);
                fill.setShader(null);
            }
        }

        /** The wax seal: a soft wavy edge, a pressed ring and the Confess C. */
        private void seal(Canvas c) {
            int wax = mix(k.glow, 0xFFE8A04C, 0.25f), deep = mix(k.mid, k.base, 0.25f);
            glow(c, cx, cy, sr * 2.6f, lighten(k.glow, 0.45f), Math.round(200 * k.boost));
            path.reset();
            for (int i = 0; i <= 96; i++) {
                float an = (float) (Math.PI * 2 * i / 96);
                float rr = sr * (1f + 0.045f * (float) Math.sin(an * 9 + 0.6f) + 0.02f * (float) Math.sin(an * 4));
                float x = cx + rr * (float) Math.cos(an), y = cy + rr * (float) Math.sin(an);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            fill.setShader(new RadialGradient(cx - sr * 0.35f, cy - sr * 0.4f, sr * 1.7f,
                    new int[]{lighten(wax, 0.5f), wax, mix(wax, deep, 0.55f)}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            fill.setShader(new LinearGradient(0, cy - sr * 0.8f, 0, cy + sr * 0.8f,
                    mix(wax, deep, 0.3f), lighten(wax, 0.12f), Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, sr * 0.76f, fill);
            fill.setShader(null);
            line.setStrokeWidth(Math.max(1, sr * 0.035f));
            line.setColor(alphaOf(lighten(wax, 0.55f), 170));
            c.drawCircle(cx, cy, sr * 0.79f, line);
            if (letterC == null) return;
            float z = sr * 0.0046f;
            stamp(c, cx, cy + sr * 0.025f, z, alphaOf(lighten(wax, 0.6f), 170));   // light on the lower lip of the letter
            stamp(c, cx, cy, z, shade(mix(k.base, 0xFF1B1A20, 0.4f), 0.9f));
        }

        private void stamp(Canvas c, float x, float y, float z, int col) {
            c.save();
            c.translate(x - 96 * z, y - 105 * z);
            c.scale(z, z, 0, 0);
            fill.setColor(col);
            c.drawPath(letterC, fill);
            c.restore();
        }

        @Override boolean hasFront() { return true; }

        @Override void drawFront(Canvas c) {
            Random r = new Random(202);
            int hz = lighten(mix(k.mid, k.glow, 0.62f), 0.14f), dark = shade(mix(k.base, k.base2, 0.4f), 0.5f);
            int land = mix(shade(mix(k.mid2, k.base2, 0.6f), 0.8f), dark, 0.25f);
            vgrad(c, h * 0.54f, h * 0.72f, new int[]{alphaOf(hz, 0), alphaOf(hz, 90), alphaOf(hz, 0)}, new float[]{0f, 0.55f, 1f});
            // The far bank: woods, then the field with the village
            fill.setColor(mix(land, hz, 0.22f));
            c.drawPath(forest(r, h * 0.655f, h * 0.02f, h * 0.05f, 6 * u, h * 0.012f), fill);
            fill.setShader(new LinearGradient(0, h * 0.62f, 0, h * 0.84f, mix(land, hz, 0.12f), shade(land, 0.62f), Shader.TileMode.CLAMP));
            path.reset();
            path.moveTo(0, h);
            for (int i = 0; i <= 40; i++) path.lineTo(w * i / 40f, field(i / 40f));
            path.lineTo(w, h);
            path.close();
            c.drawPath(path, fill);
            fill.setShader(null);
            float[] at = {0.36f, 0.405f, 0.47f, 0.52f, 0.6f};
            for (int i = 0; i < at.length; i++) house(c, r, at[i] * w, field(at[i]) + h * (0.012f + 0.012f * (i % 2)), (8.5f + 3f * r.nextFloat()) * u, land, dark);
            vgrad(c, h * 0.66f, h * 0.8f, new int[]{alphaOf(hz, 0), alphaOf(hz, 46), alphaOf(hz, 0)}, null);
            // The near hill, its edge caught by the last light
            fill.setShader(new LinearGradient(0, h * 0.63f, 0, h, dark, shade(dark, 0.55f), Shader.TileMode.CLAMP));
            path.reset();
            path.moveTo(0, h);
            for (int i = 0; i <= 60; i++) path.lineTo(w * i / 60f, hill(i / 60f));
            path.lineTo(w, h);
            path.close();
            c.drawPath(path, fill);
            fill.setShader(null);
            line.setStrokeWidth(Math.max(1, 0.8f * u));
            for (int i = 0; i < 60; i++) {
                float f = (i + 0.5f) / 60f, lit = Math.max(0f, 1f - Math.abs(f - 0.62f) * 2.4f);
                line.setColor(alphaOf(lighten(k.glow, 0.2f), Math.round(120 * lit)));
                c.drawLine(w * i / 60f, hill(i / 60f), w * (i + 1) / 60f, hill((i + 1) / 60f), line);
            }
            for (int i = 0; i < 150; i++) {                    // grass
                float f = r.nextFloat(), x = f * w, y = hill(f) + 1, tall = (2.2f + r.nextFloat() * 5f) * u, lean = (r.nextFloat() - 0.4f) * 3.2f * u;
                line.setStrokeWidth(Math.max(0.6f, 0.6f * u));
                line.setColor(mix(dark, k.glow, 0.08f + 0.12f * r.nextFloat()));
                c.drawLine(x, y, x + lean, y - tall, line);
            }
            postbox(c, dark);
            letty(c, w * 0.765f, hill(0.765f), 24 * u, dark);
        }

        /** A cottage with its window lit. */
        private void house(Canvas c, Random r, float x, float y, float s, int land, int dark) {
            float tall = s * 0.62f;
            fill.setColor(mix(dark, land, 0.35f));
            c.drawRect(x - s / 2, y - tall, x + s / 2, y, fill);
            fill.setColor(shade(dark, 0.8f));
            path.reset();
            path.moveTo(x - s * 0.62f, y - tall);
            path.lineTo(x - s * 0.1f, y - tall - s * 0.46f);
            path.lineTo(x + s * 0.62f, y - tall);
            path.close();
            c.drawPath(path, fill);
            c.drawRect(x + s * 0.16f, y - tall - s * 0.42f, x + s * 0.28f, y - tall - s * 0.1f, fill);
            int warm = mix(0xFFFFD58A, k.glow, 0.25f);
            glow(c, x - s * 0.12f, y - tall * 0.5f, s * 1.1f, warm, 120);
            fill.setColor(lighten(warm, 0.25f));
            c.drawRect(x - s * 0.24f, y - tall * 0.74f, x - s * 0.02f, y - tall * 0.3f, fill);
            if (r.nextBoolean()) c.drawRect(x + s * 0.14f, y - tall * 0.74f, x + s * 0.3f, y - tall * 0.3f, fill);
        }

        /** The pillar box the letters leave from. */
        private void postbox(Canvas c, int dark) {
            float bw = 15 * u, bh = 34 * u, x = boxX, y = boxY;
            int red = mix(0xFFB5432E, k.mid, 0.28f), sheen = lighten(mix(red, k.glow, 0.35f), 0.1f);
            fill.setColor(shade(dark, 0.6f));
            c.drawRoundRect(x - bw * 0.6f, y - bh * 0.1f, x + bw * 0.6f, y + u, u, u, fill);
            fill.setShader(new LinearGradient(x - bw / 2, 0, x + bw / 2, 0, new int[]{sheen, red, shade(red, 0.45f)}, new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(x - bw / 2, y - bh * 0.86f, x + bw / 2, y - bh * 0.07f, fill);
            c.drawRoundRect(x - bw * 0.62f, y - bh * 0.95f, x + bw * 0.62f, y - bh * 0.83f, 1.6f * u, 1.6f * u, fill);
            c.drawOval(new RectF(x - bw * 0.52f, y - bh * 1.06f, x + bw * 0.52f, y - bh * 0.82f), fill);
            fill.setShader(null);
            glow(c, x, y - bh * 0.7f, bw * 1.1f, lighten(k.glow, 0.3f), 130);   // light in the slot
            fill.setColor(lighten(mix(k.glow, 0xFFFFE2A8, 0.5f), 0.35f));
            c.drawRoundRect(x - bw * 0.32f, y - bh * 0.72f, x + bw * 0.32f, y - bh * 0.67f, 0.8f * u, 0.8f * u, fill);
            fill.setColor(alphaOf(0xFFFBF1DE, 225));
            c.drawRoundRect(x - bw * 0.24f, y - bh * 0.56f, x + bw * 0.24f, y - bh * 0.38f, 0.7f * u, 0.7f * u, fill);
        }

        /** Letty, sitting on the grass and watching the letters go. */
        private void letty(Canvas c, float x, float ground, float s, int dark) {
            float t = s * 0.78f;
            int paper = mix(0xFFEDE6DA, k.glow, 0.18f), edge = shade(mix(k.base, 0xFF1B1A20, 0.5f), 0.9f);
            fill.setColor(alphaOf(shade(dark, 0.4f), 160));
            c.drawOval(new RectF(x - s * 0.6f, ground - s * 0.05f, x + s * 0.55f, ground + s * 0.1f), fill);
            c.save();
            c.translate(x, ground - t * 0.52f);
            c.rotate(-7);
            line.setColor(edge);
            line.setStrokeWidth(s * 0.07f);
            c.drawLine(-s * 0.2f, t * 0.44f, -s * 0.24f, t * 0.62f, line);
            c.drawLine(s * 0.2f, t * 0.44f, s * 0.2f, t * 0.62f, line);
            fill.setShader(new LinearGradient(-s / 2, 0, s / 2, 0, lighten(paper, 0.2f), shade(paper, 0.78f), Shader.TileMode.CLAMP));
            c.drawRoundRect(-s / 2, -t / 2, s / 2, t / 2, s * 0.13f, s * 0.13f, fill);
            fill.setShader(null);
            line.setStrokeWidth(s * 0.055f);
            c.drawRoundRect(-s / 2, -t / 2, s / 2, t / 2, s * 0.13f, s * 0.13f, line);
            c.drawLine(-s * 0.44f, -t * 0.42f, 0, t * 0.02f, line);
            c.drawLine(0, t * 0.02f, s * 0.44f, -t * 0.42f, line);
            fill.setColor(mix(k.glow, 0xFFE8A04C, 0.4f));
            c.drawCircle(0, 0, s * 0.12f, fill);
            fill.setColor(edge);
            c.drawOval(new RectF(-s * 0.27f, t * 0.12f, -s * 0.18f, t * 0.28f), fill);
            c.drawOval(new RectF(s * 0.1f, t * 0.12f, s * 0.19f, t * 0.28f), fill);
            c.restore();
        }

        /** Letters rise from the postbox, go over the seal and drift away to the left, one after the other. */
        @Override void top(Canvas c, float t) {
            Random r = new Random(203);
            float tau = (float) (Math.PI * 2);
            int n = 10, paper = mix(0xFFFBF1DE, k.glow, 0.12f), ink = mix(k.mid2, k.base, 0.4f);
            for (int i = 0; i < n; i++) {
                float p = (i / (float) n + r.nextFloat() * 0.05f + t) % 1f, lane = r.nextFloat(), sway = r.nextFloat();
                float go = (float) Math.pow(p, 2.1);             // first up, then away: never across the C
                float x = boxX - go * w * (0.98f + 0.12f * lane) + 5 * u * (float) Math.sin(tau * (p * 2 + sway));
                float up = (float) Math.sin(Math.PI * 0.5 * Math.min(1f, p * 2.1f));
                float y = boxY - 26 * u - up * (boxY - 26 * u - h * (0.05f + 0.1f * lane)) + 4 * u * (float) Math.sin(tau * (p * 3 + lane));
                float s = (9 + 6 * r.nextFloat()) * u * (0.6f + 0.45f * p), hh = s * 0.66f;
                float show = Math.min(1f, p * 9f) * Math.min(1f, (1 - p) * 5f);
                c.save();
                c.translate(x, y);
                c.rotate(-18 + 30 * sway + 12 * (float) Math.sin(tau * (p * 2 + lane)));
                fill.setColor(alphaOf(paper, Math.round(245 * show)));
                c.drawRoundRect(-s / 2, -hh / 2, s / 2, hh / 2, s * 0.08f, s * 0.08f, fill);
                line.setStrokeWidth(Math.max(0.8f, s * 0.05f));
                line.setColor(alphaOf(ink, Math.round(200 * show)));
                c.drawLine(-s * 0.46f, -hh * 0.42f, 0, hh * 0.1f, line);
                c.drawLine(0, hh * 0.1f, s * 0.46f, -hh * 0.42f, line);
                c.restore();
            }
        }
    }

    // ── 21 · Rainy window: the city out of focus behind wet glass, drops that gather and run ──

    static final class RainyWindow extends Scene {
        RainyWindow(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        @Override void drawBack(Canvas c) {
            vgrad(c, 0, h, new int[]{shade(k.base, 0.55f), mix(k.base, k.mid, 0.55f), mix(k.mid2, k.base, 0.35f), shade(k.base, 0.5f)},
                    new float[]{0f, 0.42f, 0.68f, 1f});
            Random r = new Random(211);
            int[] lamps = {k.glow, 0xFFF6B765, 0xFFF08A6A, lighten(k.glow, 0.4f), 0xFFFFD9A0};
            float q = w / 390f;
            for (int i = 0; i < 34; i++) {
                float y = h * (0.44f + 0.4f * (float) Math.pow(r.nextFloat(), 0.9)), x = w * r.nextFloat(), s = (15 + 30 * r.nextFloat()) * q;
                int col = lamps[r.nextInt(5)], al = Math.round((26 + 62 * r.nextFloat()) * k.boost);
                fill.setShader(new RadialGradient(x, y, s,
                        new int[]{alphaOf(col, al), alphaOf(col, al), alphaOf(col, Math.round(al * 1.35f)), alphaOf(col, 0)},
                        new float[]{0f, 0.8f, 0.92f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, s, fill);
            }
            fill.setShader(null);
            for (int i = 0; i < 260; i++) {
                drop(c, r.nextFloat() * w, r.nextFloat() * h, (0.9f + 2.6f * r.nextFloat() * r.nextFloat()) * q, 1f, q);
            }
            for (int i = 0; i < 46; i++) drop(c, r.nextFloat() * w, r.nextFloat() * h, (3 + 3.2f * r.nextFloat()) * q, 1.15f, q);
        }

        /** Water turns the picture upside down: dark above, the light below. */
        private void drop(Canvas c, float x, float y, float s, float tall, float q) {
            fill.setColor(0xFF000000);                         // a shader takes the paint's alpha
            fill.setShader(new LinearGradient(0, y - s * tall, 0, y + s * tall,
                    new int[]{alphaOf(shade(k.base, 0.4f), 120), alphaOf(mix(k.mid2, k.glow, 0.5f), 120), alphaOf(lighten(k.glow, 0.55f), 190)},
                    new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawOval(x - s, y - s * tall, x + s, y + s * tall, fill);
            fill.setShader(null);
            if (s > 2 * q) {
                fill.setColor(alphaOf(0xFFFFFFFF, 170));
                c.drawCircle(x - s * 0.3f, y - s * tall * 0.4f, s * 0.18f, fill);
            }
        }

        private float bend(float y, int i, float q) {
            return 5 * q * (float) Math.sin(y / h * 9 + i);
        }

        @Override void mid(Canvas c, float t) {
            Random r = new Random(212);
            float q = w / 390f;
            int wet = lighten(k.glow, 0.5f);
            for (int i = 0; i < 11; i++) {                     // each gathers slowly, then runs, leaving a trail
                float x = r.nextFloat() * w, off = r.nextFloat(), s = (3.4f + 2 * r.nextFloat()) * q;
                int n = 1 + r.nextInt(2);
                float f = (t * n + off) % 1f, g = f < 0.35f ? f * 0.35f : 0.1225f + (f - 0.35f) * 1.55f;
                float y = -30 * q + (h + 160 * q) * g, len = 130 * q * (f < 0.35f ? 0.5f : 1f);
                if (y - s * 1.5f > h && y - len > h) continue;
                line.setStrokeWidth(s * 1.1f);
                line.setShader(new LinearGradient(0, y - len, 0, y, alphaOf(wet, 0), alphaOf(wet, 62), Shader.TileMode.CLAMP));
                path.reset();
                path.moveTo(x + bend(y - len, i, q), y - len);
                for (int j = 1; j <= 8; j++) {
                    float yy = y - len + len * j / 8f;
                    path.lineTo(x + bend(yy, i, q), yy);
                }
                c.drawPath(path, line);
                line.setShader(null);
                drop(c, x + bend(y, i, q), y, s, 1.45f, q);
            }
        }
    }

    // ── 22 · Candlelight: one flame on the sill, its light breathing on the wall ──

    static final class Candlelight extends Scene {
        private final float q, x, sill;

        Candlelight(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
            boolean tall = h > w * 1.3f;                       // behind a page's header it stands to the right, higher up
            q = w / 390f;
            x = w * (tall ? 0.5f : 0.76f);
            sill = h * (tall ? 0.865f : 0.66f);
        }

        @Override void drawBack(Canvas c) {
            int warm = mix(k.base, 0xFF2A140A, 0.45f);
            vgrad(c, 0, h, new int[]{shade(warm, 0.42f), shade(mix(warm, k.mid, 0.22f), 0.8f), shade(mix(warm, k.mid2, 0.3f), 0.7f)},
                    new float[]{0f, 0.6f, 1f});
            vgrad(c, sill, h, new int[]{mix(shade(k.mid2, 0.42f), 0xFF6A3A1C, 0.45f), shade(mix(warm, 0xFF2A140A, 0.5f), 0.35f)},
                    new float[]{0f, 1f});
            fill.setColor(alphaOf(0xFFFFC878, 60));
            c.drawRect(0, sill, w, sill + 1.4f * q, fill);
            Random r = new Random(221);
            line.setStrokeWidth(0.8f * q);
            line.setColor(alphaOf(0xFF000000, 40));
            for (int i = 0; i < 9; i++) {                      // the grain of the wood
                float y = sill + (h - sill) * (0.12f + 0.1f * i);
                path.reset();
                path.moveTo(0, y);
                path.cubicTo(w * 0.3f, y + 5 * q * r.nextFloat(), w * 0.6f, y - 6 * q * r.nextFloat(), w, y + 2 * q);
                c.drawPath(path, line);
            }
        }

        private static float wave(float turns, float t, float from) {
            return (float) Math.sin(Math.PI * 2 * turns * t + from);
        }

        @Override void mid(Canvas c, float t) {
            float f = 0.5f + 0.22f * wave(5, t, 0) + 0.16f * wave(11, t, 1) + 0.12f * wave(23, t, 2);
            fill.setColor(0xFF000000);                         // a shader takes the paint's alpha
            float top = sill - 66 * q, fire = top - 30 * q, far = Math.max(h * 0.47f, w * 0.7f);
            glow(c, x, fire, far * (1f + 0.04f * f), 0xFFF0A04A, Math.round((92 + 26 * f) * k.boost));
            glow(c, x, fire, far * 0.43f, 0xFFFFC26A, Math.round((92 + 30 * f) * k.boost));
            glow(c, x, sill + 12 * q, w * 0.46f, 0xFFFFB45A, Math.round(70 + 20 * f));
            fill.setColor(alphaOf(0xFF000000, 90));
            c.drawOval(x - 40 * q, sill + 6 * q, x + 40 * q, sill + 20 * q, fill);

            path.reset();
            path.moveTo(x - 17 * q, top + 3 * q);
            path.cubicTo(x - 10 * q, top - 3 * q, x + 8 * q, top + 5 * q, x + 17 * q, top);
            path.lineTo(x + 17 * q, sill + 9 * q);
            path.quadTo(x, sill + 16 * q, x - 17 * q, sill + 9 * q);
            path.close();
            fill.setColor(0xFF000000);
            fill.setShader(new LinearGradient(x - 17 * q, 0, x + 17 * q, 0,
                    new int[]{0xFFB98A5C, 0xFFF6E3C0, 0xFFFFF0D2, 0xFFA9774A}, new float[]{0f, 0.35f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            fill.setShader(new LinearGradient(0, top, 0, sill, alphaOf(0xFFFFC060, 190), alphaOf(0xFFFFC060, 0), Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            fill.setShader(null);
            line.setColor(0xFF3A2214);
            line.setStrokeWidth(2 * q);
            c.drawLine(x, top + 2 * q, x + 0.8f * q, top - 9 * q, line);

            float sway = 3.4f * q * wave(3, t, 0) + 1.6f * q * wave(7, t, 1), tall = (43 + 8 * f) * q;
            flame(c, top - 3 * q, 9.5f * q, tall, sway, 0xFFFF8A2C, 0xFFFFC35A, 0xFFFFE9B0);
            flame(c, top - 5 * q, 5 * q, tall * 0.6f, sway * 0.5f, 0xFFFFE2A0, 0xFFFFF6DC, 0xFFFFFFFF);
        }

        private void flame(Canvas c, float y, float half, float tall, float sway, int a, int b, int d) {
            path.reset();
            path.moveTo(x, y);
            path.cubicTo(x - half * 1.5f, y - tall * 0.18f, x - half * 0.9f + sway * 0.4f, y - tall * 0.58f, x + sway, y - tall);
            path.cubicTo(x + half * 0.9f + sway * 0.4f, y - tall * 0.58f, x + half * 1.5f, y - tall * 0.18f, x, y);
            path.close();
            fill.setColor(0xFF000000);
            fill.setShader(new LinearGradient(0, y - tall, 0, y, new int[]{a, b, d}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(path, fill);
            fill.setShader(null);
        }

        @Override void top(Canvas c, float t) {
            Random r = new Random(223);
            float up = sill / 0.865f;
            for (int i = 0; i < 20; i++) {                     // dust in the light
                float f = (t + r.nextFloat()) % 1f;
                float dx = x - w * 0.5f + w * (0.2f + 0.6f * r.nextFloat()) + 14 * q * wave(1, t + r.nextFloat(), 0), dy = up * (0.8f - 0.62f * f);
                fill.setColor(alphaOf(0xFFFFD79A, Math.round(120 * (float) Math.sin(Math.PI * f) * (0.3f + 0.7f * r.nextFloat()))));
                c.drawCircle(dx, dy, (0.7f + r.nextFloat()) * q, fill);
            }
        }
    }

    // ── 23 · Folded letter: a sheet that was folded twice, lit from the side. Still ──

    static final class FoldedLetter extends Scene {
        FoldedLetter(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        @Override void drawBack(Canvas c) {
            int paper = mix(0xFFEDE6DA, k.glow, 0.16f), low = mix(shade(paper, 0.86f), k.mid, 0.1f);
            float q = w / 390f;
            fill.setShader(new LinearGradient(0, 0, w, h, lighten(paper, 0.25f), low, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, fill);
            fill.setShader(null);
            Random r = new Random(231);
            for (int i = 0; i < 900; i++) {
                fill.setColor(alphaOf(r.nextInt(2) == 1 ? 0xFF7A6650 : 0xFFFFFFFF, 8 + r.nextInt(18)));
                c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, (0.4f + 0.8f * r.nextFloat()) * q, fill);
            }
            line.setStrokeWidth(0.7f * q);
            line.setColor(alphaOf(0xFF6A5540, 20));
            for (int i = 0; i < 40; i++) {                     // fibres
                float x = r.nextFloat() * w, y = r.nextFloat() * h, a = r.nextFloat() * 6.28f, l = (6 + 12 * r.nextFloat()) * q;
                c.drawLine(x, y, x + l * (float) Math.cos(a), y + l * (float) Math.sin(a), line);
            }
            fold(c, h * 0.335f, true, q);
            fold(c, h * 0.668f, true, q);
            fold(c, w * 0.5f, false, q);
        }

        /** One side of a fold lies in the shade, the other one catches the light. */
        private void fold(Canvas c, float at, boolean across, float q) {
            float reach = across ? h * 0.15f : w * 0.24f;
            int dark = mix(0xFF4A3524, k.mid, 0.3f);
            band(c, at - reach, at, across, alphaOf(dark, 0), alphaOf(dark, Math.round(34 * k.boost)));
            band(c, at, at + reach * 0.8f, across, alphaOf(0xFFFFFFFF, Math.round(120 * k.boost)), alphaOf(0xFFFFFFFF, 0));
            band(c, at - 0.6f * q, at + 0.4f * q, across, alphaOf(dark, 60), alphaOf(dark, 60));
            band(c, at + 0.4f * q, at + 1.4f * q, across, alphaOf(0xFFFFFFFF, 150), alphaOf(0xFFFFFFFF, 150));
        }

        private void band(Canvas c, float a, float b, boolean across, int from, int to) {
            fill.setColor(0xFF000000);
            fill.setShader(across ? new LinearGradient(0, a, 0, b, from, to, Shader.TileMode.CLAMP)
                    : new LinearGradient(a, 0, b, 0, from, to, Shader.TileMode.CLAMP));
            if (across) c.drawRect(0, a, w, b, fill); else c.drawRect(a, 0, b, h, fill);
            fill.setShader(null);
        }
    }

    // ── 24 · Silk: soft folds of cloth in the background's own colour. Still ──

    static final class Silk extends Scene {
        private static final int FOLDS = 10;

        Silk(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        private float edge(float[][] s, int i, float v) {
            return w * (-0.22f + i * 0.165f) + w * (0.1f * (float) Math.sin(v * 3.1f + s[i][0]) + 0.045f * (float) Math.sin(v * 6.3f + s[i][1]))
                    + v * w * 0.34f - w * 0.12f;
        }

        @Override void drawBack(Canvas c) {
            Random r = new Random(241);
            int hi = mix(k.mid, k.glow, 0.42f), mid = k.mid, lo = shade(mix(k.base, k.mid2, 0.3f), 0.85f);
            float[][] s = new float[FOLDS + 2][];
            for (int i = 0; i < s.length; i++) s[i] = new float[]{r.nextFloat() * 0.9f + i * 0.35f, r.nextFloat() * 2 + i * 0.5f};
            vgrad(c, 0, h, new int[]{mid, lo}, new float[]{0f, 1f});
            int rows = Math.max(40, Math.min(600, h / 4));     // thin rows, so a slanting fold has no steps
            float tall = h / (float) rows;
            fill.setColor(0xFF000000);
            for (int y = 0; y < rows; y++) {
                float v = y / (float) rows, dim = 1f - 0.34f * v;
                int[] cloth = {shade(lo, dim), shade(mix(lo, mid, 0.6f), dim), shade(hi, dim), shade(mix(mid, hi, 0.35f), dim), shade(lo, dim)};
                for (int i = 0; i < FOLDS; i++) {
                    float a = edge(s, i, v), b = edge(s, i + 1, v);
                    if (b <= Math.max(0f, a) || a > w) continue;
                    fill.setShader(new LinearGradient(a, 0, b, 0, cloth, new float[]{0f, 0.22f, 0.52f, 0.74f, 1f}, Shader.TileMode.CLAMP));
                    c.drawRect(Math.max(0f, a), y * tall - 0.6f, Math.min(w, b + 0.6f), (y + 1) * tall + 0.6f, fill);
                }
            }
            fill.setShader(null);
        }
    }

    // ── 25 · Plain colour: one colour, lighter towards the horizon. Still ──

    static final class PlainColour extends Scene {
        PlainColour(Palette k, int w, int h, float dp) {
            super(k, w, h, dp);
        }

        @Override void drawBack(Canvas c) {
            vgrad(c, 0, h, new int[]{shade(k.mid, 0.5f), mix(shade(k.mid, 0.8f), k.mid2, 0.4f), mix(k.mid2, k.glow, 0.3f), mix(k.mid2, k.glow, 0.62f)},
                    new float[]{0f, 0.42f, 0.78f, 1f});
        }
    }

    /** One letter of a path, or one number of it. */
    private static final java.util.regex.Pattern PATH_PART = java.util.regex.Pattern.compile("([A-Za-z])|([-+]?(?:\\d+\\.?\\d*|\\.\\d+))");

    /** A path from a string, as in a vector drawable: M, L, H, V, C, Q and Z, small letters too. (No arcs.) */
    @NonNull
    static Path outline(@NonNull String data) {
        Path p = new Path();
        java.util.regex.Matcher part = PATH_PART.matcher(data);
        float[] v = new float[6];
        int have = 0, need = 2;
        char kind = 'M';
        boolean from = false;                                // small letter: counted from where the pen is
        float x = 0, y = 0, startX = 0, startY = 0;
        while (part.find()) {
            if (part.group(1) != null) {
                char letter = part.group(1).charAt(0);
                kind = Character.toUpperCase(letter);
                from = kind != letter;
                have = 0;
                need = kind == 'C' ? 6 : kind == 'Q' ? 4 : kind == 'H' || kind == 'V' ? 1 : 2;
                if (kind == 'Z') {
                    p.close();
                    x = startX;
                    y = startY;
                } else if ("MLHVCQ".indexOf(kind) < 0) {
                    throw new IllegalArgumentException("Path letter not drawn here: " + letter);
                }
                continue;
            }
            if (kind == 'Z') continue;
            float n = Float.parseFloat(part.group(2));
            if (from) n += kind == 'V' || kind != 'H' && have % 2 == 1 ? y : x;
            v[have++] = n;
            if (have < need) continue;
            have = 0;
            if (kind == 'H') p.lineTo(v[0], y);
            else if (kind == 'V') p.lineTo(x, v[0]);
            else if (kind == 'M') p.moveTo(v[0], v[1]);
            else if (kind == 'L') p.lineTo(v[0], v[1]);
            else if (kind == 'Q') p.quadTo(v[0], v[1], v[2], v[3]);
            else p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]);
            if (kind != 'V') x = kind == 'H' ? v[0] : v[need - 2];
            if (kind != 'H') y = kind == 'V' ? v[0] : v[need - 1];
            if (kind == 'M') {
                startX = x;
                startY = y;
                kind = 'L';                                  // more pairs after an M are lines
            }
        }
        return p;
    }

    // ── Colour helpers ───────────────────────────────────────────────────────

    static int clamp255(int v) {
        return Math.max(0, Math.min(255, v));
    }

    static int alphaOf(int c, int a) {
        return (clamp255(a) << 24) | (c & 0x00FFFFFF);
    }

    static int shade(int c, float f) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * f), (int) (Color.green(c) * f), (int) (Color.blue(c) * f));
    }

    static int lighten(int c, float f) {
        return mix(c, 0xFFFFFFFF, f);
    }

    static int mix(int a, int b, float f) {
        float g = 1f - f;
        return Color.argb((int) (Color.alpha(a) * g + Color.alpha(b) * f), (int) (Color.red(a) * g + Color.red(b) * f),
                (int) (Color.green(a) * g + Color.green(b) * f), (int) (Color.blue(a) * g + Color.blue(b) * f));
    }
}
