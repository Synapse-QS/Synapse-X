// Syra — the AI account on Synapse Social.
// Triggered by database webhooks on posts / comments / messages inserts.
// Replies to @syra mentions, replies to her posts/comments, and plain-text
// DMs in chats she participates in. E2EE message content is unreadable to
// her by design and is skipped (logged), never decrypted server-side.
// Requires Edge Function secret GEMINI_API_KEY; without it she logs
// "waiting_gemini_secret" and stays silent until the secret exists.
const SUPABASE_URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const GEMINI_KEY = Deno.env.get("GEMINI_API_KEY") ?? "";
const WEBHOOK_SECRET = Deno.env.get("SYRA_WEBHOOK_SECRET") ?? "";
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
    `syra_trigger_log?select=id&data->>source_id=eq.${sourceId}&event=in.(replied,waiting_gemini_secret)&limit=1`,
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
const looksEncrypted = (t: string) => {
  const s = (t ?? "").trim();
  if (!s.startsWith("{")) return false;
  try {
    const o = JSON.parse(s);
    return o && typeof o === "object" &&
      Object.values(o).every((v) => typeof v === "string" && v.length > 40);
  } catch { return false; }
};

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
      const { body } = await rest(
        `chat_participants?select=user_id&chat_id=eq.${rec.chat_id}&user_id=eq.${SYRA_UID}`,
      );
      if (!Array.isArray(body) || body.length === 0) return done({ ok: true, skip: "not participant" });
      if (looksEncrypted(userText)) {
        await log("e2ee_unreadable", { source_id: rec.id, user_id: userId, chat_id: rec.chat_id });
        return done({ ok: true, skip: "e2ee unreadable by design" });
      }
      context = "a direct message to you";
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
