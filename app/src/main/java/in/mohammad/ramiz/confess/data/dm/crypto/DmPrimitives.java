package in.mohammad.ramiz.confess.data.dm.crypto;

import java.security.GeneralSecurityException;

/**
 * The two curve operations the DM protocol needs, behind one small interface so the protocol
 * code is plain Java: on the phone {@link TinkPrimitives} (Google Tink), in JVM unit tests the
 * JDK's own X25519 / Ed25519. Everything else (HKDF, HMAC, AES-GCM, SHA) is standard javax.crypto.
 *
 * Keys are raw 32-byte values: X25519 private scalars / public u-coordinates (RFC 7748) and
 * Ed25519 private seeds / public keys (RFC 8032).
 */
public interface DmPrimitives {

    /** A new random X25519 private key. */
    byte[] x25519NewPrivate() throws GeneralSecurityException;

    byte[] x25519Public(byte[] privateKey) throws GeneralSecurityException;

    /** The shared secret. Throws for an all-zero result (a low-order public key). */
    byte[] x25519(byte[] privateKey, byte[] peerPublic) throws GeneralSecurityException;

    /** A new random Ed25519 private seed. */
    byte[] ed25519NewSeed() throws GeneralSecurityException;

    byte[] ed25519Public(byte[] seed) throws GeneralSecurityException;

    byte[] ed25519Sign(byte[] seed, byte[] data) throws GeneralSecurityException;

    boolean ed25519Verify(byte[] publicKey, byte[] signature, byte[] data);
}
