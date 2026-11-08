# Confess DM protocol v1

End-to-end encryption for Confess direct messages. **reference.py** is the executable spec;
**vectors.json** (and the same data flattened in **vectors.properties**) holds the answers every
implementation must reproduce byte for byte:

| Implementation | Where | Checked by |
|---|---|---|
| Python reference | `dm-protocol/reference.py` | `python3 reference.py check vectors.json` |
| Android (Java) | `app/src/main/java/…/data/dm/crypto/` | `./gradlew test` → `DmProtocolTest` (66 checks) |
| Web app (TypeScript) | to do (D4) | must load `vectors.json` the same way |

`e2e_server.py` runs three devices through a real server (local uvicorn) with this protocol.

The design is Signal's X3DH + Double Ratchet, with Confess's own labels, separate Ed25519 / X25519
identity keys (no XEdDSA) and one session per pair of devices. Primitives: X25519, Ed25519,
HKDF-SHA256, HMAC-SHA256, AES-256-GCM, SHA-256/512. All integers are big-endian.

## Keys per device
- Identity: an Ed25519 key pair (signing) and an X25519 key pair (key agreement).
- Signed prekey (X25519) with id; signature = Ed25519(identity, `"confess-dm/spk/v1" ‖ id (4) ‖ public (32)`).
  A new one every 7 days; the last 3 private halves are kept.
- One-time prekeys (X25519) with ids, 100 at a time. A device tops them up below 30. Each is used once.
- A second device of an account is **approved** by an existing one:
  Ed25519(approver identity, `"confess-dm/approve/v1" ‖ new device id (16 raw bytes) ‖ its Ed25519 public ‖ its X25519 public`).
  Contacts trust a new device quietly only when this signature is from a device they already knew.

## X3DH (initiator I → responder device R)
```
DH1 = X25519(IK_I, SPK_R)   DH2 = X25519(EK_I, IK_R)   DH3 = X25519(EK_I, SPK_R)   DH4 = X25519(EK_I, OPK_R)  (if one was handed out)
SK  = HKDF(salt = 32×0x00, ikm = 32×0xFF ‖ DH1 ‖ DH2 ‖ DH3 [‖ DH4], info = "confess-dm/x3dh/v1", 32)
AD  = "confess-dm/ad/v1" ‖ devI (16) ‖ IKsign_I ‖ IKdh_I ‖ devR (16) ‖ IKsign_R ‖ IKdh_R
```
The initiator verifies the signed prekey's signature (and that the bundle's identity keys match the
device list) before using a bundle.

## Double Ratchet
```
KDF_RK(rk, dh)  = HKDF(salt = rk, ikm = dh, info = "confess-dm/root/v1", 64) → (rk', ck)
KDF_CK(ck)      = (HMAC(ck, 0x02) → ck',  HMAC(ck, 0x01) → mk)
message key     = HKDF(salt = 32×0x00, ikm = mk, info = "confess-dm/msg/v1", 44) → AES key (32) ‖ nonce (12)
header          = ratchet public (32) ‖ PN (4) ‖ N (4)
ciphertext      = AES-256-GCM(key, nonce, pad(payload), aad = AD ‖ header)
```
- Initiator start: DHs = new key, DHr = SPK_R, (RK, CKs) = KDF_RK(SK, DH(DHs, SPK_R)).
- Responder start: DHs = its signed prekey pair, RK = SK.
- Up to 1000 skipped keys per chain, 2000 stored in all.
- Decrypting works on a copy of the session, which is kept only when the message authenticates.

**Padding**: `payload ‖ 0x80 ‖ zeros` up to 256, 1024, 4096 bytes, or the next multiple of 4096.

## Envelope body (one per device)
```
prekey message   0x01 0x01 ‖ IKsign_I (32) ‖ IKdh_I (32) ‖ EK_I (32) ‖ SPK id (4) ‖ OPK id (4; 0xFFFFFFFF = none) ‖ header (40) ‖ ciphertext
message          0x01 0x02 ‖ header (40) ‖ ciphertext
```
- The initiator keeps sending the prekey form until the responder's first message decrypts.
- The responder reuses a session whose EK matches; otherwise it builds a new one. It checks that the
  embedded identity keys are the sender device's registered keys.
- Up to 3 sessions are kept per peer. The newest is used to send; a session that decrypts moves to the
  front. This settles the case where both people start a session at the same moment.

## Payload (inside the encryption, UTF-8 JSON)
```
{ "v":1, "id":<uuid>, "sentAt":<ms>, "ttl":<seconds, 0 = off>, "kind":…, …, "frank":<32 random bytes, base64> }
kinds: text {text} · gif {gif:{id,w,h}} · (text|gif)+{target, quote} = reply · reaction {target, emoji (key, "" = removed)}
       unsend {target} · delivered {ids} · read {ids} · timer {timer}
```
- GIF links are rebuilt from the GIPHY id on the receiving side, never taken from the message.
- Receipts, unsend and timer notices are sent with `silent: true` (no push).

**Franking**: commitment = HMAC-SHA256(frank, exact payload bytes), sent outside the encryption. The
server's tag on delivery binds (commitment, chat, sender, time). A report reveals the payload, the
commitment and the tag.

## Codes people compare
- Safety code (60 digits) = two halves, ordered by alias (lower case).
  - Half = `SHA-512("confess-dm/safety/v1" ‖ alias.lower() ‖ sorted sign keys)`, then 1024 rounds of `SHA-512(h ‖ sorted sign keys)`.
  - The first 30 bytes become 6 groups of 5 digits (each 5-byte big-endian number mod 100000).
- Approval code (6 digits) = `SHA-256("confess-dm/approve-code/v1" ‖ new device's Ed25519 public)`, first 4 bytes mod 1 000 000.
