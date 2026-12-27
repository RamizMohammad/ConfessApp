package in.mohammad.ramiz.confess.ui.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.books.ReadingShelf;
import in.mohammad.ramiz.confess.data.drafts.Drafts;
import in.mohammad.ramiz.confess.data.model.Journey;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.repo.JourneyRepository;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.data.theme.SuperDark;
import in.mohammad.ramiz.confess.databinding.ViewPanelRowBinding;
import in.mohammad.ramiz.confess.databinding.ViewSidePanelBinding;
import in.mohammad.ramiz.confess.ui.books.BookOpening;
import in.mohammad.ramiz.confess.ui.books.ShelfActivity;
import in.mohammad.ramiz.confess.ui.components.GlassView;
import in.mohammad.ramiz.confess.ui.dm.MessagesActivity;
import in.mohammad.ramiz.confess.ui.journey.JourneyActivity;
import in.mohammad.ramiz.confess.ui.letty.LettyActivity;
import in.mohammad.ramiz.confess.ui.map.ConfessMapActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.search.SearchActivity;
import in.mohammad.ramiz.confess.ui.settings.SettingsActivity;
import in.mohammad.ramiz.confess.ui.stories.CloseFriendsActivity;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Behind Home's page. Nothing slides over the feed: the page itself moves aside, smaller and round at the
 * corners, and behind it is a quiet night with seven things at most:
 *
 *   my face (→ Me) · the ONE thing I left open (a draft, today's task, my book, or nothing) · the tab that isn't
 *   in the bottom bar, my Journey, the map · Super dark, Settings
 *
 * Rule: never show here what the bottom bar already has, and never a second card.
 *
 * Opens with a swipe to the right on the feed (SwipeGate hands the finger over) or a tap on Letty in the feed's
 * top bar; closes with a swipe to the left, a tap on the page at the side, or Back. Everything follows one number,
 * {@link #at}: 0 = the page covers all, 1 = it stands at the side.
 */
public final class SidePanel extends FrameLayout {

    /** What only Home can do. */
    public interface Host {
        /** Put this tab on the page, without gliding there. */
        void turnTo(@NonNull String tab);

        void compose(@Nullable String draftId);
    }

    private static final float SMALL = .86f, CORNER = 36, LIFT = 18, FAR = 26, LETTY_FAR = 40;
    /** Past this Letty wakes up. */
    private static final float NEAR = .82f;
    /** Where on the way each thing starts to come in, and how long it takes (parts of the way). */
    private static final float[] FROM = {.12f, .24f, .34f, .40f, .46f, .52f};
    private static final float TAKES = .42f;
    private static final long SETTLE_MS = 420, PICKED_MS = 460, DAY_MS = 24L * 60 * 60 * 1000;
    private static final Interpolator SETTLE = t -> 1f - (float) Math.pow(1f - t, 4);

    private final ViewSidePanelBinding b;
    private final View[] things;
    private final Edge edge;
    private final float dp;
    private final int slop;

    @Nullable private Host host;
    @Nullable private View page, pages;
    @Nullable private GlassView glass;

    private float at;
    /** 1 = the page's corners are round, 0 = square (a new screen is about to take its place). */
    private float round = 1f;
    private boolean awake, moving, picked;
    @Nullable private ValueAnimator settle;

    private float downX, downY, grabX, grabAt;
    private boolean dragging;
    @Nullable private VelocityTracker speed;

    /** What the panel was last filled with; when the Journey was last asked for. */
    @NonNull private String shows = "";
    private long journeyAt;
    private boolean nothing;

    public SidePanel(@NonNull Context context) {
        this(context, null);
    }

    public SidePanel(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        b = ViewSidePanelBinding.inflate(LayoutInflater.from(context), this);
        things = new View[]{b.you, b.open, b.leftOut.row, b.journey.row, b.map.row, b.buttons};
        edge = new Edge(context);
        setClipChildren(false);
        ViewCompat.setAccessibilityPaneTitle(this, context.getString(R.string.panel_cd));

        row(b.journey, R.drawable.ic_sparkles, R.string.panel_journey, () -> aside(JourneyActivity.class));
        row(b.map, R.drawable.ic_map_pin, R.string.panel_map, () -> aside(ConfessMapActivity.class));
        b.you.setOnClickListener(v -> turnTo(NavBar.ME));
        b.settings.setOnClickListener(v -> aside(SettingsActivity.class));
        b.superDark.setOnClickListener(v -> switchDark());

        ViewCompat.setOnApplyWindowInsetsListener(this, (v, all) -> {
            Insets bars = all.getInsets(WindowInsetsCompat.Type.systemBars());
            int foot = bars.bottom + Math.round(24 * dp);
            b.column.setPaddingRelative(b.column.getPaddingStart(), bars.top + Math.round(34 * dp), 0, b.column.getPaddingBottom());
            margin(b.buttons, foot);
            margin(b.scroll, foot + Math.round(52 * dp));
            return all;
        });
        apply();
    }

    private static void margin(@NonNull View v, int bottom) {
        MarginLayoutParams lp = (MarginLayoutParams) v.getLayoutParams();
        if (lp.bottomMargin == bottom) return;
        lp.bottomMargin = bottom;
        v.setLayoutParams(lp);
    }

    /** page: what moves aside; pages: the part of it that changes with the tab; glass: its bottom bar. */
    public void attach(@NonNull Host host, @NonNull View page, @NonNull View pages, @NonNull GlassView glass) {
        this.host = host;
        this.page = page;
        this.pages = pages;
        this.glass = glass;
        page.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner());
            }
        });
        ((ViewGroup) page.getParent()).addView(edge, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        apply();
    }

    public boolean isOpen() {
        return at > 0f || settle != null;
    }

    // ── Moving ─────────────────────────────────────────────────────────────

    private float corner() {
        return CORNER * dp * Math.min(1f, at) * round;
    }

    /** How far the page goes. anim/panel_open starts a picked screen in the same place. */
    private float way() {
        return Math.max(1f, getWidth() * getResources().getFraction(R.fraction.panel_shift, 1, 1));
    }

    public void open() {
        begin();
        to(1f, SETTLE_MS);
    }

    /** Already open the moment it's seen: the screen was only redrawn (Super dark). */
    public void openAtOnce() {
        begin();
        at = 1f;
        rest();
    }

    public void close() {
        if (isOpen()) to(0f, SETTLE_MS);
    }

    /** Home is covered by another screen (or is about to be): the page is back when you return. */
    public void shut() {
        stop();
        at = 0f;
        rest();
    }

    /** From shut: what it shows is up to date, and both sides are ready to move. */
    private void begin() {
        stop();
        if (at == 0f) {
            fill();
            askJourney();
            b.scroll.scrollTo(0, 0);
        }
        move();
    }

    private void to(float target, long ms) {
        stop();
        if (!Motion.enabled() || at == target) {
            at = target;
            rest();
            return;
        }
        move();
        ValueAnimator a = ValueAnimator.ofFloat(at, target);
        a.setDuration(ms);
        a.setInterpolator(SETTLE);
        a.addUpdateListener(x -> {
            at = (float) x.getAnimatedValue();
            apply();
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                if (settle != x) return;                           // the finger took it
                settle = null;
                if (at == 1f) Haptics.tick(getContext());
                rest();
            }
        });
        settle = a;
        a.start();
    }

    private void stop() {
        ValueAnimator a = settle;
        settle = null;
        if (a != null) a.cancel();
    }

    /** While it moves, the page, the night and everything on it are pictures that only slide, shrink and fade. */
    private void move() {
        if (moving) return;
        moving = true;
        if (glass != null) glass.hold(true);
        if (page != null) page.setLayerType(LAYER_TYPE_HARDWARE, null);
        b.night.setLayerType(LAYER_TYPE_HARDWARE, null);
        for (View v : things) v.setLayerType(LAYER_TYPE_HARDWARE, null);
        apply();
    }

    private void rest() {
        moving = false;
        round = 1f;
        if (page != null) page.setLayerType(LAYER_TYPE_NONE, null);
        if (glass != null) glass.hold(false);
        for (View v : things) v.setLayerType(LAYER_TYPE_NONE, null);
        if (at == 0f) {
            picked = false;
            b.night.setLayerType(LAYER_TYPE_NONE, null);           // give the picture's memory back
            if (pages != null) {
                pages.animate().cancel();
                pages.setAlpha(1f);
            }
        }
        apply();
    }

    private void apply() {
        boolean out = at > 0f || moving;
        setVisibility(out ? VISIBLE : INVISIBLE);
        setImportantForAccessibility(out ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        b.night.setTranslationX(-FAR * dp * (1f - at));
        b.letty.setTranslationX(-LETTY_FAR * dp * (1f - at));
        for (int i = 0; i < things.length; i++) {
            float q = Math.max(0f, Math.min(1f, (at - FROM[i]) / TAKES));
            things[i].setAlpha(q);
            things[i].setTranslationX(-FAR * dp * (1f - q));
        }
        wake(at > NEAR);

        View p = page;
        if (p == null) return;
        float size = 1f - (1f - SMALL) * at, x = way() * at;
        for (View v : new View[]{p, edge}) {
            v.setPivotX(0f);
            v.setPivotY(getHeight() / 2f);
            v.setScaleX(size);
            v.setScaleY(size);
            v.setTranslationX(x);
        }
        p.setClipToOutline(out);
        p.setElevation(LIFT * dp * at);
        p.invalidateOutline();
        p.setImportantForAccessibility(out ? IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS : IMPORTANT_FOR_ACCESSIBILITY_AUTO);
        edge.setVisibility(out ? VISIBLE : GONE);
        edge.invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        int across = Math.round(way());
        wide(b.column, across - Math.round(24 * dp));              // 24 free before the page
        apply();
    }

    private static void wide(@NonNull View v, int px) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp.width == px) return;
        lp.width = px;
        v.post(() -> v.setLayoutParams(lp));                       // not in the middle of a layout
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int bottom) {
        super.onLayout(changed, l, t, r, bottom);
        // Letty sits on the hill, wherever that is on this phone, and leaves when the words need the room
        float u = b.night.unit(), side = getWidth() / 390f;
        int x = Math.round(196 * side), y = Math.round(getHeight() - 180 * u);
        b.letty.layout(x, y, x + b.letty.getMeasuredWidth(), y + b.letty.getMeasuredHeight());
        b.letty.setVisibility(b.scroll.getTop() + b.column.getHeight() - b.column.getPaddingBottom() > y ? INVISIBLE : VISIBLE);
    }

    /** She sleeps until the page is aside, then waves once. In Super dark she sleeps on. */
    private void wake(boolean up) {
        if (up == awake || up && SuperDark.on(getContext())) return;
        awake = up;
        long ms = Motion.enabled() && isShown() ? 300 : 0;
        b.awake.animate().cancel();
        b.awake.animate().alpha(up ? 1f : 0f).setDuration(ms).start();
        b.asleep.animate().alpha(up ? 0f : 1f).setDuration(ms).start();
        b.awake.setRotation(0f);
        b.awake.setTranslationY(0f);
        if (!up || ms == 0) return;
        b.awake.setPivotX(b.awake.getWidth() / 2f);
        b.awake.setPivotY(b.awake.getHeight() * .95f);
        ObjectAnimator tilt = ObjectAnimator.ofFloat(b.awake, View.ROTATION, 0f, -8f, 6f, -3f, 0f);
        ObjectAnimator hop = ObjectAnimator.ofFloat(b.awake, View.TRANSLATION_Y, 0f, -3 * dp, 0f, 0f, 0f);
        for (ObjectAnimator a : new ObjectAnimator[]{tilt, hop}) {
            a.setStartDelay(100);
            a.setDuration(900);
            a.start();
        }
    }

    // ── The finger ───────────────────────────────────────────────────────────

    /** From here on the page follows this finger (SwipeGate, the page at the side, or the panel itself). */
    void grab(@NonNull MotionEvent e) {
        begin();
        dragging = true;
        grabX = e.getRawX();
        grabAt = at;
        if (speed != null) speed.recycle();
        speed = VelocityTracker.obtain();
        track(e);
    }

    void follow(@NonNull MotionEvent e) {
        track(e);
        at = Math.max(0f, Math.min(1f, grabAt + (e.getRawX() - grabX) / way()));
        apply();
    }

    void letGo(@NonNull MotionEvent e) {
        dragging = false;
        float v = 0f;
        if (speed != null) {
            track(e);
            speed.computeCurrentVelocity(1000);
            v = e.getActionMasked() == MotionEvent.ACTION_CANCEL ? 0f : speed.getXVelocity() / dp;
            speed.recycle();
            speed = null;
        }
        to(v > 400 || v > -400 && at > .42f ? 1f : 0f, SETTLE_MS);
    }

    /** On the screen, not on the view: the view moves with the finger. */
    private void track(@NonNull MotionEvent e) {
        if (speed == null) return;
        MotionEvent real = MotionEvent.obtain(e);
        real.setLocation(e.getRawX(), e.getRawY());
        speed.addMovement(real);
        real.recycle();
    }

    /** For the open panel and the page beside it: true once a sideways drag has begun. */
    private boolean drag(@NonNull MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                downY = e.getRawY();
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!dragging && !picked && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.3f) grab(e);
                else if (dragging) follow(e);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    letGo(e);
                    return true;
                }
                break;
            default:
        }
        return dragging;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return isOpen() && drag(e);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isOpen()) return false;
        drag(e);
        return true;
    }

    /** Over the page at the side: its thin light edge, and a tap or a drag there brings it back. */
    private final class Edge extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        Edge(@NonNull Context c) {
            super(c);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dp);
            line.setColor(0xFFFFFFFF);
            setTranslationZ((LIFT + 4) * dp);                      // over the page, whatever its height
            setOutlineProvider(null);
            setContentDescription(c.getString(R.string.panel_back_cd));
            setOnClickListener(v -> {
                if (!picked) close();
            });
            setVisibility(GONE);
        }

        @Override
        protected void onDraw(@NonNull Canvas c) {
            line.setAlpha(Math.round(255 * .09f * at));
            float r = corner(), half = dp / 2f;
            c.drawRoundRect(half, half, getWidth() - half, getHeight() - half, r, r, line);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            boolean was = dragging;
            if (drag(e) || was) {
                setPressed(false);
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
            return true;
        }
    }

    // ── Picking something ────────────────────────────────────────────────────

    /** Another tab: the page at the side turns into it, then comes back over everything. */
    private void turnTo(@NonNull String tab) {
        View p = pages;
        if (picked || host == null || p == null) return;
        picked = true;
        Haptics.tick(getContext());
        if (!Motion.enabled()) {
            host.turnTo(tab);
            shut();
            return;
        }
        p.animate().alpha(0f).setDuration(90).withEndAction(() -> {
            if (host != null) host.turnTo(tab);
            p.animate().alpha(1f).setDuration(110).start();
        }).start();
        postDelayed(() -> to(0f, PICKED_MS), 130);
    }

    /** Another screen: it comes in where the page stands (anim/panel_open), so the page's corners turn square first. */
    private void aside(@NonNull Class<? extends Activity> screen) {
        if (picked) return;
        picked = true;
        Haptics.tick(getContext());
        if (Motion.enabled()) {
            ValueAnimator a = ValueAnimator.ofFloat(1f, 0f);
            a.setDuration(120);
            a.addUpdateListener(x -> {
                round = (float) x.getAnimatedValue();
                apply();
            });
            a.start();
        }
        postDelayed(() -> Nav.fromPanel(getContext(), new Intent(getContext(), screen)), Motion.enabled() ? 130 : 0);
        covered(3000);
    }

    private int picks;

    /** Home shuts it once the new screen covers everything (onStop); this is for when that never comes. */
    private void covered(long ms) {
        int mine = ++picks;
        postDelayed(() -> {
            if (picked && at > 0f && mine == picks) {
                if (hasWindowFocus()) to(0f, SETTLE_MS); else shut();
            }
        }, ms);
    }

    private void compose(@Nullable String draftId) {
        if (picked || host == null) return;
        picked = true;
        host.compose(draftId);                                     // opens out of the button; see-through, so Home isn't told
        covered(700);
    }

    private void switchDark() {
        if (picked) return;
        Context c = getContext();
        boolean on = !SuperDark.on(c);
        picked = true;
        Haptics.click(c);
        SuperDark.set(c, on);
        colours();
        postDelayed(() -> {
            picked = false;
            if (!(c instanceof Activity)) return;
            Activity a = (Activity) c;
            if (!a.isFinishing() && !a.isDestroyed()) in.mohammad.ramiz.confess.ui.base.ThemeSwitch.recreate(a, b.superDark);   // comes back open
        }, 220);
    }

    // ── What it shows ────────────────────────────────────────────────────────

    /** Whispers waiting, for when they aren't in the bottom bar. */
    public void setUnread(int n) {
        if (b.leftOut.label.getText().equals(getContext().getString(R.string.panel_whispers))) count(n);
        unread = n;
    }

    private int unread;

    private void count(int n) {
        TextView v = b.leftOut.value;
        v.setVisibility(n > 0 ? VISIBLE : GONE);
        v.setText(n > 99 ? "99+" : String.valueOf(n));
        v.setBackgroundResource(R.drawable.bg_notif_count);
        v.setTextColor(0xFF1B1A20);
        v.setTextSize(13);
        v.setMinWidth(Math.round(24 * dp));
        v.setPadding(Math.round(6 * dp), Math.round(dp), Math.round(6 * dp), Math.round(dp));
    }

    /** Home is in front: get ready now, so that opening it only has to move. */
    public void refresh() {
        if (!isOpen()) fill();
    }

    private void fill() {
        Context c = getContext();
        Me me = SessionManager.get().cachedMe();
        String id = me == null ? null : me.id;
        List<String> bar = NavBar.order(c);
        Drafts.Draft draft = lastDraft(id);
        Journey j = JourneyRepository.last();
        Journey.Task task = draft == null ? todaysTask(j) : null;
        ReadingShelf.Entry book = draft == null && task == null ? openBook(id) : null;

        String now = (me == null ? "" : me.alias + me.avatar) + bar + SuperDark.on(c) + (j == null ? "" : j.day + "" + j.finished)
                + (draft != null ? draft.id + draft.updatedAt + when(draft.updatedAt)
                : task != null ? task.key + task.day : book != null ? book.bookId + book.at : "");
        if (now.equals(shows)) return;
        shows = now;

        b.face.setAvatar(me == null ? null : me.avatar);
        b.name.setText(me == null ? "" : me.alias);
        b.you.setContentDescription((me == null ? "" : me.alias + ", ") + c.getString(R.string.panel_your_page));

        nothing = draft == null && task == null && book == null;
        b.nothing.setVisibility(nothing ? VISIBLE : GONE);
        b.card.setVisibility(nothing ? GONE : VISIBLE);
        b.book.setVisibility(book != null ? VISIBLE : GONE);
        b.kind.setVisibility(book != null ? GONE : VISIBLE);
        b.words.setVisibility(book != null ? GONE : VISIBLE);
        b.worth.setVisibility(task != null ? VISIBLE : GONE);
        if (draft != null) {
            b.kind.setText(when(draft.updatedAt));
            b.words.setText(draft.text.trim());
            button(R.string.panel_draft_go, () -> compose(draft.id));
        } else if (task != null) {
            b.kind.setText(c.getString(R.string.panel_task, task.day));
            b.words.setText(task.title);
            b.worth.setText(c.getString(R.string.panel_task_worth, task.points));
            task(task.key);
        } else if (book != null) {
            b.cover.set(book.cover, book.title, book.alias);
            b.chapter.setText(c.getString(R.string.panel_book_chapter, book.chapterIndex, Math.max(book.chapterIndex, book.chapters)));
            b.writer.setVisibility(book.alias == null || book.alias.isEmpty() ? GONE : VISIBLE);
            b.writer.setText(c.getString(R.string.panel_book_by, book.alias));
            b.book.setContentDescription(book.title);
            button(R.string.panel_book_go, () -> {
                if (picked || !(c instanceof Activity)) return;
                picked = true;
                BookOpening.read((Activity) c, b.cover, book.bookId, 0);
                covered(4000);
            });
        }

        // The tab the bottom bar doesn't have (Letty only where she's real)
        b.leftOut.row.setVisibility(VISIBLE);
        b.leftOut.value.setVisibility(GONE);
        if (!bar.contains(NavBar.BOOKS)) row(b.leftOut, R.drawable.ic_book_open, R.string.panel_books, () -> aside(ShelfActivity.class));
        else if (!bar.contains(NavBar.MESSAGES)) {
            row(b.leftOut, R.drawable.ic_chats, R.string.panel_whispers, () -> aside(MessagesActivity.class));
            count(unread);
        } else if (NavBar.lettyReal() && !bar.contains(NavBar.LETTY)) {
            row(b.leftOut, R.drawable.ic_letty, R.string.panel_letty, () -> aside(LettyActivity.class));
        } else b.leftOut.row.setVisibility(GONE);

        day(j);
        colours();
    }

    private void day(@Nullable Journey j) {
        boolean on = j != null && !j.finished && j.today != null;
        b.journey.value.setVisibility(on ? VISIBLE : GONE);
        if (on) b.journey.value.setText(getContext().getString(R.string.panel_day, j.today.day));
    }

    private void row(@NonNull ViewPanelRowBinding r, @DrawableRes int icon, @StringRes int label, @NonNull Runnable go) {
        r.icon.setImageResource(icon);
        r.label.setText(label);
        r.row.setOnClickListener(v -> go.run());
    }

    private void button(@StringRes int words, @NonNull Runnable go) {
        b.go.setText(words);
        b.go.setOnClickListener(v -> go.run());
    }

    /** Super dark: the night goes black and the paper goes dark. */
    private void colours() {
        boolean dark = SuperDark.on(getContext());
        setBackgroundColor(dark ? 0xFF000000 : 0xFF121019);
        b.night.setAlpha(dark ? .34f : 1f);
        b.card.setBackgroundResource(dark ? R.drawable.bg_panel_card_dark : R.drawable.bg_panel_card);
        int words = dark ? 0xFFF3EDE2 : 0xFF1B1A20, small = dark ? 0xFFA29EAA : 0xFF5E5A57;
        for (TextView t : new TextView[]{b.words, b.chapter}) t.setTextColor(words);
        for (TextView t : new TextView[]{b.kind, b.worth, b.stopped, b.writer}) t.setTextColor(small);
        pill(b.superDark, dark);
        pill(b.settings, false);
        ViewCompat.setStateDescription(b.superDark, getContext().getString(dark ? R.string.settings_security_on : R.string.settings_security_off));
    }

    private static void pill(@NonNull com.google.android.material.button.MaterialButton v, boolean on) {
        int ink = on ? 0xFF1B1A20 : 0xFFECE8E1;
        v.setBackgroundTintList(ColorStateList.valueOf(on ? 0xFFEDE6DA : 0x1AFFFFFF));
        v.setTextColor(ink);
        v.setIconTint(ColorStateList.valueOf(ink));
    }

    // ── The one card ─────────────────────────────────────────────────────────

    /** The newest draft, if it's from the last seven days. */
    @Nullable
    private Drafts.Draft lastDraft(@Nullable String me) {
        Drafts.Draft best = null;
        for (Drafts.Draft d : Drafts.get(getContext()).list(me)) {
            if (d.text == null || d.text.trim().isEmpty()) continue;
            if (best == null || d.updatedAt > best.updatedAt) best = d;
        }
        return best != null && System.currentTimeMillis() - best.updatedAt < 7 * DAY_MS ? best : null;
    }

    @NonNull
    private String when(long then) {
        Calendar five = Calendar.getInstance();                    // this morning at five
        boolean early = five.get(Calendar.HOUR_OF_DAY) < 5;
        five.set(Calendar.HOUR_OF_DAY, 5);
        five.set(Calendar.MINUTE, 0);
        if (early) five.add(Calendar.DAY_OF_YEAR, -1);             // still up: the night belongs to the day before
        long dawn = five.getTimeInMillis();
        if (then >= dawn) return getContext().getString(R.string.panel_draft_today);
        if (then >= dawn - 9 * DAY_MS / 24) return getContext().getString(R.string.panel_draft_night);
        if (then >= dawn - DAY_MS) return getContext().getString(R.string.panel_draft_yesterday);
        return getContext().getString(R.string.panel_draft_day, new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(then)));
    }

    @Nullable
    private static Journey.Task todaysTask(@Nullable Journey j) {
        if (j == null || j.finished || j.today == null || j.today.done || j.weeks == null) return null;
        for (Journey.Week w : j.weeks) {
            if (w == null || w.tasks == null) continue;
            for (Journey.Task t : w.tasks) if (t != null && t.today && t.key != null && !Journey.DONE.equals(t.state)) return t;
        }
        return null;
    }

    /** The book I stopped in the middle of, in the last month. */
    @Nullable
    private ReadingShelf.Entry openBook(@Nullable String me) {
        for (ReadingShelf.Entry e : ReadingShelf.get(getContext(), me).recent()) {
            boolean end = e.chapterIndex >= e.chapters && e.chapterProgress > .95f;
            if (!end && e.bookId != null && System.currentTimeMillis() - e.at < 30 * DAY_MS) return e;
        }
        return null;
    }

    /** Where today's task gets done (the same places as in the Journey). */
    private void task(@NonNull String key) {
        switch (key) {
            case "post": button(R.string.panel_task_post, () -> compose(null)); break;
            case "story":
            case "story_sticker":
                button(R.string.panel_task_story, () -> {
                    if (picked) return;
                    picked = true;
                    Nav.composeStory(getContext());
                    covered(700);
                });
                break;
            case "follow": button(R.string.panel_task_people, () -> aside(SearchActivity.class)); break;
            case "close_friend": button(R.string.panel_task_friend, () -> aside(CloseFriendsActivity.class)); break;
            case "book_follow":
            case "book_read":
                button(R.string.panel_task_books, () -> {
                    if (NavBar.inBar(getContext(), NavBar.BOOKS)) turnTo(NavBar.BOOKS); else aside(ShelfActivity.class);
                });
                break;
            case "highlight": button(R.string.panel_task_me, () -> turnTo(NavBar.ME)); break;
            default: button(R.string.panel_task_feed, this::close);
        }
    }

    /** Opening the panel is when the Journey is asked for (it starts with that), at most every ten minutes. */
    private void askJourney() {
        long now = SystemClock.elapsedRealtime();
        if (JourneyRepository.last() != null && journeyAt > 0 && now - journeyAt < 10 * 60_000L) return;
        journeyAt = now;
        JourneyRepository.load(new ApiCallback<Journey>() {
            @Override public void onSuccess(Journey j) { journeyCame(); }
            @Override public void onError(ApiException e) { journeyAt = 0; }
        });
    }

    /** Never under somebody's finger: the card only changes when it said there was nothing. */
    private void journeyCame() {
        if (!isAttachedToWindow() || picked) return;
        if (moving) {
            postDelayed(this::journeyCame, 200);
            return;
        }
        if (at == 0f) {
            fill();
            return;
        }
        day(JourneyRepository.last());
        if (!nothing || todaysTask(JourneyRepository.last()) == null) return;
        b.open.animate().alpha(0f).setDuration(Motion.enabled() ? 140 : 0).withEndAction(() -> {
            fill();
            b.open.animate().alpha(at == 0f ? 0f : 1f).setDuration(Motion.enabled() ? 260 : 0).start();
        }).start();
    }
}
