package in.mohammad.ramiz.confess.data.dm;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.List;

import in.mohammad.ramiz.confess.data.dm.crypto.DmCrypto;
import in.mohammad.ramiz.confess.data.dm.crypto.DmSession;
import in.mohammad.ramiz.confess.data.security.SecureStore;

/**
 * Everything DMs keep on this phone, in one private SQLite file (excluded from backups like the
 * rest of the app's data). Secrets and message contents are AES-256-GCM encrypted with a random
 * data key, which itself lives in {@link SecureStore} (wrapped by an Android Keystore key) — so
 * a copy of the database file is unreadable anywhere else. Each value is bound to its table and
 * row (AAD), so encrypted values can't be swapped around.
 *
 *   kv        identity keys, device id/state, counters
 *   spk       my signed prekeys (private halves)           opk   my one-time prekeys (private halves)
 *   sessions  ratchet state per peer device (idx 0 = the one I send with; up to 3 kept)
 *   peers     devices I've seen (contacts' and my own others): public keys + trust
 *   messages  my chats' messages (decrypted contents, encrypted here), deleted when they expire
 *   seen      inbox envelope ids already handled (in case an ack got lost)
 *
 * Wiped on sign-out and whenever a new session starts (a new session is a new DM device).
 */
public final class DmStore extends SQLiteOpenHelper {

    private static final String DB = "confess_dm.db";
    private static final String KEYS_FILE = "confess_dm_keys_v1";
    private static final String K_DATA_KEY = "data_key";
    private static final int VERSION = 1;
    private static final int MAX_SESSIONS = 3;

    private static volatile DmStore instance;

    private final Context app;
    private final SecureStore keys;
    @Nullable private byte[] dataKey;

    private DmStore(@NonNull Context ctx) {
        super(ctx.getApplicationContext(), DB, null, VERSION);
        app = ctx.getApplicationContext();
        keys = new SecureStore(app, KEYS_FILE);
        setWriteAheadLoggingEnabled(true);
    }

    @NonNull
    public static DmStore get(@NonNull Context ctx) {
        if (instance == null) {
            synchronized (DmStore.class) {
                if (instance == null) instance = new DmStore(ctx);
            }
        }
        return instance;
    }

    /** Sign-out / a new session: every key, session and message on this phone goes. */
    public static void wipe(@NonNull Context ctx) {
        synchronized (DmStore.class) {
            DmStore s = instance;
            if (s != null) {
                s.close();
                s.dataKey = null;
                instance = null;
            }
            Context app = ctx.getApplicationContext();
            app.deleteDatabase(DB);
            new SecureStore(app, KEYS_FILE).clear();
        }
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE kv (k TEXT PRIMARY KEY, v BLOB NOT NULL)");
        db.execSQL("CREATE TABLE spk (id INTEGER PRIMARY KEY, priv BLOB NOT NULL, created INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE opk (id INTEGER PRIMARY KEY, priv BLOB NOT NULL)");
        db.execSQL("CREATE TABLE sessions (peer TEXT NOT NULL, idx INTEGER NOT NULL, state BLOB NOT NULL, "
                + "PRIMARY KEY (peer, idx))");
        db.execSQL("CREATE TABLE peers (device TEXT PRIMARY KEY, alias TEXT NOT NULL, sign BLOB NOT NULL, "
                + "dh BLOB NOT NULL, trusted INTEGER NOT NULL, first_seen INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX ix_peers_alias ON peers (alias)");
        db.execSQL("CREATE TABLE messages (id TEXT PRIMARY KEY, conv TEXT NOT NULL, mine INTEGER NOT NULL, "
                + "sent_at INTEGER NOT NULL, expires_at INTEGER NOT NULL, state INTEGER NOT NULL, data BLOB NOT NULL)");
        db.execSQL("CREATE INDEX ix_messages_conv ON messages (conv, sent_at)");
        db.execSQL("CREATE INDEX ix_messages_expiry ON messages (expires_at) WHERE expires_at > 0");
        db.execSQL("CREATE TABLE seen (id INTEGER PRIMARY KEY, at INTEGER NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) { }

    // ── Encryption at rest ────────────────────────────────────────────────────

    private synchronized byte[] key() throws GeneralSecurityException {
        if (dataKey != null) return dataKey;
        String k = keys.get(K_DATA_KEY);
        if (k == null) {
            if (hasAnyRows()) {
                // The data key is gone (Keystore reset / restore): what's here can't be read any more.
                close();
                app.deleteDatabase(DB);
            }
            byte[] fresh = DmCrypto.random(32);
            if (!keys.put(K_DATA_KEY, DmCrypto.b64(fresh))) throw new GeneralSecurityException("Keystore unavailable");
            dataKey = fresh;
        } else {
            dataKey = DmCrypto.unb64(k);
        }
        return dataKey;
    }

    private boolean hasAnyRows() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM kv LIMIT 1", null)) {
            return c.moveToFirst();
        } catch (Exception e) {
            return false;
        }
    }

    private byte[] seal(byte[] plain, String aad) {
        try {
            byte[] nonce = DmCrypto.random(12);
            return DmCrypto.concat(nonce, DmCrypto.aesGcmEncrypt(key(), nonce, plain, DmCrypto.utf8(aad)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("can't encrypt DM data", e);
        }
    }

    @Nullable
    private byte[] open(@Nullable byte[] blob, String aad) {
        if (blob == null || blob.length < 13) return null;
        try {
            byte[] nonce = java.util.Arrays.copyOfRange(blob, 0, 12);
            byte[] ct = java.util.Arrays.copyOfRange(blob, 12, blob.length);
            return DmCrypto.aesGcmDecrypt(key(), nonce, ct, DmCrypto.utf8(aad));
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    // ── Key / value ───────────────────────────────────────────────────────────

    public void put(@NonNull String k, @Nullable byte[] v) {
        SQLiteDatabase db = getWritableDatabase();
        if (v == null) {
            db.delete("kv", "k = ?", new String[]{k});
            return;
        }
        ContentValues cv = new ContentValues();
        cv.put("k", k);
        cv.put("v", seal(v, "kv/" + k));
        db.insertWithOnConflict("kv", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Nullable
    public byte[] getBytes(@NonNull String k) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT v FROM kv WHERE k = ?", new String[]{k})) {
            return c.moveToFirst() ? open(c.getBlob(0), "kv/" + k) : null;
        }
    }

    public void putString(@NonNull String k, @Nullable String v) {
        put(k, v == null ? null : v.getBytes(StandardCharsets.UTF_8));
    }

    @Nullable
    public String getString(@NonNull String k) {
        byte[] b = getBytes(k);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    public void putLong(@NonNull String k, long v) {
        putString(k, Long.toString(v));
    }

    public long getLong(@NonNull String k, long fallback) {
        String s = getString(k);
        try {
            return s == null ? fallback : Long.parseLong(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    // ── Prekeys ───────────────────────────────────────────────────────────────

    public void putSpk(long id, byte[] priv) {
        ContentValues cv = new ContentValues();
        cv.put("id", id);
        cv.put("priv", seal(priv, "spk/" + id));
        cv.put("created", System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        db.insertWithOnConflict("spk", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        // Keep the three newest: messages started on an older one may still be on the way.
        db.execSQL("DELETE FROM spk WHERE id NOT IN (SELECT id FROM spk ORDER BY id DESC LIMIT 3)");
    }

    @Nullable
    public byte[] spk(long id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT priv FROM spk WHERE id = ?", new String[]{Long.toString(id)})) {
            return c.moveToFirst() ? open(c.getBlob(0), "spk/" + id) : null;
        }
    }

    public long newestSpkCreated() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT MAX(created) FROM spk", null)) {
            return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : 0;
        }
    }

    public void putOpks(long[] ids, List<byte[]> privs) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 0; i < ids.length; i++) {
                ContentValues cv = new ContentValues();
                long id = ids[i];
                cv.put("id", id);
                cv.put("priv", seal(privs.get(i), "opk/" + id));
                db.insertWithOnConflict("opk", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    @Nullable
    public byte[] opk(long id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT priv FROM opk WHERE id = ?", new String[]{Long.toString(id)})) {
            return c.moveToFirst() ? open(c.getBlob(0), "opk/" + id) : null;
        }
    }

    public void deleteOpk(long id) {
        getWritableDatabase().delete("opk", "id = ?", new String[]{Long.toString(id)});
    }

    // ── Sessions ──────────────────────────────────────────────────────────────

    /** Newest first; idx 0 is the one I encrypt with. */
    @NonNull
    public List<DmSession> sessions(@NonNull String peer) {
        List<DmSession> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT idx, state FROM sessions WHERE peer = ? ORDER BY idx", new String[]{peer})) {
            while (c.moveToNext()) {
                byte[] plain = open(c.getBlob(1), "session/" + peer + "/" + c.getInt(0));
                if (plain == null) continue;
                try {
                    out.add(DmSession.deserialize(plain));
                } catch (Exception ignored) {
                    // unreadable state: dropped (a new session starts with the next message)
                }
            }
        }
        return out;
    }

    /** Save the list (front = active), keeping at most three. */
    public void saveSessions(@NonNull String peer, @NonNull List<DmSession> list) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("sessions", "peer = ?", new String[]{peer});
            for (int i = 0; i < Math.min(MAX_SESSIONS, list.size()); i++) {
                ContentValues cv = new ContentValues();
                cv.put("peer", peer);
                cv.put("idx", i);
                cv.put("state", seal(list.get(i).serialize(), "session/" + peer + "/" + i));
                db.insert("sessions", null, cv);
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void deleteSessions(@NonNull String peer) {
        getWritableDatabase().delete("sessions", "peer = ?", new String[]{peer});
    }

    // ── Peers ─────────────────────────────────────────────────────────────────

    public static final class Peer {
        public final String device;
        public final String alias;
        public final byte[] sign, dh;
        public final boolean trusted;

        Peer(String device, String alias, byte[] sign, byte[] dh, boolean trusted) {
            this.device = device;
            this.alias = alias;
            this.sign = sign;
            this.dh = dh;
            this.trusted = trusted;
        }
    }

    @Nullable
    public Peer peer(@NonNull String device) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT device, alias, sign, dh, trusted FROM peers WHERE device = ?", new String[]{device})) {
            return c.moveToFirst() ? new Peer(c.getString(0), c.getString(1), c.getBlob(2), c.getBlob(3), c.getInt(4) == 1) : null;
        }
    }

    @NonNull
    public List<Peer> peersOf(@NonNull String alias) {
        List<Peer> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT device, alias, sign, dh, trusted FROM peers WHERE alias = ?", new String[]{alias.toLowerCase(java.util.Locale.ROOT)})) {
            while (c.moveToNext()) out.add(new Peer(c.getString(0), c.getString(1), c.getBlob(2), c.getBlob(3), c.getInt(4) == 1));
        }
        return out;
    }

    public void putPeer(@NonNull String device, @NonNull String alias, byte[] sign, byte[] dh, boolean trusted) {
        ContentValues cv = new ContentValues();
        cv.put("device", device);
        cv.put("alias", alias.toLowerCase(java.util.Locale.ROOT));
        cv.put("sign", sign);
        cv.put("dh", dh);
        cv.put("trusted", trusted ? 1 : 0);
        cv.put("first_seen", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("peers", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void removePeer(@NonNull String device) {
        getWritableDatabase().delete("peers", "device = ?", new String[]{device});
        deleteSessions(device);
    }

    // ── Messages ──────────────────────────────────────────────────────────────

    public void putMessage(@NonNull DmMessage m) {
        ContentValues cv = new ContentValues();
        cv.put("id", m.id);
        cv.put("conv", m.conv);
        cv.put("mine", m.mine ? 1 : 0);
        cv.put("sent_at", m.sentAt);
        cv.put("expires_at", m.expiresAt);
        cv.put("state", m.state);
        cv.put("data", seal(m.dataBytes(), "message/" + m.id));
        getWritableDatabase().insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    @Nullable
    public DmMessage message(@NonNull String id) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, conv, mine, sent_at, expires_at, state, data FROM messages WHERE id = ?", new String[]{id})) {
            return c.moveToFirst() ? row(c) : null;
        }
    }

    public boolean hasMessage(@NonNull String id) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM messages WHERE id = ?", new String[]{id})) {
            return c.moveToFirst();
        }
    }

    /** Oldest first, without expired ones. */
    @NonNull
    public List<DmMessage> messages(@NonNull String conv) {
        List<DmMessage> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, conv, mine, sent_at, expires_at, state, data FROM messages "
                        + "WHERE conv = ? AND (expires_at = 0 OR expires_at > ?) ORDER BY sent_at, id",
                new String[]{conv, Long.toString(now)})) {
            while (c.moveToNext()) {
                DmMessage m = row(c);
                if (m != null) out.add(m);
            }
        }
        return out;
    }

    @Nullable
    public DmMessage lastMessage(@NonNull String conv) {
        long now = System.currentTimeMillis();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, conv, mine, sent_at, expires_at, state, data FROM messages "
                        + "WHERE conv = ? AND (expires_at = 0 OR expires_at > ?) ORDER BY sent_at DESC, id DESC LIMIT 1",
                new String[]{conv, Long.toString(now)})) {
            return c.moveToFirst() ? row(c) : null;
        }
    }

    public int unreadCount(@NonNull String conv) {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM messages WHERE conv = ? AND mine = 0 AND state = ?",
                new String[]{conv, Integer.toString(DmMessage.UNREAD)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public int unreadTotal() {
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM messages WHERE mine = 0 AND state = ? AND (expires_at = 0 OR expires_at > ?)",
                new String[]{Integer.toString(DmMessage.UNREAD), Long.toString(System.currentTimeMillis())})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    @NonNull
    public List<DmMessage> unsent() {
        List<DmMessage> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, conv, mine, sent_at, expires_at, state, data FROM messages WHERE mine = 1 AND state = ? ORDER BY sent_at",
                new String[]{Integer.toString(DmMessage.SENDING)})) {
            while (c.moveToNext()) {
                DmMessage m = row(c);
                if (m != null) out.add(m);
            }
        }
        return out;
    }

    public void setState(@NonNull String id, int state) {
        ContentValues cv = new ContentValues();
        cv.put("state", state);
        getWritableDatabase().update("messages", cv, "id = ?", new String[]{id});
    }

    public void deleteMessage(@NonNull String id) {
        getWritableDatabase().delete("messages", "id = ?", new String[]{id});
    }

    public void deleteConversation(@NonNull String conv) {
        getWritableDatabase().delete("messages", "conv = ?", new String[]{conv});
    }

    /** Disappearing: delete what has expired. Returns the conversations that changed. */
    @NonNull
    public List<String> purgeExpired() {
        List<String> convs = new ArrayList<>();
        String now = Long.toString(System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        try (Cursor c = db.rawQuery("SELECT DISTINCT conv FROM messages WHERE expires_at > 0 AND expires_at <= ?",
                new String[]{now})) {
            while (c.moveToNext()) convs.add(c.getString(0));
        }
        if (!convs.isEmpty()) db.delete("messages", "expires_at > 0 AND expires_at <= ?", new String[]{now});
        return convs;
    }

    /** When the next message disappears (0 = none). */
    public long nextExpiry() {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT MIN(expires_at) FROM messages WHERE expires_at > 0", null)) {
            return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : 0;
        }
    }

    @Nullable
    private DmMessage row(Cursor c) {
        String id = c.getString(0);
        byte[] data = open(c.getBlob(6), "message/" + id);
        if (data == null) return null;
        return DmMessage.fromRow(id, c.getString(1), c.getInt(2) == 1, c.getLong(3), c.getLong(4), c.getInt(5), data);
    }

    // ── Envelopes already handled ─────────────────────────────────────────────

    public boolean seen(long envelopeId) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM seen WHERE id = ?", new String[]{Long.toString(envelopeId)})) {
            return c.moveToFirst();
        }
    }

    public void markSeen(long envelopeId) {
        ContentValues cv = new ContentValues();
        cv.put("id", envelopeId);
        cv.put("at", System.currentTimeMillis());
        SQLiteDatabase db = getWritableDatabase();
        db.insertWithOnConflict("seen", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
        db.delete("seen", "at < ?", new String[]{Long.toString(System.currentTimeMillis() - 40L * 86_400_000L)});
    }
}
