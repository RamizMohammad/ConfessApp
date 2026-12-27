package in.mohammad.ramiz.confess.ui.activity;

import android.Manifest;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.OneShotPreDrawListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.LinearSmoothScroller;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.ActivityEvents;
import in.mohammad.ramiz.confess.core.FollowEvents;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Notification;
import in.mohammad.ramiz.confess.data.repo.PostRepository;
import in.mohammad.ramiz.confess.databinding.ActivityNotificationsBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotifCityBinding;
import in.mohammad.ramiz.confess.databinding.ItemNotifFiltersBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.entry.GuidelinesActivity;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.Motion;

/**
 * Notifications: my city at night. Every new one is a window with the light on, and the person is standing
 * in it; once seen, the curtains close ({@link CityView}). Under it the same people as rows.
 *
 *  - people who felt the same confession are one row, which opens to their faces
 *  - an answer can be written right here, a new follower followed back
 *  - All / Felt / Responses / Follows, and the round button: only people I follow
 *  - tapping a window goes to its row; "mark all" closes the curtains one by one, and Letty falls asleep
 *  - leaving the page marks everything as seen, so the bell's dot clears
 *
 * What the server sends while something still moves waits until it stands still ({@link #still}).
 */
public class NotificationsActivity extends BaseActivity implements NotificationAdapter.Listener {

    private static final int PREFETCH = 4;
    private static final PathInterpolator TRAVEL = new PathInterpolator(.5f, 0f, .3f, 1f);

    private ActivityNotificationsBinding b;
    private ItemNotifCityBinding h;
    private ItemNotifFiltersBinding f;
    private NotificationsViewModel vm;
    private NotificationAdapter adapter;
    private LinearLayoutManager layout;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float dp;
    @Nullable private NotificationsViewModel.State shown, waiting;
    /** The rows have come up; until when something on the page is moving (uptime ms). */
    private boolean entered, sweeping;
    private long still;
    private long lastPing = -1;
    private boolean asking;
    /** Who stands in which window, and which rows were new the last time. */
    private final String[] slots = new String[CityView.WINDOWS];
    private final Set<String> lit = new HashSet<>();
    private Set<String> knownNew = new HashSet<>();

    private final ActivityResultLauncher<String> permission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) Note.ok(b.root, R.string.notify_ask_on, Snackbar.LENGTH_SHORT).show();
                recheck();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        b = ActivityNotificationsBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        h = ItemNotifCityBinding.inflate(getLayoutInflater());
        f = ItemNotifFiltersBinding.inflate(getLayoutInflater());
        for (View v : new View[]{h.getRoot(), f.getRoot()}) {
            v.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        ViewCompat.setOnApplyWindowInsetsListener(b.root, (v, all) -> {
            Insets bars = all.getInsets(WindowInsetsCompat.Type.systemBars());
            int ime = all.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            b.topBar.setPadding(b.topBar.getPaddingLeft(), bars.top, b.topBar.getPaddingRight(), 0);
            h.city.setSky(Math.max(0, bars.top - Math.round(44 * dp)));
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) h.caption.getLayoutParams();
            lp.topMargin = bars.top + Math.round(60 * dp);
            h.caption.setLayoutParams(lp);
            b.list.setPadding(0, 0, 0, Math.max(bars.bottom, ime) + Math.round(24 * dp));
            if (ime > bars.bottom) b.list.post(this::showWriting);
            return all;
        });

        vm = new ViewModelProvider(this).get(NotificationsViewModel.class);
        adapter = new NotificationAdapter(this, h.getRoot(), f.getRoot());
        layout = new LinearLayoutManager(this);
        b.list.setLayoutManager(layout);
        b.list.setItemAnimator(null);                             // until the first rows are in their places
        b.list.setAdapter(adapter);
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy > 0) maybeLoadMore();
                followScroll();
            }
        });
        b.refresh.setOnRefreshListener(vm::refresh);
        b.refresh.setStretch(() -> h.getRoot().isAttachedToWindow() ? h.city : null);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.settings.setOnClickListener(v -> Nav.notificationSettings(this));
        b.markAll.setOnClickListener(v -> {
            Haptics.tick(this);
            still = 0;
            sweeping = true;
            adapter.sweep(true);
            vm.markAllRead(true);
        });
        h.city.onTap(this::goTo);
        f.filters.check(R.id.filterAll);
        f.filters.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            Haptics.tick(this);
            still = 0;                                            // my own tap never waits
            vm.setFilter(id == R.id.filterFelt ? NotificationsViewModel.Filter.FELT
                    : id == R.id.filterResponses ? NotificationsViewModel.Filter.RESPONSES
                    : id == R.id.filterFollows ? NotificationsViewModel.Filter.FOLLOWS
                    : NotificationsViewModel.Filter.ALL);
        });
        f.scope.setOnClickListener(v -> {
            Haptics.tick(this);
            scope(PostRepository.SCOPE_ALL.equals(vm.scope()) ? PostRepository.SCOPE_FOLLOWING : PostRepository.SCOPE_ALL);
        });
        f.scope.setSelected(PostRepository.SCOPE_FOLLOWING.equals(vm.scope()));
        asking = !NotificationManagerCompat.from(this).areNotificationsEnabled();

        vm.state().observe(this, this::render);
        vm.errors().observe(this, e -> {
            ApiException err = e == null ? null : e.consume();
            if (err != null) Note.bad(b.getRoot(), err.userMessage(this), Snackbar.LENGTH_SHORT).show();
        });
        vm.answered().observe(this, e -> {
            NotificationsViewModel.Answered a = e == null ? null : e.consume();
            if (a == null) return;
            adapter.sent(b.list, a.key, a.error == null);
            if (a.error == null) {
                Haptics.click(this);
            } else {
                Haptics.reject(this);
                Note.bad(b.getRoot(), a.error.userMessage(this), Snackbar.LENGTH_LONG).show();
            }
        });
        FollowEvents.changes().observe(this, c -> {
            if (c != null) vm.following(c.alias, c.following);
        });
        // A push arrived while we're open: look again, quietly
        ActivityEvents.pings().observe(this, t -> {
            if (t == null) return;
            if (lastPing >= 0 && t != lastPing) vm.look();
            lastPing = t;
        });
        vm.start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        recheck();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (isFinishing()) vm.markAllRead(false);      // seen it all → bell clears
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ── What the page says ────────────────────────────────────────────────────

    private void render(@Nullable NotificationsViewModel.State s) {
        if (s == null) return;
        b.refresh.setRefreshing(s.refreshing);
        long left = still - SystemClock.uptimeMillis();
        if (left > 0) {                                           // something is moving: what's new waits for it
            if (waiting == null) {
                handler.postDelayed(() -> {
                    NotificationsViewModel.State w = waiting;
                    waiting = null;
                    if (w != null && !isDestroyed()) render(w);
                }, left + 20);
            }
            waiting = s;
            return;
        }
        waiting = null;
        show(s);
    }

    private void show(@NonNull NotificationsViewModel.State s) {
        boolean first = shown == null || shown.screen != s.screen;
        shown = s;
        boolean following = PostRepository.SCOPE_FOLLOWING.equals(vm.scope());
        boolean loading = s.screen == NotificationsViewModel.Screen.LOADING, failed = s.screen == NotificationsViewModel.Screen.ERROR,
                empty = s.screen == NotificationsViewModel.Screen.EMPTY;
        boolean ofKind = !loading && !failed && !empty && s.items.isEmpty() && s.footer == NotificationsViewModel.Footer.END;
        boolean offline = failed && s.error != null && s.error.isOffline();
        b.refresh.setEnabled(!loading);

        NotificationAdapter.Words say = null;
        if (failed) {
            say = new NotificationAdapter.Words(R.string.notif_out_title, offline ? R.string.notif_out_body : R.string.error_generic,
                    R.string.action_retry, false, vm::refresh);
        } else if (empty && following) {
            say = new NotificationAdapter.Words(R.string.notif_theirs_title, R.string.notif_theirs_body, R.string.notif_theirs_action, false,
                    () -> scope(PostRepository.SCOPE_ALL));
        } else if (empty) {
            say = new NotificationAdapter.Words(R.string.notif_empty_title, R.string.notif_empty_body, R.string.notif_empty_action, true,
                    () -> Nav.compose(this));
        } else if (ofKind) {
            say = new NotificationAdapter.Words(R.string.notif_kind_title, R.string.notif_kind_body, R.string.notif_theirs_action, false,
                    () -> f.filters.check(R.id.filterAll));
        }
        NotificationAdapter.Words words = say;

        // The sky, and Letty on her roof
        boolean fresh = s.fresh > 0;
        h.city.breathe(loading);
        h.city.cut(failed);
        h.city.letty(failed ? R.drawable.letty_pose_shush : empty && following ? R.drawable.letty_pose_peek
                : loading || empty || fresh ? R.drawable.letty_pose_wave : R.drawable.letty_pose_sleepy);
        String count = fresh ? s.fresh + (s.moreFresh ? "+" : "") : "";
        CharSequence big = failed ? getString(offline ? R.string.notif_out : R.string.notif_theirs) : loading ? getString(R.string.notif_looking)
                : empty ? getString(following ? R.string.notif_theirs : R.string.notif_first)
                : fresh ? getString(R.string.notif_new_count, count) : getString(R.string.notif_quiet);
        int line = failed ? offline ? R.string.notif_out_line : R.string.notif_fail_line : loading ? R.string.notif_looking_line
                : empty ? following ? R.string.notif_theirs_line : R.string.notif_first_line
                : fresh ? R.string.notif_new_line : R.string.notif_quiet_line;
        boolean markable = !loading && !failed && fresh;
        fade(b.markAll, markable);

        boolean rows = !loading && words == null;
        Set<String> nowNew = new HashSet<>();
        for (NotificationsViewModel.Echo e : s.everyone) if (e.isNew()) nowNew.add(e.key + e.first().id);
        Set<String> arrived = new HashSet<>(nowNew);
        arrived.removeAll(knownNew);
        knownNew = nowNew;
        boolean coming = rows && !entered && !s.items.isEmpty();
        boolean arrives = entered && rows && !s.items.isEmpty() && !arrived.isEmpty() && atTop() && hasWindowFocus() && Motion.enabled() && adapter.writing() == null
                && arrived.contains(s.everyone.get(0).key + s.everyone.get(0).first().id)      // at the top, not from further down
                && s.items.get(0).key.equals(s.everyone.get(0).key);

        windows(s, coming);
        Runnable list = () -> {
            boolean swept = sweeping;
            say(big, line, count, !first);
            adapter.submit(this, !failed && !(empty && !following), asking && !failed && !loading, loading, words, s.items, s.footer, () -> {
                if (coming) comeIn();
                if (swept) handler.postDelayed(() -> adapter.sweep(false), 200);
                followScroll();
                if (rows) maybeLoadMore();
            });
            sweeping = false;
        };
        if (loading || failed || empty) entered = false;
        if (!arrives) {
            list.run();
            return;
        }
        // Someone new: their window lights, Letty hops, and the light travels down and becomes the top row
        still = SystemClock.uptimeMillis() + 1500;
        h.city.hop();
        int from = -1;
        for (int i = 0; i < slots.length && from < 0; i++) {
            for (String a : arrived) if (slots[i] != null && a.startsWith(slots[i])) from = i;
        }
        int window = from;
        if (window >= 0) handler.postDelayed(() -> spark(window), 420);
        handler.postDelayed(() -> {
            if (shown == s && !isDestroyed()) list.run();         // else something newer is already there
        }, 900);
    }

    /** The first time there are rows: each comes up while its window lights. */
    private void comeIn() {
        entered = true;
        RecyclerView list = b.list;
        DefaultItemAnimator usual = new DefaultItemAnimator();
        usual.setSupportsChangeAnimations(false);
        usual.setMoveDuration(420);
        usual.setRemoveDuration(200);
        if (!Motion.enabled()) {
            list.setItemAnimator(usual);
            return;
        }
        still = SystemClock.uptimeMillis() + 1500;
        OneShotPreDrawListener.add(list, () -> {
            int n = 0;
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                if (adapter.isRow(list.getChildAdapterPosition(row))) Motion.rowUp(row, 26 * dp, 120 + 95L * Math.min(9, n++), 500);
            }
        });
        handler.postDelayed(() -> list.setItemAnimator(usual), 1500);
    }

    /** What the city's sky says; a new number rolls in. */
    private void say(@NonNull CharSequence big, int line, @NonNull String count, boolean animate) {
        roll(h.count, big, animate);
        roll(h.line, getString(line), animate);
        b.barCount.setText(count);
        b.barCount.setVisibility(count.isEmpty() ? View.INVISIBLE : View.VISIBLE);
    }

    private void roll(@NonNull TextView t, @NonNull CharSequence now, boolean animate) {
        if (now.toString().equals(t.getTag())) return;
        t.setTag(now.toString());
        t.animate().cancel();
        if (!animate || !Motion.enabled() || t.getText().length() == 0) {
            t.setText(now);
            t.setAlpha(1f);
            t.setTranslationY(0f);
            return;
        }
        t.animate().alpha(0f).translationY(-8 * dp).setDuration(130).withEndAction(() -> {
            t.setText(now);
            t.setTranslationY(14 * dp);
            t.animate().alpha(1f).translationY(0f).setDuration(360).setInterpolator(Motion.ARRIVE).start();
        }).start();
    }

    private void fade(@NonNull View v, boolean on) {
        if ((v.getVisibility() == View.VISIBLE) == on && v.getAlpha() == (on ? 1f : v.getAlpha())) return;
        v.animate().cancel();
        if (on && v.getVisibility() != View.VISIBLE) {
            v.setAlpha(0f);
            v.setVisibility(View.VISIBLE);
        }
        v.animate().alpha(on ? 1f : 0f).setDuration(Motion.enabled() ? 250 : 0).withEndAction(() -> {
            if (!on) v.setVisibility(View.INVISIBLE);
        }).start();
    }

    private void followScroll() {
        View city = h.getRoot();
        float y = city.isAttachedToWindow() && city.getParent() == b.list ? -city.getTop() : 9999 * dp;
        float p = Math.max(0f, Math.min(1f, (y - 60 * dp) / (120 * dp)));
        b.barGround.setAlpha(p);
        b.barCount.setAlpha(p);
    }

    private boolean atTop() {
        return h.getRoot().isAttachedToWindow() && h.getRoot().getParent() == b.list && h.getRoot().getTop() > -80 * dp;
    }

    // ── The windows ───────────────────────────────────────────────────────────

    /** Who stands where: the newest six; the ones I've seen stay behind their curtains until somebody new needs the room. */
    private void windows(@NonNull NotificationsViewModel.State s, boolean coming) {
        List<NotificationsViewModel.Echo> all = s.screen == NotificationsViewModel.Screen.CONTENT ? s.everyone
                : Collections.<NotificationsViewModel.Echo>emptyList();
        int closed = 0;
        for (int i = 0; i < slots.length; i++) {
            NotificationsViewModel.Echo e = slots[i] == null ? null : find(all, slots[i]);
            if (slots[i] == null) continue;
            if (e == null) {
                h.city.off(i);
                lit.remove(slots[i]);
                slots[i] = null;
            } else if (!e.isNew() && lit.remove(slots[i])) {
                h.city.close(i, sweeping ? 110L * closed++ : 0, true);
            }
        }
        int n = 0, seat = 0;
        for (NotificationsViewModel.Echo e : all) {
            if (!e.isNew()) continue;
            if (n++ == slots.length) break;
            if (lit.contains(e.key)) continue;
            int i = room(e.key);
            if (i < 0) break;
            slots[i] = e.key;
            lit.add(e.key);
            Notification first = e.first();
            CharSequence who = first.actor != null && first.actor.alias != null && !NotificationKind.ours(first.type) ? first.actor.alias : getString(R.string.app_name);
            h.city.light(i, NotificationKind.ours(first.type) || first.actor == null ? null : first.actor.avatar, NotificationKind.colour(first.type),
                    who, coming ? 120 + 95L * (n - 1) : 110L * seat++, true);
        }
        if (n == 0 && coming) {                                   // nothing new: the last few, asleep behind their curtains
            for (int i = 0; i < slots.length; i++) {
                boolean someone = i < Math.min(5, all.size());
                slots[i] = someone ? all.get(i).key : null;
                if (someone) h.city.close(i, 0, false); else h.city.off(i);
            }
        }
        for (int i = 0; i < slots.length; i++) {
            NotificationsViewModel.Echo e = slots[i] == null ? null : find(all, slots[i]);
            h.city.dim(i, e != null && !fits(e, s.filter));
        }
    }

    /** Their own window, an empty one, or one whose curtains are closed. */
    private int room(@NonNull String key) {
        for (int i = 0; i < slots.length; i++) if (key.equals(slots[i])) return i;
        for (int i = 0; i < slots.length; i++) if (slots[i] == null) return i;
        for (int i = 0; i < slots.length; i++) if (!lit.contains(slots[i])) return i;
        return -1;
    }

    @Nullable
    private static NotificationsViewModel.Echo find(@NonNull List<NotificationsViewModel.Echo> all, @NonNull String key) {
        for (NotificationsViewModel.Echo e : all) if (e.key.equals(key)) return e;
        return null;
    }

    private static boolean fits(@NonNull NotificationsViewModel.Echo e, @NonNull NotificationsViewModel.Filter filter) {
        switch (filter) {
            case FELT: return Notification.TYPE_LIKE.equals(e.type());
            case RESPONSES: return NotificationKind.reply(e.type());
            case FOLLOWS: return Notification.TYPE_FOLLOW.equals(e.type());
            default: return true;
        }
    }

    /** A window was tapped: to its row, and that's seeing it. */
    private void goTo(int window) {
        String key = slots[window];
        int at = key == null ? -1 : adapter.positionOf(key);
        if (at < 0) {
            if (key != null && shown != null && shown.filter != NotificationsViewModel.Filter.ALL) {     // its row is under All
                f.filters.check(R.id.filterAll);
                handler.postDelayed(() -> {
                    if (adapter.positionOf(key) >= 0) goTo(window);
                }, 250);
            }
            return;
        }
        Haptics.tick(this);
        LinearSmoothScroller to = new LinearSmoothScroller(this) {
            @Override
            public int calculateDtToFit(int top, int bottom, int from, int until, int snap) {
                return from + (until - from) / 2 - (top + bottom) / 2;      // to the middle of the screen
            }
        };
        to.setTargetPosition(at);
        layout.startSmoothScroll(to);
        handler.postDelayed(() -> {
            NotificationsViewModel.Echo e = shown == null ? null : find(shown.everyone, key);
            if (e != null) vm.markRead(e);
        }, 450);
    }

    /** The light of a window on its way down to the first row. */
    private void spark(int window) {
        if (isDestroyed() || !h.getRoot().isAttachedToWindow() || slots[window] == null || shown == null) return;
        NotificationsViewModel.Echo e = find(shown.everyone, slots[window]);
        int colour = NotificationKind.colour(e == null ? "" : e.type());
        GradientDrawable light = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFF0D2, ColorUtils.setAlphaComponent(colour, 178), ColorUtils.setAlphaComponent(colour, 0)});
        light.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        light.setShape(GradientDrawable.OVAL);
        light.setGradientRadius(32 * dp);
        View s = b.spark;
        s.setBackground(light);
        int[] city = new int[2], root = new int[2], row = new int[2];
        h.city.getLocationInWindow(city);
        b.root.getLocationInWindow(root);
        RecyclerView.ViewHolder top = b.list.findViewHolderForAdapterPosition(adapter.firstEcho());
        View under = top == null ? f.getRoot() : top.itemView;
        under.getLocationInWindow(row);
        float half = 32 * dp;
        float[] m = h.city.middle(window);
        float x0 = city[0] - root[0] + m[0] - half, y0 = city[1] - root[1] + m[1] - half, x1 = 53 * dp - half,
                y1 = row[1] - root[1] + (top == null ? under.getHeight() + 80 * dp : 40 * dp) - half;
        s.setVisibility(View.VISIBLE);
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(720);
        a.addUpdateListener(v -> {
            float t = (float) v.getAnimatedValue(), p = TRAVEL.getInterpolation(t);
            s.setTranslationX(x0 + (x1 - x0) * p);
            s.setTranslationY(y0 + (y1 - y0) * p - 14 * dp * (float) Math.sin(Math.PI * Math.min(1f, p * 1.6f)));
            float size = 1f + .4f * p;
            s.setScaleX(size);
            s.setScaleY(size);
            s.setAlpha(t < .18f ? t / .18f : t > .8f ? (1f - t) / .2f : 1f);
        });
        a.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(@NonNull Animator x) {
                s.setVisibility(View.INVISIBLE);
                if (!isDestroyed()) Haptics.tick(NotificationsActivity.this);
            }
        });
        a.start();
    }

    // ── Rows ──────────────────────────────────────────────────────────────────

    private void scope(@NonNull String next) {
        if (next.equals(vm.scope())) return;
        f.scope.setSelected(PostRepository.SCOPE_FOLLOWING.equals(next));
        entered = false;
        knownNew = new HashSet<>();
        for (int i = 0; i < slots.length; i++) {
            slots[i] = null;
            h.city.off(i);
        }
        lit.clear();
        still = 0;
        b.list.setItemAnimator(null);
        vm.setScope(next);
    }

    private void maybeLoadMore() {
        if (shown == null || shown.screen != NotificationsViewModel.Screen.CONTENT) return;
        int last = layout.findLastVisibleItemPosition();
        if (last != RecyclerView.NO_POSITION && last >= adapter.getItemCount() - PREFETCH) vm.loadMore();
    }

    /** The keyboard is up: the field stays over it. */
    private void showWriting() {
        String key = adapter.writing();
        RecyclerView.ViewHolder row = key == null ? null : b.list.findViewHolderForAdapterPosition(adapter.positionOf(key));
        if (row == null) return;
        int over = row.itemView.getBottom() - (b.list.getHeight() - b.list.getPaddingBottom());
        if (over > 0) b.list.smoothScrollBy(0, over + Math.round(8 * dp));
    }

    @Override
    public void onOpen(@NonNull NotificationsViewModel.Echo e) {
        vm.markRead(e);
        Notification n = e.first();
        if (Notification.TYPE_FOLLOW.equals(n.type)) {
            if (n.actor != null && n.actor.alias != null) Nav.profile(this, n.actor.alias);
        } else if (n.postId != null && !Notification.TYPE_REMOVED.equals(n.type)) {
            Nav.post(this, n.postId, NotificationKind.reply(n.type));
        }
    }

    @Override
    public void onPerson(@NonNull String alias) {
        Nav.profile(this, alias);
    }

    @Override
    public void onAnswer(@NonNull NotificationsViewModel.Echo e, @NonNull String text) {
        Haptics.tick(this);
        vm.answer(e, text);
    }

    @Override
    public void onFollow(@NonNull NotificationsViewModel.Echo e, boolean on) {
        Haptics.tick(this);
        Notification n = e.first();
        if (n.actor != null && n.actor.alias != null) vm.follow(n.actor.alias, on);
        vm.markRead(e);
    }

    @Override
    public void onLooked(@NonNull NotificationsViewModel.Echo e) {
        Haptics.tick(this);
        handler.postDelayed(() -> vm.markRead(e), 420);           // once the faces are out
    }

    @Override
    public void onGuidelines() {
        startActivity(new Intent(this, GuidelinesActivity.class));
    }

    @Override
    public void onRetryMore() {
        vm.retryMore();
    }

    // ── Off on this phone ─────────────────────────────────────────────────────

    private void recheck() {
        boolean off = !NotificationManagerCompat.from(this).areNotificationsEnabled();
        if (off == asking) return;
        asking = off;
        if (shown != null) render(shown);
    }

    @Override
    public void onTurnOn() {
        SharedPreferences p = getSharedPreferences("home", MODE_PRIVATE);
        boolean can = Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && (!p.getBoolean("asked_notifications", false) || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS));
        if (can) {
            p.edit().putBoolean("asked_notifications", true).apply();
            permission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {                                                  // Android won't ask again: only its settings can
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }
}
