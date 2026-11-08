package in.mohammad.ramiz.confess.data.dm.crypto;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.EdECPublicKey;
import java.security.interfaces.XECPublicKey;
import java.security.spec.EdECPoint;
import java.security.spec.EdECPrivateKeySpec;
import java.security.spec.EdECPublicKeySpec;
import java.security.spec.NamedParameterSpec;
import java.security.spec.XECPrivateKeySpec;
import java.security.spec.XECPublicKeySpec;

import javax.crypto.KeyAgreement;

/**
 * DmPrimitives on the JDK's own X25519 / Ed25519 (Java 15+), for JVM unit tests only — the
 * phone uses {@link TinkPrimitives}. Public keys are derived by feeding the private bytes to the
 * key generator as its "randomness" (that is exactly how the JDK makes a private key).
 */
public final class JdkPrimitives implements DmPrimitives {

    private static SecureRandom fixed(byte[] value) {
        return new SecureRandom() {
            @Override public void nextBytes(byte[] bytes) {
                System.arraycopy(value, 0, bytes, 0, bytes.length);
            }
        };
    }

    private static byte[] le(BigInteger v) {
        byte[] be = v.toByteArray();
        byte[] out = new byte[32];
        for (int i = 0; i < 32 && i < be.length; i++) out[i] = be[be.length - 1 - i];
        return out;
    }

    private static BigInteger fromLe(byte[] b) {
        byte[] be = new byte[33];
        for (int i = 0; i < 32; i++) be[32 - i] = b[i];
        return new BigInteger(be);
    }

    @Override public byte[] x25519NewPrivate() {
        return DmCrypto.random(32);
    }

    @Override public byte[] x25519Public(byte[] priv) throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("X25519");
        g.initialize(NamedParameterSpec.X25519, fixed(priv));
        KeyPair kp = g.generateKeyPair();
        return le(((XECPublicKey) kp.getPublic()).getU());
    }

    @Override public byte[] x25519(byte[] priv, byte[] peer) throws GeneralSecurityException {
        KeyFactory kf = KeyFactory.getInstance("X25519");
        PrivateKey k = kf.generatePrivate(new XECPrivateKeySpec(NamedParameterSpec.X25519, priv));
        byte[] u = peer.clone();
        u[31] &= 0x7f;
        PublicKey pk = kf.generatePublic(new XECPublicKeySpec(NamedParameterSpec.X25519, fromLe(u)));
        KeyAgreement ka = KeyAgreement.getInstance("X25519");
        ka.init(k);
        ka.doPhase(pk, true);
        return ka.generateSecret();
    }

    @Override public byte[] ed25519NewSeed() {
        return DmCrypto.random(32);
    }

    @Override public byte[] ed25519Public(byte[] seed) throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("Ed25519");
        g.initialize(NamedParameterSpec.ED25519, fixed(seed));
        EdECPoint pt = ((EdECPublicKey) g.generateKeyPair().getPublic()).getPoint();
        byte[] out = le(pt.getY());
        if (pt.isXOdd()) out[31] |= (byte) 0x80;
        return out;
    }

    @Override public byte[] ed25519Sign(byte[] seed, byte[] data) throws GeneralSecurityException {
        KeyFactory kf = KeyFactory.getInstance("Ed25519");
        PrivateKey k = kf.generatePrivate(new EdECPrivateKeySpec(NamedParameterSpec.ED25519, seed));
        Signature s = Signature.getInstance("Ed25519");
        s.initSign(k);
        s.update(data);
        return s.sign();
    }

    @Override public boolean ed25519Verify(byte[] pub, byte[] sig, byte[] data) {
        try {
            byte[] y = pub.clone();
            boolean xOdd = (y[31] & 0x80) != 0;
            y[31] &= 0x7f;
            KeyFactory kf = KeyFactory.getInstance("Ed25519");
            PublicKey k = kf.generatePublic(new EdECPublicKeySpec(NamedParameterSpec.ED25519,
                    new EdECPoint(xOdd, fromLe(y))));
            Signature s = Signature.getInstance("Ed25519");
            s.initVerify(k);
            s.update(data);
            return s.verify(sig);
        } catch (Exception e) {
            return false;
        }
    }
}
