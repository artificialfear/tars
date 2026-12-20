// Run: node tests/hearth_test.mjs   (Ember: hearts, names, logging, Tasker, calendar, TARS tags; made-up people)
import worker from "../worker/worker.js";
import * as H from "../worker/lib/hearth.js";
import * as B from "../worker/lib/brain.js";

let fail = 0;
const check = (c, m) => { console.log((c ? "PASS " : "FAIL ") + m); if (!c) fail++; };
const DAY = 86400000, now = Date.now(), ago = (d) => new Date(now - d * DAY).toISOString();

const SETUP = {
  people: [
    { id: "mom", name: "Mom", group: "family", fade: 7, last: ago(22), aliases: ["Mum", "Mother"] },
    { id: "chris", name: "Chris", group: "family", rel: "brother", fade: 14, last: ago(10) },
    { id: "jon", name: "Jon", group: "family", fade: 14, last: ago(22) },
    { id: "kev", name: "Kevin", fade: 30, last: ago(40) },
    { id: "cw", name: "Chris White", fade: 30, last: ago(1) },
    { id: "sam", name: "Sam", fade: 30, last: null },
  ],
  spouse: { name: "Emily", date: { last: ago(21), every: 14 }, surprise: { last: ago(60), every: 30 }, birthday: "03-15", anniversary: "06-23" },
};

// ---- pure parts
const h = H.cleanSetup(SETUP);
check(H.heartsFor(ago(0), 7) === 5 && H.heartsFor(ago(7), 7) === 3 && H.heartsFor(ago(14), 7) === 0 && H.heartsFor(null, 7) === 0, "hearts: full, half-way, empty at twice the fade");
const b = H.board(h, "2026-12-18");
const by = (id) => b.people.find((p) => p.id === id);
check(by("mom").overdue && by("mom").hearts === 0 && !by("chris").overdue && by("chris").hearts === 4 && by("sam").days === null && by("sam").overdue, "board: overdue and hearts per person");
check(b.spouse.date.overdue && b.spouse.surprise.overdue && b.spouse.birthdayIn === 87 && b.spouse.anniversaryIn === 187, "board: the spouse's card and countdowns");
check(H.daysUntil("12-18", "2026-12-18") === 0 && H.daysUntil("01-01", "2026-12-18") === 14, "countdown wraps into next year");
check(H.whoIs(h, "Chris Graham").id === "chris" && H.whoIs(h, "Chris White").id === "cw" && H.whoIs(h, "chris").id === "chris" && H.whoIs(h, "Mom").id === "mom" && H.whoIs(h, "mum").id === "mom", "names: contact names and aliases");
check(H.whoIs(h, "Kevin Von De Example").id === "kev" && H.whoIs(h, "Emily Graham").id === "spouse" && H.whoIs(h, "Pat Nobody") === null && H.whoIs(h, "White") === null, "names: first word, the spouse, strangers");

let r = H.logContact(h, { who: "Jon", how: "call" });
check(r.ok && h.people.find((p) => p.id === "jon").how === "call" && H.board(h, "2026-12-18").people.find((p) => p.id === "jon").hearts === 5, "log a call: hearts refill");
r = H.logContact(h, { who: "Kevin Von De Example", how: "call", secs: 20 });
check(!r.ok && r.skip && H.board(h, "x").people.find((p) => p.id === "kev").days === 40, "a 20-second call doesn't count");
r = H.logContact(h, { who: "Emily Graham", how: "call", secs: 600 });
check(!r.ok && r.skip, "calls with the spouse don't count for anything");
r = H.logContact(h, { who: "Emily", how: "date" });
check(r.ok && r.spouse && H.board(h, "2026-12-18").spouse.date.hearts === 5, "date night logs on her card");
r = H.logContact(h, { who: "Mom", how: "visit", at: ago(30) });
check(r.ok && H.board(h, "x").people.find((p) => p.id === "mom").days === 22, "an older visit doesn't replace a newer contact");
check(!H.logContact(h, { who: "Mom", how: "call", at: new Date(now + DAY).toISOString() }).ok, "no future logs");
const e = H.undoLast(h, "jon");
check(e && e.id === "jon" && H.board(h, "x").people.find((p) => p.id === "jon").days === 22 || h.people.find((p) => p.id === "jon").last === null, "undo puts the last contact back");

// calendar days, not 24-hour blocks: 10pm last night is "yesterday" at 1:30pm today
check(H.daysSince("2026-12-19T03:00:00.000Z", Date.parse("2026-12-19T18:30:00Z"), "America/New_York") === 1 && H.daysSince("2026-12-19T15:00:00.000Z", Date.parse("2026-12-19T18:30:00Z"), "America/New_York") === 0, "days since: last night is yesterday, this morning is today");
check(H.daysSince("2026-11-26T17:00:00.000Z", Date.parse("2026-12-19T18:30:00Z")) === 23, "days since: Thanksgiving was 23 days ago");

// birthdays
const hb = H.cleanSetup({ people: [{ id: "a", name: "Ann", birthday: "12-25" }, { id: "b", name: "Bo", birthday: "12-19" }, { id: "c", name: "Cy", birthday: "13-01" }, { id: "d", name: "Di", birthday: "12-18" }] });
const bb = H.board(hb, "2026-12-18");
check(bb.people[0].birthdayIn === 7 && bb.people[1].birthdayIn === 1 && bb.people[2].birthday === null || bb.people[2].birthdayIn === null, "birthdays: countdowns");
check(H.birthdayLine(H.birthdaysSoon(bb)) === "Ann's birthday is in 7 days. Bo's birthday is tomorrow. It's Di's birthday today.", "birthdays: a week, the day before, the day of");
check(/Ann[^\n]*birthday December 25 \(in 7 days\)/.test(H.hearthText(bb)) && /Di[^\n]*\(TODAY\)/.test(H.hearthText(bb)), "birthdays: in TARS's list");

// calendar
const h2 = H.cleanSetup(SETUP);
const ev = (title, end, more = {}) => ({ id: title, title, start: end.slice(0, 11) + "18:00", end, allDay: false, endUtc: new Date(now - 3600000).toISOString(), ...more });
const done = H.fromCalendar(h2, [ev("Movie with Chris White", "2026-12-18T21:00"), ev("Lunch with Mom", "2026-12-18T13:00"), ev("Call Jon", "2026-12-18T12:00"), ev("Dinner w/ Kevin", "2026-12-18T23:30"), ev("Date night", "2026-12-18T20:00"), ev("Kevin's birthday", "2026-12-18T10:00"), ev("Update date", "2026-12-18T09:00"), ev("Mark the jon tests", "2026-12-18T08:00"), ev("Mark tests", "2026-12-18T08:30")], "2026-12-18T22:00");
const b2 = H.board(h2, "2026-12-18");
check(done.length === 3 && b2.people.find((p) => p.id === "cw").days === 0 && b2.people.find((p) => p.id === "chris").days === 10 && b2.people.find((p) => p.id === "mom").days === 0, "calendar: finished events with a name count (Chris White isn't Chris): " + done.join(" | "));
check(b2.people.find((p) => p.id === "jon").days === 22 && b2.people.find((p) => p.id === "kev").days === 40 && b2.spouse.date.days === 0, "calendar: not calls, birthdays or events still going; date night counts");
check(H.fromCalendar(h2, [ev("Movie with Chris White", "2026-12-18T21:00")], "2026-12-18T22:00").length === 0, "calendar: each event once");
check(H.fromCalendar(h2, [ev("Dinner at Jon's", "2026-12-18T21:30")], "2026-12-18T22:00").length === 1 && H.fromCalendar(h2, [ev("Pick up Kevin's amp", "2026-12-18T21:30")], "2026-12-18T22:00").length === 1, "calendar: someone's place counts");

// text for TARS
const t = H.hearthText(H.board(H.cleanSetup(SETUP), "2026-12-18"));
check(/^PEOPLE \(dimmest first\):\n- (Mom|Sam)/.test(t) && !/Emily|date/i.test(t), "TARS's list: dimmest first, no spouse unless asked");
check(/EMILY[\s\S]*Date night: last 21 days ago[\s\S]*Birthday in 87 days/.test(H.hearthText(H.board(H.cleanSetup(SETUP), "2026-12-18"), { withSpouse: true })), "TARS's list with her card when he asks");
check(H.dimmest(H.board(H.cleanSetup(SETUP), "2026-12-18")).id === "mom" || H.dimmest(H.board(H.cleanSetup(SETUP), "2026-12-18")).id === "sam", "dimmest lantern");
const bn = H.board(H.cleanSetup(SETUP), "2026-12-18");
check(/Date night was 21 days ago\. Last little surprise was 60 days ago\./.test(H.spouseNudge(bn, 0)) && H.spouseNudge(bn, now - DAY) === null, "spouse nudge, at most every 3 days");

// brain
check(B.parseTags('Logged. <saw who="Mom, Jon" how="call"/>')[0].type === "saw" && B.parseTags("<hearth/>")[0].type === "hearth" && B.hideTags('Noted. <saw who="Mom" how="call"/>').trim() === "Noted.", "brain reads and hides the tags");
check(/Ember/.test(B.systemPrompt({ hearth: true, home: false })) && !/Ember/.test(B.systemPrompt({ hearth: false, home: false })), "the rule only when Ember is set up");

// ---- routes
const store = new Map();
const KV = { async get(k, type) { const v = store.has(k) ? store.get(k) : null; return v !== null && type === "json" ? JSON.parse(v) : v; }, async put(k, v) { store.set(k, v); }, async delete(k) { store.delete(k); }, async list() { return { keys: [] }; } };
const env = { ACCESS_CODE: "c", ANTHROPIC_API_KEY: "a", FISH_API_KEY: "f", KV };
const ctx = { waitUntil() {} };
let claude = [];
globalThis.fetch = async (url) => {
  url = String(url);
  if (url.includes("api.anthropic.com")) return new Response(JSON.stringify({ content: [{ type: "text", text: claude.shift() || "Copy." }], usage: { input_tokens: 1, output_tokens: 1 } }));
  return new Response("{}", { status: 404 });
};
const call = async (path, body, code = "c") => {
  const res = await worker.fetch(new Request("https://u.example" + path, { method: body ? "POST" : "GET", headers: { "X-Access-Code": code, "Content-Type": "application/json" }, body: body ? JSON.stringify(body) : undefined }), env, ctx);
  return { status: res.status, j: await res.json() };
};
let q = await call("/hearth");
check(q.j.ok && q.j.ready === false, "GET before setup");
q = await call("/hearth", { setup: SETUP });
check(q.j.ready && q.j.people.length === 6 && q.j.spouse.name === "Emily", "setup");
q = await call("/hearth", { setup: { people: [] } });
check(q.j.already && q.j.people.length === 6, "setup doesn't overwrite without replace");
q = await call("/hearth", { log: { who: "Mom", how: "call" } });
check(q.j.ok && q.j.people.find((p) => p.id === "mom").hearts === 5 && q.j.log[0].via === "app", "log from the page");
q = await call("/hearth", { undo: "mom" });
check(q.j.undone && q.j.people.find((p) => p.id === "mom").days === 22, "undo from the page");
q = await call("/hearth", { person: { id: "mom", birthday: "03-04" } });
check(q.j.people.find((p) => p.id === "mom").birthday === "03-04" && q.j.people.find((p) => p.id === "mom").fade === 7 && q.j.people.find((p) => p.id === "mom").name === "Mom", "set a birthday without touching the rest");
q = await call("/hearth", { person: { id: "mom", phone: "(912) 555-0100" } });
check(q.j.people.find((p) => p.id === "mom").phone === "9125550100" && q.j.people.find((p) => p.id === "mom").birthday === "03-04", "save a phone number without touching the rest");
q = await call("/hearth", { person: { id: "mom", phone: "" } });
check(q.j.people.find((p) => p.id === "mom").phone === null, "clear a phone number");
q = await call("/hearth", { person: { name: "Riley", fade: 21 } });
check(q.j.people.some((p) => p.name === "Riley" && p.fade === 21), "add a person");
q = await call("/hearth", { remove: q.j.people.find((p) => p.name === "Riley").id });
check(!q.j.people.some((p) => p.name === "Riley"), "remove a person");
q = await call("/hearth/tasker", { who: "Chris White", kind: "call", secs: "185" });
check(q.j.ok && q.j.who === "Chris White", "Tasker: a call");
q = await call("/hearth/tasker", { who: "Jon Example", kind: "sms" });
check(q.j.ok && /text with Jon/.test(q.j.say), "Tasker: a text");
q = await call("/hearth/tasker", { who: "%CNAME", kind: "call", secs: "300" });
check(!q.j.ok && q.j.skip, "Tasker: unknown number");
q = await call("/hearth/tasker", { kind: "call", dir: "in", in: "Chris Graham", out: "Kevin Example", start: "1000", end: "1095" });
check(q.j.ok && q.j.who === "Chris", "Tasker: an incoming call picks the caller: " + q.j.say);
q = await call("/hearth/tasker", { kind: "call", dir: "%HSDir", in: "Chris Graham", out: "Kevin Example", start: "2000", end: "2400" });
check(q.j.ok && q.j.who === "Kevin", "Tasker: an outgoing call picks who he called");
q = await call("/hearth/tasker", { kind: "call", dir: "in", in: "Jon", out: "Kevin", start: "%HSStart", end: "3000" });
check(!q.j.ok && q.j.skip, "Tasker: a missed call (never picked up) doesn't count");
q = await call("/hearth/tasker", { kind: "text", who: "+1 912 555 0100" });
check(!q.j.ok && q.j.skip, "Tasker: a bare number is ignored");
q = await call("/hearth/tasker", { kind: "call", dir: "%HSDir", out: "Mom", start: "%HSStart", end: "5000" });
check(q.j.ok && q.j.who === "Mom", "Tasker: an outgoing call still counts without an Offhook time");
q = await call("/hearth/tasker", { kind: "call", dir: "in", in: "Mom", start: "%HSStart", end: "5000" });
check(!q.j.ok && /missed/.test(q.j.say), "Tasker: an incoming call without an Offhook time says why: " + q.j.say);
q = await call("/hearth?phone=1");
check(q.j.phone.length >= 5 && q.j.phone[0].incoming === true && /missed/.test(q.j.phone[0].say), "the page can see what the phone sent");
q = await call("/hearth/tasker", { who: "Mom", kind: "call", secs: "8" });
check(!q.j.ok && q.j.skip, "Tasker: too short");
check((await call("/hearth", null, "wrong")).status === 401, "needs the access code");
q = await call("/ping"); check(q.j.hearth === true, "/ping says Ember is on");

// TARS: <saw/> logs, <hearth/> looks up, Emily only when asked
claude = ['Noted. <saw who="Kevin and Mom" how="visit"/>'];
q = await call("/ask", { text: "I had lunch with Kevin and Mom", device: "watch" });
const board1 = (await call("/hearth")).j;
check(q.j.actions.some((a) => a.type === "saw" && a.ok) && board1.people.find((p) => p.id === "kev").days === 0 && board1.people.find((p) => p.id === "mom").days === 0, "TARS logs two people: " + q.j.text);
claude = ['Done. <saw who="Mabel" how="call"/>'];
q = await call("/ask", { text: "I called Mabel", device: "watch" });
check(/Correction: Mabel isn't in Ember/.test(q.j.text), "TARS: someone who isn.t there is corrected: " + JSON.stringify(q.j).slice(0, 300));
claude = ["<hearth/>", "Call Sam."];
let sent = []; const f0 = globalThis.fetch;
globalThis.fetch = async (url, o) => { if (String(url).includes("anthropic")) sent.push(JSON.parse(o.body)); return f0(url, o); };
q = await call("/ask", { text: "who should I call", device: "watch" });
const looked = JSON.stringify(sent[1] ? sent[1].messages.at(-1) : "");
check(q.j.text === "Call Sam." && /PEOPLE \(dimmest first\)/.test(looked) && !/EMILY/.test(looked), "TARS looks up the list without her card");
sent = []; claude = ['<hearth who="Emily"/>', "Three weeks."];
q = await call("/ask", { text: "when was our last date night", device: "watch" });
check(/EMILY/.test(JSON.stringify(sent[1].messages.at(-1))), "her card only when he asks about her");
globalThis.fetch = f0;

console.log(fail ? `\n${fail} FAILED` : "\nALL PASSED");
process.exit(fail ? 1 : 0);
