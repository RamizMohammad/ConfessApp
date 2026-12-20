package in.mohammad.ramiz.confess.ui.stories.editor;

import android.animation.AnimatorInflater;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.ui.components.ReadingFonts;

/**
 * Vibes — the story editor's sticker panel. A night sheet of colourful bento tiles in two parts:
 *   Ask &amp; play  location · mention · poll · ask me · slider · countdown · quick react · add yours
 *               (up to five interactive ones per story, each a different kind)
 *   Decorate    GIF · stickers · avatar · emoji · Letty (opens her poses)
 *
 * Motion:
 *  - The first time it opens in an editor, the tiles pop in one after another.
 *  - A sticker that's used up (already on the story) crawls to the bottom right of its section,
 *    shrinks and greys a little. It crawls once — the next time it's already there.
 *    The other tiles close up behind it; no row is ever left with a hole.
 *
 * Icons are placeholders until the custom icon pack lands — swap the drawables in {@link #ASK} / {@link #DECO}.
 */
public final class StickerTray {

    public static final String GIFS = "gifs", STICKERS = "stickers";

    public interface Listener {
        /** kind: a StoryCanvas layer type, {@link #GIFS} / {@link #STICKERS}; pose for Letty. */
        void onPick(@NonNull String kind, @NonNull String extra);
    }

    /** Kept by the editor for as long as it's open: what the panel has already shown. */
    public static final class State {
        boolean opened;
        final Set<String> settled = new HashSet<>();
    }

    // Confess palette
    private static final int NIGHT = 0xFF0F0E13, SURFACE = 0xFF17161D, LINE = 0xFF2A2832, OUTLINE = 0xFF07070A;
    private static final int PAPER = 0xFFEDE6DA, INK = 0xFF1B1A20, AMBER = 0xFFE8A04C, GOLD = 0xFFF6C76A;
    private static final int MUTED = 0xFF8C8794;

    private static final int COLS = 3;
    private static final long CRAWL_MS = 620, INTRO_STEP_MS = 34, INTRO_MS = 380;

    /** One bento tile. span: columns (of 3). */
    private static final class Tile {
        final String kind;
        @StringRes final int label, note;
        @DrawableRes final int icon;
        @ColorInt final int fill, text, border, iconBg, iconTint;
        final int span;
        boolean badgeNew, arrow, bigGif, timer;

        Tile(String kind, int label, int note, int icon, int fill, int text, int border, int iconBg, int iconTint, int span) {
            this.kind = kind;
            this.label = label;
            this.note = note;
            this.icon = icon;
            this.fill = fill;
            this.text = text;
            this.border = border;
            this.iconBg = iconBg;
            this.iconTint = iconTint;
            this.span = span;
        }

        Tile isNew() { badgeNew = true; return this; }
        Tile arrow() { arrow = true; return this; }
        Tile gif() { bigGif = true; return this; }
        Tile timer() { timer = true; return this; }
    }

    private static final Tile[] ASK = {
            new Tile(StoryCanvas.LOCATION, R.string.sticker_location, R.string.vibes_location_note, R.drawable.ic_map_pin,
                    0xFF8FB39A, 0xFF16261C, OUTLINE, NIGHT, 0xFF8FB39A, 2).isNew(),
            new Tile(StoryCanvas.MENTION, R.string.sticker_mention, 0, R.drawable.ic_at_sign,
                    GOLD, 0xFF3A2A10, OUTLINE, NIGHT, GOLD, 1),
            new Tile(StoryCanvas.POLL, R.string.sticker_poll, 0, R.drawable.ic_chart,
                    0xFF2A2236, PAPER, 0xFF3D3350, 0xFF17121F, AMBER, 1),
            new Tile(StoryCanvas.QUESTION, R.string.vibes_ask_me, 0, R.drawable.ic_help,
                    PAPER, INK, OUTLINE, NIGHT, PAPER, 1),
            new Tile(StoryCanvas.SLIDER, R.string.sticker_slider, 0, R.drawable.ic_sliders,
                    0xFFD2553F, 0xFF2E0F09, OUTLINE, NIGHT, 0xFFD2553F, 1),
            new Tile(StoryCanvas.COUNTDOWN, R.string.sticker_countdown, 0, R.drawable.ic_clock,
                    AMBER, 0xFF3A2208, OUTLINE, NIGHT, AMBER, 2).timer(),
            new Tile(StoryCanvas.REACT, R.string.sticker_react, 0, R.drawable.ic_heart_filled,
                    0xFFC9BBA6, INK, OUTLINE, NIGHT, 0xFFD2553F, 1),
            new Tile(StoryCanvas.ADD_YOURS, R.string.sticker_addyours, R.string.vibes_addyours_note, R.drawable.ic_layers,
                    0xFF201F27, PAPER, AMBER, NIGHT, AMBER, 3).arrow(),
    };
    private static final Tile[] DECO = {
            new Tile(GIFS, R.string.sticker_gifs, R.string.vibes_giphy, 0,
                    SURFACE, PAPER, LINE, 0, 0, 2).gif(),
            new Tile(STICKERS, R.string.sticker_stickers, 0, R.drawable.ic_star,
                    0xFFB5CFBC, 0xFF16261C, OUTLINE, NIGHT, 0xFFB5CFBC, 1),
            new Tile(StoryCanvas.AVATAR, R.string.sticker_avatar, 0, R.drawable.ic_user,
                    0xFF2A2236, PAPER, 0xFF3D3350, 0xFF17121F, AMBER, 1),
            new Tile(StoryCanvas.EMOJI, R.string.sticker_emoji, 0, R.drawable.ic_smile,
                    GOLD, 0xFF3A2A10, OUTLINE, NIGHT, GOLD, 1),
            new Tile(StoryCanvas.LETTY, R.string.sticker_letty, 0, R.drawable.ic_mail_open,
                    PAPER, INK, OUTLINE, NIGHT, AMBER, 1),
    };
    private static final String[] POSES = {"wave", "wink", "hug", "party", "chai", "peek", "sleepy", "shush"};

    private StickerTray() { }

    /**
     * canvas: the story being made — what it already holds decides which tiles are used up.
     * state: the editor's {@link State}, so the intro and each crawl play only once.
     */
    public static void show(@NonNull Context ctx, @NonNull StoryCanvas canvas, @NonNull State state,
                            @NonNull Listener listener) {
        boolean intro = !state.opened;
        state.opened = true;

        // Used up = on the story and no more can go on. New ones crawl; the rest are already in place.
        Set<String> used = new HashSet<>();
        for (Tile t : ASK) if (usedUp(canvas, t.kind)) used.add(t.kind);
        for (Tile t : DECO) if (usedUp(canvas, t.kind)) used.add(t.kind);
        state.settled.retainAll(used);                     // taken off the story → back in its spot
        Set<String> fresh = new HashSet<>(used);
        fresh.removeAll(state.settled);
        state.settled.addAll(used);

        BottomSheetDialog d = new BottomSheetDialog(ctx);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 18);
        col.setPadding(pad, dp(ctx, 10), pad, dp(ctx, 26));

        // Grabber
        View grab = new View(ctx);
        grab.setBackground(round(0xFF3A3842, dp(ctx, 3), 0, 0));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 5));
        glp.gravity = Gravity.CENTER_HORIZONTAL;
        glp.bottomMargin = dp(ctx, 14);
        col.addView(grab, glp);

        // Title row: "Add vibes ✦" · "2 of 5 asks · one of each"
        int asks = canvas.interactiveCount();
        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.BOTTOM);
        TextView title = new TextView(ctx);
        android.text.SpannableString t = new android.text.SpannableString(ctx.getString(R.string.vibes_title) + " ✦");
        t.setSpan(new android.text.style.ForegroundColorSpan(AMBER), t.length() - 1, t.length(), 0);
        title.setText(t);
        title.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.NEWSREADER));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 27);
        title.setTextColor(PAPER);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView sub = new TextView(ctx);
        sub.setText(ctx.getString(R.string.vibes_sub, asks, StoryCanvas.MAX_INTERACTIVE));
        sub.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE));
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setTextColor(asks >= StoryCanvas.MAX_INTERACTIVE ? AMBER : MUTED);
        sub.setPadding(0, 0, 0, dp(ctx, 6));
        head.addView(sub);
        col.addView(head);

        // Search
        EditText search = new EditText(ctx);
        search.setHint(R.string.vibes_search);
        search.setSingleLine(true);
        search.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE));
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setTextColor(PAPER);
        search.setHintTextColor(MUTED);
        search.setBackground(round(SURFACE, dp(ctx, 14), LINE, dp(ctx, 1)));
        search.setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11));
        search.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0);
        search.setCompoundDrawablePadding(dp(ctx, 10));
        search.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(MUTED));
        search.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(30)});
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(ctx, 14);
        col.addView(search, slp);

        TextView none = new TextView(ctx);
        none.setText(R.string.vibes_none);
        none.setTextColor(MUTED);
        none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        none.setGravity(Gravity.CENTER);
        none.setPadding(0, dp(ctx, 28), 0, dp(ctx, 28));
        none.setVisibility(View.GONE);
        col.addView(none);

        List<TextView> timers = new ArrayList<>();
        Section ask = new Section(ctx, col, R.string.vibes_ask, ASK, canvas, used, fresh, timers, d, listener, null);
        HorizontalScrollView poses = poses(ctx, d, listener);
        Section deco = new Section(ctx, col, R.string.vibes_decorate, DECO, canvas, used, fresh, timers, d, listener, poses);
        col.addView(poses);

        ScrollView scroll = new ScrollView(ctx);
        scroll.setBackground(topRound(NIGHT, dp(ctx, 26)));
        scroll.addView(col, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        d.setContentView(scroll);
        View parent = (View) scroll.getParent();
        if (parent != null) parent.setBackground(new ColorDrawable(0));
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.getBehavior().setSkipCollapsed(true);

        Handler h = new Handler(Looper.getMainLooper());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                if (!q.isEmpty()) poses.setVisibility(View.GONE);
                boolean a = ask.filter(q), b = deco.filter(q);
                none.setVisibility(a || b ? View.GONE : View.VISIBLE);
            }
        });

        // Countdown tile: a live timer to midnight while the panel is open
        Runnable tick = new Runnable() {
            @Override public void run() {
                LocalDateTime now = LocalDateTime.now();
                Duration left = Duration.between(now, LocalDate.now().plusDays(1).atStartOfDay());
                String text = String.format(Locale.ROOT, "%02d:%02d:%02d",
                        left.toHours(), left.toMinutes() % 60, left.getSeconds() % 60);
                for (TextView tv : timers) tv.setText(text);
                h.postDelayed(this, 1000);
            }
        };
        tick.run();
        d.setOnDismissListener(x -> h.removeCallbacksAndMessages(null));

        // Motion: first the intro (first open only), then the fresh used-up tiles crawl to the end.
        if (intro) {
            int n = ask.intro(0);
            deco.intro(n);
        }
        if (!fresh.isEmpty()) {
            // after the last tile has popped in (or the sheet has slid up)
            long wait = intro ? 220 + INTRO_STEP_MS * (ASK.length + DECO.length) + INTRO_MS + 80 : 340;
            h.postDelayed(() -> {
                if (!d.isShowing()) return;
                ask.crawl();
                deco.crawl();
            }, wait);
        }
        d.show();
    }

    /** On the story, and no more of it can go on (one of each ask; the location and mention caps). */
    private static boolean usedUp(@NonNull StoryCanvas c, @NonNull String kind) {
        if (StoryCanvas.isInteractive(kind)) return c.interactive(kind) != null;
        int n = 0;
        for (StoryCanvas.Layer l : c.layers) if (kind.equals(l.type)) n++;
        if (StoryCanvas.LOCATION.equals(kind)) return n >= 2;
        if (StoryCanvas.MENTION.equals(kind)) return n >= 5;
        return false;
    }

    /** Why this tile can't be added now (shown as a toast), or null if it can. Mirrors the server's limits. */
    @Nullable
    private static String full(@NonNull Context ctx, @NonNull StoryCanvas c, @NonNull String kind) {
        if (StoryCanvas.isInteractive(kind)) {
            if (c.interactive(kind) != null) return ctx.getString(R.string.story_interactive_dup);
            if (c.interactiveCount() >= StoryCanvas.MAX_INTERACTIVE) return ctx.getString(R.string.story_interactive_full);
        }
        return usedUp(c, kind) ? ctx.getString(R.string.story_too_much) : null;
    }

    // ── A section: its heading and a bento grid we place by hand ─────────────

    /** One tile in a grid, with where it sits now. */
    private static final class Cell {
        final Tile tile;
        final View view;
        @Nullable final View added;
        final boolean used, blocked;
        boolean fresh;
        int row, col, span;

        Cell(Tile tile, View view, @Nullable View added, boolean used, boolean blocked, boolean fresh) {
            this.tile = tile;
            this.view = view;
            this.added = added;
            this.used = used;
            this.blocked = blocked;
            this.fresh = fresh;
        }

        /** Where it rests: a little see-through when it can't be added. */
        float restAlpha() {
            return used ? 0.62f : blocked ? 0.5f : 1f;
        }
    }

    private static final class Section {
        final Context ctx;
        final TextView heading;
        final GridLayout grid;
        final List<Cell> cells = new ArrayList<>();

        Section(@NonNull Context ctx, @NonNull LinearLayout col, @StringRes int title, @NonNull Tile[] tiles,
                @NonNull StoryCanvas canvas, @NonNull Set<String> used, @NonNull Set<String> fresh,
                @NonNull List<TextView> timers, @NonNull BottomSheetDialog d, @NonNull Listener listener,
                @Nullable View poses) {
            this.ctx = ctx;
            heading = new TextView(ctx);
            heading.setText(ctx.getString(title).toUpperCase(Locale.getDefault()));
            heading.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE), Typeface.BOLD);
            heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            heading.setLetterSpacing(0.12f);
            heading.setTextColor(MUTED);
            heading.setPadding(dp(ctx, 2), dp(ctx, 20), 0, dp(ctx, 8));
            col.addView(heading);

            grid = new GridLayout(ctx);
            grid.setColumnCount(COLS);
            grid.setUseDefaultMargins(false);
            grid.setClipChildren(false);
            for (Tile t : tiles) {
                String why = full(ctx, canvas, t.kind);
                boolean u = used.contains(t.kind);
                View[] added = new View[1];
                View v = tile(ctx, t, u, timers, added);
                v.setOnClickListener(x -> {
                    if (why != null) {
                        Haptics.click(ctx);
                        android.widget.Toast.makeText(ctx, why, android.widget.Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Haptics.tick(ctx);
                    if (StoryCanvas.LETTY.equals(t.kind) && poses != null) {
                        poses.setVisibility(poses.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                        return;
                    }
                    d.dismiss();
                    listener.onPick(t.kind, "");
                });
                Cell c = new Cell(t, v, added[0], u, why != null && !u, fresh.contains(t.kind));
                // A fresh one starts in its old spot, in full colour; it greys as it crawls.
                if (c.fresh) {
                    grey(v, 0f);
                    v.setAlpha(1f);
                    if (c.added != null) c.added.setAlpha(0f);
                } else {
                    grey(v, c.used || c.blocked ? 1f : 0f);
                    v.setAlpha(c.restAlpha());
                }
                cells.add(c);
                grid.addView(v, new GridLayout.LayoutParams());
            }
            place();
            col.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        /**
         * Lay the tiles out with no gaps, ever:
         *  - the tiles still in play, in order; if the next one doesn't fit the row, a later one that does
         *    moves up, and if none does, the row's last tile widens to fill it;
         *  - then the used-up ones, one square each, after them — so the last one ends bottom-right;
         *  - a row left short at the end is filled by widening a tile in it (the last in-play one there,
         *    else the first used one), so the bottom-right tile stays a square.
         * A fresh used-up tile stays in its old spot until it crawls.
         */
        void place() {
            List<Cell> main = new ArrayList<>(), end = new ArrayList<>();
            for (Cell c : cells) {
                if (c.view.getVisibility() == View.GONE) continue;
                (c.used && !c.fresh ? end : main).add(c);
            }
            List<List<Cell>> rows = new ArrayList<>();
            List<Cell> row = new ArrayList<>();
            int col = 0;
            List<Cell> queue = new ArrayList<>(main);
            while (!queue.isEmpty()) {
                int room = COLS - col;
                Cell pick = null;
                for (Cell c : queue) if (span(c) <= room) { pick = c; break; }
                if (pick == null) {                        // nothing fits: the row's last tile takes the room
                    row.get(row.size() - 1).span += room;
                    rows.add(row);
                    row = new ArrayList<>();
                    col = 0;
                    continue;
                }
                queue.remove(pick);
                pick.span = span(pick);
                row.add(pick);
                col += pick.span;
                if (col == COLS) { rows.add(row); row = new ArrayList<>(); col = 0; }
            }
            for (Cell c : end) {
                c.span = 1;
                row.add(c);
                if (++col == COLS) { rows.add(row); row = new ArrayList<>(); col = 0; }
            }
            if (!row.isEmpty()) {                          // a short last row: widen a tile to fill it
                Cell grow = null;
                for (Cell c : row) if (!(c.used && !c.fresh)) grow = c;
                if (grow == null) grow = row.get(0);
                grow.span += COLS - col;
                rows.add(row);
            }
            for (int r = 0; r < rows.size(); r++) {
                int x = 0;
                for (Cell c : rows.get(r)) {
                    c.row = r;
                    c.col = x;
                    x += c.span;
                }
            }
            for (Cell c : cells) {
                GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
                boolean gone = c.view.getVisibility() == View.GONE;
                lp.rowSpec = GridLayout.spec(gone ? 0 : c.row);
                lp.columnSpec = GridLayout.spec(gone ? 0 : c.col, gone ? 1 : c.span, gone ? 1f : c.span);
                lp.width = 0;
                lp.height = dp(ctx, c.tile.span == 3 && !c.used ? 68 : 104);
                int m = dp(ctx, 4);
                lp.setMargins(m, m, m, m);
                c.view.setLayoutParams(lp);
            }
        }

        private static int span(@NonNull Cell c) {
            return c.used && !c.fresh ? 1 : c.tile.span;
        }

        /** Pop the tiles in one after another, starting at step {@code from}. Returns the next step. */
        int intro(int from) {
            int step = from;
            float lift = dp(ctx, 22);
            for (Cell c : cells) {
                View v = c.view;
                v.setAlpha(0f);
                v.setTranslationY(lift);
                v.setScaleX(0.9f);
                v.setScaleY(0.9f);
                v.animate().alpha(c.fresh ? 1f : c.restAlpha()).translationY(0f).scaleX(1f).scaleY(1f)
                        .setStartDelay(220 + INTRO_STEP_MS * step++)
                        .setDuration(INTRO_MS)
                        .setInterpolator(new OvershootInterpolator(1.3f))
                        .start();
            }
            return step;
        }

        /** The fresh used-up tiles crawl to the end; everything else slides to close the gap. */
        void crawl() {
            boolean any = false;
            for (Cell c : cells) any |= c.fresh;
            if (!any) return;
            Map<View, int[]> before = positions();
            List<Cell> moving = new ArrayList<>();
            for (Cell c : cells) {
                if (c.fresh && c.view.getVisibility() == View.VISIBLE) moving.add(c);
                c.fresh = false;
            }
            place();
            flip(before, true);
            for (Cell c : moving) {
                View v = c.view;
                ValueAnimator g = ValueAnimator.ofFloat(0f, 1f);
                g.setDuration(CRAWL_MS);
                g.setInterpolator(new PathInterpolator(0.3f, 0f, 0.2f, 1f));
                g.addUpdateListener(a -> {
                    float f = (float) a.getAnimatedValue();
                    grey(v, f);
                    v.setAlpha(1f - (1f - c.restAlpha()) * f);
                    if (c.added != null) c.added.setAlpha(f);
                });
                g.start();
            }
        }

        /** Search: show what matches and close up the grid (no crawling). Returns whether any show. */
        boolean filter(@NonNull String q) {
            Map<View, int[]> before = positions();
            boolean any = false;
            for (Cell c : cells) {
                boolean show = q.isEmpty() || String.valueOf(c.view.getTag()).contains(q);
                c.view.setVisibility(show ? View.VISIBLE : View.GONE);
                any |= show;
            }
            for (Cell c : cells) {
                if (c.fresh) {                                 // a search mid-crawl: settle it at once
                    c.fresh = false;
                    grey(c.view, 1f);
                    c.view.setAlpha(c.restAlpha());
                    if (c.added != null) c.added.setAlpha(1f);
                }
            }
            place();
            flip(before, false);
            heading.setVisibility(any ? View.VISIBLE : View.GONE);
            grid.setVisibility(any ? View.VISIBLE : View.GONE);
            return any;
        }

        @NonNull
        private Map<View, int[]> positions() {
            Map<View, int[]> m = new HashMap<>();
            for (Cell c : cells) {
                if (c.view.getVisibility() != View.VISIBLE || c.view.getWidth() == 0) continue;
                m.put(c.view, new int[]{c.view.getLeft(), c.view.getTop()});
            }
            return m;
        }

        /** After a re-layout, start each tile where it was and glide it to where it is now. */
        private void flip(@NonNull Map<View, int[]> before, boolean slow) {
            grid.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    grid.getViewTreeObserver().removeOnPreDrawListener(this);
                    for (Cell c : cells) {
                        int[] was = before.get(c.view);
                        if (was == null) continue;
                        float dx = was[0] - c.view.getLeft(), dy = was[1] - c.view.getTop();
                        if (dx == 0 && dy == 0) continue;
                        c.view.setTranslationX(dx);
                        c.view.setTranslationY(dy);
                        c.view.animate().translationX(0f).translationY(0f)
                                .setStartDelay(0)
                                .setDuration(slow ? CRAWL_MS : 220)
                                .setInterpolator(new PathInterpolator(0.3f, 0f, 0.2f, 1f))
                                .start();
                    }
                    return true;
                }
            });
            grid.requestLayout();
        }
    }

    /** Take colour out of a tile: 0 = full colour, 1 = a little grey. */
    private static void grey(@NonNull View v, float amount) {
        if (amount <= 0f) {
            v.setLayerType(View.LAYER_TYPE_NONE, null);
            return;
        }
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(1f - 0.72f * amount);
        Paint p = new Paint();
        p.setColorFilter(new ColorMatrixColorFilter(m));
        if (v.getLayerType() == View.LAYER_TYPE_HARDWARE) v.setLayerPaint(p);
        else v.setLayerType(View.LAYER_TYPE_HARDWARE, p);
    }

    // ── Tiles ────────────────────────────────────────────────────────────────

    /** A tile. Used-up ones are built compact (icon + name) so they read as one square. added[0] ← its badge. */
    @NonNull
    private static View tile(@NonNull Context ctx, @NonNull Tile t, boolean used, @NonNull List<TextView> timers,
                             @NonNull View[] added) {
        FrameLayout box = new FrameLayout(ctx);
        box.setBackground(round(t.fill, dp(ctx, 18), t.border, dp(ctx, 2)));
        int p = dp(ctx, 12);
        box.setPadding(p, p, p, p);
        String name = ctx.getString(t.label);
        box.setContentDescription(name);
        box.setTag((name + " " + t.kind + (t.note != 0 ? " " + ctx.getString(t.note) : "")).toLowerCase(Locale.ROOT));
        box.setStateListAnimator(AnimatorInflater.loadStateListAnimator(ctx, R.animator.press_scale));

        if (t.span == 3 && !used) {
            // A wide bar: icon · name + note · arrow
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(icon(ctx, t), new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38)));
            LinearLayout words = new LinearLayout(ctx);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(dp(ctx, 12), 0, dp(ctx, 8), 0);
            words.addView(label(ctx, name, t.text, 15));
            if (t.note != 0) words.addView(note(ctx, t.note, t.text));
            row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (t.arrow) {
                ImageView arrow = new ImageView(ctx);
                arrow.setImageResource(R.drawable.ic_arrow_right);
                arrow.setColorFilter(AMBER);
                row.addView(arrow, new LinearLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20)));
            }
            box.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            // Icon (or the big serif GIF) top-left; name (+ note) at the bottom
            if (t.bigGif) {
                TextView gif = new TextView(ctx);
                gif.setText("GIF");
                gif.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.NEWSREADER), Typeface.BOLD);
                gif.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
                gif.setTextColor(GOLD);
                gif.setIncludeFontPadding(false);
                box.addView(gif);
            } else {
                box.addView(icon(ctx, t), new FrameLayout.LayoutParams(dp(ctx, 34), dp(ctx, 34)));
            }
            if (t.timer && !used) {
                TextView timer = new TextView(ctx);
                timer.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.NEWSREADER));
                timer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
                timer.setTextColor(t.text);
                timer.setIncludeFontPadding(false);
                timer.setFontFeatureSettings("tnum");
                box.addView(timer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));
                timers.add(timer);
            }
            if (t.badgeNew && !used) {
                TextView badge = new TextView(ctx);
                badge.setText(R.string.vibes_new);
                badge.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE), Typeface.BOLD);
                badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                badge.setAllCaps(true);
                badge.setTextColor(t.fill);
                badge.setBackground(round(t.text, dp(ctx, 8), 0, 0));
                badge.setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2));
                box.addView(badge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END));
            }
            LinearLayout words = new LinearLayout(ctx);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(label(ctx, name, t.text, 14));
            if (t.note != 0 && !used) words.addView(note(ctx, t.note, t.text));
            box.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        }

        if (used) {
            ImageView check = new ImageView(ctx);
            check.setImageResource(R.drawable.ic_check);
            check.setColorFilter(PAPER);
            check.setBackground(round(NIGHT, dp(ctx, 10), 0, 0));
            int cp = dp(ctx, 3);
            check.setPadding(cp, cp, cp, cp);
            check.setContentDescription(ctx.getString(R.string.vibes_added));
            box.addView(check, new FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.TOP | Gravity.END));
            added[0] = check;
        }
        return box;
    }

    @NonNull
    private static View icon(@NonNull Context ctx, @NonNull Tile t) {
        ImageView i = new ImageView(ctx);
        i.setImageResource(t.icon);
        i.setColorFilter(t.iconTint);
        i.setBackground(round(t.iconBg, dp(ctx, 12), 0, 0));
        int p = dp(ctx, 8);
        i.setPadding(p, p, p, p);
        return i;
    }

    @NonNull
    private static TextView label(@NonNull Context ctx, @NonNull String text, @ColorInt int color, float sp) {
        TextView l = new TextView(ctx);
        l.setText(text);
        l.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE), Typeface.BOLD);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        l.setTextColor(color);
        l.setMaxLines(1);
        l.setEllipsize(TextUtils.TruncateAt.END);
        return l;
    }

    @NonNull
    private static TextView note(@NonNull Context ctx, @StringRes int note, @ColorInt int color) {
        TextView n = new TextView(ctx);
        n.setText(note);
        n.setTypeface(ReadingFonts.typeface(ctx, ReadingFonts.MANROPE));
        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        n.setTextColor(color);
        n.setAlpha(0.72f);
        n.setMaxLines(1);
        n.setEllipsize(TextUtils.TruncateAt.END);
        return n;
    }

    /** Letty's eight poses on paper chips, hidden until her tile is tapped. */
    @NonNull
    private static HorizontalScrollView poses(@NonNull Context ctx, @NonNull BottomSheetDialog d, @NonNull Listener listener) {
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setVisibility(View.GONE);
        LinearLayout row = new LinearLayout(ctx);
        row.setPadding(dp(ctx, 4), dp(ctx, 10), dp(ctx, 4), dp(ctx, 4));
        for (String pose : POSES) {
            int res = ctx.getResources().getIdentifier("letty_pose_" + pose, "drawable", ctx.getPackageName());
            if (res == 0) continue;
            ImageView img = new ImageView(ctx);
            img.setImageResource(res);
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            img.setBackground(round(PAPER, dp(ctx, 16), OUTLINE, dp(ctx, 2)));
            int p = dp(ctx, 10);
            img.setPadding(p, p, p, p);
            img.setContentDescription(pose);
            img.setStateListAnimator(AnimatorInflater.loadStateListAnimator(ctx, R.animator.press_scale));
            img.setOnClickListener(v -> {
                Haptics.tick(ctx);
                d.dismiss();
                listener.onPick(StoryCanvas.LETTY, pose);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 76), dp(ctx, 76));
            lp.setMarginEnd(dp(ctx, 8));
            row.addView(img, lp);
        }
        scroll.addView(row);
        return scroll;
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    @NonNull
    private static GradientDrawable round(@ColorInt int fill, int radius, @ColorInt int stroke, int strokeW) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (strokeW > 0) g.setStroke(strokeW, stroke);
        return g;
    }

    @NonNull
    private static GradientDrawable topRound(@ColorInt int fill, int r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    private static int dp(@NonNull Context c, float v) {
        return Sheets.dp(c, v);
    }
}
