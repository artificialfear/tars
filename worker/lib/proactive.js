// TARS speaking first: helpers for the cron's proactive notifications.
//   Leave-by: for a timed event with a location in the next few hours, notify when it's time to go
//     (drive time from where Mat is now, plus a buffer). Places are found with OpenStreetMap's Nominatim
//     and driving time with the OSRM route service; both are free, keyless, and have no live traffic,
//     so the drive time gets a 15% pad.
//   Important email: new unread messages matching Mat's watch list (a Gmail search).
//   Welcome home: a short note when Mat's phone arrives home.
// The cron in worker.js decides when each runs; this file only does the work.

import { km } from "./routines.js";

const UA = "TARS-uplink/1.0 (personal assistant; https://artificialfear.github.io/tars/)";
export const DEFAULT_MAIL_WATCH = 'is:unread newer_than:2d -category:promotions -category:social (from:sccpss.com OR subject:(shipped OR "out for delivery" OR delivered OR "has arrived"))';

// Where a calendar location is: { lat, lon } or null. Cached for 30 days in KV (one Nominatim call per place).
export async function geocode(env, place, near) {
  const q = String(place || "").trim();
  if (!q || q.length < 3) return null;
  const k = "geo:" + q.toLowerCase().replace(/\s+/g, " ").slice(0, 200);
  if (env.KV) { const c = await env.KV.get(k, "json"); if (c) return c.lat === null ? null : c; }
  const params = new URLSearchParams({ q, format: "jsonv2", limit: "1", countrycodes: "us" });
  // Prefer places around Savannah (a bounding box, not a hard limit).
  if (near) params.set("viewbox", [near.lon - 0.6, near.lat + 0.45, near.lon + 0.6, near.lat - 0.45].join(","));
  const r = await fetch("https://nominatim.openstreetmap.org/search?" + params, { headers: { "User-Agent": UA, Referer: "https://artificialfear.github.io/tars/", Accept: "application/json" } });
  if (!r.ok) throw new Error("Nominatim " + r.status);
  const j = await r.json();
  const hit = Array.isArray(j) && j[0] ? { lat: Number(j[0].lat), lon: Number(j[0].lon) } : { lat: null, lon: null };
  if (env.KV) await env.KV.put(k, JSON.stringify(hit), { expirationTtl: 30 * 86400 });
  return hit.lat === null ? null : hit;
}

// Minutes of driving from a to b (OSRM, padded 15% for traffic), or null.
export async function driveMinutes(a, b) {
  const r = await fetch(`https://router.project-osrm.org/route/v1/driving/${a.lon},${a.lat};${b.lon},${b.lat}?overview=false`, { headers: { "User-Agent": UA } });
  if (!r.ok) return null;
  const j = await r.json();
  const s = j.routes && j.routes[0] && j.routes[0].duration;
  return Number.isFinite(s) ? Math.ceil((s / 60) * 1.15) : null;
}

// Events worth a leave-by notice: timed, with a location, starting 10 minutes to 3 hours from now.
// Times are wall-clock strings; nowWallMs is "now" read the same way (wall time as if it were UTC).
export function leaveCandidates(events, nowWallMs) {
  return events.filter((e) => !e.allDay && e.location && String(e.location).trim().length > 2 && /T\d{2}:\d{2}/.test(e.start))
    .map((e) => ({ ...e, startMs: Date.parse(e.start.slice(0, 16) + ":00Z") }))
    .filter((e) => e.startMs - nowWallMs > 10 * 60000 && e.startMs - nowWallMs < 3 * 3600000);
}

export function leaveMessage(e, minutes, startClock) {
  const where = String(e.location).split(",")[0].trim();
  return {
    title: "TARS · Time to go",
    body: `${e.title} at ${startClock}${where ? ", " + where : ""}. About ${minutes} minute${minutes === 1 ? "" : "s"} away. Leave now.`,
    tag: "leave-" + String(e.id || e.title).slice(0, 40),
    url: "./",
  };
}

// The leave-by decision for one event: "send", "wait", or "skip" (already there / too close to bother).
export function leaveDecision({ startMs, nowMs, drive, bufferMin, distanceKm }) {
  if (drive === null || !Number.isFinite(drive)) return "skip";
  if (distanceKm !== null && distanceKm !== undefined && distanceKm < 0.5) return "skip";
  if (drive < 5) return "skip";
  return nowMs >= startMs - (drive + bufferMin) * 60000 ? "send" : "wait";
}

export function mailMessage(list) {
  if (list.length === 1) {
    const m = list[0];
    return { title: "TARS · Email from " + shortFrom(m.from), body: m.subject || "(no subject)", tag: "mail-" + m.id, url: "./" };
  }
  return { title: "TARS · " + list.length + " emails worth a look", body: list.slice(0, 4).map((m) => shortFrom(m.from) + ": " + (m.subject || "(no subject)")).join(" · "), tag: "mail", url: "./" };
}
export const shortFrom = (f) => String(f || "").replace(/<[^>]*>/g, "").replace(/"/g, "").trim().split(/\s+/).slice(0, 3).join(" ") || "someone";

// Welcome home: "Welcome back. Rehearsal tomorrow at 8. 61 and clear." (no Claude call, no cost)
const HELLOS = ["Welcome back.", "You're home. Systems nominal.", "Crew member returned to base.", "Welcome home. I kept the lights company.", "Home again. Good."];
export function welcomeMessage({ nextEvent, weatherNow, pick = Math.random() }) {
  const parts = [HELLOS[Math.floor(pick * HELLOS.length) % HELLOS.length]];
  if (nextEvent) parts.push(nextEvent);
  if (weatherNow) parts.push(weatherNow);
  return { title: "TARS", body: parts.join(" "), tag: "welcome", url: "./" };
}

export { km };
