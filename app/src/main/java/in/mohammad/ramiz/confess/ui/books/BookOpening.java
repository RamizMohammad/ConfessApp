package in.mohammad.ramiz.confess.ui.books;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import java.util.function.Supplier;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.ui.books.reader.ReaderPaper;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Opening a book: the cover lifts and turns on its spine, and the page under it comes up until it is
 * the whole screen. The reader starts the moment the page covers the screen, on the same paper, so
 * all that's left is for the words to appear. Back from the reader the same thing runs the other way:
 * the page goes back into the book and the cover closes over it.
 *
 * It lives on top of the page the book is on, and stays there (all paper) while the reader is open.
 */
@SuppressLint("ViewConstructor")
public final class BookOpening extends FrameLayout {

    private static final float LIFT = 220f, TOTAL = 900f;      // ms: the lift, then the opening
    private static final float BACK_SPEED = 1.5f;
    private static final float AJAR = -20f, OPEN = -158f;
    private static final Interpolator ARRIVE = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final Interpolator GROW = new PathInterpolator(0.4f, 0f, 0.1f, 1f);
    private static final Interpolator TURN = new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private final Activity host;
    private final FrameLayout book, door;
    private final View paper, inside;
    private final BookCoverView front;
    @Nullable private BookCoverView cover;
    @Nullable private Runnable start;
    @Nullable private ValueAnimator run;
    private float x, y, t;
    private boolean away;

    private BookOpening(@NonNull Activity host) {
        super(host);
        this.host = host;
        setId(R.id.book_opening);
        setClickable(true);                                    // nothing under it is tapped meanwhile
        setClipChildren(false);
        book = new FrameLayout(host);
        book.setClipChildren(false);
        paper = new View(host);
        door = new FrameLayout(host);
        door.setClipChildren(false);
        inside = new View(host);
        front = new BookCoverView(host);
        door.addView(front, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        door.addView(inside, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        book.addView(paper, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        book.addView(door, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(book);
    }

    /** Read {@code bookId} from {@code chapterNo} (0 = where I left off), out of its cover when it's on screen. */
    public static void read(@NonNull Activity host, @Nullable BookCoverView cover, @NonNull String bookId, int chapterNo) {
        ViewGroup page = host.findViewById(android.R.id.content);
        if (page != null && page.findViewById(R.id.book_opening) != null) return;     // already opening one
        if (page == null || !Motion.enabled() || !onScreen(cover)) {
            Nav.reader(host, bookId, chapterNo);
            return;
        }
        BookOpening o = new BookOpening(host);
        o.start = () -> Nav.readerFromCover(host, bookId, chapterNo);
        page.addView(o, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        o.lay(cover);
        o.play(TOTAL, 1f, null);
    }

    /**
     * The page is in front again: if a book was opened from it, close it. {@code where}: the book's
     * cover, asked for once the page has settled (its place may have changed); null = just fade.
     */
    public static void back(@NonNull Activity host, @NonNull Supplier<BookCoverView> where) {
        BookOpening o = host.findViewById(R.id.book_opening);
        if (o == null || !o.away) return;
        o.away = false;
        o.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            private int frames = 0;

            @Override
            public boolean onPreDraw() {
                if (++frames < 2) {                           // one frame for lists to lay out again
                    o.postInvalidateOnAnimation();
                    return true;
                }
                o.getViewTreeObserver().removeOnPreDrawListener(this);
                o.show();
                BookCoverView to = where.get();
                if (o.cover != null) o.cover.setVisibility(VISIBLE);
                if (onScreen(to)) {
                    o.lay(to);
                    o.play(0f, BACK_SPEED, o::gone);
                } else {
                    o.rest(1f);
                    o.animate().alpha(0f).setDuration(220).withEndAction(o::gone).start();
                }
                return true;
            }
        });
        o.invalidate();
    }

    private static boolean onScreen(@Nullable View v) {
        Rect seen = new Rect();
        return v != null && v.isAttachedToWindow() && v.isShown() && v.getWidth() > 0
                && v.getGlobalVisibleRect(seen) && seen.height() * 2 > v.getHeight();
    }

    /** The book in the overlay takes the place of {@code c}. */
    private void lay(@NonNull BookCoverView c) {
        cover = c;
        int[] at = new int[2], me = new int[2];
        c.getLocationOnScreen(at);
        ((View) getParent()).getLocationOnScreen(me);
        x = at[0] - me[0];
        y = at[1] - me[1];
        int w = c.getWidth(), h = c.getHeight();
        LayoutParams lp = new LayoutParams(w, h);
        lp.leftMargin = Math.round(x);
        lp.topMargin = Math.round(y);
        book.setLayoutParams(lp);
        front.copy(c);
        float d = getResources().getDisplayMetrics().density, r = w * 0.045f;
        int sheet = ReaderPaper.color(host);
        paper.setBackground(rounded(sheet, r));
        inside.setBackground(rounded(ColorUtils.blendARGB(sheet, 0xFF5A4630, 0.14f), r));
        book.setPivotX(w / 2f);
        book.setPivotY(h / 2f);
        door.setPivotX(0f);
        door.setPivotY(h / 2f);
        door.setCameraDistance(1300 * d);
        door.setOutlineProvider(front.getOutlineProvider());   // the shadow is the whole door's: a layer has no room for one
        door.setElevation(12 * d);
        door.setLayerType(LAYER_TYPE_HARDWARE, null);          // the cover turns as one picture
        c.setVisibility(INVISIBLE);
    }

    @NonNull
    private static GradientDrawable rounded(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadii(new float[]{r / 2, r / 2, r, r, r, r, r / 2, r / 2});
        return g;
    }

    private void play(float to, float speed, @Nullable Runnable done) {
        if (run != null) run.cancel();
        at(t);
        run = ValueAnimator.ofFloat(t, to);
        run.setDuration(Math.round(Math.abs(to - t) / speed));
        run.setInterpolator(new LinearInterpolator());         // each part has its own curve
        if (to == 0f) run.setStartDelay(120);                  // let the words go first
        run.addUpdateListener(a -> at((float) a.getAnimatedValue()));
        run.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(Animator a) {
                if (cancelled) return;
                begin();
                if (done != null) done.run();
            }
        });
        run.start();
    }

    /** One moment of it, {@code ms} from the start. */
    private void at(float ms) {
        t = ms;
        LayoutParams lp = (LayoutParams) book.getLayoutParams();
        View screen = (View) getParent();
        if (screen == null || lp.width <= 0) return;
        float lift = ARRIVE.getInterpolation(part(ms, 0, LIFT)), grow = GROW.getInterpolation(part(ms, LIFT, TOTAL));
        float turn = TURN.getInterpolation(part(ms, LIFT, TOTAL - 80));
        float w = screen.getWidth(), h = screen.getHeight();
        float full = Math.max(w / lp.width, h / lp.height) * 1.03f, s = 1f + 0.05f * lift;
        s += (full - s) * grow;
        book.setScaleX(s);
        book.setScaleY(s);
        float tx = (w / 2f - (lp.leftMargin + lp.width / 2f)) * grow, ty = (h / 2f - (lp.topMargin + lp.height / 2f)) * grow;
        book.setTranslationX(tx);
        book.setTranslationY(ty);
        float angle = AJAR * lift + (OPEN - AJAR) * turn;
        door.setRotationY(angle);
        boolean over = angle < -90f;                           // past upright: the inside of the cover
        front.setVisibility(over ? INVISIBLE : VISIBLE);
        inside.setVisibility(over ? VISIBLE : INVISIBLE);
        rest(1f - part(ms, LIFT, LIFT + 260));

        float cx = lp.leftMargin + lp.width / 2f + tx, cy = lp.topMargin + lp.height / 2f + ty;
        boolean all = cx - lp.width * s / 2 <= 0 && cx + lp.width * s / 2 >= w
                && cy - lp.height * s / 2 <= 0 && cy + lp.height * s / 2 >= h;
        if (all) begin();
    }

    /** The page has the whole screen: the reader takes over from here. */
    private void begin() {
        if (start == null) return;
        Runnable r = start;
        start = null;
        away = true;
        r.run();
    }

    /** The page the book is on. */
    private void rest(float alpha) {
        ViewGroup page = (ViewGroup) getParent();
        View under = page == null ? null : page.getChildAt(0);
        if (under == null || under == this) return;
        int layer = alpha > 0f && alpha < 1f ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;   // fades as one picture
        if (under.getLayerType() != layer) under.setLayerType(layer, null);
        under.setAlpha(alpha);
        under.setVisibility(alpha > 0f ? VISIBLE : INVISIBLE);                          // nothing to draw behind the paper
    }

    /** On screen again (still clear), so its cover can be found. */
    private void show() {
        ViewGroup page = (ViewGroup) getParent();
        if (page != null && page.getChildAt(0) != this) page.getChildAt(0).setVisibility(VISIBLE);
    }

    private void gone() {
        rest(1f);
        if (cover != null) cover.setVisibility(VISIBLE);
        ViewGroup page = (ViewGroup) getParent();
        if (page != null) page.removeView(this);
    }

    private static float part(float v, float from, float to) {
        return Math.max(0f, Math.min(1f, (v - from) / (to - from)));
    }

    @Override
    protected void onDetachedFromWindow() {
        if (run != null) run.cancel();
        super.onDetachedFromWindow();
    }
}
