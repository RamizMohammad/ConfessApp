package in.mohammad.ramiz.confess.data.dm.crypto;

import static in.mohammad.ramiz.confess.data.dm.crypto.DmCrypto.concat;
import static in.mohammad.ramiz.confess.data.dm.crypto.DmCrypto.utf8;

import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Confess DM protocol v1 (dm-protocol/PROTOCOL.md; reference.py is the executable spec and
 * vectors.json the shared answers). X3DH key agreement, the bytes devices sign, and the codes
 * people compare. The Double Ratchet itself is {@link DmSession}; envelope bodies {@link DmEnvelope}.
 */
public final class DmProtocol {

    public static final byte[] INFO_X3DH = utf8("confess-dm/x3dh/v1");
    public static final byte[] INFO_ROOT = utf8("confess-dm/root/v1");
    public static final byte[] INFO_MSG = utf8("confess-dm/msg/v1");
    public static final byte[] AD_LABEL = utf8("confess-dm/ad/v1");
    public static final byte[] SPK_LABEL = utf8("confess-dm/spk/v1");
    public static final byte[] APPROVE_LABEL = utf8("confess-dm/approve/v1");
    public static final byte[] SAFETY_LABEL = utf8("confess-dm/safety/v1");
    public static final byte[] APPROVE_CODE_LABEL = utf8("confess-dm/approve-code/v1");

    private DmProtocol() { }

    // ── Signed bytes (the server checks these too) ──────────────────────────────

    public static byte[] spkMessage(long keyId, byte[] spkPublic) {
        return concat(SPK_LABEL, DmCrypto.u32(keyId), spkPublic);
    }

    public static byte[] approvalMessage(String deviceId, byte[] signPublic, byte[] dhPublic) {
        return concat(APPROVE_LABEL, DmCrypto.uuid(deviceId), signPublic, dhPublic);
    }

    // ── X3DH ────────────────────────────────────────────────────────────────────

    /** Result of a key agreement: the shared secret and the associated data both sides bind. */
    public static final class Agreement {
        public final byte[] sk;
        public final byte[] ad;

        Agreement(byte[] sk, byte[] ad) {
            this.sk = sk;
            this.ad = ad;
        }
    }

    public static byte[] associatedData(String initDevice, byte[] initSign, byte[] initDh,
                                        String respDevice, byte[] respSign, byte[] respDh) {
        return concat(AD_LABEL, DmCrypto.uuid(initDevice), initSign, initDh,
                DmCrypto.uuid(respDevice), respSign, respDh);
    }

    private static byte[] ff32() {
        byte[] f = new byte[32];
        Arrays.fill(f, (byte) 0xff);
        return f;
    }

    /** I start a session with the peer's bundle (signed prekey already verified by the caller). */
    public static Agreement initiator(DmPrimitives p, DmIdentity me, byte[] ekPriv, String peerDevice,
                                      byte[] peerSign, byte[] peerDh, byte[] spkPub, byte[] opkPubOrNull)
            throws GeneralSecurityException {
        byte[] ikm = concat(ff32(), p.x25519(me.dhPriv, spkPub), p.x25519(ekPriv, peerDh), p.x25519(ekPriv, spkPub));
        if (opkPubOrNull != null) ikm = concat(ikm, p.x25519(ekPriv, opkPubOrNull));
        byte[] sk = DmCrypto.hkdf(new byte[32], ikm, INFO_X3DH, 32);
        DmCrypto.wipe(ikm);
        return new Agreement(sk, associatedData(me.deviceId, me.signPub(p), me.dhPub(p), peerDevice, peerSign, peerDh));
    }

    /** The peer started a session with my prekeys (their prekey message). */
    public static Agreement responder(DmPrimitives p, DmIdentity me, byte[] spkPriv, byte[] opkPrivOrNull,
                                      String peerDevice, byte[] peerSign, byte[] peerDh, byte[] ekPub)
            throws GeneralSecurityException {
        byte[] ikm = concat(ff32(), p.x25519(spkPriv, peerDh), p.x25519(me.dhPriv, ekPub), p.x25519(spkPriv, ekPub));
        if (opkPrivOrNull != null) ikm = concat(ikm, p.x25519(opkPrivOrNull, ekPub));
        byte[] sk = DmCrypto.hkdf(new byte[32], ikm, INFO_X3DH, 32);
        DmCrypto.wipe(ikm);
        return new Agreement(sk, associatedData(peerDevice, peerSign, peerDh, me.deviceId, me.signPub(p), me.dhPub(p)));
    }

    // ── Codes people compare ─────────────────────────────────────────────────────

    /** 30 digits for one person: their alias and every one of their devices' signing keys. */
    public static String safetyHalf(String alias, List<byte[]> signKeys) {
        List<byte[]> keys = new ArrayList<>(signKeys);
        keys.sort(UNSIGNED);
        byte[] data = concat(keys.toArray(new byte[0][]));
        byte[] h = DmCrypto.sha512(SAFETY_LABEL, utf8(alias.toLowerCase(Locale.ROOT)), data);
        for (int i = 0; i < 1024; i++) h = DmCrypto.sha512(h, data);
        StringBuilder sb = new StringBuilder(30);
        for (int i = 0; i < 30; i += 5) {
            long v = 0;
            for (int j = 0; j < 5; j++) v = (v << 8) | (h[i + j] & 0xffL);
            sb.append(String.format(Locale.ROOT, "%05d", v % 100000));
        }
        return sb.toString();
    }

    /** 60 digits, the same on both phones (the lower-sorting alias's half first). */
    public static String safetyCode(String aliasA, List<byte[]> keysA, String aliasB, List<byte[]> keysB) {
        String a = safetyHalf(aliasA, keysA), b = safetyHalf(aliasB, keysB);
        return aliasA.toLowerCase(Locale.ROOT).compareTo(aliasB.toLowerCase(Locale.ROOT)) <= 0 ? a + b : b + a;
    }

    /** The 6 digits both screens show while a new device is approved. */
    public static String approveCode(byte[] signPub) {
        byte[] d = DmCrypto.sha256(APPROVE_CODE_LABEL, signPub);
        long v = DmCrypto.readU32(d, 0);
        return String.format(Locale.ROOT, "%06d", v % 1_000_000);
    }

    /** Byte-wise unsigned order (Python's bytes ordering). */
    public static final Comparator<byte[]> UNSIGNED = (x, y) -> {
        int n = Math.min(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int c = (x[i] & 0xff) - (y[i] & 0xff);
            if (c != 0) return c;
        }
        return x.length - y.length;
    };
}
