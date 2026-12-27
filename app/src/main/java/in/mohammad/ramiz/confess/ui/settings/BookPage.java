package in.mohammad.ramiz.confess.ui.settings;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ViewRoomRowBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomSizeBinding;
import in.mohammad.ramiz.confess.databinding.ViewRoomThemeBinding;
import in.mohammad.ramiz.confess.ui.books.reader.OpenBook;
import in.mohammad.ramiz.confess.ui.books.reader.ReaderPrefs;
import in.mohammad.ramiz.confess.ui.books.reader.ReaderSettingsSheet;
import in.mohammad.ramiz.confess.ui.components.FontPicker;
import in.mohammad.ramiz.confess.ui.components.SmoothSlider;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * The shelf: a book comes off it and lies open over the rows ({@link OpenBook}), and shows every change at once. The
 * settings are the reader's own ({@link ReaderPrefs}); while reading, "Aa" opens the same ones as a sheet.
 */
final class BookPage extends RoomPage {

    private static final int[] PAPER = {ReaderPrefs.THEME_PAPER, ReaderPrefs.THEME_SEPIA, ReaderPrefs.THEME_NIGHT},
            PAPER_NAMES = {R.string.room_book_paper, R.string.room_book_sepia, R.string.room_book_night},
            PAPER_COLORS = {R.color.reader_paper_bg, R.color.reader_sepia_bg, R.color.reader_night_bg},
            PAPER_INKS = {R.color.reader_paper_ink, R.color.reader_sepia_ink, R.color.reader_night_ink};
    private static final int[] TURNS = {ReaderPrefs.TURN_CURL, ReaderPrefs.TURN_SLIDE, ReaderPrefs.TURN_INSTANT};
    private static final PathInterpolator MOVE = new PathInterpolator(.4f, 0f, .2f, 1f);

    private ReaderPrefs prefs;
    private final OpenBook book;
    private final ViewRoomThemeBinding[] papers = new ViewRoomThemeBinding[PAPER.length];
    private final ViewRoomSizeBinding size;
    private final FontPicker fonts;
    private final Choice spacing, turns;
    private final ViewRoomRowBinding lines, edge, keys, asPhone;
    private final FrameLayout fold;
    private final SmoothSlider light;
    @Nullable private ObjectAnimator fading;
    @Nullable private ValueAnimator folding;

    BookPage(@NonNull SettingsActivity a) {
        super(a, RoomView.BOOK);
        prefs = ReaderPrefs.load(a);
        book = new OpenBook(a, prefs);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(180), Gravity.TOP);
        at.setMargins(px(26), 0, px(26), 0);
        book.setLayoutParams(at);

        LinearLayout p = airy();
        LinearLayout three = new LinearLayout(a);
        for (int i = 0; i < PAPER.length; i++) {
            int which = PAPER[i];
            ViewRoomThemeBinding t = papers[i] = ViewRoomThemeBinding.inflate(LayoutInflater.from(a), three, false);
            t.name.setText(PAPER_NAMES[i]);
            t.sample.setTextColor(ContextCompat.getColor(a, PAPER_INKS[i]));
            t.tile.setContentDescription(a.getString(PAPER_NAMES[i]));
            t.tile.setOnClickListener(v -> {
                if (prefs.theme == which) return;
                Haptics.tick(a);
                prefs.theme = which;
                changed();
                papers();
            });
            if (i > 0) ((LinearLayout.LayoutParams) t.tile.getLayoutParams()).setMarginStart(px(6));
            three.addView(t.tile);
        }
        below(p, three, 0);
        name(R.string.room_book_page, three);

        p = airy();
        size = ViewRoomSizeBinding.inflate(LayoutInflater.from(a));
        size.smaller.setOnClickListener(v -> resize(-1));
        size.bigger.setOnClickListener(v -> resize(1));
        beside(p, R.string.room_text_size, size.getRoot());
        spacing = choice(new int[]{R.string.room_lines_close, R.string.room_lines_normal, R.string.room_lines_airy}, prefs.spacing, i -> {
            prefs.spacing = i;
            changed();
        });
        line(p, R.string.room_lines, spacing.view);
        fonts = new FontPicker(a);
        fonts.paper();
        fonts.setListener(f -> {
            prefs.font = f;
            changed();
        });
        typefaces(p, fonts);

        p = airy();
        turns = choice(new int[]{R.string.room_book_curls, R.string.room_book_slides, R.string.room_book_at_once}, index(TURNS, prefs.turn), i -> {
            prefs.turn = TURNS[i];
            changed();
            book.turn();                                           // this is how
        });
        line(p, R.string.room_book_turns, turns.view);

        p = plate();
        lines = toggle(p, R.drawable.ic_contents, R.string.room_book_lines, R.string.room_book_lines_sub, () -> {
            prefs.lines = !prefs.lines;
            switched();
        });
        edge = toggle(p, R.drawable.ic_align_left, R.string.room_book_edge, R.string.room_book_edge_sub, () -> {
            prefs.justify = !prefs.justify;
            switched();
        });
        keys = toggle(p, R.drawable.ic_smartphone, R.string.room_book_keys, 0, () -> {
            prefs.volumeKeys = !prefs.volumeKeys;
            switched();
        });

        p = plate();
        asPhone = toggle(p, R.drawable.ic_lightbulb, R.string.room_book_light, R.string.room_book_light_sub, () -> {
            prefs.brightness = prefs.brightness < 0 ? ReaderSettingsSheet.systemBrightness(a) : -1;
            switched();
            unfold(true);
        });
        light = new SmoothSlider(a);
        light.setContentDescription(a.getString(R.string.room_book_light_how));
        light.setListener((v, done) -> {
            if (prefs.brightness < 0) return;
            prefs.brightness = Math.round(v * 100);
            changed();
        });
        LinearLayout ends = new LinearLayout(a);
        ends.setGravity(Gravity.CENTER_VERTICAL);
        ends.setPadding(px(16), 0, px(16), px(10));
        ends.addView(text(R.string.room_book_soft, R.style.TextAppearance_Confess_Support, R.color.text_secondary));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(px(8));
        lp.setMarginEnd(px(8));
        ends.addView(light, lp);
        ends.addView(text(R.string.room_book_bright, R.style.TextAppearance_Confess_Support, R.color.text_secondary));
        fold = new FrameLayout(a);
        fold.addView(ends, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        p.addView(fold, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        door(plate(), R.drawable.ic_type, R.string.room_book_tone, R.string.room_book_tone_sub, () -> a.go(RoomView.LOOK));
        render();
    }

    private static int index(@NonNull int[] of, int what) {
        for (int i = 0; i < of.length; i++) if (of[i] == what) return i;
        return 0;
    }

    /** They may have been changed while reading; the paper on the page before this. */
    @Override
    protected void onResume() {
        prefs = ReaderPrefs.load(a);
        render();
    }

    private void render() {
        papers();
        sized();
        spacing.set(prefs.spacing);
        turns.set(index(TURNS, prefs.turn));
        fonts.select(prefs.font, false);
        switches();
        if (prefs.brightness >= 0) light.setValue(prefs.brightness / 100f);
        unfold(false);
        book.update(prefs);
    }

    private void changed() {
        prefs.save(a);
        book.update(prefs);
    }

    private void switched() {
        Haptics.tick(a);
        changed();
        switches();
    }

    private void switches() {
        turn(lines, prefs.lines);
        turn(edge, prefs.justify);
        turn(keys, prefs.volumeKeys);
        turn(asPhone, prefs.brightness < 0);
    }

    private void resize(int by) {
        prefs.sizeSp = Math.max(ReaderPrefs.MIN_SIZE, Math.min(ReaderPrefs.MAX_SIZE, prefs.sizeSp + by));
        Haptics.tick(a);
        changed();
        sized();
    }

    private void sized() {
        size.size.setText(String.valueOf(prefs.sizeSp));
        size.smaller.setEnabled(prefs.sizeSp > ReaderPrefs.MIN_SIZE);
        size.bigger.setEnabled(prefs.sizeSp < ReaderPrefs.MAX_SIZE);
    }

    /** The chosen paper has a ring around it. */
    private void papers() {
        for (int i = 0; i < papers.length; i++) {
            boolean on = PAPER[i] == prefs.theme;
            GradientDrawable paper = new GradientDrawable(), ring = new GradientDrawable();
            paper.setColor(ContextCompat.getColor(a, PAPER_COLORS[i]));
            paper.setCornerRadius(13 * dp);
            paper.setStroke(Math.max(1, px(1)), 0x1FFFFFFF);
            ring.setCornerRadius(17 * dp);
            if (on) ring.setStroke(px(2), ColorStateList.valueOf(ContextCompat.getColor(a, R.color.amber)));
            papers[i].sample.setBackground(new LayerDrawable(new android.graphics.drawable.Drawable[]{ring, new InsetDrawable(paper, px(4))}));
            papers[i].name.setTextColor(ContextCompat.getColor(a, on ? R.color.text_primary : R.color.text_secondary));
            papers[i].tile.setSelected(on);
        }
    }

    /** Its own light: the slider comes out from under the switch. */
    private void unfold(boolean animate) {
        boolean open = prefs.brightness >= 0;
        if (open) light.setValue(prefs.brightness / 100f);
        if (folding != null) folding.cancel();
        ViewGroup.LayoutParams lp = fold.getLayoutParams();
        View in = fold.getChildAt(0);
        if (!animate || !Motion.enabled() || fold.getWidth() == 0) {
            fold.setVisibility(open ? View.VISIBLE : View.GONE);
            fold.setAlpha(1f);
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            fold.setLayoutParams(lp);
            return;
        }
        int was = fold.getVisibility() == View.VISIBLE ? fold.getHeight() : 0;
        in.measure(View.MeasureSpec.makeMeasureSpec(((View) fold.getParent()).getWidth(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int tall = in.getMeasuredHeight(), to = open ? tall : 0;
        fold.setVisibility(View.VISIBLE);
        ValueAnimator v = folding = ValueAnimator.ofInt(was, to);
        v.setDuration(340);
        v.setInterpolator(MOVE);
        v.addUpdateListener(x -> {
            lp.height = Math.max(1, (int) x.getAnimatedValue());
            fold.setAlpha(Math.min(1f, lp.height / (float) Math.max(1, tall)));
            fold.setLayoutParams(lp);
            if (x.getAnimatedFraction() == 1f && !open) fold.setVisibility(View.GONE);
        });
        v.start();
    }

    // ── The book ─────────────────────────────────────────────────────────────

    @NonNull
    @Override
    protected View front() {
        return book;
    }

    @Override
    protected float frontTall() {
        return 182;
    }

    /** From its place on the shelf into the hands, and back. */
    @Override
    protected void showFront(boolean in, boolean animate) {
        View v = book;
        v.animate().cancel();
        if (fading != null) fading.cancel();
        if (in) book.update(prefs);                                // the paper may be darker now
        float x = px(-32), y = px(-60), wide = .1f, tall = .3f, lean = -3f;
        if (!animate || !Motion.enabled()) {
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setRotation(0f);
            v.setAlpha(in ? 1f : 0f);
            v.setVisibility(in ? View.VISIBLE : View.INVISIBLE);
            return;
        }
        if (in && v.getVisibility() != View.VISIBLE) {
            v.setTranslationX(x);
            v.setTranslationY(y);
            v.setScaleX(wide);
            v.setScaleY(tall);
            v.setRotation(lean);
            v.setAlpha(0f);
        }
        v.setVisibility(View.VISIBLE);
        v.animate().translationX(in ? 0 : x).translationY(in ? 0 : y).scaleX(in ? 1 : wide).scaleY(in ? 1 : tall).rotation(in ? 0 : lean)
                .setStartDelay(in ? 80 : 0).setDuration(in ? 620 : 500).setInterpolator(MOVE).withLayer().withEndAction(() -> {
                    if (a.at() != id) v.setVisibility(View.INVISIBLE);
                }).start();
        fading = ObjectAnimator.ofFloat(v, View.ALPHA, in ? 1f : 0f);
        fading.setStartDelay(in ? 180 : 100);
        fading.setDuration(in ? 140 : 160);
        fading.start();
    }
}
