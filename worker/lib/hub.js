import { batch } from "./band.js";

// Raven Band Hub bridge (worker 2.28): TARS runs a few of the Hub's tools by voice.
// The Hub is Mat's Apps Script web app, deployed "Execute as me, Only myself". Google lets a request through
// only when it carries Mat's own sign-in, so TARS has a separate read-only Google sign-in just for this
// (/google/connect?for=hub, scope drive.readonly, refresh token in KV "hub:refresh"). The Hub's /exec link is
// kept in KV settings.hub.url (never in this public repo). The Hub side (TarsBridge.js, private repo) only
// answers these actions: needs, etq, line, ping.

export const HUB_SCOPE = "https://www.googleapis.com/auth/drive.readonly";
export const validHubUrl = (u) => typeof u === "string" && /^https:\/\/script\.google\.com\/macros\/s\/[A-Za-z0-9_-]{20,}\/exec$/.test(u);

// which: "hub" (Raven Band Hub) or "house" (Graham Home Hub, worker 2.38). Both belong to Mat's account, so one sign-in opens both.
async function hubUrl(env, which = "hub") {
  const s = env.KV ? await env.KV.get("settings", "json") : null;
  return s && s[which] && validHubUrl(s[which].url) ? s[which].url : "";
}
export async function hubReady(env) {
  if (!env.KV || !env.GOOGLE_CLIENT_ID) return false;
  return !!((await env.KV.get("hub:refresh")) && (await hubUrl(env)));
}

export async function houseReady(env) {
  if (!env.KV || !env.GOOGLE_CLIENT_ID) return false;
  return !!((await env.KV.get("hub:refresh")) && (await hubUrl(env, "house")));
}

let hubCached = null, hubExpires = 0, hubFor = "";
async function hubToken(env) {
  const refresh = env.KV ? await env.KV.get("hub:refresh") : null;
  if (!refresh) throw new Error("The Hub isn't connected yet. Open /google/connect?for=hub on the uplink.");
  if (hubCached && hubFor === refresh && Date.now() < hubExpires - 60000) return hubCached;
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ client_id: env.GOOGLE_CLIENT_ID, client_secret: env.GOOGLE_CLIENT_SECRET, refresh_token: refresh, grant_type: "refresh_token" }),
  });
  const j = await r.json();
  if (!r.ok) throw new Error("The Hub sign-in expired or was revoked (" + (j.error || r.status) + "). Connect it again.");
  hubCached = j.access_token; hubFor = refresh; hubExpires = Date.now() + (j.expires_in || 3600) * 1000;
  return hubCached;
}

// One action → the Hub's JSON answer ({ ok, text, … } or { ok: false, error | ask, choices }).
// Apps Script answers a POST with a redirect to the result; fetch follows it (as a GET, which is what it wants).
export const houseCall = (env, body) => hubCall(env, body, "house");
export async function hubCall(env, body, which = "hub") {
  const url = await hubUrl(env, which);
  if (!url) throw new Error("The " + (which === "house" ? "Home " : "") + "Hub's link isn't set on the uplink yet.");
  const r = await fetch(url, {
    method: "POST", redirect: "follow",
    headers: { Authorization: "Bearer " + (await hubToken(env)), "Content-Type": "application/json" },
    body: JSON.stringify(body), signal: AbortSignal.timeout(25000),
  });
  const txt = await r.text();
  if (r.status === 401 || r.status === 403) throw new Error("The Hub refused TARS's sign-in (" + r.status + "). Connect it again.");
  if (!r.ok) throw new Error("The Hub answered " + r.status + ".");
  try { return JSON.parse(txt); }
  catch { throw new Error(/<html/i.test(txt) ? "The Hub sent a page instead of an answer (is the Hub update live?)." : "The Hub's answer couldn't be read."); }
}

// What TARS says after an etiquette or line tag ran.
export function hubSayLine(type, r) {
  if (r && r.ok) return r.text || "Done.";
  if (r && r.ask && Array.isArray(r.choices) && r.choices.length) return "Which one: " + r.choices.join(", or ") + "?";
  return "Correction: " + ((r && r.error) || "the Hub didn't take that.") + (type === "etq" || type === "passoff" ? " Nothing was marked." : "");
}

/* ---- the Graham Home Hub (worker 2.38): Wolfie, house maintenance, the shopping list. Its side is TarsBridge.gs in the home-hub repo. ---- */
// The shopping list, straight from the Sheet with the read-only Google sign-in (worker 2.40): about the only Home Hub read that needs no
// Apps Script, which takes seconds to answer. settings.house.sheet; without it, or if it fails, the script is asked. → { items, text }
export async function shoppingList(env, log = () => {}) {
  const s = env.KV ? await env.KV.get("settings", "json").catch(() => null) : null, id = s && s.house && s.house.sheet;
  if (id && env.GOOGLE_REFRESH_TOKEN) {
    try {
      const [rows] = await batch(env, id, ["Shopping!A2:B1000"]);
      const items = rows.filter((r) => String(r[0] || "").trim() && !/^true$/i.test(String(r[1] || ""))).map((r) => String(r[0]).trim());
      return { items, text: "Shopping list (" + items.length + "): " + (items.join(", ") || "empty") + "." };
    } catch (e) { log("house", "sheet read failed, asking the script: " + e.message); }
  }
  const r = await houseCall(env, { action: "house", what: "shopping" });
  if (!r.ok) throw new Error(r.error || "no answer");
  const m = /^Shopping list \((\d+)\): ([\s\S]*)\.$/.exec(String(r.text || "").trim());
  return { items: m ? (m[1] === "0" ? [] : m[2].split(", ")) : null, text: r.text };
}
// Everything the Home Hub tracks, read live from the Sheet (worker 2.41): the same words tarsHouse_ in TarsBridge.gs writes. The dates are the
// Sheet's own Next Due formulas, so no rule is copied here. Anything that doesn't look right (a missing column, a date it can't read,
// a logged item with no due date) throws, and the script is asked instead.
const MON = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"], MONTH = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
export function sheetDay(v) {      // "Dec 1, 2026", "12/17/2026 15:31:27", "2026-12-17" → whole-day number; "" → null
  const s = String(v || "").trim(); if (!s) return null;
  let m, y, mo, d;
  if ((m = /^([A-Za-z]{3})[a-z]*\.? (\d{1,2}), (\d{4})\b/.exec(s))) { mo = MON.indexOf(m[1].toLowerCase()) + 1; d = +m[2]; y = +m[3]; }
  else if ((m = /^(\d{1,2})\/(\d{1,2})\/(\d{4})\b/.exec(s))) { mo = +m[1]; d = +m[2]; y = +m[3]; }
  else if ((m = /^(\d{4})-(\d{2})-(\d{2})\b/.exec(s))) { y = +m[1]; mo = +m[2]; d = +m[3]; }
  const t = Date.UTC(y, mo - 1, d);
  if (!mo || mo > 12 || !Number.isFinite(t) || new Date(t).getUTCDate() !== d) throw new Error("can't read the date \"" + s.slice(0, 30) + "\"");
  return Math.round(t / 86400000);
}
export function houseText([pets, maint, settings, log, shop], today) {
  const t = sheetDay(today), cell = (v) => String(v === undefined || v === null ? "" : v).replace(/[<>]/g, "").trim(), all = [];
  const read = (rows, name, label, withPet) => {
    const head = (rows[0] || []).map(cell), col = (h) => { const i = head.indexOf(h); if (i < 0) throw new Error(name + " has no \"" + h + "\" column"); return i; };
    const id = col("ID"), item = col(label), last = col("Last Done"), next = col("Next Due"), freq = col("Frequency (days)"), on = col("Active"), pet = withPet ? col("Pet") : -1;
    for (const r of rows.slice(1)) {
      if (!cell(r[id]) || !cell(r[item]) || cell(r[on]).toUpperCase() === "FALSE") continue;
      const l = sheetDay(r[last]), f = Number(cell(r[freq])) || 0, n = l !== null && f ? sheetDay(r[next]) : null;
      if (l !== null && f && n === null) throw new Error(cell(r[item]) + " has no Next Due");
      all.push({ name: (withPet && cell(r[pet]) ? cell(r[pet]) + ": " : "") + cell(r[item]), last: l, next: n, days: n === null ? null : n - t });
    }
  };
  read(pets, "Pets", "Item", true); read(maint, "Maintenance", "Task", false);
  if (!all.length) throw new Error("nothing is tracked");
  const set = (settings.find((r) => cell(r[0]) === "Due Soon Window (days)") || [])[1], soon = cell(set) !== "" && Number.isFinite(Number(set)) ? Number(set) : 7;
  const day = (i) => { const x = i - t, d = new Date(i * 86400000); return x === 0 ? "today" : x === -1 ? "yesterday" : x === 1 ? "tomorrow" : MONTH[d.getUTCMonth()] + " " + d.getUTCDate() + (d.getUTCFullYear() !== new Date(t * 86400000).getUTCFullYear() ? ", " + d.getUTCFullYear() : ""); };
  const say = (x) => x.name + " (last logged " + day(x.last) + ", due " + day(x.next) + ")";
  const part = (title, ok) => { const xs = all.filter((x) => x.days !== null && ok(x.days)).sort((a, b) => a.days - b.days); return title + " (" + xs.length + "): " + (xs.map(say).join("; ") || "none") + "."; };
  const out = [part("Overdue", (d) => d < 0), part("Due in the next " + soon + " days", (d) => d >= 0 && d <= soon), part("Not due yet", (d) => d > soon)];
  const never = all.filter((x) => x.days === null); if (never.length) out.push("Never logged: " + never.map((x) => x.name).join("; ") + ".");
  const stamp = log.length > 1 ? sheetDay((log[log.length - 1] || [])[0]) : null;
  if (stamp !== null && t - stamp >= 21) out.push("Nothing has been logged in the Home Hub since " + day(stamp) + ", so some of these may be done already.");
  const buy = shop.slice(1).filter((r) => cell(r[0]) && !/^true$/i.test(cell(r[1]))).map((r) => cell(r[0]));
  out.push("Shopping list (" + buy.length + "): " + (buy.join(", ") || "empty") + ".");
  return out.join("\n");
}
// → { text, from: "sheet" | "script" }
export async function houseStatus(env, log = () => {}, { script = false } = {}) {
  const s = env.KV ? await env.KV.get("settings", "json").catch(() => null) : null, id = s && s.house && s.house.sheet;
  if (id && env.GOOGLE_REFRESH_TOKEN && !script) {
    try {
      const rows = await batch(env, id, ["Pets!A1:Z300", "Maintenance!A1:Z300", "Settings!A1:B60", "Log!A1:A", "Shopping!A1:B1000"]);
      if (rows.length !== 5) throw new Error("only " + rows.length + " of 5 tabs came back");
      return { text: houseText(rows, new Date().toLocaleDateString("en-CA", { timeZone: env.TZ || env.TIMEZONE || "America/New_York" })), from: "sheet" };
    } catch (e) { log("house", "sheet read failed, asking the script: " + e.message); }
  }
  const r = await houseCall(env, { action: "house", what: "" });
  if (!r.ok) throw new Error(r.error || "no answer");
  return { text: r.text, from: "script" };
}
export const wantsShopping = (what) => /shop|grocer|list/i.test(String(what || ""));
export function houseBody(type, a) {
  if (type === "chore") return /undo/i.test(a.mode || "") ? { action: "undo" } : { action: "done", item: a.item, when: a.when || "", note: a.note || "", again: /^(yes|true|1)$/i.test(a.again || "") };
  return a.add ? { action: "shop", add: a.add } : /^(yes|true|all|1)$/i.test(a.clear || "") ? { action: "shop", clear: true } : { action: "shop", got: a.got || "" };
}
// → { say, plan }: plan is what a yes runs, when the Hub wants to be sure ("already logged for today. Log it again?").
export function houseSay(type, a, r) {
  if (r && r.ok) return { say: r.text || "Done.", plan: "" };
  if (r && r.confirm && r.text) return { say: r.text, plan: `<chore item="${String(a.item || "").replace(/["<>]/g, "")}"${a.when ? ` when="${String(a.when).replace(/["<>]/g, "")}"` : ""} again="yes"/>` };
  if (r && r.ask && Array.isArray(r.choices) && r.choices.length) return { say: "Which one: " + r.choices.join(", or ") + "?", plan: "" };
  return { say: "Correction: " + ((r && r.error) || "the Home Hub didn't take that.") + " Nothing was changed.", plan: "" };
}
