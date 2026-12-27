package in.mohammad.ramiz.confess.ui.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.format.DateUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.model.Voice;
import in.mohammad.ramiz.confess.ui.components.PaperTone;

/** A voice on paper: play, its shape (what was heard already is in amber), and the time. A tap on the shape goes there. */
public final class VoiceStrip extends View {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG), time = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Drawable play, pause;
    @Nullable private String key;
    @Nullable private byte[] mine;
    private boolean asks;
    private float[] bars = new float[0];
    private int ms;

    public VoiceStrip(@NonNull Context c) {
        this(c, null);
    }

    public VoiceStrip(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = c.getResources().getDisplayMetrics().density;
        play = ContextCompat.getDrawable(c, R.drawable.ic_play).mutate();
        pause = ContextCompat.getDrawable(c, R.drawable.ic_pause).mutate();
        bar.setStrokeCap(Paint.Cap.ROUND);
        time.setTypeface(android.graphics.Typeface.create(ResourcesCompat.getFont(c, R.font.manrope), 600, false));
        time.setTextSize(13 * c.getResources().getDisplayMetrics().scaledDensity);
        time.setTextAlign(Paint.Align.RIGHT);
        time.setFontFeatureSettings("tnum");
        setClickable(true);
        setFocusable(true);
        VoicePlayer.watch(this);
    }

    /** Somebody's (or my own) confession. */
    public void show(@NonNull Post post) {
        Voice v = post.voice;
        if (v == null) return;
        key = post.postId;
        mine = null;
        asks = !post.isMine;
        shape(v.wave, v.ms);
    }

    /** What I just recorded; nobody has it yet. */
    public void show(@NonNull byte[] sound, @NonNull String wave, int ms) {
        key = VoicePlayer.MINE;
        mine = sound;
        asks = false;
        shape(wave, ms);
    }

    private void shape(@Nullable String wave, int ms) {
        this.ms = ms;
        int n = wave == null ? 0 : wave.length();
        bars = new float[n];
        for (int i = 0; i < n; i++) bars[i] = Math.max(0, Character.digit(wave.charAt(i), 32)) / 31f;
        setContentDescription(getContext().getString(R.string.voice_cd, DateUtils.formatElapsedTime(Math.round(ms / 1000f))));
        look();
    }

    /** Something changed in the player. */
    void look() {
        setStateDescription(getContext().getString(VoicePlayer.playing(key) ? R.string.voice_playing : R.string.voice_paused));
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), resolveSize(Math.round(56 * dp), h));
    }

    private float from() { return 56 * dp; }

    private float to() { return getWidth() - 48 * dp; }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        Context ctx = getContext();
        int ink = PaperTone.ink(ctx), paper = PaperTone.paper(ctx), amber = ContextCompat.getColor(ctx, R.color.amber_ink);
        float mid = getHeight() / 2f, r = 22 * dp;
        boolean on = VoicePlayer.playing(key), wait = VoicePlayer.loading(key), is = VoicePlayer.is(key);
        fill.setColor(ink);
        c.drawCircle(r, mid, r, fill);
        if (wait) {                                              // three quiet strokes until it's here
            bar.setColor(paper);
            bar.setStrokeWidth(3 * dp);
            float t = (android.os.SystemClock.uptimeMillis() % 900) / 900f;
            for (int i = 0; i < 3; i++) {
                float up = (4 + 4 * (float) Math.sin((t - i * .16f) * 2 * Math.PI)) * dp;
                c.drawLine(r + (i - 1) * 7 * dp, mid - up, r + (i - 1) * 7 * dp, mid + up, bar);
            }
        } else {
            Drawable d = on ? pause : play;
            int s = Math.round(10 * dp), x = Math.round(r + (on ? 0 : 1.2f * dp)), y = Math.round(mid);
            d.setTint(paper);
            d.setBounds(x - s, y - s, x + s, y + s);
            d.draw(c);
        }
        float done = VoicePlayer.at(key), left = from(), wide = to() - left;
        if (bars.length > 0 && wide > 0) {
            float step = wide / bars.length;
            bar.setStrokeWidth(Math.min(3 * dp, step * .58f));
            int still = ColorUtils.setAlphaComponent(ink, 0x47);
            for (int i = 0; i < bars.length; i++) {
                float x = left + step * (i + .5f), up = (2 + 15 * bars[i]) * dp;
                bar.setColor(is && (i + .5f) / bars.length <= done ? amber : still);
                c.drawLine(x, mid - up, x, mid + up, bar);
            }
        }
        time.setColor(PaperTone.meta(ctx));
        int shown = is && done > 0f ? Math.round(ms * done) : ms;
        c.drawText(DateUtils.formatElapsedTime(Math.round(shown / 1000f)).replaceFirst("^0(?=\\d:)", ""), getWidth(),
                mid - (time.ascent() + time.descent()) / 2f, time);
        if ((on || wait) && hasWindowFocus()) postInvalidateOnAnimation();
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) invalidate();
    }

    private float touched;

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent e) {
        if (!isEnabled()) return false;
        touched = e.getX();
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        if (key == null) return true;
        if (VoicePlayer.is(key) && !VoicePlayer.loading(key) && touched > from() && touched < to()) {
            Haptics.tick(getContext());
            VoicePlayer.seek(key, (touched - from()) / (to() - from()));
        } else {
            Haptics.click(getContext());
            String one = key;
            byte[] sound = mine;
            if (asks) VoiceRules.beforeListening(getContext(), () -> VoicePlayer.toggle(getContext(), one, sound));
            else VoicePlayer.toggle(getContext(), one, sound);
        }
        touched = 0f;                                            // TalkBack's click has no place: it's play and pause
        return true;
    }
}
