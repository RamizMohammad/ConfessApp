package in.mohammad.ramiz.confess.ui.components;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import java.util.Random;

/**
 * The moving part of an avatar's backdrop (AvatarSpec.Part.MOTION), drawn between the backdrop
 * and the person. Everything is in the same 100 × 100 box as {@link AvatarRenderer} and is a pure
 * function of time, so a still picture is just one frame ({@link AvatarRenderer#STILL_T}).
 *
 *   1 twinkle · 2 floating lights · 3 rain · 4 snow · 5 aurora · 6 heartbeat glow
 *
 * Particles come from a seeded Random each frame (a few dozen numbers), so nothing is kept between
 * frames and recycled list rows can't show someone else's sky.
 */
public final class AvatarMotion {

    public static final int STILL = 0, TWINKLE = 1, FLOAT = 2, RAIN = 3, SNOW = 4, AURORA = 5, PULSE = 6;

    private static final float TAU = (float) (Math.PI * 2);

    private AvatarMotion() { }

    /**
     * @param light the backdrop is pale (draw dark instead of light)
     * @param t     seconds since the animation started
     */
    public static void draw(@NonNull Canvas c, int motion, long seed, boolean light, float t) {
        if (motion == STILL) return;
        // Fresh paints each frame: cheap, and safe from any thread that renders a still.
        final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint LINE = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path PATH = new Path();
        LINE.setStyle(Paint.Style.STROKE);
        LINE.setStrokeCap(Paint.Cap.ROUND);
        int tone = light ? 0xFF1B1A20 : Color.WHITE;
        Random r = new Random(seed * 31 + motion);
        switch (motion) {
            case TWINKLE:
                for (int i = 0; i < 14; i++) {
                    float x = r.nextFloat() * 100, y = r.nextFloat() * 72;
                    float speed = 0.6f + r.nextFloat() * 1.2f, phase = r.nextFloat() * TAU;
                    float k = 0.5f + 0.5f * (float) Math.sin(t * speed * TAU * 0.5f + phase);
                    float size = (0.8f + r.nextFloat() * 1.6f) * (0.5f + k * 0.7f);
                    FILL.setColor(ColorUtils.setAlphaComponent(tone, (int) (40 + 200 * k)));
                    sparkle(c, FILL, PATH, x, y, size);
                }
                break;
            case FLOAT:
                for (int i = 0; i < 16; i++) {
                    float x0 = r.nextFloat() * 100, speed = 5 + r.nextFloat() * 8, off = r.nextFloat() * 110;
                    float phase = r.nextFloat() * TAU, size = 0.9f + r.nextFloat() * 1.5f;
                    float y = 104 - ((t * speed + off) % 112);
                    float x = x0 + (float) Math.sin(t * 0.9f + phase) * 2.4f;
                    float fade = Math.min(1f, Math.max(0f, y / 30f));          // gone by the top
                    int col = light ? tone : (i % 3 == 0 ? 0xFFF6C76A : tone);
                    FILL.setColor(ColorUtils.setAlphaComponent(col, (int) (215 * fade)));
                    c.drawCircle(x, y, size, FILL);
                }
                break;
            case RAIN:
                LINE.setStrokeWidth(0.8f);
                for (int i = 0; i < 26; i++) {
                    float x0 = r.nextFloat() * 120 - 10, speed = 70 + r.nextFloat() * 40, off = r.nextFloat() * 120;
                    float len = 4 + r.nextFloat() * 4;
                    float y = ((t * speed + off) % 124) - 12;
                    float x = x0 - y * 0.22f;
                    LINE.setColor(ColorUtils.setAlphaComponent(tone, 70 + r.nextInt(70)));
                    c.drawLine(x, y, x - len * 0.22f, y + len, LINE);
                }
                break;
            case SNOW:
                for (int i = 0; i < 24; i++) {
                    float x0 = r.nextFloat() * 100, speed = 5 + r.nextFloat() * 7, off = r.nextFloat() * 110;
                    float phase = r.nextFloat() * TAU, size = 0.7f + r.nextFloat() * 1.1f;
                    float y = ((t * speed + off) % 110) - 5;
                    float x = x0 + (float) Math.sin(t * 1.1f + phase) * 3f;
                    // Dark flakes look like dust: on a pale sky they're a soft blue-grey instead
                    FILL.setColor(ColorUtils.setAlphaComponent(light ? 0xFF7F8FAA : Color.WHITE, 150 + r.nextInt(80)));
                    c.drawCircle(x, y, size, FILL);
                }
                break;
            case AURORA: {
                int[] cols = light ? new int[]{0xFF3E8E8A, 0xFF6C4F8C, 0xFF4F8FD6}
                        : new int[]{0xFF8FE0B8, 0xFFC7A6FF, 0xFF8AC4FF};
                LINE.setStrokeWidth(9f);
                for (int k = 0; k < 3; k++) {
                    float base = 18 + k * 11, phase = k * 1.7f;
                    PATH.reset();
                    for (int x = -5; x <= 105; x += 5) {
                        float y = base + 5f * (float) Math.sin(x * 0.07f + t * 1.1f + phase)
                                + 2f * (float) Math.sin(x * 0.19f - t * 0.7f);
                        if (x == -5) PATH.moveTo(x, y); else PATH.lineTo(x, y);
                    }
                    float breathe = 0.5f + 0.5f * (float) Math.sin(t * 0.8f + phase);
                    LINE.setColor(ColorUtils.setAlphaComponent(cols[k], (int) (30 + 40 * breathe)));
                    c.drawPath(PATH, LINE);
                }
                break;
            }
            case PULSE: {
                float beat = 0.5f + 0.5f * (float) Math.sin(t * 2.2f);
                float glowR = 34 + 8 * beat;
                FILL.setShader(new RadialGradient(50, 46, glowR,
                        new int[]{ColorUtils.setAlphaComponent(tone, (int) (50 + 50 * beat)), Color.TRANSPARENT},
                        null, Shader.TileMode.CLAMP));
                c.drawCircle(50, 46, glowR, FILL);
                FILL.setShader(null);
                LINE.setStrokeWidth(1.2f);
                for (int k = 0; k < 2; k++) {
                    float p = ((t * 0.45f) + k * 0.5f) % 1f;                 // two rings, half a cycle apart
                    LINE.setColor(ColorUtils.setAlphaComponent(tone, (int) (150 * (1 - p))));
                    c.drawCircle(50, 46, 20 + p * 40, LINE);
                }
                break;
            }
            default:
                break;
        }
    }

    private static void sparkle(Canvas c, Paint fill, Path path, float cx, float cy, float r) {
        path.reset();
        for (int i = 0; i < 8; i++) {
            double a = -Math.PI / 2 + Math.PI * i / 4;
            float rr = i % 2 == 0 ? r : r * 0.32f;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        c.drawPath(path, fill);
    }
}
