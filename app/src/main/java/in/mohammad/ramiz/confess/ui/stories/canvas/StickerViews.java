package in.mohammad.ramiz.confess.ui.stories.canvas;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.graphics.ColorUtils;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Gif;
import in.mohammad.ramiz.confess.data.model.StoryCanvas;
import in.mohammad.ramiz.confess.data.model.StorySticker;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.components.ReadingFonts;
import in.mohammad.ramiz.confess.ui.gif.GifViews;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * One view per canvas layer, sized from the frame's width (fw) so a story looks the same full screen
 * and as a 64 dp highlight cover. Interactive stickers implement {@link Interactive} and take their
 * state (results, my answer) from the server's {@link StorySticker}.
 */
public final class StickerViews {

    /** An interactive sticker: redraw with new results / my answer. */
    public interface Interactive {
        void bindState(@Nullable StorySticker s, boolean mine);
    }

    public static final int AMBER = 0xFFE8A04C;
    private static final int PAPER = 0xFFEDE6DA;
    private static final int INK = 0xFF1B1A20;
    private static final int NIGHT = 0xFF0F0E13;

    private StickerViews() { }

    static int px(float frac, float fw) {
        return Math.max(1, Math.round(frac * fw));
    }

    @Nullable
    public static View create(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, int mode,
                              @Nullable String avatar, @Nullable StorySticker sticker, boolean mine,
                              @Nullable StoryCanvasView.Listener listener) {
        boolean live = mode == StoryCanvasView.MODE_VIEW;
        StoryCanvasView.Listener cb = live ? listener : null;
        if (l.type == null) return null;
        View v;
        switch (l.type) {
            case StoryCanvas.TEXT: v = text(ctx, l, fw); break;
            case StoryCanvas.GIF: v = gif(ctx, l, fw, mode == StoryCanvasView.MODE_THUMB); break;
            case StoryCanvas.LETTY: v = letty(ctx, l, fw); break;
            case StoryCanvas.AVATAR: v = avatar(ctx, l, fw, avatar); break;
            case StoryCanvas.EMOJI: v = emoji(ctx, l.e, fw, 0.16f); break;
            case StoryCanvas.MENTION: v = mention(ctx, l, fw, cb); break;
            case StoryCanvas.QA: v = qa(ctx, l, fw); break;
            case StoryCanvas.LOCATION: v = location(ctx, l, fw); break;
            case StoryCanvas.POST: v = post(ctx, l, fw, cb); break;
            case StoryCanvas.BOOK: v = book(ctx, l, fw, cb); break;
            case StoryCanvas.POLL: v = new PollView(ctx, l, fw, cb); break;
            case StoryCanvas.SLIDER: v = new SliderView(ctx, l, fw, cb); break;
            case StoryCanvas.QUESTION: v = new QuestionView(ctx, l, fw, cb); break;
            case StoryCanvas.COUNTDOWN: v = new CountdownView(ctx, l, fw, cb); break;
            case StoryCanvas.ADD_YOURS: v = new AddYoursView(ctx, l, fw, cb); break;
            case StoryCanvas.REACT: v = new ReactView(ctx, l, fw, cb); break;
            default: return null;
        }
        if (v instanceof Interactive) ((Interactive) v).bindState(sticker, mine);
        return v;
    }

    // ── Plain layers ─────────────────────────────────────────────────────────

    @NonNull
    static Typeface font(@NonNull Context ctx, int id) {
        return ReadingFonts.typeface(ctx, ReadingFonts.valid(id));
    }

    @NonNull
    static TextView text(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw) {
        TextView t = new TextView(ctx);
        t.setText(l.t == null ? "" : l.t);
        int fontId = l.font == null ? ReadingFonts.MANROPE : l.font;
        t.setTypeface(font(ctx, fontId));
        float size = (l.size == null ? 0.07f : l.size) * fw * ReadingFonts.scale(ReadingFonts.valid(fontId));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, size));
        int color = StoryPalette.parse(l.color, PAPER);
        t.setTextColor(color);
        t.setLineSpacing(0f, 1.12f);
        t.setMaxWidth(px(0.9f, fw));
        t.setIncludeFontPadding(false);
        String align = l.align == null ? "c" : l.align;
        t.setGravity("l".equals(align) ? Gravity.START : "r".equals(align) ? Gravity.END : Gravity.CENTER_HORIZONTAL);
        int fill = l.fill == null ? 0 : l.fill;
        if (fill > 0) {
            int fc = StoryPalette.parse(l.fillColor, NIGHT);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(fill == 2 ? ColorUtils.setAlphaComponent(fc, 150) : fc);
            bg.setCornerRadius(size * 0.35f);
            t.setBackground(bg);
            int padH = Math.round(size * 0.45f), padV = Math.round(size * 0.22f);
            t.setPadding(padH, padV, padH, padV);
        } else {
            t.setShadowLayer(Math.max(1f, size * 0.12f), 0f, size * 0.03f, 0x66000000);
        }
        return t;
    }

    @NonNull
    static View gif(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, boolean still) {
        int gw = l.w == null || l.w <= 0 ? 200 : l.w, gh = l.h == null || l.h <= 0 ? 200 : l.h;
        int width = px(0.42f, fw);
        int height = Math.max(1, Math.round(width * (float) gh / gw));
        FixedImage img = new FixedImage(ctx, width, height);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        String base = "https://media.giphy.com/media/" + l.gid + "/";
        Gif g = new Gif(l.gid == null ? "" : l.gid, gw, gh,
                still ? base + "200w_s.gif" : base + "giphy.webp", base + "200w.webp", base + "200w_s.gif");
        GifViews.show(img, g, still);
        img.setBackground(null);
        return img;
    }

    @NonNull
    static View letty(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw) {
        int size = px(0.34f, fw);
        FixedImage img = new FixedImage(ctx, size, size);
        int res = ctx.getResources().getIdentifier("letty_pose_" + l.pose, "drawable", ctx.getPackageName());
        img.setImageResource(res != 0 ? res : R.drawable.letty_pose_wave);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return img;
    }

    @NonNull
    static View avatar(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable String value) {
        int size = px(0.28f, fw);
        FixedFrame box = new FixedFrame(ctx, size, size);
        AuraAvatarView a = new AuraAvatarView(ctx);
        a.setAvatar(value);
        int pad = 0;
        if ("cut".equals(l.look)) {
            pad = Math.round(size * 0.05f);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.WHITE);
            box.setBackground(ring);
            box.setElevation(size * 0.04f);
        }
        box.setPadding(pad, pad, pad, pad);
        box.addView(a, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return box;
    }

    @NonNull
    public static TextView emoji(@NonNull Context ctx, @Nullable String e, float fw, float sizeFrac) {
        TextView t = new TextView(ctx);
        t.setText(e == null ? "😊" : e);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, sizeFrac * fw));
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    @NonNull
    static View mention(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
        TextView t = new TextView(ctx);
        t.setText("@" + (l.alias == null ? "" : l.alias.toUpperCase(Locale.ROOT)));
        t.setTypeface(font(ctx, ReadingFonts.MANROPE), Typeface.BOLD);
        float size = 0.052f * fw;
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, size));
        int tint = StoryPalette.parse(l.tint, AMBER);
        t.setTextColor(tint);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF2FFFFFF);
        bg.setCornerRadius(size * 0.4f);
        t.setBackground(bg);
        int padH = Math.round(size * 0.55f), padV = Math.round(size * 0.3f);
        t.setPadding(padH, padV, padH, padV);
        t.setElevation(size * 0.1f);
        if (cb != null && l.alias != null) t.setOnClickListener(v -> cb.onMention(l.alias));
        return t;
    }

    @NonNull
    static View qa(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw) {
        LinearLayout card = card(ctx, fw, PAPER);
        int tint = StoryPalette.parse(l.tint, AMBER);
        TextView q = label(ctx, l.q, 0.042f * fw, StoryPalette.inkOn(tint), true);
        q.setGravity(Gravity.CENTER);
        GradientDrawable head = new GradientDrawable();
        head.setColor(tint);
        float r = 0.04f * fw;
        head.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        q.setBackground(head);
        int pad = px(0.04f, fw);
        q.setPadding(pad, pad, pad, pad);
        card.setPadding(0, 0, 0, 0);
        card.addView(q, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView a = new TextView(ctx);
        a.setText(l.a);
        a.setTypeface(font(ctx, ReadingFonts.NEWSREADER));
        a.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, 0.055f * fw));
        a.setTextColor(INK);
        a.setGravity(Gravity.CENTER);
        a.setPadding(pad, pad, pad, pad);
        card.addView(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    /** "📍 Delhi" — a city / area name only, in one of four looks (tap it in the editor to switch). */
    @NonNull
    static View location(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw) {
        String look = l.look == null ? "amber" : l.look;
        int bg, fg;
        switch (look) {
            case "paper": bg = PAPER; fg = INK; break;
            case "night": bg = NIGHT; fg = AMBER; break;
            case "glass": bg = 0x8C0F0E13; fg = PAPER; break;
            default: bg = AMBER; fg = INK;
        }
        TextView t = new TextView(ctx);
        String place = l.city == null ? "" : l.city;
        t.setText(place.toUpperCase(Locale.getDefault()));
        t.setTypeface(font(ctx, ReadingFonts.MANROPE), Typeface.BOLD);
        float size = 0.05f * fw;
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, size));
        t.setLetterSpacing(0.04f);
        t.setTextColor(fg);
        android.graphics.drawable.Drawable pin = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_map_pin);
        if (pin != null) {
            pin = pin.mutate();
            int s = Math.round(size * 1.15f);
            pin.setBounds(0, 0, s, s);
            pin.setTint(fg);
            t.setCompoundDrawablesRelative(pin, null, null, null);
            t.setCompoundDrawablePadding(Math.round(size * 0.3f));
        }
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(bg);
        shape.setCornerRadius(size * 0.55f);
        if ("night".equals(look) || "glass".equals(look)) shape.setStroke(Math.max(1, Math.round(size * 0.06f)), 0x66E8A04C);
        t.setBackground(shape);
        int padH = Math.round(size * 0.6f), padV = Math.round(size * 0.35f);
        t.setPadding(padH, padV, padH, padV);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setElevation(size * 0.1f);
        t.setContentDescription(place);
        return t;
    }

    // ── A confession shared to a story ───────────────────────────────────────

    /** Confessions loaded for story cards (small; a story shows one). */
    private static final android.util.LruCache<String, in.mohammad.ramiz.confess.data.model.Post> POSTS =
            new android.util.LruCache<>(40);
    /** Ones that came back gone (deleted, hidden, or blocked between us). */
    private static final java.util.Set<String> GONE = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /**
     * The confession as a card: who · when · mood, its words, ♥ and responses. The story holds only the
     * id, so this loads it like any confession — a deleted or hidden one shows as no longer available.
     * Tap (viewing) = open it.
     */
    @NonNull
    static View post(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw,
                     @Nullable StoryCanvasView.Listener cb) {
        boolean night = "night".equals(l.look);
        int bgc = night ? 0xFF17161D : PAPER, fg = night ? PAPER : INK, meta = night ? 0xFF9A94A3 : 0xFF6E675E;
        FixedWidthCard card = card(ctx, fw, bgc);
        int pad = px(0.045f, fw);
        card.setPadding(pad, pad, pad, px(0.035f, fw));
        if (night) ((GradientDrawable) card.getBackground()).setStroke(Math.max(1, px(0.004f, fw)), 0x55E8A04C);

        // Head: avatar · @alias · time ······ mood
        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.CENTER_VERTICAL);
        AuraAvatarView av = new AuraAvatarView(ctx);
        int avs = px(0.075f, fw);
        head.addView(av, new LinearLayout.LayoutParams(avs, avs));
        TextView who = label(ctx, "", 0.034f * fw, fg, true);
        who.setMaxLines(1);
        who.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wlp.setMarginStart(px(0.022f, fw));
        head.addView(who, wlp);
        TextView mood = label(ctx, "", 0.028f * fw, fg, true);
        GradientDrawable mbg = new GradientDrawable();
        mbg.setColor(night ? 0x22E8A04C : 0x1A1B1A20);
        mbg.setCornerRadius(fw);
        mood.setBackground(mbg);
        mood.setPadding(px(0.02f, fw), px(0.008f, fw), px(0.02f, fw), px(0.008f, fw));
        mood.setVisibility(View.GONE);
        head.addView(mood);
        card.addView(head);

        TextView to = label(ctx, "", 0.032f * fw, meta, false);
        to.setTypeface(font(ctx, ReadingFonts.NEWSREADER), Typeface.ITALIC);
        to.setVisibility(View.GONE);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = px(0.03f, fw);
        card.addView(to, tlp);

        TextView body = new TextView(ctx);
        body.setTypeface(font(ctx, ReadingFonts.NEWSREADER));
        body.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, 0.046f * fw));
        body.setLineSpacing(0f, 1.12f);
        body.setTextColor(fg);
        body.setMaxLines(7);
        body.setEllipsize(TextUtils.TruncateAt.END);
        body.setText("· · ·");
        body.setAlpha(0.5f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = px(0.03f, fw);
        card.addView(body, blp);

        // Foot: ♥ 1.4k · 💬 86 ······ Confess
        LinearLayout foot = new LinearLayout(ctx);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        TextView counts = label(ctx, "", 0.03f * fw, meta, false);
        foot.addView(counts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView mark = label(ctx, ctx.getString(R.string.story_post_mark), 0.03f * fw, night ? AMBER : 0xFFB8691F, true);
        mark.setTypeface(font(ctx, ReadingFonts.NEWSREADER), Typeface.BOLD_ITALIC);
        foot.addView(mark);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = px(0.035f, fw);
        card.addView(foot, flp);

        String pid = l.pid;
        Runnable gone = () -> {
            head.setVisibility(View.GONE);
            to.setVisibility(View.GONE);
            counts.setText("");
            body.setAlpha(1f);
            body.setTextColor(meta);
            body.setTypeface(font(ctx, ReadingFonts.NEWSREADER), Typeface.ITALIC);
            body.setText(R.string.story_post_gone);
            card.setOnClickListener(null);
            card.setClickable(false);
        };
        java.util.function.Consumer<in.mohammad.ramiz.confess.data.model.Post> fill = p -> {
            av.setAvatar(p.author != null ? p.author.avatar : null);
            String alias = p.author != null && p.author.alias != null ? "@" + p.author.alias : "";
            String when = in.mohammad.ramiz.confess.core.Formats.relative(p.createdAt);
            who.setText(when.isEmpty() ? alias : alias + "  ·  " + when);
            if (p.mood != null && in.mohammad.ramiz.confess.ui.feed.Moods.known(p.mood)) {
                mood.setText(in.mohammad.ramiz.confess.ui.feed.Moods.emoji(p.mood) + " "
                        + ctx.getString(in.mohammad.ramiz.confess.ui.feed.Moods.label(p.mood)));
                mood.setVisibility(View.VISIBLE);
            }
            if (p.letterTo != null && !p.letterTo.isEmpty()) {
                to.setText(ctx.getString(R.string.story_post_to, p.letterTo));
                to.setVisibility(View.VISIBLE);
            }
            body.setAlpha(1f);
            // A sensitive one (not mine) isn't shown here: it opens behind its usual blur
            body.setText(p.sensitive && !p.isMine ? ctx.getString(R.string.story_post_sensitive)
                    : p.text != null && !p.text.isEmpty() ? p.text
                    : p.gif != null ? ctx.getString(R.string.story_post_gif) : "");
            if (p.sensitive && !p.isMine) body.setTypeface(font(ctx, ReadingFonts.NEWSREADER), Typeface.ITALIC);
            counts.setText(ctx.getString(R.string.story_post_counts,
                    in.mohammad.ramiz.confess.core.Formats.count(p.likeCount),
                    in.mohammad.ramiz.confess.core.Formats.count(p.commentCount)));
            if (cb != null) card.setOnClickListener(v -> cb.onOpenPost(p.postId != null ? p.postId : pid));
        };
        if (pid == null || GONE.contains(pid)) {
            gone.run();
        } else {
            in.mohammad.ramiz.confess.data.model.Post cached = POSTS.get(pid);
            if (cached != null) fill.accept(cached);
            in.mohammad.ramiz.confess.data.api.Calls.enqueue(
                    in.mohammad.ramiz.confess.data.api.ApiClient.api().post(pid),
                    new in.mohammad.ramiz.confess.data.api.ApiCallback<in.mohammad.ramiz.confess.data.model.Post>() {
                        @Override public void onSuccess(in.mohammad.ramiz.confess.data.model.Post p) {
                            if (p == null) return;
                            POSTS.put(pid, p);
                            fill.accept(p);
                        }
                        @Override public void onError(in.mohammad.ramiz.confess.data.api.ApiException e) {
                            if (e.httpStatus == 404 || e.httpStatus == 403 || e.httpStatus == 410) {
                                GONE.add(pid);
                                POSTS.remove(pid);
                                gone.run();
                            }                                   // offline: keep the cached copy / dots
                        }
                    });
        }
        card.setContentDescription(ctx.getString(R.string.story_post_cd));
        return card;
    }

    // ── A book shared to a story ─────────────────────────────────────────────

    private static final android.util.LruCache<String, in.mohammad.ramiz.confess.data.model.Book> BOOKS =
            new android.util.LruCache<>(20);
    private static final java.util.Set<String> BOOKS_GONE =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /**
     * A library slip: the printed cover on the left; "A BOOK ON CONFESS", the title, by @alias,
     * chapters · ongoing / complete and a Read pill on the right. Held by id and loaded live — a hidden
     * or removed book shows as no longer available. Tap (viewing) = open the book.
     */
    @NonNull
    static View book(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw,
                     @Nullable StoryCanvasView.Listener cb) {
        boolean night = "night".equals(l.look);
        int bgc = night ? 0xFF17161D : PAPER, fg = night ? PAPER : INK, meta = night ? 0xFF9A94A3 : 0xFF6E675E;
        FixedWidthCard card = card(ctx, fw, bgc);
        int pad = px(0.035f, fw);
        card.setPadding(pad, pad, pad, pad);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        if (night) ((GradientDrawable) card.getBackground()).setStroke(Math.max(1, px(0.004f, fw)), 0x55E8A04C);

        in.mohammad.ramiz.confess.ui.books.BookCoverView cover = new in.mohammad.ramiz.confess.ui.books.BookCoverView(ctx);
        cover.set(0, "", "");
        card.addView(cover, new LinearLayout.LayoutParams(px(0.24f, fw), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMarginStart(px(0.04f, fw));
        card.addView(col, clp);

        TextView kicker = label(ctx, ctx.getString(R.string.story_book_kicker), 0.024f * fw,
                night ? AMBER : 0xFFB8691F, true);
        kicker.setLetterSpacing(0.12f);
        col.addView(kicker);
        TextView title = new TextView(ctx);
        title.setTypeface(font(ctx, ReadingFonts.NEWSREADER), Typeface.BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, 0.052f * fw));
        title.setTextColor(fg);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0f, 1.05f);
        title.setText("· · ·");
        title.setAlpha(0.5f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = px(0.012f, fw);
        col.addView(title, tlp);
        TextView by = label(ctx, "", 0.032f * fw, meta, false);
        by.setMaxLines(1);
        by.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = px(0.012f, fw);
        col.addView(by, blp);
        TextView facts = label(ctx, "", 0.028f * fw, meta, false);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = px(0.008f, fw);
        col.addView(facts, flp);
        TextView read = label(ctx, ctx.getString(R.string.story_book_read), 0.03f * fw, INK, true);
        GradientDrawable rbg = new GradientDrawable();
        rbg.setColor(AMBER);
        rbg.setCornerRadius(fw);
        read.setBackground(rbg);
        read.setPadding(px(0.035f, fw), px(0.012f, fw), px(0.035f, fw), px(0.012f, fw));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = px(0.025f, fw);
        col.addView(read, rlp);

        String bid = l.bid;
        Runnable gone = () -> {
            cover.set(0, "", "");
            cover.setAlpha(0.35f);
            title.setAlpha(1f);
            title.setTextColor(meta);
            title.setTypeface(font(ctx, ReadingFonts.NEWSREADER), Typeface.ITALIC);
            title.setText(R.string.story_book_gone);
            by.setVisibility(View.GONE);
            facts.setVisibility(View.GONE);
            read.setVisibility(View.GONE);
            card.setOnClickListener(null);
            card.setClickable(false);
        };
        java.util.function.Consumer<in.mohammad.ramiz.confess.data.model.Book> fill = bk -> {
            cover.bind(bk);
            title.setAlpha(1f);
            title.setText(bk.title);
            String alias = bk.author != null && bk.author.alias != null ? bk.author.alias : null;
            by.setText(alias != null ? ctx.getString(R.string.story_book_by, alias) : "");
            int n = bk.chapterCount;
            facts.setText(ctx.getResources().getQuantityString(R.plurals.story_book_chapters, n, n) + "  ·  "
                    + ctx.getString(bk.isCompleted() ? R.string.story_book_complete : R.string.story_book_ongoing));
            if (cb != null) card.setOnClickListener(v -> cb.onOpenBook(bk.bookId != null ? bk.bookId : bid));
        };
        if (bid == null || BOOKS_GONE.contains(bid)) {
            gone.run();
        } else {
            in.mohammad.ramiz.confess.data.model.Book cached = BOOKS.get(bid);
            if (cached != null) fill.accept(cached);
            in.mohammad.ramiz.confess.data.api.Calls.enqueue(
                    in.mohammad.ramiz.confess.data.api.ApiClient.api().book(bid),
                    new in.mohammad.ramiz.confess.data.api.ApiCallback<in.mohammad.ramiz.confess.data.model.BookDetail>() {
                        @Override public void onSuccess(in.mohammad.ramiz.confess.data.model.BookDetail d) {
                            if (d == null || d.book == null) return;
                            BOOKS.put(bid, d.book);
                            fill.accept(d.book);
                        }
                        @Override public void onError(in.mohammad.ramiz.confess.data.api.ApiException e) {
                            if (e.httpStatus == 404 || e.httpStatus == 403 || e.httpStatus == 410) {
                                BOOKS_GONE.add(bid);
                                BOOKS.remove(bid);
                                gone.run();
                            }
                        }
                    });
        }
        card.setContentDescription(ctx.getString(R.string.story_book_cd));
        return card;
    }

    // ── Sticker parts ────────────────────────────────────────────────────────

    /** A rounded card, 74 % of the frame wide. */
    @NonNull
    static FixedWidthCard card(@NonNull Context ctx, float fw, @ColorInt int color) {
        FixedWidthCard c = new FixedWidthCard(ctx, px(0.74f, fw));
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(0.04f * fw);
        c.setBackground(bg);
        c.setElevation(0.012f * fw);
        int pad = px(0.04f, fw);
        c.setPadding(pad, pad, pad, pad);
        c.setClipToOutline(true);
        return c;
    }

    @NonNull
    static TextView label(@NonNull Context ctx, @Nullable CharSequence text, float sizePx, @ColorInt int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(text);
        t.setTypeface(font(ctx, ReadingFonts.MANROPE), bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, sizePx));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    @NonNull
    static TextView pill(@NonNull Context ctx, @Nullable CharSequence text, float fw, @ColorInt int bgColor, @ColorInt int fg) {
        TextView t = label(ctx, text, 0.04f * fw, fg, true);
        t.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(0.05f * fw);
        t.setBackground(bg);
        int padV = px(0.028f, fw), padH = px(0.04f, fw);
        t.setPadding(padH, padV, padH, padV);
        return t;
    }

    static LinearLayout.LayoutParams fullWidth(int topMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMargin;
        return lp;
    }

    // ── Poll ─────────────────────────────────────────────────────────────────

    static final class PollView extends FixedWidthCard implements Interactive {
        private final OptionBar[] bars;

        PollView(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
            super(ctx, px(0.74f, fw));
            setOrientation(VERTICAL);
            styleCard(this, fw, PAPER);
            int tint = StoryPalette.parse(l.tint, AMBER);
            if (!TextUtils.isEmpty(l.q)) {
                TextView q = label(ctx, l.q, 0.05f * fw, INK, true);
                q.setGravity(Gravity.CENTER);
                addView(q, fullWidth(0));
            }
            List<String> opts = l.opts;
            int n = opts == null ? 0 : opts.size();
            bars = new OptionBar[n];
            for (int i = 0; i < n; i++) {
                OptionBar b = new OptionBar(ctx, opts.get(i), fw, tint);
                int index = i;
                if (cb != null) b.setOnClickListener(v -> {
                    if (b.mine) cb.onMyResults(StoryCanvas.POLL);
                    else if (!b.answered) cb.onVote(index);
                });
                bars[i] = b;
                addView(b, fullWidth(i == 0 && TextUtils.isEmpty(l.q) ? 0 : px(0.025f, fw)));
            }
        }

        @Override
        public void bindState(@Nullable StorySticker s, boolean mine) {
            Integer my = s == null ? null : s.mineOption();
            boolean show = mine || my != null;
            int total = s == null ? 0 : s.totalOr0();
            for (int i = 0; i < bars.length; i++) {
                int count = s != null && s.counts != null && i < s.counts.size() ? s.counts.get(i) : 0;
                bars[i].set(show, total > 0 ? (float) count / total : 0f, my != null && my == i, mine, my != null);
            }
        }
    }

    /** One poll choice: a rounded bar that fills to its share once results show. */
    static final class OptionBar extends View {
        private final String label;
        private final float fw;
        private final int tint;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private boolean show, chosen;
        boolean mine, answered;
        private float share, drawn;

        OptionBar(@NonNull Context ctx, @NonNull String label, float fw, int tint) {
            super(ctx);
            this.label = label;
            this.fw = fw;
            this.tint = tint;
            text.setTypeface(Typeface.create(font(ctx, ReadingFonts.MANROPE), Typeface.BOLD));
            text.setTextSize(Math.max(1f, 0.045f * fw));
            setClickable(true);
        }

        void set(boolean show, float share, boolean chosen, boolean mine, boolean answered) {
            boolean animate = show && !this.show && isAttachedToWindow();
            this.show = show;
            this.share = share;
            this.chosen = chosen;
            this.mine = mine;
            this.answered = answered;
            if (animate) {
                android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0f, share);
                a.setDuration(Motion.PAGE);
                a.addUpdateListener(an -> {
                    drawn = (float) an.getAnimatedValue();
                    invalidate();
                });
                a.start();
            } else {
                drawn = share;
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), px(0.115f, fw));
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float rad = getHeight() / 2f;
            r.set(0, 0, getWidth(), getHeight());
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x14000000);
            c.drawRoundRect(r, rad, rad, paint);
            if (show) {
                r.set(0, 0, Math.max(getHeight(), getWidth() * drawn), getHeight());
                paint.setColor(chosen ? tint : ColorUtils.setAlphaComponent(tint, 90));
                if (drawn > 0f) c.drawRoundRect(r, rad, rad, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, 0.004f * fw));
                paint.setColor(0x33000000);
                r.set(0, 0, getWidth(), getHeight());
                r.inset(paint.getStrokeWidth() / 2, paint.getStrokeWidth() / 2);
                c.drawRoundRect(r, rad, rad, paint);
            }
            float pad = 0.04f * fw;
            float base = getHeight() / 2f - (text.descent() + text.ascent()) / 2f;
            text.setColor(INK);
            text.setTextAlign(show ? Paint.Align.LEFT : Paint.Align.CENTER);
            String l = TextUtils.ellipsize(label, new android.text.TextPaint(text), getWidth() - pad * 4,
                    TextUtils.TruncateAt.END).toString();
            c.drawText(l, show ? pad : getWidth() / 2f, base, text);
            if (show) {
                text.setTextAlign(Paint.Align.RIGHT);
                c.drawText(Math.round(share * 100) + "%", getWidth() - pad, base, text);
            }
        }
    }

    // ── Slider ───────────────────────────────────────────────────────────────

    static final class SliderView extends FixedWidthCard implements Interactive {
        private final SliderBar bar;

        SliderView(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
            super(ctx, px(0.74f, fw));
            setOrientation(VERTICAL);
            styleCard(this, fw, PAPER);
            if (!TextUtils.isEmpty(l.q)) {
                TextView q = label(ctx, l.q, 0.05f * fw, INK, true);
                q.setGravity(Gravity.CENTER);
                addView(q, fullWidth(0));
            }
            bar = new SliderBar(ctx, l.e == null ? "😍" : l.e, fw, StoryPalette.parse(l.tint, AMBER), cb);
            addView(bar, fullWidth(TextUtils.isEmpty(l.q) ? 0 : px(0.03f, fw)));
        }

        @Override
        public void bindState(@Nullable StorySticker s, boolean mine) {
            Float my = s == null ? null : s.mineValue();
            Double avg = s == null ? null : s.average;
            bar.set(my, avg == null ? null : avg.floatValue(), mine);
        }
    }

    /** The slider: a tinted track; drag the emoji to answer (once). Answered → shows the average too. */
    static final class SliderBar extends View {
        private final String emoji;
        private final float fw;
        private final int tint;
        @Nullable private final StoryCanvasView.Listener cb;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emojiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float pos = 0.1f;
        @Nullable private Float avg;
        private boolean locked, mine, dragging;

        SliderBar(@NonNull Context ctx, @NonNull String emoji, float fw, int tint, @Nullable StoryCanvasView.Listener cb) {
            super(ctx);
            this.emoji = emoji;
            this.fw = fw;
            this.tint = tint;
            this.cb = cb;
            emojiPaint.setTextAlign(Paint.Align.CENTER);
            emojiPaint.setTextSize(Math.max(1f, 0.075f * fw));
        }

        void set(@Nullable Float my, @Nullable Float avg, boolean mine) {
            this.mine = mine;
            this.avg = avg;
            locked = mine || my != null;
            if (my != null) pos = my;
            else if (mine && avg != null) pos = avg;
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), px(0.1f, fw));
        }

        private float left() {
            return 0.045f * fw;
        }

        private float right() {
            return getWidth() - 0.045f * fw;
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            float cy = getHeight() / 2f, th = Math.max(2f, 0.018f * fw);
            r.set(left(), cy - th / 2, right(), cy + th / 2);
            paint.setShader(null);
            paint.setColor(0x1F000000);
            c.drawRoundRect(r, th / 2, th / 2, paint);
            float x = left() + pos * (right() - left());
            r.set(left(), cy - th / 2, x, cy + th / 2);
            paint.setShader(new android.graphics.LinearGradient(left(), 0, right(), 0,
                    ColorUtils.setAlphaComponent(tint, 110), tint, android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r, th / 2, th / 2, paint);
            paint.setShader(null);
            if (locked && avg != null) {                       // the average, as a small marker
                float ax = left() + avg * (right() - left());
                paint.setColor(INK);
                c.drawCircle(ax, cy, th * 0.9f, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(ax, cy, th * 0.55f, paint);
            }
            float scale = dragging ? 1.35f : 1f;
            emojiPaint.setTextSize(Math.max(1f, 0.075f * fw * scale));
            float base = cy - (emojiPaint.descent() + emojiPaint.ascent()) / 2f;
            c.drawText(emoji, x, base, emojiPaint);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (cb == null) return false;
            if (mine) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP) cb.onMyResults(StoryCanvas.SLIDER);
                return true;
            }
            if (locked) return true;
            float v = Math.max(0f, Math.min(1f, (e.getX() - left()) / Math.max(1f, right() - left())));
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dragging = true;
                    cb.onInteracting(true);
                    pos = v;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    pos = v;
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    dragging = false;
                    pos = v;
                    locked = true;
                    invalidate();
                    cb.onInteracting(false);
                    cb.onSlide(v);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    cb.onInteracting(false);
                    return true;
                default:
                    return true;
            }
        }
    }

    // ── Question ─────────────────────────────────────────────────────────────

    static final class QuestionView extends FixedWidthCard implements Interactive {
        private final TextView box;
        private final float fw;
        private final Context ctx;

        QuestionView(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
            super(ctx, px(0.74f, fw));
            this.fw = fw;
            this.ctx = ctx;
            setOrientation(VERTICAL);
            styleCard(this, fw, PAPER);
            setPadding(0, 0, 0, px(0.04f, fw));
            int tint = StoryPalette.parse(l.tint, AMBER);
            TextView q = label(ctx, l.q, 0.05f * fw, StoryPalette.inkOn(tint), true);
            q.setGravity(Gravity.CENTER);
            GradientDrawable head = new GradientDrawable();
            head.setColor(tint);
            float rad = 0.04f * fw;
            head.setCornerRadii(new float[]{rad, rad, rad, rad, 0, 0, 0, 0});
            q.setBackground(head);
            int pad = px(0.045f, fw);
            q.setPadding(pad, pad, pad, pad);
            addView(q, fullWidth(0));
            box = pill(ctx, ctx.getString(R.string.sticker_question_hint), fw, 0x12000000, 0x991B1A20);
            LinearLayout.LayoutParams lp = fullWidth(px(0.04f, fw));
            lp.leftMargin = lp.rightMargin = px(0.04f, fw);
            addView(box, lp);
            if (cb != null) setOnClickListener(v -> {
                if (box.getTag() == Boolean.TRUE) cb.onMyResults(StoryCanvas.QUESTION);
                else cb.onAnswer();
            });
        }

        @Override
        public void bindState(@Nullable StorySticker s, boolean mine) {
            box.setTag(mine);
            if (mine) {
                int n = s == null ? 0 : s.totalOr0();
                box.setText(ctx.getResources().getQuantityString(R.plurals.sticker_question_answers, n, n));
            } else {
                int sent = s == null || s.answered == null ? 0 : s.answered;
                box.setText(sent > 0 ? ctx.getString(R.string.sticker_question_sent) : ctx.getString(R.string.sticker_question_hint));
            }
        }
    }

    // ── Countdown ────────────────────────────────────────────────────────────

    static final class CountdownView extends FixedWidthCard implements Interactive {
        private final TextView digits, button;
        @Nullable private final OffsetDateTime at;
        private final Context ctx;
        private final float fw;
        private boolean reminded, mine;
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                renderTime();
                postDelayed(this, 1000);
            }
        };

        CountdownView(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
            super(ctx, px(0.74f, fw));
            this.ctx = ctx;
            this.fw = fw;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            int tint = StoryPalette.parse(l.tint, AMBER);
            styleCard(this, fw, tint);
            int ink = StoryPalette.inkOn(tint);
            TextView kicker = label(ctx, ctx.getString(R.string.sticker_countdown).toUpperCase(Locale.ROOT), 0.03f * fw,
                    ColorUtils.setAlphaComponent(ink, 170), true);
            kicker.setLetterSpacing(0.12f);
            addView(kicker);
            TextView title = label(ctx, l.title, 0.055f * fw, ink, true);
            title.setGravity(Gravity.CENTER);
            addView(title, fullWidth(px(0.015f, fw)));
            digits = label(ctx, "", 0.085f * fw, ink, true);
            digits.setTypeface(font(ctx, ReadingFonts.NEWSREADER));
            digits.setGravity(Gravity.CENTER);
            addView(digits, fullWidth(px(0.02f, fw)));
            OffsetDateTime when = null;
            try {
                when = l.at == null ? null : OffsetDateTime.parse(l.at);
            } catch (Exception ignored) { }
            at = when;
            button = pill(ctx, "", fw, ColorUtils.setAlphaComponent(ink, 36), ink);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = px(0.03f, fw);
            addView(button, lp);
            if (cb != null) {
                button.setOnClickListener(v -> {
                    if (this.mine) cb.onMyResults(StoryCanvas.COUNTDOWN);
                    else if (!ended()) cb.onRemind(!reminded);
                });
                setOnClickListener(v -> {
                    if (this.mine) cb.onMyResults(StoryCanvas.COUNTDOWN);
                });
            }
            renderTime();
        }

        private boolean ended() {
            return at == null || !at.isAfter(OffsetDateTime.now());
        }

        private void renderTime() {
            if (ended()) {
                digits.setText(R.string.sticker_countdown_done);
                return;
            }
            long s = Math.max(0, Duration.between(OffsetDateTime.now(), at).getSeconds());
            long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60, sec = s % 60;
            digits.setText(d > 0 ? String.format(Locale.ROOT, "%dd  %02dh  %02dm", d, h, m)
                    : String.format(Locale.ROOT, "%02d : %02d : %02d", h, m, sec));
        }

        @Override
        public void bindState(@Nullable StorySticker s, boolean mine) {
            this.mine = mine;
            reminded = s != null && Boolean.TRUE.equals(s.reminded);
            if (mine) {
                int n = s == null ? 0 : s.totalOr0();
                button.setText(ctx.getResources().getQuantityString(R.plurals.sticker_countdown_reminders, n, n));
            } else {
                button.setText(ended() ? ctx.getString(R.string.sticker_countdown_done_short)
                        : reminded ? ctx.getString(R.string.sticker_countdown_reminded) : ctx.getString(R.string.sticker_countdown_remind));
            }
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            removeCallbacks(tick);
            post(tick);
        }

        @Override
        protected void onDetachedFromWindow() {
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }
    }

    // ── Add yours ────────────────────────────────────────────────────────────

    static final class AddYoursView extends FixedWidthCard implements Interactive {
        private final TextView count, button;
        private final Context ctx;

        AddYoursView(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
            super(ctx, px(0.74f, fw));
            this.ctx = ctx;
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            styleCard(this, fw, PAPER);
            int tint = StoryPalette.parse(l.tint, AMBER);
            TextView kicker = pill(ctx, ctx.getString(R.string.sticker_addyours), fw, tint, StoryPalette.inkOn(tint));
            addView(kicker);
            TextView prompt = new TextView(ctx);
            prompt.setText(l.prompt);
            prompt.setTypeface(font(ctx, ReadingFonts.NEWSREADER));
            prompt.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1f, 0.058f * fw));
            prompt.setTextColor(INK);
            prompt.setGravity(Gravity.CENTER);
            addView(prompt, fullWidth(px(0.03f, fw)));
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            count = label(ctx, "", 0.038f * fw, 0x991B1A20, true);
            row.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            button = pill(ctx, ctx.getString(R.string.sticker_addyours_button), fw, INK, PAPER);
            row.addView(button);
            addView(row, fullWidth(px(0.035f, fw)));
            if (cb != null) {
                count.setOnClickListener(v -> cb.onOpenChain());
                button.setOnClickListener(v -> cb.onAddYours());
            }
        }

        @Override
        public void bindState(@Nullable StorySticker s, boolean mine) {
            int n = s == null || s.entries == null ? 1 : s.entries;
            count.setText(ctx.getResources().getQuantityString(R.plurals.sticker_addyours_count, n, n));
        }
    }

    // ── Quick reaction ───────────────────────────────────────────────────────

    static final class ReactView extends FixedFrame implements Interactive {
        private final TextView face, note;
        private final Context ctx;
        private boolean on, mine;

        ReactView(@NonNull Context ctx, @NonNull StoryCanvas.Layer l, float fw, @Nullable StoryCanvasView.Listener cb) {
            super(ctx, px(0.3f, fw), px(0.36f, fw));
            this.ctx = ctx;
            int size = px(0.3f, fw);
            face = emoji(ctx, l.e, fw, 0.15f);
            GradientDrawable disc = new GradientDrawable();
            disc.setShape(GradientDrawable.OVAL);
            disc.setColor(Color.WHITE);
            face.setBackground(disc);
            face.setElevation(0.015f * fw);
            addView(face, new FrameLayout.LayoutParams(size, size, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            note = label(ctx, "", 0.032f * fw, PAPER, true);
            note.setShadowLayer(4f, 0f, 1f, 0x88000000);
            addView(note, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            if (cb != null) face.setOnClickListener(v -> {
                if (mine) {
                    cb.onMyResults(StoryCanvas.REACT);
                    return;
                }
                v.animate().scaleX(1.25f).scaleY(1.25f).setDuration(Motion.TOUCH)
                        .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(Motion.SMALL).start()).start();
                cb.onReact(!on);
            });
        }

        @Override
        public void bindState(@Nullable StorySticker s, boolean mine) {
            this.mine = mine;
            on = s != null && s.mineFlag();
            GradientDrawable disc = (GradientDrawable) face.getBackground();
            disc.setStroke(on ? Math.max(2, Math.round(face.getTextSize() * 0.08f)) : 0, AMBER);
            if (mine) {
                int n = s == null ? 0 : s.totalOr0();
                note.setText(ctx.getResources().getQuantityString(R.plurals.sticker_react_count, n, n));
            } else {
                note.setText(on ? ctx.getString(R.string.sticker_react_sent) : ctx.getString(R.string.sticker_react_tap));
            }
        }
    }

    // ── Fixed-size helpers ───────────────────────────────────────────────────

    static void styleCard(@NonNull LinearLayout c, float fw, @ColorInt int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(0.04f * fw);
        c.setBackground(bg);
        c.setElevation(0.012f * fw);
        int pad = px(0.04f, fw);
        c.setPadding(pad, pad, pad, pad);
        c.setClipToOutline(true);
    }

    /** A vertical card with a fixed width (its height follows its content). */
    static class FixedWidthCard extends LinearLayout {
        private final int width;

        FixedWidthCard(@NonNull Context ctx, int width) {
            super(ctx);
            this.width = width;
        }

        @Override
        protected void onMeasure(int w, int h) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }
    }

    static class FixedFrame extends FrameLayout {
        private final int w, h;

        FixedFrame(@NonNull Context ctx, int w, int h) {
            super(ctx);
            this.w = w;
            this.h = h;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    static class FixedImage extends AppCompatImageView {
        private final int w, h;

        FixedImage(@NonNull Context ctx, int w, int h) {
            super(ctx);
            this.w = w;
            this.h = h;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(w, h);
        }
    }
}
