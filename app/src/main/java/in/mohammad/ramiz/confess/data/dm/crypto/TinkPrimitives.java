package in.mohammad.ramiz.confess.data.dm.crypto;

import com.google.crypto.tink.subtle.Ed25519Sign;
import com.google.crypto.tink.subtle.Ed25519Verify;
import com.google.crypto.tink.subtle.X25519;

import java.security.GeneralSecurityException;

/** DmPrimitives on Google Tink (com.google.crypto.tink:tink-android) — what the app uses. */
public final class TinkPrimitives implements DmPrimitives {

    public static final TinkPrimitives INSTANCE = new TinkPrimitives();

    private TinkPrimitives() { }

    @Override public byte[] x25519NewPrivate() {
        return X25519.generatePrivateKey();
    }

    @Override public byte[] x25519Public(byte[] privateKey) throws GeneralSecurityException {
        return X25519.publicFromPrivate(privateKey);
    }

    @Override public byte[] x25519(byte[] privateKey, byte[] peerPublic) throws GeneralSecurityException {
        byte[] s = X25519.computeSharedSecret(privateKey, peerPublic);
        int any = 0;
        for (byte b : s) any |= b;
        if (any == 0) throw new GeneralSecurityException("low-order public key");
        return s;
    }

    @Override public byte[] ed25519NewSeed() throws GeneralSecurityException {
        return Ed25519Sign.KeyPair.newKeyPair().getPrivateKey();
    }

    @Override public byte[] ed25519Public(byte[] seed) throws GeneralSecurityException {
        return Ed25519Sign.KeyPair.newKeyPairFromSeed(seed).getPublicKey();
    }

    @Override public byte[] ed25519Sign(byte[] seed, byte[] data) throws GeneralSecurityException {
        return new Ed25519Sign(seed).sign(data);
    }

    @Override public boolean ed25519Verify(byte[] publicKey, byte[] signature, byte[] data) {
        try {
            new Ed25519Verify(publicKey).verify(signature, data);
            return true;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }
}
