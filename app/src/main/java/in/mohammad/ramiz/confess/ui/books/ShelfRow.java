package in.mohammad.ramiz.confess.ui.books;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.function.Consumer;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.data.model.Book;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * One board of the shelf with three books on it, their names under it. Without books it's a board that is still being
 * filled: three dark places ({@link #waiting}).
 */
public final class ShelfRow extends LinearLayout {

    static final int BOOKS = 3;
    private static final float COVER = 102, EDGE = 26, TOP = 16, BOARD = 13;

    private final Place[] places = new Place[BOOKS];
    private final Paint wood = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG), under = new Paint();
    private int sized;
    private float u, board;

    public ShelfRow(@NonNull Context c) {
        this(c, null);
    }

    public ShelfRow(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        for (int i = 0; i < BOOKS; i++) addView(places[i] = new Place(c));
        waiting();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w > 0 && w != sized) size(w);
        super.onMeasure(widthSpec, heightSpec);
    }

    private void size(int w) {
        sized = w;
        float dp = getResources().getDisplayMetrics().density;
        u = ReadingRoom.unit(w, dp);
        int cover = Math.round(COVER * u), edge = Math.round(EDGE * u), place = 0;
        for (Place p : places) {
            p.book.size(cover, 6 * dp);
            p.book.measure(0, 0);
            place = p.book.getMeasuredWidth();
        }
        int gap = (w - 2 * edge - BOOKS * cover) / (BOOKS - 1) - (place - cover), top = Math.round(TOP * u) - (places[0].book.getMeasuredHeight() - Math.round(cover * 1.5f));
        setPadding(edge, Math.max(0, top), 0, Math.round(18 * dp));
        for (int i = 0; i < BOOKS; i++) {
            LayoutParams lp = new LayoutParams(place, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = gap;
            places[i].setLayoutParams(lp);
            LayoutParams name = (LayoutParams) places[i].title.getLayoutParams();
            name.topMargin = Math.round(22 * u);
            places[i].title.setLayoutParams(name);
        }
        board = Math.max(0, top) + places[0].book.getMeasuredHeight();
        wood.setShader(new LinearGradient(0, 0, 0, BOARD * u, new int[]{0xFF9A643F, 0xFF6B432C, 0xFF4A2D20, 0xFF2A1916}, new float[]{0, 2 / 13f, 10 / 13f, 1},
                Shader.TileMode.CLAMP));
        under.setShader(new LinearGradient(0, 0, 0, 14 * u, 0x80000000, 0x00000000, Shader.TileMode.CLAMP));
        glow.setShader(new RadialGradient(0, 0, 1, 0x21E8A04C, 0x00E8A04C, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas c) {
        super.onDraw(c);
        plank(c, getWidth(), board, u, wood, under, glow);
    }

    /** The board, the warmth over it and the shadow under it. Its top is at {@code y}. */
    private static void plank(@NonNull Canvas c, int w, float y, float u, @NonNull Paint wood, @NonNull Paint under, @NonNull Paint glow) {
        c.save();
        c.clipRect(0, 0, w, y);
        c.translate(w / 2f, y);
        c.scale(w * .6f, y);
        c.drawCircle(0, 0, 1, glow);
        c.restore();
        c.save();
        c.translate(0, y);
        c.drawRect(0, 0, w, BOARD * u, wood);
        c.translate(0, BOARD * u);
        c.drawRect(0, 0, w, 14 * u, under);
        c.restore();
    }

    // ── What stands on it ────────────────────────────────────────────────────

    /** Up to three of {@code all}, from {@code from} on. */
    void show(@NonNull List<Book> all, int from, boolean dark, @NonNull Consumer<Book> tapped) {
        for (int i = 0; i < BOOKS; i++) {
            Book b = from + i < all.size() ? all.get(from + i) : null;
            if (b == null) places[i].setVisibility(INVISIBLE);
            else places[i].show(b, dark, tapped);
        }
    }

    void waiting() {
        for (Place p : places) p.waiting();
    }

    /** A book and its name. A finger on it tips it out of the shelf. */
    private static final class Place extends LinearLayout {
        final StandingBook book;
        final TextView title, status;

        Place(@NonNull Context c) {
            super(c);
            setOrientation(VERTICAL);
            setClipChildren(false);
            setClipToPadding(false);
            book = new StandingBook(c);
            addView(book, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            title = text(c, R.style.TextAppearance_Confess_Section, 14, R.color.text_primary);
            status = text(c, R.style.TextAppearance_Confess_Support, 13, R.color.text_secondary);
        }

        @NonNull
        private TextView text(@NonNull Context c, int look, float size, int color) {
            TextView t = new TextView(c);
            t.setTextAppearance(look);
            t.setTextSize(size);
            t.setTextColor(ContextCompat.getColor(c, color));
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(t, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return t;
        }

        void show(@NonNull Book b, boolean dark, @NonNull Consumer<Book> tapped) {
            Context c = getContext();
            boolean fresh = b.hasUnread && b.lastReadChapter != null;
            String how = fresh ? c.getString(R.string.books_new_chapter) : b.isCompleted() ? c.getString(R.string.book_finished)
                    : c.getResources().getQuantityString(R.plurals.books_chapters, b.chapterCount, b.chapterCount);
            setVisibility(VISIBLE);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            book.setEmpty(false);
            book.cover.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            book.cover.bind(b);
            book.setFresh(fresh);
            book.setShade(dark ? .28f : 0f);
            title.setBackground(null);
            title.setText(b.title);
            status.setText(how);
            status.setTextColor(ContextCompat.getColor(c, fresh ? R.color.amber : R.color.text_secondary));
            setContentDescription(b.title + ", " + how);
            setOnClickListener(v -> tapped.accept(b));
        }

        void waiting() {
            book.setFresh(false);
            book.setEmpty(true);
            title.setText("");
            title.setBackgroundResource(R.drawable.bg_skeleton_block);
            status.setText("");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }

        @Override
        public void setPressed(boolean pressed) {
            boolean was = isPressed();
            super.setPressed(pressed);
            if (was == pressed || book == null || !Motion.enabled()) return;
            float dp = getResources().getDisplayMetrics().density;
            book.setPivotX(book.getWidth() / 2f);
            book.setPivotY(book.getHeight());
            book.animate().translationY(pressed ? -14 * dp : 0f).rotation(pressed ? -3f : 0f).scaleX(pressed ? 1.04f : 1f).scaleY(pressed ? 1.04f : 1f)
                    .setDuration(pressed ? 160 : 320).setInterpolator(Motion.ARRIVE).start();
        }
    }

    // ── An empty shelf ───────────────────────────────────────────────────────

    /** Only a board, for something else to stand on (item_books_state). It fills the view's foot. */
    public static final class Board extends View {
        private final Paint wood = new Paint(), glow = new Paint(Paint.ANTI_ALIAS_FLAG), under = new Paint();
        private float u;

        public Board(@NonNull Context c, @Nullable AttributeSet a) {
            super(c, a);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            u = ReadingRoom.unit(w, getResources().getDisplayMetrics().density);
            wood.setShader(new LinearGradient(0, 0, 0, BOARD * u, new int[]{0xFF9A643F, 0xFF6B432C, 0xFF4A2D20, 0xFF2A1916}, new float[]{0, 2 / 13f, 10 / 13f, 1},
                    Shader.TileMode.CLAMP));
            under.setShader(new LinearGradient(0, 0, 0, 14 * u, 0x80000000, 0x00000000, Shader.TileMode.CLAMP));
            glow.setShader(new RadialGradient(0, 0, 1, 0x21E8A04C, 0x00E8A04C, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            plank(c, getWidth(), getHeight() - (BOARD + 14) * u, u, wood, under, glow);
        }
    }
}
