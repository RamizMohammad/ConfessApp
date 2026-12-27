package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.snackbar.Snackbar;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.ui.theme.Recolor;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * A short message at the bottom of a page: a floating pill that eases up, with a small picture that
 * says what kind it is before the words are read. It's Material's Snackbar underneath, so
 * setAnchorView, setAction and show work as usual.
 *
 *   {@link #ok}   it worked (amber tick)      {@link #bad}  it didn't (brick alert)
 *   {@link #tell} only something to know      {@link #undo} gone, with a ring counting down the time to take it back
 */
public final class Note {

    private static final int UNDO_MS = 5000;

    private Note() { }

    @NonNull
    public static Snackbar ok(@NonNull View host, @NonNull CharSequence text, int ms) {
        return make(host, text, ms, picture(host.getContext(), R.drawable.ic_check, R.color.amber));
    }

    @NonNull
    public static Snackbar ok(@NonNull View host, @StringRes int text, int ms) {
        return ok(host, host.getResources().getText(text), ms);
    }

    @NonNull
    public static Snackbar bad(@NonNull View host, @NonNull CharSequence text, int ms) {
        return make(host, text, ms, picture(host.getContext(), R.drawable.ic_alert, R.color.brick_text));
    }

    @NonNull
    public static Snackbar bad(@NonNull View host, @StringRes int text, int ms) {
        return bad(host, host.getResources().getText(text), ms);
    }

    @NonNull
    public static Snackbar tell(@NonNull View host, @NonNull CharSequence text, int ms) {
        return make(host, text, ms, null);
    }

    @NonNull
    public static Snackbar tell(@NonNull View host, @StringRes int text, int ms) {
        return tell(host, host.getResources().getText(text), ms);
    }

    /** "Draft deleted", a ring that runs down, and the way back. */
    @NonNull
    public static Snackbar undo(@NonNull View host, @StringRes int text, @StringRes int back, @NonNull Runnable takeBack) {
        return undo(host, text, back, UNDO_MS, takeBack);
    }

    /** The same with another time for it. */
    @NonNull
    public static Snackbar undo(@NonNull View host, @StringRes int text, @StringRes int back, int ms, @NonNull Runnable takeBack) {
        Snackbar bar = make(host, host.getResources().getText(text), ms, new Ring(host.getContext(), ms));
        bar.setAction(back, v -> takeBack.run());
        return bar;
    }

    @NonNull
    private static Snackbar make(@NonNull View host, @NonNull CharSequence text, int ms, @Nullable Drawable picture) {
        Snackbar bar = Snackbar.make(host, text, ms);
        View v = bar.getView();
        v.setBackgroundTintList(null);
        v.setBackground(ContextCompat.getDrawable(v.getContext(), R.drawable.bg_note));
        if (ThemeTokens.recolouring()) Recolor.view(v);
        float dp = v.getResources().getDisplayMetrics().density;
        v.setElevation(8 * dp);
        v.setMinimumHeight(Math.round(52 * dp));
        TextView words = v.findViewById(com.google.android.material.R.id.snackbar_text);
        if (words != null && picture != null) {
            int s = Math.round(21 * dp);
            picture.setBounds(0, 0, s, s);
            words.setCompoundDrawablesRelative(picture, null, null, null);
            words.setCompoundDrawablePadding(Math.round(12 * dp));
        }
        if (Motion.enabled()) {
            v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(@NonNull View x) {
                    x.setTranslationY(24 * dp);
                    x.animate().translationY(0f).setDuration(320).setInterpolator(Motion.ARRIVE).start();
                }
                @Override public void onViewDetachedFromWindow(@NonNull View x) { }
            });
        }
        return bar;
    }

    @Nullable
    private static Drawable picture(@NonNull Context ctx, @DrawableRes int icon, @ColorRes int color) {
        Drawable d = ContextCompat.getDrawable(ctx, icon);
        if (d == null) return null;
        d = d.mutate();
        d.setTint(ContextCompat.getColor(ctx, color));
        return d;
    }

    /** A ring that runs down in this time, from when it's first seen. */
    @NonNull
    public static Drawable ring(@NonNull Context ctx, int ms) {
        return new Ring(ctx, ms);
    }

    /** The time left to take it back, as a ring running down. */
    private static final class Ring extends Drawable {
        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), left = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int ms;
        private long from;

        Ring(@NonNull Context ctx, int ms) {
            this.ms = ms;
            float w = 2.4f * ctx.getResources().getDisplayMetrics().density;
            back.setStyle(Paint.Style.STROKE);
            back.setStrokeWidth(w);
            back.setColor(0x29FFFFFF);
            left.setStyle(Paint.Style.STROKE);
            left.setStrokeWidth(w);
            left.setStrokeCap(Paint.Cap.ROUND);
            left.setColor(ContextCompat.getColor(ctx, R.color.amber));
        }

        @Override
        public void draw(@NonNull Canvas c) {
            long now = SystemClock.uptimeMillis();
            if (from == 0) from = now;
            float gone = Math.min(1f, (now - from) / (float) ms);
            float in = left.getStrokeWidth() / 2f + 1f;
            float l = getBounds().left + in, t = getBounds().top + in, r = getBounds().right - in, b = getBounds().bottom - in;
            c.drawOval(l, t, r, b, back);
            if (gone < 1f) {
                c.drawArc(l, t, r, b, -90f, 360f * (1f - gone), false, left);
                invalidateSelf();
            }
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(@Nullable ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
