"""
Confess DM protocol v1 — reference implementation (Python, `cryptography`).

This file is the executable form of PROTOCOL.md. The Android (Java) and web (TypeScript) apps
must produce byte-identical results for vectors.json, which this file generates:

    python3 reference.py vectors > vectors.json     # regenerate (deterministic)
    python3 reference.py check vectors.json         # verify a vectors file

Nothing here talks to the network; the server never runs this code.
"""
from __future__ import annotations

import base64
import hashlib
import hmac
import json
import struct
import sys
import uuid
from dataclasses import dataclass, field
from typing import Callable, Optional

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey, Ed25519PublicKey
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey, X25519PublicKey
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.hazmat.primitives.serialization import Encoding, NoEncryption, PrivateFormat, PublicFormat

VERSION = 1
INFO_X3DH = b"confess-dm/x3dh/v1"
INFO_ROOT = b"confess-dm/root/v1"
INFO_MSG = b"confess-dm/msg/v1"
AD_LABEL = b"confess-dm/ad/v1"
SPK_LABEL = b"confess-dm/spk/v1"
APPROVE_LABEL = b"confess-dm/approve/v1"
SAFETY_LABEL = b"confess-dm/safety/v1"
APPROVE_CODE_LABEL = b"confess-dm/approve-code/v1"
NO_OPK = 0xFFFFFFFF
MAX_SKIP = 1000
TYPE_PREKEY, TYPE_MESSAGE = 1, 2


# ── Primitives ────────────────────────────────────────────────────────────────

def hkdf(salt: bytes, ikm: bytes, info: bytes, n: int) -> bytes:
    return HKDF(algorithm=hashes.SHA256(), length=n, salt=salt, info=info).derive(ikm)


def hmac256(key: bytes, data: bytes) -> bytes:
    return hmac.new(key, data, hashlib.sha256).digest()


def x_pub(priv: bytes) -> bytes:
    return X25519PrivateKey.from_private_bytes(priv).public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)


def x_dh(priv: bytes, pub: bytes) -> bytes:
    return X25519PrivateKey.from_private_bytes(priv).exchange(X25519PublicKey.from_public_bytes(pub))


def ed_pub(seed: bytes) -> bytes:
    return Ed25519PrivateKey.from_private_bytes(seed).public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)


def ed_sign(seed: bytes, data: bytes) -> bytes:
    return Ed25519PrivateKey.from_private_bytes(seed).sign(data)


def ed_ok(pub: bytes, sig: bytes, data: bytes) -> bool:
    try:
        Ed25519PublicKey.from_public_bytes(pub).verify(sig, data)
        return True
    except Exception:
        return False


def b64(b: bytes) -> str:
    return base64.b64encode(b).decode()


def unb64(s: str) -> bytes:
    return base64.b64decode(s)


# ── Signed bytes (the server checks these too) ─────────────────────────────────

def spk_message(key_id: int, pub: bytes) -> bytes:
    return SPK_LABEL + struct.pack(">I", key_id) + pub


def approval_message(device_id: str, sign_pub: bytes, dh_pub: bytes) -> bytes:
    return APPROVE_LABEL + uuid.UUID(device_id).bytes + sign_pub + dh_pub


# ── Padding ───────────────────────────────────────────────────────────────────

def pad(m: bytes) -> bytes:
    need = len(m) + 1
    size = next((s for s in (256, 1024, 4096) if need <= s), ((need + 4095) // 4096) * 4096)
    return m + b"\x80" + b"\x00" * (size - need)


def unpad(p: bytes) -> bytes:
    i = len(p) - 1
    while i >= 0 and p[i] == 0:
        i -= 1
    if i < 0 or p[i] != 0x80:
        raise ValueError("bad padding")
    return p[:i]


# ── Identities and bundles ────────────────────────────────────────────────────

@dataclass
class Identity:
    device_id: str
    sign_seed: bytes          # Ed25519 private seed (32)
    dh_priv: bytes            # X25519 private (32)

    @property
    def sign_pub(self) -> bytes:
        return ed_pub(self.sign_seed)

    @property
    def dh_pub(self) -> bytes:
        return x_pub(self.dh_priv)


def associated_data(init_dev: str, init_sign: bytes, init_dh: bytes,
                    resp_dev: str, resp_sign: bytes, resp_dh: bytes) -> bytes:
    return (AD_LABEL + uuid.UUID(init_dev).bytes + init_sign + init_dh
            + uuid.UUID(resp_dev).bytes + resp_sign + resp_dh)


def x3dh_initiator(me: Identity, ek_priv: bytes, peer_dev: str, peer_sign: bytes, peer_dh: bytes,
                   spk_pub: bytes, opk_pub: Optional[bytes]) -> tuple[bytes, bytes]:
    ikm = b"\xff" * 32 + x_dh(me.dh_priv, spk_pub) + x_dh(ek_priv, peer_dh) + x_dh(ek_priv, spk_pub)
    if opk_pub is not None:
        ikm += x_dh(ek_priv, opk_pub)
    sk = hkdf(b"\x00" * 32, ikm, INFO_X3DH, 32)
    ad = associated_data(me.device_id, me.sign_pub, me.dh_pub, peer_dev, peer_sign, peer_dh)
    return sk, ad


def x3dh_responder(me: Identity, spk_priv: bytes, opk_priv: Optional[bytes], peer_dev: str, peer_sign: bytes,
                   peer_dh: bytes, ek_pub: bytes) -> tuple[bytes, bytes]:
    ikm = b"\xff" * 32 + x_dh(spk_priv, peer_dh) + x_dh(me.dh_priv, ek_pub) + x_dh(spk_priv, ek_pub)
    if opk_priv is not None:
        ikm += x_dh(opk_priv, ek_pub)
    sk = hkdf(b"\x00" * 32, ikm, INFO_X3DH, 32)
    ad = associated_data(peer_dev, peer_sign, peer_dh, me.device_id, me.sign_pub, me.dh_pub)
    return sk, ad


# ── Double Ratchet ────────────────────────────────────────────────────────────

def kdf_rk(rk: bytes, dh: bytes) -> tuple[bytes, bytes]:
    out = hkdf(rk, dh, INFO_ROOT, 64)
    return out[:32], out[32:]


def kdf_ck(ck: bytes) -> tuple[bytes, bytes]:
    return hmac256(ck, b"\x02"), hmac256(ck, b"\x01")       # (next chain key, message key)


def message_key_material(mk: bytes) -> tuple[bytes, bytes]:
    k = hkdf(b"\x00" * 32, mk, INFO_MSG, 44)
    return k[:32], k[32:]


def header(dh_pub: bytes, pn: int, n: int) -> bytes:
    return dh_pub + struct.pack(">II", pn, n)


@dataclass
class Session:
    ad: bytes
    rk: bytes
    dhs_priv: bytes
    dhr: Optional[bytes]
    cks: Optional[bytes]
    ckr: Optional[bytes]
    ns: int = 0
    nr: int = 0
    pn: int = 0
    skipped: dict = field(default_factory=dict)      # (dh_pub, n) → mk
    # Initiator only, until the first reply decrypts: resend the X3DH fields with every message.
    prekey: Optional[dict] = None
    base: Optional[bytes] = None                     # the initiator's ephemeral key (EK)

    def copy(self) -> "Session":
        s = Session(**{k: getattr(self, k) for k in self.__dataclass_fields__})
        s.skipped = dict(self.skipped)
        s.prekey = dict(self.prekey) if self.prekey else None
        return s


def init_initiator(sk: bytes, ad: bytes, spk_pub: bytes, dhs_priv: bytes) -> Session:
    rk, cks = kdf_rk(sk, x_dh(dhs_priv, spk_pub))
    return Session(ad=ad, rk=rk, dhs_priv=dhs_priv, dhr=spk_pub, cks=cks, ckr=None)


def init_responder(sk: bytes, ad: bytes, spk_priv: bytes) -> Session:
    return Session(ad=ad, rk=sk, dhs_priv=spk_priv, dhr=None, cks=None, ckr=None)


def ratchet_encrypt(s: Session, plaintext: bytes) -> tuple[bytes, bytes]:
    s.cks, mk = kdf_ck(s.cks)
    h = header(x_pub(s.dhs_priv), s.pn, s.ns)
    s.ns += 1
    key, nonce = message_key_material(mk)
    return h, AESGCM(key).encrypt(nonce, pad(plaintext), s.ad + h)


def _skip(s: Session, until: int) -> None:
    if s.ckr is None:
        return
    if until - s.nr > MAX_SKIP:
        raise ValueError("too many skipped messages")
    while s.nr < until:
        s.ckr, mk = kdf_ck(s.ckr)
        s.skipped[(s.dhr, s.nr)] = mk
        s.nr += 1
    while len(s.skipped) > 2000:
        s.skipped.pop(next(iter(s.skipped)))


def ratchet_decrypt(s: Session, h: bytes, ct: bytes, next_dh: Callable[[], bytes]) -> bytes:
    """Decrypts into `s` (callers pass a copy and keep it only on success)."""
    dh, pn, n = h[:32], *struct.unpack(">II", h[32:40])
    mk = s.skipped.pop((dh, n), None)
    if mk is None:
        if dh != s.dhr:
            _skip(s, pn)
            s.pn, s.ns, s.nr, s.dhr = s.ns, 0, 0, dh
            s.rk, s.ckr = kdf_rk(s.rk, x_dh(s.dhs_priv, s.dhr))
            s.dhs_priv = next_dh()
            s.rk, s.cks = kdf_rk(s.rk, x_dh(s.dhs_priv, s.dhr))
        _skip(s, n)
        s.ckr, mk = kdf_ck(s.ckr)
        s.nr += 1
    key, nonce = message_key_material(mk)
    return unpad(AESGCM(key).decrypt(nonce, ct, s.ad + h))


# ── Envelope bodies ───────────────────────────────────────────────────────────

def body_prekey(sign_pub: bytes, dh_pub: bytes, ek_pub: bytes, spk_id: int, opk_id: Optional[int],
                h: bytes, ct: bytes) -> bytes:
    return (bytes([VERSION, TYPE_PREKEY]) + sign_pub + dh_pub + ek_pub
            + struct.pack(">II", spk_id, NO_OPK if opk_id is None else opk_id) + h + ct)


def body_message(h: bytes, ct: bytes) -> bytes:
    return bytes([VERSION, TYPE_MESSAGE]) + h + ct


def parse_body(b: bytes) -> dict:
    if len(b) < 2 or b[0] != VERSION:
        raise ValueError("unknown version")
    if b[1] == TYPE_PREKEY:
        if len(b) < 2 + 96 + 8 + 40 + 16:
            raise ValueError("short prekey message")
        spk_id, opk_id = struct.unpack(">II", b[98:106])
        return {"type": TYPE_PREKEY, "sign": b[2:34], "dh": b[34:66], "ek": b[66:98], "spk": spk_id,
                "opk": None if opk_id == NO_OPK else opk_id, "header": b[106:146], "ct": b[146:]}
    if b[1] == TYPE_MESSAGE:
        if len(b) < 2 + 40 + 16:
            raise ValueError("short message")
        return {"type": TYPE_MESSAGE, "header": b[2:42], "ct": b[42:]}
    raise ValueError("unknown type")


# ── Payload + franking ────────────────────────────────────────────────────────

def payload_bytes(obj: dict) -> bytes:
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False).encode()


def commitment(frank: bytes, payload: bytes) -> bytes:
    return hmac256(frank, payload)


# ── Codes people compare ──────────────────────────────────────────────────────

def safety_half(alias: str, sign_keys: list[bytes]) -> str:
    data = b"".join(sorted(sign_keys))
    h = hashlib.sha512(SAFETY_LABEL + alias.lower().encode() + data).digest()
    for _ in range(1024):
        h = hashlib.sha512(h + data).digest()
    return "".join("%05d" % (int.from_bytes(h[i:i + 5], "big") % 100000) for i in range(0, 30, 5))


def safety_code(alias_a: str, keys_a: list[bytes], alias_b: str, keys_b: list[bytes]) -> str:
    halves = sorted([(alias_a.lower(), safety_half(alias_a, keys_a)), (alias_b.lower(), safety_half(alias_b, keys_b))])
    return halves[0][1] + halves[1][1]


def approve_code(sign_pub: bytes) -> str:
    d = hashlib.sha256(APPROVE_CODE_LABEL + sign_pub).digest()
    return "%06d" % (int.from_bytes(d[:4], "big") % 1_000_000)


# ── Vectors ───────────────────────────────────────────────────────────────────

def _key(tag: str) -> bytes:
    """Deterministic test key material (NOT how keys are made in the apps)."""
    return hashlib.sha256(b"confess-dm-vectors/" + tag.encode()).digest()


def vectors() -> dict:
    A = Identity("11111111-1111-4111-8111-111111111111", _key("A.sign"), _key("A.dh"))
    B = Identity("22222222-2222-4222-8222-222222222222", _key("B.sign"), _key("B.dh"))
    spk_priv, opk_priv, ek = _key("B.spk"), _key("B.opk"), _key("A.ek")
    spk_pub, opk_pub = x_pub(spk_priv), x_pub(opk_priv)
    spk_sig = ed_sign(B.sign_seed, spk_message(7, spk_pub))
    out: dict = {
        "about": "Confess DM protocol v1 test vectors (reference.py). All byte strings are standard base64.",
        "primitives": {
            "hkdf": {"salt": b64(b"salt"), "ikm": b64(b"input key"), "info": b64(b"info"),
                     "out64": b64(hkdf(b"salt", b"input key", b"info", 64))},
            "x25519": {"priv": b64(A.dh_priv), "pub": b64(A.dh_pub), "peer": b64(B.dh_pub),
                       "shared": b64(x_dh(A.dh_priv, B.dh_pub))},
            "ed25519": {"seed": b64(A.sign_seed), "pub": b64(A.sign_pub), "msg": b64(b"hello"),
                        "sig": b64(ed_sign(A.sign_seed, b"hello"))},
        },
        "padding": [{"len": n, "padded": len(pad(b"x" * n))} for n in (0, 1, 254, 255, 256, 1023, 1024, 4095, 4096, 9000)],
        "signed": {"spkMessage": b64(spk_message(7, spk_pub)), "spkSignature": b64(spk_sig),
                   "approvalMessage": b64(approval_message(B.device_id, B.sign_pub, B.dh_pub)),
                   "approvalSignature": b64(ed_sign(A.sign_seed, approval_message(B.device_id, B.sign_pub, B.dh_pub)))},
        "identities": {
            "A": {"deviceId": A.device_id, "signSeed": b64(A.sign_seed), "signPub": b64(A.sign_pub),
                  "dhPriv": b64(A.dh_priv), "dhPub": b64(A.dh_pub)},
            "B": {"deviceId": B.device_id, "signSeed": b64(B.sign_seed), "signPub": b64(B.sign_pub),
                  "dhPriv": b64(B.dh_priv), "dhPub": b64(B.dh_pub),
                  "spk": {"keyId": 7, "priv": b64(spk_priv), "pub": b64(spk_pub), "signature": b64(spk_sig)},
                  "opk": {"keyId": 3, "priv": b64(opk_priv), "pub": b64(opk_pub)}},
        },
    }

    # X3DH with and without a one-time prekey.
    sk, ad = x3dh_initiator(A, ek, B.device_id, B.sign_pub, B.dh_pub, spk_pub, opk_pub)
    sk2, ad2 = x3dh_responder(B, spk_priv, opk_priv, A.device_id, A.sign_pub, A.dh_pub, x_pub(ek))
    assert (sk, ad) == (sk2, ad2)
    sk_n, _ = x3dh_initiator(A, ek, B.device_id, B.sign_pub, B.dh_pub, spk_pub, None)
    out["x3dh"] = {"ekPriv": b64(ek), "ekPub": b64(x_pub(ek)), "sk": b64(sk), "skNoOpk": b64(sk_n), "ad": b64(ad)}

    # A conversation: deterministic ratchet keys, out-of-order delivery, replies.
    counter = {"A": 0, "B": 0}

    def next_key(who: str) -> Callable[[], bytes]:
        def f() -> bytes:
            counter[who] += 1
            return _key(f"{who}.ratchet.{counter[who]}")
        return f

    sa = init_initiator(sk, ad, spk_pub, next_key("A")())
    sb = init_responder(sk2, ad2, spk_priv)
    script = [("A", "hi B, this is the first one"), ("A", "second"), ("A", "third (arrives before second)"),
              ("B", "got them"), ("A", "great"), ("B", "x" * 600), ("B", "😀 unicode ✓")]
    # A timeline: ("send", i) encrypts message i, ("recv", i) delivers it. 2 overtakes 1, 6 overtakes 5.
    timeline = [("send", 0), ("send", 1), ("send", 2), ("recv", 0), ("recv", 2), ("recv", 1),
                ("send", 3), ("recv", 3), ("send", 4), ("recv", 4), ("send", 5), ("send", 6),
                ("recv", 6), ("recv", 5)]
    steps: dict = {}
    for op, i in timeline:
        who, text = script[i]
        if op == "send":
            s = sa if who == "A" else sb
            frank = _key(f"frank.{i}")
            p = payload_bytes({"v": 1, "id": str(uuid.UUID(bytes=_key(f"id.{i}")[:16], version=4)),
                               "sentAt": 1794000000000 + i, "ttl": 86400, "kind": "text", "text": text,
                               "frank": b64(frank)})
            h, ct = ratchet_encrypt(s, p)
            # A hasn't heard back yet for 0–2: those carry the X3DH fields.
            body = body_prekey(A.sign_pub, A.dh_pub, x_pub(ek), 7, 3, h, ct) if i < 3 else body_message(h, ct)
            steps[i] = {"from": who, "payload": b64(p), "commitment": b64(commitment(frank, p)), "body": b64(body)}
        else:
            recv = sb if who == "A" else sa
            parsed = parse_body(unb64(steps[i]["body"]))
            got = ratchet_decrypt(recv, parsed["header"], parsed["ct"], next_key("B" if who == "A" else "A"))
            assert got == unb64(steps[i]["payload"]), i
    out["conversation"] = {
        "ratchetKeys": "each side's Nth new ratchet key (N = 1, 2, …, in the order it needs one; A's first is "
                       "used to start the session) is sha256('confess-dm-vectors/' + '<A|B>.ratchet.N')",
        "timeline": [[op, i] for op, i in timeline],
        "steps": [steps[i] for i in range(len(script))]}

    sa_keys = [A.sign_pub]
    sb_keys = [B.sign_pub, ed_pub(_key("B2.sign"))]
    out["codes"] = {"aliasA": "ann", "aliasB": "Ben", "keysA": [b64(k) for k in sa_keys],
                    "keysB": [b64(k) for k in sb_keys],
                    "safety": safety_code("ann", sa_keys, "Ben", sb_keys), "approve": approve_code(B.sign_pub)}
    return out


def check(path: str) -> None:
    want = json.load(open(path))
    got = vectors()
    assert json.dumps(want, sort_keys=True) == json.dumps(got, sort_keys=True), "vectors differ"
    print("vectors ok")


def flatten(obj, prefix="", out=None) -> dict:
    """vectors.json as flat key=value lines (for test runners without a JSON parser)."""
    out = {} if out is None else out
    if isinstance(obj, dict):
        for k, v in obj.items():
            flatten(v, f"{prefix}{k}.", out)
    elif isinstance(obj, list):
        out[prefix + "size"] = str(len(obj))
        for i, v in enumerate(obj):
            flatten(v, f"{prefix}{i}.", out)
    else:
        out[prefix[:-1]] = str(obj)
    return out


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "check":
        check(sys.argv[2])
    elif len(sys.argv) > 1 and sys.argv[1] == "properties":
        for k, v in sorted(flatten(vectors()).items()):
            print(k + "=" + v.encode("unicode_escape").decode("ascii").replace("=", "\\="))
    else:
        print(json.dumps(vectors(), indent=1, ensure_ascii=False))
