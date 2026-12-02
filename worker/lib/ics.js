// iCal (.ics) parsing for the secret-address calendar feed. Used only when Google sign-in
// isn't set up; with sign-in, calendars are read through the Google Calendar API instead.
// ---------------------------------------------------------------------------
// iCal parsing. All times are handled as "wall clock" times in the local
// timezone, stored in Date objects via their UTC fields (so no DST surprises).
// ---------------------------------------------------------------------------

function calendarEvents(ics, tz, now, days) {
  TZ_FOR_PARSE = tz;
  const nowWall = toWall(now, tz);
  const winStart = Date.UTC(nowWall.getUTCFullYear(), nowWall.getUTCMonth(), nowWall.getUTCDate());
  const winEnd = winStart + days * 86400000;
  const vevents = parseICS(ics);

  const masters = [];
  const overrides = new Map(); // uid -> Map(recurrenceKey -> event)
  for (const ev of vevents) {
    if (ev.recurrenceId) {
      if (!overrides.has(ev.uid)) overrides.set(ev.uid, new Map());
      overrides.get(ev.uid).set(ev.recurrenceId.getTime(), ev);
    } else masters.push(ev);
  }

  const out = [];
  const pushIfInWindow = (ev, start) => {
    if (ev.status === "CANCELLED") return;
    const end = new Date(start.getTime() + ev.duration);
    const endCheck = ev.allDay ? end.getTime() : Math.max(end.getTime(), start.getTime() + 1);
    if (endCheck <= winStart || start.getTime() >= winEnd) return;
    out.push({
      title: ev.summary || "(busy)",
      start: fmtWall(start, ev.allDay),
      end: fmtWall(ev.allDay ? new Date(end.getTime() - 86400000) : end, ev.allDay),
      allDay: ev.allDay,
      location: ev.location || "",
      _t: start.getTime(),
    });
  };

  for (const ev of masters) {
    if (!ev.start) continue;
    const ovr = overrides.get(ev.uid) || new Map();
    if (!ev.rrule) { pushIfInWindow(ev, ev.start); continue; }
    for (const occ of expandRRule(ev, winStart - 40 * 86400000, winEnd)) {
      const key = occ.getTime();
      if (ev.exdates.has(key)) continue;
      if (ovr.has(key)) continue; // handled below
      pushIfInWindow(ev, occ);
    }
    for (const o of ovr.values()) if (o.start) pushIfInWindow({ ...o, allDay: o.allDay }, o.start);
  }
  // overrides whose master wasn't found
  const masterUids = new Set(masters.map((m) => m.uid));
  for (const [uid, m] of overrides) if (!masterUids.has(uid)) for (const o of m.values()) if (o.start) pushIfInWindow(o, o.start);

  out.sort((a, b) => a._t - b._t || (b.allDay - a.allDay));
  return out.slice(0, 60).map(({ _t, ...e }) => e);
}

function parseICS(text) {
  const lines = text.replace(/\r\n/g, "\n").replace(/\n[ \t]/g, "").split("\n");
  const events = [];
  let cur = null, depth = 0;
  for (const line of lines) {
    if (line === "BEGIN:VEVENT") { cur = { exdates: new Set() }; depth = 0; continue; }
    if (!cur) continue;
    if (line.startsWith("BEGIN:")) { depth++; continue; }       // e.g. VALARM
    if (line.startsWith("END:") && line !== "END:VEVENT") { depth--; continue; }
    if (line === "END:VEVENT") { events.push(finish(cur)); cur = null; continue; }
    if (depth > 0) continue;
    const ci = line.indexOf(":"); if (ci < 0) continue;
    const head = line.slice(0, ci), value = line.slice(ci + 1);
    const [name, ...paramList] = head.split(";");
    const params = {};
    for (const p of paramList) { const [k, v] = p.split("="); params[k.toUpperCase()] = (v || "").replace(/\x22/g, ""); }
    switch (name.toUpperCase()) {
      case "UID": cur.uid = value; break;
      case "SUMMARY": cur.summary = unescapeText(value); break;
      case "LOCATION": cur.location = unescapeText(value); break;
      case "STATUS": cur.status = value.toUpperCase(); break;
      case "DTSTART": cur.startRaw = { value, params }; break;
      case "DTEND": cur.endRaw = { value, params }; break;
      case "DURATION": cur.durationRaw = value; break;
      case "RRULE": cur.rrule = parseRRule(value); break;
      case "RECURRENCE-ID": cur.recurrenceRaw = { value, params }; break;
      case "EXDATE":
        for (const v of value.split(",")) { const d = parseDate(v, params); if (d) cur.exdates.add(d.date.getTime()); }
        break;
    }
  }
  return events;
}

let TZ_FOR_PARSE = "America/New_York";
function finish(ev) {
  const s = ev.startRaw ? parseDate(ev.startRaw.value, ev.startRaw.params) : null;
  ev.start = s ? s.date : null;
  ev.allDay = s ? s.allDay : false;
  let dur = ev.allDay ? 86400000 : 0;
  if (ev.endRaw) { const e = parseDate(ev.endRaw.value, ev.endRaw.params); if (e && ev.start) dur = e.date - ev.start; }
  else if (ev.durationRaw) dur = parseDuration(ev.durationRaw);
  ev.duration = Math.max(0, dur);
  if (ev.recurrenceRaw) { const r = parseDate(ev.recurrenceRaw.value, ev.recurrenceRaw.params); ev.recurrenceId = r ? r.date : null; }
  return ev;
}

function parseDate(value, params) {
  const m = value.match(/^(\d{4})(\d{2})(\d{2})(?:T(\d{2})(\d{2})(\d{2})(Z)?)?$/);
  if (!m) return null;
  const [, y, mo, d, h, mi, s, z] = m;
  if (!h || params.VALUE === "DATE") return { date: new Date(Date.UTC(+y, +mo - 1, +d)), allDay: true };
  if (z) return { date: toWall(new Date(Date.UTC(+y, +mo - 1, +d, +h, +mi, +s)), TZ_FOR_PARSE), allDay: false };
  // Floating or TZID time: treated as local wall-clock (TZID is almost always Mat's own zone).
  return { date: new Date(Date.UTC(+y, +mo - 1, +d, +h, +mi, +s)), allDay: false };
}

function parseDuration(v) {
  const m = v.match(/^([+-])?P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$/);
  if (!m) return 0;
  const [, sign, w, d, h, mi, s] = m;
  const ms = ((+w || 0) * 7 * 86400 + (+d || 0) * 86400 + (+h || 0) * 3600 + (+mi || 0) * 60 + (+s || 0)) * 1000;
  return sign === "-" ? -ms : ms;
}

function parseRRule(v) {
  const r = {};
  for (const part of v.split(";")) { const [k, val] = part.split("="); r[k.toUpperCase()] = val; }
  return {
    freq: r.FREQ,
    interval: Math.max(1, parseInt(r.INTERVAL || "1", 10)),
    count: r.COUNT ? parseInt(r.COUNT, 10) : null,
    until: r.UNTIL ? (parseDate(r.UNTIL, {}) || {}).date : null,
    byday: r.BYDAY ? r.BYDAY.split(",") : null,
    bymonthday: r.BYMONTHDAY ? r.BYMONTHDAY.split(",").map(Number) : null,
    bymonth: r.BYMONTH ? r.BYMONTH.split(",").map(Number) : null,
  };
}

const DAYS = ["SU", "MO", "TU", "WE", "TH", "FR", "SA"];

// Returns occurrence start times (wall-clock Dates) up to winEnd.
function expandRRule(ev, winFrom, winEnd) {
  const r = ev.rrule, start = ev.start, out = [];
  const H = start.getUTCHours(), Mi = start.getUTCMinutes(), S = start.getUTCSeconds();
  const untilT = r.until ? r.until.getTime() + (ev.allDay ? 86399999 : 0) : Infinity;
  let n = 0, guard = 0;
  const accept = (d) => {
    if (d < start) return true;            // before series start: skip, keep going
    if (r.count !== null && n >= r.count) return false;
    if (d.getTime() > untilT || d.getTime() >= winEnd) return false;
    n++;
    if (d.getTime() >= winFrom) out.push(d);
    return true;
  };
  const at = (y, m, d) => new Date(Date.UTC(y, m, d, H, Mi, S));

  if (r.freq === "DAILY") {
    let i = 0;
    if (r.count === null) { // jump ahead close to the window
      const skip = Math.floor((winFrom - start.getTime()) / 86400000 / r.interval);
      if (skip > 1) i = skip - 1;
    }
    for (; guard++ < 5000; i++) {
      const d = new Date(start.getTime() + i * r.interval * 86400000);
      if (r.bymonth && !r.bymonth.includes(d.getUTCMonth() + 1)) { if (d.getTime() >= winEnd) break; continue; }
      if (!accept(d)) break;
    }
  } else if (r.freq === "WEEKLY") {
    const bydays = (r.byday || [DAYS[start.getUTCDay()]]).map((s) => DAYS.indexOf(s.slice(-2)));
    const sunday = Date.UTC(start.getUTCFullYear(), start.getUTCMonth(), start.getUTCDate() - start.getUTCDay());
    let w = 0;
    if (r.count === null) {
      const skip = Math.floor((winFrom - sunday) / (7 * 86400000) / r.interval);
      if (skip > 1) w = skip - 1;
    }
    outer: for (; guard++ < 3000; w++) {
      const base = sunday + w * r.interval * 7 * 86400000;
      for (const dow of [...bydays].sort((a, b) => a - b)) {
        const day = new Date(base + dow * 86400000);
        if (!accept(at(day.getUTCFullYear(), day.getUTCMonth(), day.getUTCDate()))) break outer;
      }
    }
  } else if (r.freq === "MONTHLY" || r.freq === "YEARLY") {
    const yearly = r.freq === "YEARLY";
    let y = start.getUTCFullYear(), m = start.getUTCMonth();
    outer2: for (; guard++ < 2400; ) {
      const months = yearly ? (r.bymonth ? r.bymonth.map((x) => x - 1) : [start.getUTCMonth()]) : [m];
      for (const mm of months) {
        const cands = [];
        const dim = new Date(Date.UTC(y, mm + 1, 0)).getUTCDate();
        if (r.byday) {
          for (const bd of r.byday) {
            const mt = bd.match(/^([+-]?\d+)?([A-Z]{2})$/); if (!mt) continue;
            const dow = DAYS.indexOf(mt[2]); const ord = mt[1] ? parseInt(mt[1], 10) : 0;
            const matches = [];
            for (let dd = 1; dd <= dim; dd++) if (new Date(Date.UTC(y, mm, dd)).getUTCDay() === dow) matches.push(dd);
            if (ord === 0) cands.push(...matches);
            else { const pick = ord > 0 ? matches[ord - 1] : matches[matches.length + ord]; if (pick) cands.push(pick); }
          }
        } else if (r.bymonthday) {
          for (const md of r.bymonthday) { const dd = md > 0 ? md : dim + md + 1; if (dd >= 1 && dd <= dim) cands.push(dd); }
        } else if (start.getUTCDate() <= dim) cands.push(start.getUTCDate());
        for (const dd of [...new Set(cands)].sort((a, b) => a - b)) {
          if (!accept(at(y, mm, dd))) break outer2;
        }
      }
      if (yearly) y += r.interval;
      else { m += r.interval; y += Math.floor(m / 12); m %= 12; }
      if (Date.UTC(y, yearly ? 0 : m, 1) >= winEnd) break;
    }
  }
  return out;
}

function toWall(date, tz) {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: tz, hourCycle: "h23", year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", second: "2-digit",
  }).formatToParts(date);
  const g = (t) => +parts.find((p) => p.type === t).value;
  return new Date(Date.UTC(g("year"), g("month") - 1, g("day"), g("hour"), g("minute"), g("second")));
}

function fmtWall(d, allDay) {
  const p = (n) => String(n).padStart(2, "0");
  const date = `${d.getUTCFullYear()}-${p(d.getUTCMonth() + 1)}-${p(d.getUTCDate())}`;
  return allDay ? date : `${date}T${p(d.getUTCHours())}:${p(d.getUTCMinutes())}`;
}

function unescapeText(s) {
  return s.replace(/\\n/gi, " ").replace(/\\([,;\\])/g, "$1").trim();
}

export { calendarEvents, toWall, fmtWall };
