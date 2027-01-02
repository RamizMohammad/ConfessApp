package in.mohammad.ramiz.confess.ui.books;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.ui.stories.StoryStyles;

/**
 * A book cover drawn in code, like a printed paperback: one of the five cloth colours (cover 0–4), a
 * spine on the left, the title at the top in Newsreader, the writer's name at the foot, and between
 * them a small picture. Which of the six pictures it gets comes from the title, so a book looks the
 * same everywhere and two books side by side rarely do.
 * Always 2:3 (height follows width unless both are exact). Everything scales with the width, so the
 * same view works from a 56dp picker to the book's own page.
 */
public class BookCoverView extends View {

    /** The pictures are drawn on a 100 x 150 cover. */
    private static final float UNITS = 100f;
    private static final int MOON = 0, SEA = 1, WINDOW = 2, ROAD = 3, BOAT = 4, TREE = 5, PICTURES = 6;
    /** The light in the picture (moon, sun, window, sail, leaves), one for each cloth. */
    private static final int[] LIGHT = {0xFFF2C98A, 0xFFD2553F, 0xFFFFF1D8, 0xFFF7F1E2, 0xFFF9CE86};
    private static final int NIGHT = 0xFF0B0712;

    private static final Path HILLS_FAR = path("M7 108C24 96 40 98 56 106C72 114 88 112 100 100L100 150L7 150Z");
    private static final Path HILLS_MID = path("M7 122C28 110 48 118 66 122C84 126 92 118 100 114L100 150L7 150Z");
    private static final Path HILLS_NEAR = path("M7 136C32 126 60 136 100 128L100 150L7 150Z");
    private static final Path SHORE = path("M7 130C30 124 60 136 100 128L100 150L7 150Z");
    private static final Path CAT = path("M62 119C62 113 68 112 68 107C71 111 73 115 69 119Z");
    private static final Path LANE = path("M50.5 104L57.5 104L82 150L24 150Z");
    private static final Path SAIL = path("M34 104L54 82L74 104Z");
    private static final Path HULL = path("M26 104L82 104L73 117L35 117Z");
    private static final Path WAVES_FAR = path("M7 116C16 111 24 111 32 116C40 121 50 121 58 116C66 111 76 111 84 116C92 121 96 119 100 117L100 150L7 150Z");
    private static final Path WAVES_NEAR = path("M7 130C18 125 28 125 38 130C48 135 60 135 70 130C80 125 92 126 100 129L100 150L7 150Z");
    private static final Path FIELD = path("M7 126C30 114 70 114 100 126L100 150L7 150Z");
    private static final Path TRUNK = path("M53 126C54 112 53 106 54 96");
    private static final Path FIELD_NEAR = path("M7 139C40 130 70 134 100 138L100 150L7 150Z");

    private int cover = 0;
    @NonNull private String title = "";
    @NonNull private String alias = "";

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    @Nullable private StaticLayout titleLayout;
    private float radius;
    /** Travelling to another page (ui.nav.Travel): this size, stretched, so no line of the title moves. */
    private int heldWidth, heldHeight;

    /** Absolute M, L, C and Z, one step per letter: all the pictures use. */
    @NonNull
    private static Path path(@NonNull String data) {
        Path p = new Path();
        Matcher step = Pattern.compile("([MLCZ])([^MLCZ]*)").matcher(data);
        while (step.find()) {
            String[] n = step.group(2).trim().split(" ");
            float[] v = new float[n.length];
            for (int i = 0; i < n.length; i++) v[i] = n[i].isEmpty() ? 0f : Float.parseFloat(n[i]);
            switch (step.group(1).charAt(0)) {
                case 'M': p.moveTo(v[0], v[1]); break;
                case 'L': p.lineTo(v[0], v[1]); break;
                case 'C': p.cubicTo(v[0], v[1], v[2], v[3], v[4], v[5]); break;
                default: p.close();
            }
        }
        return p;
    }

    public BookCoverView(Context context) {
        this(context, null);
    }

    public BookCoverView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        titlePaint.setTypeface(ResourcesCompat.getFont(context, R.font.newsreader_headline));
        Typeface sans = ResourcesCompat.getFont(context, R.font.manrope);
        namePaint.setTypeface(Typeface.create(sans, 600, false));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        setClipToOutline(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void bind(@NonNull Book book) {
        set(book.cover, book.title, book.author != null ? book.author.alias : "");
        in.mohammad.ramiz.confess.core.Seen.watch(this, in.mohammad.ramiz.confess.core.Seen.BOOK, book.bookId, book.isMine);
    }

    public void set(int cover, @Nullable String title, @Nullable String alias) {
        this.cover = cover;
        this.title = title == null ? "" : title.trim();
        this.alias = alias == null ? "" : alias;
        setContentDescription(this.title);
        titleLayout = null;
        invalidate();
    }

    /** The same book as on this one. */
    public void copy(@NonNull BookCoverView other) {
        set(other.cover, other.title, other.alias);
    }

    /** While its size changes every frame it's only stretched, not laid out again. */
    public void hold(boolean on) {
        heldWidth = on ? getWidth() : 0;
        heldHeight = on ? getHeight() : 0;
        if (!on) titleLayout = null;
        invalidate();
    }

    @NonNull
    public String title() {
        return title;
    }

    public void setCover(int cover) {
        this.cover = cover;
        titleLayout = null;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY && MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY) {
            int h = MeasureSpec.getSize(heightSpec);
            setMeasuredDimension(Math.round(h / 1.5f), h);
            return;
        }
        setMeasuredDimension(w, Math.round(w * 1.5f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        radius = w * 0.045f;
        if (heldWidth == 0) titleLayout = null;
        invalidateOutline();
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        if (heldWidth > 0) {
            c.scale(w / (float) heldWidth, h / (float) heldHeight);
            w = heldWidth;
            h = heldHeight;
        }
        int cloth = StoryStyles.background(getContext(), cover);
        int ink = StoryStyles.text(getContext(), cover);
        boolean light = cover == 1;                       // the paper one: brown land instead of night
        int sky = ColorUtils.blendARGB(cloth, 0xFFFFFFFF, light ? 0.25f : 0.10f);
        int far = light ? ColorUtils.blendARGB(cloth, 0xFF8A6A4A, 0.22f)
                : ColorUtils.blendARGB(cloth, cover == 0 ? 0xFFFFFFFF : 0xFF1B1020, 0.13f);
        int mid = light ? ColorUtils.blendARGB(cloth, 0xFF7A5636, 0.42f) : ColorUtils.blendARGB(cloth, NIGHT, 0.28f);
        int near = light ? ColorUtils.blendARGB(cloth, 0xFF4A3222, 0.66f) : ColorUtils.blendARGB(cloth, NIGHT, 0.5f);
        int glow = LIGHT[cover >= 0 && cover < LIGHT.length ? cover : 0];

        c.save();
        float u = w / UNITS;
        c.scale(u, u);
        float bottom = h / u;
        fill.setColor(0xFF000000);
        fill.setShader(new LinearGradient(0, 0, 0, bottom * 0.7f, sky, cloth, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, UNITS, bottom, fill);
        fill.setShader(null);
        c.translate(0, bottom - 150);                      // the picture stands on the bottom edge
        picture(c, picture(), cloth, far, mid, near, glow);
        c.translate(0, 150 - bottom);
        fill.setColor(0xFF000000);
        fill.setShader(new LinearGradient(0, 0, 7, 0, new int[]{0x4D000000, 0x14000000, 0x38000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 7, bottom, fill);                 // the spine, and its crease
        fill.setShader(null);
        fill.setColor(0x29FFFFFF);
        c.drawRect(7, 0, 8, bottom, fill);
        fill.setColor(0x24FFFFFF);
        c.drawRect(99.3f, 0, UNITS, bottom, fill);
        c.restore();

        int textWidth = Math.max(1, Math.round(w * 0.78f));
        if (titleLayout == null || titleLayout.getWidth() != textWidth) titleLayout = layoutTitle(textWidth, h * 0.33f, ink);
        c.save();
        c.translate(w * 0.15f, w * 0.12f);
        titleLayout.draw(c);
        c.restore();

        if (!alias.isEmpty()) {
            namePaint.setColor(0xFFF6EFE4);
            namePaint.setTextSize(Math.max(6f, w * 0.068f));
            String a = TextUtils.ellipsize(alias, namePaint, textWidth, TextUtils.TruncateAt.END).toString();
            c.drawText(a, w * 0.15f, h - w * 0.092f, namePaint);
        }
    }

    /** Which picture: always the same one for the same title. */
    private int picture() {
        int x = title.toLowerCase(Locale.ROOT).hashCode();
        x ^= x >>> 16;
        x *= 0x45D9F3B;
        x ^= x >>> 16;
        return Math.floorMod(x, PICTURES);
    }

    private void picture(@NonNull Canvas c, int which, int cloth, int far, int mid, int near, int glow) {
        switch (which) {
            case MOON:
                dot(c, 72, 84, 12, glow);
                draw(c, HILLS_FAR, far);
                draw(c, HILLS_MID, mid);
                draw(c, HILLS_NEAR, near);
                break;
            case SEA:
                fill.setColor(glow);
                c.drawArc(34, 84, 74, 124, 180, 180, true, fill);
                box(c, 7, 104, 100, 150, mid);
                line.setColor(ColorUtils.setAlphaComponent(glow, 191));
                line.setStrokeWidth(1.6f);
                c.drawLine(40, 110, 68, 110, line);
                c.drawLine(46, 116, 62, 116, line);
                c.drawLine(50, 122, 58, 122, line);
                draw(c, SHORE, near);
                break;
            case WINDOW:
                box(c, 7, 126, 100, 150, near);
                fill.setColor(glow);
                c.drawRoundRect(36, 74, 72, 120, 18, 18, fill);
                line.setColor(near);
                line.setStrokeWidth(2f);
                c.drawLine(54, 75, 54, 119, line);
                c.drawLine(37, 98, 71, 98, line);
                box(c, 32, 119, 76, 123, mid);
                draw(c, CAT, near);
                break;
            case ROAD:
                dot(c, 54, 96, 9, glow);
                box(c, 7, 104, 100, 150, mid);
                draw(c, LANE, near);
                line.setColor(glow);
                line.setStrokeWidth(1.8f);
                c.drawLine(54, 109, 54, 112, line);
                c.drawLine(54, 118, 54, 123, line);
                break;
            case BOAT:
                draw(c, SAIL, glow);
                line.setColor(mid);
                line.setStrokeWidth(1f);
                c.drawLine(54, 83, 54, 104, line);
                draw(c, HULL, ColorUtils.blendARGB(glow, 0xFFFFFFFF, 0.35f));
                draw(c, WAVES_FAR, mid);
                draw(c, WAVES_NEAR, near);
                break;
            default:                                       // TREE
                draw(c, FIELD, mid);
                line.setColor(near);
                line.setStrokeWidth(3f);
                c.drawPath(TRUNK, line);
                dot(c, 54, 88, 16, glow);
                dot(c, 43, 97, 9, ColorUtils.blendARGB(glow, cloth, 0.25f));
                dot(c, 66, 96, 10, ColorUtils.blendARGB(glow, cloth, 0.14f));
                draw(c, FIELD_NEAR, near);
        }
    }

    private void draw(@NonNull Canvas c, @NonNull Path p, int color) {
        fill.setColor(color);
        c.drawPath(p, fill);
    }

    private void dot(@NonNull Canvas c, float x, float y, float r, int color) {
        fill.setColor(color);
        c.drawCircle(x, y, r, fill);
    }

    private void box(@NonNull Canvas c, float l, float t, float r, float b, int color) {
        fill.setColor(color);
        c.drawRect(l, t, r, b, fill);
    }

    @NonNull
    private StaticLayout layoutTitle(int width, float maxHeight, int color) {
        titlePaint.setColor(color);
        CharSequence text = title.isEmpty() ? " " : title;
        float size = width * (title.length() < 20 ? 0.173f : 0.151f);
        StaticLayout layout;
        while (true) {
            titlePaint.setTextSize(size);
            layout = StaticLayout.Builder.obtain(text, 0, text.length(), titlePaint, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
                    .setLineSpacing(0, 1.02f)
                    .setIncludePad(false)
                    .setMaxLines(5)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
            if ((layout.getHeight() <= maxHeight && layout.getLineCount() <= 4) || size <= width * 0.085f) break;
            size *= 0.92f;
        }
        return layout;
    }
}
