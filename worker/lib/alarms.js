// Timers and reminders TARS keeps on the uplink. The cron (every minute) sends each one as a phone
// notification when it's due (Android mirrors it to the watch). A timer set from the watch rings on the
// watch itself, so the uplink only keeps it for the status ("how long's left?") and doesn't notify.
//
// KV "alarms": [{ id, kind: "timer"|"reminder", text, at (ms), device, set (ms) }]

import { toWall, fmtWall } from "./ics.js";

const KEY = "alarms";
const MAX = 40;

async function load(env) {
  if (!env.KV) return [];
  const v = await env.KV.get(KEY, "json");
  return Array.isArray(v) ? v : [];
}
async function save(env, items) {
  if (env.KV) await env.KV.put(KEY, JSON.stringify(items));
}

// "2026-12-14T15:15" in Mat's time zone → UTC milliseconds (DST-safe: corrects twice).
export function wallToUtc(wall, tz) {
  const guess = Date.parse(wall.length === 16 ? wall + ":00Z" : wall + "Z");
  if (!Number.isFinite(guess)) return NaN;
  let t = guess;
  for (let i = 0; i < 2; i++) {
    const w = toWall(new Date(t), tz).getTime();
    t += guess - w;
  }
  return t;
}

export async function listAlarms(env) {
  const now = Date.now();
  return (await load(env)).filter((a) => a.at > now - 5 * 60000).sort((a, b) => a.at - b.at);
}

// { kind, text, at (ms) | minutes | seconds, device } → the saved item
export async function addAlarm(env, x) {
  const kind = x.kind === "reminder" ? "reminder" : "timer";
  let at = Number(x.at);
  if (!Number.isFinite(at)) {
    const secs = (Number(x.minutes) || 0) * 60 + (Number(x.seconds) || 0) + (Number(x.hours) || 0) * 3600;
    if (!(secs > 0)) throw new Error("No length for the timer.");
    at = Date.now() + secs * 1000;
  }
  if (at < Date.now() - 60000) throw new Error("That time has already passed.");
  if (at > Date.now() + 366 * 86400000) throw new Error("That's more than a year away.");
  const item = { id: Math.random().toString(36).slice(2, 8), kind, text: String(x.text || "").trim().slice(0, 120), at, device: String(x.device || "phone").slice(0, 20), set: Date.now() };
  const items = (await listAlarms(env)).concat(item).sort((a, b) => a.at - b.at).slice(-MAX);
  await save(env, items);
  return item;
}

// match: "all", "timer" (every timer), "last", or words from the label. Returns what was removed.
export async function cancelAlarms(env, match, kind = "timer") {
  const items = await listAlarms(env);
  const m = String(match || "").toLowerCase().trim();
  let gone;
  if (!m || m === "last") {
    const mine = items.filter((a) => a.kind === kind).sort((a, b) => b.set - a.set);
    gone = mine.slice(0, 1);
  } else if (m === "all" || m === kind || m === kind + "s") {
    gone = items.filter((a) => a.kind === kind);
  } else {
    const words = m.split(/\W+/).filter((w) => w.length > 1 && !["the", "timer", "reminder", "my"].includes(w));
    gone = items.filter((a) => words.length && words.some((w) => a.text.toLowerCase().includes(w)));
    if (!gone.length) { const byId = items.find((a) => a.id === m); if (byId) gone = [byId]; }
  }
  if (gone.length) await save(env, items.filter((a) => !gone.includes(a)));
  return gone;
}

// A reminder that moved or was deleted on the calendar: drop its alert (exact text, kind reminder).
export async function dropReminder(env, text) {
  const t = String(text || "").toLowerCase().trim();
  if (!t) return 0;
  const items = await listAlarms(env);
  const keep = items.filter((a) => !(a.kind === "reminder" && a.text.toLowerCase().trim() === t));
  if (keep.length !== items.length) await save(env, keep);
  return items.length - keep.length;
}

// Takes out everything due before `until` (ms) and returns it (the caller fires them).
export async function takeDue(env, until) {
  const items = await load(env);
  const due = items.filter((a) => a.at <= until);
  if (due.length) await save(env, items.filter((a) => a.at > until));
  return due;
}

const clock = (ms, tz) => {
  const w = fmtWall(toWall(new Date(ms), tz)).slice(11, 16);
  const [h, m] = w.split(":").map(Number);
  return ((h % 12) || 12) + ":" + String(m).padStart(2, "0") + (h < 12 ? " AM" : " PM");
};
export function leftText(ms) {
  const s = Math.max(0, Math.round(ms / 1000));
  if (s < 60) return s + " second" + (s === 1 ? "" : "s");
  const m = Math.round(s / 60);
  if (m < 60) return m + " minute" + (m === 1 ? "" : "s");
  const h = Math.floor(m / 60), r = m % 60;
  return h + " hour" + (h === 1 ? "" : "s") + (r ? " " + r + " minute" + (r === 1 ? "" : "s") : "");
}

// For the status block.
export function alarmsText(items, tz, now = Date.now()) {
  if (!items.length) return "None running.";
  return items.map((a) => a.kind === "timer"
    ? `- Timer${a.text ? " (" + a.text + ")" : ""}: ${leftText(a.at - now)} left, ends ${clock(a.at, tz)}${a.device === "watch" ? ", ringing on the watch" : ""}`
    : `- Reminder: ${a.text || "reminder"}, ${fmtWall(toWall(new Date(a.at), tz)).slice(0, 10)} at ${clock(a.at, tz)}`).join("\n");
}

// The notification for one that's due.
export function alarmMessage(a) {
  if (a.kind === "timer") return { title: "TARS · Timer", body: (a.text ? a.text.charAt(0).toUpperCase() + a.text.slice(1) + ": t" : "T") + "ime's up.", tag: "timer-" + a.id, url: "./" };
  return { title: "TARS · Reminder", body: a.text || "You asked me to remind you.", tag: "reminder-" + a.id, url: "./" };
}
