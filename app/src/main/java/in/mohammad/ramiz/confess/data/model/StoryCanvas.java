package in.mohammad.ramiz.confess.data.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.data.api.ApiClient;

/**
 * A story made in the editor (server 4.12, app/services/story_canvas.py): a background, a drawing
 * and layers, all placed on a 9:16 frame in fractions so it looks the same on every screen.
 *
 *  - x / y: the layer's centre (0-1 of the frame's width / height) · s: scale · r: degrees
 *  - text size is a fraction of the frame's width
 *  - up to FIVE interactive stickers, one of each kind (poll · slider · question · countdown · addyours · react)
 */
public class StoryCanvas {

    public static final String TEXT = "text", GIF = "gif", LETTY = "letty", AVATAR = "avatar", EMOJI = "emoji",
            MENTION = "mention", QA = "qa", LOCATION = "location", POST = "post", BOOK = "book",
            POLL = "poll", SLIDER = "slider", QUESTION = "question", COUNTDOWN = "countdown",
            ADD_YOURS = "addyours", REACT = "react";

    public static final String[] INTERACTIVE = {POLL, SLIDER, QUESTION, COUNTDOWN, ADD_YOURS, REACT};
    /** Up to five interactive stickers on one story, each a different kind. */
    public static final int MAX_INTERACTIVE = 5;

    public int v = 1;
    public Bg bg = new Bg();
    public List<Stroke> draw = new ArrayList<>();
    public List<Layer> layers = new ArrayList<>();

    public static class Bg {
        /** One of the five story colours (StoryStyles), or null when {@link #colors} is set. */
        @Nullable public Integer style = 0;
        /** 1–2 colours "#RRGGBB" (two = a top-left → bottom-right wash). */
        @Nullable public List<String> colors;
        /** A scene, in the words of a page's banner (Banner.spec); {@link #colors} stand in for it in older apps. */
        @Nullable public String scene;
    }

    public static class Stroke {
        public String c = "#EDE6DA";
        /** Width as a fraction of the frame's width. */
        public float w = 0.012f;
        /** pen · marker · neon */
        public String b = "pen";
        /** x0, y0, x1, y1, … (fractions of the frame). */
        public float[] p = new float[0];
    }

    /** Every field of every layer type; only the ones its type uses are set. */
    public static class Layer {
        public String id;
        public String type;
        public float x = 0.5f, y = 0.5f, s = 1f, r = 0f;
        @Nullable public String tint;
        // text
        @Nullable public String t;
        @Nullable public Integer font;
        @Nullable public String color;
        /** 0 none · 1 solid · 2 soft */
        @Nullable public Integer fill;
        @Nullable public String fillColor;
        /** l · c · r */
        @Nullable public String align;
        @Nullable public Float size;
        // gif
        @Nullable public String gid;
        @Nullable public Integer w, h;
        /** gif · sticker */
        @Nullable public String kind;
        // letty · avatar · emoji / slider / react · mention
        @Nullable public String pose;
        /** round · cut */
        @Nullable public String look;
        @Nullable public String e;
        @Nullable public String alias;
        // qa · poll · slider · question
        @Nullable public String q;
        @Nullable public String a;
        @Nullable public List<String> opts;
        // countdown
        @Nullable public String title;
        /** ISO time. */
        @Nullable public String at;
        @Nullable public String book;
        // addyours
        @Nullable public String prompt;
        @Nullable public String chain;
        // post: a confession shared from the feed — only its id; each viewer's app loads it
        @Nullable public String pid;
        // book: a book shared from its page — only its id, loaded live like the confession
        @Nullable public String bid;
        // location (a city / area name only — never coordinates)
        @Nullable public String city;
        @Nullable public String country;

        public boolean isInteractive() {
            return StoryCanvas.isInteractive(type);
        }
    }

    public static boolean isInteractive(@Nullable String type) {
        if (type == null) return false;
        for (String k : INTERACTIVE) if (k.equals(type)) return true;
        return false;
    }

    /** That kind's interactive sticker, if it's on the story. */
    @Nullable
    public Layer interactive(@NonNull String kind) {
        for (Layer l : layers) if (kind.equals(l.type)) return l;
        return null;
    }

    public int interactiveCount() {
        int n = 0;
        for (Layer l : layers) if (l.isInteractive()) n++;
        return n;
    }

    public boolean isEmpty() {
        return layers.isEmpty() && draw.isEmpty();
    }

    @NonNull
    public StoryCanvas copy() {
        return ApiClient.gson().fromJson(ApiClient.gson().toJson(this), StoryCanvas.class);
    }

    @NonNull
    public String toJson() {
        return ApiClient.gson().toJson(this);
    }

    @Nullable
    public static StoryCanvas fromJson(@Nullable String json) {
        if (json == null) return null;
        try {
            return ApiClient.gson().fromJson(json, StoryCanvas.class);
        } catch (Exception e) {
            return null;
        }
    }

    /** An old text card as a canvas (one text layer in the middle), so one renderer draws both. */
    @NonNull
    public static StoryCanvas fromText(@Nullable String text, int style, @NonNull String inkColor) {
        StoryCanvas c = new StoryCanvas();
        c.bg.style = style;
        Layer t = new Layer();
        t.id = "text";
        t.type = TEXT;
        t.t = text == null ? "" : text;
        t.font = 0;                     // Newsreader, as text stories always were
        t.color = inkColor;
        t.fill = 0;
        t.align = "c";
        t.size = 0.075f;
        c.layers.add(t);
        return c;
    }
}
