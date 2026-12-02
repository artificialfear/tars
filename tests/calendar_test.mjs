// Run: node tests/calendar_test.mjs
import fs from "fs";
const src = fs.readFileSync(new URL("../worker/worker.js", import.meta.url), "utf8") + "\nexport { calendarEvents };\n";
fs.writeFileSync("/tmp/worker_test.mjs", src);
const { calendarEvents } = await import("/tmp/worker_test.mjs");
const ics = fs.readFileSync(new URL("./fixture.ics", import.meta.url), "utf8");
const now = new Date("2026-12-02T01:30:00Z"); // = Tue Dec 1, 8:30 PM Eastern
const ev = calendarEvents(ics, "America/New_York", now, 8);
for (const e of ev) console.log(e.start.padEnd(17), e.allDay ? "(all day)" : "         ", e.title, e.location ? "@ " + e.location : "");
let fail = 0;
const has = (start, title) => ev.some((e) => e.start === start && e.title === title);
const check = (c, m) => { console.log((c ? "PASS " : "FAIL ") + m); if (!c) fail++; };
check(has("2026-12-01T16:00", "Jazz rehearsal"), "today's earlier event still listed (whole day window)");
check(!ev.some((e) => e.start === "2026-12-03T16:00"), "EXDATE removes Dec 3 rehearsal");
check(has("2026-12-08T17:00", "Jazz rehearsal (moved)") && !has("2026-12-08T16:00", "Jazz rehearsal"), "override moves Dec 8 rehearsal");
check(has("2026-12-04T09:00", "Dentist"), "UTC time converted to Eastern");
check(has("2026-12-05", "Winter concert"), "all-day event");
check(has("2026-12-03T15:30", "Faculty meeting"), "monthly first Thursday");
check(!ev.some((e) => e.title === "Ended series"), "COUNT-limited series ended");
check(!ev.some((e) => e.title === "Cancelled thing"), "cancelled event dropped");
check(has("2026-12-03T07:30", "Morning duty") && !has("2026-12-04T07:30", "Morning duty"), "UNTIL respected");
check(ev.find((e) => e.location).location === "Band room, STEM Academy", "escaped comma in location");
check(!ev.some((e) => e.title === "ignore me"), "VALARM ignored");
check(!ev.some((e) => e.start >= "2026-12-09"), "window ends after 8 days");
console.log(fail ? fail + " FAILED" : "ALL PASSED"); process.exit(fail ? 1 : 0);
