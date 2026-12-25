package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;

import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.model.StorySticker;
import in.mohammad.ramiz.confess.data.repo.StoryRepository;
import in.mohammad.ramiz.confess.ui.stories.editor.Sheets;

/**
 * My story's sticker results: poll shares, the slider's average, question answers (no names — share
 * one back as a card, or delete it), how many asked to be reminded, reactions, Add yours entries.
 */
public final class StoryResultsSheet {

    public interface Callbacks {
        void onShareAnswer(@NonNull String question, @NonNull String answer);
        void onOpenChain();
        void onDismiss();
    }

    private StoryResultsSheet() { }

    public static void show(@NonNull Context ctx, @NonNull StoryRepository repo, @NonNull Story s, @NonNull String kind,
                            @NonNull Callbacks cb) {
        StoryCanvas.Layer l = s.canvas != null ? s.canvas.interactive(kind) : null;
        if (l == null) {
            cb.onDismiss();
            return;
        }
        LinearLayout col = Sheets.column(ctx);
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        d.setOnDismissListener(x -> cb.onDismiss());
        col.addView(Sheets.title(ctx, title(ctx, l)));
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        col.addView(body);
        TextView loading = Sheets.note(ctx, ctx.getString(R.string.story_results_loading));
        body.addView(loading);
        d.show();
        load(ctx, repo, s, l, body, null, d, cb);
    }

    @NonNull
    private static String title(@NonNull Context ctx, @NonNull StoryCanvas.Layer l) {
        switch (l.type) {
            case StoryCanvas.POLL:
            case StoryCanvas.SLIDER:
            case StoryCanvas.QUESTION:
                return l.q != null && !l.q.isEmpty() ? l.q : ctx.getString(R.string.story_results);
            case StoryCanvas.COUNTDOWN: return l.title != null ? l.title : ctx.getString(R.string.sticker_countdown);
            case StoryCanvas.ADD_YOURS: return l.prompt != null ? l.prompt : ctx.getString(R.string.sticker_addyours);
            default: return ctx.getString(R.string.story_results);
        }
    }

    private static void load(@NonNull Context ctx, @NonNull StoryRepository repo, @NonNull Story s,
                             @NonNull StoryCanvas.Layer l, @NonNull LinearLayout body, @Nullable String cursor,
                             @NonNull BottomSheetDialog d, @NonNull Callbacks cb) {
        repo.responses(s.id, l.type, cursor, new ApiCallback<StoryExtras.Responses>() {
            @Override public void onSuccess(StoryExtras.Responses r) {
                if (!d.isShowing()) return;
                if (cursor == null) {
                    body.removeAllViews();
                    if (r.sticker != null) s.stickerMap().put(l.type, r.sticker);
                    summary(ctx, l, r.sticker, body, d, cb);
                } else if (body.getChildCount() > 0 && "more".equals(body.getChildAt(body.getChildCount() - 1).getTag())) {
                    body.removeViewAt(body.getChildCount() - 1);
                }
                if (StoryCanvas.QUESTION.equals(l.type)) {
                    answers(ctx, repo, s, l, r.answers, body, d, cb);
                    if (r.nextCursor != null) {
                        MaterialButton more = Sheets.ghost(ctx, ctx.getString(R.string.story_results_more));
                        more.setTag("more");
                        more.setOnClickListener(v -> {
                            more.setEnabled(false);
                            load(ctx, repo, s, l, body, r.nextCursor, d, cb);
                        });
                        body.addView(more);
                    }
                }
            }
            @Override public void onError(ApiException e) {
                if (!d.isShowing()) return;
                if (cursor == null) {
                    body.removeAllViews();
                    body.addView(Sheets.note(ctx, e.userMessage(ctx)));
                }
            }
        });
    }

    private static void summary(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, @Nullable StorySticker st,
                                @NonNull LinearLayout body, @NonNull BottomSheetDialog d, @NonNull Callbacks cb) {
        int total = st == null ? 0 : st.totalOr0();
        switch (l.type) {
            case StoryCanvas.POLL: {
                body.addView(Sheets.note(ctx, ctx.getResources().getQuantityString(R.plurals.story_results_votes, total, total)));
                List<String> opts = l.opts;
                for (int i = 0; opts != null && i < opts.size(); i++) {
                    int n = st != null && st.counts != null && i < st.counts.size() ? st.counts.get(i) : 0;
                    body.addView(bar(ctx, opts.get(i), n, total), Sheets.gap(ctx, 8));
                }
                break;
            }
            case StoryCanvas.SLIDER: {
                String avg = st != null && st.average != null ? Math.round(st.average * 100) + "%" : "—";
                body.addView(Sheets.note(ctx, ctx.getResources().getQuantityString(R.plurals.story_results_slid, total, total)));
                TextView big = Sheets.title(ctx, (l.e != null ? l.e + "  " : "") + ctx.getString(R.string.story_results_average, avg));
                body.addView(big);
                break;
            }
            case StoryCanvas.QUESTION:
                body.addView(Sheets.note(ctx, total == 0 ? ctx.getString(R.string.story_results_no_answers)
                        : ctx.getResources().getQuantityString(R.plurals.sticker_question_answers, total, total)
                        + " · " + ctx.getString(R.string.story_results_anonymous)));
                break;
            case StoryCanvas.COUNTDOWN:
                body.addView(Sheets.note(ctx, ctx.getResources().getQuantityString(R.plurals.sticker_countdown_reminders, total, total)));
                break;
            case StoryCanvas.REACT:
                body.addView(Sheets.title(ctx, (l.e != null ? l.e + "  " : "")
                        + ctx.getResources().getQuantityString(R.plurals.sticker_react_count, total, total)));
                break;
            case StoryCanvas.ADD_YOURS: {
                int n = st == null || st.entries == null ? 1 : st.entries;
                body.addView(Sheets.note(ctx, ctx.getResources().getQuantityString(R.plurals.sticker_addyours_count, n, n)));
                MaterialButton see = Sheets.primary(ctx, ctx.getString(R.string.story_results_see_chain));
                see.setOnClickListener(v -> {
                    d.dismiss();
                    cb.onOpenChain();
                });
                body.addView(see, Sheets.gap(ctx, 8));
                break;
            }
            default:
        }
    }

    @NonNull
    private static View bar(@NonNull Context ctx, @NonNull String label, int n, int total) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        TextView t = Sheets.label(ctx, label + "  ·  " + ctx.getResources().getQuantityString(R.plurals.story_results_votes, n, n));
        t.setPadding(0, 0, 0, Sheets.dp(ctx, 4));
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        row.addView(t);
        LinearLayout track = new LinearLayout(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ContextCompat.getColor(ctx, R.color.surface_high));
        bg.setCornerRadius(Sheets.dp(ctx, 6));
        track.setBackground(bg);
        View fill = new View(ctx);
        GradientDrawable fg = new GradientDrawable();
        fg.setColor(ContextCompat.getColor(ctx, R.color.amber));
        fg.setCornerRadius(Sheets.dp(ctx, 6));
        fill.setBackground(fg);
        float share = total > 0 ? (float) n / total : 0f;
        track.setWeightSum(1f);
        track.addView(fill, new LinearLayout.LayoutParams(0, Sheets.dp(ctx, 10), Math.max(0.001f, share)));
        row.addView(track, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Sheets.dp(ctx, 10)));
        return row;
    }

    private static void answers(@NonNull Context ctx, @NonNull StoryRepository repo, @NonNull Story s,
                                @NonNull StoryCanvas.Layer l, @NonNull List<StoryExtras.Answer> list,
                                @NonNull LinearLayout body, @NonNull BottomSheetDialog d, @NonNull Callbacks cb) {
        for (StoryExtras.Answer a : list) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(ContextCompat.getColor(ctx, R.color.surface_raised));
            bg.setStroke(Sheets.dp(ctx, 1), ContextCompat.getColor(ctx, R.color.hairline));
            bg.setCornerRadius(Sheets.dp(ctx, 16));
            card.setBackground(bg);
            int p = Sheets.dp(ctx, 14);
            card.setPadding(p, p, p, Sheets.dp(ctx, 4));
            TextView text = new TextView(ctx);
            text.setText(a.text);
            text.setTextAppearance(R.style.TextAppearance_Confess_Confession);
            text.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
            card.addView(text);
            LinearLayout actions = new LinearLayout(ctx);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            TextView when = Sheets.note(ctx, Formats.relative(a.createdAt));
            when.setPadding(0, 0, 0, 0);
            actions.addView(when, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            MaterialButton share = Sheets.ghost(ctx, ctx.getString(R.string.story_results_share));
            share.setOnClickListener(v -> {
                d.dismiss();
                cb.onShareAnswer(l.q == null ? "" : l.q, a.text);
            });
            MaterialButton del = Sheets.ghost(ctx, ctx.getString(R.string.story_results_delete));
            del.setTextColor(ContextCompat.getColor(ctx, R.color.brick_text));
            del.setOnClickListener(v -> repo.deleteAnswer(s.id, a.id, new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject data) {
                    body.removeView(card);
                }
                @Override public void onError(ApiException e) {
                    Toast.makeText(ctx, e.userMessage(ctx), Toast.LENGTH_SHORT).show();
                }
            }));
            actions.addView(del);
            actions.addView(share);
            card.addView(actions);
            body.addView(card, Sheets.gap(ctx, 10));
        }
    }
}
