package in.mohammad.ramiz.confess.data.dm.crypto;

import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * The bytes of one device's envelope (what POST /dm/messages carries as {@code body}).
 *
 *   prekey message  0x01 0x01 ‖ sender Ed25519 (32) ‖ sender X25519 (32) ‖ ephemeral (32)
 *                   ‖ signed prekey id (4) ‖ one-time prekey id (4, 0xFFFFFFFF = none) ‖ header (40) ‖ ciphertext
 *   message         0x01 0x02 ‖ header (40) ‖ ciphertext
 *
 * The envelope {@code kind} the server sees is the type byte (1 / 2); it means nothing to it.
 */
public final class DmEnvelope {

    public static final int VERSION = 1;
    public static final int TYPE_PREKEY = 1, TYPE_MESSAGE = 2;
    public static final long NO_OPK = 0xFFFFFFFFL;

    public final int type;
    public byte[] signPub, dhPub, ekPub;
    public long spkId, opkId = -1;
    public final byte[] header, ciphertext;

    private DmEnvelope(int type, byte[] header, byte[] ciphertext) {
        this.type = type;
        this.header = header;
        this.ciphertext = ciphertext;
    }

    public static byte[] prekey(byte[] signPub, byte[] dhPub, byte[] ekPub, long spkId, long opkId,
                                byte[] header, byte[] ct) {
        return DmCrypto.concat(new byte[]{VERSION, TYPE_PREKEY}, signPub, dhPub, ekPub, DmCrypto.u32(spkId),
                DmCrypto.u32(opkId < 0 ? NO_OPK : opkId), header, ct);
    }

    public static byte[] message(byte[] header, byte[] ct) {
        return DmCrypto.concat(new byte[]{VERSION, TYPE_MESSAGE}, header, ct);
    }

    public static DmEnvelope parse(byte[] b) throws GeneralSecurityException {
        if (b.length < 2 || b[0] != VERSION) throw new GeneralSecurityException("unknown envelope version");
        if (b[1] == TYPE_PREKEY) {
            if (b.length < 2 + 96 + 8 + 40 + 16) throw new GeneralSecurityException("short prekey message");
            DmEnvelope e = new DmEnvelope(TYPE_PREKEY, Arrays.copyOfRange(b, 106, 146), Arrays.copyOfRange(b, 146, b.length));
            e.signPub = Arrays.copyOfRange(b, 2, 34);
            e.dhPub = Arrays.copyOfRange(b, 34, 66);
            e.ekPub = Arrays.copyOfRange(b, 66, 98);
            e.spkId = DmCrypto.readU32(b, 98);
            long opk = DmCrypto.readU32(b, 102);
            e.opkId = opk == NO_OPK ? -1 : opk;
            return e;
        }
        if (b[1] == TYPE_MESSAGE) {
            if (b.length < 2 + 40 + 16) throw new GeneralSecurityException("short message");
            return new DmEnvelope(TYPE_MESSAGE, Arrays.copyOfRange(b, 2, 42), Arrays.copyOfRange(b, 42, b.length));
        }
        throw new GeneralSecurityException("unknown envelope type");
    }
}
