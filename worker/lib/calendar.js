// Calendars through the Google Calendar API (needs the Google sign-in refresh token).
// Mat's own calendar is "mine" (Google's "primary"); extra calendars come from GCAL_EXTRA,
// e.g. "Family=family123@group.calendar.google.com,Band=abc@group.calendar.google.com".
import { googleAccessToken, addDays, addMinutes } from "./google.js";
import { toWall, fmtWall } from "./ics.js";

export function calendarList(env) {
  const list = [{ key: "mine", label: "Mine", id: "primary" }];
  for (const item of String(env.GCAL_EXTRA || "").split(",")) {
    const eq = item.indexOf("=");
    const label = eq > 0 ? item.slice(0, eq).trim() : "Shared";
    const id = (eq > 0 ? item.slice(eq + 1) : item).trim();
    if (id) list.push({ key: label.toLowerCase(), label, id });
  }
  return list;
}

export function findCalendar(env, key) {
  const k = String(key || "mine").toLowerCase().trim();
  return calendarList(env).find((c) => c.key === k || c.id === key) || null;
}

async function gcal(env, path, opts = {}) {
  const token = await googleAccessToken(env);
  const r = await fetch("https://www.googleapis.com/calendar/v3" + path, {
    ...opts,
    headers: { "Authorization": "Bearer " + token, "Content-Type": "application/json", ...(opts.headers || {}) },
  });
  const j = r.status === 204 ? {} : await r.json().catch(() => ({}));
  if (!r.ok) throw new Error("Google Calendar error " + r.status + ((j.error && j.error.message) ? ": " + j.error.message : ""));
  return j;
}

// Events from every calendar for `days` days starting today (local), with ids so they can be changed.
export async function readCalendars(env, tz, days, only) {
  const out = { events: [], errors: [] };
  const today = fmtWall(toWall(new Date(), tz), true);
  const last = addDays(today, days);
  for (const cal of calendarList(env)) {
    if (only && !only.includes(cal.key)) continue;
    const q = new URLSearchParams({
      singleEvents: "true", orderBy: "startTime", maxResults: "150", timeZone: tz,
      timeMin: new Date(Date.now() - 2 * 86400000).toISOString(),
      timeMax: new Date(Date.now() + (days + 2) * 86400000).toISOString(),
    });
    try {
      const j = await gcal(env, "/calendars/" + encodeURIComponent(cal.id) + "/events?" + q);
      for (const e of j.items || []) {
        if (e.status === "cancelled" || !e.start) continue;
        const allDay = !!e.start.date;
        const start = allDay ? e.start.date : String(e.start.dateTime).slice(0, 16);
        const end = allDay ? addDays(e.end.date, -1) : String(e.end.dateTime).slice(0, 16);
        if ((allDay ? end : end.slice(0, 10)) < today || start.slice(0, 10) >= last) continue;
        out.events.push({
          title: e.summary || "(busy)", start, end, allDay, location: e.location || "",
          id: e.id, cal: cal.key, recurring: !!e.recurringEventId,
          ...(cal.key === "mine" ? {} : { calendar: cal.label }),
        });
      }
    } catch (err) {
      out.errors.push(cal.label + ": " + err.message);
    }
  }
  out.events.sort((a, b) => a.start.localeCompare(b.start) || (b.allDay - a.allDay));
  return out;
}

function eventBody(b, tz) {
  const event = {};
  if (b.title !== undefined) event.summary = String(b.title).slice(0, 200).trim();
  if (b.location !== undefined) event.location = String(b.location).slice(0, 300);
  if (b.description) event.description = String(b.description).slice(0, 2000);
  if (b.start) {
    if (b.allDay) {
      const startDate = String(b.start).slice(0, 10);
      const endDate = b.end ? String(b.end).slice(0, 10) : startDate;
      event.start = { date: startDate };
      event.end = { date: addDays(endDate, 1) };            // Google's all-day end date is exclusive
    } else {
      const start = String(b.start).slice(0, 16) + ":00";
      const end = (b.end ? String(b.end).slice(0, 16) : addMinutes(String(b.start).slice(0, 16), b.durationMinutes || 60)) + ":00";
      event.start = { dateTime: start, timeZone: tz };
      event.end = { dateTime: end, timeZone: tz };
    }
  }
  if (b.alertMinutes !== undefined && b.alertMinutes !== null && b.alertMinutes !== "") {
    const alert = Number(b.alertMinutes);
    event.reminders = Number.isFinite(alert) && alert >= 0
      ? { useDefault: false, overrides: [{ method: "popup", minutes: Math.min(alert, 40320) }] }
      : { useDefault: true };
  }
  return event;
}

export async function addEvent(env, tz, b) {
  const cal = findCalendar(env, b.calendar);
  if (!cal) throw new Error("Unknown calendar: " + b.calendar);
  const event = eventBody(b, tz);
  if (!event.summary || !event.start) throw new Error("An event needs a title and a start.");
  if (!event.reminders) event.reminders = { useDefault: true };
  const j = await gcal(env, "/calendars/" + encodeURIComponent(cal.id) + "/events", { method: "POST", body: JSON.stringify(event) });
  return { id: j.id, link: j.htmlLink, calendar: cal.label };
}

// An event as { title, start "YYYY-MM-DDTHH:MM" (or date), allDay }, for keeping reminder alerts in step.
function wasOf(e) {
  if (!e || !e.start) return null;
  const allDay = !!e.start.date;
  return { title: e.summary || "", start: allDay ? e.start.date : String(e.start.dateTime || "").slice(0, 16), allDay };
}

export async function updateEvent(env, tz, b) {
  const cal = findCalendar(env, b.calendar);
  if (!cal || !b.id) throw new Error("Which event? (missing calendar or id)");
  const path = "/calendars/" + encodeURIComponent(cal.id) + "/events/" + encodeURIComponent(b.id);
  const patch = eventBody(b, tz);
  const cur = await gcal(env, path);
  // Moving the start without a new end keeps the event's length.
  if (patch.start && !b.end && !b.allDay) {
    if (cur.start && cur.start.dateTime && cur.end && cur.end.dateTime) {
      const mins = Math.round((new Date(cur.end.dateTime) - new Date(cur.start.dateTime)) / 60000);
      patch.end = { dateTime: addMinutes(String(b.start).slice(0, 16), mins) + ":00", timeZone: tz };
    }
  }
  const j = await gcal(env, path, { method: "PATCH", body: JSON.stringify(patch) });
  return { id: j.id, link: j.htmlLink, calendar: cal.label, before: wasOf(cur), after: wasOf(j) };
}

export async function deleteEvent(env, b) {
  const cal = findCalendar(env, b.calendar);
  if (!cal || !b.id) throw new Error("Which event? (missing calendar or id)");
  const path = "/calendars/" + encodeURIComponent(cal.id) + "/events/" + encodeURIComponent(b.id);
  const cur = await gcal(env, path).catch(() => null);
  await gcal(env, path, { method: "DELETE" });
  return { ok: true, calendar: cal.label, before: cur ? wasOf(cur) : null };
}
