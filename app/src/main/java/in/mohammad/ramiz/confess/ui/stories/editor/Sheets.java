package in.mohammad.ramiz.confess.ui.stories.editor;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.components.ConfessSheet;
import in.mohammad.ramiz.confess.ui.components.ReadingFonts;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;

/** Small building blocks for the story editor's sheets (built in code: they're all a few fields). */
public final class Sheets {

    /** The emoji offered for emoji stickers, the slider and the quick reaction. */
    public static final String[] EMOJI = {
            "😍", "😂", "🥺", "😭", "🔥", "❤️", "🫂", "✨", "😌", "🙃", "😳", "🤍",
            "💔", "🌙", "☕", "🎧", "📚", "🌧️", "🌸", "🙏", "💪", "🤝", "😴", "🤯",
            "🥲", "😤", "🫶", "👀", "💭", "🕯️", "🍂", "🌊", "🎉", "🤞", "😶", "🫠",
    };

    public interface Pick<T> {
        void on(@NonNull T value);
    }

    private Sheets() { }

    public static int dp(@NonNull Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** A bottom sheet holding a vertical column (returned) inside a scroll view. */
    @NonNull
    public static BottomSheetDialog sheet(@NonNull Context ctx, @NonNull LinearLayout column) {
        BottomSheetDialog d = new ConfessSheet(ctx);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(column, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.setContentView(scroll);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);
        return d;
    }

    @NonNull
    public static LinearLayout column(@NonNull Context ctx) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = dp(ctx, 20);
        c.setPadding(p, dp(ctx, 8), p, dp(ctx, 24));
        return c;
    }

    @NonNull
    public static TextView title(@NonNull Context ctx, @NonNull CharSequence text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextAppearance(R.style.TextAppearance_Confess_Headline);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        t.setPadding(0, dp(ctx, 8), 0, dp(ctx, 4));
        return t;
    }

    @NonNull
    public static TextView note(@NonNull Context ctx, @NonNull CharSequence text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextAppearance(R.style.TextAppearance_Confess_Meta);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        t.setPadding(0, 0, 0, dp(ctx, 8));
        return t;
    }

    @NonNull
    public static TextView label(@NonNull Context ctx, @NonNull CharSequence text) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTextAppearance(R.style.TextAppearance_Confess_Label);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
        t.setPadding(0, dp(ctx, 14), 0, dp(ctx, 6));
        return t;
    }

    /** A one- or few-line text field in the app's surface style. */
    @NonNull
    public static EditText field(@NonNull Context ctx, @Nullable CharSequence hint, @Nullable CharSequence text,
                                 int maxLen, boolean multiline) {
        EditText e = new EditText(ctx);
        e.setHint(hint);
        e.setText(text);
        e.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        e.setHintTextColor(ContextCompat.getColor(ctx, R.color.text_muted));
        e.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLen)});
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (!multiline) e.setSingleLine(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ContextCompat.getColor(ctx, R.color.surface_raised));
        bg.setStroke(dp(ctx, 1), ContextCompat.getColor(ctx, R.color.hairline));
        bg.setCornerRadius(dp(ctx, 14));
        e.setBackground(bg);
        int p = dp(ctx, 14);
        e.setPadding(p, dp(ctx, 12), p, dp(ctx, 12));
        if (text != null) e.setSelection(e.getText().length());
        return e;
    }

    @NonNull
    public static LinearLayout.LayoutParams gap(@NonNull Context ctx, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, topDp);
        return lp;
    }

    @NonNull
    public static MaterialButton primary(@NonNull Context ctx, @NonNull CharSequence label) {
        MaterialButton b = new MaterialButton(ctx);
        b.setText(label);
        b.setAllCaps(false);
        return b;
    }

    @NonNull
    public static MaterialButton ghost(@NonNull Context ctx, @NonNull CharSequence label) {
        MaterialButton b = new MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(ContextCompat.getColor(ctx, R.color.amber));
        return b;
    }

    /** A horizontal row of colour dots; the picked one gets a ring. */
    @NonNull
    public static HorizontalScrollView swatches(@NonNull Context ctx, @Nullable String selected, @NonNull Pick<String> pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int size = dp(ctx, 32), gap = dp(ctx, 10);
        for (String hex : StoryPalette.SWATCHES) {
            View dot = new View(ctx);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(gap);
            dot.setLayoutParams(lp);
            dot.setTag(hex);
            dot.setContentDescription(hex);
            dot.setOnClickListener(v -> {
                for (int i = 0; i < row.getChildCount(); i++) paintDot(ctx, row.getChildAt(i), row.getChildAt(i) == v);
                pick.on(hex);
            });
            row.addView(dot);
            paintDot(ctx, dot, hex.equalsIgnoreCase(selected));
        }
        scroll.addView(row);
        return scroll;
    }

    static void paintDot(@NonNull Context ctx, @NonNull View dot, boolean on) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(StoryPalette.parse(String.valueOf(dot.getTag()), 0xFFFFFFFF));
        d.setStroke(dp(ctx, on ? 3 : 1), on ? 0xFFF6C76A : 0x55FFFFFF);
        dot.setBackground(d);
    }

    /** A grid of emoji; tap one. */
    @NonNull
    public static GridLayout emojiGrid(@NonNull Context ctx, @NonNull Pick<String> pick) {
        GridLayout g = new GridLayout(ctx);
        g.setColumnCount(6);
        int cell = dp(ctx, 50);
        for (String e : EMOJI) {
            TextView t = new TextView(ctx);
            t.setText(e);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundResource(R.drawable.bg_row_ripple);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = cell;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            t.setLayoutParams(lp);
            t.setOnClickListener(v -> pick.on(e));
            g.addView(t);
        }
        return g;
    }

    /** A pill-shaped choice chip (selected = amber). */
    @NonNull
    public static TextView chip(@NonNull Context ctx, @NonNull CharSequence text, boolean selected) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE), Typeface.BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setGravity(Gravity.CENTER);
        int ph = dp(ctx, 14), pv = dp(ctx, 8);
        t.setPadding(ph, pv, ph, pv);
        chipState(ctx, t, selected);
        return t;
    }

    public static void chipState(@NonNull Context ctx, @NonNull TextView t, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 20));
        bg.setColor(selected ? ContextCompat.getColor(ctx, R.color.amber) : 0x33FFFFFF);
        t.setBackground(bg);
        t.setTextColor(selected ? ContextCompat.getColor(ctx, R.color.paper_ink) : 0xFFFFFFFF);
        t.setSelected(selected);
    }
}
