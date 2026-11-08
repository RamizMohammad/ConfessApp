package in.mohammad.ramiz.confess.data.dm.crypto;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One Double Ratchet session with one peer device (Signal's specification, with Confess's labels).
 *
 * Decrypting works on a copy: {@link #decrypt} returns a new state that the caller keeps only
 * if it should (the caller saves it after the plaintext is safely stored), so a forged or
 * replayed message can never damage a session.
 *
 * The initiator keeps the X3DH fields ({@link #prekey}) and sends them with every message until
 * the peer's first reply decrypts — so a lost first message doesn't break the chat.
 */
public final class DmSession {

    public static final int MAX_SKIP = 1000;
    private static final int MAX_STORED_SKIPPED = 2000;
    private static final int FORMAT = 1;

    /** What an initiator re-sends until the peer answers. */
    public static final class Prekey {
        public final byte[] ekPub;
        public final long spkId;
        /** -1 = no one-time prekey was used. */
        public final long opkId;

        public Prekey(byte[] ekPub, long spkId, long opkId) {
            this.ekPub = ekPub;
            this.spkId = spkId;
            this.opkId = opkId;
        }
    }

    public interface KeySource {
        byte[] next() throws GeneralSecurityException;
    }

    byte[] ad;
    byte[] rk;
    byte[] dhsPriv;
    byte[] dhr;
    byte[] cks;
    byte[] ckr;
    long ns, nr, pn;
    final LinkedHashMap<String, byte[]> skipped = new LinkedHashMap<>();
    /** Initiator, until the first reply: the X3DH fields. */
    public Prekey prekey;
    /** The initiator's ephemeral key (both sides) — tells a resent prekey message from a new session. */
    public byte[] base;

    private DmSession() { }

    // ── Starting ───────────────────────────────────────────────────────────────

    public static DmSession initiator(DmPrimitives p, DmProtocol.Agreement a, byte[] peerSpkPub, byte[] dhsPriv,
                                      Prekey prekey) throws GeneralSecurityException {
        DmSession s = new DmSession();
        s.ad = a.ad;
        s.dhsPriv = dhsPriv;
        s.dhr = peerSpkPub;
        byte[][] r = kdfRk(a.sk, p.x25519(dhsPriv, peerSpkPub));
        s.rk = r[0];
        s.cks = r[1];
        s.prekey = prekey;
        s.base = prekey.ekPub;
        return s;
    }

    public static DmSession responder(DmProtocol.Agreement a, byte[] mySpkPriv, byte[] ekPub) {
        DmSession s = new DmSession();
        s.ad = a.ad;
        s.rk = a.sk;
        s.dhsPriv = mySpkPriv;
        s.base = ekPub;
        return s;
    }

    // ── KDF chains ─────────────────────────────────────────────────────────────

    static byte[][] kdfRk(byte[] rk, byte[] dh) throws GeneralSecurityException {
        byte[] out = DmCrypto.hkdf(rk, dh, DmProtocol.INFO_ROOT, 64);
        return new byte[][]{Arrays.copyOfRange(out, 0, 32), Arrays.copyOfRange(out, 32, 64)};
    }

    /** → {next chain key, message key}. */
    static byte[][] kdfCk(byte[] ck) throws GeneralSecurityException {
        return new byte[][]{DmCrypto.hmac(ck, new byte[]{2}), DmCrypto.hmac(ck, new byte[]{1})};
    }

    static byte[][] messageKeys(byte[] mk) throws GeneralSecurityException {
        byte[] k = DmCrypto.hkdf(new byte[32], mk, DmProtocol.INFO_MSG, 44);
        return new byte[][]{Arrays.copyOfRange(k, 0, 32), Arrays.copyOfRange(k, 32, 44)};
    }

    static byte[] header(byte[] dhPub, long pn, long n) {
        return DmCrypto.concat(dhPub, DmCrypto.u32(pn), DmCrypto.u32(n));
    }

    // ── Encrypt / decrypt ──────────────────────────────────────────────────────

    /** Can this side send yet? (A responder sends after its first decrypt.) */
    public boolean canSend() {
        return cks != null;
    }

    /** → {header (40 bytes), ciphertext}. Advances this session. */
    public byte[][] encrypt(DmPrimitives p, byte[] plaintext) throws GeneralSecurityException {
        if (cks == null) throw new GeneralSecurityException("session can't send yet");
        byte[][] c = kdfCk(cks);
        cks = c[0];
        byte[] h = header(p.x25519Public(dhsPriv), pn, ns);
        ns++;
        byte[][] k = messageKeys(c[1]);
        return new byte[][]{h, DmCrypto.aesGcmEncrypt(k[0], k[1], DmCrypto.pad(plaintext), DmCrypto.concat(ad, h))};
    }

    /** Decrypts into a copy of this session: {@code out[0]} is the plaintext, the new state goes to {@code next[0]}. */
    public byte[] decrypt(DmPrimitives p, byte[] h, byte[] ct, KeySource keys, DmSession[] next)
            throws GeneralSecurityException {
        if (h.length != 40) throw new GeneralSecurityException("bad header");
        DmSession s = copy();
        byte[] dh = Arrays.copyOfRange(h, 0, 32);
        long hpn = DmCrypto.readU32(h, 32), hn = DmCrypto.readU32(h, 36);
        byte[] mk = s.skipped.remove(skipKey(dh, hn));
        if (mk == null) {
            if (s.dhr == null || !Arrays.equals(dh, s.dhr)) {
                s.skip(hpn);
                s.pn = s.ns;
                s.ns = 0;
                s.nr = 0;
                s.dhr = dh;
                byte[][] r = kdfRk(s.rk, p.x25519(s.dhsPriv, s.dhr));
                s.rk = r[0];
                s.ckr = r[1];
                s.dhsPriv = keys.next();
                r = kdfRk(s.rk, p.x25519(s.dhsPriv, s.dhr));
                s.rk = r[0];
                s.cks = r[1];
            }
            s.skip(hn);
            byte[][] c = kdfCk(s.ckr);
            s.ckr = c[0];
            mk = c[1];
            s.nr++;
        }
        byte[][] k = messageKeys(mk);
        byte[] plain = DmCrypto.unpad(DmCrypto.aesGcmDecrypt(k[0], k[1], ct, DmCrypto.concat(s.ad, h)));
        s.prekey = null;                      // the peer answered: no more X3DH fields needed
        next[0] = s;
        return plain;
    }

    private void skip(long until) throws GeneralSecurityException {
        if (ckr == null) return;
        if (until - nr > MAX_SKIP) throw new GeneralSecurityException("too many skipped messages");
        while (nr < until) {
            byte[][] c = kdfCk(ckr);
            ckr = c[0];
            skipped.put(skipKey(dhr, nr), c[1]);
            nr++;
        }
        Iterator<Map.Entry<String, byte[]>> it = skipped.entrySet().iterator();
        while (skipped.size() > MAX_STORED_SKIPPED && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    private static String skipKey(byte[] dh, long n) {
        return DmCrypto.b64(dh) + ":" + n;
    }

    private DmSession copy() {
        DmSession s = new DmSession();
        s.ad = ad;
        s.rk = rk;
        s.dhsPriv = dhsPriv;
        s.dhr = dhr;
        s.cks = cks;
        s.ckr = ckr;
        s.ns = ns;
        s.nr = nr;
        s.pn = pn;
        s.skipped.putAll(skipped);
        s.prekey = prekey;
        s.base = base;
        return s;
    }

    // ── Saving ─────────────────────────────────────────────────────────────────

    public byte[] serialize() {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bo);
            o.writeInt(FORMAT);
            bytes(o, ad);
            bytes(o, rk);
            bytes(o, dhsPriv);
            bytes(o, dhr);
            bytes(o, cks);
            bytes(o, ckr);
            o.writeLong(ns);
            o.writeLong(nr);
            o.writeLong(pn);
            bytes(o, base);
            o.writeBoolean(prekey != null);
            if (prekey != null) {
                bytes(o, prekey.ekPub);
                o.writeLong(prekey.spkId);
                o.writeLong(prekey.opkId);
            }
            o.writeInt(skipped.size());
            for (Map.Entry<String, byte[]> e : skipped.entrySet()) {
                o.writeUTF(e.getKey());
                bytes(o, e.getValue());
            }
            o.flush();
            return bo.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static DmSession deserialize(byte[] data) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data));
        if (in.readInt() != FORMAT) throw new IOException("unknown session format");
        DmSession s = new DmSession();
        s.ad = bytes(in);
        s.rk = bytes(in);
        s.dhsPriv = bytes(in);
        s.dhr = bytes(in);
        s.cks = bytes(in);
        s.ckr = bytes(in);
        s.ns = in.readLong();
        s.nr = in.readLong();
        s.pn = in.readLong();
        s.base = bytes(in);
        if (in.readBoolean()) s.prekey = new Prekey(bytes(in), in.readLong(), in.readLong());
        int n = in.readInt();
        for (int i = 0; i < n; i++) s.skipped.put(in.readUTF(), bytes(in));
        return s;
    }

    private static void bytes(DataOutputStream o, byte[] b) throws IOException {
        if (b == null) {
            o.writeInt(-1);
            return;
        }
        o.writeInt(b.length);
        o.write(b);
    }

    private static byte[] bytes(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0) return null;
        if (n > 1 << 20) throw new IOException("corrupt session");
        byte[] b = new byte[n];
        in.readFully(b);
        return b;
    }
}
