package in.mohammad.ramiz.confess.ui.me;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Formats;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Post;
import in.mohammad.ramiz.confess.data.theme.ThemeTokens;
import in.mohammad.ramiz.confess.databinding.ItemMeFirstLetterBinding;
import in.mohammad.ramiz.confess.databinding.ItemMeLetterBinding;
import in.mohammad.ramiz.confess.ui.components.MoodColors;
import in.mohammad.ramiz.confess.ui.components.PaperTone;
import in.mohammad.ramiz.confess.ui.components.ReadingFonts;
import in.mohammad.ramiz.confess.ui.feed.CardText;
import in.mohammad.ramiz.confess.ui.feed.Moods;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * My letters on Me, newest on top. Swipe one away and it goes to the back; the next comes forward.
 * Three cards are enough for any number of letters: the one that left is filled with the next one behind.
 * Always as tall as one card and its two edges, so nothing under it moves.
 *
 * Each card stands at a place from 0 (on top) to 3 (behind everything, not there yet); {@link #stand}
 * turns a place into how it looks, and one animator moves them all.
 */
public class LettersPile extends FrameLayout {

    public interface Listener {
        void onOpen(@NonNull Post post);

        void onWrite();

        /** The last letters that are here are coming up: more, please. */
        void onNearEnd();
    }

    private static final int CARDS = 3;
    private static final float STEP_DP = 12f;
    private static final long OUT_MS = 300, WAIT_MS = 90, FORWARD_MS = 420;
    private static final PathInterpolator OUT = new PathInterpolator(.4f, 0f, .8f, .5f), FORWARD = new PathInterpolator(.4f, 0f, .2f, 1f);

    private final float dp, slop;
    /** Front first. */
    private final List<ItemMeLetterBinding> cards = new ArrayList<>();
    private final ItemMeFirstLetterBinding first;
    private final List<Post> posts = new ArrayList<>();
    private int total, at;
    private boolean blank = true;
    @Nullable private String shown;
    @Nullable private Listener listener;
    @Nullable private ValueAnimator moving;

    private float downX, downY;
    private boolean dragging;
    @Nullable private VelocityTracker speed;

    public LettersPile(@NonNull Context c, @Nullable AttributeSet a) {
        super(c, a);
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setClipChildren(false);
        setClipToPadding(false);
        setPadding(0, 0, 0, Math.round(2 * STEP_DP * dp));
        LayoutInflater inf = LayoutInflater.from(c);
        for (int i = 0; i < CARDS; i++) {
            ItemMeLetterBinding b = ItemMeLetterBinding.inflate(inf, this, false);
            paper(b.getRoot());
            addView(b.getRoot());
            cards.add(b);
            ViewCompat.addAccessibilityAction(b.getRoot(), c.getString(R.string.cd_me_letter_next), (v, x) -> {
                if (posts.size() < 2) return false;
                swipe(-1);
                return true;
            });
        }
        first = ItemMeFirstLetterBinding.inflate(inf, this, false);
        paper(first.getRoot());
        first.getRoot().setVisibility(GONE);
        first.write.setOnClickListener(v -> {
            if (listener != null) listener.onWrite();
        });
        addView(first.getRoot());
        rest();
    }

    private void paper(@NonNull View v) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(getResources().getDimension(R.dimen.radius_card));
        g.setColor(PaperTone.paper(getContext()));
        v.setBackground(g);
        v.setOutlineSpotShadowColor(Color.BLACK);
        v.setOutlineAmbientShadowColor(Color.BLACK);
    }

    public void setListener(@Nullable Listener l) {
        listener = l;
    }

    // ── What's on it ─────────────────────────────────────────────────────────

    /** Nothing known yet: dark cards, or none at all when there is nothing to wait for. */
    public void waiting() {
        if (!posts.isEmpty()) return;
        blank = true;
        first.getRoot().setVisibility(GONE);
        rest();
    }

    /** @param total how many letters there are, also those that aren't here yet */
    public void show(@NonNull List<Post> list, int total) {
        StringBuilder is = new StringBuilder().append(total).append(java.time.LocalDate.now());
        for (Post p : list) is.append(p.postId).append('.').append(p.likeCount).append('.').append(p.commentCount).append(' ');
        if (!blank && is.toString().equals(shown)) return;        // nothing new: whatever is moving goes on
        shown = is.toString();
        String top = posts.isEmpty() ? null : posts.get(at).postId;
        settle();
        posts.clear();
        posts.addAll(list);
        this.total = Math.max(total, posts.size());
        blank = false;
        at = 0;
        for (int i = 0; top != null && i < posts.size(); i++) {      // the one being read stays on top
            if (top.equals(posts.get(i).postId)) at = i;
        }
        first.getRoot().setVisibility(posts.isEmpty() ? VISIBLE : GONE);
        setPadding(0, 0, 0, posts.size() == 1 || posts.isEmpty() ? 0 : Math.round((Math.min(CARDS, posts.size()) - 1) * STEP_DP * dp));
        rest();
    }

    /** The letters I just let go of come down on top. */
    public void land() {
        if (posts.isEmpty()) return;
        settle();
        at = 0;
        rest();
        if (!Motion.enabled()) return;
        View v = cards.get(0).getRoot();
        v.setTranslationY(-64 * dp);
        v.setAlpha(0f);
        v.animate().translationY(0f).alpha(1f).setDuration(420).setInterpolator(Motion.ARRIVE).start();
    }

    /** The reader's paper, text or font changed. */
    public void redraw() {
        paper(first.getRoot());
        rest();
    }

    @Nullable
    private Post post(int back) {
        return posts.isEmpty() ? null : posts.get((at + back) % posts.size());
    }

    /** How many cards are in the pile now. */
    private int depth() {
        return blank ? CARDS : Math.min(CARDS, posts.size());
    }

    private void fill(@NonNull ItemMeLetterBinding b, @Nullable Post p, int back) {
        Context c = getContext();
        b.words.setVisibility(p == null ? INVISIBLE : VISIBLE);
        if (p == null) {
            b.getRoot().setContentDescription(null);
            b.getRoot().setOnClickListener(null);
            b.getRoot().setClickable(false);
            return;
        }
        CharSequence when = Formats.ago(c, p.createdAt);
        b.when.setText(when);
        boolean mood = Moods.known(p.mood), letter = p.letterTo != null && !p.letterTo.trim().isEmpty();
        b.feeling.setText(mood ? c.getString(Moods.label(p.mood)) : letter ? c.getString(R.string.letter_unsent) : "");
        b.feeling.setTextColor(mood ? MoodColors.moodInk(c, p.mood) : PaperTone.meta(c));
        b.to.setVisibility(letter ? VISIBLE : GONE);
        if (letter) b.to.setText(c.getString(R.string.letter_to, p.letterTo.trim()));
        String text = p.text == null || p.text.trim().isEmpty() ? c.getString(p.voice != null ? R.string.voice_a : R.string.me_letter_gif) : p.text.trim();
        b.text.setText(text);
        type(b.text);
        b.text.setMinLines(letter ? 2 : 3);
        b.text.setMaxLines(letter ? 2 : 3);
        String felt = Formats.count(p.likeCount), answers = Formats.count(p.commentCount);
        b.felt.setText(felt);
        b.answers.setText(answers);
        String place = c.getString(R.string.me_letter_place, (at + back) % posts.size() + 1, Formats.count(total));
        b.place.setText(place);
        PaperTone.apply(b.getRoot());
        b.getRoot().setContentDescription(c.getString(R.string.cd_me_letter, when, text, felt, answers, place));
        b.getRoot().setOnClickListener(v -> {
            if (listener != null && cards.get(0) == b && moving == null) listener.onOpen(p);
        });
    }

    /** The font confessions are read in; a little smaller than on Home, so three lines always fit. */
    private void type(@NonNull TextView t) {
        int font = CardText.font(getContext());
        float sp = 19 * ReadingFonts.scale(font);
        t.setTypeface(ReadingFonts.typeface(getContext(), font));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineHeight(Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp * 1.4f, getResources().getDisplayMetrics())));
    }

    // ── Where a card stands ──────────────────────────────────────────────────

    /** 0 = on top, 1 and 2 = the edges under it, 3 = behind them and not to be seen. */
    private void stand(@NonNull ItemMeLetterBinding b, float place) {
        View v = b.getRoot();
        v.setPivotX(getWidth() / 2f);                        // all of them are as large as the pile lets them be
        v.setPivotY(getHeight() - getPaddingBottom());
        float scale = 1f - .05f * place;
        v.setTranslationX(0f);
        v.setRotation(0f);
        v.setTranslationY(STEP_DP * dp * place);
        v.setScaleX(scale);
        v.setScaleY(scale);
        v.setAlpha(Math.max(0f, Math.min(1f, 3f - place)));
        v.setTranslationZ((3f - Math.min(3f, place)) * 3 * dp);
        b.words.setAlpha(Math.max(0f, 1f - 1.8f * place));
        int paper = PaperTone.paper(getContext());
        float dark = (blank ? .72f : 0f) + (place <= 1f ? .11f * place : .11f + .17f * (place - 1f)) * (blank ? .5f : 1f);
        GradientDrawable g = (GradientDrawable) v.getBackground();
        g.setColor(ColorUtils.blendARGB(paper, Color.BLACK, Math.min(1f, dark)));
        g.setStroke(ThemeTokens.superDark() ? Math.max(1, Math.round(dp)) : 0, 0x1AFFFFFF);
    }

    /** Everything in its place, with its own words. */
    private void rest() {
        int n = depth();
        for (int i = 0; i < CARDS; i++) {
            ItemMeLetterBinding b = cards.get(i);
            b.getRoot().setVisibility(i < n ? VISIBLE : GONE);
            if (i >= n) continue;
            fill(b, blank ? null : post(i), i);
            stand(b, i);
            b.getRoot().setImportantForAccessibility(i == 0 && !blank ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    /** Whatever is moving is there now. */
    private void settle() {
        if (moving != null) moving.end();
        View v = cards.get(0).getRoot();
        v.animate().cancel();
        dragging = false;
    }

    // ── Swiping ──────────────────────────────────────────────────────────────

    private void swipe(int side) {
        if (posts.size() < 2 || moving != null) return;
        int n = depth();
        ItemMeLetterBinding top = cards.get(0);
        View v = top.getRoot();
        v.animate().cancel();
        Haptics.tick(getContext());
        float x0 = v.getTranslationX(), y0 = v.getTranslationY(), r0 = v.getRotation();
        float x1 = side * (getWidth() + 90 * dp), y1 = 34 * dp, r1 = side * 10f;
        cards.remove(0);
        cards.add(n - 1, top);                               // from now on it is the last of the pile
        at = (at + 1) % posts.size();
        if (listener != null && at >= posts.size() - 4) listener.onNearEnd();
        if (!Motion.enabled()) {
            rest();
            return;
        }
        v.setTranslationZ(12 * dp);
        long all = WAIT_MS + FORWARD_MS;
        boolean[] behind = {false};
        ValueAnimator a = ValueAnimator.ofFloat(0f, all);
        a.setInterpolator(null);
        a.setDuration(all);
        a.addUpdateListener(x -> {
            float ms = (float) x.getAnimatedValue();
            float go = FORWARD.getInterpolation(Math.max(0f, Math.min(1f, (ms - WAIT_MS) / FORWARD_MS)));
            for (int i = 0; i < n - 1; i++) stand(cards.get(i), i + 1 - go);
            if (ms < OUT_MS) {
                float p = OUT.getInterpolation(ms / OUT_MS);
                v.setTranslationX(x0 + (x1 - x0) * p);
                v.setTranslationY(y0 + (y1 - y0) * p);
                v.setRotation(r0 + (r1 - r0) * p);
                return;
            }
            if (!behind[0]) {
                behind[0] = true;
                fill(top, post(n - 1), n - 1);
            }
            stand(top, 3f - (4f - n) * Math.min(1f, (ms - OUT_MS) / (all - OUT_MS)));
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                moving = null;
                rest();
            }
        });
        moving = a;
        a.start();
    }

    /** Home's pager and the side panel leave a finger alone that comes down here. */
    @Override
    public boolean canScrollHorizontally(int direction) {
        return posts.size() > 1;
    }

    private boolean begins(@NonNull MotionEvent e) {
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (posts.size() < 2 || moving != null || Math.abs(dx) < slop || Math.abs(dx) < Math.abs(dy) * 1.2f) return false;
        dragging = true;
        downX = e.getX();
        cards.get(0).getRoot().animate().cancel();
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) down(e);
        return e.getActionMasked() == MotionEvent.ACTION_MOVE && !dragging ? begins(e) : dragging;
    }

    private void down(@NonNull MotionEvent e) {
        downX = e.getX();
        downY = e.getY();
        dragging = false;
        if (speed != null) speed.recycle();
        speed = VelocityTracker.obtain();
        speed.addMovement(e);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (speed != null) speed.addMovement(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                return posts.size() > 1;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && !begins(e)) return true;
                View v = cards.get(0).getRoot();
                float dx = e.getX() - downX;
                v.setTranslationX(dx);
                v.setRotation(dx / dp / 40f);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) return true;
                dragging = false;
                float vx = 0f;
                if (speed != null) {
                    speed.computeCurrentVelocity(1000);
                    vx = speed.getXVelocity();
                    speed.recycle();
                    speed = null;
                }
                View top = cards.get(0).getRoot();
                float x = top.getTranslationX();
                boolean away = e.getActionMasked() == MotionEvent.ACTION_UP
                        && (Math.abs(x) > 70 * dp || Math.abs(vx) > 700 * dp && Math.signum(vx) == Math.signum(x));
                if (away) swipe(x < 0 ? -1 : 1);
                else top.animate().translationX(0f).rotation(0f).setDuration(300).setInterpolator(Motion.ARRIVE).start();
                return true;
            default:
                return true;
        }
    }

    // ── Size ─────────────────────────────────────────────────────────────────

    /** Every card as tall as the tallest: a letter "to" someone has one line more. */
    @Override
    protected void onMeasure(int ws, int hs) {
        super.onMeasure(ws, hs);
        int tall = 0;
        for (ItemMeLetterBinding b : cards) if (b.getRoot().getVisibility() != GONE) tall = Math.max(tall, b.getRoot().getMeasuredHeight());
        if (tall == 0) return;
        int w = MeasureSpec.makeMeasureSpec(cards.get(0).getRoot().getMeasuredWidth(), MeasureSpec.EXACTLY), h = MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY);
        for (ItemMeLetterBinding b : cards) if (b.getRoot().getVisibility() != GONE) b.getRoot().measure(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        post(() -> {
            if (moving != null || dragging) return;
            for (int i = 0; i < depth(); i++) stand(cards.get(i), i);      // turns and shrinks around its own middle
        });
    }

    @Override
    protected void onDetachedFromWindow() {
        settle();
        super.onDetachedFromWindow();
    }

    @NonNull
    List<Post> posts() {
        return Collections.unmodifiableList(posts);
    }
}
