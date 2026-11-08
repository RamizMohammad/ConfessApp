"""Run against a local server (uvicorn on :8777, Google sign-in faked) — see PROTOCOL.md.
End-to-end: three devices (ann's two, ben's one) talk through a real local server with the v1 protocol."""
import asyncio, base64, json, os, sys, uuid, hashlib, hmac
import httpx
sys.path.insert(0, os.path.dirname(__file__))
import reference as R
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey

B = "http://127.0.0.1:8777/api/v2"
H = {"x-api-key": "test"}
SFX = uuid.uuid4().hex[:5]


def rand():
    return os.urandom(32)


class Device:
    def __init__(self, client, token, alias):
        self.c, self.h, self.alias = client, {"Authorization": "Bearer " + token}, alias
        self.sign, self.dhp = rand(), rand()
        self.spk = {1: rand()}
        self.opk = {i: rand() for i in range(1, 6)}
        self.sessions = {}            # peer device id -> [Session]
        self.peers = {}               # device id -> (sign, dh)
        self.id = None

    def ident(self):
        return R.Identity(self.id, self.sign, self.dhp)

    async def register(self):
        body = {"identitySignKey": R.b64(R.ed_pub(self.sign)), "identityDhKey": R.b64(R.x_pub(self.dhp)),
                "signedPrekey": {"keyId": 1, "publicKey": R.b64(R.x_pub(self.spk[1])),
                                 "signature": R.b64(R.ed_sign(self.sign, R.spk_message(1, R.x_pub(self.spk[1]))))},
                "oneTimePrekeys": [{"keyId": k, "publicKey": R.b64(R.x_pub(v))} for k, v in self.opk.items()],
                "label": f"{self.alias} test"}
        r = await self.c.post(f"{B}/dm/devices", json=body, headers=self.h)
        assert r.status_code == 201, r.text
        self.id = r.json()["data"]["device"]["id"]
        return r.json()["data"]["device"]["status"]

    async def lists(self, conv):
        r = await self.c.get(f"{B}/dm/conversations/{conv}/devices", headers=self.h)
        d = r.json()["data"]
        for dev in d["them"] + d["mine"]:
            self.peers[dev["deviceId"]] = (R.unb64(dev["identitySignKey"]), R.unb64(dev["identityDhKey"]))
        return d

    async def send(self, conv, kind="text", silent=False, **fields):
        frank = rand()
        pl = {"v": 1, "id": str(uuid.uuid4()), "sentAt": 1, "ttl": 86400, "kind": kind, **fields, "frank": R.b64(frank)}
        payload = R.payload_bytes(pl)
        lists = await self.lists(conv)
        targets = lists["them"] + [d for d in lists["mine"] if d["deviceId"] != self.id]
        missing = [d["deviceId"] for d in targets if d["deviceId"] not in self.sessions]
        if missing:
            r = await self.c.get(f"{B}/dm/conversations/{conv}/keys", params={"devices": ",".join(missing)}, headers=self.h)
            bund = r.json()["data"]
            for b in bund["them"] + bund["mine"]:
                sign, dh = R.unb64(b["identitySignKey"]), R.unb64(b["identityDhKey"])
                spk = R.unb64(b["signedPrekey"]["publicKey"])
                assert R.ed_ok(sign, R.unb64(b["signedPrekey"]["signature"]), R.spk_message(b["signedPrekey"]["keyId"], spk))
                opk = R.unb64(b["oneTimePrekey"]["publicKey"]) if b["oneTimePrekey"] else None
                ek = rand()
                sk, ad = R.x3dh_initiator(self.ident(), ek, b["deviceId"], sign, dh, spk, opk)
                s = R.init_initiator(sk, ad, spk, rand())
                s.prekey = {"ek": R.x_pub(ek), "spk": b["signedPrekey"]["keyId"],
                            "opk": b["oneTimePrekey"]["keyId"] if b["oneTimePrekey"] else None}
                s.base = R.x_pub(ek)
                self.sessions[b["deviceId"]] = [s]
        envs = []
        for d in targets:
            s = self.sessions[d["deviceId"]][0]
            h, ct = R.ratchet_encrypt(s, payload)
            if s.prekey:
                body = R.body_prekey(R.ed_pub(self.sign), R.x_pub(self.dhp), s.prekey["ek"], s.prekey["spk"], s.prekey["opk"], h, ct)
            else:
                body = R.body_message(h, ct)
            envs.append({"deviceId": d["deviceId"], "kind": body[1], "body": R.b64(body)})
        r = await self.c.post(f"{B}/dm/messages", json={"conversationId": conv, "clientId": pl["id"],
                                                        "commitment": R.b64(R.commitment(frank, payload)),
                                                        "envelopes": envs, "silent": silent}, headers=self.h)
        assert r.status_code == 201, r.text
        return pl

    async def receive(self, conv):
        r = await self.c.get(f"{B}/dm/inbox", headers=self.h)
        items = r.json()["data"]["items"]
        out = []
        for it in items:
            env = R.parse_body(R.unb64(it["body"]))
            dev = it["senderDeviceId"]
            if dev not in self.peers:
                await self.lists(conv)
            cands = list(self.sessions.get(dev, []))
            if env["type"] == R.TYPE_PREKEY:
                assert (env["sign"], env["dh"]) == self.peers[dev], "prekey keys don't match the device list"
                match = [s for s in cands if s.base == env["ek"]]
                if match:
                    cands = match
                else:
                    opk = self.opk.pop(env["opk"]) if env["opk"] is not None else None
                    sk, ad = R.x3dh_responder(self.ident(), self.spk[env["spk"]], opk, dev, env["sign"], env["dh"], env["ek"])
                    s = R.init_responder(sk, ad, self.spk[env["spk"]])
                    s.base = env["ek"]
                    cands = [s]
            plain = None
            for s in cands:
                t = s.copy()
                try:
                    plain = R.ratchet_decrypt(t, env["header"], env["ct"], rand)
                except Exception:
                    continue
                t.prekey = None
                self.sessions[dev] = [t] + [o for o in self.sessions.get(dev, []) if o is not s]
                break
            assert plain is not None, "could not decrypt"
            out.append((it, json.loads(plain), plain))
        if items:
            await self.c.post(f"{B}/dm/inbox/ack", json={"ids": [i["id"] for i in items]}, headers=self.h)
        return out


async def main():
    async with httpx.AsyncClient(headers=H, timeout=20) as c:
        async def user(name):
            r = await c.post(f"{B}/auth/register", json={"idToken": f"google:{name}{SFX}@x.com", "alias": f"{name}{SFX}", "avatar": "aura_04"})
            assert r.status_code == 201, r.text
            return r.json()["data"]["token"]
        ta, tb = await user("ann"), await user("ben")
        await c.post(f"{B}/users/ann{SFX}/follow", headers={"Authorization": "Bearer " + tb})
        A1, Bn = Device(c, ta, "ann"), Device(c, tb, "ben")
        assert await A1.register() == "active" and await Bn.register() == "active"
        r = await c.post(f"{B}/auth/login", json={"idToken": f"google:ann{SFX}@x.com"})
        A2 = Device(c, r.json()["data"]["token"], "ann")
        assert await A2.register() == "pending"
        sig = R.ed_sign(A1.sign, R.approval_message(A2.id, R.ed_pub(A2.sign), R.x_pub(A2.dhp)))
        r = await c.post(f"{B}/dm/devices/{A2.id}/approve", json={"signature": R.b64(sig)}, headers=A1.h)
        assert r.status_code == 200, r.text
        print("approval code (both screens):", R.approve_code(R.ed_pub(A2.sign)))

        conv = (await c.post(f"{B}/dm/conversations", json={"alias": f"ben{SFX}"}, headers=A1.h)).json()["data"]["id"]
        p1 = await A1.send(conv, text="hello ben 👋")
        p2 = await A1.send(conv, text="second one")
        got = await Bn.receive(conv)
        assert [g[1]["text"] for g in got] == ["hello ben 👋", "second one"], got
        print("ben decrypted:", [g[1]["text"] for g in got])
        sync = await A2.receive(conv)
        assert [g[1]["text"] for g in sync] == ["hello ben 👋", "second one"]
        print("ann's 2nd device got her own copies:", len(sync))
        await Bn.send(conv, kind="delivered", silent=True, ids=[p1["id"], p2["id"]])
        p3 = await Bn.send(conv, text="hi ann! (reply)")
        for d in (A1, A2):
            r = await d.receive(conv)
            assert [x[1]["kind"] for x in r] == ["delivered", "text"] and r[1][1]["text"] == "hi ann! (reply)", r
        print("both of ann's devices: receipt + reply ✓")
        p4 = await A1.send(conv, text="no more prekey header now")
        r = await Bn.receive(conv)
        assert r[0][1]["text"] == "no more prekey header now"
        assert R.parse_body(R.unb64(r[0][0]["body"]))["type"] == R.TYPE_MESSAGE
        await A2.receive(conv)
        # ben reports ann's message: franking proves it
        it, pl, raw = got[0]
        rep = await c.post(f"{B}/dm/reports", json={"conversationId": conv, "reason": "harassment", "messages": [
            {"payload": R.b64(raw), "sentAt": it["sentAt"], "commitment": it["commitment"], "tag": it["tag"]}]}, headers=Bn.h)
        assert rep.status_code == 201, rep.text
        print("report verified by franking ✓")
        # safety codes agree on both sides
        la, lb = await A1.lists(conv), await Bn.lists(conv)
        a_keys = [R.ed_pub(A1.sign)] + [R.unb64(d["identitySignKey"]) for d in la["mine"]]
        b_keys = [R.unb64(d["identitySignKey"]) for d in la["them"]]
        code_a = R.safety_code(f"ann{SFX}", a_keys, f"ben{SFX}", b_keys)
        code_b = R.safety_code(f"ben{SFX}", [R.ed_pub(Bn.sign)], f"ann{SFX}", [R.unb64(d["identitySignKey"]) for d in lb["them"]])
        assert code_a == code_b
        print("safety code matches:", code_a[:15], "…")
        print("E2E OK")

asyncio.run(main())
