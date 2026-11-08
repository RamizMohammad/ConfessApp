package in.mohammad.ramiz.confess.core;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.spec.ECGenParameterSpec;

/**
 * The master device's key (Settings → Devices). An EC P-256 key in the Android Keystore that only
 * signs right after a strong biometric (per use, no grace period), and dies if fingerprints / face
 * are re-enrolled. The server keeps the public half and accepts master actions only when signed by
 * it (or with the password), so a stolen access token can't sign the owner's devices out.
 *
 * <p>Signed text (server: app/services/master_service.py):
 * {@code "confess-master/v1\n<action>\n<sessionId>\n<target>\n<nonce>"}.
 */
public final class MasterKey {

    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "confess_master_v1";

    private MasterKey() { }

    private static KeyStore store() throws Exception {
        KeyStore ks = KeyStore.getInstance(STORE);
        ks.load(null);
        return ks;
    }

    public static boolean exists() {
        try {
            return store().containsAlias(ALIAS);
        } catch (Exception e) {
            return false;
        }
    }

    public static void delete() {
        try {
            store().deleteEntry(ALIAS);
        } catch (Exception ignored) {
        }
    }

    /** A fresh key (the old one, if any, is replaced). Returns its public half. */
    @NonNull
    public static PublicKey create() throws Exception {
        delete();
        KeyPairGenerator g = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE);
        g.initialize(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build());
        return g.generateKeyPair().getPublic();
    }

    @Nullable
    public static PublicKey publicKey() {
        try {
            Certificate c = store().getCertificate(ALIAS);
            return c != null ? c.getPublicKey() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** base64 SPKI — what the server stores. */
    @NonNull
    public static String encode(@NonNull PublicKey key) {
        return Base64.encodeToString(key.getEncoded(), Base64.NO_WRAP);
    }

    /** SHA-256 hex of the SPKI: the "target" a claim / re-key signs. */
    @NonNull
    public static String keyId(@NonNull PublicKey key) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
            StringBuilder sb = new StringBuilder(h.length * 2);
            for (byte x : h) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * A Signature ready to hand to BiometricPrompt as a CryptoObject. Null when there's no key or it
     * was invalidated (new fingerprint enrolled) — then it's deleted and the password is the way in.
     */
    @Nullable
    public static Signature signer() {
        try {
            PrivateKey k = (PrivateKey) store().getKey(ALIAS, null);
            if (k == null) return null;
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(k);
            return s;
        } catch (KeyPermanentlyInvalidatedException e) {
            delete();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    @NonNull
    public static byte[] message(@NonNull String action, @NonNull String sid, @Nullable String target,
                                 @NonNull String nonce) {
        String t = target == null || target.isEmpty() ? "-" : target;
        return ("confess-master/v1\n" + action + "\n" + sid + "\n" + t + "\n" + nonce)
                .getBytes(StandardCharsets.UTF_8);
    }

    /** Signs with an authenticated Signature (from the BiometricPrompt result). base64 DER. */
    @NonNull
    public static String sign(@NonNull Signature authed, @NonNull byte[] msg) throws Exception {
        authed.update(msg);
        return Base64.encodeToString(authed.sign(), Base64.NO_WRAP);
    }
}
