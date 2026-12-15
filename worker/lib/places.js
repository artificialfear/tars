// Place reminders (worker 2.23): "remind me to grab the music stands when I get to school", "…when I leave
// school", "…when I get home". Kept in KV "places"; the minute cron's arrival check fires them on a zone change
// (Home Assistant's person.mat: home, school, not_home). They expire after three weeks if never triggered.

const KEY = "places";
const KEEP_MS = 21 * 86400000;
export const PLACE_ZONES = ["home", "school"];

const norm = (z) => String(z || "").toLowerCase().trim();

export async function listPlaces(env) {
  if (!env.KV) return [];
  const items = (await env.KV.get(KEY, "json").catch(() => null)) || [];
  const now = Date.now();
  return items.filter((p) => p && now - p.set < KEEP_MS);
}
async function save(env, items) { await env.KV.put(KEY, JSON.stringify(items)); }

export function cleanPlace(x) {
  const text = String(x.text || "").replace(/\s+/g, " ").trim().slice(0, 140);
  const zone = norm(x.zone || x.place);
  const on = norm(x.on || x.when) === "leave" ? "leave" : "arrive";
  if (!text || !PLACE_ZONES.includes(zone)) return null;
  return { id: Math.random().toString(36).slice(2, 8), text, zone, on, set: Date.now() };
}

export async function addPlace(env, x) {
  const p = cleanPlace(x);
  if (!p) throw new Error("A place reminder needs what to remind and where (home or school).");
  const items = await listPlaces(env);
  await save(env, [...items.filter((q) => !(q.text.toLowerCase() === p.text.toLowerCase() && q.zone === p.zone && q.on === p.on)), p].slice(-30));
  return p;
}

// "stands", "all", or an id. Returns what was removed.
export async function cancelPlace(env, match) {
  const items = await listPlaces(env);
  const m = norm(match);
  let gone;
  if (!m || m === "all") gone = items;
  else {
    const words = m.split(/\W+/).filter((w) => w.length > 2 && !["the", "reminder", "remind", "when", "get"].includes(w));
    gone = items.filter((p) => p.id === m || (words.length && words.some((w) => p.text.toLowerCase().includes(w))));
  }
  if (gone.length) await save(env, items.filter((p) => !gone.includes(p)));
  return gone;
}

// Mat went from zone `from` to zone `to`: the reminders that go off now (and they're removed).
export async function firePlaces(env, from, to) {
  const items = await listPlaces(env);
  const f = norm(from), t = norm(to);
  const due = items.filter((p) => (p.on === "arrive" && p.zone === t) || (p.on === "leave" && p.zone === f && f !== t));
  if (due.length) await save(env, items.filter((p) => !due.includes(p)));
  return due;
}

export function placesText(items) {
  return items.map((p) => `- When he ${p.on === "leave" ? "leaves" : "gets"} ${p.zone === "home" ? (p.on === "leave" ? "home" : "home") : (p.on === "leave" ? "school" : "to school")}: ${p.text}`).join("\n");
}

export const placeMessage = (p) => ({ title: "TARS · Reminder", body: p.text.charAt(0).toUpperCase() + p.text.slice(1), tag: "place-" + p.id, url: "./" });
