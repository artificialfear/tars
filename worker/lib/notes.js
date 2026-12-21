// What TARS keeps from rehearsals, and his running jokes with Mat (worker 2.37, Mat 12/16/2026).
// KV "rehearsal": [{ id: "n3", at, day, piece, block, text, done }] in Mat's own words, spoken to TARS (nothing from the band sheets).
// KV "running": { score: { weather, weatherAt, flags, since }, bits: [{ id, at, text }] }
import { pieceName, mentions } from "./brain.js";

const get = async (env, k, d) => { const v = env.KV ? await env.KV.get(k, "json").catch(() => null) : null; return v === null ? d : v; };
const clean = (s, n) => String(s || "").replace(/[<>"\[\]{}]/g, "").replace(/\s+/g, " ").trim().slice(0, n).trim();
const KEEP_DONE_MS = 60 * 86400000, MAX_NOTES = 150, MAX_BITS = 40;

export const listNotes = (env) => get(env, "rehearsal", []);
// x: { piece, block, text }. block: the class in session when he said it, unless he named one. titles: the pieces on the Hub.
export async function addNote(env, x, { today, block = "", titles = [], put }) {
  const text = clean(x.text, 200); if (!text) throw new Error("no note");
  const all = await listNotes(env), now = Date.now();
  const last = [...all].reverse().find((n) => !n.done && n.piece && n.block === block && now - Date.parse(n.at) < 50 * 60000);
  const named = clean(x.piece, 80), b = (/(1st|3rd|4th|6th|7th)/.exec(String(x.block || "")) || [])[1] || block;
  const piece = named ? pieceName(named, [...titles, ...all.map((n) => n.piece).filter(Boolean)]) : last && block ? last.piece : "";
  const same = all.find((n) => !n.done && n.piece === piece && n.text.toLowerCase() === text.toLowerCase());
  if (same) return { note: same, again: true, notes: all };
  const note = { id: "n" + (Math.max(0, ...all.map((n) => Number(String(n.id).slice(1)) || 0)) + 1), at: new Date(now).toISOString(), day: today, piece, block: b, text };
  const notes = all.filter((n) => !n.done || now - Date.parse(n.done) < KEEP_DONE_MS).concat(note).slice(-MAX_NOTES);
  await put(env, "rehearsal", JSON.stringify(notes));
  return { note, notes };
}
// ids: "n3" or "n3 n4". → the notes marked fixed.
export async function doneNote(env, ids, { put }) {
  const want = String(ids || "").toLowerCase().split(/[\s,]+/), all = await listNotes(env), hit = all.filter((n) => !n.done && want.includes(n.id));
  if (hit.length) { for (const n of hit) n.done = new Date().toISOString(); await put(env, "rehearsal", JSON.stringify(all)); }
  return { done: hit, notes: all };
}

export const getRunning = (env) => get(env, "running", {});
export async function bumpScore(env, kind, { put }) {
  const r = await getRunning(env), at = new Date().toISOString(), s = (r.score = { since: at, ...(r.score || {}) });
  s[kind] = (s[kind] || 0) + 1; if (kind === "weather") s.weatherAt = at;
  await put(env, "running", JSON.stringify(r));
  return r;
}
// A moment worth bringing back. Never one with a student's name in it, and at most two a day.
export async function addBit(env, text, { roster = [], put }) {
  const t = clean(text, 160); if (t.length < 8) return { ok: false, why: "too short" };
  if (namesStudent(t, roster)) return { ok: false, why: "names a student" };
  const r = await getRunning(env), bits = r.bits || [], now = Date.now();
  if (bits.some((b) => mentions(t, b.text))) return { ok: false, why: "already kept" };
  if (bits.filter((b) => now - Date.parse(b.at) < 86400000).length >= 2) return { ok: false, why: "enough for today" };
  r.bits = bits.concat({ id: Math.random().toString(36).slice(2, 7), at: new Date(now).toISOString(), text: t }).slice(-MAX_BITS);
  await put(env, "running", JSON.stringify(r));
  return { ok: true, text: t };
}
// Does this text name a student? known: first names of Mat's own people, even if a student shares one.
export function namesStudent(text, roster = [], known = []) {
  const t = String(text || "").toLowerCase(), words = new Set(t.replace(/[^a-z' ]/g, " ").split(/\s+/).map((w) => w.replace(/'s$/, ""))), mine = new Set([...NOT_STUDENT, ...known.map((n) => String(n).toLowerCase())]);
  return roster.some((n) => { const p = String(n).toLowerCase().split(/\s+/); return p.length > 1 && (t.includes(p.join(" ")) || (words.has(p[0]) && !mine.has(p[0])) || (words.has(p[p.length - 1]) && !mine.has(p[p.length - 1]))); });
}
const NOT_STUDENT = new Set(["mat", "emily", "tars"]);      // his own household, even if a student shares the name
