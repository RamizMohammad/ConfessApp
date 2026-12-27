package in.mohammad.ramiz.confess.ui.journey;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;

import in.mohammad.ramiz.confess.R;

/** The Journey's four weeks as four bars, filled up to yesterday, with a small light on today. Draws once. */
public class JourneyBar extends View {

    private static final int WEEKS = 4, DAYS = 7;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int past, now;
    private int day = 1;
    private boolean finished;

    public JourneyBar(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        int amber = ContextCompat.getColor(c, R.color.amber);
        past = ColorUtils.blendARGB(amber, Color.BLACK, .13f);
        now = ColorUtils.blendARGB(amber, 0xFFFFF1D0, .5f);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void set(int day, boolean finished) {
        this.day = Math.max(1, day);
        this.finished = finished;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        float gap = 8 * dp, h = 6 * dp, w = (getWidth() - gap * (WEEKS - 1)) / WEEKS, y = (getHeight() - h) / 2f;
        float done = finished ? WEEKS * DAYS : Math.min(day - 1, WEEKS * DAYS);
        for (int i = 0; i < WEEKS; i++) {
            float x = i * (w + gap), part = Math.max(0f, Math.min(1f, (done - i * DAYS) / DAYS));
            fill.setColor(0x1FFFFFFF);
            c.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, fill);
            if (part == 0f) continue;
            fill.setColor(past);
            c.drawRoundRect(x, y, x + Math.max(h, w * part), y + h, h / 2, h / 2, fill);
        }
        if (finished || day > WEEKS * DAYS) return;
        int week = (day - 1) / DAYS;
        float x = week * (w + gap) + (((day - 1) % DAYS) + .5f) * w / DAYS, my = getHeight() / 2f;
        fill.setColor(ColorUtils.setAlphaComponent(now, 0x33));
        c.drawRoundRect(x - 5 * dp, my - 8 * dp, x + 5 * dp, my + 8 * dp, 5 * dp, 5 * dp, fill);
        fill.setColor(now);
        c.drawRoundRect(x - 2.5f * dp, my - 6.5f * dp, x + 2.5f * dp, my + 6.5f * dp, 2.5f * dp, 2.5f * dp, fill);
    }
}
