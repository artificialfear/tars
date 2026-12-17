// Raven Band data for TARS, read-only, straight from Mat's Google Sheets (same Google sign-in as the
// calendar, with the spreadsheets.readonly permission added). Nothing here is cached or stored: each
// question reads the sheets fresh and hands TARS a short text summary for that one answer.
//
// Sheets (owned by Mat's personal Google account):
//   Progress Charts: one tab per block (name, instrument, total pass-offs), Pass-Off Targets, Part Copier Roster
//   Admin - Band Ninja: Pass-Off Log (dated pass-offs), Live Responses (video pass-offs + status), Roster, Important Dates
//   Raven Band Hub: Events
import { googleAccessToken, googleScopes } from "./google.js";

// The three spreadsheet ids aren't in this (public) repo: they're kept in the uplink's settings (KV "settings".band,
// set with POST /settings { band: { progress, admin, hub } }) or the BAND_PROGRESS / BAND_ADMIN / BAND_HUB variables.
export async function sheetIds(env) {
  let b = {};
  if (env.KV) { const s = await env.KV.get("settings", "json"); b = (s && s.band) || {}; }
  const ids = { progress: env.BAND_PROGRESS || b.progress, admin: env.BAND_ADMIN || b.admin, hub: env.BAND_HUB || b.hub, etiquette: env.BAND_ETIQUETTE || b.etiquette };
  return ids.progress && ids.admin ? ids : null;
}
export const validSheetId = (x) => /^[A-Za-z0-9_-]{30,80}$/.test(String(x || ""));
export const BLOCKS = ["1st Block", "3rd Block", "4th Block", "6th Block", "7th Block"];
export const GRADE = { "1st Block": 8, "3rd Block": 7, "4th Block": 7, "6th Block": 6, "7th Block": 6 };
const ENSEMBLE = { "1st Block": "8th Grade Band", "3rd Block": "7th Grade Band", "4th Block": "7th Grade Band", "6th Block": "6th Grade Intermediate Band", "7th Block": "6th Grade Beginning Band" };
const STALL_DAYS = 14;

export async function bandReady(env) {
  if (!env.GOOGLE_REFRESH_TOKEN || !env.GOOGLE_CLIENT_ID || !(await sheetIds(env))) return false;
  try { return /spreadsheets/.test(await googleScopes(env)); } catch { return false; }
}

async function needIds(env) {
  const ids = await sheetIds(env);
  if (!ids) throw new Error("The band sheets aren't set on the uplink yet.");
  return ids;
}

export async function batch(env, id, ranges) {
  const token = await googleAccessToken(env);
  const q = ranges.map((r) => "ranges=" + encodeURIComponent(r)).join("&");
  const r = await fetch(`https://sheets.googleapis.com/v4/spreadsheets/${id}/values:batchGet?${q}&valueRenderOption=FORMATTED_VALUE`, { headers: { Authorization: "Bearer " + token } });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) {
    const msg = (j.error && j.error.message) || "HTTP " + r.status;
    throw new Error(/insufficient|scope|not been used|disabled/i.test(msg) ? "Band sheets aren't allowed yet: reconnect Google with Sheets access." : "Sheets: " + msg);
  }
  return (j.valueRanges || []).map((v) => v.values || []);
}

// Keep Google's copy of the band spreadsheets warm (worker 2.21). The first band question after a quiet spell took
// ~12 s while Google reloaded the big sheets; reading one cell of each every few minutes keeps them loaded.
// Nothing is kept: Mat's rule is that band data is read fresh and never stored.
// For the self-check: throws if the progress sheet can't be read.
export async function bandCheck(env) {
  const ids = await sheetIds(env);
  if (!ids) return false;
  await batch(env, ids.progress, ["A1"]);
  return true;
}

export async function bandWarm(env) {
  const ids = await sheetIds(env);
  if (!ids) return 0;
  const list = [ids.progress, ids.admin, ids.hub, ids.etiquette].filter(Boolean);
  await Promise.all(list.map((id) => batch(env, id, ["A1"]).catch(() => null)));
  return list.length;
}

// "Last, First" → "First Last"
export const nice = (n) => { const [l, f] = String(n || "").split(",").map((x) => x.trim()); return f ? f + " " + l : l; };
const key = (n) => String(n || "").toLowerCase().replace(/\s+/g, " ").trim();
const parseDate = (s) => { const t = Date.parse(String(s || "").trim()); return Number.isFinite(t) ? t : NaN; };

// "3rd", "third", "7th grade" → the blocks it means
export function blocksFor(s) {
  const t = String(s || "").toLowerCase();
  if (!t) return BLOCKS;
  const grade = /(6|six)(th)? ?grade/.test(t) ? 6 : /(7|seven)(th)? ?grade/.test(t) ? 7 : /(8|eigh)(th)? ?grade/.test(t) ? 8 : 0;
  if (grade) return BLOCKS.filter((b) => GRADE[b] === grade);
  const n = /\b(1|first)/.test(t) ? "1st" : /\b(3|third)/.test(t) ? "3rd" : /\b(4|fourth)/.test(t) ? "4th" : /\b(6|sixth)/.test(t) ? "6th" : /\b(7|seventh)/.test(t) ? "7th" : "";
  return n ? [n + " Block"] : BLOCKS;
}

// The quarter Mat is in and each grade's target: { name, ends, targets: { 6: n, 7: n, 8: n } }
export function currentQuarter(rows, now = Date.now()) {
  const qs = rows.filter((r) => /^Q\d/.test(String(r[0] || ""))).map((r) => ({ name: r[0], ends: r[1], t: parseDate(r[1]), targets: { 6: Number(r[2]) || 0, 7: Number(r[3]) || 0, 8: Number(r[4]) || 0 } }));
  return qs.find((q) => q.t + 86400000 > now) || qs[qs.length - 1] || null;
}

export async function passoffs(env, blockText, now = Date.now()) {
  const { progress: PROGRESS, admin: ADMIN } = await needIds(env);
  const blocks = blocksFor(blockText);
  const [targets, ...tabs] = await batch(env, PROGRESS, ["Pass-Off Targets!A1:E20", ...blocks.map((b) => `'${b}'!A2:C80`)]);
  const [log, live] = await batch(env, ADMIN, ["Pass-Off Log!A2:D4000", "Live Responses!A2:K600"]);
  const q = currentQuarter(targets, now);
  const last = new Map();
  for (const r of log) { const t = parseDate(r[0]); if (Number.isFinite(t) && t > (last.get(key(r[1])) || 0)) last.set(key(r[1]), t); }
  const out = [];
  if (q) out.push(`Quarter ${q.name.replace(/^Q/, "")} ends ${q.ends}. Targets: 6th grade ${q.targets[6]}, 7th grade ${q.targets[7]}, 8th grade ${q.targets[8]} pass-offs.`);
  blocks.forEach((b, i) => {
    const kids = (tabs[i] || []).filter((r) => r[0] && /,/.test(r[0])).map((r) => ({ name: r[0], inst: r[1] || "", total: Number(r[2]) || 0 }));
    if (!kids.length) { out.push(`${b}: no students found.`); return; }
    const target = q ? q.targets[GRADE[b]] : 0;
    const behind = kids.filter((k) => target && k.total < target).sort((a, b2) => a.total - b2.total);
    const close = behind.filter((k) => target - k.total <= 3);
    const stalled = kids.filter((k) => { const t = last.get(key(k.name)); return !t || now - t > STALL_DAYS * 86400000; });
    const avg = Math.round(kids.reduce((s, k) => s + k.total, 0) / kids.length);
    const top = [...kids].sort((a, b2) => b2.total - a.total).slice(0, 3);
    let line = `${b} (${ENSEMBLE[b]}, ${kids.length} students): average ${avg}; ${kids.length - behind.length} at or past the target of ${target}.`;
    line += `\n  Most: ${top.map((k) => nice(k.name) + " " + k.total).join(", ")}.`;
    if (behind.length) line += `\n  Behind (${behind.length}): ${behind.slice(0, blocks.length > 2 ? 8 : 40).map((k) => nice(k.name) + " " + k.total).join(", ")}${behind.length > (blocks.length > 2 ? 8 : 40) ? ", …" : ""}.`;
    if (close.length) line += `\n  Within 3 of the target: ${close.map((k) => nice(k.name)).join(", ")}.`;
    if (stalled.length) line += `\n  Stalled (no dated pass-off in ${STALL_DAYS} days): ${stalled.length}${stalled.length <= 15 || blocks.length <= 2 ? ": " + stalled.map((k) => nice(k.name)).join(", ") : ""}.`;
    out.push(line);
  });
  const names = new Set(blocks.flatMap((b, i) => (tabs[i] || []).map((r) => key(r[0]))));
  const pending = live.filter((r) => r[1] && !String(r[7] || "").trim() && names.has(key(r[1])));
  out.push(pending.length ? `Video pass-offs waiting for review (${pending.length}): ` + pending.slice(0, 20).map((r) => nice(r[1]) + " (" + String(r[10] || r[3] || r[4] || "").split("(")[0].trim() + ")").join(", ") + "." : "No video pass-offs waiting for review.");
  return out.join("\n");
}

// Chair order and instruments. instrument filters ("trumpet"), block narrows to that block's grade.
export async function roster(env, blockText, instrument) {
  const { progress: PROGRESS, admin: ADMIN } = await needIds(env);
  const blocks = blocksFor(blockText);
  const grades = [...new Set(blocks.map((b) => GRADE[b]))];
  const [[pc], [ro]] = await Promise.all([batch(env, PROGRESS, ["Part Copier Roster!A3:J200"]), batch(env, ADMIN, ["Roster!A2:C400"])]);
  const blockOf = new Map(ro.map((r) => [key(r[0]), r[2]]));
  const cols = { 8: 0, 7: 4, 6: 8 };
  const inst = String(instrument || "").toLowerCase().replace(/s$/, "").trim();
  const out = [];
  for (const g of grades) {
    const c = cols[g];
    const gb = blocks.filter((b) => GRADE[b] === g), mark = gb.length > 1;
    let list = pc.slice(1).map((r) => ({ name: r[c], inst: r[c + 1] || "", chair: g === 6 ? "" : r[c + 2] || "" })).filter((x) => x.name && /,/.test(x.name));
    if (!mark) list = list.filter((x) => gb.includes(blockOf.get(key(x.name)) || "") || !blockOf.has(key(x.name)));
    if (inst) list = list.filter((x) => x.inst.toLowerCase().includes(inst) || (inst.startsWith("perc") && /perc|drum|mallet/i.test(x.inst)));
    const byInst = new Map();
    for (const x of list) { if (!byInst.has(x.inst)) byInst.set(x.inst, []); byInst.get(x.inst).push(x); }
    const lines = [];
    for (const [i, xs] of byInst) {
      xs.sort((a, b) => (Number(a.chair) || 99) - (Number(b.chair) || 99));
      lines.push(`  ${i} (${xs.length}): ` + xs.map((x) => (x.chair ? x.chair + ". " : "") + nice(x.name) + (mark ? " [" + (blockOf.get(key(x.name)) || "?") + "]" : "")).join(", "));
    }
    out.push(`${g}th grade · ${gb.join(" + ")}${g === 6 ? " (no chair placements yet)" : ""}:\n` + (lines.length ? lines.join("\n") : "  nobody matched."));
  }
  return out.join("\n");
}

const openTasks = (list, id) => { const t = list.filter((c) => c[0] === id && c[1] && !/^true$/i.test(c[3] || "")).map((c) => c[1]); return t.length ? `. Not checked off yet: ${t.slice(0, 8).join("; ")}` : ""; };
export async function events(env, now = Date.now()) {
  const { admin: ADMIN, hub: HUB } = await needIds(env);
  const [[ev, list = []], [imp]] = await Promise.all([HUB ? batch(env, HUB, ["Events!A2:H100", "Checklist!A2:E600"]) : [[], []], batch(env, ADMIN, ["Important Dates!A2:C100"])]);
  const day = 86400000;
  const up = ev.filter((r) => r[1] && parseDate(r[2]) + day > now).sort((a, b) => parseDate(a[2]) - parseDate(b[2]))
    .map((r) => `- ${r[1]}: ${r[2]}${r[3] ? ", call time " + r[3] : ""}${r[4] ? ", starts " + r[4] : ""}${r[5] ? ", " + r[5] : ""}${r[6] ? " (" + r[6] + ")" : ""}${r[7] ? ". Notes: " + String(r[7]).slice(0, 200) : ""}${openTasks(list, r[0])}`);
  const dates = imp.filter((r) => r[0] && parseDate(r[1]) + day > now).map((r) => `- ${r[0]}: ${String(r[1]).split(" ")[0]}${r[2] ? " (" + r[2] + ")" : ""}`);
  return "Upcoming band events (Raven Band Hub):\n" + (up.length ? up.join("\n") : "None listed.") + "\nImportant dates (Band Ninja):\n" + (dates.length ? dates.join("\n") : "None listed.");
}

// One lookup for TARS: { topic, block, instrument } → text
export async function bandLookup(env, t, now = Date.now()) {
  const topic = String(t.topic || "").toLowerCase();
  if (/pass|belt|stall|behind|video|progress/.test(topic)) return await passoffs(env, t.block, now);
  if (/roster|chair|seat|who|instrument|section/.test(topic)) return await roster(env, t.block, t.instrument);
  if (/event|concert|date|today|deadline|calendar/.test(topic)) return await events(env, now);
  throw new Error("Unknown band topic " + topic + " (use passoffs, roster or events).");
}
