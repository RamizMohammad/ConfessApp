package in.mohammad.ramiz.confess.data.dm.crypto;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.InputStream;

/**
 * The Java DM protocol must match dm-protocol/reference.py byte for byte (dm-vectors.properties is
 * `python3 reference.py properties`). Runs on the JVM with the JDK's X25519 / Ed25519; the phone
 * uses Tink for the same two curves.
 */
public class DmProtocolTest {

    @Test
    public void matchesReferenceVectors() throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("dm-vectors.properties")) {
            assertNotNull("dm-vectors.properties missing", in);
            int checks = new DmVectors(in, new JdkPrimitives()).run();
            assertTrue("ran " + checks + " checks", checks >= 60);
        }
    }

    @Test
    public void sessionSurvivesSaveAndLoadAndRejectsTampering() throws Exception {
        DmPrimitives p = new JdkPrimitives();
        DmIdentity a = new DmIdentity("11111111-1111-4111-8111-111111111111", p.ed25519NewSeed(), p.x25519NewPrivate());
        DmIdentity b = new DmIdentity("22222222-2222-4222-8222-222222222222", p.ed25519NewSeed(), p.x25519NewPrivate());
        byte[] spk = p.x25519NewPrivate(), ek = p.x25519NewPrivate();
        DmProtocol.Agreement ia = DmProtocol.initiator(p, a, ek, b.deviceId, b.signPub(p), b.dhPub(p), p.x25519Public(spk), null);
        DmSession sa = DmSession.initiator(p, ia, p.x25519Public(spk), p.x25519NewPrivate(),
                new DmSession.Prekey(p.x25519Public(ek), 1, -1));
        byte[][] m = sa.encrypt(p, "hi".getBytes("UTF-8"));
        DmProtocol.Agreement rb = DmProtocol.responder(p, b, spk, null, a.deviceId, a.signPub(p), a.dhPub(p), p.x25519Public(ek));
        DmSession sb = DmSession.deserialize(DmSession.responder(rb, spk, p.x25519Public(ek)).serialize());
        DmSession[] next = new DmSession[1];
        byte[] tampered = m[1].clone();
        tampered[0] ^= 1;
        try {
            sb.decrypt(p, m[0], tampered, p::x25519NewPrivate, next);
            throw new AssertionError("tampered message decrypted");
        } catch (java.security.GeneralSecurityException expected) {
            // the session is untouched
        }
        assertTrue(new String(sb.decrypt(p, m[0], m[1], p::x25519NewPrivate, next), "UTF-8").equals("hi"));
        assertTrue(next[0].canSend());
    }
}
