package in.mohammad.ramiz.confess.ui.voice;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;

/** What the microphone hears right now: the newest at the end, older ones move away and fade. */
public final class VoiceLive extends View {

    private static final int N = 40;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] last = new float[N];

    public VoiceLive(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(ContextCompat.getColor(c, R.color.dock_on));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void add(float level) {
        System.arraycopy(last, 1, last, 0, N - 1);
        last[N - 1] = level;
        invalidate();
    }

    void clear() {
        java.util.Arrays.fill(last, 0f);
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float dp = getResources().getDisplayMetrics().density, step = getWidth() / (float) N, mid = getHeight() / 2f;
        p.setStrokeWidth(Math.min(4 * dp, step * .5f));
        for (int i = 0; i < N; i++) {
            float up = 1.5f * dp + last[i] * (mid - 4 * dp);
            p.setAlpha(Math.round(255 * (.25f + .75f * i / N)));
            c.drawLine(step * (i + .5f), mid - up, step * (i + .5f), mid + up, p);
        }
    }
}
