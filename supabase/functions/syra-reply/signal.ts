// Minimal Signal Protocol (libsignal 0.66.x, pre-Kyber session version 3)
// implementation for the Syra AI account, which has no device: her identity
// and signed-prekey private keys live only in the SYRA_SIGNAL_KEYS Edge
// Function secret, and per-peer Double Ratchet state lives in the
// service-role-only syra_signal_sessions table.
//
// Wire compatibility targets the Android client (org.signal:libsignal-android
// 0.66.2): X3DH without one-time prekeys (the app publishes bundles with
// preKeyId=null), WhisperText/WhisperRatchet/WhisperMessageKeys HKDF labels,
// AES-256-CBC + truncated HMAC-SHA256 SignalMessages, version byte 0x34.
// X25519 is implemented with BigInt so no native/WASM dependency is needed;
// HKDF/HMAC/AES use WebCrypto.

export interface SyraKeys {
  registrationId: number;
  identityPrivateKey: string; // base64, 32 bytes
  identityPublicKey: string; // base64, 32 bytes (no 0x05 prefix)
  signedPreKeyId: number;
  signedPreKeyPrivateKey: string; // base64, 32 bytes
  signedPreKeyPublicKey: string; // base64, 32 bytes (no 0x05 prefix)
}

export interface PreKeyBundle {
  registrationId: number;
  deviceId: number;
  preKeyId: number | null;
  preKeyPublic: string | null; // base64, 33 bytes with 0x05 prefix
  signedPreKeyId: number;
  signedPreKeyPublic: string; // base64, 33 bytes with 0x05 prefix
  signedPreKeySignature: string;
  identityKey: string; // base64, 33 bytes with 0x05 prefix
}

interface ReceiverChain {
  pub: string; // base64 32 bytes
  key: string; // base64 32 bytes
  index: number;
  skipped: Record<string, [string, string, string]>; // counter -> [cipher, mac, iv] base64
}

interface SessionState {
  root: string;
  senderRatchetPriv: string;
  senderRatchetPub: string;
  senderChainKey: string;
  senderChainIndex: number;
  receiverChains: ReceiverChain[];
  theirIdentity: string; // base64 32 bytes
  basePub: string; // base64 32 bytes
  pendingPreKey: { basePub: string; signedId: number; preKeyId: number | null } | null;
  prevCounter: number;
}

export interface SessionRecord {
  current: SessionState | null;
  previous: SessionState[];
}

export const emptyRecord = (): SessionRecord => ({ current: null, previous: [] });

const VERSION_BYTE = (3 << 4) | 4;

// ---------- base64 / bytes ----------
export const b64encode = (bytes: Uint8Array): string =>
  btoa(String.fromCharCode(...bytes));
export const b64decode = (s: string): Uint8Array =>
  Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const concat = (...parts: Uint8Array[]): Uint8Array => {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let off = 0;
  for (const p of parts) { out.set(p, off); off += p.length; }
  return out;
};
const eqBytes = (a: Uint8Array, b: Uint8Array): boolean =>
  a.length === b.length && a.every((v, i) => v === b[i]);
const serializePub = (pub32: Uint8Array): Uint8Array => concat(new Uint8Array([5]), pub32);
const stripPrefix = (pub33: Uint8Array): Uint8Array =>
  pub33.length === 33 && pub33[0] === 5 ? pub33.slice(1) : pub33;

// ---------- X25519 (BigInt Montgomery ladder) ----------
const P = (1n << 255n) - 19n;
const mod = (a: bigint): bigint => ((a % P) + P) % P;
const powmod = (base: bigint, exp: bigint): bigint => {
  let result = 1n;
  let b = mod(base);
  let e = exp;
  while (e > 0n) {
    if (e & 1n) result = mod(result * b);
    b = mod(b * b);
    e >>= 1n;
  }
  return result;
};
const leToBigInt = (bytes: Uint8Array): bigint => {
  let n = 0n;
  for (let i = bytes.length - 1; i >= 0; i--) n = (n << 8n) | BigInt(bytes[i]);
  return n;
};
const bigIntToLe = (n: bigint, len: number): Uint8Array => {
  const out = new Uint8Array(len);
  let v = n;
  for (let i = 0; i < len; i++) { out[i] = Number(v & 0xffn); v >>= 8n; }
  return out;
};

export function x25519(scalar: Uint8Array, uBytes: Uint8Array): Uint8Array {
  const k = new Uint8Array(scalar);
  k[0] &= 248; k[31] &= 127; k[31] |= 64;
  const n = leToBigInt(k);
  const u = leToBigInt(uBytes) & ((1n << 255n) - 1n);
  let x1 = u, x2 = 1n, z2 = 0n, x3 = u, z3 = 1n, swap = 0n;
  const a24 = 121665n;
  for (let t = 254; t >= 0; t--) {
    const kt = (n >> BigInt(t)) & 1n;
    swap ^= kt;
    if (swap === 1n) { [x2, x3] = [x3, x2]; [z2, z3] = [z3, z2]; }
    swap = kt;
    const A = mod(x2 + z2), AA = mod(A * A);
    const B = mod(x2 - z2), BB = mod(B * B);
    const E = mod(AA - BB);
    const C = mod(x3 + z3), D = mod(x3 - z3);
    const DA = mod(D * A), CB = mod(C * B);
    x3 = mod((DA + CB) * (DA + CB));
    z3 = mod(x1 * mod((DA - CB) * (DA - CB)));
    x2 = mod(AA * BB);
    z2 = mod(E * mod(AA + a24 * E));
  }
  if (swap === 1n) { [x2, x3] = [x3, x2]; [z2, z3] = [z3, z2]; }
  return bigIntToLe(mod(x2 * powmod(z2, P - 2n)), 32);
}

function generateKeyPair(): { priv: Uint8Array; pub: Uint8Array } {
  const priv = crypto.getRandomValues(new Uint8Array(32));
  priv[0] &= 248; priv[31] &= 127; priv[31] |= 64;
  const base = new Uint8Array(32); base[0] = 9;
  return { priv, pub: x25519(priv, base) };
}

// ---------- WebCrypto helpers ----------
const subtle = crypto.subtle;
async function hkdf(ikm: Uint8Array, salt: Uint8Array, info: string, length: number): Promise<Uint8Array> {
  const key = await subtle.importKey("raw", ikm as BufferSource, "HKDF", false, ["deriveBits"]);
  const bits = await subtle.deriveBits(
    { name: "HKDF", hash: "SHA-256", salt: salt as BufferSource, info: new TextEncoder().encode(info) },
    key, length * 8,
  );
  return new Uint8Array(bits);
}
async function hmac256(key: Uint8Array, data: Uint8Array): Promise<Uint8Array> {
  const k = await subtle.importKey("raw", key as BufferSource, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return new Uint8Array(await subtle.sign("HMAC", k, data as BufferSource));
}
async function aesCbcEncrypt(key: Uint8Array, iv: Uint8Array, data: Uint8Array): Promise<Uint8Array> {
  const k = await subtle.importKey("raw", key as BufferSource, "AES-CBC", false, ["encrypt"]);
  return new Uint8Array(await subtle.encrypt({ name: "AES-CBC", iv: iv as BufferSource }, k, data as BufferSource));
}
async function aesCbcDecrypt(key: Uint8Array, iv: Uint8Array, data: Uint8Array): Promise<Uint8Array> {
  const k = await subtle.importKey("raw", key as BufferSource, "AES-CBC", false, ["decrypt"]);
  return new Uint8Array(await subtle.decrypt({ name: "AES-CBC", iv: iv as BufferSource }, k, data as BufferSource));
}

// ---------- protobuf ----------
function pbVarint(n: number): number[] {
  const out: number[] = [];
  let v = n >>> 0;
  for (;;) {
    const b = v & 0x7f;
    v >>>= 7;
    if (v) out.push(b | 0x80); else { out.push(b); return out; }
  }
}
const pbBytes = (num: number, data: Uint8Array): Uint8Array =>
  concat(new Uint8Array(pbVarint((num << 3) | 2)), new Uint8Array(pbVarint(data.length)), data);
const pbUint = (num: number, n: number): Uint8Array =>
  concat(new Uint8Array(pbVarint((num << 3) | 0)), new Uint8Array(pbVarint(n)));

function pbParse(data: Uint8Array): Map<number, number | Uint8Array> {
  const fields = new Map<number, number | Uint8Array>();
  let i = 0;
  const readVarint = (): number => {
    let shift = 0, result = 0;
    for (;;) {
      const b = data[i++];
      result |= (b & 0x7f) << shift;
      if (!(b & 0x80)) return result >>> 0;
      shift += 7;
    }
  };
  while (i < data.length) {
    const tag = readVarint();
    const num = tag >> 3, wt = tag & 7;
    if (wt === 0) fields.set(num, readVarint());
    else if (wt === 2) {
      const len = readVarint();
      fields.set(num, data.slice(i, i + len));
      i += len;
    } else throw new Error(`protobuf wire type ${wt}`);
  }
  return fields;
}

// ---------- ratchet primitives ----------
async function kdfRoot(root: Uint8Array, dhOut: Uint8Array): Promise<[Uint8Array, Uint8Array]> {
  const out = await hkdf(dhOut, root, "WhisperRatchet", 64);
  return [out.slice(0, 32), out.slice(32)];
}
async function messageKeys(chainKey: Uint8Array): Promise<[Uint8Array, Uint8Array, Uint8Array]> {
  const material = await hmac256(chainKey, new Uint8Array([1]));
  const out = await hkdf(material, new Uint8Array(32), "WhisperMessageKeys", 80);
  return [out.slice(0, 32), out.slice(32, 64), out.slice(64, 80)];
}
const nextChain = (chainKey: Uint8Array): Promise<Uint8Array> =>
  hmac256(chainKey, new Uint8Array([2]));

function archive(record: SessionRecord, next: SessionState): void {
  if (record.current) record.previous = [record.current, ...record.previous].slice(0, 4);
  record.current = next;
}

// ---------- session operations ----------
export class SyraSignal {
  private idPriv: Uint8Array;
  private idPub: Uint8Array;
  private signedPriv: Uint8Array;
  private signedPub: Uint8Array;
  readonly registrationId: number;
  readonly signedPreKeyId: number;

  constructor(keys: SyraKeys) {
    this.idPriv = b64decode(keys.identityPrivateKey);
    this.idPub = b64decode(keys.identityPublicKey);
    this.signedPriv = b64decode(keys.signedPreKeyPrivateKey);
    this.signedPub = b64decode(keys.signedPreKeyPublicKey);
    this.registrationId = keys.registrationId;
    this.signedPreKeyId = keys.signedPreKeyId;
  }

  /** True when the record can already encrypt to this bundle's identity. */
  hasSessionFor(record: SessionRecord, bundle: PreKeyBundle): boolean {
    if (!record.current) return false;
    return eqBytes(b64decode(record.current.theirIdentity), stripPrefix(b64decode(bundle.identityKey)));
  }

  /** X3DH as initiator (Syra sends first to a peer with no session). */
  async initiate(record: SessionRecord, bundle: PreKeyBundle): Promise<void> {
    const theirIdentity = stripPrefix(b64decode(bundle.identityKey));
    const theirSigned = stripPrefix(b64decode(bundle.signedPreKeyPublic));
    const base = generateKeyPair();
    let secret = concat(
      new Uint8Array(32).fill(0xff),
      x25519(this.idPriv, theirSigned),
      x25519(base.priv, theirIdentity),
      x25519(base.priv, theirSigned),
    );
    if (bundle.preKeyId != null && bundle.preKeyPublic) {
      secret = concat(secret, x25519(base.priv, stripPrefix(b64decode(bundle.preKeyPublic))));
    }
    const out = await hkdf(secret, new Uint8Array(32), "WhisperText", 64);
    const root = out.slice(0, 32), chain = out.slice(32);
    const sending = generateKeyPair();
    const [root2, sendingChain] = await kdfRoot(root, x25519(sending.priv, theirSigned));
    archive(record, {
      root: b64encode(root2),
      senderRatchetPriv: b64encode(sending.priv),
      senderRatchetPub: b64encode(sending.pub),
      senderChainKey: b64encode(sendingChain),
      senderChainIndex: 0,
      receiverChains: [{ pub: b64encode(theirSigned), key: b64encode(chain), index: 0, skipped: {} }],
      theirIdentity: b64encode(theirIdentity),
      basePub: b64encode(base.pub),
      pendingPreKey: {
        basePub: b64encode(base.pub),
        signedId: bundle.signedPreKeyId,
        preKeyId: bundle.preKeyId ?? null,
      },
      prevCounter: 0,
    });
  }

  private async acceptPreKey(
    record: SessionRecord, theirIdentity: Uint8Array, theirBase: Uint8Array,
  ): Promise<void> {
    const secret = concat(
      new Uint8Array(32).fill(0xff),
      x25519(this.signedPriv, theirIdentity),
      x25519(this.idPriv, theirBase),
      x25519(this.signedPriv, theirBase),
    );
    const out = await hkdf(secret, new Uint8Array(32), "WhisperText", 64);
    archive(record, {
      root: b64encode(out.slice(0, 32)),
      senderRatchetPriv: b64encode(this.signedPriv),
      senderRatchetPub: b64encode(this.signedPub),
      senderChainKey: b64encode(out.slice(32)),
      senderChainIndex: 0,
      receiverChains: [],
      theirIdentity: b64encode(theirIdentity),
      basePub: b64encode(theirBase),
      pendingPreKey: null,
      prevCounter: 0,
    });
  }

  async encrypt(record: SessionRecord, plaintext: Uint8Array): Promise<{ type: number; body: string; registrationId: number }> {
    const st = record.current;
    if (!st) throw new Error("no session to encrypt with");
    const chainKey = b64decode(st.senderChainKey);
    const [cipherKey, macKey, iv] = await messageKeys(chainKey);
    const counter = st.senderChainIndex;
    st.senderChainKey = b64encode(await nextChain(chainKey));
    st.senderChainIndex = counter + 1;
    const ciphertext = await aesCbcEncrypt(cipherKey, iv, plaintext);
    const proto = concat(
      pbBytes(1, serializePub(b64decode(st.senderRatchetPub))),
      pbUint(2, counter),
      pbUint(3, st.prevCounter),
      pbBytes(4, ciphertext),
    );
    const body = concat(new Uint8Array([VERSION_BYTE]), proto);
    const mac = (await hmac256(macKey, concat(
      serializePub(this.idPub), serializePub(b64decode(st.theirIdentity)), body,
    ))).slice(0, 8);
    const signalMsg = concat(body, mac);
    if (st.pendingPreKey) {
      const p = st.pendingPreKey;
      const parts: Uint8Array[] = [];
      if (p.preKeyId != null) parts.push(pbUint(1, p.preKeyId));
      parts.push(pbBytes(2, serializePub(b64decode(p.basePub))));
      parts.push(pbBytes(3, serializePub(this.idPub)));
      parts.push(pbBytes(4, signalMsg));
      parts.push(pbUint(5, this.registrationId));
      parts.push(pbUint(6, p.signedId));
      const wrapped = concat(new Uint8Array([VERSION_BYTE]), ...parts);
      return { type: 3, body: b64encode(wrapped), registrationId: this.registrationId };
    }
    return { type: 2, body: b64encode(signalMsg), registrationId: this.registrationId };
  }

  async decrypt(
    record: SessionRecord,
    envelope: { type: number; body: string },
  ): Promise<Uint8Array> {
    const raw = b64decode(envelope.body);
    let inner = raw;
    if (envelope.type === 3) {
      const f = pbParse(raw.slice(1));
      const basePub = stripPrefix(f.get(2) as Uint8Array);
      const theirIdentity = stripPrefix(f.get(3) as Uint8Array);
      inner = f.get(4) as Uint8Array;
      const cur = record.current;
      const sameSession = cur &&
        eqBytes(b64decode(cur.basePub), basePub) &&
        eqBytes(b64decode(cur.theirIdentity), theirIdentity);
      if (!sameSession) await this.acceptPreKey(record, theirIdentity, basePub);
    }
    const states = [...(record.current ? [record.current] : []), ...record.previous];
    let lastError: unknown = new Error("no session");
    for (let idx = 0; idx < states.length; idx++) {
      const trial: SessionState = JSON.parse(JSON.stringify(states[idx]));
      try {
        const plaintext = await this.decryptWithState(trial, inner);
        if (idx === 0) {
          record.current = trial;
        } else {
          const old = record.current;
          record.previous = [
            ...(old ? [old] : []),
            ...record.previous.filter((_, i) => i !== idx - 1),
          ].slice(0, 4);
          record.current = trial;
        }
        return plaintext;
      } catch (e) {
        lastError = e;
      }
    }
    throw lastError;
  }

  private async decryptWithState(st: SessionState, body: Uint8Array): Promise<Uint8Array> {
    if ((body[0] >> 4) !== 3) throw new Error("unsupported message version");
    const mac = body.slice(-8);
    const f = pbParse(body.slice(1, -8));
    const ratchetPub = stripPrefix(f.get(1) as Uint8Array);
    const counter = (f.get(2) as number) ?? 0;
    const ciphertext = f.get(4) as Uint8Array;

    let chain = st.receiverChains.find((c) => eqBytes(b64decode(c.pub), ratchetPub));
    if (!chain) {
      const [root1, recvChain] = await kdfRoot(
        b64decode(st.root), x25519(b64decode(st.senderRatchetPriv), ratchetPub),
      );
      const fresh = generateKeyPair();
      const [root2, sendChain] = await kdfRoot(root1, x25519(fresh.priv, ratchetPub));
      st.root = b64encode(root2);
      chain = { pub: b64encode(ratchetPub), key: b64encode(recvChain), index: 0, skipped: {} };
      st.receiverChains.push(chain);
      st.receiverChains = st.receiverChains.slice(-5);
      st.prevCounter = st.senderChainIndex > 0 ? st.senderChainIndex - 1 : 0;
      st.senderRatchetPriv = b64encode(fresh.priv);
      st.senderRatchetPub = b64encode(fresh.pub);
      st.senderChainKey = b64encode(sendChain);
      st.senderChainIndex = 0;
    }

    let keys: [Uint8Array, Uint8Array, Uint8Array];
    const skipped = chain.skipped[String(counter)];
    if (skipped) {
      keys = [b64decode(skipped[0]), b64decode(skipped[1]), b64decode(skipped[2])];
      delete chain.skipped[String(counter)];
    } else {
      if (counter < chain.index) throw new Error("duplicate message");
      if (counter - chain.index > 25000) throw new Error("message too far in future");
      let chainKey = b64decode(chain.key);
      while (chain.index < counter) {
        const mk = await messageKeys(chainKey);
        chain.skipped[String(chain.index)] = [b64encode(mk[0]), b64encode(mk[1]), b64encode(mk[2])];
        if (Object.keys(chain.skipped).length > 2000) {
          delete chain.skipped[String(Math.min(...Object.keys(chain.skipped).map(Number)))];
        }
        chainKey = await nextChain(chainKey);
        chain.index++;
      }
      keys = await messageKeys(chainKey);
      chain.key = b64encode(await nextChain(chainKey));
      chain.index++;
    }

    const expected = (await hmac256(keys[1], concat(
      serializePub(b64decode(st.theirIdentity)), serializePub(this.idPub), body.slice(0, -8),
    ))).slice(0, 8);
    if (!eqBytes(expected, mac)) throw new Error("MAC verification failed");
    const plaintext = await aesCbcDecrypt(keys[0], keys[2], ciphertext);
    st.pendingPreKey = null;
    return plaintext;
  }
}
