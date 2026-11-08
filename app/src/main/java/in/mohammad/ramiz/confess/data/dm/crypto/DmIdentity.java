package in.mohammad.ramiz.confess.data.dm.crypto;

import java.security.GeneralSecurityException;

/** This device's long-term keys: Ed25519 (signing) + X25519 (key agreement), and its server id. */
public final class DmIdentity {

    public final String deviceId;
    public final byte[] signSeed;
    public final byte[] dhPriv;
    private byte[] signPub, dhPub;

    public DmIdentity(String deviceId, byte[] signSeed, byte[] dhPriv) {
        this.deviceId = deviceId;
        this.signSeed = signSeed;
        this.dhPriv = dhPriv;
    }

    public byte[] signPub(DmPrimitives p) throws GeneralSecurityException {
        if (signPub == null) signPub = p.ed25519Public(signSeed);
        return signPub;
    }

    public byte[] dhPub(DmPrimitives p) throws GeneralSecurityException {
        if (dhPub == null) dhPub = p.x25519Public(dhPriv);
        return dhPub;
    }
}
