package in.mohammad.ramiz.confess.ui.stories;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.AvatarGallery;
import in.mohammad.ramiz.confess.ui.components.HomeScene;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The top of Home as a small picture, with the stories on a rope or simply in the sky ({@link StoryLook}). It is the
 * real scene at this hour with the banner's colours; everything is placed as on a Home that is 390 wide. {@link #play}
 * shows how the stories move; otherwise it is still.
 */
public class StoryLookView extends ViewGroup {

    private static final float WIDE = 390, TALL = 344;
    private static final float WIRE = 96, HANG = 16, FIRST = 45.5f, APART = 75, DOWN = 44, FACE = 52, ROUND = 30;
    /** Without the rope the stories stand higher, and so does all that is under them. */
    private static final float HIGHER = 10, SHORTER = 14;
    private static final long SWINGS_MS = 1500, RISES_MS = 700, AFTER_MS = 80;
    /** Mine without a story, three with something new, one seen. */
    private static final int LAMPS = 5;

    private final HomeScene scene;
    private final Lamps lamps;
    private final AuraAvatarView[] faces = new AuraAvatarView[LAMPS];
    private boolean rope = true;
    /** While it plays: how long it has, in ms. */
    private float at = Float.MAX_VALUE;
    @Nullable private ValueAnimator playing;

    public StoryLookView(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        float dp = getResources().getDisplayMetrics().density;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setBackgroundColor(ContextCompat.getColor(c, R.color.ink));
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 16 * dp);
            }
        });
        scene = new HomeScene(c);
        addView(scene);
        lamps = new Lamps(c);
        addView(lamps);
        for (int i = 1; i < LAMPS; i++) {
            faces[i] = new AuraAvatarView(c);
            faces[i].setAvatar(AvatarGallery.spec(i * 3));
            faces[i].setClickable(false);
            if (i == LAMPS - 1) faces[i].setAlpha(.58f);
            addView(faces[i]);
        }
    }

    void setRope(boolean on) {
        rope = on;
        place();
    }

    /** The rope is pushed and the lamps swing; or they rise out of the valley one after another, as when Home opens. */
    void play() {
        if (!Motion.enabled() || !isAttachedToWindow()) return;
        if (playing != null) playing.cancel();
        long ms = rope ? SWINGS_MS : RISES_MS + AFTER_MS * (LAMPS - 1);
        playing = ValueAnimator.ofFloat(0, ms).setDuration(ms);
        playing.setInterpolator(new LinearInterpolator());
        playing.addUpdateListener(v -> {
            at = v.getAnimatedFraction() == 1f ? Float.MAX_VALUE : (float) v.getAnimatedValue();
            place();
        });
        playing.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (playing != null) playing.cancel();
        at = Float.MAX_VALUE;
        super.onDetachedFromWindow();
    }

    // ── Where things are ─────────────────────────────────────────────────────

    private float unit() {
        return getWidth() / WIDE;
    }

    /** How far the lamps are turned now, in degrees. */
    private float turn() {
        return !rope || at > SWINGS_MS ? 0f : (float) (9 * Math.exp(-.0026 * at) * Math.sin(at * .0126));
    }

    /** Without the rope: how much of the way up this one is, 0 to 1. */
    private float up(int i) {
        if (rope || at == Float.MAX_VALUE) return 1f;
        return Motion.ARRIVE.getInterpolation(Math.max(0f, Math.min(1f, (at - AFTER_MS * i) / RISES_MS)));
    }

    /** Where the lamp hangs from. */
    private float wire(float x) {
        float q = x / WIDE;
        return rope ? WIRE + HANG * 4 * q * (1 - q) : WIRE - HIGHER;
    }

    private void place() {
        float u = unit(), turn = turn();
        double r = Math.toRadians(turn);
        for (int i = 1; i < LAMPS; i++) {
            float x = FIRST + APART * i, up = up(i);
            AuraAvatarView f = faces[i];
            f.setTranslationX((x - (float) Math.sin(r) * DOWN) * u - f.getWidth() / 2f);
            f.setTranslationY((wire(x) + (float) Math.cos(r) * DOWN + 70 * (1 - up)) * u - f.getHeight() / 2f);
            f.setRotation(turn);
            f.setScaleX(.6f + .4f * up);
            f.setScaleY(f.getScaleX());
            f.setAlpha(up * (i == LAMPS - 1 ? .58f : 1f));
        }
        lamps.invalidate();
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = Math.round(w * TALL / WIDE), face = Math.round(w * FACE / WIDE);
        setMeasuredDimension(w, h);
        int exact = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
        scene.measure(exact, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        lamps.measure(exact, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        for (int i = 1; i < LAMPS; i++) faces[i].measure(MeasureSpec.makeMeasureSpec(face, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(face, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        scene.layout(0, 0, scene.getMeasuredWidth(), scene.getMeasuredHeight());
        lamps.layout(0, 0, r - l, b - t);
        for (int i = 1; i < LAMPS; i++) faces[i].layout(0, 0, faces[i].getMeasuredWidth(), faces[i].getMeasuredHeight());
        place();
    }

    /** Behind the faces: the rope, the light and ring of each story, and under them the two tabs and a confession. */
    private final class Lamps extends View {

        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG),
                words = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wire = new Path();
        private final String everyone, following;
        private final int paper;

        Lamps(@NonNull Context c) {
            super(c);
            int light = scene.lampLight();
            glow.setShader(new RadialGradient(0, 0, 1, new int[]{light, light, light & 0xFFFFFF | (light >>> 24) / 4 << 24, light & 0xFFFFFF},
                    new float[]{0, .5f, .72f, 1}, Shader.TileMode.CLAMP));
            line.setStyle(Paint.Style.STROKE);
            words.setTypeface(ResourcesCompat.getFont(c, R.font.manrope_semibold));
            words.setTextSize(23);
            everyone = c.getString(R.string.scope_everyone);
            following = c.getString(R.string.scope_following);
            paper = ContextCompat.getColor(c, R.color.paper);
            wire.moveTo(-12, WIRE - 1.6f);
            wire.lineTo(0, WIRE);
            wire.quadTo(WIDE / 2, WIRE + 2 * HANG, WIDE, WIRE);
            wire.lineTo(WIDE + 12, WIRE - 1.6f);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float u = unit(), turn = turn(), less = rope ? 0 : SHORTER;
            c.scale(u, u);
            if (rope) {
                line.setColor(0xFF1A1118);
                line.setStrokeWidth(3.2f);
                c.drawPath(wire, line);
                line.setColor(0x99E9B07A);
                line.setStrokeWidth(1.4f);
                c.drawPath(wire, line);
            }
            for (int i = 0; i < LAMPS; i++) {
                float x = FIRST + APART * i, up = up(i);
                boolean lit = i > 0 && i < LAMPS - 1;
                int alpha = Math.round(255 * up);
                c.save();
                c.translate(x, wire(x) + 70 * (1 - up));
                c.rotate(turn);
                if (lit) {
                    c.save();
                    c.translate(0, DOWN);
                    c.scale(62, 62);
                    glow.setAlpha(alpha);
                    c.drawCircle(0, 0, 1, glow);
                    c.restore();
                }
                if (rope) {
                    fill.setColor(0xFF2A1820);
                    c.drawRect(-1.2f, 0, 1.2f, 12, fill);
                    c.drawRoundRect(-5.5f, 9, 5.5f, 19, 3, 3, fill);
                }
                fill.setColor(lit ? 0xFFE8A04C : i == 0 ? 0xA1181118 : 0xFF4A3B42);
                fill.setAlpha(fill.getAlpha() * alpha / 255);
                float r = ROUND * (.6f + .4f * up);
                c.drawCircle(0, DOWN, r, fill);
                if (i == 0) {
                    line.setColor(0xFFFFF4E4);
                    line.setAlpha(alpha);
                    line.setStrokeWidth(3f);
                    c.drawLine(-9, DOWN, 9, DOWN, line);
                    c.drawLine(0, DOWN - 9, 0, DOWN + 9, line);
                } else {
                    fill.setColor(0xFF1A1118);
                    fill.setAlpha(alpha);
                    c.drawCircle(0, DOWN, r - 2.6f, fill);
                }
                c.restore();
            }

            words.setColor(0xFFFFF8EE);
            c.drawText(everyone, 20, 256 - less, words);
            float x = 20 + words.measureText(everyone) + 18;
            words.setColor(0xFFB3A6AE);
            c.drawText(following, x, 256 - less, words);

            float top = 276 - less;
            fill.setColor(paper);
            c.drawRoundRect(12, top, WIDE - 12, TALL + 40, 20, 20, fill);
            fill.setColor(0x4D1B1A20);
            c.drawRoundRect(32, top + 26, 328, top + 34, 4, 4, fill);
            c.drawRoundRect(32, top + 48, 262, top + 56, 4, 4, fill);
        }
    }
}
