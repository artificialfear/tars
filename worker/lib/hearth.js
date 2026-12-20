// Ember (worker 2.42): keeping up with Mat's people. Each person has a lantern and five hearts that drain
// as time passes since he last called, texted or saw them; Emily has her own card (date night, little surprises,
// her birthday and their anniversary). Everything lives in KV "hearth"; names are never in this repo.
//
// Hearts: full right after contact, empty at twice the person's "fade" days. Overdue once the fade days pass.
// Logged from: the Ember page (taps), TARS (<saw who how/>), Tasker on Mat's phone (calls and texts, POST
// /hearth/tasker), and his calendars (an event with someone's name in it counts once it's over).

const DAY = 86400000;
export const KINDS = ["call", "text", "visit", "other"];
export const SPOUSE_KINDS = ["date", "surprise"];
const MIN_CALL_SECS = 60;          // a missed call or a pocket dial doesn't count

export const plainName = (s) => String(s || "").toLowerCase().replace(/[’]/g, "'").replace(/[^a-z0-9' ]/g, " ").replace(/\s+/g, " ").trim();

export async function getHearth(env) {
  if (!env.KV) return null;
  const raw = await env.KV.get("hearth");
  if (!raw) return null;
  try { return JSON.parse(raw); } catch { return null; }
}
export async function putHearth(env, h, put) {
  h.log = (h.log || []).slice(-200);
  if (h.seen) { const cut = Date.now() - 3 * DAY; for (const k of Object.keys(h.seen)) if (h.seen[k] < cut) delete h.seen[k]; }
  await (put ? put(env, "hearth", JSON.stringify(h)) : env.KV.put("hearth", JSON.stringify(h)));
}

// A clean person from whatever the page sent.
function cleanPerson(p, i) {
  const name = String(p.name || "").trim().slice(0, 40);
  if (!name) return null;
  const fade = Math.min(365, Math.max(1, Math.round(Number(p.fade) || 30)));
  return {
    id: String(p.id || plainName(name).replace(/ /g, "-") || "p" + i).slice(0, 24),
    name, group: p.group === "family" ? "family" : "friend", rel: String(p.rel || "").slice(0, 40), fade,
    aliases: (Array.isArray(p.aliases) ? p.aliases : []).map((a) => String(a).trim().slice(0, 30)).filter(Boolean).slice(0, 6),
    last: validAt(p.last) || null, how: KINDS.includes(p.how) ? p.how : null,
    pid: String(p.pid || "").slice(0, 24), birthday: mmdd(p.birthday), phone: cleanPhone(p.phone),
  };
}
const validAt = (v) => { const t = Date.parse(v || ""); return Number.isFinite(t) ? new Date(t).toISOString() : null; };
// A phone number for Ember's CALL / TEXT buttons (2.42.5): digits and a leading +, kept only in KV.
const cleanPhone = (v) => { const t = String(v || "").replace(/[^\d+]/g, "").replace(/(?!^)\+/g, "").slice(0, 20); return t.replace(/\D/g, "").length >= 7 ? t : null; };
const mmdd = (v) => (/^(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/.test(String(v || "")) ? String(v) : null);

export function cleanSetup(body) {
  const people = (Array.isArray(body.people) ? body.people : []).map(cleanPerson).filter(Boolean).slice(0, 40);
  const ids = new Set(); for (const p of people) { while (ids.has(p.id)) p.id += "x"; ids.add(p.id); }
  const s = body.spouse || null;
  const spouse = s && String(s.name || "").trim() ? {
    id: "spouse", name: String(s.name).trim().slice(0, 40), pid: String(s.pid || "").slice(0, 24),
    aliases: (Array.isArray(s.aliases) ? s.aliases : []).map((a) => String(a).trim().slice(0, 30)).filter(Boolean).slice(0, 6),
    date: { last: validAt(s.date && s.date.last), every: Math.max(1, Math.round(Number(s.date && s.date.every) || 14)) },
    surprise: { last: validAt(s.surprise && s.surprise.last), every: Math.max(1, Math.round(Number(s.surprise && s.surprise.every) || 30)) },
    birthday: mmdd(s.birthday), anniversary: mmdd(s.anniversary),
  } : null;
  return { people, spouse, log: [], seen: {}, v: 1 };
}

export function heartsFor(lastIso, fade, now = Date.now()) {
  if (!lastIso) return 0;
  const days = Math.max(0, (now - Date.parse(lastIso)) / DAY);
  return Math.max(0, Math.min(5, Math.ceil(5 * (1 - days / (2 * fade)))));
}
// Days since, counted in calendar days where Mat lives (2.42.3): last night at 10pm is "yesterday" the next afternoon,
// not "today" just because fewer than 24 hours have passed.
const localDate = (ms, tz) => new Intl.DateTimeFormat("en-CA", { timeZone: tz, year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(ms));
export const daysSince = (lastIso, now = Date.now(), tz = "America/New_York") => {
  if (!lastIso) return null;
  const d = (x) => Date.parse(localDate(x, tz) + "T00:00:00Z");
  return Math.max(0, Math.round((d(now) - d(Date.parse(lastIso))) / DAY));
};

// Days until the next MM-DD from a wall date "YYYY-MM-DD".
export function daysUntil(md, today) {
  if (!md) return null;
  const y = Number(today.slice(0, 4)), t = Date.UTC(y, Number(today.slice(5, 7)) - 1, Number(today.slice(8, 10)));
  let d = Date.UTC(y, Number(md.slice(0, 2)) - 1, Number(md.slice(3, 5)));
  if (d < t) d = Date.UTC(y + 1, Number(md.slice(0, 2)) - 1, Number(md.slice(3, 5)));
  return Math.round((d - t) / DAY);
}

// The board the page draws: hearts, days and overdue flags worked out here so every device agrees.
export function board(h, today, now = Date.now(), tz = "America/New_York") {
  if (!h) return { ready: false, people: [], spouse: null };
  const people = h.people.map((p) => {
    const days = daysSince(p.last, now, tz);
    return { ...p, hearts: heartsFor(p.last, p.fade, now), days, overdue: days === null || days > p.fade, birthdayIn: daysUntil(p.birthday, today) };
  });
  const sp = h.spouse;
  const meter = (m) => { const days = daysSince(m.last, now, tz); return { ...m, hearts: heartsFor(m.last, m.every, now), days, overdue: days === null || days > m.every }; };
  const spouse = sp ? { ...sp, date: meter(sp.date), surprise: meter(sp.surprise), birthdayIn: daysUntil(sp.birthday, today), anniversaryIn: daysUntil(sp.anniversary, today) } : null;
  return { ready: true, people, spouse, log: (h.log || []).slice(-40).reverse() };
}

// Who a spoken or contact name means. A name of two or more words ("Chris White") must match in full; a one-word
// name ("Chris", "Mom") matches the first word ("Chris Graham"), unless a longer name matches better.
export function whoIs(h, said) {
  const s = plainName(said);
  if (!s || !h) return null;
  const all = [...h.people, ...(h.spouse ? [{ ...h.spouse, spouse: true }] : [])];
  const names = (p) => [p.name, ...(p.aliases || [])].map(plainName).filter(Boolean);
  for (const p of all) if (names(p).includes(s)) return p;
  for (const p of all) if (names(p).some((n) => n.includes(" ") && (s.startsWith(n + " ") || s.endsWith(" " + n)))) return p;
  const first = s.split(" ")[0];
  const hits = all.filter((p) => names(p).some((n) => !n.includes(" ") && n === first));
  return hits.length === 1 ? hits[0] : null;
}

// One contact logged. kind: call/text/visit/other, or date/surprise for the spouse. Returns {ok, who, say}.
export function logContact(h, { who, how, at, via = "app", secs }) {
  const p = typeof who === "object" ? who : whoIs(h, who);
  if (!p) return { ok: false, say: `${String(who || "That").slice(0, 40)} isn't in Ember.` };
  const when = validAt(at) || new Date().toISOString();
  if (Date.parse(when) > Date.now() + 5 * 60000) return { ok: false, say: "That's in the future." };
  if (p.spouse || p.id === "spouse") {
    const kind = SPOUSE_KINDS.includes(how) ? how : null;
    if (!kind) return { ok: false, skip: true, who: h.spouse.name, say: "" };        // calls and texts with Emily don't count
    const m = h.spouse[kind];
    if (!m.last || Date.parse(when) > Date.parse(m.last)) m.last = when;
    h.log.push({ at: when, id: "spouse", name: h.spouse.name, how: kind, via });
    return { ok: true, who: h.spouse.name, spouse: true, how: kind };
  }
  if (how === "call" && secs !== undefined && Number(secs) < MIN_CALL_SECS) return { ok: false, skip: true, who: p.name, say: "" };
  const person = h.people.find((x) => x.id === p.id);
  const kind = KINDS.includes(how) ? how : "other";
  if (!person.last || Date.parse(when) >= Date.parse(person.last)) { person.last = when; person.how = kind; }
  h.log.push({ at: when, id: person.id, name: person.name, how: kind, via });
  return { ok: true, who: person.name, how: kind };
}

// Undo the newest log entry for someone (or the newest of all): their "last" goes back to the one before.
export function undoLast(h, id) {
  const i = (() => { for (let k = h.log.length - 1; k >= 0; k--) if (!id || h.log[k].id === id) return k; return -1; })();
  if (i < 0) return null;
  const [e] = h.log.splice(i, 1);
  const prev = h.log.filter((x) => x.id === e.id && (e.id !== "spouse" || x.how === e.how)).sort((a, b) => a.at.localeCompare(b.at)).pop();
  if (e.id === "spouse") h.spouse[e.how].last = prev ? prev.at : (h.spouse[e.how].seed || null);
  else { const p = h.people.find((x) => x.id === e.id); if (p) { p.last = prev ? prev.at : (p.seed || null); p.how = prev ? prev.how : null; } }
  return e;
}

// Calendar events that are over and name someone: logged once each (key = event id + start).
const SOCIAL = /\b(with|w\/|and|&|visit|visiting|see|seeing|meet|meeting|lunch|dinner|breakfast|brunch|coffee|drinks?|movie|movies|hang|hangout|party|game night|over)\b/i;
const SKIP_EVENT = /\b(call|text|email|e-mail|remind|reminder|birthday|bday|anniversary)\b/i;
export function fromCalendar(h, events, nowWall, now = Date.now()) {
  const done = [];
  h.seen = h.seen || {};
  for (const e of events || []) {
    if (e.allDay || !e.end || e.end > nowWall || SKIP_EVENT.test(e.title || "")) continue;
    const key = (e.id || e.title) + "@" + e.start;
    if (h.seen[key]) continue;
    const t = plainName(e.title);
    const hits = [];
    if (h.spouse && /\bdate( night)?\b/.test(t) && !/\bup ?date|due date|save the date\b/.test(t)) hits.push({ who: { ...h.spouse, spouse: true }, how: "date" });
    // The name as written (capitalized), in a social event ("Lunch with Mom", "Dinner at Mom's", "Movie w/ Chris White"):
    // a teacher's "Mark tests" or "Grade with Jon's sheet" shouldn't count.
    const social = SOCIAL.test(e.title || "");
    for (const p of h.people) {
      const names = [p.name, ...(p.aliases || [])].map((n) => String(n).trim()).filter(Boolean);
      const at = (n) => new RegExp("(^|[^A-Za-z])" + n.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "('s|’s)?(?![A-Za-z])").exec(e.title || "");
      const m = names.map(at).find(Boolean);
      if (m && (social || m[2])) hits.push({ who: p, how: "visit" });
    }
    // "Chris White" shouldn't also count for "Chris"
    const kept = hits.filter((x) => !hits.some((y) => y !== x && !x.who.spouse && !y.who.spouse && plainName(y.who.name).length > plainName(x.who.name).length && plainName(y.who.name).startsWith(plainName(x.who.name) + " ")));
    if (!kept.length) continue;
    h.seen[key] = now;
    const at = new Date(Date.parse(e.endUtc || "") || now).toISOString();
    for (const k of kept) { const r = logContact(h, { who: k.who, how: k.how, at, via: "calendar" }); if (r.ok) done.push(r.who + " (" + e.title + ")"); }
  }
  return done;
}

// For TARS: who's on Ember, as text. Emily's card only when he asks about her (withSpouse).
export function hearthText(b, { withSpouse = false } = {}) {
  if (!b || !b.ready) return "Ember isn't set up yet.";
  const ago = (d) => (d === null ? "no contact logged" : d === 0 ? "today" : d === 1 ? "yesterday" : d + " days ago");
  const lines = [...b.people].sort((a, c) => a.hearts - c.hearts || (c.days || 999) - (a.days || 999))
    .map((p) => `- ${p.name}${p.rel ? " (" + p.rel + ")" : ""}: ${p.hearts}/5 hearts, last ${ago(p.days)}${p.how ? " (" + p.how + ")" : ""}${p.overdue ? ", OVERDUE (fades after " + p.fade + " days)" : ""}${p.birthday ? ", birthday " + bdayText(p) : ""}`);
  let out = "PEOPLE (dimmest first):\n" + lines.join("\n");
  if (withSpouse && b.spouse) {
    const s = b.spouse;
    out += `\n\n${s.name.toUpperCase()} (his wife; private, only because he asked):\n- Date night: last ${ago(s.date.days)}, aim every ${s.date.every} days${s.date.overdue ? ", OVERDUE" : ""}\n- Little surprise or gift: last ${ago(s.surprise.days)}, aim every ${s.surprise.every} days${s.surprise.overdue ? ", OVERDUE" : ""}`
      + (s.birthdayIn !== null ? `\n- Birthday in ${s.birthdayIn} days` : "") + (s.anniversaryIn !== null ? `\n- Anniversary in ${s.anniversaryIn} days` : "");
  }
  return out;
}

const MONTHS = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];
export const bdayDate = (md) => (md ? MONTHS[Number(md.slice(0, 2)) - 1] + " " + Number(md.slice(3, 5)) : "");
const bdayText = (p) => bdayDate(p.birthday) + (p.birthdayIn === 0 ? " (TODAY)" : p.birthdayIn === 1 ? " (tomorrow)" : p.birthdayIn <= 30 ? " (in " + p.birthdayIn + " days)" : "");

// Birthdays coming up (not the spouse's: hers stays on her private card). Used for notifications a week ahead,
// the day before and the day of, and by the morning briefing (today and tomorrow).
export function birthdaysSoon(b, days = [7, 1, 0]) {
  if (!b || !b.ready) return [];
  return b.people.filter((p) => p.birthday && days.includes(p.birthdayIn)).map((p) => ({ id: p.id, name: p.name, in: p.birthdayIn }));
}
export function birthdayLine(list) {
  return list.map((x) => x.in === 0 ? `It's ${x.name}'s birthday today.` : x.in === 1 ? `${x.name}'s birthday is tomorrow.` : `${x.name}'s birthday is in ${x.in} days.`).join(" ");
}

// The dimmest lantern for the evening wrap-up (never the spouse).
export function dimmest(b) {
  if (!b || !b.ready) return null;
  const o = b.people.filter((p) => p.overdue).sort((a, c) => a.hearts - c.hearts || (c.days || 999) - (a.days || 999));
  return o[0] || null;
}

// A quiet phone notification about Emily's card, at most every 3 days, never spoken.
export function spouseNudge(b, lastNudge, now = Date.now()) {
  const s = b && b.spouse;
  if (!s || (lastNudge && now - lastNudge < 3 * DAY)) return null;
  const parts = [];
  if (s.birthdayIn !== null && s.birthdayIn <= 14 && s.birthdayIn > 0) parts.push(`${s.name}'s birthday is in ${s.birthdayIn} day${s.birthdayIn === 1 ? "" : "s"}.`);
  if (s.anniversaryIn !== null && s.anniversaryIn <= 14 && s.anniversaryIn > 0) parts.push(`Your anniversary is in ${s.anniversaryIn} day${s.anniversaryIn === 1 ? "" : "s"}.`);
  if (s.date.overdue) parts.push(s.date.days === null ? "No date night logged yet." : `Date night was ${s.date.days} days ago.`);
  if (s.surprise.overdue) parts.push(s.surprise.days === null ? "No little surprise logged yet." : `Last little surprise was ${s.surprise.days} days ago.`);
  return parts.length ? parts.join(" ") : null;
}
