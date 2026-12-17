// Between-block heads-ups (worker 2.31, Mat 12/15/2026): a buzz a couple of minutes before each band class with the
// class, what's waiting in the Raven Band Hub, and any reminder due during that class.
// Block times are the agenda board's (artificialfear/agenda-board index.html DEFAULTS.schedules): keep them in step.

export const BLOCKS = {
  regular: [["1st", "07:45", "08:36"], ["3rd", "09:29", "10:20"], ["4th", "10:21", "11:13"], ["6th", "12:54", "13:45"], ["7th", "13:46", "14:30"]],
  if: [["1st", "07:45", "08:25"], ["3rd", "09:51", "10:33"], ["4th", "10:35", "11:17"], ["6th", "12:49", "13:37"], ["7th", "13:39", "14:27"]],
};
const mins = (hhmm) => { const [h, m] = hhmm.split(":").map(Number); return h * 60 + m; };

// The Instructional Focus day: Tuesday in the fall 2026 semester, Thursday from January 2027 (Mat). A saved
// settings value (0-6) wins.
export function ifDow(ymd, s) {
  const set = s && s.headsUp && Number.isInteger(s.headsUp.ifDow) ? s.headsUp.ifDow : null;
  if (set !== null) return set;
  return ymd < "2027-01-01" ? 2 : 4;
}

// The block starting `lead` minutes from now on a school weekday, or null.
export function blockStarting({ minutes, dow, ymd, s }) {
  if (dow < 1 || dow > 5) return null;
  const lead = Math.max(1, Math.min(10, Number(s && s.headsUp && s.headsUp.lead) || 2));
  const list = dow === ifDow(ymd, s) ? BLOCKS.if : BLOCKS.regular;
  const b = list.find(([, start]) => mins(start) - lead === minutes);
  return b ? { block: b[0], start: b[1], end: b[2], startMin: mins(b[1]), endMin: mins(b[2]), ifDay: list === BLOCKS.if } : null;
}

// The band class in session right now: { block: "4th", end: "11:13" }, or null (worker 2.37: his tone in class, and which class a note is about).
export function blockNow({ minutes, dow, ymd, s }) {
  if (dow < 1 || dow > 5) return null;
  const b = (dow === ifDow(ymd, s) ? BLOCKS.if : BLOCKS.regular).find(([, start, end]) => minutes >= mins(start) && minutes < mins(end));
  return b ? { block: b[0], end: clock(mins(b[2])) } : null;
}

// No band today: an all-day calendar event that says so.
export const NO_SCHOOL_RE = /\b(no school|no students|holiday|winter break|spring break|fall break|thanksgiving break|teacher work ?day|planning day|professional (learning|development) day|school closed|closed)\b/i;
export function noSchool(events) {
  return (events || []).some((e) => e.allDay && NO_SCHOOL_RE.test(String(e.title || "")));
}

const clock = (m) => { const h = Math.floor(m / 60), mm = String(m % 60).padStart(2, "0"); return ((h + 11) % 12 + 1) + ":" + mm; };

// Reminders due during the class (calendar events titled "Reminder: …", timed).
export function remindersIn(events, startMin, endMin) {
  return (events || []).filter((e) => !e.allDay && /^reminder:/i.test(String(e.title || "")) && Number.isFinite(e.wallMin) && e.wallMin >= startMin - 2 && e.wallMin < endMin)
    .map((e) => clock(e.wallMin) + " " + String(e.title).replace(/^reminder:\s*/i, ""));
}

// The notification. hub = { needs: "Needs Mat (2):\n- …", line: "2 waiting in 1st Block. …" } (either may be missing).
export function headsUpMessage(b, hub, reminders) {
  const lines = [];
  if (hub && hub.needs) {
    const items = String(hub.needs).split("\n").filter((l) => /^- /.test(l)).map((l) => l.slice(2).replace(/:\s*/, ": "));
    lines.push(items.length ? "Hub: " + items.slice(0, 3).join(" · ") : "Hub: nothing waiting.");
  }
  if (hub && hub.line) lines.push("Line: " + hub.line);
  if (reminders && reminders.length) lines.push("Reminder: " + reminders.slice(0, 3).join(" · "));
  return {
    title: "TARS · " + b.block + " Block at " + clock(b.startMin),
    body: lines.length ? lines.join("\n") : b.block + " Block is next.",
    tag: "headsup", url: "./",
  };
}
