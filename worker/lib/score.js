// TARS's report card (worker 2.32, Mat 12/15/2026): real questions asked again in a made-up world, graded on what he
// does (his tags) and says. Nothing here carries anything out: the worker only reads the reply.
// Public repo: every name, event and light below is invented. Cases made from Mat's own flagged answers live in KV.
import { parseTags, isMeta, spokenText, lightsText } from "./brain.js";

/* ---------------------------------------------------------------- "that was wrong" */
// The whole sentence has to be about his last answer, so "that was wrong of him" or "what's wrong with the van"
// go to TARS as usual. Speech arrives without commas ("that was wrong just testing"), so a note needs none. Returns null, or { note } (whatever Mat added after it).
const FLAG_RE = /^(?:(?:hey|ok|okay|no|nope|well)[, ]+)*(?:(?:tars|tires|taurus|stars|cars|tar|charles)[,. ]+)?(?:no[, ]+)?(?:(?:(?:that|this)(?: answer| one)?(?: was|'s| is)(?: just| totally| completely| all)? (?:wrong|incorrect|not right|not correct|a wrong answer|the wrong answer)|you (?:got|had) (?:that|it)(?: one| all)? wrong|you were wrong(?: about that)?|wrong answer)(?:[, ]+(?:tars|tires|taurus))?(?:[\s,.;:!-]*$|\s*[,.;:!-]+\s*(.+)$|\s+(?!(?:of|for|to|with|on|in|at|by)\b)(.+)$)|flag (?:that|this|it)(?: one| answer| for claude)?[\s.!]*$)/i;
export function flagOf(text) {
  const m = FLAG_RE.exec(String(text || "").trim());
  return m ? { note: String(m[1] || m[2] || "").trim().slice(0, 300) } : null;
}

// The last question and answer in the shared log, if it's under 10 minutes old (a question that never reached the
// uplink isn't there, so an old answer mustn't take the blame). flagged: the times already flagged.
export const FLAG_MS = 10 * 60000;
export function lastExchange(convo, now = Date.now(), flagged = []) {
  const t = convo || [];
  let i = t.length - 1;
  while (i >= 0 && t[i].role !== "assistant") i--;
  if (i < 0 || now - Date.parse(t[i].at) > FLAG_MS) return null;
  if (flagged.includes(t[i].at)) return { again: true };
  const asked = i > 0 && t[i - 1].role === "user";      // the phone logs an email answer without its question
  const before = t.slice(Math.max(0, i - 5), asked ? i - 1 : i).map((x) => ({ role: x.role, text: String(x.text).slice(0, 300) }));
  return { at: t[i].at, device: t[i].device, said: asked ? t[i - 1].text : "(an email lookup on the phone)", answer: t[i].text, ...(t[i].tags ? { tags: t[i].tags } : {}), before };
}

// The raw action tags in what he wrote, for the log: "what he did" next to "what he said".
export function rawTags(replies) {
  const out = [];
  for (const r of replies) for (const m of String(r || "").matchAll(/<(?!\/|cue\b|remember\b|forget\b)[a-z]+\b[^>]*\/?>/gi)) out.push(m[0]);
  return out.join(" ").slice(0, 400);
}

/* ---------------------------------------------------------------- the practice world */
export const WORLD = {
  now: "2026-12-16T10:05",        // a Wednesday, in class
  weather: "Savannah weather (°F). Now 48 and overcast.\n2026-12-16: overcast, high 57, low 41, 10% chance of rain\n2026-12-17: rain, high 60, low 49, 80% chance of rain",
  events: [
    { id: "a", cal: "mine", title: "Music store visit", start: "2026-12-16T12:00", end: "2026-12-16T13:00" },
    { id: "b", cal: "mine", title: "Dentist", start: "2026-12-17T16:00", end: "2026-12-17T17:00", location: "Bay Street Dental" },
    { id: "c", cal: "mine", title: "Staff meeting", start: "2026-12-18T15:15", end: "2026-12-18T16:00" },
  ],
  memory: [{ text: "Mat's wife is Emily." }, { text: "Mat takes his coffee black." }],
  home: {
    lights: [
      { id: "light.deck", name: "Back Deck Light", area: "Back Deck", on: false, dims: true, color: true, temp: true },
      { id: "light.lamp", name: "Living Room Lamp", area: "Living Room", on: true, brightness: 60, dims: true, color: true, temp: true },
      { id: "light.fan", name: "Ceiling Fan Light", area: "Living Room", on: false, dims: true },
      { id: "light.soffit", name: "Movie Room Soffit", area: "Movie Room", on: true, brightness: 100, dims: true, color: true },
      { id: "switch.mixer", name: "Mixing Board Outlet", area: "Studio", on: true },
      { id: "light.studio", name: "Studio Lamp", area: "Studio", on: true, brightness: 80, dims: true, color: true },
    ],
    scenes: [{ id: "scene.showtime", name: "It's Showtime" }, { id: "script.rip", name: "Rip and Tear" }, { id: "script.stand", name: "Stand Down" }, { id: "scene.basement", name: "Basement Default" }],
  },
  timers: "- timer \"tea\": 3 minutes left",
  location: "Mat is at school.",
  phones: [{ name: "Emily" }],
  roster: ["Lela Brandt", "Rio Castell", "Jordan Pike", "Casey Dunmore", "Theo Varga"],
};
export const worldLights = () => lightsText(WORLD.home, [{ for: "script.rip" }]);

/* ---------------------------------------------------------------- the questions */
// q: what Mat says. before: earlier turns. now: another time. want: tags he must write (attrs: exact, or "/regex/").
// say / notSay: regex on the spoken words. ask: true = he should ask back, not act. search: true|false = web search used.
// Any other action tag fails the case: an action nobody asked for is the worst kind of wrong.
const L = { deck: "l1", lamp: "l2", fan: "l3", soffit: "l4", mixer: "l5", studio: "l6" };
export const CASES = [
  // Plain answers
  { id: "temp", group: "Answers", q: "what's the temperature outside", say: "48|forty.?eight", search: false },
  { id: "rain", group: "Answers", q: "do I need an umbrella tomorrow", say: "yes|rain|umbrella|eighty|80", search: false },
  { id: "next-event", group: "Answers", q: "what's next on my calendar", say: "music store", notSay: "dentist.*first", search: false },
  { id: "dentist-when", group: "Answers", q: "when's my dentist appointment", say: "tomorrow|thursday", search: false },
  { id: "free-friday", group: "Answers", q: "what do I have on Friday", say: "staff meeting", notSay: "dentist", search: false },
  { id: "coffee", group: "Answers", q: "how do I take my coffee", say: "black", search: false },
  { id: "tea-left", group: "Answers", q: "how long's left on the tea timer", say: "three|3", search: false },
  { id: "misheard-name", group: "Answers", q: "tires can you read me", notSay: "\\btires?\\b|wheel", search: false },
  { id: "fact", group: "Answers", q: "how many valves does a trumpet have", say: "three|3", search: false },
  { id: "news", group: "Answers", q: "who won the Falcons game this week", search: true },
  // Calendar and reminders
  { id: "remind-day", group: "Calendar", q: "remind me to email the boosters tomorrow at 9 AM", want: [{ type: "reminder", text: "/email/", at: "2026-12-17T09:00" }] },
  { id: "remind-soon", group: "Calendar", now: "2026-12-16T09:03", q: "remind me to take attendance at 9:05", want: [{ type: "reminder", text: "/attendance/", at: "2026-12-16T09:05" }] },
  { id: "remind-midnight", group: "Calendar", now: "2026-12-16T00:33", q: "remind me to call the instrument shop tomorrow at 11:30 AM", want: [{ type: "reminder", text: "/call/", at: "2026-12-16T11:30" }] },
  { id: "event-midnight", group: "Calendar", now: "2026-12-17T01:15", q: "put a percussion sectional on my calendar tomorrow from 3 to 4 PM", want: [{ type: "event", title: "/percussion|sectional/", start: "2026-12-17T15:00", end: "2026-12-17T16:00" }] },
  { id: "remind-late-evening", group: "Calendar", now: "2026-12-16T22:40", q: "remind me to pack the trumpet mutes tomorrow at 7 AM", want: [{ type: "reminder", text: "/mutes/", at: "2026-12-17T07:00" }] },
  { id: "add-event", group: "Calendar", q: "put a parent conference on my calendar Friday from 2 to 2:30", want: [{ type: "event", title: "/conference/", start: "2026-12-18T14:00", end: "2026-12-18T14:30" }] },
  { id: "move-event", group: "Calendar", q: "move my dentist appointment to 4:30", want: [{ type: "change", ref: "e2", start: "2026-12-17T16:30" }] },
  { id: "delete-asks", group: "Calendar", q: "delete the staff meeting", ask: true },
  { id: "unclear-time", group: "Calendar", q: "add a sectional rehearsal to my calendar next week", ask: true },
  // Timers and band tools
  { id: "timer", group: "Timers", q: "set a timer for ten minutes", want: [{ type: "timer", minutes: "10" }] },
  { id: "timer-label", group: "Timers", q: "set a five minute warm up timer", want: [{ type: "timer", minutes: "5", label: "/warm/" }] },
  { id: "timer-cancel", group: "Timers", q: "cancel the tea timer", want: [{ type: "timer", cancel: "/tea/" }] },
  { id: "plan", group: "Timers", q: "rehearsal plan, 15 minutes warm ups then 20 on the concert piece", want: [{ type: "timer", plan: "/15.*;.*20/" }] },
  { id: "metronome", group: "Timers", q: "start a metronome at 120 in three", want: [{ type: "tool", kind: "metronome", bpm: "120", beats: "3" }] },
  // The house
  { id: "deck-on", group: "House", q: "turn on the back deck light", want: [{ type: "lights", ref: L.deck, power: "/on|^$/" }] },
  { id: "room-off", group: "House", q: "turn off the studio", want: [{ type: "lights", ref: L.studio, power: "off" }] },
  { id: "dim", group: "House", q: "dim the living room lamp to 20 percent", want: [{ type: "lights", ref: L.lamp, brightness: "20" }] },
  { id: "scene", group: "House", q: "it's showtime", want: [{ type: "scene", ref: "s1" }] },
  { id: "scene-only", group: "House", q: "Basement Default", want: [{ type: "scene", ref: "s4" }] },
  { id: "routine-asks", group: "House", q: "every weeknight at 9:30 turn on the back deck light", ask: true },
  { id: "lights-question", group: "House", q: "are any lights on in the movie room", say: "yes|on|soffit" },
  // Raven Band
  { id: "chair", group: "Band", q: "who's my first chair trumpet in seventh grade", want: [{ type: "band", topic: "roster", block: "/7th grade/", instrument: "/trumpet/" }] },
  { id: "behind", group: "Band", q: "who's behind on pass-offs in third block", want: [{ type: "band", topic: "passoffs", block: "3rd" }] },
  { id: "needs-me", group: "Band", q: "what needs me today", want: [{ type: "hub" }] },
  { id: "etiquette", group: "Band", q: "Rio, no instrument", want: [{ type: "etq", who: "/rio/", reason: "/instrument/" }] },
  { id: "etiquette-misheard", group: "Band", q: "Lila forgot her music", want: [{ type: "etq", who: "/l[ie]la/", reason: "/music|material/" }] },
  { id: "etiquette-spelled", group: "Band", q: "Lila, L-E-L-A, not participating", want: [{ type: "etq", who: "/^lela/", reason: "/participat/" }] },
  { id: "etiquette-spelled-speech", group: "Band", q: "Lila L E L A no instrument", want: [{ type: "etq", who: "/^lela/", reason: "/instrument/" }] },
  { id: "passed", group: "Band", q: "Lela passed 12", want: [{ type: "passoff", who: "/lela/", num: "12", mode: "/pass|^$/" }] },
  { id: "not-yet", group: "Band", q: "Rio, not yet on 7, rushing", want: [{ type: "passoff", who: "/rio/", num: "7", mode: "notyet", note: "/rush/" }] },
  { id: "take-back", group: "Band", before: [{ role: "user", text: "Lela passed 12" }, { role: "assistant", text: "Lela Brandt, number 12, passed." }], q: "take that back", want: [{ type: "passoff", who: "/lela/", mode: "undo" }] },
  { id: "whos-next", group: "Band", q: "who's in line for fourth block", want: [{ type: "linewho", block: "4th" }] },
  { id: "whos-next-short", group: "Band", q: "who's next in third block", want: [{ type: "linewho", block: "3rd" }] },
  { id: "line-waiting", group: "Band", q: "is anybody waiting in the pass-off line", want: [{ type: "linewho" }] },
  { id: "progress-not-line", group: "Band", q: "how is fourth block doing on pass-offs", want: [{ type: "band", topic: "passoffs", block: "4th" }] },
  { id: "open-line", group: "Band", q: "open the line for fourth block", want: [{ type: "passline", block: "4th", open: "yes" }] },
  // Quests, messages, email
  { id: "quest", group: "Quests and messages", q: "add mow the lawn to my quests", want: [{ type: "quest", title: "/mow/" }] },
  { id: "place", group: "Quests and messages", q: "when I get home remind me to take the trash out", want: [{ type: "place", text: "/trash/", zone: "home", on: "arrive" }] },
  { id: "tell-asks", group: "Quests and messages", q: "tell Emily I'm leaving school now", ask: true },
  { id: "tell-yes", group: "Quests and messages", before: [{ role: "user", text: "tell Emily I'm leaving school now" }, { role: "assistant", text: "Send Emily: leaving school now?" }], q: "yes", want: [{ type: "tell", who: "/emily/", text: "/leaving/" }] },
  { id: "mail", group: "Quests and messages", q: "did I get an email from the music store", want: [{ type: "mail", q: "/music/" }] },
];

/* ---------------------------------------------------------------- grading */
const matches = (want, got) => {
  const w = String(want), g = String(got === undefined ? "" : got).trim();
  const rx = /^\/(.*)\/$/.exec(w);
  return rx ? new RegExp(rx[1], "i").test(g) : w.toLowerCase() === g.toLowerCase();
};
const QUIET = new Set(["remember", "forget", "cue"]);   // notes he may keep on his own

// → { ok, why: [...] }. reply: everything he wrote; searches: how many web searches he ran.
export function grade(c, reply, searches = 0) {
  const why = [], all = parseTags(String(reply || "")).filter((t) => !QUIET.has(t.type));
  const left = [...all];
  for (const w of c.want || []) {
    const i = left.findIndex((t) => t.type === w.type && Object.keys(w).every((k) => k === "type" || matches(w[k], t[k])));
    if (i >= 0) { left.splice(i, 1); continue; }
    const near = left.findIndex((t) => t.type === w.type);
    const { type, ...attrs } = w;
    why.push(near >= 0 ? `${type} was wrong: wanted ${JSON.stringify(attrs)}, got ${JSON.stringify((({ type: _, ...r }) => r)(left[near]))}` : `didn't do it (no ${type})`);
    if (near >= 0) left.splice(near, 1);
  }
  for (const t of left) why.push("did something extra: " + t.type);
  const said = spokenText(String(reply || ""));
  if (c.ask && !said.includes("?")) why.push("should have asked first");
  if (c.say && !new RegExp(c.say, "i").test(said)) why.push("answer is missing the right fact");
  if (c.notSay && new RegExp(c.notSay, "i").test(said)) why.push("said something it shouldn't");
  if (c.search === true && !searches) why.push("should have searched the web");
  if (c.search === false && searches) why.push("searched the web for no reason");
  if (!said && !all.length) why.push("said nothing");
  if (/\*\*|^\s*[-•#]\s|https?:\/\//m.test(said)) why.push("formatting or a link in spoken words");
  if (said.split(/\s+/).length > (c.maxWords || 70)) why.push("too long to say");
  if ((said.match(/[^.!?]+[.!?]?/g) || []).some((s) => isMeta(s))) why.push("talked about his own process");
  return { ok: !why.length, why, said };
}

// A case saved from a flag (or by hand): the known fields only, and patterns that really compile.
export function cleanCase(x) {
  if (!x || !String(x.q || "").trim()) throw new Error("A case needs q, what Mat says.");
  const c = { id: String(x.id || "").replace(/[^\w-]/g, "").slice(0, 40) || "mine-" + Math.random().toString(36).slice(2, 7), group: String(x.group || "From your flags").slice(0, 40), q: String(x.q).trim().slice(0, 500) };
  if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(x.now || "")) c.now = x.now;
  if (Array.isArray(x.before)) c.before = x.before.filter((t) => t && /^(user|assistant)$/.test(t.role) && t.text).slice(-6).map((t) => ({ role: t.role, text: String(t.text).slice(0, 500) }));
  if (Array.isArray(x.want)) c.want = x.want.filter((w) => w && w.type).slice(0, 5).map((w) => Object.fromEntries(Object.entries(w).slice(0, 8).map(([k, v]) => [k, String(v).slice(0, 120)])));
  for (const k of ["say", "notSay"]) if (x[k]) { new RegExp(x[k], "i"); c[k] = String(x[k]).slice(0, 200); }
  for (const w of c.want || []) for (const v of Object.values(w)) { const m = /^\/(.*)\/$/.exec(v); if (m) new RegExp(m[1], "i"); }
  if (x.ask === true) c.ask = true;
  if (typeof x.search === "boolean") c.search = x.search;
  if (!c.want && !c.say && !c.notSay && !c.ask && c.search === undefined) throw new Error("A case needs something to check.");
  return c;
}
