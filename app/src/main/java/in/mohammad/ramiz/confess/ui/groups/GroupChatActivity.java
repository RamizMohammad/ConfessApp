package in.mohammad.ramiz.confess.ui.groups;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.model.Gif;
import in.mohammad.ramiz.confess.data.model.Groups;
import in.mohammad.ramiz.confess.data.repo.GroupsRepository;
import in.mohammad.ramiz.confess.databinding.ActivityGroupChatBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmWritingBinding;
import in.mohammad.ramiz.confess.databinding.ItemGroupMessageBinding;
import in.mohammad.ramiz.confess.databinding.ItemGroupNoteBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.MiniCandle;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.PopMenu;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.dm.DmUi;
import in.mohammad.ramiz.confess.ui.dm.MessageLift;
import in.mohammad.ramiz.confess.ui.dm.WhisperAnimator;
import in.mohammad.ramiz.confess.ui.feed.Reactions;
import in.mohammad.ramiz.confess.ui.gif.GifPicker;
import in.mohammad.ramiz.confess.ui.gif.GifViews;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * Talking in a group: like a chat of two (paper and dark plates, hold a message, pull it to answer, words that burn
 * away), by the light of the group's own fire. Everybody has a name and a small face only for here; tapping the face
 * says who it is. The lines in between say who came in and who left.
 *
 * What's new comes with {@link GroupLine}; the newest page is then asked for again, so words somebody took back or that
 * were taken away are gone here too. Screenshots are blocked.
 */
public class GroupChatActivity extends BaseActivity {

    static final String EXTRA_GROUP = "group", EXTRA_HELLO = "hello";
    private static final int TEXT_MAX = 1000;
    private static final long WRITING_MS = 6000, QUIET_MS = 60 * 60 * 1000L, GAP_MS = 400;

    @NonNull private static WeakReference<GroupChatActivity> current = new WeakReference<>(null);

    private ActivityGroupChatBinding b;
    private final GroupsRepository repo = new GroupsRepository();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WhisperAnimator moves = new WhisperAnimator();
    private final Adapter adapter = new Adapter();
    private LinearLayoutManager layout;
    private GroupLine live;
    private String id;
    @Nullable private Groups.Whole g;
    /** What the server has, oldest first; and mine that are still on their way or didn't go. */
    private final List<Groups.Said> items = new ArrayList<>(), going = new ArrayList<>();
    private final Map<String, Groups.Person> people = new HashMap<>();
    private final Map<String, Long> writers = new HashMap<>();
    private List<Line> lines = new ArrayList<>();
    @Nullable private String me;
    private int count, awake, hours = 24, barTop, barBottom;
    private boolean known, more, asking, askAgain, older, burning, shown, over;
    private long askedAt;
    @Nullable private Groups.Said replyTo;
    @Nullable private MessageLift lift;

    /** That group's words are on screen right now: no notification for them. */
    public static boolean showing(@Nullable String group) {
        GroupChatActivity a = current.get();
        return a != null && a.shown && a.id != null && a.id.equals(group);
    }

    /** I left it, or it ended: its page goes too. */
    static void close(@Nullable String group) {
        GroupChatActivity a = current.get();
        if (a != null && a.id != null && a.id.equals(group)) a.finish();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        b = ActivityGroupChatBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        id = getIntent().getStringExtra(EXTRA_GROUP);
        if (id == null) {
            finish();
            return;
        }
        current = new WeakReference<>(this);
        EdgeInsets.padTop(b.topBar);
        ViewCompat.setOnApplyWindowInsetsListener(b.bottom, (v, in) -> {
            androidx.core.graphics.Insets bars = in.getInsets(WindowInsetsCompat.Type.systemBars());
            barTop = bars.top;
            barBottom = Math.max(bars.bottom, in.getInsets(WindowInsetsCompat.Type.ime()).bottom);
            v.setPadding(0, 0, 0, barBottom);
            b.glow.setTranslationY(-Math.max(0, barBottom - bars.bottom));       // the light stands on the keyboard
            return in;
        });
        layout = new LinearLayoutManager(this);
        layout.setStackFromEnd(true);
        b.list.setLayoutManager(layout);
        b.list.setAdapter(adapter);
        b.list.setItemAnimator(null);                 // until the first words are there
        b.list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy < 0 && layout.findFirstVisibleItemPosition() < 8) loadOlder();
            }
        });
        new ItemTouchHelper(pullToReply).attachToRecyclerView(b.list);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.who.setOnClickListener(v -> Nav.groupAround(this, id));
        b.timer.setOnClickListener(v -> {
            if (g != null && g.keeper) AroundFireActivity.hours(this, g, whole);
            else Nav.groupAround(this, id);
        });
        b.more.setOnClickListener(v -> PopMenu.at(v)
                .item(R.drawable.ic_flame, R.string.group_around, () -> Nav.groupAround(this, id))
                .item(R.drawable.ic_send, R.string.group_bring, this::bring).show());
        b.replyClose.setOnClickListener(v -> reply(null));
        b.gifButton.setOnClickListener(v -> GifPicker.show(this, gif -> send("", gif)));
        b.send.setOnClickListener(v -> {
            String t = b.input.getText() == null ? "" : b.input.getText().toString().trim();
            if (t.isEmpty()) return;
            if (t.length() > TEXT_MAX) {
                Note.bad(b.root, R.string.dm_too_long, Snackbar.LENGTH_SHORT).show();
                return;
            }
            Haptics.tick(this);
            b.input.setText("");
            press(b.send);
            send(t, null);
        });
        b.input.addTextChangedListener(new SimpleTextWatcher(t -> {
            b.send.setEnabled(!t.trim().isEmpty());
            if (!t.isEmpty() && live != null) live.typing();
        }));
        getOnBackPressedDispatcher().addCallback(this, liftBack);

        Groups.Whole saved = GroupsRepository.known(id);
        if (saved != null) whole(saved);
        else if (GroupsRepository.mineKnown() != null) {
            for (Groups.Card c : GroupsRepository.mineKnown().groups) {
                if (!c.id.equals(id)) continue;
                b.name.setText(c.name);
                b.sign.setMood(c.mood, false);
                b.glow.setMood(c.mood, false);
                hours = c.hours;
                count = c.people;
                awake = c.awake;
                candle();
                under();
            }
        }
        b.loading.setVisibility(View.VISIBLE);
        if (state == null && getIntent().getBooleanExtra(EXTRA_HELLO, false)) write();
    }

    /** Screenshots and the recents picture stay blank, whatever the app-wide setting. */
    @Override
    protected void applySecureFlag() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    @Override
    protected void onStart() {
        super.onStart();
        shown = true;
        if (id == null || over) return;
        in.mohammad.ramiz.confess.core.push.PushService.cancelGroup(this, id);
        if (me != null) listen();
        ask();
        repo.one(id, whole);
    }

    @Override
    protected void onStop() {
        shown = false;
        if (live != null) live.close();
        live = null;
        writers.clear();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (lift != null) lift.drop();
        super.onDestroy();
    }

    private void listen() {
        if (live != null || me == null || !shown || over) return;
        live = new GroupLine(id, me, new GroupLine.Listener() {
            @Override public void somethingNew() { ask(); }

            @Override public void writes(@NonNull String member) {
                boolean first = writers.put(member, System.currentTimeMillis() + WRITING_MS) == null;
                handler.removeCallbacks(quiet);
                handler.postDelayed(quiet, WRITING_MS + 50);
                if (first) writing();
            }

            @Override public void over() { ask(); }    // the answer says whether it ended or I was taken out
        });
        live.open();
    }

    // ── The group ────────────────────────────────────────────────────────────

    private final ApiCallback<Groups.Whole> whole = new ApiCallback<Groups.Whole>() {
        @Override public void onSuccess(Groups.Whole now) {
            if (!isDestroyed()) whole(now);
        }
        @Override public void onError(ApiException e) {
            if (!isDestroyed()) lost(e);
        }
    };

    private void whole(@NonNull Groups.Whole now) {
        g = now;
        me = now.me;
        hours = now.hours;
        count = now.people;
        awake = now.awake;
        b.name.setText(now.name);
        b.sign.setMood(now.mood, false);
        b.glow.setMood(now.mood, false);
        for (Groups.Person p : now.members) people.put(p.id, p);
        candle();
        under();
        listen();
    }

    private void candle() {
        b.timer.setImageDrawable(new MiniCandle(this, DmUi.candle(hours * 3600), 22, 1.4f));
        b.timer.setContentDescription(getString(R.string.cd_dm_timer) + ", " + GroupUi.lasts(this, hours));
    }

    /** Under the name: who's writing, or how many are awake. */
    private void under() {
        int n = writers.size();
        String who = null;
        if (n == 1) {
            Groups.Person p = people.get(writers.keySet().iterator().next());
            who = p == null ? null : getString(R.string.group_writes, p.name);
        } else if (n > 1) {
            who = getString(R.string.group_write_many, n);
        }
        b.subtitle.setPassing(who != null);
        b.subtitle.setText(who != null ? who : GroupUi.people(this, Math.max(1, count), awake, false));
    }

    /** It ended, or I'm not in it any more: there is nothing here for me. */
    private boolean lost(@NonNull ApiException e) {
        boolean out = GroupUi.out(e), not = e.is("GROUP_NOT_IN");
        if (!out && !not) return false;
        if (over || isFinishing()) return true;
        over = true;
        if (live != null) live.close();
        if (out) Nav.groupOut(this);
        else Say.bad(this, R.string.group_err_not_in);
        finish();
        return true;
    }

    private void bring() {
        if (GroupsRepository.known(id) != null) Nav.groupBring(this, id, false);
    }

    private void person(@NonNull String who) {
        Groups.Person p = people.get(who);
        if (p == null || g == null) return;
        for (Groups.Person in : g.members) if (in.id.equals(who)) p = in;
        PersonSheet.show(this, g, p, () -> {
            ask();
            repo.one(id, whole);
        });
    }

    // ── What's said ──────────────────────────────────────────────────────────

    /** The newest page again; several reasons at once are one request. */
    private void ask() {
        if (over) return;
        if (asking) {
            askAgain = true;
            return;
        }
        long wait = askedAt + GAP_MS - System.currentTimeMillis();
        handler.removeCallbacks(asker);
        if (wait > 0) {
            handler.postDelayed(asker, wait);
            return;
        }
        asking = true;
        askedAt = System.currentTimeMillis();
        repo.messages(id, null, new ApiCallback<Groups.Page>() {
            @Override public void onSuccess(Groups.Page p) {
                asking = false;
                if (isDestroyed()) return;
                newest(p);
                if (askAgain) {
                    askAgain = false;
                    ask();
                }
            }
            @Override public void onError(ApiException e) {
                asking = askAgain = false;
                if (isDestroyed()) return;
                b.loading.setVisibility(View.GONE);
                if (lost(e) || known) return;
                Note.bad(b.root, GroupUi.wrong(GroupChatActivity.this, e), Snackbar.LENGTH_LONG).setAction(R.string.action_retry, v -> ask()).show();
            }
        });
    }

    private final Runnable asker = this::ask;

    private void newest(@NonNull Groups.Page p) {
        b.loading.setVisibility(View.GONE);
        boolean first = !known;
        known = true;
        me = p.me;
        people.putAll(p.people);
        if (g != null) for (Groups.Person in : g.members) if (people.containsKey(in.id) && people.get(in.id).since == null) people.put(in.id, in);
        count = p.count;
        awake = p.awake;
        if (hours != p.hours) {
            hours = p.hours;
            candle();
        }
        b.name.setText(p.name);
        String was = items.isEmpty() ? null : items.get(items.size() - 1).id;
        long from = p.messages.isEmpty() ? 0 : p.messages.get(0).seq, to = p.messages.isEmpty() ? 0 : p.messages.get(p.messages.size() - 1).seq;
        long now = System.currentTimeMillis();
        // From its oldest message on, the page is how it is. Older ones that were loaded stay; so does what I sent a moment ago
        items.removeIf(x -> (!p.more || x.seq >= from) && !(x.seq > to && now - x.sentHere < 8000));
        int at = 0;
        while (at < items.size() && items.get(at).seq < from) at++;
        items.addAll(at, p.messages);
        if (first || !p.more) more = p.more;
        for (Groups.Said x : p.messages) {
            if (x.clientId != null) going.removeIf(y -> x.clientId.equals(y.clientId));
        }
        Groups.Said last = items.isEmpty() ? null : items.get(items.size() - 1);
        boolean fresh = last != null && !last.id.equals(was);
        if (fresh && last.who != null) writers.remove(last.who);           // the flame has become their words
        glow();
        under();
        listen();
        if (burning) return;                          // it draws again once they are gone
        draw(first || fresh && last.who != null && last.who.equals(me) && last.say());
        expiry();
    }

    private void loadOlder() {
        if (older || !more || items.isEmpty() || over) return;
        older = true;
        repo.messages(id, items.get(0).seq, new ApiCallback<Groups.Page>() {
            @Override public void onSuccess(Groups.Page p) {
                older = false;
                if (isDestroyed()) return;
                more = p.more;
                for (Map.Entry<String, Groups.Person> e : p.people.entrySet()) if (!people.containsKey(e.getKey())) people.put(e.getKey(), e.getValue());
                long first = items.isEmpty() ? Long.MAX_VALUE : items.get(0).seq;
                p.messages.removeIf(x -> x.seq >= first);
                items.addAll(0, p.messages);
                if (!burning) draw(false);
            }
            @Override public void onError(ApiException e) { older = false; }
        });
    }

    private final Runnable quiet = this::hush;

    /** Whoever stopped writing. */
    private void hush() {
        long now = System.currentTimeMillis();
        if (writers.values().removeIf(t -> t <= now)) writing();
        if (!writers.isEmpty()) handler.postDelayed(quiet, 1000);
    }

    private void writing() {
        under();
        glow();
        if (!burning && !lines.isEmpty()) draw(false);
    }

    /** The fire looks up while somebody writes. */
    private void glow() {
        boolean on = !writers.isEmpty();
        if (b.glow.isSelected() == on) return;
        b.glow.setSelected(on);
        b.glow.animate().alpha(on ? .85f : .45f).setDuration(Motion.enabled() ? 600 : 0).start();
    }

    /** Wake when the next words end. */
    private void expiry() {
        handler.removeCallbacks(expire);
        long next = Long.MAX_VALUE;
        for (Groups.Said x : items) if (x.endsMs() > 0) next = Math.min(next, x.endsMs());
        if (next != Long.MAX_VALUE) handler.postDelayed(expire, Math.max(300, next - System.currentTimeMillis() + 60));
    }

    private final Runnable expire = this::burn;

    /** Words that have come to their end: the ones on screen burn away, then the list closes up. */
    private void burn() {
        long now = System.currentTimeMillis();
        boolean any = false;
        if (Motion.enabled() && hasWindowFocus() && lift == null) {
            for (int i = 0; i < b.list.getChildCount(); i++) {
                RecyclerView.ViewHolder h = b.list.getChildViewHolder(b.list.getChildAt(i));
                if (h instanceof SaidHolder && ((SaidHolder) h).ends(now)) {
                    ((SaidHolder) h).burn();
                    any = true;
                }
            }
        }
        Runnable gone = () -> {
            burning = false;
            long t = System.currentTimeMillis();
            items.removeIf(x -> x.endsMs() > 0 && x.endsMs() <= t + 250);
            draw(false);
            expiry();
        };
        if (!any) {
            gone.run();
            return;
        }
        burning = true;
        handler.postDelayed(gone, 960);
    }

    // ── Saying something ─────────────────────────────────────────────────────

    private void write() {
        b.input.requestFocus();
        WindowCompat.getInsetsController(getWindow(), b.input).show(WindowInsetsCompat.Type.ime());
    }

    private void send(@NonNull String text, @Nullable Gif gif) {
        Groups.Said x = new Groups.Said();
        x.kind = Groups.Said.SAY;
        x.clientId = UUID.randomUUID().toString();
        x.id = x.clientId;
        x.who = me;
        x.text = text;
        x.gif = gif;
        if (replyTo != null) {
            x.reply = new Groups.Quote();
            x.reply.id = replyTo.id;
            x.reply.who = replyTo.who;
            x.reply.text = replyTo.text;
            x.reply.gif = replyTo.gif != null;
        }
        reply(null);
        going.add(x);
        go(x);
        if (!burning) draw(true);
    }

    private void go(@NonNull Groups.Said x) {
        x.sending = true;
        x.failed = false;
        x.sentHere = System.currentTimeMillis();
        Groups.Say body = new Groups.Say();
        body.clientId = x.clientId;
        body.text = x.text;
        body.gif = x.gif == null ? null : new Groups.GifOut(x.gif);
        body.replyTo = x.reply == null ? null : x.reply.id;
        repo.say(id, body, new ApiCallback<Groups.Sent>() {
            @Override public void onSuccess(Groups.Sent s) {
                if (isDestroyed()) return;
                x.sending = false;
                if (going.remove(x)) {                // (or a newer page has brought it already)
                    x.id = s.id;
                    x.seq = s.seq;
                    x.at = s.at;
                    x.endsAt = s.endsAt;
                    x.sentHere = System.currentTimeMillis();
                    int at = items.size();
                    while (at > 0 && items.get(at - 1).seq > x.seq) at--;
                    items.add(at, x);
                }
                if (!burning) draw(false);
                expiry();
            }
            @Override public void onError(ApiException e) {
                if (isDestroyed() || lost(e)) return;
                x.sending = false;
                x.failed = true;
                if (e.is("GROUP_CONTACT") || e.is("CONTENT_FLAGGED") || e.is("VALIDATION_ERROR")) {     // sending it again won't help: back into the box
                    going.remove(x);
                    if (!TextUtils.isEmpty(x.text) && TextUtils.isEmpty(b.input.getText())) {
                        b.input.setText(x.text);
                        b.input.setSelection(b.input.length());
                    }
                }
                if (!burning) draw(false);
                if (!e.isOffline()) Note.bad(b.root, GroupUi.wrong(GroupChatActivity.this, e), Snackbar.LENGTH_LONG).setAnchorView(b.bottom).show();
            }
        });
    }

    private static void press(@NonNull View v) {
        if (!Motion.enabled()) return;
        v.animate().scaleX(.86f).scaleY(.86f).setDuration(80).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(Motion.SPRING).start()).start();
    }

    private void reply(@Nullable Groups.Said x) {
        replyTo = x;
        b.replyBar.setVisibility(x == null ? View.GONE : View.VISIBLE);
        if (x == null) return;
        b.replyWho.setText(mine(x) ? getString(R.string.dm_reply_to_you) : name(x.who));
        b.replyText.setText(TextUtils.isEmpty(x.text) ? getString(R.string.group_gif) : x.text);
        write();
    }

    private boolean mine(@NonNull Groups.Said x) {
        return x.who == null || x.who.equals(me);     // (without a name it was written before the page knew who I am)
    }

    @NonNull
    private String name(@Nullable String who) {
        Groups.Person p = who == null ? null : people.get(who);
        return p == null || p.name == null ? "" : p.name;
    }

    // ── Held down ────────────────────────────────────────────────────────────

    private void menu(@NonNull Groups.Said x, @NonNull View bubble) {
        if (burning || x.sending || x.failed || lift != null && lift.open()) return;
        Haptics.click(this);
        boolean mine = mine(x);
        MessageLift l = new MessageLift(b.root, b.page, bubble, mine, barTop, barBottom);
        lift = l;
        liftBack.setEnabled(true);
        l.onClosed(() -> {
            liftBack.setEnabled(false);
            if (lift == l) lift = null;
        });
        l.hearts(key(x.myHeart), k -> heart(x, k));
        l.when(getString(R.string.dm_when_left, DmUi.clock(x.atMs()), DmUi.until(this, x.endsMs())));
        l.row(R.drawable.ic_undo, R.string.dm_menu_reply, false, () -> reply(x));
        if (!TextUtils.isEmpty(x.text)) l.row(R.drawable.ic_contents, R.string.dm_menu_copy, false, () -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("message", x.text));
            Say.ok(this, R.string.dm_copied);
        });
        if (mine) {
            l.row(R.drawable.ic_trash, R.string.dm_menu_unsend, true, () -> unsay(x));
        } else {
            l.row(R.drawable.ic_user, R.string.group_who_is, false, () -> person(x.who));
            l.row(R.drawable.ic_flag, R.string.dm_menu_report, true, () -> GroupUi.report(this, id, x.id, null, null));
        }
        l.show();
    }

    private final OnBackPressedCallback liftBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (lift != null) lift.close(null);
        }
    };

    @Nullable
    private static String key(@Nullable String emoji) {
        if (emoji != null) for (String k : Reactions.KEYS) if (Reactions.emoji(k).equals(emoji)) return k;
        return null;
    }

    /** Shown at once; the same one again takes it back. */
    private void heart(@NonNull Groups.Said x, @NonNull String key) {
        String next = Reactions.emoji(key), had = x.myHeart;
        String now = next.equals(had) ? null : next;
        if (had != null) count(x, had, -1);
        if (now != null) count(x, now, 1);
        x.myHeart = now;
        draw(false);
        repo.heart(id, x.id, now, new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject ok) { }
            @Override public void onError(ApiException e) {
                if (isDestroyed() || lost(e)) return;
                Note.bad(b.root, GroupUi.wrong(GroupChatActivity.this, e), Snackbar.LENGTH_SHORT).setAnchorView(b.bottom).show();
                ask();
            }
        });
    }

    private static void count(@NonNull Groups.Said x, @NonNull String emoji, int by) {
        Integer n = x.hearts.get(emoji);
        int now = (n == null ? 0 : n) + by;
        if (now <= 0) x.hearts.remove(emoji); else x.hearts.put(emoji, now);
    }

    private void unsay(@NonNull Groups.Said x) {
        ConfessDialog.with(this).icon(R.drawable.ic_trash).title(R.string.group_unsay_title).body(R.string.group_unsay_body).danger()
                .primary(R.string.dm_menu_unsend, d -> {
                    d.dismiss();
                    repo.unsay(id, x.id, new ApiCallback<JsonObject>() {
                        @Override public void onSuccess(JsonObject ok) {
                            if (isDestroyed()) return;
                            items.remove(x);
                            if (!burning) draw(false);
                        }
                        @Override public void onError(ApiException e) {
                            if (isDestroyed() || lost(e)) return;
                            Note.bad(b.root, GroupUi.wrong(GroupChatActivity.this, e), Snackbar.LENGTH_LONG).setAnchorView(b.bottom).show();
                        }
                    });
                }).secondary(R.string.action_cancel, null).show();
    }

    /** Pulled to the right, a message springs back and is the one I'm answering. */
    private final ItemTouchHelper.SimpleCallback pullToReply = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT) {
        private boolean armed;

        @Override public int getSwipeDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder h) {
            Groups.Said x = h instanceof SaidHolder ? ((SaidHolder) h).x : null;
            return x == null || x.sending || x.failed ? 0 : super.getSwipeDirs(rv, h);
        }

        @Override public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder t) { return false; }

        // It never goes all the way: it always comes back
        @Override public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder h) { return 2f; }
        @Override public float getSwipeEscapeVelocity(float usual) { return Float.MAX_VALUE; }
        @Override public float getSwipeVelocityThreshold(float usual) { return 0f; }
        @Override public void onSwiped(@NonNull RecyclerView.ViewHolder h, int direction) { }

        @Override
        public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder h, float dx, float dy, int state, boolean pulling) {
            float dp = getResources().getDisplayMetrics().density, far = 76 * dp;
            float x = dx <= 0 ? 0 : far * (1f - (float) Math.exp(-dx / (1.35f * far)));      // heavier the further it goes
            if (pulling) {
                boolean enough = x > 42 * dp;
                if (enough && !armed) Haptics.tick(GroupChatActivity.this);
                armed = enough;
            } else if (armed) {
                armed = false;
                Groups.Said said = ((SaidHolder) h).x;
                if (said != null) b.list.post(() -> reply(said));
            }
            h.itemView.setTranslationX(x);
        }
    };

    // ── The list ─────────────────────────────────────────────────────────────

    private static final int T_NOTE = 0, T_SAID = 1, T_WRITING = 2;

    /** One row: something said, or a line in between. {@code look} changes when it has to be drawn again. */
    private static final class Line {
        final int type;
        @NonNull final String id;
        @NonNull String look = "";
        @Nullable Groups.Said x;
        /** Words by the same person right before / after. */
        boolean up, down, mine, intro;
        @NonNull CharSequence text = "";
        @Nullable String face;

        Line(int type, @NonNull String id) {
            this.type = type;
            this.id = id;
        }
    }

    @NonNull
    private List<Line> lines() {
        List<Line> out = new ArrayList<>(items.size() + going.size() + 6);
        if (!more) {
            Line intro = new Line(T_NOTE, "intro");
            intro.intro = true;
            intro.text = getString(R.string.group_intro, GroupUi.lasts(this, hours));
            out.add(intro);
        }
        List<Groups.Said> all = new ArrayList<>(items);
        all.addAll(going);
        Line prev = null;
        long last = 0;
        for (Groups.Said x : all) {
            if (x.say() && x.atMs() - last > QUIET_MS) {
                Line w = new Line(T_NOTE, "when:" + x.key());
                w.text = DmUi.clock(x.atMs());
                out.add(w);
                prev = null;
            }
            last = x.atMs();
            Line l = new Line(x.say() ? T_SAID : T_NOTE, x.key());
            l.x = x;
            l.mine = mine(x);
            if (x.say()) {
                l.up = prev != null && prev.x != null && (l.mine ? prev.mine : x.who.equals(prev.x.who)) && prev.x.hearts.isEmpty() && !prev.x.failed;
                if (l.up) prev.down = true;
                prev = l;
            } else {
                Groups.Person p = people.get(x.who);
                l.face = p == null ? null : p.face;
                boolean came = Groups.Said.CAME.equals(x.kind), keeper = Groups.Said.KEEPER.equals(x.kind);
                l.text = l.mine && came ? getString(R.string.group_came_me) : l.mine && keeper ? getString(R.string.group_keeper_me)
                        : GroupUi.named(this, came ? R.string.group_came : keeper ? R.string.group_keeper : R.string.group_left, name(x.who));
                prev = null;
            }
            out.add(l);
        }
        if (!writers.isEmpty()) out.add(new Line(T_WRITING, "writing"));
        for (Line l : out) {
            Groups.Said x = l.x;
            l.look = l.type == T_SAID && x != null ? l.up + "|" + l.down + "|" + x.sending + "|" + x.failed + "|" + x.hearts + "|" + x.text + "|" + (x.gif == null ? "" : x.gif.id)
                    + "|" + (x.reply == null ? "" : x.reply.who + x.reply.text) + "|" + name(x.who) : l.text + "|" + l.face;
        }
        return out;
    }

    /** The list as it should be now; only what changed moves. {@code down}: to the newest, whatever they were reading. */
    private void draw(boolean down) {
        List<Line> before = lines, now = lines();
        boolean atBottom = layout.findLastVisibleItemPosition() >= before.size() - 2, fresh = before.isEmpty();
        lines = now;
        if (fresh) {
            adapter.notifyDataSetChanged();
        } else {
            DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return before.size(); }
                @Override public int getNewListSize() { return now.size(); }
                @Override public boolean areItemsTheSame(int a, int z) { return before.get(a).id.equals(now.get(z).id); }
                @Override public boolean areContentsTheSame(int a, int z) { return before.get(a).look.equals(now.get(z).look); }
            }, false).dispatchUpdatesTo(adapter);
        }
        if (down || atBottom || fresh) b.list.scrollToPosition(now.size() - 1);
        if (fresh) b.list.post(() -> b.list.setItemAnimator(moves));       // from now on words come in one by one
    }

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override public int getItemViewType(int position) { return lines.get(position).type; }

        @Override public int getItemCount() { return lines.size(); }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (type == T_SAID) return new SaidHolder(ItemGroupMessageBinding.inflate(inf, parent, false));
            if (type == T_WRITING) return new WritingHolder(ItemDmWritingBinding.inflate(inf, parent, false));
            return new NoteHolder(ItemGroupNoteBinding.inflate(inf, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Line l = lines.get(position);
            if (h instanceof SaidHolder) ((SaidHolder) h).bind(l);
            else if (h instanceof NoteHolder) ((NoteHolder) h).bind(l);
        }

        @Override
        public void onViewRecycled(@NonNull RecyclerView.ViewHolder h) {
            if (h instanceof SaidHolder) ((SaidHolder) h).whole();
        }
    }

    private final class NoteHolder extends RecyclerView.ViewHolder {
        final ItemGroupNoteBinding v;

        NoteHolder(ItemGroupNoteBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void bind(Line l) {
            v.face.setVisibility(l.face == null ? View.GONE : View.VISIBLE);
            if (l.face != null) v.face.setAvatar(l.face);
            v.text.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    l.intro ? new MiniCandle(GroupChatActivity.this, DmUi.candle(hours * 3600), 17, 1f) : null, null, null, null);
            v.text.setText(l.text);
        }
    }

    private static final class WritingHolder extends RecyclerView.ViewHolder implements WhisperAnimator.Comes {
        WritingHolder(ItemDmWritingBinding v) {
            super(v.getRoot());
            View root = v.getRoot();
            root.setPaddingRelative(Math.round(54 * root.getResources().getDisplayMetrics().density), root.getPaddingTop(), root.getPaddingEnd(), root.getPaddingBottom());
            v.bubble.setBackground(DmUi.bubble(root.getContext(), false, false, false));
            v.flame.onlyFlame();
        }

        @Override public int comes() { return FLAME; }
    }

    private final class SaidHolder extends RecyclerView.ViewHolder implements WhisperAnimator.Comes {
        final ItemGroupMessageBinding v;
        @Nullable Groups.Said x;
        private boolean mine;
        @NonNull private String drawn = "", drawnFor = "";
        @Nullable private ValueAnimator fire;

        SaidHolder(ItemGroupMessageBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        @Override public int comes() { return mine ? FROM_BOX : FROM_FLAME; }

        boolean ends(long now) {
            return x != null && x.endsMs() > 0 && x.endsMs() <= now + 250;
        }

        /** The words turn amber, the paper goes, they lift and a few sparks go up. */
        void burn() {
            whole();
            android.graphics.drawable.Drawable paper = v.bubble.getBackground();
            int ink = v.text.getCurrentTextColor();
            float up = 26 * getResources().getDisplayMetrics().density;
            int[] at = new int[2], in = new int[2];
            v.bubble.getLocationInWindow(at);
            b.embers.getLocationInWindow(in);
            b.embers.from(at[0] - in[0], at[1] - in[1] + v.bubble.getHeight(), v.bubble.getWidth());
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(900);
            a.addUpdateListener(t -> {
                float p = (float) t.getAnimatedValue(), warm = Math.min(1f, p / .28f), go = Math.max(0f, (p - .32f) / .68f);
                v.text.setTextColor(ColorUtils.blendARGB(ink, 0xFFF2B45E, warm));
                if (paper != null) paper.setAlpha(Math.round(255 * (1f - Math.min(1f, p / .5f))));
                v.holder.setAlpha(1f - go);
                v.holder.setTranslationY(-up * p * p * (3 - 2 * p));
                v.name.setAlpha(1f - go);
                v.face.setAlpha(1f - go);
            });
            fire = a;
            a.start();
        }

        /** Put back together, for the next words this row is used for. */
        void whole() {
            if (fire != null) fire.cancel();
            fire = null;
            v.holder.setAlpha(1f);
            v.holder.setTranslationY(0f);
            v.name.setAlpha(1f);
            v.face.setAlpha(1f);
            v.reactions.animate().cancel();
            v.reactions.setScaleX(1f);
            v.reactions.setScaleY(1f);
        }

        void bind(Line l) {
            Context c = GroupChatActivity.this;
            Groups.Said now = l.x;
            x = now;
            mine = l.mine;
            whole();
            if (now == null) return;
            float dp = getResources().getDisplayMetrics().density;
            Groups.Person p = mine ? null : people.get(now.who);
            v.row.setGravity(mine ? Gravity.END : Gravity.START);
            v.name.setVisibility(mine || l.up ? View.GONE : View.VISIBLE);
            v.name.setText(p == null ? "" : p.name);
            // Their face stands beside the first words of a run; the next ones keep its place free
            v.face.setVisibility(mine ? View.GONE : l.up ? View.INVISIBLE : View.VISIBLE);
            v.face.setAvatar(p == null ? null : p.face);
            v.face.setContentDescription(p == null ? null : p.name);
            v.face.setOnClickListener(mine || p == null ? null : t -> person(now.who));
            v.bubble.setBackground(DmUi.bubble(c, mine, l.up, l.down));
            v.bubble.setAlpha(now.sending ? .55f : 1f);
            int ink = ContextCompat.getColor(c, mine ? R.color.paper_ink : R.color.text_primary);
            v.text.setTextColor(ink);
            v.quoteText.setTextColor(ContextCompat.getColor(c, mine ? R.color.paper_meta : R.color.text_secondary));
            boolean words = !TextUtils.isEmpty(now.text), quoted = now.reply != null;
            v.text.setVisibility(words ? View.VISIBLE : View.GONE);
            v.text.setText(words ? now.text : null);
            v.gif.setVisibility(now.gif != null ? View.VISIBLE : View.GONE);
            GifViews.show(v.gif, now.gif, true);
            v.quote.setVisibility(quoted ? View.VISIBLE : View.GONE);
            if (quoted) {
                String who = now.reply.who == null ? "" : now.reply.who.equals(me) ? getString(R.string.group_you) : name(now.reply.who);
                String said = now.reply.gif && TextUtils.isEmpty(now.reply.text) ? getString(R.string.group_gif) : now.reply.text;
                v.quoteText.setText(now.reply.who == null || said == null ? getString(R.string.group_gone_words)
                        : who.isEmpty() ? said : getString(R.string.group_said, who, said));
            }
            boolean picture = now.gif != null && !words && !quoted;         // a GIF alone: a thin edge around it
            int side = Math.round((picture ? 5 : 16) * dp);
            v.bubble.setPadding(side, Math.round((picture ? 5 : 11) * dp), side, Math.round((picture ? 5 : 12) * dp));
            ViewGroup.MarginLayoutParams gp = (ViewGroup.MarginLayoutParams) v.gif.getLayoutParams();
            gp.bottomMargin = Math.round((words ? 8 : 0) * dp);
            v.gif.setLayoutParams(gp);

            StringBuilder r = new StringBuilder();
            int all = 0;
            for (String k : Reactions.KEYS) {
                Integer n = now.hearts.get(Reactions.emoji(k));
                if (n == null || n <= 0) continue;
                all += n;
                r.append(r.length() == 0 ? "" : " ").append(Reactions.emoji(k));
            }
            if (all > 1) r.append(" ").append(all);
            String hearts = r.toString();
            v.reactions.setVisibility(hearts.isEmpty() ? View.GONE : View.VISIBLE);
            v.reactions.setText(hearts);
            FrameLayout.LayoutParams rp = (FrameLayout.LayoutParams) v.reactions.getLayoutParams();
            rp.gravity = Gravity.BOTTOM | (mine ? Gravity.START : Gravity.END);
            v.reactions.setLayoutParams(rp);
            if (drawnFor.equals(now.key()) && !hearts.isEmpty() && !hearts.equals(drawn) && Motion.enabled()) {       // a new heart lands
                v.reactions.setScaleX(0f);
                v.reactions.setScaleY(0f);
                v.reactions.animate().scaleX(1f).scaleY(1f).setStartDelay(lift != null ? 220 : 0).setDuration(340).setInterpolator(Motion.SPRING).start();
            }
            drawn = hearts;
            drawnFor = now.key();
            v.row.setPadding(v.row.getPaddingLeft(), Math.round((l.up ? 4 : 14) * dp), v.row.getPaddingRight(), Math.round((hearts.isEmpty() ? 0 : 14) * dp));

            v.failed.setVisibility(now.failed ? View.VISIBLE : View.GONE);
            View.OnClickListener again = now.failed ? t -> {
                go(now);
                draw(false);
            } : null;
            v.failed.setOnClickListener(again);
            v.bubble.setOnClickListener(again);
            v.bubble.setOnLongClickListener(t -> {
                menu(now, v.bubble);
                return true;
            });
        }
    }
}
