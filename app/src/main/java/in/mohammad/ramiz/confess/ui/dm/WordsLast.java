package in.mohammad.ramiz.confess.ui.dm;

import android.content.Context;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.function.IntConsumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.PopWordsLastBinding;
import in.mohammad.ramiz.confess.ui.components.Pop;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * "How long do words last?": a candle beside the choices, as tall as the time that's picked. "Keep
 * them" puts it out. Nothing changes until Done.
 */
final class WordsLast {

    /** Longest first, so the candle burns down the list; and how tall it stands for each, in dp. */
    private static final int[] SECONDS = {2592000, 604800, 259200, 86400, 43200, 21600, 0}, WAX = {250, 214, 176, 136, 94, 52, 30};

    private final Context ctx;
    private final PopWordsLastBinding v;
    private final TextView[] rows = new TextView[SECONDS.length];
    private int at;

    private WordsLast(@NonNull Context ctx) {
        this.ctx = ctx;
        v = PopWordsLastBinding.inflate(LayoutInflater.from(ctx));
    }

    static void ask(@NonNull Context ctx, int current, @NonNull IntConsumer picked) {
        WordsLast w = new WordsLast(ctx);
        w.at = 3;
        for (int i = 0; i < SECONDS.length; i++) if (SECONDS[i] == current) w.at = i;
        int before = w.at;
        Pop pop = new Pop(ctx, w.v.getRoot());
        w.build();
        w.v.wordsDone.setOnClickListener(x -> {
            pop.dismiss();
            if (w.at != before || SECONDS[w.at] != current) picked.accept(SECONDS[w.at]);
        });
        pop.show(null, false);
        // The light goes as far as the card does; on a short screen the choices scroll under the title
        View card = (View) w.v.getRoot().getParent();
        if (card != null) card.setClipToOutline(true);
        w.v.wordsScroll.post(() -> w.v.wordsScroll.setClipChildren(w.v.wordsScroll.canScrollVertically(1)));
    }

    private void build() {
        float dp = ctx.getResources().getDisplayMetrics().density;
        for (int i = 0; i < SECONDS.length; i++) {
            int row = i;
            TextView t = new TextView(ctx);
            t.setTextAppearance(R.style.TextAppearance_Confess_Section);
            t.setTextSize(17);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(Math.round(18 * dp), 0, Math.round(12 * dp), 0);
            t.setMaxLines(1);
            t.setText(DmUi.timer(ctx, SECONDS[i]));
            t.setOnClickListener(x -> pick(row));
            v.wordsRows.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(46 * dp)));
            rows[i] = t;
        }
        v.wordsCandle.setLit(SECONDS[at] > 0);
        v.wordsCandle.setWax(WAX[at], false);
        show(false);
    }

    private void pick(int row) {
        if (row == at) return;
        at = row;
        Haptics.tick(ctx);
        v.wordsCandle.setWax(WAX[at], true);
        if (SECONDS[at] > 0) v.wordsCandle.light(); else v.wordsCandle.snuff();
        show(true);
    }

    private void show(boolean animate) {
        float dp = ctx.getResources().getDisplayMetrics().density, y = at * 46 * dp, light = -WAX[at] * dp;
        boolean on = SECONDS[at] > 0;
        for (int i = 0; i < rows.length; i++) {
            rows[i].setTextColor(ContextCompat.getColor(ctx, i == at ? R.color.amber_light : R.color.text_secondary));
            rows[i].setSelected(i == at);
        }
        v.wordsBody.setText(on ? R.string.dm_timer_sheet_sub : R.string.dm_timer_sheet_sub_keep);
        View mark = v.wordsMark, glow = v.wordsGlow;
        if (!animate || !Motion.enabled()) {
            mark.setTranslationY(y);
            glow.setTranslationY(light);
            glow.setAlpha(on ? 1f : 0f);
            return;
        }
        mark.animate().translationY(y).setDuration(420).setInterpolator(Motion.ARRIVE).start();
        glow.animate().translationY(light).alpha(on ? 1f : 0f).setDuration(500).setInterpolator(Motion.BACK).start();
    }
}
