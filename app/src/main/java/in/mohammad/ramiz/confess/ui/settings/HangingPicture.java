package in.mohammad.ramiz.confess.ui.settings;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * My picture on the wall of the room, seen from close by: it hangs from a nail by a cord, has my face on its front and
 * a side only I see on its back. It sways when it's touched, and turns over.
 *
 * It's measured in the room's own units (200 wide, 212 high, the nail at 100, 8). Where it is and how big is up to the
 * page: this view as a whole is moved and made smaller there, and only turns inside itself.
 */
final class HangingPicture extends FrameLayout {

    static final float WIDE = 200, TALL = 212;
    /** The nail, and the middle of the frame. */
    static final float NAIL_X = 100, NAIL_Y = 8, MIDDLE = 110;
    private static final float FRAME = 168, LEFT = 16, TOP = 26, FACE = 118, PENCIL = 44, OUT = 9;

    private static final long FADE_MS = 340, TURN_MS = 720, SWAY_MS = 1500;
    /** A new face is waited for this long, then shown as far as it is. */
    private static final long WAIT_MS = 500;
    private static final Interpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);

    private final FrameLayout hung, board, front;
    private final View cord, back;
    private final AuraAvatarView face, next;
    private final ImageView pencil;
    private float u = 1;
    private boolean turned;
    @Nullable private ValueAnimator swaying, turning, fading;
    @Nullable private Runnable waiting;

    HangingPicture(@NonNull Context c) {
        super(c);
        setClipChildren(false);
        hung = new FrameLayout(c);
        hung.setClipChildren(false);
        addView(hung, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        cord = new Cord(c);
        hung.addView(cord);
        board = new FrameLayout(c);
        board.setClipChildren(false);
        board.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, Math.round(FRAME * u), Math.round(FRAME * u), 10 * u);
            }
        });
        board.setOutlineAmbientShadowColor(0xFF000000);
        board.setOutlineSpotShadowColor(0xFF000000);
        board.setContentDescription(c.getString(R.string.room_pic_turn));
        hung.addView(board);

        back = new Back(c);
        back.setScaleX(-1f);                                       // seen from behind
        back.setVisibility(INVISIBLE);
        board.addView(back);
        front = new FrameLayout(c);
        board.addView(front, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        front.addView(new Frame(c), new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        face = new AuraAvatarView(c);
        face.setSmoothUpdates(true);
        face.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        front.addView(face);
        next = new AuraAvatarView(c);
        next.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        next.setAlpha(0f);
        front.addView(next);
        pencil = new ImageView(c);
        pencil.setImageDrawable(ContextCompat.getDrawable(c, R.drawable.ic_pencil));
        pencil.setColorFilter(0xFFFFF6EA);
        pencil.setContentDescription(c.getString(R.string.room_pic_change));
        GradientDrawable edge = new GradientDrawable(), disc = new GradientDrawable();
        float dp = getResources().getDisplayMetrics().density;
        edge.setShape(GradientDrawable.OVAL);
        edge.setColor(0xFF17121A);
        disc.setShape(GradientDrawable.OVAL);
        disc.setColor(0xFF26232E);
        disc.setStroke(Math.max(1, Math.round(dp)), 0x1FFFFFFF);
        LayerDrawable round = new LayerDrawable(new Drawable[]{edge, disc});
        int in = Math.round(3 * dp);
        round.setLayerInset(1, in, in, in, in);
        pencil.setBackground(round);
        front.addView(pencil);
    }

    /** What the pencil and a tap on the picture do. */
    void on(@NonNull Runnable change, @NonNull Runnable turn) {
        pencil.setOnClickListener(v -> change.run());
        board.setOnClickListener(v -> turn.run());
    }

    /** The one that travels to the avatar studio and back. */
    @NonNull
    View face() {
        return face;
    }

    /** One unit of the room, in pixels. */
    void fit(float unit) {
        if (u == unit && getLayoutParams().width == Math.round(WIDE * unit)) return;
        u = unit;
        getLayoutParams().width = Math.round(WIDE * u);
        getLayoutParams().height = Math.round(TALL * u);
        setPivotX(NAIL_X * u);
        setPivotY(MIDDLE * u);
        hung.setPivotX(NAIL_X * u);
        hung.setPivotY(NAIL_Y * u);
        box(cord, 0, 0, WIDE, 60);
        // Three more all around the pencil: its dark edge
        float all = FRAME + OUT + 3;
        box(board, LEFT, TOP, all, all);
        board.setPivotX(FRAME * u / 2f);
        board.setPivotY(FRAME * u / 2f);
        board.setCameraDistance(900 * u);
        board.setElevation(14 * u);
        box(back, 0, 0, FRAME, FRAME);
        box(face, 25, 25, FACE, FACE);
        box(next, 25, 25, FACE, FACE);
        box(pencil, FRAME + OUT - PENCIL - 3, FRAME + OUT - PENCIL - 3, PENCIL + 6, PENCIL + 6);
        int pad = Math.round(15 * u);
        pencil.setPadding(pad, pad, pad, pad);
        requestLayout();
    }

    private void box(@NonNull View v, float x, float y, float w, float h) {
        LayoutParams lp = new LayoutParams(Math.round(w * u), Math.round(h * u));
        lp.gravity = android.view.Gravity.LEFT | android.view.Gravity.TOP;
        lp.leftMargin = Math.round(x * u);
        lp.topMargin = Math.round(y * u);
        v.setLayoutParams(lp);
    }

    /** Super dark: less light falls on it. */
    void setDark(boolean on) {
        GradientDrawable shade = null;
        if (on) {
            shade = new GradientDrawable();
            shade.setColor(0x47000000);
            shade.setCornerRadius(10 * getResources().getDisplayMetrics().density);
        }
        front.getChildAt(0).setForeground(shade);
        back.setForeground(shade);
        face.setForeground(null);
    }

    // ── My face ──────────────────────────────────────────────────────────────

    /** Another face comes into the frame. The picture sways, as if it had been touched. */
    void show(@Nullable String avatar, boolean animate) {
        if (waiting != null) removeCallbacks(waiting);
        waiting = null;
        if (fading != null) fading.end();
        if (!animate || !Motion.enabled() || avatar == null || !isLaidOut()) {
            face.setAvatar(avatar);
            next.setAlpha(0f);
            return;
        }
        next.setAvatar(avatar);
        long from = android.os.SystemClock.uptimeMillis();
        waiting = new Runnable() {
            @Override public void run() {
                if (!next.ready() && android.os.SystemClock.uptimeMillis() - from < WAIT_MS) {
                    postOnAnimation(this);
                    return;
                }
                waiting = null;
                fade(avatar);
            }
        };
        waiting.run();
        sway(6);
    }

    private void fade(@NonNull String avatar) {
        ValueAnimator f = fading = ValueAnimator.ofFloat(0f, 1f);
        f.setDuration(FADE_MS);
        f.addUpdateListener(v -> next.setAlpha((float) v.getAnimatedValue()));
        f.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator a) {
                fading = null;
                face.setAvatar(avatar);                            // it's made already, so it's there at once
                next.setAlpha(0f);
            }
        });
        f.start();
    }

    // ── Moving ───────────────────────────────────────────────────────────────

    /** Touched: it swings on its nail, {@code degrees} at first, and comes to rest. */
    void sway(float degrees) {
        if (!Motion.enabled() || !isAttachedToWindow()) return;
        float now = hung.getRotation(), push = degrees * 1.35f;
        if (swaying != null) swaying.cancel();
        ValueAnimator s = swaying = ValueAnimator.ofFloat(0f, SWAY_MS / 1000f);
        s.setDuration(SWAY_MS);
        s.setInterpolator(new LinearInterpolator());
        s.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue();
            double less = Math.exp(-3.2 * t) * Math.min(1, (SWAY_MS / 1000f - t) / .25f);
            hung.setRotation((float) (less * (now * Math.cos(11 * t) + push * Math.sin(11 * t))));
        });
        s.start();
    }

    boolean turned() {
        return turned;
    }

    /** Over to its other side. */
    void turn(boolean toBack, boolean animate) {
        turned = toBack;
        if (turning != null) turning.cancel();
        float from = board.getRotationY(), to = toBack ? 180 : 0;
        if (!animate || !Motion.enabled() || from == to) {
            at(to);
            return;
        }
        ValueAnimator t = turning = ValueAnimator.ofFloat(from, to);
        t.setDuration(TURN_MS);
        t.setInterpolator(MOVE);
        t.addUpdateListener(v -> at((float) v.getAnimatedValue()));
        t.start();
        postDelayed(() -> {
            if (turned == toBack) sway(2.6f);
        }, 380);
    }

    private void at(float degrees) {
        board.setRotationY(degrees);
        boolean behind = degrees > 90;
        front.setVisibility(behind ? INVISIBLE : VISIBLE);
        back.setVisibility(behind ? VISIBLE : INVISIBLE);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (waiting != null) removeCallbacks(waiting);
        waiting = null;
        for (ValueAnimator a : new ValueAnimator[]{swaying, turning, fading}) if (a != null) a.end();
        super.onDetachedFromWindow();
    }

    // ── Drawing ──────────────────────────────────────────────────────────────

    /** A line at {@code degrees} the way designs count them: 0 = up, clockwise; over a square of {@code size}. */
    @NonNull
    private static Shader slope(float size, double degrees, int[] colors, float[] stops) {
        double a = Math.toRadians(degrees), dx = Math.sin(a), dy = -Math.cos(a);
        double half = size * (Math.abs(dx) + Math.abs(dy)) / 2, m = size / 2;
        return new LinearGradient((float) (m - dx * half), (float) (m - dy * half), (float) (m + dx * half), (float) (m + dy * half), colors, stops,
                Shader.TileMode.CLAMP);
    }

    private final class Cord extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        Cord(@NonNull Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            path.moveTo(52, 30);
            path.lineTo(100, 9);
            path.lineTo(148, 30);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.scale(u, u);
            line.setColor(0xFF1A1114);
            line.setStrokeWidth(2.6f);
            c.drawPath(path, line);
            c.translate(0, -.5f);
            line.setColor(0xFFB98A5A);
            line.setStrokeWidth(1.2f);
            c.drawPath(path, line);
            c.translate(0, .5f);
            fill.setColor(0xFFC98842);
            c.drawCircle(100, 8, 4.5f, fill);
            fill.setColor(0xFFFFE2AE);
            c.drawCircle(98.8f, 6.8f, 1.6f, fill);
        }
    }

    /** Wood around paper, and a round place for the face. */
    private final class Frame extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Shader wood = slope(FRAME, 135, new int[]{0xFFE3AA66, 0xFFB87840, 0xFF8A5430, 0xFF6A3E26}, new float[]{0, .3f, .62f, 1}),
                paper = slope(FRAME, 160, new int[]{0xFFF4EDE1, 0xFFDCD1BF}, null),
                under = new LinearGradient(0, 11, 0, 17, 0x663C1E0A, 0x003C1E0A, Shader.TileMode.CLAMP),
                edge = new LinearGradient(0, 0, 0, FRAME, new int[]{0x8CFFE8BE, 0x00FFE8BE, 0x00281208, 0x80281208}, new float[]{0, .04f, .96f, 1},
                        Shader.TileMode.CLAMP);

        Frame(@NonNull Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.scale(u, u);
            paint.setShader(wood);
            c.drawRoundRect(0, 0, FRAME, FRAME, 10, 10, paint);
            line.setShader(edge);
            line.setStrokeWidth(1.5f);
            c.drawRoundRect(.75f, .75f, FRAME - .75f, FRAME - .75f, 9.3f, 9.3f, line);
            paint.setShader(paper);
            c.drawRoundRect(11, 11, FRAME - 11, FRAME - 11, 4, 4, paint);
            paint.setShader(under);
            c.drawRoundRect(11, 11, FRAME - 11, 17, 4, 4, paint);
            line.setShader(null);
            line.setStrokeWidth(1);
            line.setColor(0x803C1E0A);
            c.drawRoundRect(10.5f, 10.5f, FRAME - 10.5f, FRAME - 10.5f, 4.5f, 4.5f, line);
            line.setColor(0xFFFFFFFF);
            c.drawCircle(FRAME / 2, FRAME / 2 + 1, FACE / 2, line);
            line.setColor(0x663C1E0A);
            c.drawCircle(FRAME / 2, FRAME / 2, FACE / 2 + .5f, line);
        }
    }

    /** Brown board, held by two strips of tape, and my handwriting. */
    private final class Back extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint pen = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Shader board = slope(FRAME, 160, new int[]{0xFFA87C52, 0xFF8A6040}, null);
        private final StaticLayout words;
        @Nullable private final Drawable lock;

        Back(@NonNull Context c) {
            super(c);
            line.setColor(0x1F3C2412);
            line.setStrokeWidth(1);
            pen.setColor(0xFF3A2212);
            pen.setTextSize(23);
            Typeface hand = ResourcesCompat.getFont(c, R.font.caveat_regular);
            pen.setTypeface(hand == null ? null : Typeface.create(hand, Typeface.BOLD));
            String t = c.getString(R.string.room_pic_side);
            words = StaticLayout.Builder.obtain(t, 0, t.length(), pen, 146).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0, .86f)
                    .setIncludePad(false).build();
            Drawable d = ContextCompat.getDrawable(c, R.drawable.ic_lock);
            lock = d == null ? null : d.mutate();
            if (lock != null) lock.setTint(0xFF3A2212);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            c.scale(u, u);
            paint.setShader(board);
            c.drawRoundRect(0, 0, FRAME, FRAME, 10, 10, paint);
            for (float x = 5; x < FRAME; x += 5) c.drawLine(x, x < 10 ? 6 : 0, Math.max(0, x - 6), FRAME - (x < 14 ? 8 : 0), line);
            paint.setShader(null);
            paint.setColor(0x80ECDCBA);
            for (int i = 0; i < 2; i++) {
                float x = i == 0 ? 19 : FRAME - 19;
                c.save();
                c.rotate(i == 0 ? -38 : 38, x, 17.5f);
                c.drawRect(x - 25, 9, x + 25, 26, paint);
                c.restore();
            }
            if (lock != null) {
                lock.setBounds(69, 40, 99, 70);
                lock.draw(c);
            }
            c.save();
            c.translate(11, FRAME - 22 - words.getHeight());
            c.rotate(-2, 73, words.getHeight() / 2f);
            words.draw(c);
            c.restore();
        }
    }
}
