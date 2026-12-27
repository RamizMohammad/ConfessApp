package in.mohammad.ramiz.confess.ui.stories;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Story;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.model.StoryExtras;
import in.mohammad.ramiz.confess.data.model.StoryGroup;
import in.mohammad.ramiz.confess.data.repo.HighlightRepository;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryCanvasView;
import in.mohammad.ramiz.confess.ui.stories.canvas.StoryPalette;
import in.mohammad.ramiz.confess.ui.stories.editor.Sheets;

/**
 * A profile's highlights: round covers with names, in a row (Me page and profiles). On my own there's a
 * "New" bubble first (pick from my live stories), and holding one offers rename / delete.
 *
 *   highlightsRow.load(alias);     // reloads when something changed ({@link #changed()}) or after a minute
 */
public class HighlightsRow extends HorizontalScrollView {

    public interface Named {
        void on(@NonNull String title);
    }

    private static int version;

    /** A highlight was added to / renamed / deleted: rows reload next time they're shown. */
    public static void changed() {
        version++;
    }

    private final LinearLayout row;
    private final HighlightRepository repo = new HighlightRepository();
    @Nullable private String alias;
    private int loadedVersion = -1;
    private long loadedAt;
    private boolean onlyWhenAny;

    public HighlightsRow(@NonNull Context c) {
        this(c, null);
    }

    public HighlightsRow(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setHorizontalScrollBarEnabled(false);
        setClipToPadding(false);
        row = new LinearLayout(c);
        row.setGravity(Gravity.TOP);
        addView(row);
        setVisibility(GONE);
    }

    /** On Me: no row at all until the first highlight is there (it starts from a story). */
    public void setOnlyWhenAny(boolean on) {
        onlyWhenAny = on;
    }

    public void load(@Nullable String alias) {
        if (alias == null) {
            setVisibility(GONE);
            return;
        }
        boolean same = alias.equals(this.alias);
        if (same && loadedVersion == version && System.currentTimeMillis() - loadedAt < 60_000) return;
        this.alias = alias;
        int v = version;
        repo.of(alias, new ApiCallback<StoryExtras.Highlights>() {
            @Override public void onSuccess(StoryExtras.Highlights h) {
                if (!alias.equals(HighlightsRow.this.alias)) return;
                loadedVersion = v;
                loadedAt = System.currentTimeMillis();
                render(h.highlights, h.isMe);
            }
            @Override public void onError(ApiException e) {
                if (!same) setVisibility(GONE);
            }
        });
    }

    private void render(@NonNull List<StoryExtras.Highlight> list, boolean isMe) {
        row.removeAllViews();
        Context ctx = getContext();
        if (isMe) row.addView(bubble(ctx, newCover(ctx), ctx.getString(R.string.highlight_new_short), v -> newHighlight(ctx), null));
        for (StoryExtras.Highlight h : list) {
            row.addView(bubble(ctx, cover(ctx, h.cover, Sheets.dp(ctx, 64)), h.title,
                    v -> Nav.highlight(ctx, h.id, StoryOrigin.of(((android.view.ViewGroup) v).getChildAt(0))),   // its cover
                    isMe ? v -> {
                        manage(ctx, h);
                        return true;
                    } : null));
        }
        setVisibility(isMe && !onlyWhenAny || !list.isEmpty() ? VISIBLE : GONE);
    }

    @NonNull
    private View bubble(@NonNull Context ctx, @NonNull View cover, @NonNull String title, @NonNull OnClickListener click,
                        @Nullable OnLongClickListener hold) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        int w = Sheets.dp(ctx, 76);
        b.addView(cover);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextAppearance(R.style.TextAppearance_Confess_MetaSmall);
        t.setTextColor(ContextCompat.getColor(ctx, R.color.text_primary));
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Sheets.dp(ctx, 6), 0, 0);
        b.addView(t, new LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT));
        b.setOnClickListener(click);
        if (hold != null) b.setOnLongClickListener(hold);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Sheets.dp(ctx, 6));
        b.setLayoutParams(lp);
        b.setContentDescription(title);
        return b;
    }

    @NonNull
    private static View newCover(@NonNull Context ctx) {
        int size = Sheets.dp(ctx, 64);
        FrameLayout f = new FrameLayout(ctx);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(Sheets.dp(ctx, 1.5f), ContextCompat.getColor(ctx, R.color.hairline));
        f.setBackground(ring);
        ImageView plus = new ImageView(ctx);
        plus.setImageResource(R.drawable.ic_plus);
        plus.setColorFilter(ContextCompat.getColor(ctx, R.color.text_primary));
        f.addView(plus, new FrameLayout.LayoutParams(Sheets.dp(ctx, 26), Sheets.dp(ctx, 26), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return f;
    }

    /** A round cover: the story drawn small, centre-cropped into a circle, with a thin ring. */
    @NonNull
    public static FrameLayout cover(@NonNull Context ctx, @Nullable StoryExtras.HighlightItem item, int size) {
        FrameLayout clip = new FrameLayout(ctx);
        clip.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        clip.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        clip.setClipToOutline(true);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(ContextCompat.getColor(ctx, R.color.surface_high));
        clip.setBackground(ring);
        if (item != null) {
            StoryCanvasView thumb = new StoryCanvasView(ctx);
            thumb.setMode(StoryCanvasView.MODE_THUMB);
            StoryCanvas c = item.canvas != null && !item.canvas.isEmpty() ? item.canvas
                    : StoryCanvas.fromText(item.text, item.style, StoryPalette.hex(StoryStyles.text(ctx, item.style)));
            thumb.setStory(c, null, item.results, false);
            int tall = Math.round(size * 16f / 9f);
            clip.addView(thumb, new FrameLayout.LayoutParams(size, tall, Gravity.CENTER));
        }
        View border = new View(ctx);
        GradientDrawable stroke = new GradientDrawable();
        stroke.setShape(GradientDrawable.OVAL);
        stroke.setStroke(Sheets.dp(ctx, 1.5f), 0x33EDE6DA);
        border.setBackground(stroke);
        clip.addView(border, new FrameLayout.LayoutParams(size, size));
        return clip;
    }

    // ── Mine: new · rename · delete ──────────────────────────────────────────

    private void manage(@NonNull Context ctx, @NonNull StoryExtras.Highlight h) {
        Haptics.click(ctx);
        ChoiceSheet.with(ctx)
                .title(h.title)
                .option(R.drawable.ic_pencil, R.string.highlight_rename, 0, false,
                        () -> rename(ctx, h.id, h.title, t -> load(alias)))
                .danger(R.drawable.ic_trash, ctx.getString(R.string.highlight_delete), null, () ->
                        ConfessDialog.with(ctx)
                                .icon(R.drawable.ic_trash)
                                .title(ctx.getString(R.string.highlight_delete_title, h.title))
                                .body(R.string.highlight_delete_body)
                                .danger()
                                .primary(R.string.action_delete, d -> {
                                    d.busy(true);
                                    repo.delete(h.id, new ApiCallback<JsonObject>() {
                                        @Override public void onSuccess(JsonObject data) {
                                            d.done(() -> {
                                                changed();
                                                load(alias);
                                            });
                                        }
                                        @Override public void onError(ApiException e) {
                                            d.error(e.userMessage(ctx));
                                        }
                                    });
                                })
                                .secondary(R.string.pop_keep_it, null)
                                .show())
                .show();
    }

    public static void rename(@NonNull Context ctx, @Nullable String id, @Nullable String current, @NonNull Named done) {
        if (id == null) return;
        LinearLayout col = Sheets.column(ctx);
        col.addView(Sheets.title(ctx, ctx.getString(R.string.highlight_rename)));
        EditText name = Sheets.field(ctx, ctx.getString(R.string.highlight_name_hint), current, HighlightRepository.TITLE_MAX, false);
        col.addView(name, Sheets.gap(ctx, 8));
        MaterialButton save = Sheets.primary(ctx, ctx.getString(R.string.sticker_form_done));
        col.addView(save, Sheets.gap(ctx, 16));
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        save.setOnClickListener(v -> {
            String t = name.getText() == null ? "" : name.getText().toString().trim();
            if (t.isEmpty()) {
                name.setError(ctx.getString(R.string.sticker_form_empty));
                return;
            }
            save.setEnabled(false);
            new HighlightRepository().rename(id, t, new ApiCallback<JsonObject>() {
                @Override public void onSuccess(JsonObject data) {
                    changed();
                    d.dismiss();
                    done.on(t);
                }
                @Override public void onError(ApiException e) {
                    save.setEnabled(true);
                    name.setError(e.serverMessage.isEmpty() ? e.userMessage(ctx) : e.serverMessage);
                }
            });
        });
        d.show();
    }

    /** New highlight: pick some of my live stories, name it. */
    private void newHighlight(@NonNull Context ctx) {
        List<Story> mine = new ArrayList<>();
        for (StoryGroup g : StoryTrayCache.get()) if (g.isMe && g.stories != null) mine.addAll(g.stories);
        if (mine.isEmpty()) {
            Say.bad(ctx, R.string.highlight_need_story);
            return;
        }
        LinearLayout col = Sheets.column(ctx);
        col.addView(Sheets.title(ctx, ctx.getString(R.string.highlight_new)));
        col.addView(Sheets.note(ctx, ctx.getString(R.string.highlight_pick)));
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        LinearLayout strip = new LinearLayout(ctx);
        scroll.addView(strip);
        List<Story> picked = new ArrayList<>();
        int w = Sheets.dp(ctx, 72), h = Math.round(w * 16f / 9f);
        for (Story s : mine) {
            FrameLayout cell = new FrameLayout(ctx);
            StoryCanvasView thumb = new StoryCanvasView(ctx);
            thumb.setMode(StoryCanvasView.MODE_THUMB);
            thumb.setStory(s.isCanvas() ? s.canvas : StoryCanvas.fromText(s.text, s.style,
                    StoryPalette.hex(StoryStyles.text(ctx, s.style))), null, s.stickers, true);
            cell.addView(thumb, new FrameLayout.LayoutParams(w, h));
            View tick = new View(ctx);
            cell.addView(tick, new FrameLayout.LayoutParams(w, h));
            cell.setClipToOutline(true);
            cell.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
            GradientDrawable round = new GradientDrawable();
            round.setCornerRadius(Sheets.dp(ctx, 10));
            round.setColor(0);
            cell.setBackground(round);
            cell.setOnClickListener(v -> {
                if (picked.contains(s)) picked.remove(s);
                else picked.add(s);
                GradientDrawable on = new GradientDrawable();
                on.setCornerRadius(Sheets.dp(ctx, 10));
                on.setStroke(picked.contains(s) ? Sheets.dp(ctx, 3) : 0, ContextCompat.getColor(ctx, R.color.amber));
                tick.setBackground(on);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
            lp.setMarginEnd(Sheets.dp(ctx, 8));
            strip.addView(cell, lp);
        }
        col.addView(scroll);
        EditText name = Sheets.field(ctx, ctx.getString(R.string.highlight_name_hint), null, HighlightRepository.TITLE_MAX, false);
        col.addView(name, Sheets.gap(ctx, 14));
        MaterialButton create = Sheets.primary(ctx, ctx.getString(R.string.highlight_create));
        col.addView(create, Sheets.gap(ctx, 14));
        BottomSheetDialog d = Sheets.sheet(ctx, col);
        create.setOnClickListener(v -> {
            String t = name.getText() == null ? "" : name.getText().toString().trim();
            if (picked.isEmpty()) {
                Say.bad(ctx, R.string.highlight_pick_one);
                return;
            }
            if (t.isEmpty()) {
                name.setError(ctx.getString(R.string.sticker_form_empty));
                return;
            }
            create.setEnabled(false);
            repo.create(t, picked.get(0).id, new ApiCallback<StoryExtras.Highlight>() {
                @Override public void onSuccess(StoryExtras.Highlight hl) {
                    addRest(hl.id, picked, 1, () -> {
                        changed();
                        load(alias);
                        d.dismiss();
                    });
                }
                @Override public void onError(ApiException e) {
                    create.setEnabled(true);
                    name.setError(e.serverMessage.isEmpty() ? e.userMessage(ctx) : e.serverMessage);
                }
            });
        });
        d.show();
    }

    private void addRest(@NonNull String id, @NonNull List<Story> picked, int i, @NonNull Runnable done) {
        if (i >= picked.size()) {
            done.run();
            return;
        }
        repo.add(id, picked.get(i).id, new ApiCallback<StoryExtras.HighlightAdded>() {
            @Override public void onSuccess(StoryExtras.HighlightAdded r) { addRest(id, picked, i + 1, done); }
            @Override public void onError(ApiException e) { addRest(id, picked, i + 1, done); }
        });
    }
}
