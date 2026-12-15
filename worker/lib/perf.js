// Response-speed traces: each device times its own turns and posts one trace per turn to /perf.
// A trace is { device, kind, at, m: { stage: ms, … }, server: { stage: ms, … } }.
// Device marks are ms from the moment Mat stopped talking (or, if the device didn't see that, from
// when his words were recognised). Server marks are ms from when the uplink got the request.

export const PERF_KEEP = 100;
const DEVICES = ["phone", "watch"];
const KINDS = ["plain", "action", "lookup", "search"];
const MARKS = ["heard", "sent", "token", "sentence", "audio"];
const SERVER = ["context", "token", "sentence", "lookup", "fetch", "follow", "actions", "total", "claude"];
const PATHS = ["live", "mp3"];   // watch voice: streamed in the answer (build 21) or one MP3 per sentence

const ms = (v) => { const n = Math.round(Number(v)); return Number.isFinite(n) && n >= 0 && n < 120000 ? n : undefined; };
const pick = (o, keys) => { const out = {}; for (const k of keys) { const v = ms(o && o[k]); if (v !== undefined) out[k] = v; } return out; };

// One trace, cleaned: unknown devices, kinds and stages are dropped; times outside 0–120 s too.
export function cleanTrace(t, now = new Date()) {
  if (!t || typeof t !== "object") return null;
  const device = DEVICES.includes(t.device) ? t.device : null;
  if (!device) return null;
  const m = pick(t.m, MARKS);
  if (!Object.keys(m).length) return null;
  return {
    device, kind: KINDS.includes(t.kind) ? t.kind : "plain",
    at: now.toISOString(), m, server: pick(t.server, SERVER),
    ...(t.voice === false ? { voice: false } : {}),
    ...(PATHS.includes(t.path) ? { path: t.path } : {}),
    ...(t.warm === true ? { warm: true } : {}),
  };
}

export function addTrace(list, t, now) {
  const c = cleanTrace(t, now);
  if (!c) return { list: Array.isArray(list) ? list : [], added: false };
  return { list: [...(Array.isArray(list) ? list : []), c].slice(-PERF_KEEP), added: true };
}

// The stages Mat cares about, worked out from a trace's marks (ms).
//   listen: he stopped talking → his words were recognised (the device waiting for silence)
//   prep:   recognised → request sent (the phone refreshing weather and calendar)
//   think:  request sent → first sentence ready (network, uplink lookups, Claude)
//   voice:  first sentence → his voice actually playing
//   total:  he stopped talking → his voice playing
export function stagesOf(t) {
  const m = t.m || {}, s = {};
  const d = (a, b) => (m[a] !== undefined && m[b] !== undefined && m[b] >= m[a] ? m[b] - m[a] : undefined);
  s.listen = m.heard;
  s.prep = d("heard", "sent");
  s.think = d("sent", "sentence");
  s.voice = d("sentence", "audio");
  s.total = m.audio;
  for (const k of Object.keys(s)) if (s[k] === undefined) delete s[k];
  return s;
}

const quantile = (xs, q) => {
  if (!xs.length) return undefined;
  const a = [...xs].sort((x, y) => x - y);
  return a[Math.min(a.length - 1, Math.max(0, Math.ceil(q * a.length) - 1))];
};

// Per device: median and slowest-10% for each stage, plus the uplink's own stages; also by kind of turn.
export function summarize(list) {
  const out = {};
  for (const device of DEVICES) {
    const mine = (list || []).filter((t) => t.device === device);
    if (!mine.length) continue;
    const block = (ts) => {
      const stages = {}, server = {};
      for (const k of ["listen", "prep", "think", "voice", "total"]) {
        const xs = ts.map((t) => stagesOf(t)[k]).filter((v) => v !== undefined);
        if (xs.length) stages[k] = { n: xs.length, median: quantile(xs, 0.5), slow: quantile(xs, 0.9) };
      }
      for (const k of SERVER) {
        const xs = ts.map((t) => (t.server || {})[k]).filter((v) => v !== undefined);
        if (xs.length) server[k] = { n: xs.length, median: quantile(xs, 0.5), slow: quantile(xs, 0.9) };
      }
      return { turns: ts.length, stages, server };
    };
    const kinds = {};
    for (const k of KINDS) { const ts = mine.filter((t) => t.kind === k); if (ts.length) kinds[k] = block(ts); }
    const paths = {};
    for (const k of PATHS) { const ts = mine.filter((t) => t.path === k); if (ts.length) paths[k] = block(ts); }
    out[device] = { ...block(mine), kinds, paths, since: mine[0].at };
  }
  return out;
}

// Plain text for the phone's settings panel (and for reading over a chat).
export function summaryText(sum) {
  const sec = (v) => (v === undefined ? "–" : (v / 1000).toFixed(1) + " s");
  const lines = [];
  const names = { listen: "Waiting for you to finish", prep: "Getting ready", think: "Thinking (first sentence)", voice: "Voice starting", total: "You stop → he speaks" };
  const snames = { context: "Uplink: gathering context", token: "Uplink: Claude's first words", sentence: "Uplink: first sentence out", lookup: "Uplink: band/email lookup", fetch: "Uplink: reading the sheet/board", follow: "Uplink: answering from it", actions: "Uplink: doing actions", claude: "Uplink: Claude replies", total: "Uplink: whole turn" };
  for (const device of DEVICES) {
    const b = sum[device];
    if (!b) continue;
    lines.push(device.toUpperCase() + " · " + b.turns + " turn" + (b.turns === 1 ? "" : "s"));
    for (const [k, v] of Object.entries(b.stages)) lines.push("  " + names[k] + ": " + sec(v.median) + " typical, " + sec(v.slow) + " slow");
    for (const [k, v] of Object.entries(b.server)) lines.push("  " + snames[k] + ": " + sec(v.median) + " typical, " + sec(v.slow) + " slow");
    const pn = { live: "Streamed voice", mp3: "Voice by sentence" };
    for (const [k, v] of Object.entries(b.paths || {})) if (v.stages.total) lines.push("  " + pn[k] + " (" + v.turns + "): you stop → he speaks " + sec(v.stages.total.median) + " typical, " + sec(v.stages.total.slow) + " slow");
  }
  return lines.length ? lines.join("\n") : "No timed turns yet. Talk to TARS a few times on each device.";
}
