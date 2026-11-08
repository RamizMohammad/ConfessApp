package in.mohammad.ramiz.confess.ui.dm;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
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
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.DmEngine;
import in.mohammad.ramiz.confess.data.dm.DmEvents;
import in.mohammad.ramiz.confess.data.dm.DmMessage;
import in.mohammad.ramiz.confess.data.dm.DmModels;
import in.mohammad.ramiz.confess.data.dm.DmSocket;
import in.mohammad.ramiz.confess.data.model.Gif;
import in.mohammad.ramiz.confess.databinding.ActivityChatBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmMessageBinding;
import in.mohammad.ramiz.confess.databinding.ItemDmNoticeBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.ChoiceSheet;
import in.mohammad.ramiz.confess.ui.components.ConfessDialog;
import in.mohammad.ramiz.confess.ui.feed.Reactions;
import in.mohammad.ramiz.confess.ui.gif.GifPicker;
import in.mohammad.ramiz.confess.ui.gif.GifViews;
import in.mohammad.ramiz.confess.ui.nav.Nav;
import in.mohammad.ramiz.confess.ui.people.BlockFlow;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;

/**
 * One chat. Opened by id (from Messages / a notification) or by alias (the profile's Message
 * button — the chat is opened on the server first). Screenshots are blocked here.
 *
 *   hold a message   react · reply · copy · unsend (mine) · delete for me · report (theirs)
 *   swipe it right   reply
 *   ticks            clock = sending · ✓ sent · ✓✓ delivered · amber ✓✓ read (when both show receipts)
 */
public class ChatActivity extends BaseActivity {

    public static final String EXTRA_CONVERSATION = "conversation";

    private static final long TYPING_SEND_GAP_MS = 3000, TYPING_IDLE_MS = 4000, TYPING_SHOWN_MS = 6000;

    private ActivityChatBinding b;
    private DmEngine engine;
    @Nullable private DmModels.Conv conv;
    private final List<DmMessage> items = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private LinearLayoutManager layout;
    @Nullable private DmMessage replyTo;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long typingSentAt;
    private boolean theyType;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, true);
        engine = DmEngine.get(this);

        layout = new LinearLayoutManager(this);
        layout.setStackFromEnd(true);
        b.list.setLayoutManager(layout);
        b.list.setAdapter(adapter);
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

        DmEvents.changes().observe(this, t -> reload());
        DmEvents.typing().observe(this, this::onTyping);
        DmEvents.setup().observe(this, s -> renderBars());

        String id = getIntent().getStringExtra(EXTRA_CONVERSATION);
        String alias = getIntent().getStringExtra(Nav.EXTRA_ALIAS);
        DmModels.Conv cached = id != null ? engine.cachedConv(id) : null;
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
            if (conv != null) return;                        // the saved copy is on screen already
            String alias = getIntent().getStringExtra(Nav.EXTRA_ALIAS);
            String msg = e.is("DM_NOT_ALLOWED") && alias != null ? getString(R.string.dm_cant_send, alias)
                    : e.is("DM_REQUEST_LIMIT") || e.is("DM_NOT_ALLOWED") ? e.serverMessage
                    : getString(R.string.dm_open_failed);
            Toast.makeText(ChatActivity.this, msg.isEmpty() ? getString(R.string.dm_open_failed) : msg, Toast.LENGTH_LONG).show();
            finish();
        }
    };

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
    }

    @Override
    protected void onPause() {
        engine.setOpenChat(null);
        if (conv != null) engine.typing(conv.id, false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ── The chat ─────────────────────────────────────────────────────────────

    private void show(@NonNull DmModels.Conv c) {
        boolean first = conv == null;
        conv = c;
        engine.remember(c);
        String alias = c.with != null ? c.with.alias : "";
        b.alias.setText("@" + alias);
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
        if (theyType) {
            b.subtitle.setText(R.string.dm_typing);
            b.subtitle.setTextColor(ContextCompat.getColor(this, R.color.amber));
            return;
        }
        b.subtitle.setTextColor(ContextCompat.getColor(this, R.color.text_muted));
        b.subtitle.setText(conv.timerSeconds > 0 ? getString(R.string.dm_timer_sub, DmUi.timer(this, conv.timerSeconds))
                : getString(R.string.dm_timer_sub_off));
        b.timer.setIconTint(ColorStateList.valueOf(ContextCompat.getColor(this,
                conv.timerSeconds > 0 ? R.color.amber : R.color.text_secondary)));
    }

    /** Request banner, "can't send" line or the composer. */
    private void renderBars() {
        if (conv == null) return;
        String alias = conv.with != null ? conv.with.alias : "";
        boolean ready = DmEvents.currentSetup() == DmEvents.Setup.ACTIVE;
        b.requestBar.setVisibility(View.GONE);
        b.blockedBar.setVisibility(View.GONE);
        b.inputBar.setVisibility(View.VISIBLE);
        b.blockedBar.setOnClickListener(null);
        if (!ready) {
            b.inputBar.setVisibility(View.GONE);
            b.blockedBar.setVisibility(View.VISIBLE);
            DmEvents.Setup st = DmEvents.currentSetup();
            if (st == DmEvents.Setup.PENDING) {
                b.blockedBar.setText(getString(R.string.dm_pending_body, engine.myApproveCode()));
            } else if (st == DmEvents.Setup.FAILED) {
                b.blockedBar.setText(getString(R.string.dm_setup_failed_title) + " · " + getString(R.string.dm_try_again));
                b.blockedBar.setOnClickListener(v -> engine.ensureOn(null));
            } else {
                b.blockedBar.setText(R.string.dm_securing_title);   // keys are being made right now
            }
            return;
        }
        if (conv.incomingRequest()) {
            b.requestBar.setVisibility(View.VISIBLE);
            b.requestText.setText(getString(R.string.dm_request_incoming, alias));
            b.requestAccept.setOnClickListener(v -> engine.accept(conv, new DmEngine.Done<DmModels.Conv>() {
                @Override public void ok(DmModels.Conv c) { show(c); }
                @Override public void fail(@NonNull ApiException e) { snack(e); }
            }));
            b.requestDelete.setOnClickListener(v -> engine.decline(conv, new DmEngine.Done<Boolean>() {
                @Override public void ok(Boolean v) { finish(); }
                @Override public void fail(@NonNull ApiException e) { snack(e); }
            }));
            b.requestBlock.setOnClickListener(v -> BlockFlow.confirm(this, alias, this::finish));
            return;
        }
        if (Boolean.FALSE.equals(conv.ready)) {
            b.inputBar.setVisibility(View.GONE);
            b.blockedBar.setVisibility(View.VISIBLE);
            b.blockedBar.setText(getString(R.string.dm_not_ready, alias));
            return;
        }
        if (!conv.canSend) {
            b.inputBar.setVisibility(View.GONE);
            b.blockedBar.setVisibility(View.VISIBLE);
            b.blockedBar.setText(conv.requestedByMe ? getString(R.string.dm_request_waiting, alias)
                    : getString(R.string.dm_cant_send, alias));
        }
    }

    private void reload() {
        if (conv == null) return;
        String id = conv.id;
        engine.messages(id, new DmEngine.Done<List<DmMessage>>() {
            @Override public void ok(List<DmMessage> list) {
                if (conv == null || !conv.id.equals(id)) return;
                boolean atBottom = layout.findLastVisibleItemPosition() >= adapter.getItemCount() - 2;
                int before = items.size();
                items.clear();
                items.addAll(list);
                adapter.notifyDataSetChanged();
                if (atBottom || before == 0 || items.size() > before) b.list.scrollToPosition(adapter.getItemCount() - 1);
                scheduleExpiry();
                if (!isFinishing() && hasWindowFocus()) engine.markRead(conv);
            }
            @Override public void fail(@NonNull ApiException e) { }
        });
    }

    /** Remove the next message the moment it disappears. */
    private void scheduleExpiry() {
        handler.removeCallbacks(expire);
        long next = Long.MAX_VALUE;
        for (DmMessage m : items) if (m.expiresAt > 0) next = Math.min(next, m.expiresAt);
        if (next != Long.MAX_VALUE) handler.postDelayed(expire, Math.max(500, next - System.currentTimeMillis() + 200));
    }

    private final Runnable expire = this::reload;

    // ── Sending ──────────────────────────────────────────────────────────────

    private void sendText() {
        if (conv == null) return;
        String text = b.input.getText() == null ? "" : b.input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (text.length() > DmEngine.TEXT_MAX) {
            Snackbar.make(b.root, R.string.dm_too_long, Snackbar.LENGTH_SHORT).show();
            return;
        }
        Haptics.tick(this);
        b.input.setText("");
        engine.typing(conv.id, false);
        typingSentAt = 0;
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
        theyType = t.on;
        renderSubtitle();
        handler.removeCallbacks(typingOff);
        if (t.on) handler.postDelayed(typingOff, TYPING_SHOWN_MS);
    }

    private final Runnable typingOff = () -> {
        theyType = false;
        renderSubtitle();
    };

    private void setReply(@Nullable DmMessage m) {
        replyTo = m;
        b.replyBar.setVisibility(m == null ? View.GONE : View.VISIBLE);
        if (m == null || conv == null) return;
        b.replyWho.setText(m.mine ? getString(R.string.dm_reply_to_you)
                : getString(R.string.dm_reply_to, conv.with != null ? conv.with.alias : ""));
        b.replyText.setText(m.isGif() ? getString(R.string.dm_preview_gif) : m.preview());
        b.input.requestFocus();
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
                .title(getString(R.string.dm_info_title, alias))
                .option(R.drawable.ic_clock, getString(R.string.dm_info_timer), DmUi.timer(this, conv.timerSeconds), false,
                        this::pickTimer)
                .option(R.drawable.ic_shield, getString(R.string.dm_info_safety), getString(R.string.dm_info_safety_sub),
                        false, this::showSafetyCode)
                .option(R.drawable.ic_trash, getString(R.string.dm_info_delete), getString(R.string.dm_info_delete_sub),
                        false, this::confirmDelete)
                .danger(R.drawable.ic_ban, getString(R.string.dm_info_block, alias), null,
                        () -> BlockFlow.confirm(this, alias, this::finish))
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
                    d.dismiss();
                    engine.deleteChat(conv, new DmEngine.Done<Boolean>() {
                        @Override public void ok(Boolean v) { finish(); }
                        @Override public void fail(@NonNull ApiException e) { snack(e); }
                    });
                })
                .secondary(R.string.action_cancel, null)
                .show();
    }

    private void messageMenu(@NonNull DmMessage m) {
        if (conv == null || m.isNotice()) return;
        Haptics.tick(this);
        ChoiceSheet sheet = ChoiceSheet.with(this);
        String mine = m.data.reactions.get(myAliasLower());
        for (String key : Reactions.KEYS) {
            sheet.option(0, Reactions.emoji(key) + "  " + getString(Reactions.label(key)), null, key.equals(mine),
                    () -> engine.react(conv, m, key));
        }
        sheet.option(R.drawable.ic_arrow_left, getString(R.string.dm_menu_reply), null, false, () -> setReply(m));
        if (m.data.text != null && !m.data.text.isEmpty()) {
            sheet.option(R.drawable.ic_letters, getString(R.string.dm_menu_copy), null, false, () -> copy(m.data.text));
        }
        if (m.mine) {
            sheet.danger(R.drawable.ic_trash, getString(R.string.dm_menu_unsend), null, () -> confirmUnsend(m));
        } else {
            sheet.option(R.drawable.ic_trash, getString(R.string.dm_menu_delete_here), null, false, () -> engine.deleteHere(m));
            sheet.danger(R.drawable.ic_flag, getString(R.string.dm_menu_report), null, () -> report(m));
        }
        sheet.show();
    }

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

    private static final String[] REASONS = {"harassment", "sexual", "minor", "threat", "self_harm", "spam", "hate", "other"};
    private static final int[] REASON_LABELS = {R.string.dm_reason_harassment, R.string.dm_reason_sexual,
            R.string.dm_reason_minor, R.string.dm_reason_threat, R.string.dm_reason_self_harm, R.string.dm_reason_spam,
            R.string.dm_reason_hate, R.string.dm_reason_other};

    private void report(@NonNull DmMessage m) {
        if (conv == null) return;
        ChoiceSheet sheet = ChoiceSheet.with(this).title(R.string.dm_report_title).subtitle(R.string.dm_report_sub);
        for (int i = 0; i < REASONS.length; i++) sheet.option(0, getString(REASON_LABELS[i]), null, false, null);
        sheet.confirm(R.string.dm_report_send, true, index -> engine.report(conv, m, REASONS[index],
                new DmEngine.Done<Integer>() {
                    @Override public void ok(Integer n) {
                        Snackbar.make(b.root, R.string.dm_reported, Snackbar.LENGTH_LONG).show();
                    }
                    @Override public void fail(@NonNull ApiException e) { snack(e); }
                })).show();
    }

    private void copy(@NonNull String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("message", text));
        Toast.makeText(this, R.string.dm_copied, Toast.LENGTH_SHORT).show();
    }

    private String myAliasLower() {
        in.mohammad.ramiz.confess.data.model.Me me = in.mohammad.ramiz.confess.data.session.SessionManager.get().cachedMe();
        return me == null || me.alias == null ? "" : me.alias.toLowerCase(java.util.Locale.ROOT);
    }

    private void snack(@NonNull ApiException e) {
        Snackbar.make(b.root, e.userMessage(this), Snackbar.LENGTH_LONG).show();
    }

    private final ItemTouchHelper.SimpleCallback swipeToReply = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.RIGHT) {
        @Override
        public int getSwipeDirs(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            int pos = vh.getBindingAdapterPosition();
            return vh instanceof MessageHolder && pos > 0 ? super.getSwipeDirs(rv, vh) : 0;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder t) {
            return false;
        }

        @Override
        public float getSwipeThreshold(@NonNull RecyclerView.ViewHolder vh) {
            return 0.25f;
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int direction) {
            int pos = vh.getBindingAdapterPosition();
            adapter.notifyItemChanged(pos);                       // spring back
            DmMessage m = pos > 0 && pos - 1 < items.size() ? items.get(pos - 1) : null;
            if (m != null && !m.isNotice()) {
                Haptics.tick(ChatActivity.this);
                setReply(m);
            }
        }
    };

    // ── List: position 0 is the "end-to-end encrypted" intro ────────────────

    private static final int T_INTRO = 0, T_NOTICE = 1, T_MESSAGE = 2;

    private final class Adapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override
        public int getItemViewType(int position) {
            if (position == 0) return T_INTRO;
            return items.get(position - 1).isNotice() ? T_NOTICE : T_MESSAGE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            LayoutInflater inf = LayoutInflater.from(parent.getContext());
            if (type == T_MESSAGE) return new MessageHolder(ItemDmMessageBinding.inflate(inf, parent, false));
            return new NoticeHolder(ItemDmNoticeBinding.inflate(inf, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
            if (position == 0) {
                ((NoticeHolder) h).intro();
                return;
            }
            DmMessage m = items.get(position - 1);
            if (h instanceof MessageHolder) {
                DmMessage prev = position >= 2 ? items.get(position - 2) : null;
                ((MessageHolder) h).bind(m, prev == null || prev.isNotice() || prev.mine != m.mine);
            } else {
                ((NoticeHolder) h).bind(m);
            }
        }

        @Override
        public int getItemCount() {
            return items.size() + 1;
        }
    }

    private final class NoticeHolder extends RecyclerView.ViewHolder {
        final ItemDmNoticeBinding v;

        NoticeHolder(ItemDmNoticeBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void intro() {
            int t = conv != null ? conv.timerSeconds : 0;
            v.text.setText(t > 0 ? getString(R.string.dm_encrypted_intro, DmUi.timer(ChatActivity.this, t))
                    : getString(R.string.dm_encrypted_intro_off));
            v.text.setOnClickListener(x -> showSafetyCode());
        }

        void bind(DmMessage m) {
            v.text.setText(DmUi.notice(ChatActivity.this, m));
            boolean code = "code_changed".equals(m.data.notice);
            v.text.setOnClickListener(code ? x -> showSafetyCode() : null);
            v.text.setClickable(code);
        }
    }

    private final class MessageHolder extends RecyclerView.ViewHolder {
        final ItemDmMessageBinding v;

        MessageHolder(ItemDmMessageBinding v) {
            super(v.getRoot());
            this.v = v;
        }

        void bind(DmMessage m, boolean firstOfRun) {
            Context c = ChatActivity.this;
            v.row.setGravity(m.mine ? Gravity.END : Gravity.START);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.row.getLayoutParams();
            lp.topMargin = firstOfRun ? Math.round(8 * getResources().getDisplayMetrics().density) : 0;
            v.row.setLayoutParams(lp);
            v.bubble.setBackgroundResource(m.mine ? R.drawable.bg_dm_mine : R.drawable.bg_dm_theirs);
            int ink = ContextCompat.getColor(c, m.mine ? R.color.paper_ink : R.color.text_primary);
            int meta = ContextCompat.getColor(c, m.mine ? R.color.paper_meta : R.color.text_muted);
            v.text.setTextColor(ink);
            v.time.setTextColor(meta);
            v.quoteText.setTextColor(meta);
            v.expiring.setImageTintList(ColorStateList.valueOf(meta));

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

            v.time.setText(DmUi.clock(m.sentAt));
            v.expiring.setVisibility(m.expiresAt > 0 ? View.VISIBLE : View.GONE);
            v.tick.setVisibility(m.mine ? View.VISIBLE : View.GONE);
            if (m.mine) {
                boolean showRead = conv != null && conv.with != null && conv.with.readReceipts
                        && (engine.cachedSettings() == null || engine.cachedSettings().readReceipts);
                int state = m.state == DmMessage.READ && !showRead ? DmMessage.DELIVERED : m.state;
                v.tick.setImageResource(state == DmMessage.SENDING ? R.drawable.ic_clock
                        : state >= DmMessage.DELIVERED ? R.drawable.ic_check_check : R.drawable.ic_check);
                v.tick.setImageTintList(ColorStateList.valueOf(state == DmMessage.READ
                        ? ContextCompat.getColor(c, R.color.icon_mark) : meta));
            }

            StringBuilder r = new StringBuilder();
            for (Map.Entry<String, String> e : m.data.reactions.entrySet()) {
                String emoji = Reactions.emoji(e.getValue());
                if (r.indexOf(emoji) < 0) r.append(r.length() == 0 ? "" : " ").append(emoji);
            }
            if (m.data.reactions.size() > 1) r.append(" ").append(m.data.reactions.size());
            v.reactions.setVisibility(r.length() > 0 ? View.VISIBLE : View.GONE);
            v.reactions.setText(r);
            LinearLayout.LayoutParams rp = (LinearLayout.LayoutParams) v.reactions.getLayoutParams();
            rp.gravity = m.mine ? Gravity.END : Gravity.START;
            v.reactions.setLayoutParams(rp);

            boolean failed = m.mine && m.state == DmMessage.FAILED;
            v.failed.setVisibility(failed ? View.VISIBLE : View.GONE);
            v.bubble.setOnClickListener(failed ? x -> {
                if (conv != null) engine.retry(conv, m);
            } : null);
            v.bubble.setOnLongClickListener(x -> {
                messageMenu(m);
                return true;
            });
        }
    }
}
