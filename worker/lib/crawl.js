// The Crawl (Mat's quest app, artificialfear/the-crawl): TARS adds quests to his board (worker 2.16).
//
// The Crawl keeps each quest as its own Firestore doc, data/users/<uid>/player/tasks/<id>, with no revision guard,
// and every open copy of the app listens to that collection, so a doc written here shows up on the board at once.
// The uplink writes with a Firebase service account (secret CRAWL_SA, the key's whole JSON; Mat pastes it himself),
// which Firestore lets past the security rules. Mat's crawler id (uid) is in KV settings.crawl.uid; /settings can
// find it from the Google email he signs into The Crawl with.
//
// Kept in step with src/crawl.html in the-crawl: quest sizes (EFFORT 1–5), stats (STATS), time estimates
// (EST_OPTIONS) and the task fields addQuest() writes.

export const CRAWL_STATS = ["STR", "INT", "CON", "DEX", "CHA"];
export const CRAWL_SIZES = [null, "Trash mob", "Grunt", "Elite", "Mini-boss", "Raid boss"];
const EST_OPTIONS = [5, 10, 15, 30, 45, 60, 90, 120, 180, 240];

function sa(env) {
  if (!env.CRAWL_SA) return null;
  try { const k = JSON.parse(env.CRAWL_SA); return k.client_email && k.private_key && k.project_id ? k : null; } catch (e) { return null; }
}
export const crawlKeyed = (env) => !!sa(env);

// ---- Google access token from the service account (signed JWT, RS256), cached for most of its hour.
let cached = null;
const b64u = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const b64uText = (s) => b64u(new TextEncoder().encode(s));
export async function crawlToken(env, now = Date.now()) {
  const k = sa(env);
  if (!k) throw new Error("The Crawl isn't connected (no CRAWL_SA key).");
  if (cached && cached.email === k.client_email && cached.exp - 60000 > now) return cached.token;
  const pem = k.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const key = await crypto.subtle.importKey("pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const iat = Math.floor(now / 1000);
  const unsigned = b64uText(JSON.stringify({ alg: "RS256", typ: "JWT" })) + "." + b64uText(JSON.stringify({
    iss: k.client_email, scope: "https://www.googleapis.com/auth/cloud-platform",
    aud: "https://oauth2.googleapis.com/token", iat, exp: iat + 3600,
  }));
  const sig = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned));
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: "grant_type=" + encodeURIComponent("urn:ietf:params:oauth:grant-type:jwt-bearer") + "&assertion=" + unsigned + "." + b64u(sig),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok || !j.access_token) throw new Error("Google refused The Crawl key: " + (j.error_description || j.error || r.status));
  cached = { email: k.client_email, token: j.access_token, exp: now + (j.expires_in || 3600) * 1000 };
  return cached.token;
}

// Mat's crawler id from the Google email he signs into The Crawl with (Firebase Auth lookup).
export async function crawlFindUid(env, email) {
  const k = sa(env);
  if (!k) throw new Error("The Crawl isn't connected (no CRAWL_SA key).");
  const r = await fetch(`https://identitytoolkit.googleapis.com/v1/projects/${k.project_id}/accounts:lookup`, {
    method: "POST", headers: { Authorization: "Bearer " + (await crawlToken(env)), "Content-Type": "application/json" },
    body: JSON.stringify({ email: [String(email).trim().toLowerCase()] }),
  });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error("Couldn't look up that email: " + ((j.error && j.error.message) || r.status));
  const u = (j.users || [])[0];
  if (!u) throw new Error("No crawler signs in with " + email + ".");
  return { uid: u.localId, name: u.displayName || "" };
}

export const validUid = (s) => typeof s === "string" && /^[A-Za-z0-9]{10,128}$/.test(s);

// The quest TARS asked for (tag attributes) → the task doc The Crawl's addQuest() would write.
export function crawlTask(a, { today, now = Date.now() } = {}) {
  const title = String(a.title || a.text || "").replace(/\s+/g, " ").trim().slice(0, 140);
  if (!title) return null;
  let est = Number(a.est || a.minutes);
  est = Number.isFinite(est) && est > 0 ? EST_OPTIONS.reduce((b, x) => (Math.abs(x - est) < Math.abs(b - est) ? x : b), 15) : 15;
  let effort = Math.round(Number(a.size || a.effort));
  if (!(effort >= 1 && effort <= 5)) {
    const byName = CRAWL_SIZES.findIndex((n) => n && n.toLowerCase() === String(a.size || "").toLowerCase());
    effort = byName > 0 ? byName : est <= 10 ? 1 : est <= 30 ? 2 : est <= 90 ? 3 : 4;   // never a Raid boss unless he says so
  }
  const stat = CRAWL_STATS.includes(String(a.stat || "").toUpperCase()) ? String(a.stat).toUpperCase() : "INT";
  let due = /^\d{4}-\d{2}-\d{2}$/.test(String(a.due || "")) ? String(a.due) : null;
  if (due && today && due < today) due = today;
  const id = "t" + now.toString(36) + Math.random().toString(36).slice(2, 6);
  return { id, task: { title, effort, est, stat, due, done: false, created: now, _rev: 1, src: "tars" } };
}

// Firestore REST encoding for the flat values a task holds.
const fsValue = (v) => (v === null || v === undefined ? { nullValue: null }
  : typeof v === "boolean" ? { booleanValue: v }
  : typeof v === "number" ? (Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v })
  : { stringValue: String(v) });
export const fsFields = (o) => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, fsValue(v)]));

// Add one quest. Returns { id, task }.
export async function addCrawlQuest(env, uid, a, today) {
  const k = sa(env);
  if (!k) throw new Error("The Crawl isn't connected (no CRAWL_SA key).");
  if (!validUid(uid)) throw new Error("The Crawl doesn't know which crawler is Mat yet (set it in TARS settings).");
  const q = crawlTask(a, { today });
  if (!q) throw new Error("The quest had no title.");
  const url = `https://firestore.googleapis.com/v1/projects/${k.project_id}/databases/(default)/documents/data/users/${uid}/player/tasks?documentId=${q.id}`;
  const r = await fetch(url, {
    method: "POST", headers: { Authorization: "Bearer " + (await crawlToken(env)), "Content-Type": "application/json" },
    body: JSON.stringify({ fields: fsFields(q.task) }),
  });
  if (!r.ok) { const j = await r.json().catch(() => ({})); throw new Error("The Crawl wouldn't take it: " + ((j.error && j.error.message) || r.status)); }
  return q;
}

// What TARS says when it didn't go in (he's already said it did: speak now, correct after).
export const crawlFailLine = (title) => "Correction: " + (title ? "“" + title + "” " : "that ") + "didn't make it onto your quest board.";
