package in.mohammad.ramiz.confess.ui.stories.editor;

import android.content.Context;
import android.graphics.Color;
import android.graphics.SweepGradient;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.OvalShape;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;

/**
 * The editor's colour row, Instagram-style: white-ringed dots (the picked one larger), led by a rainbow
 * dot that opens a hue bar for any colour.
 */
public class ColorStrip extends LinearLayout {

    public interface Listener {
        void onColor(@NonNull String hex);
    }

    private final LinearLayout dots;
    private final HueBar hue;
    @Nullable private Listener listener;
    @Nullable private String selected;

    public ColorStrip(@NonNull Context c) {
        this(c, null);
    }

    public ColorStrip(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setOrientation(VERTICAL);
        hue = new HueBar(c, (hex, done) -> pick(hex, false));
        hue.setVisibility(GONE);
        LayoutParams hl = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        hl.bottomMargin = Sheets.dp(c, 10);
        addView(hue, hl);

        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        dots = new LinearLayout(c);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        int p = Sheets.dp(c, 4);
        dots.setPadding(p, p, p, p);
        scroll.addView(dots);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Rainbow: any colour
        View rainbow = new View(c);
        ShapeDrawable sd = new ShapeDrawable(new OvalShape());
        int s = Sheets.dp(c, 28);
        int[] cols = new int[13];
        for (int i = 0; i < cols.length; i++) cols[i] = StoryPalette.fromHue(i * 30f);
        sd.getPaint().setShader(new SweepGradient(s / 2f, s / 2f, cols, null));
        sd.setIntrinsicWidth(s);
        sd.setIntrinsicHeight(s);
        rainbow.setBackground(sd);
        rainbow.setContentDescription("Any colour");
        rainbow.setOnClickListener(v -> hue.setVisibility(hue.getVisibility() == VISIBLE ? GONE : VISIBLE));
        dots.addView(rainbow, dotParams(c, s));

        for (String hex : StoryPalette.SWATCHES) {
            View dot = new View(c);
            dot.setTag(hex);
            dot.setContentDescription(hex);
            dot.setOnClickListener(v -> pick(hex, true));
            dots.addView(dot, dotParams(c, s));
        }
        render();
    }

    private static LayoutParams dotParams(@NonNull Context c, int s) {
        LayoutParams lp = new LayoutParams(s, s);
        lp.setMarginEnd(Sheets.dp(c, 10));
        return lp;
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    public void setSelected(@Nullable String hex) {
        selected = hex;
        render();
    }

    private void pick(@NonNull String hex, boolean fromDot) {
        selected = hex;
        if (fromDot) hue.setVisibility(GONE);
        render();
        if (listener != null) listener.onColor(hex);
    }

    private void render() {
        Context c = getContext();
        for (int i = 1; i < dots.getChildCount(); i++) {
            View dot = dots.getChildAt(i);
            String hex = String.valueOf(dot.getTag());
            boolean on = hex.equalsIgnoreCase(selected);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(StoryPalette.parse(hex, Color.WHITE));
            g.setStroke(Sheets.dp(c, on ? 3 : 2), Color.WHITE);
            dot.setBackground(g);
            dot.setElevation(Sheets.dp(c, 2));
            dot.setScaleX(on ? 1.18f : 1f);
            dot.setScaleY(on ? 1.18f : 1f);
        }
    }
}
