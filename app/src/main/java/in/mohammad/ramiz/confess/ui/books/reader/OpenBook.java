package in.mohammad.ramiz.confess.ui.books.reader;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.graphics.text.LineBreaker;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;

/**
 * A small open book, for Settings → Book pages. Its pages are set with the reader's own {@link ReaderStyle} and turned
 * by the reader's own {@link PageTurner}, so what one sees here is what a book will look like. Tap a page, or pull it,
 * and it turns; there is always another one.
 */
public final class OpenBook extends FrameLayout {

    /** Two pages, again and again; it opens in the middle of them. */
    private static final int PAGES = 2000;
    private static final int COVER = 0xFF3A2E4A;

    private final float dp, edge, left, stack;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint();
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final String[] words;
    private final StaticLayout[] set = new StaticLayout[2];
    private final PageTurner turner;
    private final RecyclerView.Adapter<RecyclerView.ViewHolder> pages;
    private ReaderStyle style;
    /** How much darker than the phone's own light it's read in: 0 … 1. */
    private float dimmed;

    public OpenBook(@NonNull Context c, @NonNull ReaderPrefs p) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        edge = 5 * dp;
        left = 30 * dp;
        stack = 6 * dp;
        words = new String[]{c.getString(R.string.reader_preview_page1), c.getString(R.string.reader_preview_page2)};
        small.setTypeface(ResourcesCompat.getFont(c, R.font.manrope_semibold));
        small.setTextSize(11 * dp);
        small.setTextAlign(Paint.Align.CENTER);
        setWillNotDraw(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setElevation(14 * dp);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 9 * dp);
            }
        });

        turner = new PageTurner(c);
        turner.setContentDescription(c.getString(R.string.room_book_cd));
        turner.setListener(new PageTurner.Listener() {
            @Override public void onSettled(int position) { }

            @Override public void onDragStart() {
                Haptics.tick(getContext());
            }

            @Override public void onTap(float x, float y) {
                Haptics.tick(getContext());
                turner.turn(x < turner.getWidth() * .25f ? -1 : 1, y);
            }
        });
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        lp.setMargins(Math.round(edge + left), Math.round(edge), Math.round(edge + stack), Math.round(edge));
        addView(turner, lp);
        style = new ReaderStyle(c, p, 0, 0);
        pages = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
                return new RecyclerView.ViewHolder(new Leaf(parent.getContext())) { };
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
                ((Leaf) h.itemView).show(position);
            }

            @Override
            public int getItemCount() {
                return PAGES;
            }
        };
        turner.setAdapter(pages);
        turner.setPosition(PAGES / 2);
        update(p);
    }

    /** Everything as it's set now. */
    @android.annotation.SuppressLint("NotifyDataSetChanged")       // both pages change
    public void update(@NonNull ReaderPrefs p) {
        style = new ReaderStyle(getContext(), p, 0, 0);
        set[0] = set[1] = null;
        small.setColor(style.meta);
        turner.setPaperColor(style.background);
        turner.setTurnStyle(p.turn);
        dimmed = p.brightness < 0 ? 0f : Math.max(0f, .5f - p.brightness * .006f);
        pages.notifyDataSetChanged();
        invalidate();
    }

    /** Turn one page the chosen way. */
    public void turn() {
        turner.turn(1, turner.getHeight());
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        dark.setShader(new LinearGradient(edge, 0, edge + left, 0, new int[]{0x0D000000, 0x05000000, 0x5C000000}, new float[]{0, .4f, 1}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight(), r = 4 * dp;
        fill.setColor(COVER);
        c.drawRoundRect(0, 0, w, h, 9 * dp, 9 * dp, fill);
        // The page before, mostly turned away; and the edges of the ones to come
        fill.setColor(style.background);
        c.drawRoundRect(edge, edge, edge + left + r, h - edge, r, r, fill);
        c.drawRect(edge, edge, edge + left, h - edge, dark);
        float from = w - edge - stack;
        c.drawRoundRect(from - r, edge, w - edge, h - edge, r, r, fill);
        fill.setColor(ColorUtils.blendARGB(style.background, 0xFF000000, .3f));
        for (float x = from + 1.2f * dp; x < w - edge - .6f * dp; x += 1.7f * dp) c.drawRect(x, edge, x + .6f * dp, h - edge, fill);
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas c) {
        super.dispatchDraw(c);
        if (dimmed <= 0f) return;
        fill.setColor(ColorUtils.setAlphaComponent(0xFF000000, Math.round(255 * dimmed)));
        c.drawRoundRect(0, 0, getWidth(), getHeight(), 9 * dp, 9 * dp, fill);
    }

    /** The right-hand page: a head, as many whole lines as fit, and its number. */
    private final class Leaf extends View {

        private static final float SIDE = 20, HEAD = 31, FOOT = 26;
        private int page;
        @Nullable private Shader fold;

        Leaf(@NonNull Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(int position) {
            page = position;
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            fold = new LinearGradient(0, 0, w * .14f, 0, new int[]{0x42000000, 0x0D000000, 0}, new float[]{0, .36f, 1}, Shader.TileMode.CLAMP);
            if (ow != w) set[0] = set[1] = null;
        }

        @NonNull
        private StaticLayout lines(int wide) {
            int i = page % 2;
            StaticLayout l = set[i];
            if (l != null) return l;
            StaticLayout.Builder b = StaticLayout.Builder.obtain(words[i], 0, words[i].length(), style.body, wide)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, style.lineSpacing)
                    .setIncludePad(false)
                    .setBreakStrategy(LineBreaker.BREAK_STRATEGY_HIGH_QUALITY)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL);
            if (style.justify) b.setJustificationMode(LineBreaker.JUSTIFICATION_MODE_INTER_WORD);
            return set[i] = b.build();
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawColor(style.background);
            float side = SIDE * dp, head = HEAD * dp, middle = w / 2f + 2 * dp;
            c.drawText(getContext().getString(R.string.room_book_head), middle, 21 * dp, small);
            c.drawText(String.valueOf(41 + page % 2), middle, h - 10 * dp, small);

            StaticLayout l = lines(Math.max(1, Math.round(w - 2 * side)));
            float free = h - head - FOOT * dp;
            int n = 1;
            while (n < l.getLineCount() && l.getLineBottom(n) <= free + 2 * dp) n++;
            c.save();
            c.translate(side + 2 * dp, head);
            if (style.rule != null) {
                float under = style.body.getTextSize() * .32f;
                for (int i = 0; i < n; i++) c.drawLine(0, l.getLineBaseline(i) + under, l.getWidth(), l.getLineBaseline(i) + under, style.rule);
            }
            c.clipRect(-side / 2, -4 * dp, l.getWidth() + side / 2, l.getLineBottom(n - 1));
            l.draw(c);
            c.restore();
            if (fold == null) return;
            fill.setColor(0xFF000000);
            fill.setShader(fold);
            c.drawRect(0, 0, w * .14f, h, fill);
            fill.setShader(null);
        }
    }
}
