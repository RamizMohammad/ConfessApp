package in.mohammad.ramiz.confess.data.dm;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.dm.crypto.DmCrypto;
import in.mohammad.ramiz.confess.data.dm.crypto.DmEnvelope;
import in.mohammad.ramiz.confess.data.dm.crypto.DmIdentity;
import in.mohammad.ramiz.confess.data.dm.crypto.DmPrimitives;
import in.mohammad.ramiz.confess.data.dm.crypto.DmProtocol;
import in.mohammad.ramiz.confess.data.dm.crypto.DmSession;
import in.mohammad.ramiz.confess.data.dm.crypto.TinkPrimitives;
import in.mohammad.ramiz.confess.data.model.Gif;
import in.mohammad.ramiz.confess.data.model.Me;
import in.mohammad.ramiz.confess.data.security.PlayIntegrity;
import in.mohammad.ramiz.confess.data.session.SessionManager;
import retrofit2.Call;
import retrofit2.Response;

/**
 * End-to-end encrypted, disappearing direct messages — the phone side
 * (dm-protocol/PROTOCOL.md; server: API_V2.md → "Direct messages").
 *
 * All work happens on one background thread, so keys, sessions and the store are never touched
 * twice at once. Screens call in with a {@link Done} that comes back on the main thread.
 *
 *   setup     turn messages on here: identity keys + signed prekey + 100 one-time prekeys, public
 *             halves to the server. A second device waits until an existing one approves it.
 *   sending   one envelope per device (theirs + my other devices), each through its own Double
 *             Ratchet session; a new device gets an X3DH session from its key bundle first.
 *             409 DEVICES_CHANGED → fresh device list, encrypt again.
 *   receiving fetch the inbox, decrypt, store (encrypted), then ack — so the server deletes them.
 *             Delivered receipts go back right away; read receipts when the chat is open (only
 *             when both people have them on). Receipts and other control messages are "silent"
 *             (no push).
 *   trust     contacts' devices are remembered. A new device signed by one already known is
 *             trusted quietly; any other change adds a "security code changed" line to the chat.
 */
public final class DmEngine {

    private static final String TAG = "DmEngine";
    private static final String K_SIGN = "identity.sign", K_DH = "identity.dh", K_DEVICE = "device.id";
    private static final String K_STATUS = "device.status", K_SPK_NEXT = "spk.next", K_OPK_NEXT = "opk.next";
    private static final String K_PREKEY_CHECK = "prekeys.checked";
    private static final int OPK_BATCH = 100, OPK_LOW = 30;
    private static final long SPK_ROTATE_MS = 7L * 86_400_000L;
    private static final Pattern GIF_ID = Pattern.compile("^[A-Za-z0-9]{5,40}$");
    public static final int TEXT_MAX = 1000;

    public interface Done<T> {
        void ok(T value);

        void fail(@NonNull ApiException e);
    }

    private static volatile DmEngine instance;

    private final Context app;
    private final DmPrimitives p = TinkPrimitives.INSTANCE;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> new Thread(r, "dm"));
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, DmModels.Conv> convs = new ConcurrentHashMap<>();
    /** The last first page of each box ("chats" / "requests"), so Whispers opens at once. */
    private final Map<String, DmModels.ConvPage> pages = new ConcurrentHashMap<>();
    /** Reads the saved list on its own thread: {@link #worker} may be busy syncing or making keys. */
    private final ExecutorService reader = Executors.newSingleThreadExecutor(r -> new Thread(r, "dm-cache"));
    private static final String K_PAGE = "conv_page_";
    private final Map<String, DmModels.DeviceLists> lists = new ConcurrentHashMap<>();
    @Nullable private volatile String openChat;
    @Nullable private volatile DmModels.Settings settings;

    private DmEngine(Context ctx) {
        app = ctx.getApplicationContext();
    }

    @NonNull
    public static DmEngine get(@NonNull Context ctx) {
        if (instance == null) {
            synchronized (DmEngine.class) {
                if (instance == null) instance = new DmEngine(ctx);
            }
        }
        return instance;
    }

    /** Sign-out / new session: forget everything (the store itself is wiped by the session layer). */
    public static void reset() {
        DmEngine e = instance;
        if (e != null) {
            e.convs.clear();
            e.pages.clear();
            e.lists.clear();
            e.settings = null;
        }
        DmSocket.stop();
        DmEvents.setup(DmEvents.Setup.UNKNOWN);
        DmEvents.unread(0);
    }

    private DmStore store() {
        return DmStore.get(app);
    }

    // ── Plumbing ──────────────────────────────────────────────────────────────

    private interface Job<T> {
        T run() throws Exception;
    }

    private <T> void async(@NonNull Job<T> job, @Nullable Done<T> done) {
        worker.execute(() -> {
            try {
                T v = job.run();
                if (done != null) main.post(() -> done.ok(v));
            } catch (ApiException e) {
                if (done != null) main.post(() -> done.fail(e));
            } catch (Exception e) {
                Log.w(TAG, "dm job failed", e);
                ApiException ae = ApiException.unknown(e);
                if (done != null) main.post(() -> done.fail(ae));
            }
        });
    }

    static <T> T call(@NonNull Call<T> c) throws ApiException {
        try {
            Response<T> r = c.execute();
            if (r.isSuccessful() && r.body() != null) return r.body();
            throw ApiException.fromErrorBody(r.code(), r.errorBody());
        } catch (IOException e) {
            throw ApiException.offline(e);
        }
    }

    private static DmApi api() {
        return ApiClient.dm();
    }

    @Nullable
    private static String myAlias() {
        Me me = SessionManager.get().cachedMe();
        return me == null ? null : me.alias;
    }

    private static String lower(@Nullable String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    /** The chat on screen right now (no notifications for it; read receipts flow). */
    public void setOpenChat(@Nullable String conv) {
        openChat = conv;
    }

    @Nullable
    public String openChat() {
        return openChat;
    }

    @Nullable
    public DmModels.Conv cachedConv(@NonNull String id) {
        return convs.get(id);
    }

    public void remember(@NonNull DmModels.Conv c) {
        if (c.id != null) convs.put(c.id, c);
    }

    // ── Settings ──────────────────────────────────────────────────────────────

    @Nullable
    public DmModels.Settings cachedSettings() {
        return settings;
    }

    public void loadSettings(@Nullable Done<DmModels.Settings> done) {
        async(() -> {
            DmModels.Settings s = call(api().settings());
            settings = s;
            return s;
        }, done);
    }

    public void updateSettings(@NonNull DmModels.SettingsPatch patch, @Nullable Done<DmModels.Settings> done) {
        async(() -> {
            DmModels.Settings s = call(api().updateSettings(patch));
            settings = s;
            return s;
        }, done);
    }

    private DmModels.Settings settingsNow() {
        DmModels.Settings s = settings;
        if (s != null) return s;
        try {
            s = call(api().settings());
            settings = s;
            return s;
        } catch (ApiException e) {
            return new DmModels.Settings();
        }
    }

    // ── This device ───────────────────────────────────────────────────────────

    @Nullable
    private DmIdentity identity() {
        byte[] sign = store().getBytes(K_SIGN), dh = store().getBytes(K_DH);
        String dev = store().getString(K_DEVICE);
        return sign == null || dh == null || dev == null ? null : new DmIdentity(dev, sign, dh);
    }

    @Nullable
    public String myDeviceId() {
        return store().getString(K_DEVICE);
    }

    /** Ask the server where this device stands (also fixes a stale local state). */
    public void refreshSetup(@Nullable Done<DmEvents.Setup> done) {
        async(this::refreshSetupNow, done);
    }

    private DmEvents.Setup refreshSetupNow() throws ApiException {
        DmModels.DeviceList list;
        try {
            list = call(api().devices());
        } catch (ApiException e) {
            if (e.httpStatus == 503) {
                DmEvents.setup(DmEvents.Setup.OFF);
                return DmEvents.Setup.OFF;
            }
            String st = store().getString(K_STATUS);
            DmEvents.Setup s = "active".equals(st) ? DmEvents.Setup.ACTIVE : "pending".equals(st)
                    ? DmEvents.Setup.PENDING : DmEvents.Setup.NONE;
            DmEvents.setup(s);
            if (e.isOffline()) return s;
            throw e;
        }
        DmModels.Device me = list.thisDevice;
        String localId = store().getString(K_DEVICE);
        byte[] seed = store().getBytes(K_SIGN);
        byte[] myPub = null;
        try {
            if (seed != null) myPub = p.ed25519Public(seed);        // the server holds the PUBLIC key
        } catch (GeneralSecurityException ignored) { }
        if (me == null || localId == null || !me.id.equals(localId)
                || !DmCrypto.equal(DmCrypto.unb64(me.identitySignKey), myPub)) {
            if (localId != null) {
                // The server forgot this device (reset from another device, signed out elsewhere):
                // these keys are useless now — start over.
                DmStore.wipe(app);
                convs.clear();
                lists.clear();
            }
            DmEvents.setup(DmEvents.Setup.NONE);
            return DmEvents.Setup.NONE;
        }
        store().putString(K_STATUS, me.status);
        DmEvents.Setup s = me.active() ? DmEvents.Setup.ACTIVE : DmEvents.Setup.PENDING;
        DmEvents.setup(s);
        if (s == DmEvents.Setup.ACTIVE) {
            maintainPrekeys(false);
            DmSocket.wanted(app);
        }
        return s;
    }

    /** Turn messages on for this device (a Play Integrity step-up goes with it). */
    public void turnOn(@NonNull Done<DmEvents.Setup> done) {
        PlayIntegrity.attest(app, (token, nonce) -> async(() -> registerNow(token, nonce), done));
    }

    private final java.util.concurrent.atomic.AtomicBoolean settingUp = new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * Make sure messages work on this device, without asking: ask the server where this device
     * stands, and if it has no keys yet, make them and register them right away. Safe to call
     * every time a message screen opens (only one setup runs at a time).
     */
    public void ensureOn(@Nullable Done<DmEvents.Setup> done) {
        async(this::refreshSetupNow, new Done<DmEvents.Setup>() {
            @Override public void ok(DmEvents.Setup s) {
                if (s != DmEvents.Setup.NONE) {
                    if (done != null) done.ok(s);
                    return;
                }
                if (!settingUp.compareAndSet(false, true)) return;   // already on its way
                DmEvents.setup(DmEvents.Setup.SETTING_UP);
                turnOn(new Done<DmEvents.Setup>() {
                    @Override public void ok(DmEvents.Setup v) {
                        settingUp.set(false);
                        if (done != null) done.ok(v);
                    }
                    @Override public void fail(@NonNull ApiException e) {
                        settingUp.set(false);
                        DmEvents.setup(DmEvents.Setup.FAILED);
                        if (done != null) done.fail(e);
                    }
                });
            }
            @Override public void fail(@NonNull ApiException e) {
                if (done != null) done.fail(e);
            }
        });
    }

    private DmEvents.Setup registerNow(@Nullable String token, @Nullable String nonce) throws Exception {
        if (identity() != null && "active".equals(store().getString(K_STATUS))) return refreshSetupNow();
        DmStore.wipe(app);                                         // a clean start: no half-written keys
        byte[] sign = p.ed25519NewSeed(), dh = p.x25519NewPrivate();
        DmIdentity tmp = new DmIdentity("00000000-0000-4000-8000-000000000000", sign, dh);
        DmModels.Register body = new DmModels.Register();
        body.identitySignKey = DmCrypto.b64(tmp.signPub(p));
        body.identityDhKey = DmCrypto.b64(tmp.dhPub(p));
        byte[] spkPriv = p.x25519NewPrivate();
        byte[] spkPub = p.x25519Public(spkPriv);
        body.signedPrekey = new DmModels.SignedPrekey(1, DmCrypto.b64(spkPub),
                DmCrypto.b64(p.ed25519Sign(sign, DmProtocol.spkMessage(1, spkPub))));
        long[] ids = new long[OPK_BATCH];
        List<byte[]> privs = new ArrayList<>();
        for (int i = 0; i < OPK_BATCH; i++) {
            ids[i] = i + 1;
            byte[] k = p.x25519NewPrivate();
            privs.add(k);
            body.oneTimePrekeys.add(new DmModels.Prekey(ids[i], DmCrypto.b64(p.x25519Public(k))));
        }
        body.label = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        body.fcmToken = in.mohammad.ramiz.confess.core.push.Push.cachedToken(app);

        DmModels.Registered r = call(api().register(body, token, nonce));
        DmStore s = store();
        s.put(K_SIGN, sign);
        s.put(K_DH, dh);
        s.putString(K_DEVICE, r.device.id);
        s.putString(K_STATUS, r.device.status);
        s.putSpk(1, spkPriv);
        s.putLong(K_SPK_NEXT, 2);
        s.putOpks(ids, privs);
        s.putLong(K_OPK_NEXT, OPK_BATCH + 1);
        DmEvents.Setup st = r.device.active() ? DmEvents.Setup.ACTIVE : DmEvents.Setup.PENDING;
        DmEvents.setup(st);
        if (st == DmEvents.Setup.ACTIVE) DmSocket.wanted(app);
        return st;
    }

    /** Firebase gave this phone a new token: DM pushes follow it. */
    public void updatePushToken(@NonNull String token) {
        async(() -> {
            if (identity() == null) return null;
            call(api().updateDevice(new DmModels.DeviceUpdate(token, null)));
            return null;
        }, null);
    }

    /** Keep enough one-time prekeys on the server, and a fresh signed prekey every week. */
    private void maintainPrekeys(boolean force) {
        DmIdentity me = identity();
        if (me == null) return;
        long now = System.currentTimeMillis();
        if (!force && now - store().getLong(K_PREKEY_CHECK, 0) < 6 * 3_600_000L) return;
        try {
            DmModels.PrekeyUpload up = new DmModels.PrekeyUpload();
            if (now - store().newestSpkCreated() > SPK_ROTATE_MS) {
                long id = store().getLong(K_SPK_NEXT, 2);
                byte[] priv = p.x25519NewPrivate();
                byte[] pub = p.x25519Public(priv);
                store().putSpk(id, priv);
                store().putLong(K_SPK_NEXT, id + 1);
                up.signedPrekey = new DmModels.SignedPrekey(id, DmCrypto.b64(pub),
                        DmCrypto.b64(p.ed25519Sign(me.signSeed, DmProtocol.spkMessage(id, pub))));
            }
            DmModels.PrekeyCount have = call(api().prekeyCount());
            if (have.oneTimePrekeys < OPK_LOW) {
                long next = store().getLong(K_OPK_NEXT, 1);
                int n = Math.min(OPK_BATCH, Math.max(0, (have.max > 0 ? have.max : 200) - have.oneTimePrekeys));
                long[] ids = new long[n];
                List<byte[]> privs = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    ids[i] = next + i;
                    byte[] k = p.x25519NewPrivate();
                    privs.add(k);
                    up.oneTimePrekeys.add(new DmModels.Prekey(ids[i], DmCrypto.b64(p.x25519Public(k))));
                }
                store().putOpks(ids, privs);                       // saved before the server can hand them out
                store().putLong(K_OPK_NEXT, next + n);
            }
            if (up.signedPrekey != null || !up.oneTimePrekeys.isEmpty()) call(api().uploadPrekeys(up));
            store().putLong(K_PREKEY_CHECK, now);
        } catch (Exception e) {
            Log.w(TAG, "prekey upkeep failed", e);
        }
    }

    void onPrekeysLow() {
        worker.execute(() -> maintainPrekeys(true));
    }

    // ── My devices ────────────────────────────────────────────────────────────

    public void devices(@NonNull Done<DmModels.DeviceList> done) {
        async(() -> call(api().devices()), done);
    }

    /** This device's approval code (shown while it waits), or "" when messages aren't set up here. */
    @NonNull
    public String myApproveCode() {
        byte[] sign = store().getBytes(K_SIGN);
        if (sign == null) return "";
        try {
            return DmProtocol.approveCode(p.ed25519Public(sign));
        } catch (GeneralSecurityException e) {
            return "";
        }
    }

    /** The 6 digits shown while approving a device (same on both screens). */
    @NonNull
    public static String approveCode(@NonNull String signKeyB64) {
        return DmProtocol.approveCode(DmCrypto.unb64(signKeyB64));
    }

    public void approve(@NonNull DmModels.Device d, @NonNull Done<DmModels.Device> done) {
        PlayIntegrity.attest(app, (token, nonce) -> async(() -> {
            DmIdentity me = identity();
            if (me == null) throw new IllegalStateException("messages are off on this device");
            byte[] sig = p.ed25519Sign(me.signSeed, DmProtocol.approvalMessage(d.id,
                    DmCrypto.unb64(d.identitySignKey), DmCrypto.unb64(d.identityDhKey)));
            DmModels.Device out = call(api().approve(d.id, new DmModels.Approve(DmCrypto.b64(sig)), token, nonce));
            String alias = myAlias();
            if (alias != null) store().putPeer(out.id, alias, DmCrypto.unb64(out.identitySignKey),
                    DmCrypto.unb64(out.identityDhKey), true);
            lists.clear();
            DmEvents.devicesChanged();
            return out;
        }, done));
    }

    public void removeDevice(@NonNull DmModels.Device d, @NonNull Done<Boolean> done) {
        async(() -> {
            call(api().removeDevice(d.id));
            store().removePeer(d.id);
            lists.clear();
            DmEvents.devicesChanged();
            if (d.isThisDevice) {
                DmStore.wipe(app);
                DmEvents.setup(DmEvents.Setup.NONE);
            }
            return true;
        }, done);
    }

    /** Every device's message keys go (lost devices). This one starts again with "Turn on". */
    public void resetKeys(@NonNull Done<Boolean> done) {
        PlayIntegrity.attest(app, (token, nonce) -> async(() -> {
            call(api().reset(token, nonce));
            DmStore.wipe(app);
            convs.clear();
            lists.clear();
            DmSocket.stop();
            DmEvents.setup(DmEvents.Setup.NONE);
            DmEvents.changed();
            return true;
        }, done));
    }

    // ── Chats ─────────────────────────────────────────────────────────────────

    public void conversations(@NonNull String box, @Nullable String cursor, @NonNull Done<DmModels.ConvPage> done) {
        async(() -> {
            DmModels.ConvPage page = call(api().conversations(box, cursor, 30));
            for (DmModels.Conv c : page.items) remember(c);
            if (cursor == null) savePage(box, page);             // the first page is what opens next time
            return page;
        }, done);
    }

    /**
     * The list as it was last seen (memory, else the encrypted store on this phone), for the page to
     * show at once while {@link #conversations} asks the server. {@code done.ok(null)}: nothing saved
     * yet. Never fails. Only who the chats are with, times, counts — message text stays in "messages".
     */
    public void cachedConversations(@NonNull String box, @NonNull Done<DmModels.ConvPage> done) {
        DmModels.ConvPage mem = pages.get(box);
        if (mem != null) {
            done.ok(mem);
            return;
        }
        reader.execute(() -> {
            DmModels.ConvPage page = null;
            try {
                String json = store().getString(K_PAGE + box);
                if (json != null) page = in.mohammad.ramiz.confess.data.api.ApiClient.gson()
                        .fromJson(json, DmModels.ConvPage.class);
            } catch (Exception e) {
                Log.w(TAG, "saved chat list unreadable", e);
            }
            if (page != null && page.items != null) {
                pages.putIfAbsent(box, page);
                for (DmModels.Conv c : page.items) if (c.id != null) convs.putIfAbsent(c.id, c);
            } else {
                page = null;
            }
            DmModels.ConvPage out = page;
            main.post(() -> done.ok(out));
        });
    }

    private void savePage(@NonNull String box, @NonNull DmModels.ConvPage page) {
        pages.put(box, page);
        try {
            store().putString(K_PAGE + box, in.mohammad.ramiz.confess.data.api.ApiClient.gson().toJson(page));
        } catch (Exception e) {
            Log.w(TAG, "chat list not saved", e);
        }
    }

    public void start(@NonNull String alias, @NonNull Done<DmModels.Conv> done) {
        async(() -> {
            DmModels.Conv c = call(api().start(new DmModels.Start(alias)));
            remember(c);
            return c;
        }, done);
    }

    public void conversation(@NonNull String id, @NonNull Done<DmModels.Conv> done) {
        async(() -> conversationNow(id), done);
    }

    private DmModels.Conv conversationNow(@NonNull String id) throws ApiException {
        DmModels.Conv c = call(api().conversation(id));
        remember(c);
        return c;
    }

    public void accept(@NonNull DmModels.Conv conv, @NonNull Done<DmModels.Conv> done) {
        async(() -> {
            DmModels.Conv c = call(api().accept(conv.id));
            remember(c);
            return c;
        }, done);
    }

    public void decline(@NonNull DmModels.Conv conv, @NonNull Done<Boolean> done) {
        async(() -> {
            call(api().decline(conv.id));
            store().deleteConversation(conv.id);
            convs.remove(conv.id);
            DmEvents.changed();
            return true;
        }, done);
    }

    public void deleteChat(@NonNull DmModels.Conv conv, @NonNull Done<Boolean> done) {
        async(() -> {
            call(api().deleteConversation(conv.id));
            store().deleteConversation(conv.id);
            DmEvents.changed();
            return true;
        }, done);
    }

    /** Change the chat's disappearing timer, and tell the other person's devices (a notice line). */
    public void setTimer(@NonNull DmModels.Conv conv, int seconds, @NonNull Done<DmModels.Conv> done) {
        async(() -> {
            DmModels.Conv c = call(api().setTimer(conv.id, new DmModels.Timer(seconds)));
            remember(c);
            addNotice(c.id, "timer_me", Integer.toString(seconds), seconds);
            JsonObject pl = payload("timer", 0);
            pl.addProperty("timer", seconds);
            try {
                deliver(c, pl, true);
            } catch (ApiException e) {
                if (!e.isOffline()) Log.w(TAG, "timer notice not sent: " + e.code);
            }
            DmEvents.changed();
            return c;
        }, done);
    }

    // ── Messages: reading ─────────────────────────────────────────────────────

    public void messages(@NonNull String conv, @NonNull Done<List<DmMessage>> done) {
        async(() -> {
            List<String> gone = store().purgeExpired();
            if (!gone.isEmpty()) publishUnread();
            return store().messages(conv);
        }, done);
    }

    /** What the chat list says about one chat: its last words (null: none on this phone) and how many I haven't read. */
    public static final class Glance {
        @Nullable public final DmMessage last;
        public final int unread;

        Glance(@Nullable DmMessage last, int unread) {
            this.last = last;
            this.unread = unread;
        }
    }

    /** A {@link Glance} at each of these chats, read off the main thread. Never fails. */
    public void glances(@NonNull List<String> ids, @NonNull java.util.function.Consumer<java.util.Map<String, Glance>> done) {
        reader.execute(() -> {
            java.util.Map<String, Glance> out = new java.util.HashMap<>();
            try {
                for (String id : ids) out.put(id, new Glance(store().lastMessage(id), store().unreadCount(id)));
            } catch (Exception e) {
                Log.w(TAG, "chats not read", e);
            }
            main.post(() -> done.accept(out));
        });
    }

    @Nullable
    public DmMessage lastMessageNow(@NonNull String conv) {
        return store().lastMessage(conv);
    }

    public int unreadNow(@NonNull String conv) {
        return store().unreadCount(conv);
    }

    private volatile int requests;

    private void publishUnread() {
        DmEvents.unread(store().unreadTotal() + requests);
    }

    /**
     * The feed / inbox came on screen: learn this device's state once, fetch what's waiting, and
     * update the paper-plane dot (unread messages + requests waiting for me).
     */
    public void refreshBadge() {
        worker.execute(() -> {
            try {
                if (DmEvents.currentSetup() == DmEvents.Setup.UNKNOWN) refreshSetupNow();
                try {
                    requests = call(api().requestCount()).requests;
                } catch (ApiException ignored) { }
                if (DmEvents.currentSetup() == DmEvents.Setup.ACTIVE) sync();
                publishUnread();
            } catch (Exception e) {
                Log.w(TAG, "badge refresh failed", e);
            }
        });
    }

    public void setRequestCount(int n) {
        requests = Math.max(0, n);
        worker.execute(this::publishUnread);
    }

    /** The chat is on screen: mark their messages seen and (if both allow it) send read receipts. */
    public void markRead(@NonNull DmModels.Conv conv) {
        worker.execute(() -> {
            List<String> ids = new ArrayList<>();
            for (DmMessage m : store().messages(conv.id)) {
                if (!m.mine && m.state == DmMessage.UNREAD) {
                    store().setState(m.id, DmMessage.SEEN);
                    ids.add(m.id);
                }
            }
            if (ids.isEmpty()) return;
            publishUnread();
            in.mohammad.ramiz.confess.core.push.DmNotify.cancel(app, conv.id);
            boolean mine = settingsNow().readReceipts;
            if (mine && conv.with != null && conv.with.readReceipts && conv.accepted()) {
                sendReceipt(conv, "read", ids);
            }
        });
    }

    // ── Messages: sending ─────────────────────────────────────────────────────

    private JsonObject payload(@NonNull String kind, int ttl) {
        JsonObject o = new JsonObject();
        o.addProperty("v", 1);
        o.addProperty("id", UUID.randomUUID().toString());
        o.addProperty("sentAt", System.currentTimeMillis());
        o.addProperty("ttl", ttl);
        o.addProperty("kind", kind);
        return o;
    }

    /** Text and/or a GIF, optionally replying to a message. */
    public void send(@NonNull DmModels.Conv conv, @Nullable String text, @Nullable Gif gif, @Nullable DmMessage replyTo,
                     @Nullable Done<DmMessage> done) {
        async(() -> {
            String t = text == null ? null : text.trim();
            if (t != null && t.length() > TEXT_MAX) t = t.substring(0, TEXT_MAX);
            if ((t == null || t.isEmpty()) && gif == null) throw new IllegalArgumentException("empty message");
            JsonObject pl = payload(gif != null ? "gif" : "text", conv.timerSeconds);
            if (t != null && !t.isEmpty()) pl.addProperty("text", t);
            if (gif != null) {
                JsonObject g = new JsonObject();
                g.addProperty("id", gif.id);
                g.addProperty("w", Math.max(1, gif.width));
                g.addProperty("h", Math.max(1, gif.height));
                pl.add("gif", g);
            }
            if (replyTo != null) {
                pl.addProperty("target", replyTo.id);
                String q = replyTo.preview();
                pl.addProperty("quote", q.length() > 80 ? q.substring(0, 80) + "…" : q);
            }
            DmMessage m = localCopy(conv, pl);
            store().putMessage(m);
            DmEvents.changed();
            push(conv, m, pl);
            return store().message(m.id);
        }, done);
    }

    /**
     * A reply to someone's story, sent as an ordinary (end-to-end encrypted) text in our chat. It quotes
     * the story ("Replied to your story · …") the way a reply quotes a message: target is
     * {@code story:<id>} — no message has that id, so both sides show the quote line. Older apps too.
     */
    public void sendStoryReply(@NonNull DmModels.Conv conv, @NonNull String storyId, @NonNull String quote,
                               @NonNull String text, @Nullable Done<DmMessage> done) {
        async(() -> {
            String t = text.trim();
            if (t.length() > TEXT_MAX) t = t.substring(0, TEXT_MAX);
            if (t.isEmpty()) throw new IllegalArgumentException("empty message");
            JsonObject pl = payload("text", conv.timerSeconds);
            pl.addProperty("text", t);
            pl.addProperty("target", "story:" + storyId);
            pl.addProperty("quote", quote.length() > 80 ? quote.substring(0, 80) + "…" : quote);
            DmMessage m = localCopy(conv, pl);
            store().putMessage(m);
            DmEvents.changed();
            push(conv, m, pl);
            return store().message(m.id);
        }, done);
    }

    /** Try a failed (or stuck) message again with the same id. */
    public void retry(@NonNull DmModels.Conv conv, @NonNull DmMessage m) {
        async(() -> {
            if (m.data.payload == null) return null;
            JsonObject pl = JsonParser.parseString(new String(DmCrypto.unb64(m.data.payload), StandardCharsets.UTF_8))
                    .getAsJsonObject();
            pl.remove("frank");
            store().setState(m.id, DmMessage.SENDING);
            DmEvents.changed();
            DmMessage cur = store().message(m.id);
            if (cur != null) push(conv, cur, pl);
            return null;
        }, null);
    }

    private DmMessage localCopy(DmModels.Conv conv, JsonObject pl) {
        DmMessage.Data d = new DmMessage.Data();
        d.kind = pl.has("gif") ? DmMessage.KIND_GIF : DmMessage.KIND_TEXT;
        d.text = str(pl, "text");
        if (pl.has("gif")) {
            JsonObject g = pl.getAsJsonObject("gif");
            d.gifId = g.get("id").getAsString();
            d.gifW = g.get("w").getAsInt();
            d.gifH = g.get("h").getAsInt();
        }
        d.replyTo = str(pl, "target");
        d.quote = str(pl, "quote");
        d.ttl = pl.get("ttl").getAsInt();
        d.senderAlias = myAlias();
        long sent = pl.get("sentAt").getAsLong();
        long exp = d.ttl > 0 ? sent + d.ttl * 1000L : 0;
        // Keep the payload (without the franking key) so a retry sends the same message.
        d.payload = DmCrypto.b64(ApiClient.gson().toJson(pl).getBytes(StandardCharsets.UTF_8));
        return new DmMessage(pl.get("id").getAsString(), conv.id, true, sent, exp, DmMessage.SENDING, d);
    }

    private void push(DmModels.Conv conv, DmMessage m, JsonObject pl) {
        try {
            DmModels.Sent sent = deliver(conv, pl, false);
            DmMessage cur = store().message(m.id);
            if (cur != null) {
                cur.state = Math.max(cur.state, DmMessage.SENT);
                cur.sentAt = sent.sentAt;
                cur.expiresAt = cur.data.ttl > 0 ? sent.sentAt + cur.data.ttl * 1000L : 0;
                cur.data.error = null;
                store().putMessage(cur);
            }
            if (sent.accepted) {
                try {
                    conversationNow(conv.id);
                } catch (ApiException ignored) { }
            }
        } catch (ApiException e) {
            if (!e.isOffline()) {
                DmMessage cur = store().message(m.id);
                if (cur != null) {
                    cur.state = DmMessage.FAILED;
                    cur.data.error = e.code;
                    store().putMessage(cur);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "send failed", e);
            store().setState(m.id, DmMessage.FAILED);
        }
        DmEvents.changed();
    }

    /** React (or take my reaction back with null). */
    public void react(@NonNull DmModels.Conv conv, @NonNull DmMessage target, @Nullable String reaction) {
        async(() -> {
            String me = lower(myAlias());
            DmMessage cur = store().message(target.id);
            if (cur == null) return null;
            if (reaction == null || reaction.equals(cur.data.reactions.get(me))) cur.data.reactions.remove(me);
            else cur.data.reactions.put(me, reaction);
            store().putMessage(cur);
            DmEvents.changed();
            JsonObject pl = payload("reaction", conv.timerSeconds);
            pl.addProperty("target", target.id);
            pl.addProperty("emoji", cur.data.reactions.containsKey(me) ? cur.data.reactions.get(me) : "");
            try {
                deliver(conv, pl, false);
            } catch (ApiException e) {
                Log.w(TAG, "reaction not sent: " + e.code);
            }
            return null;
        }, null);
    }

    /** Delete for everyone: undelivered copies are pulled back, delivered ones removed by an encrypted unsend. */
    public void unsend(@NonNull DmModels.Conv conv, @NonNull DmMessage m, @NonNull Done<Boolean> done) {
        async(() -> {
            if (!m.mine) throw new IllegalArgumentException("only my own messages");
            try {
                call(api().unsend(m.id));
            } catch (ApiException e) {
                if (e.isOffline()) throw e;
            }
            JsonObject pl = payload("unsend", 0);
            pl.addProperty("target", m.id);
            deliver(conv, pl, true);
            store().deleteMessage(m.id);
            DmEvents.changed();
            return true;
        }, done);
    }

    /** Delete only here (my own copy). */
    public void deleteHere(@NonNull DmMessage m) {
        worker.execute(() -> {
            store().deleteMessage(m.id);
            DmEvents.changed();
        });
    }

    private void sendReceipt(DmModels.Conv conv, String kind, List<String> ids) {
        if (ids.isEmpty()) return;
        JsonObject pl = payload(kind, 0);
        JsonArray arr = new JsonArray();
        for (String id : ids) arr.add(id);
        pl.add("ids", arr);
        try {
            deliver(conv, pl, true);
        } catch (Exception e) {
            Log.w(TAG, kind + " receipt not sent", e);
        }
    }

    /**
     * Encrypt {@code pl} for every device that must get it and post it. Adds the franking key and
     * commitment. Retries once with a fresh device list on 409 DEVICES_CHANGED.
     */
    private DmModels.Sent deliver(DmModels.Conv conv, JsonObject pl, boolean silent) throws Exception {
        DmIdentity me = identity();
        if (me == null) throw new ApiException(403, "DM_DEVICE_REQUIRED", "messages are off here", null);
        byte[] frank = DmCrypto.random(32);
        pl.addProperty("frank", DmCrypto.b64(frank));
        byte[] payload = ApiClient.gson().toJson(pl).getBytes(StandardCharsets.UTF_8);
        pl.remove("frank");
        byte[] commitment = DmCrypto.hmac(frank, payload);
        String clientId = pl.get("id").getAsString();
        ApiException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            DmModels.DeviceLists l = deviceLists(conv, attempt > 0);
            List<DmModels.PublicDevice> targets = new ArrayList<>(l.them);
            for (DmModels.PublicDevice d : l.mine) if (!d.deviceId.equals(me.deviceId)) targets.add(d);
            ensureSessions(conv, me, targets);
            DmModels.Send body = new DmModels.Send();
            body.conversationId = conv.id;
            body.clientId = clientId;
            body.commitment = DmCrypto.b64(commitment);
            body.silent = silent;
            for (DmModels.PublicDevice d : targets) {
                List<DmSession> ss = store().sessions(d.deviceId);
                if (ss.isEmpty()) continue;                         // no bundle: the server will say who's missing
                DmSession s = ss.get(0);
                byte[][] hc = s.encrypt(p, payload);
                byte[] env = s.prekey != null
                        ? DmEnvelope.prekey(me.signPub(p), me.dhPub(p), s.prekey.ekPub, s.prekey.spkId, s.prekey.opkId, hc[0], hc[1])
                        : DmEnvelope.message(hc[0], hc[1]);
                store().saveSessions(d.deviceId, ss);
                body.envelopes.add(new DmModels.Envelope(d.deviceId, s.prekey != null ? 1 : 2, DmCrypto.b64(env)));
            }
            try {
                return call(api().send(body));
            } catch (ApiException e) {
                last = e;
                if (!e.is("DEVICES_CHANGED")) throw e;
            }
        }
        throw last;
    }

    /** New devices get a session from their key bundle (X3DH). */
    private void ensureSessions(DmModels.Conv conv, DmIdentity me, List<DmModels.PublicDevice> targets) throws Exception {
        List<String> missing = new ArrayList<>();
        for (DmModels.PublicDevice d : targets) if (store().sessions(d.deviceId).isEmpty()) missing.add(d.deviceId);
        if (missing.isEmpty()) return;
        DmModels.Bundles b = call(api().keys(conv.id, String.join(",", missing)));
        List<DmModels.Bundle> all = new ArrayList<>(b.them);
        all.addAll(b.mine);
        for (DmModels.Bundle bundle : all) {
            byte[] sign = DmCrypto.unb64(bundle.identitySignKey), dh = DmCrypto.unb64(bundle.identityDhKey);
            DmStore.Peer known = store().peer(bundle.deviceId);
            if (known != null && (!DmCrypto.equal(known.sign, sign) || !DmCrypto.equal(known.dh, dh))) {
                Log.w(TAG, "bundle keys differ from the device list — skipped");
                continue;
            }
            byte[] spkPub = DmCrypto.unb64(bundle.signedPrekey.publicKey);
            if (!p.ed25519Verify(sign, DmCrypto.unb64(bundle.signedPrekey.signature),
                    DmProtocol.spkMessage(bundle.signedPrekey.keyId, spkPub))) {
                Log.w(TAG, "bad signed prekey — skipped");
                continue;
            }
            byte[] opkPub = bundle.oneTimePrekey == null ? null : DmCrypto.unb64(bundle.oneTimePrekey.publicKey);
            byte[] ek = p.x25519NewPrivate();
            DmProtocol.Agreement a = DmProtocol.initiator(p, me, ek, bundle.deviceId, sign, dh, spkPub, opkPub);
            DmSession s = DmSession.initiator(p, a, spkPub, p.x25519NewPrivate(),
                    new DmSession.Prekey(p.x25519Public(ek), bundle.signedPrekey.keyId,
                            bundle.oneTimePrekey == null ? -1 : bundle.oneTimePrekey.keyId));
            List<DmSession> list = store().sessions(bundle.deviceId);
            list.add(0, s);
            store().saveSessions(bundle.deviceId, list);
        }
    }

    // ── Devices of the people I talk to ───────────────────────────────────────

    private DmModels.DeviceLists deviceLists(DmModels.Conv conv, boolean fresh) throws ApiException {
        DmModels.DeviceLists l = fresh ? null : lists.get(conv.id);
        if (l != null) return l;
        l = call(api().deviceLists(conv.id));
        lists.put(conv.id, l);
        String them = conv.with != null ? conv.with.alias : null;
        if (them != null && learn(them, l.them)) addNotice(conv.id, "code_changed", them, 0);
        String me = myAlias();
        if (me != null) {
            List<DmModels.PublicDevice> mine = new ArrayList<>(l.mine);
            String myId = myDeviceId();
            DmIdentity id = identity();
            if (myId != null && id != null) {
                DmModels.PublicDevice self = new DmModels.PublicDevice();
                self.deviceId = myId;
                try {
                    self.identitySignKey = DmCrypto.b64(id.signPub(p));
                    self.identityDhKey = DmCrypto.b64(id.dhPub(p));
                    mine.add(self);
                } catch (GeneralSecurityException ignored) { }
            }
            learn(me, mine);
        }
        return l;
    }

    /**
     * Remember a person's devices. First contact: trusted as they are. Later, a new device is
     * trusted quietly only when one of their known devices signed it. Returns true when their
     * devices changed in a way the person should know about (the safety code changed).
     */
    private boolean learn(@NonNull String alias, @NonNull List<DmModels.PublicDevice> current) {
        List<DmStore.Peer> known = store().peersOf(alias);
        Map<String, DmStore.Peer> byId = new HashMap<>();
        for (DmStore.Peer k : known) byId.put(k.device, k);
        boolean first = known.isEmpty(), changed = false;
        Set<String> now = new HashSet<>();
        for (DmModels.PublicDevice d : current) {
            now.add(d.deviceId);
            byte[] sign = DmCrypto.unb64(d.identitySignKey), dh = DmCrypto.unb64(d.identityDhKey);
            DmStore.Peer k = byId.get(d.deviceId);
            if (k != null && DmCrypto.equal(k.sign, sign) && DmCrypto.equal(k.dh, dh)) continue;
            boolean trusted = first || (k == null && signedByKnown(d, byId));
            if (k != null) store().deleteSessions(d.deviceId);        // same id, new keys: never reuse
            store().putPeer(d.deviceId, alias, sign, dh, trusted);
            if (!trusted) changed = true;
        }
        for (DmStore.Peer k : known) {
            if (!now.contains(k.device)) store().removePeer(k.device);
        }
        return changed;
    }

    private boolean signedByKnown(DmModels.PublicDevice d, Map<String, DmStore.Peer> known) {
        if (d.approvedBy == null || d.approvalSignature == null) return false;
        DmStore.Peer approver = known.get(d.approvedBy);
        if (approver == null) return false;
        return p.ed25519Verify(approver.sign, DmCrypto.unb64(d.approvalSignature),
                DmProtocol.approvalMessage(d.deviceId, DmCrypto.unb64(d.identitySignKey), DmCrypto.unb64(d.identityDhKey)));
    }

    /** The 60 digits both people can compare (all of both people's devices). */
    public void safetyCode(@NonNull DmModels.Conv conv, @NonNull Done<String> done) {
        async(() -> {
            DmModels.DeviceLists l = deviceLists(conv, true);
            DmIdentity me = identity();
            List<byte[]> mine = new ArrayList<>(), theirs = new ArrayList<>();
            if (me != null) mine.add(me.signPub(p));
            for (DmModels.PublicDevice d : l.mine) mine.add(DmCrypto.unb64(d.identitySignKey));
            for (DmModels.PublicDevice d : l.them) theirs.add(DmCrypto.unb64(d.identitySignKey));
            String alias = myAlias();
            return DmProtocol.safetyCode(alias == null ? "" : alias, mine, conv.with.alias, theirs);
        }, done);
    }

    private void addNotice(String conv, String notice, @Nullable String arg, int ttl) {
        DmMessage.Data d = new DmMessage.Data();
        d.kind = DmMessage.KIND_NOTICE;
        d.notice = notice;
        d.noticeArg = arg;
        long now = System.currentTimeMillis();
        store().putMessage(new DmMessage("notice-" + UUID.randomUUID(), conv, false, now, 0, DmMessage.SEEN, d));
        DmEvents.changed();
    }

    // ── Receiving ─────────────────────────────────────────────────────────────

    public void syncNow() {
        worker.execute(this::syncSafely);
    }

    /** From the push service: fetch + handle everything waiting, then return (≤ 25 s). */
    public void syncBlocking() {
        Future<?> f = worker.submit(this::syncSafely);
        try {
            f.get(25, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "push sync didn't finish", e);
        }
    }

    private void syncSafely() {
        try {
            sync();
        } catch (Exception e) {
            Log.w(TAG, "sync failed", e);
        }
    }

    private final Set<String> notifyQueue = new HashSet<>();

    private void sync() throws Exception {
        DmIdentity me = identity();
        if (me == null || !"active".equals(store().getString(K_STATUS))) return;
        Map<String, List<String>> delivered = new LinkedHashMap<>();
        boolean any = false;
        for (int round = 0; round < 10; round++) {
            DmModels.Inbox box;
            try {
                box = call(api().inbox(0, 100));
            } catch (ApiException e) {
                if (e.is("DM_DEVICE_REQUIRED") || e.is("DM_DEVICE_PENDING")) refreshSetupNow();
                return;
            }
            if (box.items.isEmpty()) break;
            List<Long> acks = new ArrayList<>();
            for (DmModels.InboxItem item : box.items) {
                if (!store().seen(item.id)) {
                    handle(me, item, delivered);
                    store().markSeen(item.id);
                }
                acks.add(item.id);
            }
            call(api().ack(new DmModels.Ack(acks)));
            any = true;
            if (!box.more) break;
        }
        for (Map.Entry<String, List<String>> e : delivered.entrySet()) {
            DmModels.Conv c = convFor(e.getKey());
            if (c != null && !c.accepted() && c.requestedByMe) {
                try {
                    c = conversationNow(c.id);                   // they replied: my request was accepted
                } catch (ApiException ignored) { }
            }
            // Never on a request I haven't accepted: anything I send there would accept it.
            if (c != null && c.accepted()) sendReceipt(c, "delivered", e.getValue());
        }
        // Messages written while offline go now.
        for (DmMessage m : store().unsent()) {
            DmModels.Conv c = convFor(m.conv);
            if (c != null && m.data.payload != null && System.currentTimeMillis() - m.sentAt < 3 * 86_400_000L) {
                JsonObject pl = JsonParser.parseString(new String(DmCrypto.unb64(m.data.payload), StandardCharsets.UTF_8))
                        .getAsJsonObject();
                pl.remove("frank");
                push(c, m, pl);
            }
        }
        store().purgeExpired();
        maintainPrekeys(false);
        publishUnread();
        if (any) DmEvents.changed();
        List<String> notify;
        synchronized (notifyQueue) {
            notify = new ArrayList<>(notifyQueue);
            notifyQueue.clear();
        }
        for (String conv : notify) {
            if (conv.equals(openChat)) continue;
            DmModels.Conv c = convFor(conv);
            DmMessage last = store().lastMessage(conv);
            if (c != null && last != null && !last.mine && last.state == DmMessage.UNREAD) {
                in.mohammad.ramiz.confess.core.push.DmNotify.show(app, c, last, store().unreadCount(conv));
            }
        }
    }

    @Nullable
    private DmModels.Conv convFor(@NonNull String id) {
        DmModels.Conv c = convs.get(id);
        if (c != null) return c;
        try {
            return conversationNow(id);
        } catch (ApiException e) {
            return null;
        }
    }

    private void handle(DmIdentity me, DmModels.InboxItem item, Map<String, List<String>> delivered) {
        byte[] plain;
        try {
            plain = decrypt(me, item);
        } catch (Exception e) {
            Log.w(TAG, "couldn't decrypt an envelope", e);
            addNotice(item.conversationId, "undecryptable", item.senderAlias, 0);
            return;
        }
        JsonObject pl;
        try {
            pl = JsonParser.parseString(new String(plain, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return;
        }
        String kind = str(pl, "kind");
        String id = str(pl, "id");
        if (kind == null || id == null || id.length() > 64) return;
        boolean fromMe = lower(item.senderAlias).equals(lower(myAlias()));
        int ttl = pl.has("ttl") ? Math.max(0, Math.min(2_592_000, pl.get("ttl").getAsInt())) : 0;
        switch (kind) {
            case "text":
            case "gif": {
                if (store().hasMessage(id)) {
                    if (fromMe) store().setState(id, Math.max(DmMessage.SENT, stateOf(id)));
                    return;
                }
                DmMessage.Data d = new DmMessage.Data();
                d.text = clip(str(pl, "text"), TEXT_MAX);
                d.kind = DmMessage.KIND_TEXT;
                if (pl.has("gif") && pl.get("gif").isJsonObject()) {
                    JsonObject g = pl.getAsJsonObject("gif");
                    String gid = str(g, "id");
                    if (gid != null && GIF_ID.matcher(gid).matches()) {
                        d.kind = DmMessage.KIND_GIF;
                        d.gifId = gid;
                        d.gifW = intOf(g, "w");
                        d.gifH = intOf(g, "h");
                    }
                }
                if ((d.text == null || d.text.isEmpty()) && d.gifId == null) return;
                d.replyTo = clip(str(pl, "target"), 64);
                d.quote = clip(str(pl, "quote"), 120);
                d.ttl = ttl;
                d.senderAlias = item.senderAlias;
                d.payload = DmCrypto.b64(plain);
                d.commitment = item.commitment;
                d.tag = item.tag;
                d.serverSentAt = item.sentAt;
                long exp = ttl > 0 ? item.sentAt + ttl * 1000L : 0;
                store().putMessage(new DmMessage(id, item.conversationId, fromMe, item.sentAt, exp,
                        fromMe ? DmMessage.SENT : DmMessage.UNREAD, d));
                if (!fromMe) {
                    List<String> l = delivered.get(item.conversationId);
                    if (l == null) delivered.put(item.conversationId, l = new ArrayList<>());
                    l.add(id);
                    synchronized (notifyQueue) {
                        notifyQueue.add(item.conversationId);
                    }
                }
                return;
            }
            case "reaction": {
                DmMessage t = target(pl, item.conversationId);
                if (t == null) return;
                String emoji = str(pl, "emoji");
                String who = lower(item.senderAlias);
                if (emoji == null || emoji.isEmpty()) t.data.reactions.remove(who);
                else if (emoji.length() <= 16) t.data.reactions.put(who, emoji);
                store().putMessage(t);
                return;
            }
            case "unsend": {
                DmMessage t = target(pl, item.conversationId);
                if (t != null && t.mine == fromMe && !t.isNotice()) store().deleteMessage(t.id);
                return;
            }
            case "delivered":
            case "read": {
                if (fromMe) {                                   // read on my other device: seen here too
                    if ("read".equals(kind)) for (String rid : ids(pl)) {
                        DmMessage t = store().message(rid);
                        if (t != null && !t.mine && t.state == DmMessage.UNREAD) store().setState(rid, DmMessage.SEEN);
                    }
                    return;
                }
                int to = "read".equals(kind) ? DmMessage.READ : DmMessage.DELIVERED;
                for (String rid : ids(pl)) {
                    DmMessage t = store().message(rid);
                    if (t != null && t.mine && t.conv.equals(item.conversationId) && t.state < to) store().setState(rid, to);
                }
                return;
            }
            case "timer": {
                int secs = intOf(pl, "timer");
                addNotice(item.conversationId, fromMe ? "timer_me" : "timer_them",
                        fromMe ? Integer.toString(secs) : item.senderAlias + "|" + secs, 0);
                DmModels.Conv c = convs.get(item.conversationId);
                if (c != null) c.timerSeconds = secs;
                return;
            }
            default:
                // a kind from a newer app version: ignored
        }
    }

    private int stateOf(String id) {
        DmMessage m = store().message(id);
        return m == null ? DmMessage.SENT : m.state;
    }

    @Nullable
    private DmMessage target(JsonObject pl, String conv) {
        String t = str(pl, "target");
        if (t == null) return null;
        DmMessage m = store().message(t);
        return m != null && m.conv.equals(conv) ? m : null;
    }

    private static List<String> ids(JsonObject pl) {
        List<String> out = new ArrayList<>();
        if (!pl.has("ids") || !pl.get("ids").isJsonArray()) return out;
        for (JsonElement e : pl.getAsJsonArray("ids")) {
            if (out.size() >= 500) break;
            if (e.isJsonPrimitive()) out.add(e.getAsString());
        }
        return out;
    }

    /** Find (or build, for a prekey message) the session and decrypt. Saves the new state. */
    private byte[] decrypt(DmIdentity me, DmModels.InboxItem item) throws Exception {
        DmEnvelope env = DmEnvelope.parse(DmCrypto.unb64(item.body));
        String dev = item.senderDeviceId;
        DmStore.Peer peer = store().peer(dev);
        if (peer == null) {
            DmModels.Conv c = convFor(item.conversationId);
            if (c != null) deviceLists(c, true);
            peer = store().peer(dev);
        }
        if (peer == null) throw new GeneralSecurityException("unknown sender device");
        List<DmSession> sessions = store().sessions(dev);
        List<DmSession> candidates = new ArrayList<>();
        long usedOpk = -1;
        if (env.type == DmEnvelope.TYPE_PREKEY) {
            if (!DmCrypto.equal(env.signPub, peer.sign) || !DmCrypto.equal(env.dhPub, peer.dh)) {
                throw new GeneralSecurityException("prekey message keys don't match the sender's device");
            }
            for (DmSession s : sessions) if (DmCrypto.equal(s.base, env.ekPub)) candidates.add(s);
            if (candidates.isEmpty()) {
                byte[] spk = store().spk(env.spkId);
                if (spk == null) throw new GeneralSecurityException("signed prekey " + env.spkId + " is gone");
                byte[] opk = null;
                if (env.opkId >= 0) {
                    opk = store().opk(env.opkId);
                    if (opk == null) throw new GeneralSecurityException("one-time prekey already used");
                    usedOpk = env.opkId;
                }
                DmProtocol.Agreement a = DmProtocol.responder(p, me, spk, opk, dev, env.signPub, env.dhPub, env.ekPub);
                candidates.add(DmSession.responder(a, spk, env.ekPub));
            }
        } else {
            candidates.addAll(sessions);
        }
        GeneralSecurityException last = new GeneralSecurityException("no session");
        for (DmSession s : candidates) {
            DmSession[] next = new DmSession[1];
            try {
                byte[] plain = s.decrypt(p, env.header, env.ciphertext, p::x25519NewPrivate, next);
                List<DmSession> keep = new ArrayList<>();
                keep.add(next[0]);
                for (DmSession o : sessions) if (o != s) keep.add(o);
                store().saveSessions(dev, keep);
                if (usedOpk >= 0) store().deleteOpk(usedOpk);
                return plain;
            } catch (GeneralSecurityException e) {
                last = e;
            }
        }
        throw last;
    }

    // ── Typing ────────────────────────────────────────────────────────────────

    public void typing(@NonNull String conv, boolean on) {
        DmModels.Settings s = settings;
        if (s != null && !s.typing) return;
        DmSocket.typing(conv, on);
    }

    void onTyping(@NonNull String conv, boolean on) {
        DmModels.Settings s = settings;
        if (s != null && !s.typing) return;
        DmEvents.typing(conv, on);
    }

    // ── Reports ───────────────────────────────────────────────────────────────

    /** Report their message (with up to 19 of their messages before it, for context). */
    public void report(@NonNull DmModels.Conv conv, @NonNull DmMessage target, @NonNull String reason,
                       @NonNull Done<Integer> done) {
        async(() -> {
            List<DmMessage> all = store().messages(conv.id);
            List<DmMessage> pick = new ArrayList<>();
            for (DmMessage m : all) {
                if (m.mine || m.isNotice() || m.data.payload == null || m.data.tag == null) continue;
                pick.add(m);
                if (m.id.equals(target.id)) break;
            }
            while (pick.size() > 20) pick.remove(0);
            if (pick.isEmpty()) throw new IllegalArgumentException("nothing to report");
            DmModels.Report r = new DmModels.Report();
            r.conversationId = conv.id;
            r.reason = reason;
            for (DmMessage m : pick) {
                DmModels.ReportedMessage rm = new DmModels.ReportedMessage();
                rm.payload = m.data.payload;
                rm.sentAt = m.data.serverSentAt;
                rm.commitment = m.data.commitment;
                rm.tag = m.data.tag;
                r.messages.add(rm);
            }
            call(api().report(r));
            return pick.size();
        }, done);
    }

    // ── Small JSON helpers ────────────────────────────────────────────────────

    @Nullable
    private static String str(JsonObject o, String k) {
        try {
            JsonElement e = o.get(k);
            return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? null : e.getAsString();
        } catch (Exception e) {
            return null;
        }
    }

    private static int intOf(JsonObject o, String k) {
        try {
            return o.has(k) ? o.get(k).getAsInt() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    @Nullable
    private static String clip(@Nullable String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }
}
