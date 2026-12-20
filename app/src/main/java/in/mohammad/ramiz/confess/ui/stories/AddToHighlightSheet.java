package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.repo.HighlightRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.ui.stories.editor.Sheets;

/** "Add to highlight": pick one of my highlights, or name a new one. */
public final class AddToHighlightSheet {

    private AddToHighlightSheet() { }

    public static void show(@NonNull Context ctx, @NonNull String storyId, @Nullable Runnable onDismiss) {
        HighlightRepository repo = new HighlightRepository();
        LinearLayout col = Sheets.column(ctx);
        col.addView(Sheets.title(ctx, ctx.getString(R.string.highlight_add_title)));
        col.addView(Sheets.note(ctx, ctx.getString(R.string.highlight_add_note)));
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        d.setOnDismissListener(x -> {
            if (onDismiss != null) onDismiss.run();
        });

        // New highlight
        EditText name = Sheets.field(ctx, ctx.getString(R.string.highlight_name_hint), null, HighlightRepository.TITLE_MAX, false);
        MaterialButton create = Sheets.primary(ctx, ctx.getString(R.string.highlight_new));
        col.addView(Sheets.label(ctx, ctx.getString(R.string.highlight_new_label)));
        col.addView(name);
        col.addView(create, Sheets.gap(ctx, 12));
        create.setOnClickListener(v -> {
            String t = name.getText() == null ? "" : name.getText().toString().trim();
            if (t.isEmpty()) {
                name.setError(ctx.getString(R.string.sticker_form_empty));
                return;
            }
            create.setEnabled(false);
            repo.create(t, storyId, new ApiCallback<StoryExtras.Highlight>() {
                @Override public void onSuccess(StoryExtras.Highlight h) {
                    Toast.makeText(ctx, ctx.getString(R.string.highlight_added, h.title), Toast.LENGTH_SHORT).show();
                    HighlightsRow.changed();
                    d.dismiss();
                }
                @Override public void onError(ApiException e) {
                    create.setEnabled(true);
                    name.setError(e.serverMessage.isEmpty() ? e.userMessage(ctx) : e.serverMessage);
                }
            });
        });

        Me me = SessionManager.get().cachedMe();
        if (me != null && me.alias != null) {
            TextView loading = Sheets.note(ctx, ctx.getString(R.string.story_results_loading));
            list.addView(loading);
            repo.of(me.alias, new ApiCallback<StoryExtras.Highlights>() {
                @Override public void onSuccess(StoryExtras.Highlights hs) {
                    list.removeAllViews();
                    for (StoryExtras.Highlight h : hs.highlights) list.addView(row(ctx, h, v -> {
                        v.setEnabled(false);
                        repo.add(h.id, storyId, new ApiCallback<StoryExtras.HighlightAdded>() {
                            @Override public void onSuccess(StoryExtras.HighlightAdded r) {
                                Toast.makeText(ctx, r.added ? ctx.getString(R.string.highlight_added, h.title)
                                        : ctx.getString(R.string.highlight_already, h.title), Toast.LENGTH_SHORT).show();
                                HighlightsRow.changed();
                                d.dismiss();
                            }
                            @Override public void onError(ApiException e) {
                                v.setEnabled(true);
                                Toast.makeText(ctx, e.userMessage(ctx), Toast.LENGTH_SHORT).show();
                            }
                        });
                    }));
                }
                @Override public void onError(ApiException e) {
                    list.removeAllViews();
                }
            });
        }
        d.show();
    }

    @NonNull
    private static View row(@NonNull Context ctx, @NonNull StoryExtras.Highlight h, @NonNull View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_row_ripple);
        int p = Sheets.dp(ctx, 8);
        row.setPadding(0, p, 0, p);
        FrameLayout cover = HighlightsRow.cover(ctx, h.cover, Sheets.dp(ctx, 48));
        row.addView(cover);
        TextView t = new TextView(ctx);
        t.setText(h.title);
        t.setTextAppearance(R.style.TextAppearance_Confess_BodyMedium);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        t.setPadding(Sheets.dp(ctx, 14), 0, 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView n = Sheets.note(ctx, String.valueOf(h.count));
        n.setPadding(0, 0, 0, 0);
        row.addView(n);
        row.setOnClickListener(click);
        return row;
    }
}
