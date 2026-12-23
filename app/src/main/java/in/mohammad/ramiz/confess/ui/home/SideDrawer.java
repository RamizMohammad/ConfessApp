package in.mohammad.ramiz.confess.ui.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import in.mohammad.ramiz.confess.data.theme.SuperDark;
import in.mohammad.ramiz.confess.ui.components.AuraAvatarView;
import in.mohammad.ramiz.confess.ui.journey.JourneyPill;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * Home's side drawer. No button for it: a swipe to the right on the feed pulls it out (SwipeGate
 * hands the finger over), it follows the finger and settles open or shut by distance and speed.
 * Open, a swipe left on it, a tap on the dim pages or Back closes it.
 *
 * Inside: you (tap → your profile), today's Journey task, then Pages · Quick settings · More.
 */
public class SideDrawer extends FrameLayout {

    /** Home's tabs ("feed" · "books" · "me"). */
    public interface Host {
        void openTab(@NonNull String which);
    }

    private static final long SETTLE_MS = 260;

    private View scrim;
    private FrameLayout panel;
    private LinearLayout menu;
    private AuraAvatarView avatar;
    private TextView alias, footer, journeyText, journeyPoints;
    private View journey, meRow;
    @Nullable private Host host;

    private float progress;                 // 0 shut · 1 open
    @Nullable private ValueAnimator settle;
    private final float density;
    private final int touchSlop, minFling;

    // Closing by dragging the open panel
    private float downX, downY;
    private boolean closingDrag;
    @Nullable private VelocityTracker velocity;
    private final List<View> rows = new ArrayList<>();

    public SideDrawer(@NonNull Context context) {
        this(context, null);
    }

    public SideDrawer(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        density = getResources().getDisplayMetrics().density;
        ViewConfiguration vc = ViewConfiguration.get(context);
        touchSlop = vc.getScaledTouchSlop();
        minFling = Math.round(420 * density);
        LayoutInflater.from(context).inflate(R.layout.view_side_drawer, this, true);
        scrim = findViewById(R.id.drawerScrim);
        panel = findViewById(R.id.drawerPanel);
        menu = findViewById(R.id.drawerMenu);
        avatar = findViewById(R.id.drawerAvatar);
        alias = findViewById(R.id.drawerAlias);
        footer = findViewById(R.id.drawerFooter);
        journey = findViewById(R.id.drawerJourney);
        journeyText = findViewById(R.id.drawerJourneyText);
        journeyPoints = findViewById(R.id.drawerJourneyPoints);
        meRow = findViewById(R.id.drawerMe);
        scrim.setOnClickListener(v -> close(true));
        meRow.setOnClickListener(v -> go(() -> {
            if (host != null) host.openTab("me");
        }));
        EdgeInsets.padTop(findViewById(R.id.drawerContent));
        EdgeInsets.padBottom(findViewById(R.id.drawerScroll), false);
        footer.setText(context.getString(R.string.drawer_footer, BuildConfig.VERSION_NAME));
        panel.setContentDescription(context.getString(R.string.drawer_cd));
    }

    public void setHost(@Nullable Host host) {
        this.host = host;
    }

    public boolean isOpen() {
        return progress > 0f;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        int want = Math.round(Math.min(w * 0.84f, 340 * density));
        ViewGroup.LayoutParams lp = panel.getLayoutParams();
        if (lp.width != want) {
            lp.width = want;
            panel.setLayoutParams(lp);
        }
        apply();
    }

    private float panelWidth() {
        int w = panel.getWidth() > 0 ? panel.getWidth() : panel.getLayoutParams().width;
        return Math.max(1, w);
    }

    // ── Moving ─────────────────────────────────────────────────────────────

    /** SwipeGate: a rightward swipe on the feed has begun. */
    public void beginDrag() {
        cancelSettle();
        if (progress == 0f) prepare();
    }

    /** SwipeGate: the finger is dx pixels right of where the drag began. */
    public void dragTo(float dx) {
        setProgress(dx / panelWidth());
    }

    /** SwipeGate / own drag: the finger lifted with this horizontal speed (px/s). */
    public void release(float vx) {
        boolean open = vx > minFling || (vx > -minFling && progress > 0.4f);
        animateTo(open ? 1f : 0f);
    }

    public void open() {
        if (progress == 0f) prepare();
        animateTo(1f);
    }

    public void close(boolean animate) {
        if (!animate) {
            cancelSettle();
            setProgress(0f);
        } else {
            animateTo(0f);
        }
    }

    private void setProgress(float p) {
        progress = Math.max(0f, Math.min(1f, p));
        apply();
    }

    private void apply() {
        float w = panelWidth();
        panel.setTranslationX(-w * (1f - progress));
        scrim.setAlpha(progress);
        int vis = progress > 0f ? VISIBLE : INVISIBLE;
        if (panel.getVisibility() != vis) panel.setVisibility(vis);
        int sv = progress > 0f ? VISIBLE : GONE;
        if (scrim.getVisibility() != sv) scrim.setVisibility(sv);
    }

    private void animateTo(float target) {
        cancelSettle();
        if (progress == target) {
            apply();
            return;
        }
        boolean opening = target > progress;
        ValueAnimator a = ValueAnimator.ofFloat(progress, target);
        a.setDuration(Math.max(120, Math.round(SETTLE_MS * Math.abs(target - progress))));
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(x -> setProgress((float) x.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (settle != animation) return;
                settle = null;
                if (opening && progress == 1f) Haptics.tick(getContext());
            }
        });
        settle = a;
        a.start();
    }

    private void cancelSettle() {
        if (settle != null) {
            ValueAnimator s = settle;
            settle = null;
            s.cancel();
        }
    }

    // ── Closing by dragging the open panel to the left ───────────────────

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!isOpen()) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                closingDrag = false;
                track(ev, true);
                break;
            case MotionEvent.ACTION_MOVE:
                track(ev, false);
                float dx = ev.getX() - downX, dy = ev.getY() - downY;
                if (dx < -touchSlop && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    closingDrag = true;
                    downX = ev.getX();
                    cancelSettle();
                    return true;
                }
                break;
            default:
                break;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!isOpen()) return false;
        track(ev, ev.getActionMasked() == MotionEvent.ACTION_DOWN);
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (closingDrag) setProgress(1f + Math.min(0f, ev.getX() - downX) / panelWidth());
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (closingDrag) {
                    float vx = 0f;
                    if (velocity != null) {
                        velocity.computeCurrentVelocity(1000);
                        vx = velocity.getXVelocity();
                    }
                    release(vx);
                }
                closingDrag = false;
                recycle();
                return true;
            default:
                return true;
        }
    }

    private void track(@NonNull MotionEvent ev, boolean fresh) {
        if (fresh) recycle();
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(ev);
    }

    private void recycle() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    // ── Contents ─────────────────────────────────────────────────────────

    /** About to show: fresh name, ring, Journey task, switches — and the rows drift in. */
    private void prepare() {
        Me me = SessionManager.get().cachedMe();
        alias.setText(me != null && me.alias != null ? "@" + me.alias : "");
        avatar.setAvatar(me != null ? me.avatar : null);
        avatar.setStoryAlias(me != null ? me.alias : null);
        JourneyPill.bind(journey, journeyText, journeyPoints);
        build();
        int i = 0;
        for (View r : rows) {
            r.setAlpha(0f);
            r.setTranslationX(-14 * density);
            r.animate().alpha(1f).translationX(0f).setStartDelay(60 + 16L * i++).setDuration(240)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void build() {
        menu.removeAllViews();
        rows.clear();
        Context c = getContext();

        section(R.string.drawer_section_pages);
        row(R.drawable.ic_compass, R.string.drawer_home, () -> { if (host != null) host.openTab("feed"); });
        row(R.drawable.ic_book_open, R.string.drawer_books, () -> { if (host != null) host.openTab("books"); });
        row(R.drawable.ic_chats, R.string.drawer_whispers, () -> Nav.messages(c));
        row(R.drawable.ic_bell_echo, R.string.drawer_notifications, () -> Nav.notifications(c));
        row(R.drawable.ic_search, R.string.drawer_search, () -> Nav.search(c));
        row(R.drawable.ic_map_pin, R.string.drawer_map, () -> start(in.mohammad.ramiz.confess.ui.map.ConfessMapActivity.class));
        row(R.drawable.ic_sparkles, R.string.drawer_journey, () -> Nav.journey(c));
        row(R.drawable.ic_letters, R.string.drawer_letters, () -> Nav.myLetters(c));
        row(R.drawable.ic_draft, R.string.drawer_drafts, () -> Nav.drafts(c));
        row(R.drawable.ic_feather, R.string.drawer_my_books, () -> Nav.myBooks(c));
        row(R.drawable.ic_star, R.string.drawer_close_friends,
                () -> start(in.mohammad.ramiz.confess.ui.stories.CloseFriendsActivity.class));
        if (NavBar.lettyReal()) {
            row(R.drawable.ic_letty, R.string.drawer_letty, () -> start(in.mohammad.ramiz.confess.ui.letty.LettyActivity.class));
        }

        section(R.string.drawer_section_quick);
        superDarkRow();
        row(R.drawable.ic_globe, R.string.settings_language_row,
                () -> start(in.mohammad.ramiz.confess.ui.settings.LanguageActivity.class));
        row(R.drawable.ic_palette, R.string.drawer_appearance,
                () -> start(in.mohammad.ramiz.confess.ui.settings.AppearanceActivity.class));
        row(R.drawable.ic_bell, R.string.drawer_notif_settings, () -> Nav.notificationSettings(c));
        row(R.drawable.ic_message, R.string.drawer_messages_settings, () -> Nav.messageSettings(c));
        row(R.drawable.ic_lock, R.string.drawer_security,
                () -> start(in.mohammad.ramiz.confess.ui.settings.SecurityActivity.class));
        row(R.drawable.ic_dock, R.string.drawer_bottom_bar,
                () -> start(in.mohammad.ramiz.confess.ui.settings.NavBarSettingsActivity.class));

        section(R.string.drawer_section_more);
        row(R.drawable.ic_sparkles, R.string.drawer_whats_new,
                () -> in.mohammad.ramiz.confess.ui.whatsnew.WhatsNewActivity.open(c, true));
        row(R.drawable.ic_settings, R.string.drawer_all_settings, () -> Nav.settings(c));
        row(R.drawable.ic_lightbulb, R.string.drawer_feature,
                () -> start(in.mohammad.ramiz.confess.ui.settings.FeatureRequestActivity.class));
    }

    private void start(@NonNull Class<?> screen) {
        getContext().startActivity(new Intent(getContext(), screen));
    }

    /** Close, and do it: the screen opens while the drawer slides away. */
    private void go(@NonNull Runnable action) {
        Haptics.tick(getContext());
        close(true);
        postDelayed(action, 90);
    }

    private void section(@StringRes int title) {
        TextView t = new TextView(getContext());
        t.setText(title);
        t.setAllCaps(true);
        t.setLetterSpacing(0.12f);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setTextColor(ContextCompat.getColor(getContext(), R.color.text_muted));
        int h = Math.round(20 * density);
        t.setPadding(h, Math.round(18 * density), h, Math.round(6 * density));
        menu.addView(t);
        rows.add(t);
    }

    @NonNull
    private LinearLayout baseRow(@DrawableRes int icon, @StringRes int label) {
        Context c = getContext();
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Math.round(48 * density));
        int h = Math.round(20 * density);
        r.setPadding(h, 0, Math.round(16 * density), 0);
        r.setBackgroundResource(R.drawable.bg_row_ripple);

        ImageView i = new ImageView(c);
        i.setImageResource(icon);
        i.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(c, R.color.text_secondary)));
        i.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int s = Math.round(20 * density);
        r.addView(i, new LinearLayout.LayoutParams(s, s));

        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        t.setTextColor(ContextCompat.getColor(c, R.color.text_primary));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tl.setMarginStart(Math.round(16 * density));
        r.addView(t, tl);
        return r;
    }

    private void row(@DrawableRes int icon, @StringRes int label, @NonNull Runnable action) {
        LinearLayout r = baseRow(icon, label);
        r.setOnClickListener(v -> go(action));
        menu.addView(r);
        rows.add(r);
    }

    /** Super dark, switched right here: the screen redraws with a soft fade, like Appearance does. */
    private void superDarkRow() {
        Context c = getContext();
        LinearLayout r = baseRow(R.drawable.ic_moon, R.string.drawer_super_dark);
        MaterialSwitch sw = new MaterialSwitch(c);
        sw.setChecked(SuperDark.on(c));
        sw.setClickable(false);
        sw.setFocusable(false);
        sw.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        r.addView(sw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        r.setOnClickListener(v -> {
            boolean on = !sw.isChecked();
            sw.setChecked(on);
            Haptics.click(c);
            SuperDark.set(c, on);
            postDelayed(() -> {
                if (!(c instanceof Activity)) return;
                Activity a = (Activity) c;
                if (a.isFinishing() || a.isDestroyed()) return;
                in.mohammad.ramiz.confess.ui.base.ThemeSwitch.recreate(a, sw);   // the night-sky scene
            }, 220);
        });
        r.setContentDescription(c.getString(R.string.drawer_super_dark));
        menu.addView(r);
        rows.add(r);
    }
}
