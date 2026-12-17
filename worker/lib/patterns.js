// "Anything I should know?" (worker 2.37, Mat 12/16/2026): what the band's records show across the last weeks, worked out here
// so TARS only has to say it. Read fresh from the sheets when Mat asks, never stored, never spoken unprompted.
//   Rehearsal Etiquette tracker: this week's marks ('<n>th Block'!A5:G, codes in J:K). Hub "Etiquette Archive": earlier weeks by day.
import { sheetIds, batch, nice, currentQuarter, BLOCKS, GRADE } from "./band.js";

const DAY = 86400000, WEEKS = 4, REPEAT = 3,   // twice is listed too when nobody has three
  QUIET_DAYS = 14;
const key = (n) => String(n || "").toLowerCase().replace(/\s+/g, " ").trim();
const utc = (ymd) => Date.parse(ymd + "T12:00:00Z");
const ymdOf = (t) => new Date(t).toISOString().slice(0, 10);
const MON = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];
const short = (ymd) => MON[Number(ymd.slice(5, 7)) - 1] + " " + Number(ymd.slice(8, 10));
export const sheetDay = (s) => { const t = String(s || "").trim(); if (/^\d{4}-\d{2}-\d{2}/.test(t)) return t.slice(0, 10); const m = /^(\d{1,2})\/(\d{1,2})\/(\d{4})/.exec(t); if (m) return `${m[3]}-${m[1].padStart(2, "0")}-${m[2].padStart(2, "0")}`; const d = Date.parse(t + " 12:00 UTC"); return Number.isFinite(d) ? ymdOf(d) : ""; };
// The Friday of the school week a day belongs to (Saturday and Sunday: the week just ended).
export const fridayOf = (ymd) => { const w = new Date(utc(ymd)).getUTCDay(); return ymdOf(utc(ymd) + (w === 0 ? -2 : w === 6 ? -1 : 5 - w) * DAY); };

// Every mark as { who, block, code, day }. tabs: { "1st Block": rows from A5:G } for this week.
export function etqMarks(archive, tabs, today) {
  const out = [], week = fridayOf(today), filed = new Set(archive.filter((r) => sheetDay(r[0]) === week).map((r) => String(r[1]).slice(0, 3)));
  const add = (friday, block, who, cells) => cells.forEach((c, i) => {
    const day = ymdOf(utc(friday) + (i - 4) * DAY); if (day > today) return;
    for (const code of new Set(String(c || "").toUpperCase().match(/\b[A-Z]{2,4}\b/g) || [])) out.push({ who, block, code, day });
  });
  for (const r of archive) { const f = sheetDay(r[0]); if (f && r[3]) add(f, String(r[1]).slice(0, 3), r[3], [4, 5, 6, 7, 8].map((i) => r[i])); }
  for (const [b, rows] of Object.entries(tabs)) if (!filed.has(b.slice(0, 3))) for (const r of rows || []) if (/,/.test(r[0] || "")) add(week, b.slice(0, 3), r[0], [2, 3, 4, 5, 6].map((i) => r[i]));
  return out;
}
// The same thing again and again: three or more in four weeks, most first.
export function etqRepeats(marks, names, today, least = REPEAT) {
  const from = ymdOf(utc(today) - WEEKS * 7 * DAY), by = new Map();
  for (const m of marks) { if (m.day < from) continue; const k = key(m.who) + "|" + m.code; if (!by.has(k)) by.set(k, { ...m, days: new Set() }); by.get(k).days.add(m.day); }
  return [...by.values()].filter((x) => x.days.size >= least).map((x) => ({ who: nice(x.who), block: x.block, what: (names[x.code] || x.code).toLowerCase(), n: x.days.size, last: [...x.days].sort().pop() }))
    .sort((a, b) => b.n - a.n || (a.last < b.last ? 1 : -1));
}
export function quietBlocks(log, today) {
  const t0 = utc(today), out = [];
  for (const b of BLOCKS) {
    const ages = log.filter((r) => String(r[2] || "").slice(0, 3) === b.slice(0, 3)).map((r) => sheetDay(r[0])).filter((d) => d && d <= today).map((d) => ({ d, age: (t0 - utc(d)) / DAY }));
    if (!ages.length) continue;
    const now = ages.filter((x) => x.age < QUIET_DAYS).length, was = ages.filter((x) => x.age >= QUIET_DAYS && x.age < QUIET_DAYS * 2).length;
    if (!now) out.push(`${b}: no pass-offs in two weeks (the last was ${short(ages.map((x) => x.d).sort().pop())}).`);
    else if (was >= 8 && now < was * 0.4) out.push(`${b}: pass-offs dropped to ${now} in the last two weeks, from ${was} in the two before.`);
  }
  return out;
}
export function oldNotes(notes, today) {
  const old = (notes || []).filter((n) => !n.done && n.day && (utc(today) - utc(n.day)) / DAY >= 7);
  return old.length ? `Rehearsal notes still open after a week or more (${old.length}): ` + old.slice(0, 4).map((n) => `${n.piece ? n.piece + ", " : ""}${n.text} (${short(n.day)})`).join("; ") + "." : "";
}

export async function patterns(env, { today, notes = [], now = Date.now() }) {
  const ids = await sheetIds(env); if (!ids) throw new Error("The band sheets aren't set on the uplink yet.");
  const miss = [], soft = (what, p) => p.catch((e) => { miss.push(what); return null; });
  const [prog, adm, hub, etq] = await Promise.all([
    soft("pass-off progress", batch(env, ids.progress, ["Pass-Off Targets!A1:E20", ...BLOCKS.map((b) => `'${b}'!A2:C80`)])),
    soft("the pass-off log", batch(env, ids.admin, ["Pass-Off Log!A2:D6000", "Live Responses!A2:K600"])),
    ids.hub ? soft("etiquette history", batch(env, ids.hub, ["Etiquette Archive!A2:K9000", "Events!A2:H100", "Checklist!A2:E600"])) : null,
    ids.etiquette ? soft("this week's etiquette", batch(env, ids.etiquette, [...BLOCKS.map((b) => `'${b}'!A5:G80`), "'1st Block'!J5:K20"])) : null,
  ]);
  const out = [];
  if (hub || etq) {
    const tabs = {}, names = { NI: "No Instrument", MM: "Missing Materials/Music", NP: "Not Participating" };
    if (etq) { BLOCKS.forEach((b, i) => { tabs[b] = etq[i]; }); for (const r of etq[5] || []) if (/^[A-Z]{2,4}$/.test(String(r[0] || "").trim()) && r[1]) names[r[0].trim()] = r[1]; }
    const marks = etqMarks((hub && hub[0]) || [], tabs, today), reps = etqRepeats(marks, names, today);
    const twice = reps.length ? [] : etqRepeats(marks, names, today, 2);
    const each = (xs) => xs.slice(0, 8).map((r) => `${r.who} (${r.block} block), ${r.what}, ${r.n} times, last ${short(r.last)}`).join("; ");
    out.push(reps.length ? `Same etiquette mark three or more times in four weeks (${reps.length}): ` + each(reps) + "." : "Etiquette: nobody has the same mark three times in four weeks." + (twice.length ? ` Twice, so worth watching (${twice.length}): ${each(twice)}.` : ""));
  }
  if (adm) {
    out.push(...quietBlocks(adm[0], today));
    const wait = adm[1].filter((r) => r[1] && !String(r[7] || "").trim()).map((r) => sheetDay(String(r[0]).split(" ")[0])).filter(Boolean).sort();
    if (wait.length && (utc(today) - utc(wait[0])) / DAY >= 5) out.push(`Video pass-offs waiting for review: ${wait.length}, the oldest since ${short(wait[0])}.`);
  }
  if (prog) {
    const q = currentQuarter(prog[0], now), end = q && sheetDay(q.ends), left = end ? Math.round((utc(end) - utc(today)) / DAY) : 99;
    if (q && left >= 0 && left <= 21) {
      const rows = BLOCKS.map((b, i) => { const kids = (prog[i + 1] || []).filter((r) => /,/.test(r[0] || "")), t = q.targets[GRADE[b]], n = kids.filter((r) => (Number(r[2]) || 0) < t).length; return n && t ? `${b} ${n} of ${kids.length}` : ""; }).filter(Boolean);
      if (rows.length) out.push(`Quarter ${q.name.replace(/^Q/, "")} ends in ${left} days (${short(end)}). Still short of the pass-off target: ${rows.join(", ")}.`);
    }
  }
  if (hub) {
    for (const e of hub[1]) {
      const d = sheetDay(e[2]), days = d ? (utc(d) - utc(today)) / DAY : -1; if (days < 0 || days > 21) continue;
      const late = hub[2].filter((c) => c[0] === e[0] && !/^true$/i.test(c[3] || "") && sheetDay(c[2]) && sheetDay(c[2]) < today).map((c) => c[1]);
      if (late.length) out.push(`${e[1]} is ${short(d)} and these are past due on its checklist: ${late.slice(0, 5).join("; ")}.`);
    }
  }
  const old = oldNotes(notes, today); if (old) out.push(old);
  if (miss.length) out.push("Couldn't read: " + miss.join(", ") + ".");
  return out.join("\n");
}
export const patternsIntro = "[What the band's records show over the last few weeks, worked out just now. If nothing here stands out, say so in one line. Answer from it in at most three sentences, worst first, then offer one next step.]\n";

// The band's show: events, what's left on their checklists, and the pieces on the program (titles only, no students).
export async function readShow(env) {
  const ids = await sheetIds(env); if (!ids || !ids.hub) return null;
  const [ev, prog, list, lgpe] = await batch(env, ids.hub, ["Events!A2:H100", "Program!A2:F400", "Checklist!A2:E600", "LGPE Pieces!A2:E100"]);
  return {
    at: Date.now(),
    events: ev.filter((r) => r[1] && sheetDay(r[2])).map((r) => ({ name: r[1], date: sheetDay(r[2]), call: r[3] || "", start: r[4] || "", place: r[5] || "", open: list.filter((c) => c[0] === r[0] && c[1] && !/^true$/i.test(c[3] || "")).map((c) => String(c[1]).slice(0, 80)) })).slice(-20),
    pieces: [...new Set([...lgpe.map((r) => r[1]), ...prog.slice().reverse().map((r) => r[3])].filter(Boolean).map((x) => String(x).slice(0, 60)))].slice(0, 40),
  };
}
