package in.mohammad.ramiz.confess.ui.feed;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import java.util.Random;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.databinding.ItemConfessionCardBinding;
import in.mohammad.ramiz.confess.ui.theme.ThemeUi;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * What happens when you feel a confession, matched to what it says:
 *
 *   Heartbreak, Vent   a slow ember glow, nothing jumps
 *   Happy news         a burst of rays (a live theme's own sparks when it has them)
 *   the rest           one soft glow
 *
 * It plays around the heart. A double tap also shows the feeling once, large, over the words.
 */
final class FeltEffect {

    private static final long EMBER_TIME = 1900;             // the one slow light in the app

    private FeltEffect() { }

    /** Confessions that ask for quiet. */
    static boolean heavy(@NonNull Post post) {
        return "heartbreak".equals(post.mood) || "vent".equals(post.mood);
    }

    static void play(@NonNull ItemConfessionCardBinding b, @NonNull Post post, @NonNull String reaction, boolean overWords) {
        if (!Motion.enabled()) return;
        Context ctx = b.getRoot().getContext();
        boolean heavy = heavy(post), happy = "happy".equals(post.mood);
        Rect at = heart(b);
        Light light = new Light(ctx, at.exactCenterX(), at.exactCenterY(), heavy ? Light.EMBER : happy ? Light.RAYS : Light.GLOW);
        b.burstLayer.addView(light, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        light.start(b.burstLayer);
        String themed = ThemeUi.burstEmoji();           // live theme: 🪔 ⭐ ❄️ …
        if (themed != null && !heavy) sparks(b.burstLayer, themed, at);
        if (overWords) large(b, reaction, heavy);
    }

    /** Where the heart is, in the row's own space. */
    @NonNull
    private static Rect heart(@NonNull ItemConfessionCardBinding b) {
        Rect r = new Rect(0, 0, b.felt.getPaddingStart() * 2 + b.felt.getIconSize(), b.felt.getHeight());
        if (b.felt.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) r.offset(b.felt.getWidth() - r.width(), 0);
        try {
            b.card.offsetDescendantRectToMyCoords(b.felt, r);
        } catch (IllegalArgumentException e) {
            r.set(0, 0, 0, 0);                          // the row was taken apart meanwhile
        }
        return r;
    }

    // ── Large, over the words ─────────────────────────────────────────────

    private static void large(@NonNull ItemConfessionCardBinding b, @NonNull String reaction, boolean heavy) {
        Context ctx = b.getRoot().getContext();
        View v;
        if (Reactions.FELT.equals(reaction)) {
            b.burst.animate().cancel();
            v = b.burst;
        } else {
            TextView e = new TextView(ctx);
            e.setText(Reactions.emoji(reaction));
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 64);
            b.burstLayer.addView(e, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            v = e;
        }
        float from = heavy ? .92f : .5f;
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setScaleX(from);
        v.setScaleY(from);
        v.setTranslationY(0f);
        v.animate().alpha(heavy ? .85f : 1f).scaleX(1f).scaleY(1f).setStartDelay(0)
                .setDuration(heavy ? Motion.MOMENT : Motion.PAGE)
                .setInterpolator(heavy ? Motion.arrive() : Motion.spring())
                .withEndAction(() -> v.animate().alpha(0f).setStartDelay(heavy ? 320 : 180).setDuration(Motion.PAGE)
                        .setInterpolator(Motion.leave())
                        .withEndAction(() -> {
                            v.animate().setStartDelay(0);
                            if (v == b.burst) v.setVisibility(View.GONE);
                            else b.burstLayer.removeView(v);
                        }).start())
                .start();
    }

    // ── A live theme's sparks ─────────────────────────────────────────────

    private static void sparks(@NonNull FrameLayout layer, @NonNull String emoji, @NonNull Rect at) {
        Context ctx = layer.getContext();
        float d = ctx.getResources().getDisplayMetrics().density;
        int size = Math.round(16 * d);
        Random rnd = new Random();
        for (int i = 0; i < 6; i++) {
            TextView t = new TextView(ctx);
            t.setText(emoji);
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * .8f);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(false);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.LEFT);
            lp.leftMargin = Math.round(at.exactCenterX() - size / 2f);
            lp.topMargin = Math.round(at.exactCenterY() - size / 2f);
            layer.addView(t, lp);
            // Up and out: the heart sits at the bottom left of the row.
            double angle = -Math.PI * (0.05 + 0.75 * (i + rnd.nextDouble() * .5) / 6);
            float dist = d * (40 + rnd.nextInt(34));
            t.animate().translationX((float) Math.cos(angle) * dist).translationY((float) Math.sin(angle) * dist)
                    .rotation(rnd.nextInt(80) - 40).alpha(0f).setDuration(Motion.MOMENT + 200)
                    .setInterpolator(Motion.arrive()).withEndAction(() -> layer.removeView(t)).start();
        }
    }

    // ── The light around the heart ────────────────────────────────────────

    private static final class Light extends View {
        static final int GLOW = 0, EMBER = 1, RAYS = 2;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        private final float cx, cy, d;
        private float t;

        Light(@NonNull Context ctx, float cx, float cy, int kind) {
            super(ctx);
            this.cx = cx;
            this.cy = cy;
            this.kind = kind;
            d = getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (kind == RAYS) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeWidth(2.2f * d);
                paint.setColor(ContextCompat.getColor(ctx, R.color.amber_light));
            } else {
                int in = ContextCompat.getColor(ctx, kind == EMBER ? R.color.light_ember : R.color.amber_light);
                int mid = ContextCompat.getColor(ctx, kind == EMBER ? R.color.mood_heartbreak : R.color.light_ember);
                paint.setShader(new RadialGradient(0, 0, 30 * d,
                        new int[]{ColorUtils.setAlphaComponent(in, 190), ColorUtils.setAlphaComponent(mid, 80),
                                ColorUtils.setAlphaComponent(mid, 0)},
                        new float[]{0f, .5f, 1f}, Shader.TileMode.CLAMP));
            }
        }

        void start(@NonNull ViewGroup layer) {
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(kind == EMBER ? EMBER_TIME : Motion.MOMENT);
            a.setInterpolator(kind == EMBER ? null : Motion.arrive());      // null = even
            a.addUpdateListener(x -> {
                t = x.getAnimatedFraction();
                invalidate();
            });
            a.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator x) {
                    layer.post(() -> layer.removeView(Light.this));
                }
            });
            a.start();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            canvas.save();
            canvas.translate(cx, cy);
            if (kind == RAYS) {
                paint.setAlpha(Math.round(255 * (1f - t)));
                float s = .4f + .75f * t;
                for (int i = 0; i < 8; i++) {
                    canvas.rotate(45);
                    canvas.drawLine(0, -17 * d * s, 0, -25 * d * s, paint);
                }
            } else {
                // Ember: comes up over a third of the time and fades for the rest.
                float a = kind == EMBER ? (t < .35f ? t / .35f : 1f - (t - .35f) / .65f) : .95f * (1f - t);
                float s = kind == EMBER ? .55f + .6f * t : .35f + .75f * t;
                paint.setAlpha(Math.round(255 * Math.max(0f, a)));
                canvas.scale(s, s);
                canvas.drawCircle(0, 0, 30 * d, paint);
            }
            canvas.restore();
        }
    }
}
