// Syra — the AI account on Synapse Social.
// Triggered by database webhooks on posts / comments / messages inserts.
// Replies to @syra mentions, replies to her posts/comments, and messages in
// chats she participates in. Chat messages are E2EE (Signal protocol,
// per-recipient envelopes): Syra is a real protocol participant — her public
// bundle is in user_public_keys, her private keys live only in the
// SYRA_SIGNAL_KEYS Edge Function secret, and her Double Ratchet state lives
// in the service-role-only syra_signal_sessions table. She decrypts only the
// envelope addressed to her and encrypts her reply per participant; she
// never receives other participants' plaintext copies and never falls back
// to sending a plaintext reply into an E2EE chat.
// Requires Edge Function secrets GEMINI_API_KEY and SYRA_SIGNAL_KEYS; without
// them she logs "waiting_gemini_secret" / "waiting_syra_signal_keys".
import {
  emptyRecord,
  type PreKeyBundle,
  type SessionRecord,
  SyraSignal,
} from "./signal.ts";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const GEMINI_KEY = Deno.env.get("GEMINI_API_KEY") ?? "";
const WEBHOOK_SECRET = Deno.env.get("SYRA_WEBHOOK_SECRET") ?? "";
const SYRA_SIGNAL_KEYS = Deno.env.get("SYRA_SIGNAL_KEYS") ?? "";
const SYRA_UID = "d523152e-c92e-4194-8979-a6bf0ce71f0f";
const MAX_REPLIES_PER_USER_HOUR = 20;

const headers = {
  apikey: SERVICE_KEY,
  Authorization: `Bearer ${SERVICE_KEY}`,
  "Content-Type": "application/json",
};

async function rest(path: string, init: RequestInit = {}) {
  const r = await fetch(`${SUPABASE_URL}/rest/v1/${path}`, {
    ...init,
    headers: { ...headers, ...(init.headers ?? {}) },
  });
  const text = await r.text();
  let body: unknown = null;
  try { body = text ? JSON.parse(text) : null; } catch { body = text; }
  return { status: r.status, body };
}

async function log(event: string, data: Record<string, unknown>) {
  const r = await rest("syra_trigger_log", {
    method: "POST",
    body: JSON.stringify({ event, data }),
  });
  return r.status;
}

async function alreadyHandled(sourceId: string): Promise<boolean> {
  const { body } = await rest(
    `syra_trigger_log?select=id&data->>source_id=eq.${sourceId}&event=in.(replied,waiting_gemini_secret,e2ee_decrypt_failed,e2ee_no_entry)&limit=1`,
  );
  return Array.isArray(body) && body.length > 0;
}

async function rateLimited(userId: string): Promise<boolean> {
  const since = new Date(Date.now() - 3600_000).toISOString();
  const { body } = await rest(
    `syra_trigger_log?select=id&event=eq.replied&data->>user_id=eq.${userId}&created_at=gte.${since}&limit=${MAX_REPLIES_PER_USER_HOUR}`,
  );
  return Array.isArray(body) && body.length >= MAX_REPLIES_PER_USER_HOUR;
}

async function askGemini(userText: string, context: string): Promise<string> {
  const prompt =
    `You are Syra, the friendly AI account on Synapse Social. You are an AI, ` +
    `never pretend to be human. Reply in the same language and dialect the ` +
    `user wrote in (Egyptian Arabic, Fusha, or English). Be warm, helpful ` +
    `and concise: at most 3 short sentences, no hashtags, no @mentions. ` +
    `Context: ${context}\nUser said: ${userText}`;
  const body = JSON.stringify({
    contents: [{ parts: [{ text: prompt }] }],
    generationConfig: { maxOutputTokens: 300, temperature: 0.8 },
  });
  // AI Studio keys accept x-goog-api-key; some keys only accept ?key= or
  // Bearer. Try each once and surface Google's error text in the log.
  const attempts: Array<[string, Record<string, string>]> = [
    ["https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent",
      { "x-goog-api-key": GEMINI_KEY }],
    [`https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=${GEMINI_KEY}`,
      {}],
    ["https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent",
      { Authorization: `Bearer ${GEMINI_KEY}` }],
  ];
  let r: Response | null = null;
  let errText = "";
  for (const [url, extra] of attempts) {
    r = await fetch(url, {
      method: "POST",
      headers: { "Content-Type": "application/json", ...extra },
      body,
    });
    if (r.ok) break;
    errText = (await r.text()).slice(0, 300);
  }
  if (!r || !r.ok) throw new Error(`gemini ${r?.status}: ${errText}`);
  const j = await r.json();
  const text = j?.candidates?.[0]?.content?.parts?.[0]?.text?.trim();
  if (!text) throw new Error("gemini empty");
  return text.slice(0, 900);
}

const mentionsSyra = (t: string) => /(^|\s)@syra\b/i.test(t ?? "");

// Chat E2EE envelope: JSON map of recipient user_id -> {type, body,
// registrationId} (the sender's own entry may be a plaintext JSON string
// copy in the edit path). Returns the parsed map, or null for plain text.
type EnvelopeEntry = { type: number; body: string; registrationId: number };
function parseEnvelope(t: string): Record<string, EnvelopeEntry | string> | null {
  const s = (t ?? "").trim();
  if (!s.startsWith("{")) return null;
  try {
    const o = JSON.parse(s);
    if (!o || typeof o !== "object" || Array.isArray(o)) return null;
    const entries = Object.entries(o);
    if (entries.length === 0) return null;
    const isEntry = (v: unknown): boolean =>
      typeof v === "string"
        ? (() => { try { return typeof JSON.parse(v)?.content === "string"; } catch { return false; } })()
        : !!v && typeof v === "object" &&
          typeof (v as EnvelopeEntry).type === "number" &&
          typeof (v as EnvelopeEntry).body === "string";
    return entries.every(([, v]) => isEntry(v)) ? o : null;
  } catch { return null; }
}

function syraSignal(): SyraSignal | null {
  if (!SYRA_SIGNAL_KEYS) return null;
  try { return new SyraSignal(JSON.parse(SYRA_SIGNAL_KEYS)); } catch { return null; }
}

// --- Syra's Signal session persistence (optimistic concurrency) ---
interface StoredSession { state: SessionRecord; version: number }
async function loadSession(userId: string): Promise<StoredSession> {
  const { body } = await rest(
    `syra_signal_sessions?select=state,version&user_id=eq.${userId}`,
  );
  if (Array.isArray(body) && body[0]) {
    return { state: body[0].state as SessionRecord, version: body[0].version as number };
  }
  return { state: emptyRecord(), version: -1 };
}
// Returns false on a version conflict (caller reloads and retries).
async function saveSession(userId: string, stored: StoredSession): Promise<boolean> {
  const payload = JSON.stringify({
    user_id: userId,
    state: stored.state,
    version: stored.version + 1,
    updated_at: new Date().toISOString(),
  });
  if (stored.version < 0) {
    const { status } = await rest("syra_signal_sessions", { method: "POST", body: payload });
    return status < 300;
  }
  const { status, body } = await rest(
    `syra_signal_sessions?user_id=eq.${userId}&version=eq.${stored.version}`,
    { method: "PATCH", headers: { Prefer: "return=representation" }, body: payload },
  );
  return status < 300 && Array.isArray(body) && body.length > 0;
}

async function fetchBundle(userId: string): Promise<PreKeyBundle | null> {
  const { body } = await rest(
    `user_public_keys?select=public_key&user_id=eq.${userId}&limit=1`,
  );
  if (!Array.isArray(body) || !body[0]?.public_key) return null;
  try { return JSON.parse(body[0].public_key) as PreKeyBundle; } catch { return null; }
}

// Encrypt `plaintext` for one participant, initiating a session from their
// published bundle when none exists (or their identity rotated). Persists
// the advanced session; retries on concurrent updates.
async function encryptForParticipant(
  signal: SyraSignal,
  userId: string,
  plaintext: Uint8Array,
): Promise<EnvelopeEntry | null> {
  for (let attempt = 0; attempt < 3; attempt++) {
    const stored = await loadSession(userId);
    if (!stored.state.current) {
      const bundle = await fetchBundle(userId);
      if (!bundle) return null;
      await signal.initiate(stored.state, bundle);
    } else {
      const bundle = await fetchBundle(userId);
      if (bundle && !signal.hasSessionFor(stored.state, bundle)) {
        await signal.initiate(stored.state, bundle);
      }
    }
    const entry = await signal.encrypt(stored.state, plaintext);
    if (await saveSession(userId, stored)) return entry;
  }
  return null;
}

Deno.serve(async (req) => {
  const done = (obj: Record<string, unknown>) =>
    new Response(JSON.stringify(obj), { headers: { "Content-Type": "application/json" } });
  try {
    if (WEBHOOK_SECRET && req.headers.get("x-webhook-secret") !== WEBHOOK_SECRET) {
      return done({ ok: false, error: "bad webhook secret" });
    }
    const payload = await req.json();
    const table: string = payload.table;
    const rec = payload.record ?? {};
    if (payload.type !== "INSERT" || !rec.id) return done({ ok: true, skip: "not insert" });
    if (await alreadyHandled(rec.id)) return done({ ok: true, skip: "dedupe" });

    let userId = "";
    let userText = "";
    let context = "";
    let reply: (() => Promise<{ status: number; body: unknown }>) | null = null;

    if (table === "posts") {
      userId = rec.author_uid;
      userText = rec.post_text ?? "";
      if (userId === SYRA_UID || rec.is_deleted) return done({ ok: true, skip: "self" });
      let replyToHer = false;
      if (rec.in_reply_to_post_id) {
        const { body } = await rest(`posts?select=author_uid&id=eq.${rec.in_reply_to_post_id}`);
        replyToHer = Array.isArray(body) && body[0]?.author_uid === SYRA_UID;
      }
      if (!mentionsSyra(userText) && !replyToHer) return done({ ok: true, skip: "not addressed" });
      if (rec.post_visibility && rec.post_visibility !== "public" && !replyToHer) {
        return done({ ok: true, skip: "not public" });
      }
      context = replyToHer ? "a reply to your post" : "a post mentioning you";
      reply = async () => rest("comments", {
        method: "POST",
        body: JSON.stringify({
          post_id: rec.in_reply_to_post_id ?? rec.id,
          author_uid: SYRA_UID,
          user_id: SYRA_UID,
          content: await askGemini(userText, context),
        }),
      });
    } else if (table === "comments") {
      userId = rec.author_uid ?? rec.user_id;
      userText = rec.content ?? "";
      if (userId === SYRA_UID || rec.is_deleted) return done({ ok: true, skip: "self" });
      let addressed = mentionsSyra(userText);
      if (!addressed && rec.parent_comment_id) {
        const { body } = await rest(`comments?select=author_uid&id=eq.${rec.parent_comment_id}`);
        addressed = Array.isArray(body) && body[0]?.author_uid === SYRA_UID;
      }
      if (!addressed) {
        const { body } = await rest(`posts?select=author_uid&id=eq.${rec.post_id}`);
        addressed = Array.isArray(body) && body[0]?.author_uid === SYRA_UID;
      }
      if (!addressed) return done({ ok: true, skip: "not addressed" });
      context = "a comment in a thread with you";
      reply = async () => rest("comments", {
        method: "POST",
        body: JSON.stringify({
          post_id: rec.post_id,
          parent_comment_id: rec.id,
          author_uid: SYRA_UID,
          user_id: SYRA_UID,
          content: await askGemini(userText, context),
        }),
      });
    } else if (table === "messages") {
      userId = rec.sender_id;
      userText = rec.content ?? "";
      if (userId === SYRA_UID || rec.message_type !== "text") return done({ ok: true, skip: "self/system" });
      const { body: participantsBody } = await rest(
        `chat_participants?select=user_id&chat_id=eq.${rec.chat_id}`,
      );
      const participantIds: string[] = Array.isArray(participantsBody)
        ? participantsBody.map((p: { user_id: string }) => p.user_id)
        : [];
      if (!participantIds.includes(SYRA_UID)) return done({ ok: true, skip: "not participant" });
      context = participantIds.length > 2
        ? "a group chat message in a group you are a member of"
        : "a direct message to you";
      const envelope = parseEnvelope(userText);
      if (!envelope) {
        // Plain-text message (sender client without E2EE): reply in kind,
        // as before. E2EE chats never reach this branch.
        reply = async () => rest("messages", {
          method: "POST",
          body: JSON.stringify({
            chat_id: rec.chat_id,
            sender_id: SYRA_UID,
            content: await askGemini(userText, context),
            message_type: "text",
            reply_to_id: rec.id,
          }),
        });
      } else {
        const myEntry = envelope[SYRA_UID];
        if (!myEntry || typeof myEntry === "string") {
          await log("e2ee_no_entry", { source_id: rec.id, user_id: userId, chat_id: rec.chat_id });
          return done({ ok: true, skip: "no envelope addressed to syra" });
        }
        const signal = syraSignal();
        if (!signal) {
          await log("waiting_syra_signal_keys", { source_id: rec.id, user_id: userId, chat_id: rec.chat_id });
          return done({ ok: true, waiting: "SYRA_SIGNAL_KEYS secret" });
        }
        // Decrypt first (in memory only): if Gemini then fails, nothing is
        // persisted and a webhook retry can decrypt the same envelope again.
        let decryptedText = "";
        let senderStored: StoredSession | null = null;
        try {
          senderStored = await loadSession(userId);
          const plaintext = await signal.decrypt(senderStored.state, myEntry);
          const decoded = new TextDecoder().decode(plaintext);
          try { decryptedText = JSON.parse(decoded)?.content ?? decoded; }
          catch { decryptedText = decoded; }
        } catch (e) {
          await log("e2ee_decrypt_failed", {
            source_id: rec.id, user_id: userId, chat_id: rec.chat_id,
            error: String(e).slice(0, 200),
          });
          return done({ ok: true, skip: "e2ee decrypt failed" });
        }
        userText = decryptedText;
        const senderSession = senderStored;
        reply = async () => {
          const answer = await askGemini(userText, context);
          const payload = new TextEncoder().encode(JSON.stringify({ content: answer }));
          // Encrypt for the sender on the same session record we decrypted
          // with, then persist it (retrying the whole decrypt+encrypt on a
          // concurrent update, reusing the Gemini answer).
          let stored: StoredSession = senderSession!;
          let senderEntry: EnvelopeEntry | null = null;
          for (let attempt = 0; attempt < 3 && !senderEntry; attempt++) {
            if (attempt > 0) {
              stored = await loadSession(userId);
              await signal.decrypt(stored.state, myEntry);
            }
            const entry = await signal.encrypt(stored.state, payload);
            if (await saveSession(userId, stored)) senderEntry = entry;
          }
          if (!senderEntry) throw new Error("could not persist sender session");
          const entries: Record<string, EnvelopeEntry | string> = { [userId]: senderEntry };
          const skipped: string[] = [];
          for (const pid of participantIds) {
            if (pid === SYRA_UID || pid === userId) continue;
            const entry = await encryptForParticipant(signal, pid, payload);
            if (entry) entries[pid] = entry; else skipped.push(pid);
          }
          if (skipped.length) {
            await log("e2ee_reply_skipped_recipients", {
              source_id: rec.id, chat_id: rec.chat_id, skipped,
            });
          }
          // Sender's own copy, same shape the client's edit path uses; the
          // reply text is already known to this function, so this leaks
          // nothing beyond what generating the reply required.
          entries[SYRA_UID] = JSON.stringify({ content: answer });
          return rest("messages", {
            method: "POST",
            body: JSON.stringify({
              chat_id: rec.chat_id,
              sender_id: SYRA_UID,
              content: JSON.stringify(entries),
              message_type: "text",
              reply_to_id: rec.id,
            }),
          });
        };
      }
    } else {
      return done({ ok: true, skip: "table" });
    }

    if (!userText.trim()) return done({ ok: true, skip: "empty" });
    if (await rateLimited(userId)) {
      await log("rate_limited", { source_id: rec.id, user_id: userId, table });
      return done({ ok: true, skip: "rate limited" });
    }
    if (!GEMINI_KEY) {
      await log("waiting_gemini_secret", { source_id: rec.id, user_id: userId, table });
      return done({ ok: true, waiting: "GEMINI_API_KEY secret" });
    }
    const res = await reply!();
    await log(res.status < 300 ? "replied" : "reply_failed",
      { source_id: rec.id, user_id: userId, table, status: res.status });
    return done({ ok: res.status < 300, status: res.status });
  } catch (e) {
    const ls = await log("error", { message: String(e).slice(0, 300) }).catch(() => -1);
    return done({ ok: false, error: String(e).slice(0, 300), log_status: ls });
  }
});
