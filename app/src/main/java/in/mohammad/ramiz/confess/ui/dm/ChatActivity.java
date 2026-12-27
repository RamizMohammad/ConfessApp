package in.mohammad.ramiz.confess.ui.dm;

import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.core.push.DmNotify;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.dm.DmSocket;
import in.mohammad.ramiz.confess.data.model.Gif;
import in.mohammad.ramiz.confess.data.model.PublicProfile;
import in.mohammad.ramiz.confess.data.repo.UserRepository;
import in.mohammad.ramiz.confess.databinding.ActivityChatBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmMarkBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmMessageBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmNoticeBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmWritingBinding;
import in.mohammad.ramiz.confess.databinding.ViewFirstDayBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.components.MiniCandle;
import in.mohammad.ramiz.confess.ui.components.Note;
import in.mohammad.ramiz.confess.ui.components.Say;
import in.mohammad.ramiz.confess.ui.feed.Reactions;
import in.mohammad.ramiz.confess.ui.gif.GifPicker;
import in.mohammad.ramiz.confess.ui.gif.GifViews;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.nav.Travel;
import in.mohammad.ramiz.confess.ui.people.BlockFlow;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.Motion;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * One chat. Opened by id (from Messages / a notification) or by alias (the profile's Message
 * button — the chat is opened on the server first). Screenshots are blocked here.
 *
 * My words are on paper, theirs on a dark plate; what one person says in a row sits closer together.
 *
 *   hold a message   it lifts ({@link MessageLift}): react, reply, copy, unsend (mine), delete for me, report (theirs)
 *   pull it right    reply
 *   under my words   "Sent"; then their small face, which moves down to the last ones they've read
 *                    (when both show receipts)
 *   they're writing  a flame where their words will be, and candlelight from below
 *   words that end   turn amber, lift and are gone in a few sparks (only the ones on screen)
 */
public class ChatActivity extends BaseActivity {

    public static final String EXTRA_CONVERSATION = "conversation";

    private static final long TYPING_SEND_GAP_MS = 3000, TYPING_IDLE_MS = 4000, TYPING_SHOWN_MS = 6000;

    private ActivityChatBinding b;
    private DmEngine engine;
    @Nullable private DmModels.Conv conv;
    private final List<DmMessage> items = new ArrayList<>();
    /** What the list shows: the messages, and the lines the app puts between them ({@link #lines}). */
    private List<Line> lines = new ArrayList<>();
    private final WhisperAnimator moves = new WhisperAnimator();
    @Nullable private MessageLift lift;
    /** Words are burning away: the list waits for them. */
    private boolean burning;
    private int barTop, barBottom;
    private final Adapter adapter = new Adapter();
    private LinearLayoutManager layout;
    @Nullable private DmMessage replyTo;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long typingSentAt;
    private boolean theyType;
    /** Their face came along from the page before. */
    private boolean arrived;
    /** Instead of the chat, while this account is too new to start one. */
    @Nullable private FirstDay firstDay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(b.bottom, (v, in) -> {
            androidx.core.graphics.Insets bars = in.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            barTop = bars.top;
            barBottom = Math.max(bars.bottom, in.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom);
            v.setPadding(0, 0, 0, barBottom);
            if (firstDay == null) b.glow.setTranslationY(-Math.max(0, barBottom - bars.bottom));       // the light stands on the keyboard
            return in;
        });
        engine = DmEngine.get(this);

        layout = new LinearLayoutManager(this);
        layout.setStackFromEnd(true);
        b.list.setLayoutManager(layout);
        b.list.setAdapter(adapter);
        b.list.setItemAnimator(null);                         // until the first words are there
        new ItemTouchHelper(swipeToReply).attachToRecyclerView(b.list);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        b.timer.setOnClickListener(v -> pickTimer());
        b.more.setOnClickListener(v -> chatMenu());
        b.who.setOnClickListener(v -> {
            if (conv != null && conv.with != null) Nav.profile(this, conv.with.alias);
        });
        b.replyClose.setOnClickListener(v -> setReply(null));
        b.gifButton.setOnClickListener(v -> GifPicker.show(this, this::sendGif));
        b.send.setOnClickListener(v -> sendText());
        b.input.addTextChangedListener(new SimpleTextWatcher(text -> {
            b.send.setEnabled(!text.trim().isEmpty());
            if (conv != null && !text.isEmpty()) typing();
        }));

        getOnBackPressedDispatcher().addCallback(this, liftBack);
        DmEvents.changes().observe(this, t -> reload());
        DmEvents.typing().observe(this, this::onTyping);
        DmEvents.setup().observe(this, s -> renderBars());

        String id = getIntent().getStringExtra(EXTRA_CONVERSATION);
        String alias = getIntent().getStringExtra(Nav.EXTRA_ALIAS);
        DmModels.Conv cached = id != null ? engine.cachedConv(id) : null;
        Travel.Carried face = arrives(savedInstanceState, () -> b.avatar);
        arrived = face != null;
        if (face != null) {                                  // who they are is known before the chat is open
            b.avatar.borrow(face.still);
            b.avatar.setAvatar(face.avatar);
            if (alias != null) b.alias.setText(alias);
            face.onGo = () -> Travel.rise(b.list, 40, 400);
            face.onBack = () -> Travel.sink(b.list, 28);
        }
        if (cached != null) show(cached);
        b.loading.setVisibility(cached == null ? View.VISIBLE : View.GONE);
        if (id != null) {
            engine.conversation(id, opened);
        } else if (alias != null) {
            engine.start(alias, opened);
        } else {
            finish();
        }
    }

    private final DmEngine.Done<DmModels.Conv> opened = new DmEngine.Done<DmModels.Conv>() {
        @Override public void ok(DmModels.Conv c) {
            b.loading.setVisibility(View.GONE);
            show(c);
        }

        @Override public void fail(@NonNull ApiException e) {
            b.loading.setVisibility(View.GONE);
            if (conv != null || isFinishing() || isDestroyed()) return;      // the saved copy is on screen already
            String alias = getIntent().getStringExtra(Nav.EXTRA_ALIAS);
            int hours = NewHere.hours(e);
            if (hours > 0 && alias != null) {                // too new to start a chat: a page of its own, until they can
                waitFirst(alias, hours);
                return;
            }
            String msg = e.is("DM_NOT_ALLOWED") && alias != null ? getString(R.string.dm_cant_send, alias)
                    : e.is("DM_REQUEST_LIMIT") || e.is("DM_NOT_ALLOWED") ? e.serverMessage
                    : getString(R.string.dm_open_failed);
            Say.bad(ChatActivity.this, msg.isEmpty() ? getString(R.string.dm_open_failed) : msg);
            finish();
        }
    };

    private void waitFirst(@NonNull String alias, int hours) {
        if (firstDay != null) return;
        b.alias.setText(alias);
        for (View v : new View[]{b.subtitle, b.timer, b.more, b.words, b.bottom}) v.setVisibility(View.GONE);
        ViewFirstDayBinding day = ViewFirstDayBinding.bind(b.firstDay.inflate());
        EdgeInsets.padBottom(day.getRoot(), false);
        firstDay = new FirstDay(day, b.glow, alias, hours, this::recreate);
        if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) firstDay.start();
        if (arrived) return;
        b.avatar.setVisibility(View.INVISIBLE);
        new UserRepository().profile(alias, new ApiCallback<PublicProfile>() {
            @Override public void onSuccess(PublicProfile p) {
                if (isDestroyed() || p == null) return;
                b.avatar.setAvatar(p.avatar);
                b.avatar.setAlpha(0f);
                b.avatar.setVisibility(View.VISIBLE);
                b.avatar.animate().alpha(1f).setDuration(Motion.enabled() ? 200 : 0).start();
            }

            @Override public void onError(ApiException error) {
                if (!isDestroyed()) b.avatar.setVisibility(View.GONE);
            }
        });
    }

    /** Screenshots and the recents thumbnail stay blank in chats, whatever the app-wide setting. */
    @Override
    protected void applySecureFlag() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    @Override
    protected void onStart() {
        super.onStart();
        DmSocket.acquire(this);
    }

    @Override
    protected void onStop() {
        DmSocket.release();
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (conv != null) {
            engine.setOpenChat(conv.id);
            DmNotify.cancel(this, conv.id);
            engine.markRead(conv);
        }
        engine.ensureOn(null);                        // first time here: keys are made automatically
        engine.syncNow();
        if (firstDay != null) firstDay.start();
    }

    @Override
    protected void onPause() {
        if (firstDay != null) firstDay.stop();
        engine.setOpenChat(null);
        if (conv != null) engine.typing(conv.id, false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (lift != null) lift.drop();
        super.onDestroy();
    }

    // ── The chat ─────────────────────────────────────────────────────────────

    private void show(@NonNull DmModels.Conv c) {
        boolean first = conv == null;
        conv = c;
        engine.remember(c);
        String alias = c.with != null ? c.with.alias : "";
        b.alias.setText(alias);
        b.avatar.setAvatar(c.with != null ? c.with.avatar : null);
        renderSubtitle();
        renderBars();
        engine.setOpenChat(c.id);
        if (first) {
            if (engine.cachedSettings() == null) engine.loadSettings(null);
            reload();
            engine.markRead(c);
        }
    }

    private void renderSubtitle() {
        if (conv == null) return;
        b.timer.setImageDrawable(new MiniCandle(this, DmUi.candle(conv.timerSeconds), 22, 1.4f));
        b.timer.setContentDescription(getString(R.string.cd_dm_timer) + ", " + DmUi.timer(this, conv.timerSeconds));
        b.subtitle.setPassing(theyType);
        b.subtitle.setText(theyType ? getString(R.string.dm_typing)
                : conv.incomingRequest() ? getString(R.string.dm_wants_in)
                : !conv.accepted() && conv.requestedByMe && !conv.canSend ? getString(R.string.dm_not_let_in)
                : conv.timerSeconds > 0 ? getString(R.string.dm_timer_sub, DmUi.timer(this, conv.timerSeconds))
                : getString(R.string.dm_timer_sub_off));
    }

    /** The box to write in, "let them in?", or why words can't be sent now. */
    private void renderBars() {
        if (conv == null) return;
        String alias = conv.with != null ? conv.with.alias : "";
        boolean ready = DmEvents.currentSetup() == DmEvents.Setup.ACTIVE;
        b.requestBar.setVisibility(View.GONE);
        b.blockedBar.setVisibility(View.GONE);
        b.inputBar.setVisibility(View.VISIBLE);
        b.blockedBar.setOnClickListener(null);
        b.blockedBar.setClickable(false);
        if (!ready) {
            DmEvents.Setup st = DmEvents.currentSetup();
            if (st == DmEvents.Setup.PENDING) {
                cantWrite(R.drawable.ic_lock, getString(R.string.dm_pending_chat, engine.myApproveCode()));
            } else if (st == DmEvents.Setup.FAILED) {
                cantWrite(R.drawable.ic_refresh, getString(R.string.dm_setup_failed_chat));
                b.blockedBar.setOnClickListener(v -> engine.ensureOn(null));
            } else {
                cantWrite(R.drawable.ic_lock, getString(R.string.dm_securing_title));   // keys are being made right now
            }
            return;
        }
        if (conv.incomingRequest()) {
            b.inputBar.setVisibility(View.GONE);
            b.requestBar.setVisibility(View.VISIBLE);
            b.requestText.setText(getString(R.string.dm_request_incoming, alias));
            b.requestAccept.setOnClickListener(v -> engine.accept(conv, new DmEngine.Done<DmModels.Conv>() {
                @Override public void ok(DmModels.Conv c) {
                    Haptics.click(ChatActivity.this);
                    show(c);
                }
                @Override public void fail(@NonNull ApiException e) { snack(e); }
            }));
            b.requestDelete.setOnClickListener(v -> engine.decline(conv, new DmEngine.Done<Boolean>() {
                @Override public void ok(Boolean v) { finish(); }
                @Override public void fail(@NonNull ApiException e) { snack(e); }
            }));
            b.requestBlock.setOnClickListener(v -> DmUi.blockOrReport(this, conv, lastOfTheirs(), this::finish));
            return;
        }
        if (Boolean.FALSE.equals(conv.ready)) {
            cantWrite(R.drawable.ic_lock, getString(R.string.dm_not_ready, alias));
        } else if (!conv.canSend) {
            cantWrite(conv.requestedByMe ? R.drawable.ic_mail_open : R.drawable.ic_lock,
                    getString(conv.requestedByMe ? R.string.dm_request_waiting : R.string.dm_cant_send, alias));
        }
    }

    private void cantWrite(int icon, @NonNull String why) {
        b.inputBar.setVisibility(View.GONE);
        b.blockedBar.setVisibility(View.VISIBLE);
        b.blockedBar.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        b.blockedBar.setText(why);
    }

    @Nullable
    private DmMessage lastOfTheirs() {
        for (int i = items.size() - 1; i >= 0; i--) if (!items.get(i).mine && !items.get(i).isNotice()) return items.get(i);
        return null;
    }

    private void reload() {
        if (conv == null) return;
        String id = conv.id;
        engine.messages(id, new DmEngine.Done<List<DmMessage>>() {
            @Override public void ok(List<DmMessage> list) {
                if (conv == null || !conv.id.equals(id) || isDestroyed()) return;
                if (burning) return;                         // it asks again once they are gone
                boolean first = items.isEmpty() && lines.size() <= 1;
                DmMessage was = items.isEmpty() ? null : items.get(items.size() - 1);
                items.clear();
                items.addAll(list);
                DmMessage last = items.isEmpty() ? null : items.get(items.size() - 1);
                boolean more = last != null && (was == null || !was.id.equals(last.id));
                if (more && !last.mine) theyType = false;    // the flame has become their words
                draw(first || (more && last.mine));
                if (theyType != b.glow.isSelected()) glow();
                renderSubtitle();
                scheduleExpiry();
                if (!isFinishing() && hasWindowFocus()) engine.markRead(conv);
            }
            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    /** The list as it should be now; only what changed moves. {@code down}: go to the newest whatever they were reading. */
    private void draw(boolean down) {
        List<Line> before = lines, now = lines();
        boolean atBottom = layout.findLastVisibleItemPosition() >= before.size() - 2;
        boolean fresh = before.size() <= 1;
        lines = now;
        if (fresh) {
            adapter.notifyDataSetChanged();
        } else {
            DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return before.size(); }
                @Override public int getNewListSize() { return now.size(); }
                @Override public boolean areItemsTheSame(int a, int z) { return before.get(a).id.equals(now.get(z).id); }
                @Override public boolean areContentsTheSame(int a, int z) { return before.get(a).look.equals(now.get(z).look); }
            }, now.size() < 600).dispatchUpdatesTo(adapter);
        }
        if (down || atBottom || fresh) b.list.scrollToPosition(now.size() - 1);
        if (fresh && now.size() > 1) b.list.post(() -> b.list.setItemAnimator(moves));      // from now on words come in one by one
    }

    /** Wake at the moment the next words end. */
    private void scheduleExpiry() {
        handler.removeCallbacks(expire);
        long next = Long.MAX_VALUE;
        for (DmMessage m : items) if (m.expiresAt > 0) next = Math.min(next, m.expiresAt);
        if (next != Long.MAX_VALUE) handler.postDelayed(expire, Math.max(300, next - System.currentTimeMillis() + 60));
    }

    private final Runnable expire = this::burn;

    /** Words that have come to their end: the ones on screen burn away first, then the list closes up. */
    private void burn() {
        long now = System.currentTimeMillis();
        boolean any = false;
        if (Motion.enabled() && hasWindowFocus() && lift == null) {
            for (int i = 0; i < b.list.getChildCount(); i++) {
                RecyclerView.ViewHolder h = b.list.getChildViewHolder(b.list.getChildAt(i));
                if (h instanceof MessageHolder && ((MessageHolder) h).ends(now)) {
                    ((MessageHolder) h).burn();
                    any = true;
                }
            }
        }
        if (!any) {
            reload();
            return;
        }
        burning = true;
        handler.postDelayed(() -> {
            burning = false;
            reload();
        }, 960);
    }

    // ── Sending ──────────────────────────────────────────────────────────────

    private void sendText() {
        if (conv == null) return;
        String text = b.input.getText() == null ? "" : b.input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (text.length() > DmEngine.TEXT_MAX) {
            Note.bad(b.root, R.string.dm_too_long, Snackbar.LENGTH_SHORT).show();
            return;
        }
        Haptics.tick(this);
        b.input.setText("");
        engine.typing(conv.id, false);
        typingSentAt = 0;
        pop(b.send);
        engine.send(conv, text, null, replyTo, afterSend);
        setReply(null);
    }

    private void sendGif(@NonNull Gif gif) {
        if (conv == null) return;
        engine.send(conv, null, gif, replyTo, afterSend);
        setReply(null);
    }

    private final DmEngine.Done<DmMessage> afterSend = new DmEngine.Done<DmMessage>() {
        @Override public void ok(DmMessage m) {
            if (m != null && m.state == DmMessage.FAILED && m.data.error != null && conv != null) {
                if ("DM_REQUEST_PENDING".equals(m.data.error) || "DM_NOT_READY".equals(m.data.error)) {
                    engine.conversation(conv.id, opened);
                }
            } else if (conv != null && !conv.accepted() && conv.requestedByMe) {
                engine.conversation(conv.id, opened);            // the one request message went
            }
        }
        @Override public void fail(@NonNull ApiException e) { snack(e); }
    };

    private void typing() {
        if (conv == null) return;
        long now = System.currentTimeMillis();
        if (now - typingSentAt > TYPING_SEND_GAP_MS) {
            typingSentAt = now;
            engine.typing(conv.id, true);
        }
        handler.removeCallbacks(stopTyping);
        handler.postDelayed(stopTyping, TYPING_IDLE_MS);
    }

    private final Runnable stopTyping = () -> {
        if (conv != null) engine.typing(conv.id, false);
        typingSentAt = 0;
    };

    private void onTyping(@Nullable DmEvents.Typing t) {
        if (t == null || conv == null || !t.conv.equals(conv.id)) return;
        if (System.currentTimeMillis() - t.at > TYPING_SHOWN_MS) return;
        writing(t.on);
        handler.removeCallbacks(typingOff);
        if (t.on) handler.postDelayed(typingOff, TYPING_SHOWN_MS);
    }

    private final Runnable typingOff = () -> writing(false);

    private void writing(boolean on) {
        if (on == theyType) return;
        theyType = on;
        renderSubtitle();
        glow();
        if (!burning && lines.size() > 0) draw(false);
    }

    /** More candlelight while they're writing. */
    private void glow() {
        b.glow.setSelected(theyType);
        b.glow.animate().alpha(theyType ? 1f : .3f).setDuration(Motion.enabled() ? 600 : 0).start();
    }

    /** A small press, so the button answers before the words are on their way. */
    private static void pop(@NonNull View v) {
        if (!Motion.enabled()) return;
        v.animate().scaleX(.86f).scaleY(.86f).setDuration(80).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(Motion.SPRING).start()).start();
    }

    private void setReply(@Nullable DmMessage m) {
        replyTo = m;
        b.replyBar.setVisibility(m == null ? View.GONE : View.VISIBLE);
        if (m == null || conv == null) return;
        b.replyWho.setText(m.mine ? getString(R.string.dm_reply_to_you) : conv.with != null ? conv.with.alias : "");
        b.replyText.setText(m.isGif() ? getString(R.string.dm_preview_gif) : m.preview());
        if (b.inputBar.getVisibility() != View.VISIBLE) return;
        b.input.requestFocus();
        androidx.core.view.WindowCompat.getInsetsController(getWindow(), b.input).show(androidx.core.view.WindowInsetsCompat.Type.ime());
    }

    // ── Menus ────────────────────────────────────────────────────────────────

    private void pickTimer() {
        if (conv == null || (!conv.accepted() && !conv.requestedByMe)) return;
        DmUi.timerSheet(this, conv.timerSeconds, secs -> engine.setTimer(conv, secs, new DmEngine.Done<DmModels.Conv>() {
            @Override public void ok(DmModels.Conv c) { show(c); }
            @Override public void fail(@NonNull ApiException e) { snack(e); }
        }));
    }

    private void chatMenu() {
        if (conv == null) return;
        String alias = conv.with != null ? conv.with.alias : "";
        ChoiceSheet.with(this)
                .title(alias)
                .option(R.drawable.ic_flame, getString(R.string.dm_info_timer), DmUi.timer(this, conv.timerSeconds), false,
                        this::pickTimer)
                .option(R.drawable.ic_shield, getString(R.string.dm_info_safety), getString(R.string.dm_info_safety_sub),
                        false, this::showSafetyCode)
                .option(R.drawable.ic_trash, getString(R.string.dm_info_delete), getString(R.string.dm_info_delete_sub),
                        false, this::confirmDelete)
                .danger(R.drawable.ic_ban, getString(R.string.dm_info_block, alias), null,
                        () -> BlockFlow.confirm(this, alias, conv.with != null ? conv.with.avatar : null, this::finish))
                .show();
    }

    private void showSafetyCode() {
        if (conv == null) return;
        String alias = conv.with != null ? conv.with.alias : "";
        engine.safetyCode(conv, new DmEngine.Done<String>() {
            @Override public void ok(String code) {
                StringBuilder grouped = new StringBuilder();
                for (int i = 0; i < code.length(); i += 5) {
                    if (i > 0) grouped.append(i % 20 == 0 ? "\n" : "  ");
                    grouped.append(code, i, Math.min(code.length(), i + 5));
                }
                ConfessDialog.with(ChatActivity.this)
                        .icon(R.drawable.ic_shield)
                        .title(R.string.dm_info_safety)
                        .body(getString(R.string.dm_safety_body, grouped.toString()))
                        .single()
                        .primary(R.string.dm_ok, ConfessDialog::dismiss)
                        .show();
            }
            @Override public void fail(@NonNull ApiException e) { snack(e); }
        });
    }

    private void confirmDelete() {
        if (conv == null) return;
        ConfessDialog.with(this)
                .icon(R.drawable.ic_trash)
                .title(R.string.dm_delete_title)
                .body(getString(R.string.dm_delete_body, conv.with != null ? conv.with.alias : ""))
                .danger()
                .primary(R.string.dm_info_delete, d -> {
                    d.busy(true);
                    engine.deleteChat(conv, new DmEngine.Done<Boolean>() {
                        @Override public void ok(Boolean v) { d.done(ChatActivity.this::finish); }
                        @Override public void fail(@NonNull ApiException e) { d.error(e.userMessage(ChatActivity.this)); }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    /** Held down: the words lift, hearts above them, choices below. */
    private void messageMenu(@NonNull DmMessage m, @NonNull View bubble) {
        if (conv == null || m.isNotice() || burning || (lift != null && lift.open())) return;
        Haptics.click(this);
        MessageLift l = new MessageLift(b.root, b.page, bubble, m.mine, barTop, barBottom);
        lift = l;
        liftBack.setEnabled(true);
        l.onClosed(() -> {
            liftBack.setEnabled(false);
            if (lift == l) lift = null;
        });
        l.hearts(m.data.reactions.get(myAliasLower()), key -> engine.react(conv, m, key));
        l.when(m.expiresAt > 0 ? getString(R.string.dm_when_left, DmUi.clock(m.sentAt), DmUi.until(this, m.expiresAt)) : DmUi.clock(m.sentAt));
        if (conv.accepted() || conv.canSend) l.row(R.drawable.ic_undo, R.string.dm_menu_reply, false, () -> setReply(m));
        if (m.data.text != null && !m.data.text.isEmpty()) {
            l.row(R.drawable.ic_contents, R.string.dm_menu_copy, false, () -> copy(m.data.text));
        }
        if (m.mine) {
            l.row(R.drawable.ic_trash, R.string.dm_menu_unsend, true, () -> confirmUnsend(m));
        } else {
            l.row(R.drawable.ic_eye_off, R.string.dm_menu_delete_here, false, () -> engine.deleteHere(m));
            l.row(R.drawable.ic_flag, R.string.dm_menu_report, true, () -> DmUi.report(this, conv, m));
        }
        l.show();
    }

    private final OnBackPressedCallback liftBack = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (lift != null) lift.close(null);
        }
    };

    private void confirmUnsend(@NonNull DmMessage m) {
        ConfessDialog.with(this)
                .icon(R.drawable.ic_trash)
                .title(R.string.dm_unsend_title)
                .body(R.string.dm_unsend_body)
                .danger()
                .primary(R.string.dm_menu_unsend, d -> {
                    d.dismiss();
                    if (conv != null) engine.unsend(conv, m, new DmEngine.Done<Boolean>() {
                        @Override public void ok(Boolean v) { }
                        @Override public void fail(@NonNull ApiException e) { snack(e); }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void copy(@NonNull String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("message", text));
        Say.ok(this, R.string.dm_copied);
    }

    private String myAliasLower() {
        in.mohammad.ramiz.confess.data.model.Me me = in.mohammad.ramiz.confess.data.session.SessionManager.get().cachedMe();
        return me == null || me.alias == null ? "" : me.alias.toLowerCase(java.util.Locale.ROOT);
    }

    private void snack(@NonNull ApiException e) {
        Note.bad(b.root, e.userMessage(this), Snackbar.LENGTH_LONG).show();
    }

    /** Pulled to the right, a message springs back and is the one I'm answering. */
    private final ItemTouchHelper.SimpleCallback swipeToReply = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT) {
        private boolean armed;

        @Override
        public int getSwipeDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            return vh instanceof MessageHolder && b.inputBar.getVisibility() == View.VISIBLE ? super.getSwipeDirs(rv, vh) : 0;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder t) {
            return false;
        }

        // It never goes all the way: it always comes back
        @Override public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder vh) { return 2f; }
        @Override public float getSwipeEscapeVelocity(float usual) { return Float.MAX_VALUE; }
        @Override public float getSwipeVelocityThreshold(float usual) { return 0f; }
        @Override public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) { }

        @Override
        public void onChildDraw(@NonNull Canvas c, @NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh, float dx, float dy,
                                int state, boolean pulling) {
            float dp = getResources().getDisplayMetrics().density, far = 76 * dp;
            float x = dx <= 0 ? 0 : far * (1f - (float) Math.exp(-dx / (1.35f * far)));      // heavier the further it goes
            if (pulling) {
                boolean enough = x > 42 * dp;
                if (enough && !armed) Haptics.tick(ChatActivity.this);
                armed = enough;
            } else if (armed) {
                armed = false;
                DmMessage m = ((MessageHolder) vh).m;
                if (m != null) b.list.post(() -> setReply(m));
            }
            vh.itemView.setTranslationX(x);
        }
    };

    // ── The list ─────────────────────────────────────────────────────────────

    private static final int T_INTRO = 0, T_NOTICE = 1, T_MESSAGE = 2, T_MARK = 3, T_WRITING = 4, T_WHEN = 5;
    /** Longer quiet than this, and the time is said again. */
    private static final long QUIET_MS = 60 * 60 * 1000L;

    /** One row: a message, or a line between messages. {@code look} changes when it has to be drawn again. */
    private static final class Line {
        final int type;
        @NonNull final String id;
        @NonNull String look = "";
        @Nullable DmMessage m;
        /** Words by the same person right before / after. */
        boolean up, down;
        @NonNull CharSequence text = "";
        boolean mine;

        Line(int type, @NonNull String id) {
            this.type = type;
            this.id = id;
        }
    }

    @NonNull
    private List<Line> lines() {
        List<Line> out = new ArrayList<>(items.size() + 6);
        Line intro = new Line(T_INTRO, "intro");
        int timer = conv != null ? conv.timerSeconds : 0;
        intro.look = String.valueOf(timer);
        out.add(intro);
        int read = -1;
        if (showsRead()) for (int i = items.size() - 1; i >= 0 && read < 0; i--) {
            if (items.get(i).mine && items.get(i).state == DmMessage.READ) read = i;
        }
        Line prev = null;                                     // the message right above, with nothing in between
        for (int i = 0; i < items.size(); i++) {
            DmMessage m = items.get(i), last = i == 0 ? null : items.get(i - 1);
            if (last == null || m.sentAt - last.sentAt > QUIET_MS) {
                Line w = new Line(T_WHEN, "when:" + m.id);
                w.text = DmUi.clock(m.sentAt);
                w.look = w.text.toString();
                out.add(w);
                prev = null;
            }
            Line l = new Line(m.isNotice() ? T_NOTICE : T_MESSAGE, m.id);
            l.m = m;
            l.mine = m.mine;
            if (l.type == T_MESSAGE) {
                l.up = prev != null && prev.mine == m.mine && prev.m != null && !carriesMore(prev.m);
                if (l.up) prev.down = true;
                prev = l;
            } else {
                prev = null;
            }
            out.add(l);
            if (i == read) {
                Line face = new Line(T_MARK, "read");
                face.look = conv != null && conv.with != null ? String.valueOf(conv.with.avatar) : "";
                face.mine = true;
                out.add(face);
                prev = null;
            }
        }
        DmMessage end = items.isEmpty() ? null : items.get(items.size() - 1);
        if (end != null && !end.isNotice() && read != items.size() - 1 && !(end.mine && end.state < DmMessage.SENT)) {
            Line t = new Line(T_MARK, end.mine ? "sent" : "said:" + end.id);
            t.mine = end.mine;
            t.text = !end.mine ? DmUi.clock(end.sentAt)
                    : getString(conv != null && !conv.accepted() && conv.requestedByMe ? R.string.dm_sent_waiting : R.string.dm_sent);
            t.look = t.text.toString();
            out.add(t);
        }
        if (theyType) out.add(new Line(T_WRITING, "writing"));
        for (Line l : out) if (l.m != null) l.look = l.up + "|" + l.down + "|" + m(l.m);
        return out;
    }

    /** Hearts on its corner, or "not sent" under it: the next words keep their distance. */
    private static boolean carriesMore(@NonNull DmMessage m) {
        return !m.data.reactions.isEmpty() || m.state == DmMessage.FAILED;
    }

    @NonNull
    private static String m(@NonNull DmMessage m) {
        boolean pale = m.mine && m.state <= DmMessage.SENDING;
        return pale + "|" + (m.state == DmMessage.FAILED) + "|" + m.data.reactions + "|" + m.data.text + "|" + m.data.gifId
                + "|" + m.data.quote + "|" + m.data.notice + "|" + m.data.noticeArg;
    }

    private boolean showsRead() {
        return conv != null && conv.with != null && conv.with.readReceipts
                && (engine.cachedSettings() == null || engine.cachedSettings().readReceipts);
    }

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemViewType(int position) {
            return lines.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            switch (type) {
                case T_MESSAGE: return new MessageHolder(ItemDmMessageBinding.inflate(inf, parent, false));
                case T_MARK: return new MarkHolder(ItemDmMarkBinding.inflate(inf, parent, false));
                case T_WRITING: return new WritingHolder(ItemDmWritingBinding.inflate(inf, parent, false));
                default: return new NoticeHolder(ItemDmNoticeBinding.inflate(inf, parent, false));
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            Line l = lines.get(position);
            if (h instanceof MessageHolder) ((MessageHolder) h).bind(l);
            else if (h instanceof MarkHolder) ((MarkHolder) h).bind(l);
            else if (h instanceof NoticeHolder) ((NoticeHolder) h).bind(l);
        }

        @Override
        public void onViewRecycled(@NonNull RecyclerView.ViewHolder h) {
            if (h instanceof MessageHolder) ((MessageHolder) h).whole();
        }

        @Override
        public int getItemCount() {
            return lines.size();
        }
    }

    /** A line in the middle: how long words last, the time, something that changed. */
    private final class NoticeHolder extends RecyclerView.ViewHolder {
        final ItemDmNoticeBinding v;

        NoticeHolder(ItemDmNoticeBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void bind(Line l) {
            boolean intro = l.type == T_INTRO;
            int timer = conv != null ? conv.timerSeconds : 0;
            v.text.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    intro ? new MiniCandle(ChatActivity.this, DmUi.candle(timer), 17, 1f) : null, null, null, null);
            v.text.setText(intro ? timer > 0 ? getString(R.string.dm_encrypted_intro, DmUi.timer(ChatActivity.this, timer))
                    : getString(R.string.dm_encrypted_intro_off) : l.m != null ? DmUi.notice(ChatActivity.this, l.m) : l.text);
            boolean code = intro || (l.m != null && "code_changed".equals(l.m.data.notice));
            v.text.setOnClickListener(code ? x -> showSafetyCode() : null);
            v.text.setClickable(code);
        }
    }

    /** Under the words: "Sent", the time, or the face of whoever has read this far. */
    private final class MarkHolder extends RecyclerView.ViewHolder {
        final ItemDmMarkBinding v;

        MarkHolder(ItemDmMarkBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void bind(Line l) {
            boolean face = "read".equals(l.id);
            v.row.setGravity(l.mine ? Gravity.END : Gravity.START);
            v.text.setVisibility(face ? View.GONE : View.VISIBLE);
            v.face.setVisibility(face ? View.VISIBLE : View.GONE);
            if (!face) {
                v.text.setText(l.text);
                return;
            }
            String alias = conv != null && conv.with != null ? conv.with.alias : "";
            v.face.setAvatar(conv != null && conv.with != null ? conv.with.avatar : null);
            v.face.setContentDescription(getString(R.string.cd_dm_read, alias));
        }
    }

    private static final class WritingHolder extends RecyclerView.ViewHolder implements WhisperAnimator.Comes {
        WritingHolder(ItemDmWritingBinding v) {
            super(v.getRoot());
            v.bubble.setBackground(DmUi.bubble(v.getRoot().getContext(), false, false, false));
            v.flame.onlyFlame();
        }

        @Override public int comes() { return FLAME; }
    }

    private final class MessageHolder extends RecyclerView.ViewHolder implements WhisperAnimator.Comes {
        final ItemDmMessageBinding v;
        @Nullable DmMessage m;
        /** What was on its corner when it was last drawn: a new heart lands. */
        @NonNull private String drawn = "";
        @Nullable private ValueAnimator fire;

        MessageHolder(ItemDmMessageBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        @Override
        public int comes() {
            return m != null && m.mine ? FROM_BOX : FROM_FLAME;
        }

        boolean ends(long now) {
            return m != null && m.expiresAt > 0 && m.expiresAt <= now + 250;
        }

        /** The words turn amber, the paper goes, they lift and a few sparks go up. It stays gone: the list takes it out. */
        void burn() {
            whole();
            android.graphics.drawable.Drawable paper = v.bubble.getBackground();
            int ink = v.text.getCurrentTextColor(), amber = 0xFFF2B45E;
            float up = 26 * getResources().getDisplayMetrics().density;
            int[] at = new int[2], in = new int[2];
            v.bubble.getLocationInWindow(at);
            b.embers.getLocationInWindow(in);
            b.embers.from(at[0] - in[0], at[1] - in[1] + v.bubble.getHeight(), v.bubble.getWidth());
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(900);
            a.addUpdateListener(x -> {
                float p = (float) x.getAnimatedValue(), warm = Math.min(1f, p / .28f), go = Math.max(0f, (p - .32f) / .68f);
                v.text.setTextColor(ColorUtils.blendARGB(ink, amber, warm));
                if (paper != null) paper.setAlpha(Math.round(255 * (1f - Math.min(1f, p / .5f))));
                v.holder.setAlpha(1f - go);
                v.holder.setTranslationY(-up * p * p * (3 - 2 * p));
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
            v.reactions.animate().cancel();
            v.reactions.setScaleX(1f);
            v.reactions.setScaleY(1f);
        }

        void bind(Line l) {
            Context c = ChatActivity.this;
            DmMessage was = m, m = l.m;
            this.m = m;
            whole();
            if (m == null) return;
            float dp = getResources().getDisplayMetrics().density;
            boolean failed = m.mine && m.state == DmMessage.FAILED;
            v.row.setGravity(m.mine ? Gravity.END : Gravity.START);
            v.bubble.setVisibility(View.VISIBLE);
            v.bubble.setBackground(DmUi.bubble(c, m.mine, l.up, l.down));
            v.bubble.setAlpha(m.mine && m.state <= DmMessage.SENDING ? .55f : 1f);
            int ink = ContextCompat.getColor(c, m.mine ? R.color.paper_ink : R.color.text_primary);
            v.text.setTextColor(ink);
            v.quoteText.setTextColor(ContextCompat.getColor(c, m.mine ? R.color.paper_meta : R.color.text_secondary));

            boolean hasText = m.data.text != null && !m.data.text.isEmpty();
            v.text.setVisibility(hasText ? View.VISIBLE : View.GONE);
            v.text.setText(hasText ? m.data.text : null);
            Gif g = DmUi.gif(m);
            v.gif.setVisibility(g != null ? View.VISIBLE : View.GONE);
            GifViews.show(v.gif, g, true);
            boolean quoted = m.data.replyTo != null;
            v.quote.setVisibility(quoted ? View.VISIBLE : View.GONE);
            if (quoted) {
                DmMessage target = null;
                for (DmMessage x : items) if (x.id.equals(m.data.replyTo)) { target = x; break; }
                v.quoteText.setText(target != null ? (target.isGif() ? getString(R.string.dm_preview_gif) : target.preview())
                        : m.data.quote == null ? "" : m.data.quote);
            }
            boolean picture = g != null && !hasText && !quoted;             // a GIF alone: a thin edge around it
            int side = Math.round((picture ? 5 : 16) * dp);
            v.bubble.setPadding(side, Math.round((picture ? 5 : 11) * dp), side, Math.round((picture ? 5 : 12) * dp));
            ViewGroup.MarginLayoutParams gp = (ViewGroup.MarginLayoutParams) v.gif.getLayoutParams();
            gp.bottomMargin = Math.round((hasText ? 8 : 0) * dp);
            v.gif.setLayoutParams(gp);

            StringBuilder r = new StringBuilder();
            for (Map.Entry<String, String> e : m.data.reactions.entrySet()) {
                String emoji = Reactions.emoji(e.getValue());
                if (r.indexOf(emoji) < 0) r.append(r.length() == 0 ? "" : " ").append(emoji);
            }
            if (m.data.reactions.size() > 1 && r.indexOf(" ") < 0) r.append(" ").append(m.data.reactions.size());
            String hearts = r.toString();
            v.reactions.setVisibility(hearts.isEmpty() ? View.GONE : View.VISIBLE);
            v.reactions.setText(hearts);
            FrameLayout.LayoutParams rp = (FrameLayout.LayoutParams) v.reactions.getLayoutParams();
            rp.gravity = Gravity.BOTTOM | (m.mine ? Gravity.START : Gravity.END);
            v.reactions.setLayoutParams(rp);
            if (was != null && was.id.equals(m.id) && !hearts.isEmpty() && !hearts.equals(drawn) && Motion.enabled()) {
                v.reactions.setScaleX(0f);
                v.reactions.setScaleY(0f);
                v.reactions.animate().scaleX(1f).scaleY(1f).setStartDelay(lift != null ? 220 : 0).setDuration(340)
                        .setInterpolator(Motion.SPRING).start();
            }
            drawn = hearts;
            v.row.setPadding(v.row.getPaddingLeft(), Math.round((l.up ? 4 : 14) * dp), v.row.getPaddingRight(),
                    Math.round((hearts.isEmpty() ? 0 : 14) * dp));

            v.failed.setVisibility(failed ? View.VISIBLE : View.GONE);
            View.OnClickListener again = failed ? x -> {
                if (conv != null) engine.retry(conv, m);
            } : null;
            v.failed.setOnClickListener(again);
            v.bubble.setOnClickListener(again);
            v.bubble.setOnLongClickListener(x -> {
                messageMenu(m, v.bubble);
                return true;
            });
        }
    }
}
