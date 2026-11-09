package in.mohammad.ramiz.confess.ui.theme;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;

import java.util.Random;

import in.mohammad.ramiz.confess.data.theme.Appearance;
import in.mohammad.ramiz.confess.data.theme.AppearanceRepo;

/**
 * The theme's ambient effect (diyas, lanterns, snow, confetti…) drifting down over a screen.
 * Drawn in the screen's overlay, so it never takes a touch and needs no layout. Off when the
 * phone has animations off (Reduce motion / animator scale 0) or battery saver on, and while the
 * screen isn't showing. About 30 frames a second, a handful of particles.
 *
 *   AmbientEffect.attach(b.getRoot(), "feed", getViewLifecycleOwner());
 */
public final class AmbientEffect extends Drawable implements Runnable {

    private static final long FRAME_MS = 33;

    @NonNull private final View host;
    @NonNull private final String kind;
    @NonNull private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] x, speed, drift, phase, size;
    private final int[] tint;
    private final long start = SystemClock.uptimeMillis();
    private boolean running;

    private AmbientEffect(@NonNull View host, @NonNull String kind, int count) {
        this.host = host;
        this.kind = kind;
        Random r = new Random();
        float d = host.getResources().getDisplayMetrics().density;
        x = new float[count]; speed = new float[count]; drift = new float[count];
        phase = new float[count]; size = new float[count]; tint = new int[count];
        int[] colours = {0xFFE85CA8, 0xFFF2C14E, 0xFF5FBF9A, 0xFF5B8DEF, 0xFFE8A04C};
        for (int i = 0; i < count; i++) {
            x[i] = r.nextFloat();
            speed[i] = (22 + r.nextFloat() * 30) * d;            // px per second
            drift[i] = (6 + r.nextFloat() * 12) * d;
            phase[i] = r.nextFloat() * 1000f;
            size[i] = (11 + r.nextFloat() * 10) * d;
            tint[i] = colours[i % colours.length];
        }
        paint.setTextAlign(Paint.Align.CENTER);
    }

    // ── Wiring ────────────────────────────────────────────────────────────

    public static void attach(@NonNull View host, @NonNull String screen, @NonNull LifecycleOwner owner) {
        final AmbientEffect[] shown = {null};
        AppearanceRepo.get().live().observe(owner, a -> {
            AmbientEffect want = create(host, a, screen);
            if (shown[0] != null && want != null && shown[0].kind.equals(want.kind)) return;
            if (shown[0] != null) shown[0].remove();
            shown[0] = want;
            if (want != null) want.add();
        });
    }

    @Nullable
    private static AmbientEffect create(@NonNull View host, @Nullable Appearance a, @NonNull String screen) {
        if (a == null || !a.effectOn(screen) || emoji(a.ambient()) == null || !allowed(host.getContext())) return null;
        int n = "high".equals(a.intensity()) ? 22 : "medium".equals(a.intensity()) ? 14 : 8;
        return new AmbientEffect(host, a.ambient(), n);
    }

    private static boolean allowed(@NonNull Context c) {
        if (!ValueAnimator.areAnimatorsEnabled()) return false;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return pm == null || !pm.isPowerSaveMode();
    }

    @Nullable
    private static String emoji(@NonNull String kind) {
        switch (kind) {
            case "diyas": return "🪔";
            case "lanterns": return "🏮";
            case "snow": return "❄";
            case "confetti": return "🎊";
            case "sparkles": return "✨";
            case "petals": return "🌸";
            case "fireworks": return "🎆";
            case "colours": return "●";
            default: return null;
        }
    }

    private void add() {
        setBounds(0, 0, host.getWidth(), host.getHeight());
        host.getOverlay().add(this);
        host.addOnLayoutChangeListener(resize);
        running = true;
        scheduleSelf(this, SystemClock.uptimeMillis() + FRAME_MS);
    }

    private void remove() {
        running = false;
        unscheduleSelf(this);
        host.removeOnLayoutChangeListener(resize);
        host.getOverlay().remove(this);
    }

    private final View.OnLayoutChangeListener resize = (v, l, t, r, b, ol, ot, or, ob) ->
            setBounds(0, 0, r - l, b - t);

    @Override
    public void run() {
        if (!running) return;
        if (!host.isAttachedToWindow()) {                            // screen gone: stop for good
            remove();
            return;
        }
        if (host.isShown() && host.getWindowVisibility() == View.VISIBLE) {
            invalidateSelf();
            scheduleSelf(this, SystemClock.uptimeMillis() + FRAME_MS);
        } else {
            scheduleSelf(this, SystemClock.uptimeMillis() + 1000);   // hidden tab / screen: barely awake
        }
    }

    // ── Drawing ───────────────────────────────────────────────────────────

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;
        String e = emoji(kind);
        if (e == null) return;
        float t = (SystemClock.uptimeMillis() - start) / 1000f;
        float h = b.height() + 60;
        for (int i = 0; i < x.length; i++) {
            float y = ((phase[i] + t * speed[i]) % h) - 30;
            float px = b.left + x[i] * b.width() + (float) Math.sin((t + phase[i]) * 0.9f) * drift[i];
            paint.setTextSize(size[i]);
            paint.setAlpha(200);
            if ("colours".equals(kind)) {
                paint.setColor(tint[i]);
                paint.setAlpha(180);
                canvas.drawCircle(px, y, size[i] / 3f, paint);
            } else {
                paint.setColor(0xFFFFFFFF);
                paint.setAlpha(210);
                canvas.drawText(e, px, y, paint);
            }
        }
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(@Nullable ColorFilter cf) { }
    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
