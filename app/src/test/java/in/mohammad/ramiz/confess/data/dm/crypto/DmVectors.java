package in.mohammad.ramiz.confess.data.dm.crypto;

import static in.mohammad.ramiz.confess.data.dm.crypto.DmCrypto.unb64;

import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Replays dm-protocol/vectors (made by reference.py) against the Java protocol code:
 * every byte must match. Run by DmProtocolTest (JUnit) and from a plain main().
 */
public final class DmVectors {

    private final Properties v;
    private final DmPrimitives p;
    private int checks;

    public DmVectors(InputStream properties, DmPrimitives p) throws Exception {
        this.v = new Properties();
        this.v.load(properties);
        this.p = p;
    }

    private String s(String k) {
        String x = v.getProperty(k);
        if (x == null) throw new AssertionError("missing vector " + k);
        return x;
    }

    private byte[] b(String k) {
        return unb64(s(k));
    }

    private void eq(String what, byte[] want, byte[] got) {
        checks++;
        if (!Arrays.equals(want, got)) {
            throw new AssertionError(what + ": want " + DmCrypto.b64(want) + " got " + (got == null ? "null" : DmCrypto.b64(got)));
        }
    }

    private void eq(String what, Object want, Object got) {
        checks++;
        if (!want.equals(got)) throw new AssertionError(what + ": want " + want + " got " + got);
    }

    private void yes(String what, boolean ok) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    /** Runs everything; returns how many checks passed. */
    public int run() throws Exception {
        primitives();
        padding();
        signed();
        x3dh();
        conversation();
        codes();
        return checks;
    }

    private void primitives() throws Exception {
        eq("hkdf", b("primitives.hkdf.out64"), DmCrypto.hkdf(b("primitives.hkdf.salt"), b("primitives.hkdf.ikm"),
                b("primitives.hkdf.info"), 64));
        eq("x25519 public", b("primitives.x25519.pub"), p.x25519Public(b("primitives.x25519.priv")));
        eq("x25519 shared", b("primitives.x25519.shared"), p.x25519(b("primitives.x25519.priv"), b("primitives.x25519.peer")));
        eq("ed25519 public", b("primitives.ed25519.pub"), p.ed25519Public(b("primitives.ed25519.seed")));
        eq("ed25519 sign", b("primitives.ed25519.sig"), p.ed25519Sign(b("primitives.ed25519.seed"), b("primitives.ed25519.msg")));
        yes("ed25519 verify", p.ed25519Verify(b("primitives.ed25519.pub"), b("primitives.ed25519.sig"), b("primitives.ed25519.msg")));
        yes("ed25519 rejects", !p.ed25519Verify(b("primitives.ed25519.pub"), b("primitives.ed25519.sig"), new byte[]{1}));
    }

    private void padding() throws Exception {
        int n = Integer.parseInt(s("padding.size"));
        for (int i = 0; i < n; i++) {
            int len = Integer.parseInt(s("padding." + i + ".len"));
            byte[] m = new byte[len];
            Arrays.fill(m, (byte) 'x');
            byte[] padded = DmCrypto.pad(m);
            eq("pad " + len, Integer.parseInt(s("padding." + i + ".padded")), padded.length);
            eq("unpad " + len, m, DmCrypto.unpad(padded));
        }
    }

    private void signed() throws Exception {
        byte[] spkPub = b("identities.B.spk.pub");
        eq("spk message", b("signed.spkMessage"), DmProtocol.spkMessage(7, spkPub));
        yes("spk signature", p.ed25519Verify(b("identities.B.signPub"), b("signed.spkSignature"), DmProtocol.spkMessage(7, spkPub)));
        byte[] appr = DmProtocol.approvalMessage(s("identities.B.deviceId"), b("identities.B.signPub"), b("identities.B.dhPub"));
        eq("approval message", b("signed.approvalMessage"), appr);
        eq("approval signature", b("signed.approvalSignature"), p.ed25519Sign(b("identities.A.signSeed"), appr));
    }

    private DmIdentity id(String who) {
        return new DmIdentity(s("identities." + who + ".deviceId"), b("identities." + who + ".signSeed"),
                b("identities." + who + ".dhPriv"));
    }

    private void x3dh() throws Exception {
        DmIdentity a = id("A"), bb = id("B");
        eq("A sign pub", b("identities.A.signPub"), a.signPub(p));
        eq("B dh pub", b("identities.B.dhPub"), bb.dhPub(p));
        DmProtocol.Agreement i = DmProtocol.initiator(p, a, b("x3dh.ekPriv"), bb.deviceId, bb.signPub(p), bb.dhPub(p),
                b("identities.B.spk.pub"), b("identities.B.opk.pub"));
        eq("x3dh sk", b("x3dh.sk"), i.sk);
        eq("x3dh ad", b("x3dh.ad"), i.ad);
        DmProtocol.Agreement r = DmProtocol.responder(p, bb, b("identities.B.spk.priv"), b("identities.B.opk.priv"),
                a.deviceId, a.signPub(p), a.dhPub(p), b("x3dh.ekPub"));
        eq("x3dh responder sk", i.sk, r.sk);
        eq("x3dh responder ad", i.ad, r.ad);
        DmProtocol.Agreement n = DmProtocol.initiator(p, a, b("x3dh.ekPriv"), bb.deviceId, bb.signPub(p), bb.dhPub(p),
                b("identities.B.spk.pub"), null);
        eq("x3dh sk without opk", b("x3dh.skNoOpk"), n.sk);
    }

    private final int[] counters = new int[2];

    private DmSession.KeySource keys(String who) {
        int idx = who.equals("A") ? 0 : 1;
        return () -> {
            counters[idx]++;
            return DmCrypto.sha256(DmCrypto.utf8("confess-dm-vectors/" + who + ".ratchet." + counters[idx]));
        };
    }

    private void conversation() throws Exception {
        DmIdentity a = id("A"), bb = id("B");
        DmSession.KeySource ka = keys("A"), kb = keys("B");
        DmProtocol.Agreement agree = DmProtocol.initiator(p, a, b("x3dh.ekPriv"), bb.deviceId, bb.signPub(p),
                bb.dhPub(p), b("identities.B.spk.pub"), b("identities.B.opk.pub"));
        DmSession sa = DmSession.initiator(p, agree, b("identities.B.spk.pub"), ka.next(),
                new DmSession.Prekey(b("x3dh.ekPub"), 7, 3));
        DmSession sb = null;
        int n = Integer.parseInt(s("conversation.timeline.size"));
        List<String> plain = new ArrayList<>();
        for (int t = 0; t < n; t++) {
            String op = s("conversation.timeline." + t + ".0");
            int i = Integer.parseInt(s("conversation.timeline." + t + ".1"));
            String step = "conversation.steps." + i + ".";
            boolean fromA = s(step + "from").equals("A");
            byte[] payload = b(step + "payload");
            if (op.equals("send")) {
                DmSession s = fromA ? sa : sb;
                byte[][] hc = s.encrypt(p, payload);
                byte[] body = s.prekey != null
                        ? DmEnvelope.prekey(a.signPub(p), a.dhPub(p), s.prekey.ekPub, s.prekey.spkId, s.prekey.opkId, hc[0], hc[1])
                        : DmEnvelope.message(hc[0], hc[1]);
                eq("body " + i, b(step + "body"), body);
                byte[] frank = unb64(payloadField(payload, "frank"));
                eq("commitment " + i, b(step + "commitment"), DmCrypto.hmac(frank, payload));
                // Saving and loading a session mid-conversation changes nothing.
                if (fromA) sa = DmSession.deserialize(sa.serialize());
                else sb = DmSession.deserialize(sb.serialize());
            } else {
                DmEnvelope env = DmEnvelope.parse(b(step + "body"));
                DmSession[] next = new DmSession[1];
                byte[] got;
                if (fromA) {
                    if (env.type == DmEnvelope.TYPE_PREKEY && (sb == null || !Arrays.equals(sb.base, env.ekPub))) {
                        yes("prekey fields", env.spkId == 7 && env.opkId == 3 && Arrays.equals(env.signPub, a.signPub(p)));
                        DmProtocol.Agreement r = DmProtocol.responder(p, bb, b("identities.B.spk.priv"),
                                b("identities.B.opk.priv"), a.deviceId, env.signPub, env.dhPub, env.ekPub);
                        sb = DmSession.responder(r, b("identities.B.spk.priv"), env.ekPub);
                    }
                    got = sb.decrypt(p, env.header, env.ciphertext, kb, next);
                    sb = next[0];
                } else {
                    got = sa.decrypt(p, env.header, env.ciphertext, ka, next);
                    sa = next[0];
                }
                eq("decrypt " + i, payload, got);
                plain.add(new String(got, java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        // A tampered or replayed message fails and leaves the session as it was.
        DmEnvelope last = DmEnvelope.parse(b("conversation.steps.5.body"));
        byte[] before = sa.serialize();
        try {
            sa.decrypt(p, last.header, last.ciphertext, ka, new DmSession[1]);
            throw new AssertionError("replay decrypted");
        } catch (GeneralSecurityException expected) {
            checks++;
        }
        eq("session unchanged after a failure", before, sa.serialize());
        yes("unicode survived", plain.get(plain.size() - 2).contains("😀"));
    }

    /** Tiny lookup of a top-level string field in the payload JSON (test only). */
    private static String payloadField(byte[] payload, String name) {
        String json = new String(payload, java.nio.charset.StandardCharsets.UTF_8);
        String key = "\"" + name + "\":\"";
        int i = json.indexOf(key) + key.length();
        return json.substring(i, json.indexOf('"', i));
    }

    private void codes() {
        List<byte[]> ka = new ArrayList<>(), kb = new ArrayList<>();
        for (int i = 0; i < Integer.parseInt(s("codes.keysA.size")); i++) ka.add(b("codes.keysA." + i));
        for (int i = 0; i < Integer.parseInt(s("codes.keysB.size")); i++) kb.add(b("codes.keysB." + i));
        eq("safety code", s("codes.safety"), DmProtocol.safetyCode(s("codes.aliasA"), ka, s("codes.aliasB"), kb));
        eq("safety code (other side)", s("codes.safety"), DmProtocol.safetyCode(s("codes.aliasB"), kb, s("codes.aliasA"), ka));
        eq("approve code", s("codes.approve"), DmProtocol.approveCode(b("identities.B.signPub")));
    }

    public static void main(String[] args) throws Exception {
        try (InputStream in = new java.io.FileInputStream(args[0])) {
            System.out.println("DM vectors: " + new DmVectors(in, new JdkPrimitives()).run() + " checks passed");
        }
    }
}
