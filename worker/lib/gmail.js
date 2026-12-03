// Read-only Gmail for TARS: search Mat's personal inbox and open one message.
// Uses the same Google sign-in as the calendar, with the gmail.readonly permission added.
// Nothing here can send, delete, label or change mail.
import { googleAccessToken, googleScopes } from "./google.js";

const API = "https://gmail.googleapis.com/gmail/v1/users/me";

async function gmailReady(env) {
  if (!env.GOOGLE_REFRESH_TOKEN || !env.GOOGLE_CLIENT_ID) return false;
  try { return /gmail\.readonly/.test(await googleScopes(env)); } catch { return false; }
}

async function gfetch(env, path) {
  const token = await googleAccessToken(env);
  const r = await fetch(API + path, { headers: { Authorization: "Bearer " + token } });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) {
    const msg = (j.error && j.error.message) || "HTTP " + r.status;
    throw new Error(/insufficient|scope/i.test(msg) ? "Gmail isn't allowed yet: reconnect Google with Gmail access." : "Gmail: " + msg);
  }
  return j;
}

const header = (msg, name) => ((msg.payload && msg.payload.headers) || []).find((h) => h.name.toLowerCase() === name.toLowerCase())?.value || "";
const clean = (s, n) => String(s || "").replace(/\s+/g, " ").trim().slice(0, n);

async function searchMail(env, q, n = 8) {
  q = String(q || "").trim().slice(0, 300);
  n = Math.max(1, Math.min(10, Number(n) || 8));
  const list = await gfetch(env, "/messages?maxResults=" + n + "&q=" + encodeURIComponent(q));
  const ids = (list.messages || []).map((m) => m.id);
  const msgs = await Promise.all(ids.map((id) =>
    gfetch(env, "/messages/" + id + "?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date").catch(() => null)));
  return {
    query: q,
    results: msgs.filter(Boolean).map((m) => ({
      id: m.id, from: clean(header(m, "From"), 120), subject: clean(header(m, "Subject"), 200),
      date: clean(header(m, "Date"), 60), snippet: clean(decodeEntities(m.snippet), 240), unread: (m.labelIds || []).includes("UNREAD"),
    })),
  };
}

function decodeEntities(s) {
  return String(s || "").replace(/&#39;/g, "'").replace(/&quot;/g, '"').replace(/&amp;/g, "&").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&nbsp;/g, " ");
}
function b64url(data) {
  const bin = atob(String(data || "").replace(/-/g, "+").replace(/_/g, "/"));
  return new TextDecoder().decode(Uint8Array.from(bin, (c) => c.charCodeAt(0)));
}
function findPart(p, type) {
  if (!p) return null;
  if (p.mimeType === type && p.body && p.body.data) return p;
  for (const c of p.parts || []) { const f = findPart(c, type); if (f) return f; }
  return null;
}
function htmlToText(h) {
  return decodeEntities(h.replace(/<(script|style)[\s\S]*?<\/\1>/gi, " ").replace(/<br\s*\/?>|<\/p>|<\/div>|<\/tr>|<\/li>/gi, "\n").replace(/<[^>]+>/g, " "));
}

async function readMail(env, id) {
  if (!/^[A-Za-z0-9_-]{6,40}$/.test(String(id || ""))) throw new Error("That email reference isn't valid.");
  const m = await gfetch(env, "/messages/" + id + "?format=full");
  const plain = findPart(m.payload, "text/plain"), html = findPart(m.payload, "text/html");
  let body = plain ? b64url(plain.body.data) : html ? htmlToText(b64url(html.body.data)) : m.snippet || "";
  body = body.replace(/https?:\/\/\S{40,}/g, "[link]").replace(/[ \t]+/g, " ").replace(/\n{3,}/g, "\n\n").trim();
  return {
    id: m.id, from: clean(header(m, "From"), 160), to: clean(header(m, "To"), 160), subject: clean(header(m, "Subject"), 200),
    date: clean(header(m, "Date"), 60), body: body.slice(0, 6000), truncated: body.length > 6000,
  };
}

export { gmailReady, searchMail, readMail };
