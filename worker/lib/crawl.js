// The Crawl (Mat's quest app, artificialfear/the-crawl): TARS adds quests to his board (worker 2.16).
//
// The Crawl keeps each quest as its own Firestore doc, data/users/<uid>/player/tasks/<id> (the quest packed as JSON
// text in field j; see taskOfDoc), with no revision guard,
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
export async function crawlToken(env, now = Date.now(), fresh = false) {
  const k = sa(env);
  if (!k) throw new Error("The Crawl isn't connected (no CRAWL_SA key).");
  if (!fresh && cached && cached.email === k.client_email && cached.exp - 60000 > now) return cached.token;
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
    body: JSON.stringify(docOfTask(q.id, q.task)),
  });
  if (!r.ok) { const j = await r.json().catch(() => ({})); throw new Error("The Crawl wouldn't take it: " + ((j.error && j.error.message) || r.status)); }
  return q;
}

// ---- Reading the board (worker 2.17): TARS answers "what's on my quest board?" from it. Read-only.
// Firestore REST values → plain JS.
export function fsDecode(v) {
  if (!v || typeof v !== "object") return null;
  if ("stringValue" in v) return v.stringValue;
  if ("integerValue" in v) return Number(v.integerValue);
  if ("doubleValue" in v) return v.doubleValue;
  if ("booleanValue" in v) return v.booleanValue;
  if ("nullValue" in v) return null;
  if ("timestampValue" in v) return v.timestampValue;
  if ("arrayValue" in v) return (v.arrayValue.values || []).map(fsDecode);
  if ("mapValue" in v) return Object.fromEntries(Object.entries(v.mapValue.fields || {}).map(([k, x]) => [k, fsDecode(x)]));
  return null;
}

const dayDiff = (a, b) => Math.round((Date.parse(b + "T12:00:00Z") - Date.parse(a + "T12:00:00Z")) / 86400000);
const addDay = (d, n) => new Date(Date.parse(d + "T12:00:00Z") + n * 86400000).toISOString().slice(0, 10);

// The board as plain text for Claude: overdue, due today, routines open today, no due day, the next 7 days.
// Mirrors The Crawl's own rules: done quests are gone; a repeating quest whose next day is after today is resting.
export function boardText(tasks, today) {
  const open = tasks.filter((t) => t && t.title && !t.done);
  const label = (t) => {
    const bits = [t.title];
    const steps = Array.isArray(t.steps) && t.steps.length ? ` (${t.steps.filter((x) => x && x.done).length}/${t.steps.length} steps)` : "";
    const size = CRAWL_SIZES[t.effort] || "";
    return bits.join("") + steps + " · " + [t.stat, size, t.habit ? "habit" : t.rec ? "routine" : ""].filter(Boolean).join(" ");
  };
  const fmt = (d) => new Date(d + "T12:00:00Z").toLocaleDateString("en-US", { weekday: "short", month: "short", day: "numeric", timeZone: "UTC" });
  const groups = { overdue: [], today: [], none: [], week: [] };
  let later = 0, resting = 0;
  for (const t of open) {
    if (!t.due) { groups.none.push(label(t)); continue; }
    if (t.due < today) { const late = dayDiff(t.due, today); groups.overdue.push(label(t) + ` · was due ${fmt(t.due)} (${late} day${late === 1 ? "" : "s"} late)`); continue; }
    if (t.due === today) { groups.today.push(label(t)); continue; }
    if (t.due <= addDay(today, 7)) { groups.week.push(label(t) + " · " + fmt(t.due)); if (t.rec) resting++; continue; }
    later++;
  }
  const cap = (xs) => xs.slice(0, 15).map((x) => "- " + x).join("\n") + (xs.length > 15 ? `\n- …and ${xs.length - 15} more` : "");
  const out = [`[Mat's quest board in The Crawl, read just now. Today is ${today}. ${open.length} open quest${open.length === 1 ? "" : "s"}. Answer briefly, in his words; don't read stats or sizes unless he asks.]`];
  if (groups.overdue.length) out.push("Overdue:\n" + cap(groups.overdue));
  if (groups.today.length) out.push("Due today:\n" + cap(groups.today));
  if (groups.none.length) out.push("No due day:\n" + cap(groups.none));
  if (groups.week.length) out.push("Next 7 days:\n" + cap(groups.week));
  if (later) out.push(`Later than that: ${later} more.`);
  if (out.length === 1) out.push("The board is empty.");
  return out.join("\n");
}

// The Crawl saves each quest as { _rev, j: JSON text of the whole quest, at: server time } (its ser()/de() in
// src/crawl.html); a doc without a j string is read as plain fields. Same here.
export function taskOfDoc(d) {
  const f = (d && d.fields) || {};
  if (f.j && typeof f.j.stringValue === "string") { try { return JSON.parse(f.j.stringValue); } catch (e) { return null; } }
  return fsDecode({ mapValue: { fields: f } });
}
export function docOfTask(id, task, now = new Date()) {
  return { fields: { _rev: { integerValue: String(task._rev || 1) }, j: { stringValue: JSON.stringify({ id, ...task }) }, at: { timestampValue: now.toISOString() } } };
}

export async function crawlBoard(env, uid, today, raw = false) {
  const k = sa(env);
  if (!k) throw new Error("The Crawl isn't connected (no CRAWL_SA key).");
  if (!validUid(uid)) throw new Error("The Crawl doesn't know which crawler is Mat yet.");
  const base = `https://firestore.googleapis.com/v1/projects/${k.project_id}/databases/(default)/documents/data/users/${uid}/player/tasks?pageSize=300`;
  const tasks = [];
  let page = "";
  for (let i = 0; i < 5; i++) {
    const r = await fetch(base + (page ? "&pageToken=" + encodeURIComponent(page) : ""), { headers: { Authorization: "Bearer " + (await crawlToken(env)) } });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error("Couldn't read The Crawl: " + ((j.error && j.error.message) || r.status));
    for (const d of j.documents || []) tasks.push(taskOfDoc(d));
    if (!j.nextPageToken) break;
    page = j.nextPageToken;
  }
  if (raw) return { text: boardText(tasks, today), tasks: tasks.map((t) => ({ title: t && t.title, done: t && t.done, due: t && t.due, rec: !!(t && t.rec), habit: !!(t && t.habit), keys: Object.keys(t || {}).sort().join(",") })) };
  return boardText(tasks, today);
}

// ---- Finishing a quest by voice (worker 2.24). TARS doesn't award anything himself: he flags the quest with
// tarsDone, and The Crawl (open on screen, or the next time it opens) runs its own completeQuest on it, so XP, loot,
// streaks and repeats all work as if Mat had tapped it. _rev is bumped so the app takes the change over its own copy.
const words = (t) => String(t || "").toLowerCase().replace(/[^a-z0-9 ]/g, " ").split(/\s+/).filter((w) => w.length > 2 && !["the", "and", "for", "my", "quest", "done", "mark", "finish", "finished"].includes(w));
export function matchQuest(open, what) {
  const q = words(what);
  if (!q.length) return { best: null, also: [] };
  const scored = open.map((x) => {
    const w = words(x.task.title);
    const hit = q.filter((a) => w.some((b) => b === a || (a.length > 3 && b.startsWith(a)) || (b.length > 3 && a.startsWith(b)))).length;
    return { ...x, sc: hit / Math.max(q.length, Math.min(w.length, q.length + 1)) };
  }).filter((x) => x.sc > 0).sort((a, b) => b.sc - a.sc);
  if (scored.length && scored[0].sc >= 0.5 && (!scored[1] || scored[0].sc - scored[1].sc >= 0.2)) return { best: scored[0], also: [] };
  return { best: null, also: scored.slice(0, 3) };
}

async function listTaskDocs(env, uid) {
  const k = sa(env);
  const base = `https://firestore.googleapis.com/v1/projects/${k.project_id}/databases/(default)/documents/data/users/${uid}/player/tasks?pageSize=300`;
  const out = [];
  let page = "";
  for (let i = 0; i < 5; i++) {
    const r = await fetch(base + (page ? "&pageToken=" + encodeURIComponent(page) : ""), { headers: { Authorization: "Bearer " + (await crawlToken(env)) } });
    const j = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error("Couldn't read The Crawl: " + ((j.error && j.error.message) || r.status));
    for (const d of j.documents || []) {
      const task = taskOfDoc(d);
      const outer = Number(d.fields && d.fields._rev && d.fields._rev.integerValue) || 0;
      if (task) out.push({ id: String(d.name).split("/").pop(), task, name: d.name, rev: Math.max(task._rev || 0, outer) });
    }
    if (!j.nextPageToken) break;
    page = j.nextPageToken;
  }
  return out;
}

// Returns { title } on success; throws with a sayable message when it can't tell which quest.
export async function finishCrawlQuest(env, uid, what, today) {
  if (!sa(env)) throw new Error("The Crawl isn't connected.");
  if (!validUid(uid)) throw new Error("The Crawl doesn't know which crawler is Mat yet.");
  const open = (await listTaskDocs(env, uid)).filter((x) => x.task.title && !x.task.done && !(x.task.rec && x.task.due && x.task.due > today));
  const m = matchQuest(open, what);
  if (!m.best) {
    if (m.also.length) throw new Error("More than one quest could be that: " + m.also.map((x) => x.task.title).join(", ") + ".");
    throw new Error("There's no open quest called that.");
  }
  const t = { ...m.best.task, tarsDone: Date.now(), _rev: (m.best.rev || 0) + 10 };
  delete t.id;
  const url = `https://firestore.googleapis.com/v1/${m.best.name}?updateMask.fieldPaths=j&updateMask.fieldPaths=_rev&updateMask.fieldPaths=at`;
  const r = await fetch(url, {
    method: "PATCH", headers: { Authorization: "Bearer " + (await crawlToken(env)), "Content-Type": "application/json" },
    body: JSON.stringify({ fields: { _rev: { integerValue: String(t._rev) }, j: { stringValue: JSON.stringify(t) }, at: { timestampValue: new Date().toISOString() } } }),
  });
  if (!r.ok) { const j = await r.json().catch(() => ({})); throw new Error("The Crawl wouldn't take it: " + ((j.error && j.error.message) || r.status)); }
  return { title: m.best.task.title, id: m.best.id };
}

// What TARS says when it didn't go in (he's already said it did: speak now, correct after).
export const crawlFailLine = (title) => "Correction: " + (title ? "“" + title + "” " : "that ") + "didn't make it onto your quest board.";
