package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;

import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.data.model.Author;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.AvatarRenderer;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.components.Conmoji;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * My close friends' photos on a string of small green lights, under my own picture: four at most, the rest are in the
 * list. A photo is clipped on when somebody is added and slips off when they're taken off. The lights breathe only while
 * one stands in front of them.
 *
 * It's as big as it is from close by ({@link #CLOSE}) and only made smaller; {@link RoomView} moves it.
 */
final class FriendString extends FrameLayout {

    /** Where it is in the room's drawing, and how close one comes to it. */
    static final float LEFT = 200, TOP = 144, WIDE = 66, TALL = 32, CLOSE = 5.4f;
    private static final int MOST = 4;
    private static final float[] HANGS = {211, 225.2f, 239.4f, 253.6f}, TILT = {-3, 2, -1.5f, 3}, LIGHTS = {204.6f, 218.1f, 232.3f, 246.5f, 261.4f};
    private static final long BREATH_MS = 3400, REST_MS = 30_000, OFF_MS = 220, ON_MS = 500;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader glow = new RadialGradient(0, 0, 1, 0xBF86C296, 0x0086C296, Shader.TileMode.CLAMP);
    private final Path wire = new Path();
    private final Photo[] photos = new Photo[MOST];
    private final String[] who = new String[MOST];
    private float v = 1, breath, dark;
    private boolean near, nobody;
    @Nullable private ValueAnimator loop;
    private final Runnable rest = this::still;

    FriendString(@NonNull Context c) {
        super(c);
        setWillNotDraw(false);
        setClipChildren(false);
        line.setStyle(Paint.Style.STROKE);
        line.setColor(0xFF120E14);
        line.setStrokeWidth(.9f);
        wire.moveTo(204, 150);
        wire.quadTo(233, 160.8f, 262, 150);
        for (int i = 0; i < MOST; i++) {
            photos[i] = new Photo(c, TILT[i]);
            photos[i].setVisibility(INVISIBLE);
            addView(photos[i]);
        }
    }

    /** How low the string hangs there. */
    private static float sag(float x) {
        float q = (x - 204) / 58;
        return 150 + 4 * 5.4f * q * (1 - q);
    }

    /** One unit of the room from close by, in pixels. */
    void fit(float unit) {
        boolean other = v != unit;
        v = unit;
        for (int i = 0; i < MOST; i++) {
            photos[i].fit(HANGS[i] - 6.1f - LEFT, sag(HANGS[i]) + 1.4f - TOP);
            if (other && who[i] != null) photos[i].show(photos[i].shows);      // made for another size
        }
        invalidate();
    }

    /** My close friends now. Who hangs here already stays, in the same place; the next on the list fill what's free. */
    void set(@NonNull List<Author> friends, boolean animate) {
        boolean moves = animate && Motion.enabled();
        for (int i = 0; i < MOST; i++) {
            if (who[i] == null) continue;
            boolean stays = false;
            for (Author a : friends) if (name(a).equals(who[i])) stays = true;
            if (stays) continue;
            who[i] = null;
            photos[i].off(moves);
        }
        int come = 0;
        for (int f = 0; f < friends.size(); f++) {
            String name = name(friends.get(f));
            int free = -1;
            boolean hangs = false;
            for (int i = MOST - 1; i >= 0; i--) {
                if (who[i] == null) free = i;
                else if (who[i].equals(name)) hangs = true;
            }
            if (free < 0) break;
            if (hangs) continue;
            who[free] = name;
            photos[free].on(friends.get(f).avatar, moves, 90L * come++);
        }
        nobody = friends.isEmpty();
        invalidate();
    }

    @NonNull
    private static String name(@NonNull Author a) {
        return a.alias == null ? "" : a.alias.toLowerCase(Locale.ROOT);
    }

    void setDark(float much) {
        dark = much;
        for (Photo p : photos) p.shade(much);
        invalidate();
    }

    /** One stands in front of it, or has walked away. */
    void setNear(boolean on) {
        near = on;
        if (on) wake();
        else still();
    }

    private void wake() {
        removeCallbacks(rest);
        if (!near || !Motion.enabled() || !isAttachedToWindow() || !hasWindowFocus() || !isShown()) return;
        postDelayed(rest, REST_MS);
        if (loop != null) return;
        loop = ValueAnimator.ofFloat(0f, 1f);
        loop.setDuration(BREATH_MS);
        loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.setInterpolator(new LinearInterpolator());
        loop.addUpdateListener(a -> {
            breath = (float) a.getAnimatedValue();
            invalidate();
        });
        loop.start();
    }

    private void still() {
        removeCallbacks(rest);
        if (loop != null) loop.cancel();
        loop = null;
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) wake(); else still();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) wake(); else still();
    }

    @Override
    protected void onDetachedFromWindow() {
        still();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        c.save();
        c.scale(v, v);
        c.translate(-LEFT, -TOP);
        c.drawPath(wire, line);
        for (int i = 0; i < LIGHTS.length; i++) {
            float light = .81f + .19f * (float) Math.cos(2 * Math.PI * (breath - i * .11f));
            if (loop == null) light = 1;
            if (nobody) light = .3f;
            light *= 1f - .5f * dark;
            float x = LIGHTS[i], y = sag(x) + 2;
            c.save();
            c.translate(x, y);
            c.scale(4.6f, 4.6f);
            fill.setColor(0xFF000000);
            fill.setShader(glow);
            fill.setAlpha(Math.round(255 * light));
            c.drawCircle(0, 0, 1, fill);
            c.restore();
            fill.setShader(null);
            fill.setColor(0xFFC9F2D2);
            fill.setAlpha(Math.round(255 * light));
            c.drawCircle(x, y - .3f, 1.05f, fill);
        }
        fill.setColor(0xFFC9A27A);
        for (int i = 0; i < MOST; i++) {
            if (who[i] == null) continue;
            float x = HANGS[i], y = sag(x);
            c.drawRoundRect(x - .7f, y - .9f, x + .7f, y + 2.4f, .4f, .4f, fill);
        }
        c.restore();
    }

    /** One photo with its white edge. */
    private final class Photo extends FrameLayout {

        private final float tilt;
        private final ImageView picture;
        private final AuraAvatarView aura;
        private final GradientDrawable edge = new GradientDrawable();
        /** Who it shows, and that as it's drawn. */
        @Nullable private String shows, wanted;
        @Nullable private Runnable coming;

        Photo(@NonNull Context c, float tilt) {
            super(c);
            this.tilt = tilt;
            edge.setColor(0xFFF1EADD);
            setBackground(edge);
            picture = new ImageView(c);
            picture.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.setBackgroundColor(0xFFCFC5B4);
            addView(picture);
            aura = new AuraAvatarView(c);
            addView(aura);
        }

        void fit(float x, float y) {
            LayoutParams lp = new LayoutParams(Math.round(12.2f * v), Math.round(14 * v), Gravity.LEFT | Gravity.TOP);
            lp.leftMargin = Math.round(x * v);
            lp.topMargin = Math.round(y * v);
            setLayoutParams(lp);
            for (View p : new View[]{picture, aura}) {
                LayoutParams in = new LayoutParams(Math.round(10 * v), Math.round(10 * v), Gravity.LEFT | Gravity.TOP);
                in.leftMargin = in.topMargin = Math.round(1.1f * v);
                p.setLayoutParams(in);
            }
            edge.setCornerRadius(.7f * v);
            setElevation(v);
            setPivotX(6.1f * v);
            setPivotY(0);
        }

        /** Super dark: less light falls on it. */
        void shade(float much) {
            setForeground(much <= 0f ? null : new ColorDrawable(Color.argb(Math.round(115 * much), 0, 0, 0)));
        }

        void on(@Nullable String avatar, boolean animate, long after) {
            if (coming != null) removeCallbacks(coming);
            boolean slips = getVisibility() == VISIBLE;            // another photo is just on its way off this place
            if (!animate) {
                animate().cancel();
                show(avatar);
                setVisibility(VISIBLE);
                place(0, tilt, 1);
                return;
            }
            coming = () -> {
                coming = null;
                animate().cancel();
                show(avatar);
                setVisibility(VISIBLE);
                place(5 * v, tilt + 14, 0);
                animate().translationY(0).rotation(tilt).alpha(1).setDuration(ON_MS).setInterpolator(Motion.SPRING).withEndAction(null).start();
            };
            postDelayed(coming, after + (slips ? OFF_MS : 0));
        }

        void off(boolean animate) {
            if (coming != null) removeCallbacks(coming);
            coming = null;
            animate().cancel();
            if (!animate) {
                setVisibility(INVISIBLE);
                return;
            }
            animate().translationY(5 * v).rotation(tilt + 14).alpha(0).setDuration(OFF_MS).setInterpolator(Motion.LEAVE).withEndAction(() -> setVisibility(INVISIBLE)).start();
        }

        private void place(float down, float turned, float alpha) {
            setTranslationY(down);
            setRotation(turned);
            setAlpha(alpha);
        }

        private void show(@Nullable String avatar) {
            String a = Conmoji.isSpec(avatar) ? Conmoji.parse(avatar).toAvatar().encode() : avatar;
            shows = avatar;
            wanted = a;
            boolean made = AvatarSpec.isSpec(a), photo = a != null && a.startsWith("https://");
            aura.setVisibility(made || photo ? GONE : VISIBLE);
            picture.setImageDrawable(null);
            if (made) {
                AvatarSpec spec = AvatarSpec.parse(a);
                int px = Math.max(1, Math.round(10 * v));
                AvatarRenderer.load(spec, px, () -> {
                    if (!a.equals(wanted)) return;
                    Bitmap b = AvatarRenderer.bitmap(spec, px);
                    picture.setImageBitmap(b);
                }, AvatarRenderer.ALL);
            } else if (photo) {
                try {
                    Glide.with(this).load(a.trim() + (a.contains("?") ? "&" : "?") + "variant=thumb").into(picture);
                } catch (IllegalArgumentException ignored) {
                    // The screen is gone
                }
            } else {
                aura.setAvatar(a);
            }
        }
    }
}
