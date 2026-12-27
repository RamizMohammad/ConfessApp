package in.mohammad.ramiz.confess.ui.dm;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.ui.feed.Reactions;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * A message held down: the page darkens, the words lift, five reactions come up over them and the
 * choices under them. It lies in the chat's own window, so it's as private as the chat itself
 * (FLAG_SECURE). Closing puts the words back where they are by then.
 */
public final class MessageLift {

    private static final long UP_MS = 340, BACK_MS = 260;

    private final Context ctx;
    private final FrameLayout page;
    /** Everything behind it: not for a screen reader while this is open. */
    private final View behind;
    private final View words;
    private final boolean mine;
    private final float dp;
    private final int top, bottom;

    private final FrameLayout stage;
    private final View shade, copy;
    private final LinearLayout hearts, menu;
    private final List<View> faces = new ArrayList<>();
    @Nullable private Runnable onClosed;
    private float fromY;
    private boolean closing, lined;

    /**
     * @param words  the bubble that was held
     * @param top    the status bar, {@code bottom} the navigation bar or the keyboard, in px
     */
    public MessageLift(@NonNull FrameLayout page, @NonNull View behind, @NonNull View words, boolean mine, int top, int bottom) {
        this.ctx = page.getContext();
        this.page = page;
        this.behind = behind;
        this.words = words;
        this.mine = mine;
        this.top = top;
        this.bottom = bottom;
        dp = page.getResources().getDisplayMetrics().density;
        stage = new FrameLayout(ctx);
        shade = new View(ctx);
        shade.setBackgroundColor(ContextCompat.getColor(ctx, R.color.pop_shade));
        stage.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        copy = new View(ctx) {
            @Override protected void onDraw(@NonNull Canvas c) {
                words.draw(c);
            }
        };
        stage.addView(copy, new FrameLayout.LayoutParams(words.getWidth(), words.getHeight(), Gravity.TOP | Gravity.LEFT));
        hearts = new LinearLayout(ctx);
        hearts.setGravity(Gravity.CENTER_VERTICAL);
        hearts.setPadding(px(8), 0, px(8), 0);
        hearts.setBackground(plate(29));
        hearts.setElevation(px(10));
        hearts.setClickable(true);
        menu = new LinearLayout(ctx);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(0, px(6), 0, px(6));
        menu.setBackground(plate(22));
        menu.setElevation(px(10));
        menu.setClickable(true);
        stage.setOnClickListener(v -> close(null));
    }

    @NonNull
    private GradientDrawable plate(float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ContextCompat.getColor(ctx, R.color.line), ContextCompat.getColor(ctx, R.color.high_light)});
        g.setCornerRadius(radius * dp);
        g.setStroke(Math.max(1, px(1)), 0x1AFFFFFF);
        return g;
    }

    @NonNull
    public MessageLift onClosed(@NonNull Runnable r) {
        onClosed = r;
        return this;
    }

    /** The five hearts; tapping the one that's mine already takes it back. */
    @NonNull
    public MessageLift hearts(@Nullable String now, @NonNull Consumer<String> picked) {
        for (int i = 0; i < Reactions.KEYS.length; i++) {
            String key = Reactions.KEYS[i];
            int at = i;
            TextView e = new TextView(ctx);
            e.setText(Reactions.emoji(key));
            e.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 27);
            e.setIncludeFontPadding(false);
            e.setGravity(Gravity.CENTER);
            e.setContentDescription(ctx.getString(Reactions.label(key)));
            e.setSelected(key.equals(now));
            if (key.equals(now)) e.setBackgroundResource(R.drawable.bg_reaction_selected);
            e.setOnClickListener(v -> {
                if (closing) return;
                Haptics.click(ctx);
                pickedOne(at, () -> picked.accept(key));
            });
            hearts.addView(e, new LinearLayout.LayoutParams(px(48), px(48)));
            faces.add(e);
        }
        return this;
    }

    /** A quiet line over the choices: when it was said, how long it lasts. */
    @NonNull
    public MessageLift when(@NonNull CharSequence text) {
        TextView t = new TextView(ctx);
        t.setTextAppearance(R.style.TextAppearance_Confess_Support);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        t.setText(text);
        t.setPadding(px(18), px(8), px(18), px(6));
        menu.addView(t);
        return this;
    }

    @NonNull
    public MessageLift row(@DrawableRes int icon, @StringRes int label, boolean danger, @NonNull Runnable run) {
        if (danger && !lined) {
            lined = true;
            View l = new View(ctx);
            l.setBackgroundColor(0x14FFFFFF);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, px(1)));
            lp.setMargins(px(16), px(5), px(16), px(5));
            menu.addView(l, lp);
        }
        TextView t = new TextView(ctx);
        t.setTextAppearance(R.style.TextAppearance_Confess_Section);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTextColor(ContextCompat.getColor(ctx, danger ? R.color.brick_text : R.color.text_primary));
        t.setText(label);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(px(48));
        t.setPadding(px(18), 0, px(20), 0);
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        t.setCompoundDrawablePadding(px(14));
        t.setCompoundDrawableTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, danger ? R.color.brick_text : R.color.text_secondary)));
        t.setBackgroundResource(R.drawable.bg_row_ripple);
        t.setOnClickListener(v -> close(run));
        menu.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    public boolean open() {
        return stage.getParent() != null;
    }

    public void show() {
        int side = mine ? Gravity.RIGHT : Gravity.LEFT;
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(58), Gravity.TOP | side);
        hp.leftMargin = hp.rightMargin = px(16);
        stage.addView(hearts, hp);
        FrameLayout.LayoutParams mp = new FrameLayout.LayoutParams(px(236), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | side);
        mp.leftMargin = mp.rightMargin = px(16);
        stage.addView(menu, mp);
        page.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ViewCompat.setAccessibilityPaneTitle(stage, ctx.getString(R.string.dm_hold_pane));
        behind.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        menu.measure(View.MeasureSpec.makeMeasureSpec(px(236), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        float[] at = place();
        fromY = at[1];
        float roof = top + px(10 + 58 + 12), floor = page.getHeight() - bottom - px(14) - menu.getMeasuredHeight() - px(12);
        float room = Math.max(px(48), floor - roof), tall = words.getHeight();
        float small = Math.min(1f, room / tall);             // a long message: smaller, so all of it can be seen
        float to = Math.max(roof, Math.min(fromY, floor - tall * small));
        copy.setTranslationX(at[0]);
        copy.setPivotX(mine ? words.getWidth() : 0);
        copy.setPivotY(0);
        hearts.setTranslationY(to - px(12 + 58));
        menu.setTranslationY(to + tall * small + px(12));
        words.setVisibility(View.INVISIBLE);
        if (!Motion.enabled()) {
            copy.setTranslationY(to);
            copy.setScaleX(small);
            copy.setScaleY(small);
            return;
        }
        copy.setTranslationY(fromY);
        copy.animate().translationY(to).scaleX(small).scaleY(small).setDuration(UP_MS).setInterpolator(Motion.ARRIVE).start();
        shade.setAlpha(0f);
        shade.animate().alpha(1f).setDuration(220).start();
        come(hearts, .5f, px(58), 320);
        come(menu, .86f, 0, 240);
        for (int i = 0; i < faces.size(); i++) {
            View f = faces.get(i);
            f.setAlpha(0f);
            f.setScaleX(.4f);
            f.setScaleY(.4f);
            f.setTranslationY(px(16));
            f.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setStartDelay(110 + 35L * i).setDuration(320)
                    .setInterpolator(Motion.SPRING).start();
        }
    }

    private void come(@NonNull View v, float from, float pivotY, long ms) {
        v.setPivotX(mine ? (v == menu ? px(216) : px(8 + 48 * faces.size())) : px(20));
        v.setPivotY(pivotY);
        v.setScaleX(from);
        v.setScaleY(from);
        v.setAlpha(0f);
        v.animate().alpha(1f).setStartDelay(80).setDuration(140).start();
        v.animate().scaleX(1f).scaleY(1f).setDuration(ms).setInterpolator(v == hearts ? Motion.SPRING : Motion.ARRIVE).start();
    }

    /** Where the words are now, in the page. */
    @NonNull
    private float[] place() {
        int[] a = new int[2], b = new int[2];
        words.getLocationInWindow(a);
        page.getLocationInWindow(b);
        return new float[]{a[0] - b[0], a[1] - b[1]};
    }

    /** The one that was picked grows while the others step back; then everything closes. */
    private void pickedOne(int which, @NonNull Runnable then) {
        if (!Motion.enabled()) {
            close(then);
            return;
        }
        closing = true;
        for (int i = 0; i < faces.size(); i++) {
            View f = faces.get(i);
            f.animate().setStartDelay(0);
            if (i == which) f.animate().scaleX(1.5f).scaleY(1.5f).translationY(-px(10)).setDuration(200).setInterpolator(Motion.SPRING).start();
            else f.animate().alpha(.35f).setDuration(140).start();
        }
        stage.postDelayed(() -> {
            closing = false;
            close(then);
        }, 240);
    }

    public void close(@Nullable Runnable then) {
        if (closing || !open()) return;
        closing = true;
        Runnable end = () -> {
            words.setVisibility(View.VISIBLE);
            page.removeView(stage);
            behind.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            if (onClosed != null) onClosed.run();
            if (then != null) then.run();
        };
        if (!Motion.enabled()) {
            end.run();
            return;
        }
        shade.animate().alpha(0f).setDuration(BACK_MS).start();
        for (View v : new View[]{hearts, menu}) {
            v.animate().alpha(0f).scaleX(.92f).scaleY(.92f).setStartDelay(0).setDuration(130).setInterpolator(Motion.LEAVE).start();
        }
        boolean there = words.isAttachedToWindow();          // the list may have moved on meanwhile
        copy.animate().translationY(there ? place()[1] : fromY).alpha(there ? 1f : 0f).scaleX(1f).scaleY(1f)
                .setDuration(BACK_MS).setInterpolator(Motion.BACK).withEndAction(end).start();
    }

    /** At once, nothing to see: the page is going away. */
    public void drop() {
        if (!open()) return;
        closing = true;
        words.setVisibility(View.VISIBLE);
        page.removeView(stage);
    }

    private int px(float v) {
        return Math.round(v * dp);
    }
}
