// Run: node tests/worker_test.mjs   (exercises the worker's routes with fake Google/Claude/Fish/KV)
import worker from "../worker/worker.js";

let fail = 0;
const check = (c, m) => { console.log((c ? "PASS " : "FAIL ") + m); if (!c) fail++; };

// --- fake KV
let kvBusy = 0; let showtimeAt = "unknown"; let gmailScope = false; const gmailCalls = [];   // >0: the next memory writes are refused as too fast, like real KV
const store = new Map();
const meta = new Map();
const KV = {
  async get(k, type) { const v = store.get(k); return v === undefined ? null : type === "json" ? JSON.parse(v) : v; },
  async getWithMetadata(k) { return { value: store.has(k) ? store.get(k) : null, metadata: meta.get(k) || null }; },
  async put(k, v, o) { if (kvBusy > 0 && k === "memory") { kvBusy--; throw new Error("KV PUT failed: 429 Too Many Requests"); } store.set(k, v); if (o && o.metadata) meta.set(k, o.metadata); },
  async delete(k) { store.delete(k); meta.delete(k); },
  async list({ prefix, limit }) { return { keys: [...store.keys()].filter((k) => k.startsWith(prefix)).sort().slice(0, limit).map((name) => ({ name, metadata: meta.get(name) })) }; },
};
const env = {
  ACCESS_CODE: "c", ANTHROPIC_API_KEY: "a", FISH_API_KEY: "f", KV,
  GOOGLE_CLIENT_ID: "i", GOOGLE_CLIENT_SECRET: "s", GOOGLE_REFRESH_TOKEN: "r",
  GCAL_EXTRA: "Family=family1@group.calendar.google.com",
};
const waits = [];
const ctx = { waitUntil: (p) => waits.push(p) };
const settle = async () => { while (waits.length) await waits.shift(); };

// --- fake upstreams
const calls = [];
const today = new Date().toLocaleDateString("en-CA", { timeZone: "America/New_York" });
const d = (n) => { const x = new Date(today + "T00:00:00Z"); x.setUTCDate(x.getUTCDate() + n); return x.toISOString().slice(0, 10); };
const sse = (evts) => evts.map((e) => "data: " + JSON.stringify(e) + "\n\n").join("");
globalThis.fetch = async (url, opts = {}) => {
  url = String(url); calls.push({ url, opts });
  if (url.includes("oauth2.googleapis.com/token")) return new Response(JSON.stringify({ access_token: "t", expires_in: 3600, scope: gmailScope ? "https://www.googleapis.com/auth/calendar.events https://www.googleapis.com/auth/gmail.readonly" : "https://www.googleapis.com/auth/calendar.events" }));
  if (url.includes("gmail.googleapis.com")) {
    gmailCalls.push({ url, method: (opts.method || "GET") });
    const u = new URL(url);
    if (u.pathname.endsWith("/messages")) return new Response(JSON.stringify({ messages: u.searchParams.get("q").includes("nothing") ? undefined : [{ id: "abc12345" }, { id: "def67890" }] }));
    const id = u.pathname.split("/").pop();
    const hdr = [{ name: "From", value: "Amazon <ship@amazon.com>" }, { name: "Subject", value: id === "abc12345" ? "Your package has shipped" : "Order confirmed" }, { name: "Date", value: "Wed, 2 Dec 2026 10:00:00 -0500" }, { name: "To", value: "mat@example.com" }];
    if (u.searchParams.get("format") === "full") {
      const enc = (t) => btoa(unescape(encodeURIComponent(t))).replace(/\+/g, "-").replace(/\//g, "_");
      return new Response(JSON.stringify({ id, snippet: "s", payload: { mimeType: "multipart/alternative", headers: hdr, parts: [
        { mimeType: "text/plain", body: { data: enc("Hi Mat — your order arrives Friday. Track it: https://www.amazon.com/gp/your-account/order-details?orderID=123456789012345678901234567890") } },
        { mimeType: "text/html", body: { data: enc("<p>html</p>") } }] } }));
    }
    return new Response(JSON.stringify({ id, snippet: "Arriving Friday &amp; on time", labelIds: id === "abc12345" ? ["UNREAD"] : [], payload: { headers: hdr } }));
  }
  if (url.includes("googleapis.com/calendar")) {
    if (opts.method === "PATCH") return new Response(JSON.stringify({ id: "ev1", htmlLink: "L" }));
    if (opts.method === "DELETE") return new Response(null, { status: 204 });
    if (opts.method === "POST") return new Response(JSON.stringify({ id: "new1", htmlLink: "L" }));
    if (/events\/ev1$/.test(url)) return new Response(JSON.stringify({ start: { dateTime: d(1) + "T15:00:00-05:00" }, end: { dateTime: d(1) + "T16:30:00-05:00" } }));
    if (url.includes("family1")) return new Response(JSON.stringify({ items: [{ id: "fam1", summary: "Grandma visit", start: { date: d(2) }, end: { date: d(4) } }] }));
    return new Response(JSON.stringify({ items: [
      { id: "ev1", summary: "Dentist", location: "Smile Dental", start: { dateTime: d(1) + "T15:00:00-05:00" }, end: { dateTime: d(1) + "T16:30:00-05:00" } },
      { id: "old", summary: "Old", start: { dateTime: d(-3) + "T10:00:00-05:00" }, end: { dateTime: d(-3) + "T11:00:00-05:00" } },
      { id: "x", status: "cancelled", summary: "Gone", start: { date: d(1) }, end: { date: d(2) } }] }));
  }
  if (url.includes("api.anthropic.com")) {
    const body = JSON.parse(opts.body);
    if (globalThis.searchRefuse && body.tools) return new Response(JSON.stringify({ error: { message: "web search is not enabled for this organization" } }), { status: 400 });
    if (body.stream && globalThis.askStream && globalThis.askStream.length) {
      globalThis.askSent.push(body);
      const pieces = globalThis.askStream.shift();
      return new Response(sse([
        { type: "message_start", message: { usage: { input_tokens: 1000, output_tokens: 1 } } },
        { type: "content_block_start", index: 0, content_block: { type: "text", text: "" } },
        ...pieces.map((t) => ({ type: "content_block_delta", index: 0, delta: { type: "text_delta", text: t } })),
        { type: "message_delta", delta: { stop_reason: "end_turn" }, usage: { output_tokens: 30 } },
        { type: "message_stop" }]), { headers: { "Content-Type": "text/event-stream" } });
    }
    if (!body.stream && globalThis.askReplies && globalThis.askReplies.length) { globalThis.askSent.push(body); return new Response(JSON.stringify({ content: [{ type: "text", text: globalThis.askReplies.shift() }], usage: { input_tokens: 1200, output_tokens: 30 } })); }
    if (!body.stream) return new Response(JSON.stringify({ content: [{ type: "text", text: "Good morning. Rain later; bring the umbrella. Dentist at three." }], usage: { input_tokens: 900, output_tokens: 40 } }));
    return new Response(sse([
      { type: "message_start", message: { usage: { input_tokens: 20, cache_read_input_tokens: 5000, cache_creation_input_tokens: 100, output_tokens: 1 } } },
      { type: "content_block_start", index: 0, content_block: { type: "text", text: "" } },
      { type: "content_block_delta", index: 0, delta: { type: "text_delta", text: "Checking." } },
      { type: "message_delta", delta: { stop_reason: "max_tokens" }, usage: { output_tokens: 1500, server_tool_use: { web_search_requests: globalThis.noSearches ? 0 : 2 } } },
      { type: "message_stop" }]), { headers: { "Content-Type": "text/event-stream" } });
  }
  if (url.includes("wallet/self/api-credit")) return new Response(JSON.stringify({ credit: "0.42" }));
  if (url.includes("open-meteo")) return new Response(JSON.stringify({ current: { temperature_2m: 61, weather_code: 3 }, daily: { time: [d(0)], temperature_2m_max: [70], temperature_2m_min: [55], precipitation_probability_max: [60], weather_code: [61] } }));
  if (url.startsWith("https://push.example")) return new Response("", { status: url.endsWith("gone") ? 410 : 201 });
  return new Response("not mocked: " + url, { status: 599 });
};

const call = async (path, body, method) => {
  const r = await worker.fetch(new Request("https://w" + path, {
    method: method || (body ? "POST" : "GET"),
    headers: { "X-Access-Code": "c", "Content-Type": "application/json", Origin: "https://artificialfear.github.io" },
    body: body ? JSON.stringify(body) : undefined,
  }), env, ctx);
  const text = await r.text(); await settle();
  try { return { status: r.status, j: JSON.parse(text) }; } catch { return { status: r.status, text }; }
};

// ping
let r = await call("/ping");
check(r.j.ok && r.j.memory && r.j.push && r.j.live && r.j.calendars.length === 2, "ping lists features and calendars");
check(r.j.vapidPublicKey.length > 80 && JSON.parse(store.get("vapid")).privateKey, "notification keys generated once and kept in KV");
const k1 = r.j.vapidPublicKey; r = await call("/ping"); check(r.j.vapidPublicKey === k1, "same notification key on the next ping");
check((await call("/ping".replace("", ""), null)).status === 200, "ping ok");
const bad = await worker.fetch(new Request("https://w/ping", { headers: { "X-Access-Code": "nope" } }), env, ctx);
check(bad.status === 401, "wrong access code rejected");

// calendar
r = await call("/calendar?days=14");
const titles = r.j.events.map((e) => e.title);
check(titles.includes("Dentist") && titles.includes("Grandma visit") && !titles.includes("Old") && !titles.includes("Gone"), "reads Mine + Family, drops past/cancelled");
const fam = r.j.events.find((e) => e.title === "Grandma visit");
check(fam.calendar === "Family" && fam.cal === "family" && fam.allDay && fam.end === d(3), "family event tagged, all-day end inclusive");
const den = r.j.events.find((e) => e.title === "Dentist");
check(den.id === "ev1" && den.cal === "mine" && den.start === d(1) + "T15:00" && !den.calendar, "own event has id, local time, no tag");

calls.length = 0;
r = await call("/calendar/update", { calendar: "mine", id: "ev1", start: d(2) + "T09:00" });
const patch = calls.find((c) => c.opts.method === "PATCH");
check(r.j.ok && patch && JSON.parse(patch.opts.body).end.dateTime === d(2) + "T10:30:00", "moving an event keeps its 90-minute length");
r = await call("/calendar/delete", { calendar: "mine", id: "ev1" });
check(r.j.ok && calls.some((c) => c.opts.method === "DELETE" && c.url.endsWith("/primary/events/ev1")), "delete hits the right event");
calls.length = 0;
r = await call("/calendar/add", { calendar: "family", title: "Dinner at Mom's", start: d(3) + "T18:00" });
check(r.j.ok && r.j.calendar === "Family" && calls.some((c) => c.opts.method === "POST" && c.url.includes("family1")), "add to Family calendar");
r = await call("/calendar/add", { calendar: "nope", title: "x", start: d(3) + "T18:00" });
check(r.status === 502 && /Unknown calendar/.test(r.j.error), "unknown calendar refused");

// memory
r = await call("/memory", { action: "add", text: "Mat's dentist is Dr. Patel at Smile Dental." });
r = await call("/memory", { action: "add", text: "Emily's winter concert is December 14." });
r = await call("/memory", { action: "add", text: "Emily's winter concert is December 14." });
check(r.j.items.length === 2, "memory adds, ignores duplicates");
r = await call("/memory", { action: "forget", text: "the dentist Patel" });
check(r.j.items.length === 1 && /concert/.test(r.j.items[0].text), "forget removes the matching memory only");
r = await call("/memory", { action: "delete", id: r.j.items[0].id });
check(r.j.items.length === 0, "delete by id");
kvBusy = 1; r = await call("/memory", { action: "add", text: "Mat's car is a 2013 Corolla." });
check(r.j.ok && r.j.items.some((m) => m.text.includes("Corolla")) && kvBusy === 0, "memory save refused once for speed is retried, not lost");
r = await call("/memory", { action: "delete", id: r.j.items[0].id });
await call("/memory", { action: "add", text: "Coffee: black, no sugar." });

// Gmail (read-only)
r = await call("/ping"); check(r.j.gmail === false, "Gmail off until the sign-in includes it");
r = await call("/gmail/search", { q: "from:amazon" }); check(r.status === 502 || r.status === 200, "search without the permission doesn't crash");
gmailScope = true; env.GOOGLE_REFRESH_TOKEN = "r2";   // Mat reconnects Google with Gmail allowed
r = await call("/ping"); check(r.j.gmail === true, "/ping reports Gmail once the sign-in has gmail.readonly");
r = await call("/gmail/search", { q: "from:amazon newer_than:7d", n: 5 });
check(r.j.results.length === 2 && r.j.results[0].subject === "Your package has shipped" && r.j.results[0].unread && r.j.results[0].snippet === "Arriving Friday & on time" && r.j.results[0].from.includes("Amazon"), "search returns sender, subject, date, snippet, unread");
r = await call("/gmail/search", { q: "nothing here" }); check(r.j.results.length === 0, "no matches is an empty list");
r = await call("/gmail/read", { id: "abc12345" });
check(r.j.subject === "Your package has shipped" && r.j.body.startsWith("Hi Mat — your order arrives Friday") && r.j.body.includes("[link]") && !r.j.body.includes("orderID"), "read returns the plain-text body, long links shortened");
r = await call("/gmail/read", { id: "../../etc" }); check(r.status === 502 && /isn't valid/.test(r.j.error), "bad message ids refused");
check(gmailCalls.every((c) => c.method === "GET") && gmailCalls.every((c) => !/send|trash|modify|delete|drafts/.test(c.url)), "the worker only ever reads Gmail");

// chat metering + cut-off log
r = await call("/chat", { system: [{ type: "text", text: "sys" }], messages: [{ role: "user", content: "hi" }], search: true });
const month = new Date().toISOString().slice(0, 7);
const spend = JSON.parse(store.get("spend:" + month));
const expected = (20 * 0.10 + 100 * 0.125 + 5000 * 0.01 + 1500 * 0.50) / 1e6 + 2 * 0.01;
check(Math.abs(spend.usd - expected) < 1e-9 && spend.searches === 2 && spend.calls === 1, "chat cost tracked ($" + spend.usd.toFixed(5) + ")");
const sent = calls.filter((c) => c.url.includes("anthropic")).pop();
const payload = JSON.parse(sent.opts.body);
check(payload.thinking.type === "disabled" && payload.max_tokens === 1024, "chat request: thinking off, 1024 tokens");
r = await call("/logs");
check(r.j.items.some((x) => x.kind === "chat-cut-off"), "cut-off reply logged");
globalThis.searchRefuse = true;
r = await call("/chat", { system: [{ type: "text", text: "sys" }], messages: [{ role: "user", content: "news?" }], search: true });
const sent2 = JSON.parse(calls.filter((c) => c.url.includes("anthropic")).pop().opts.body);
check(r.status === 200 && !sent2.tools && sent2.system.some((b) => /search is unavailable/i.test(b.text)), "search refused: retried without the tool, and TARS is told search is down");
globalThis.searchRefuse = false; globalThis.noSearches = true;
await call("/chat", { system: [{ type: "text", text: "sys" }], messages: [{ role: "user", content: "news?" }], search: true }); await settle();
r = await call("/logs");
check(r.j.items.some((x) => x.kind === "search") && r.j.items.some((x) => x.kind === "search-skipped"), "refused and skipped searches logged");
globalThis.noSearches = false;
await new Promise((r) => setTimeout(r, 5));
await call("/log", { kind: "client-voice", detail: "Fish 402 on phone" });
r = await call("/logs");
check(r.j.items[0].kind === "client-voice", "client problems logged, newest first");

// settings + usage + warnings
r = await call("/settings", { anthropic: { amount: 3, expires: d(5) }, briefing: { time: "06:15", days: [1, 2, 3, 4, 5] } });
check(r.j.anthropic.amount === 3 && r.j.briefing.time === "06:15" && r.j.evening.enabled === false, "settings saved with defaults");
r = await call("/usage");
check(r.j.fish.credit === 0.42, "Fish credit read");
check(r.j.warnings.length === 3, "warnings: low Fish, low Anthropic, expiring soon → " + r.j.warnings.join(" | "));

// push + briefing
const sub = (ep) => ({ endpoint: "https://push.example/" + ep, keys: { p256dh: "BO33uUUbAQ549kFfAqbaYcNHGU9LTQBeYOW5Eoe0Ysf4Use8rC06H4Y76vXROWiJdAC86EfQOkPOwIYCd-qKG0Q", auth: "1FTvWTMBs4llcqZK3ZMR4g" } });
await call("/push/subscribe", { subscription: sub("phone"), device: "Android" });
await call("/push/subscribe", { subscription: sub("gone") });
r = await call("/push/test", {});
check(r.j.sent === 1 && r.j.devices === 1, "push sent to live device, expired one dropped");
const pushReq = calls.filter((c) => c.url === "https://push.example/phone").pop();
check(pushReq.opts.headers["Content-Encoding"] === "aes128gcm" && /^vapid t=/.test(pushReq.opts.headers.Authorization), "push is encrypted + VAPID-signed");
r = await call("/briefing", { kind: "morning" });
check(/umbrella/.test(r.j.text), "briefing generated");
const bReq = calls.filter((c) => c.url.includes("anthropic")).pop();
const bUser = JSON.parse(bReq.opts.body).messages[0].content;
check(/Dentist/.test(bUser) && /Grandma visit \[Family\]/.test(bUser) && /Coffee/.test(bUser) && /Savannah weather/.test(bUser), "briefing sees weather, both calendars, memory");

// scheduled run: force "now" into the briefing window by setting the time to the current minute
const wall = new Date(new Date().toLocaleString("en-US", { timeZone: "America/New_York" }));
const hhmm = String(wall.getHours()).padStart(2, "0") + ":" + String(wall.getMinutes()).padStart(2, "0");
await call("/settings", { briefing: { enabled: true, time: hhmm, days: [0, 1, 2, 3, 4, 5, 6] } });
store.delete("sent:briefing"); store.delete("sent:credit");
calls.length = 0;
await worker.scheduled({}, env, ctx); await settle();
const pushes = calls.filter((c) => c.url === "https://push.example/phone").length;
check(pushes >= 1 && store.get("sent:briefing") === today, "cron sends the morning briefing once (" + pushes + " push" + (pushes > 1 ? "es incl. credit warning)" : ")"));
calls.length = 0;
await worker.scheduled({}, env, ctx); await settle();
check(calls.filter((c) => c.url.startsWith("https://push.example") && true).length === 0, "cron doesn't repeat the same day");

// --- Home Assistant lights through the VPC binding
r = await call("/home");
check(r.status === 400 && /isn't connected/.test(r.j.error), "lights refused until Home Assistant is connected");
const haCalls = []; let haExtraScenes = [];
let haState = [
  { id: "light.back_deck_light", name: "Back Deck Light", area: "Back Deck", state: "off", bri: null, modes: ["brightness"] },
  { id: "light.lower_movie_screen_lights", name: "Lower Movie Screen Lights", area: "Movie Room", state: "on", bri: 128, modes: ["hs", "color_temp"], cm: "hs", rgb: [0, 0, 254.6], k: null },
  { id: "light.movie_ceiling", name: "Movie Room Ceiling", area: "Movie Room", state: "on", bri: 200, modes: ["color_temp"], cm: "color_temp", rgb: [255, 180, 107], k: 2702 },
  { id: "switch.lamp_plug", name: "Lamp Plug", area: "Living Room", state: "on", bri: null, modes: [] },
  { id: "light.old_bulb", name: "Old Bulb", area: "", state: "unavailable", bri: null, modes: ["onoff"] },
];
env.HA_TOKEN = "tok";
let streamerState = "off", streamerMedia = "";
env.HA = { async fetch(url, opts) {
  haCalls.push({ url, opts, body: opts.body ? JSON.parse(opts.body) : null });
  if (opts.headers.Authorization !== "Bearer tok") return new Response("401", { status: 401 });
  if (url.endsWith("/api/template") && /tars_undo/.test(opts.body)) return new Response(haCalls.some((c) => c.url.endsWith("/scene/create")) ? "True" : "False");
  if (url.endsWith("/api/template")) return new Response(JSON.stringify({ lights: haState, scenes: [{ id: "scene.its_showtime", name: "It's Showtime", at: showtimeAt }, ...haExtraScenes] }));
  if (url.endsWith("/api/states/media_player.movie_room_tv")) return new Response(JSON.stringify({ state: streamerState, attributes: { media_content_id: streamerMedia } }));
  if (url.endsWith("/api/states/script.intermission_smooth")) return new Response(JSON.stringify({ state: "off" }));
  if (url.endsWith("/api/states/light.desk_lamp")) return new Response(JSON.stringify({ state: "off", attributes: { supported_features: 32 } }));
  if (url.includes("/api/services/")) return new Response("[]");
  return new Response("nope", { status: 404 });
} };
r = await call("/ping"); check(r.j.home === true, "ping reports light control");
r = await call("/home");
check(r.j.ok && r.j.lights.length === 4 && !r.j.lights.some((l) => l.id === "light.old_bulb"), "lights listed, offline bulb with no room dropped");
const ceil = r.j.lights.find((l) => l.id === "light.movie_ceiling");
check(ceil.kelvin === 2702 && ceil.rgb === null, "white light reports its temperature, not an RGB guess");
check(r.j.lights.find((l) => l.id === "light.back_deck_light").rgb === null && r.j.restorePending === false, "off light has no color; nothing waiting for Stand Down");
const strip = r.j.lights.find((l) => l.id === "light.lower_movie_screen_lights");
check(strip.on && strip.brightness === 50 && strip.color && strip.temp && strip.area === "Movie Room", "strip: on, 50%, color + white temp, room");
check(JSON.stringify(strip.rgb) === "[0,0,255]" && strip.kelvin === null, "strip reports its current color");
haExtraScenes = [{ id: "scene.tars_undo", name: "tars_undo" }, { id: "scene.rip_and_tear_restore", name: "rip_and_tear_restore" }];
r = await call("/home");
check(r.j.scenes.length === 1 && r.j.restorePending === true, "internal scenes hidden; restorePending while a routine's restore scene exists");
haExtraScenes = [];
// active scene: the last one run, unless a light was changed by hand since (tars_undo re-taken)
store.delete("lights:handAt"); showtimeAt = "unknown";
r = await call("/home"); check(r.j.activeScene === null, "no active scene when none has run");
showtimeAt = new Date(Date.now() - 60000).toISOString(); haExtraScenes = [{ id: "scene.tars_undo", name: "tars_undo", at: "unknown" }];
r = await call("/home"); check(r.j.activeScene === "scene.its_showtime", "the scene run last is active");
r = await call("/home", { ids: ["light.back_deck_light"], on: true });
r = await call("/home"); check(r.j.activeScene === null, "changing a light by hand after it clears the active scene");
showtimeAt = new Date(Date.now() + 1000).toISOString();
r = await call("/home", { scene: "scene.its_showtime" }); r = await call("/home");
check(r.j.activeScene === "scene.its_showtime" && Number(store.get("lights:handAt")) < Date.parse(showtimeAt), "running a scene doesn't count as a hand change");
showtimeAt = new Date(Date.now() - 13 * 3600 * 1000).toISOString(); store.delete("lights:handAt");
r = await call("/home"); check(r.j.activeScene === null, "a scene run more than 12 hours ago isn't highlighted");
haExtraScenes = []; showtimeAt = "unknown";
check(/area_name/.test(haCalls[0].body.template) && haCalls[0].url === "http://homeassistant/api/template", "one template call through the binding");
haCalls.length = 0;
r = await call("/home", { ids: ["light.lower_movie_screen_lights", "switch.lamp_plug", "bad id; rm"], on: true, brightness: 140, color: "Warm Red!" });
const lOn = haCalls.find((c) => c.url.endsWith("/services/light/turn_on")), sOn = haCalls.find((c) => c.url.endsWith("/services/switch/turn_on"));
check(r.j.ok && lOn && lOn.body.brightness_pct === 100 && lOn.body.color_name === "warmred" && lOn.body.entity_id.length === 1, "light on: brightness clamped, color cleaned, bad id ignored");
check(sOn && sOn.body.entity_id[0] === "switch.lamp_plug" && !("brightness_pct" in sOn.body), "plug switched by the switch service");
check(lOn.body.transition === 2 && !("transition" in sOn.body), "lights fade over 2 s by default; plugs just switch");
const snap = haCalls.findIndex((c) => c.url.endsWith("/services/scene/create")), lIdx = haCalls.indexOf(lOn);
check(snap !== -1 && snap < lIdx && haCalls[snap].body.scene_id === "tars_undo" && haCalls[snap].body.snapshot_entities.length === 2, "lights saved for undo before changing");
r = await call("/home", { undo: true });
check(r.j.ok && haCalls.some((c) => c.url.endsWith("/services/scene/turn_on") && c.body.entity_id === "scene.tars_undo"), "undo restores the saved lights");
haCalls.length = 0;
r = await call("/home", { ids: ["light.back_deck_light"], on: false, brightness: 40 });
const lOff = haCalls.find((c) => c.url.endsWith("/services/light/turn_off"));
check(lOff && !("brightness_pct" in lOff.body), "turning off sends no brightness");
check(lOff.body.transition === 2, "turning off fades too");
haCalls.length = 0; r = await call("/home", { ids: ["light.desk_lamp"], on: true, brightness: 80 });
const dOn = haCalls.filter((c) => c.url.endsWith("/services/light/turn_on"));
check(dOn.length === 2 && dOn[0].body.brightness_pct === 1 && dOn[0].body.transition === 0 && dOn[1].body.brightness_pct === 80 && dOn[1].body.transition === 2, "a fading bulb that's off comes on at 1%, then fades up (no flash)");
haCalls.length = 0; r = await call("/home", { ids: ["light.back_deck_light"], on: true, brightness: 50, transition: 0.4 });
check(haCalls.find((c) => c.url.endsWith("/services/light/turn_on")).body.transition === 0.4, "panel drag asks for a short fade");
haCalls.length = 0; r = await call("/home", { ids: ["light.back_deck_light"], on: true, transition: 0 });
check(!("transition" in haCalls.find((c) => c.url.endsWith("/services/light/turn_on")).body), "transition 0 = instant");
haCalls.length = 0; r = await call("/home", { ids: ["light.back_deck_light"], on: true, transition: 99 });
check(haCalls.find((c) => c.url.endsWith("/services/light/turn_on")).body.transition === 10, "fade capped at 10 s");
haCalls.length = 0; r = await call("/home", { ids: ["light.movie_room_lower_movie_screen_lights", "light.back_deck_light"], on: true, kelvin: 2700 });
const rgbCall = haCalls.find((c) => c.url.endsWith("/light/turn_on") && c.body.rgb_color), ctCall = haCalls.find((c) => c.url.endsWith("/light/turn_on") && c.body.color_temp_kelvin);
check(rgbCall && rgbCall.body.entity_id[0] === "light.movie_room_lower_movie_screen_lights" && rgbCall.body.rgb_color[0] === 255 && rgbCall.body.rgb_color[2] < 120 && ctCall && ctCall.body.entity_id.length === 1 && ctCall.body.entity_id[0] === "light.back_deck_light", "RGB-only strip gets warm white as RGB; others keep white mode");
check(r.j.scenes && r.j.scenes[0].name === "It's Showtime", "scenes listed");
// routine sounds
const raw = (path, init) => worker.fetch(new Request("https://w" + path, { ...init, headers: { "X-Access-Code": "c", ...(init.headers || {}) } }), env, ctx);
let m = await raw("/media?for=script.rip_and_tear", { method: "POST", headers: { "Content-Type": "audio/mpeg", "X-File-Name": encodeURIComponent("Doom.mp3") }, body: new Uint8Array([1, 2, 3, 4]) });
let mj = await m.json();
check(m.status === 200 && mj.items[0].for === "script.rip_and_tear" && mj.items[0].size === 4 && mj.items[0].name === "Doom.mp3", "sound uploaded with name and size");
m = await raw("/media?for=script.rip_and_tear", { method: "GET" });
check(m.status === 200 && m.headers.get("Content-Type") === "audio/mpeg" && (await m.arrayBuffer()).byteLength === 4, "sound downloads back");
m = await raw("/media?for=script.rip_and_tear", { method: "POST", headers: { "Content-Type": "text/plain" }, body: "x" });
check(m.status === 400, "non-audio upload refused");
m = await raw("/media?for=../x", { method: "GET" }); check(m.status === 400, "bad routine id refused");
r = await call("/home"); check(r.j.media && r.j.media.length === 1, "lights list says which routines have sounds");
// casting a routine song to the movie room (4K Streamer)
haCalls.length = 0; streamerState = "off";
r = await call("/home", { castSound: "script.rip_and_tear" });
check(r.j.cast && r.j.cast.ok === false && !haCalls.some((c) => c.url.includes("play_media")), "streamer off: no cast, app plays it");
streamerState = "idle"; haCalls.length = 0;
r = await call("/home", { castSound: "script.rip_and_tear" });
const pm = haCalls.find((c) => c.url.endsWith("/services/media_player/play_media"));
check(r.j.cast.ok === true && pm && pm.body.entity_id === "media_player.movie_room_tv" && pm.body.extra.metadata.title === "Doom.mp3", "streamer on: song cast to it");
check(pm.body.extra.stream_type === "BUFFERED", "song sent as a normal track (no LIVE badge)");
haCalls.length = 0; r = await call("/home", { castSound: "script.rip_and_tear", castTitle: "RIP AND TEAR" });
check(haCalls.find((c) => c.url.endsWith("/play_media")).body.extra.metadata.title === "RIP AND TEAR", "projector text from the app");
haCalls.length = 0; r = await call("/home", { castSound: "script.rip_and_tear", castTitle: "" });
check(haCalls.find((c) => c.url.endsWith("/play_media")).body.extra.metadata.title === " ", "blank projector text sent as a space");
haCalls.length = 0; r = await call("/home", { castSound: "script.rip_and_tear" });
const link = new URL(pm.body.media_content_id);
check(link.pathname === "/media/cast" && link.searchParams.get("for") === "script.rip_and_tear" && !link.search.includes("code"), "cast link is signed, no access code in it");
m = await worker.fetch(new Request("https://w" + link.pathname + link.search), env, ctx);
check(m.status === 200 && (await m.arrayBuffer()).byteLength === 4, "streamer can fetch the signed link without a code");
m = await worker.fetch(new Request("https://w" + link.pathname + link.search, { headers: { Range: "bytes=1-2" } }), env, ctx);
check(m.status === 206 && m.headers.get("Content-Range") === "bytes 1-2/4" && (await m.arrayBuffer()).byteLength === 2, "range requests work");
m = await worker.fetch(new Request("https://w" + link.pathname + link.search.replace(/sig=../, "sig=00")), env, ctx); check(m.status === 403, "tampered link refused");
m = await worker.fetch(new Request("https://w/media/cast?for=script.rip_and_tear&exp=1&sig=" + link.searchParams.get("sig")), env, ctx); check(m.status === 403, "expired link refused");
r = await call("/home", { castSound: "script.nothing_here" }); check(r.j.cast.ok === false, "no song for that routine: no cast");
streamerState = "playing"; streamerMedia = pm.body.media_content_id;
haCalls.length = 0; r = await call("/home", { castStop: true });
check(r.j.cast.stopped === true && haCalls.some((c) => c.url.endsWith("/media_player/media_stop")), "stand down stops the cast song");
streamerMedia = "stremio://some-movie";
haCalls.length = 0; r = await call("/home", { castStop: true });
check(r.j.cast.stopped === false && !haCalls.some((c) => c.url.includes("media_stop")), "a movie playing: stand down never stops it");
m = await worker.fetch(new Request("https://w/home", { method: "POST", headers: { "X-Access-Code": "c" }, body: JSON.stringify({ castSound: "x; rm" }) }), env, ctx); check(m.status === 400, "bad cast id refused");
streamerState = "off";
m = await raw("/media?for=script.rip_and_tear&delete=1", { method: "POST" }); mj = await m.json();
check(mj.items.length === 0, "sound removed");
m = await worker.fetch(new Request("https://w/media?for=script.rip_and_tear"), env, ctx); check(m.status === 401, "sound needs the access code");
haCalls.length = 0;
r = await call("/home", { scene: "script.rip_and_tear" });
check(haCalls.some((c) => c.url.endsWith("/services/script/turn_on") && c.body.entity_id === "script.rip_and_tear" && !("transition" in c.body)), "scripts run through the script service (no fade argument)");
haCalls.length = 0;
r = await call("/home", { scene: "scene.its_showtime" });
check(r.j.ok && haCalls.some((c) => c.url.endsWith("/services/scene/turn_on") && c.body.entity_id === "scene.its_showtime" && c.body.transition === 2), "scene activated with a fade");
haCalls.length = 0;
r = await call("/home", { scene: "scene.intermission" });
check(r.j.ok && haCalls.some((c) => c.url.endsWith("/services/script/turn_on") && c.body.entity_id === "script.intermission_smooth") && !haCalls.some((c) => c.url.endsWith("/services/scene/turn_on")), "a scene with a _smooth helper script runs the helper");
haExtraScenes = [{ id: "script.intermission_smooth", name: "Intermission (smooth)", at: null }, { id: "script.rip_and_tear_chaos", name: "Rip and Tear Chaos", at: null }, { id: "script.end_rip_and_tear", name: "End Rip and Tear", at: null }];
r = await call("/home"); check(!r.j.scenes.some((x) => /smooth|chaos|end_rip/.test(x.id)), "helper scripts (_smooth, _chaos, end_…) aren't listed as buttons");
haExtraScenes = [];
r = await call("/home", { scene: "scene.x; drop" });
check(r.status === 502, "bad scene id refused");
// House Lights code: lights, scenes and routine songs only
const lc = async (path, init = {}, codeVal = "lights-abc123") => { const r = await worker.fetch(new Request("https://w" + path, { ...init, headers: { "X-Access-Code": codeVal, "Content-Type": "application/json", ...(init.headers || {}) } }), env, ctx); return { status: r.status, j: await r.clone().json().catch(() => null), r }; };
let L = await lc("/ping"); check(L.status === 401, "lights code refused until LIGHTS_CODE is set");
env.LIGHTS_CODE = "lights-abc123";
L = await lc("/ping");
check(L.status === 200 && L.j.role === "lights" && L.j.home === true && !("model" in L.j) && !("calendars" in L.j) && !("vapidPublicKey" in L.j), "lights /ping says role lights and nothing about TARS");
L = await lc("/home"); check(L.status === 200 && L.j.lights.length > 0, "lights code lists the lights");
L = await lc("/home", { method: "POST", body: JSON.stringify({ scene: "scene.its_showtime" }) }); check(L.status === 200, "lights code runs scenes");
for (const [path, method] of [["/chat", "POST"], ["/tts", "POST"], ["/calendar", "GET"], ["/calendar/add", "POST"], ["/memory", "GET"], ["/usage", "GET"], ["/settings", "POST"], ["/logs", "GET"], ["/briefing", "GET"], ["/push/subscribe", "POST"], ["/media?for=script.rip_and_tear", "POST"]]) {
  L = await lc(path, { method, body: method === "POST" ? "{}" : undefined });
  check(L.status === 403 && /only controls the lights/.test(L.j.error), "lights code refused: " + method + " " + path);
}
L = await lc("/media", { method: "GET" }); check(L.status === 200, "lights code can fetch routine songs");
L = await lc("/log", { method: "POST", body: JSON.stringify({ kind: "app-home", detail: "x" }) }); check(L.status === 200, "lights code can report problems");
L = await lc("/ping", {}, "wrong-code-1"); check(L.status === 401, "wrong code still refused");
r = await call("/ping"); check(r.j.model && !r.j.role, "full code unaffected");
env.LIGHTS_CODE = env.ACCESS_CODE; L = await lc("/ping", {}, env.ACCESS_CODE); check(L.j.model && L.j.role !== "lights", "LIGHTS_CODE equal to ACCESS_CODE never downgrades the full code");
env.LIGHTS_CODE = "short"; L = await lc("/ping", {}, "short"); check(L.status === 401, "LIGHTS_CODE under 8 characters ignored");
delete env.LIGHTS_CODE;
env.HA_TOKEN = "wrong";
r = await call("/home");
check(r.status === 502 && /rejected the access token/.test(r.j.error), "bad token reported plainly");
env.HA_TOKEN = "tok";


// --- /ask: TARS on the uplink (the watch)
{
  globalThis.askSent = [];
  const brain = await import("../worker/lib/brain.js");
  check(JSON.stringify(brain.parseTags('<scene ref="s1"/>Rip and tear.<remember>Mat likes tea</remember> <lights ref="l1 l2" power="off"/>').map((t) => t.type)) === '["scene","remember","lights"]', "brain: tags parsed in order");
  check(brain.spokenText('<cue/>Copy that. <lights ref="l1" power="off"/>') === "Copy that.", "brain: spoken text has no tags");
  check(brain.confirmLine("event", { title: "Dentist", start: "2026-12-10T15:00", allDay: false }, "2026-12-07") === "Dentist, Thursday at 3 PM. It's on the calendar.", "brain: calendar read-back with the right weekday");
  check(brain.calendarBody({ type: "event", title: "X", start: "soon" }) === null, "brain: unreadable date refused");

  // lights + memory from one reply; status has calendar headings, date key and lights; history passed through
  globalThis.askReplies = ['<remember>Mat\'s favorite scene is Showtime</remember><cue/>Back deck is lit. <lights ref="l1" power="on" brightness="40"/>'];
  haCalls.length = 0;
  r = await call("/ask", { text: "turn on the back deck light", history: [{ role: "assistant", text: "skip me" }, { role: "user", text: "hi" }, { role: "assistant", text: "Hello." }], persona: { humor: 20 } });
  const sentAsk = globalThis.askSent.pop();
  const last = sentAsk.messages[sentAsk.messages.length - 1].content;
  check(r.j.text === "Back deck is lit." && r.j.joke === true, "ask: spoken text and joke flag");
  check(/Today, \w+day, \w+ \d+/.test(last) && /DATE KEY/.test(last) && /LIGHTS\n/.test(last) && /humor 20%/.test(last) && /turn on the back deck light$/.test(last), "ask: status block with day headings, date key, lights, persona");
  check(sentAsk.messages.length === 3 && sentAsk.messages[0].content === "hi", "ask: history kept, starting with a user turn");
  check(/Galaxy Watch/.test(sentAsk.system[0].text) && sentAsk.tools && sentAsk.tools[0].name === "web_search", "ask: watch prompt with web search");
  const lt = haCalls.find((c) => c.url.endsWith("/services/light/turn_on"));
  check(lt && r.j.actions.some((a) => a.type === "lights" && a.ok), "ask: lights tag switched the light");
  check((await KV.get("memory", "json")).some((m) => /favorite scene is Showtime/.test(m.text)), "ask: remember saved a note");

  // calendar add reads back the details
  const before = calls.filter((c) => c.url.includes("googleapis.com/calendar") && c.opts.method === "POST").length;
  globalThis.askReplies = [`<event title="Dentist" start="${d(3)}T15:00"/>`];
  r = await call("/ask", { text: "add dentist" });
  check(calls.filter((c) => c.url.includes("googleapis.com/calendar") && c.opts.method === "POST").length === before + 1 && /^Dentist, \w+ at 3 PM\. It's on the calendar\.$/.test(r.j.text), "ask: event added and read back");

  // scene by ref; outlets dropped from a group
  globalThis.askReplies = ['<scene ref="s1"/>Showtime.'];
  haCalls.length = 0; r = await call("/ask", { text: "showtime" });
  check(haCalls.some((c) => /\/services\/(scene|script)\/turn_on/.test(c.url)) && r.j.actions[0].ok, "ask: scene run");

  // mail: search, then answer; actions ignored while answering from email
  gmailScope = true; env.GOOGLE_REFRESH_TOKEN = "r" + Math.random();
  globalThis.askReplies = ['<mail q="from:amazon"/>', 'Your package ships Friday. <lights ref="l1" power="off"/>'];
  haCalls.length = 0; r = await call("/ask", { text: "any amazon email?" });
  const mailTurn = globalThis.askSent.pop();
  check(/Gmail search results/.test(mailTurn.messages[mailTurn.messages.length - 1].content) && r.j.text === "Your package ships Friday.", "ask: email searched and answered");
  check(!haCalls.some((c) => c.url.includes("/services/light/")) && r.j.actions.some((a) => a.ok === false && /email/.test(a.detail)), "ask: no actions while answering from email");
  gmailScope = false; env.GOOGLE_REFRESH_TOKEN = "r" + Math.random();

  r = await call("/ask", { text: "" }); check(r.status === 502 || /Nothing/.test(r.j.error || ""), "ask: empty question refused");
  globalThis.askReplies = [];
}
// shared persona, shared conversation, streaming /ask, scene + song
{
  r = await call("/persona", { humor: 30, honesty: 101, discretion: "x" });
  check(r.j.persona.humor === 30 && r.j.persona.honesty === 100 && r.j.persona.discretion === undefined, "persona saved and clamped");
  store.delete("convo");
  globalThis.askReplies = ["Copy that, Mat."];
  r = await call("/ask", { text: "hello from the watch" });
  let sent = globalThis.askSent.pop(); let last = sent.messages[sent.messages.length - 1].content;
  check(/humor 30%/.test(last), "ask uses the shared persona");
  r = await call("/convo");
  check(r.j.turns.length === 2 && r.j.turns[0].device === "watch" && r.j.turns[1].text === "Copy that, Mat.", "ask adds both turns to the shared log");
  const since = r.j.turns[1].at;
  await call("/convo", { device: "phone", turns: [{ role: "user", text: "what about tomorrow" }, { role: "assistant", text: "Rain." }] });
  r = await call("/convo?since=" + encodeURIComponent(since));
  check(r.j.turns.length === 2 && r.j.turns[0].device === "phone", "convo since: only newer turns");
  globalThis.askReplies = ["Still raining."];
  r = await call("/ask", { text: "and friday?" });
  sent = globalThis.askSent.pop();
  check(sent.messages.length === 5 && sent.messages[0].content === "hello from the watch" && sent.messages[3].content === "Rain.", "ask continues the shared conversation (watch and phone turns)");

  // streaming: sentences as he writes, the last one right away, confirmations in the tail
  globalThis.askStream = [["<cue/>Back deck", " is lit. Anything", " else?", ` <event title="Dentist" start="${d(3)}T15:00"/>`]];
  const sres = await worker.fetch(new Request("https://w/ask", { method: "POST", headers: { "X-Access-Code": "c", "Content-Type": "application/json" }, body: JSON.stringify({ text: "deck light", stream: true }) }), env, ctx);
  const lines = (await sres.text()).trim().split("\n").map((l) => JSON.parse(l)); await settle();
  const sentences = lines.filter((l) => l.type === "sentence").map((l) => l.text);
  const done = lines.find((l) => l.type === "done");
  check(sres.headers.get("Content-Type") === "application/x-ndjson" && JSON.stringify(sentences) === '["Back deck is lit.","Anything else?"]', "stream: sentences emitted, tags removed");
  check(done && /^Dentist, \w+ at 3 PM\. It's on the calendar\.$/.test(done.tail) && done.joke === true && /Back deck is lit\. Anything else\? Dentist/.test(done.text), "stream: done carries the full text and the unsaid tail");
  // a reply that's an email lookup says nothing until the answer
  gmailScope = true; env.GOOGLE_REFRESH_TOKEN = "r" + Math.random();
  globalThis.askStream = [['<mail q="from:amazon"/>']]; globalThis.askReplies = ["It ships Friday."];
  const raw2 = await worker.fetch(new Request("https://w/ask", { method: "POST", headers: { "X-Access-Code": "c", "Content-Type": "application/json" }, body: JSON.stringify({ text: "amazon?", stream: true }) }), env, ctx);
  const l2 = (await raw2.text()).trim().split("\n").map((l) => JSON.parse(l)); await settle();
  check(!l2.some((l) => l.type === "sentence") && l2.find((l) => l.type === "done").tail === "It ships Friday.", "stream: email lookup muted, answer in the tail");
  gmailScope = false; env.GOOGLE_REFRESH_TOKEN = "r" + Math.random();
  const brain = await import("../worker/lib/brain.js");
  const said = []; const sn = new brain.Sentencer((t) => said.push(t));
  for (const p of ["Call Dr.", " Patel at", " three. Done."]) sn.push(p); sn.flush(true);
  check(JSON.stringify(said) === '["Call Dr. Patel at three.","Done."]', "sentencer: Dr. isn't a sentence end");

  // scene with its song (Scenes tile): routine with a song is cast when the TV is on
  await raw("/media?for=script.rip_and_tear", { method: "POST", headers: { "Content-Type": "audio/mpeg", "X-File-Name": "Doom.mp3" }, body: new Uint8Array([1, 2, 3, 4]) });
  streamerState = "idle"; haCalls.length = 0;
  haExtraScenes = [{ id: "script.rip_and_tear", name: "Rip and Tear", at: null }];
  r = await call("/home", { scene: "script.rip_and_tear", song: true });
  check(haCalls.some((c) => c.url.endsWith("/script/turn_on")) && haCalls.some((c) => c.url.endsWith("/play_media")) && r.j.cast && r.j.cast.ok, "scene + song: routine runs and its song goes to the TV");
  // TV off: the watch gets the song to play itself, with Stand Down to run after it
  streamerState = "off"; haCalls.length = 0;
  haExtraScenes = [{ id: "script.rip_and_tear", name: "Rip and Tear", at: null }, { id: "script.stand_down", name: "Stand Down", at: null }];
  r = await call("/home", { scene: "script.rip_and_tear", song: true });
  check(!haCalls.some((c) => c.url.endsWith("/play_media")) && r.j.cast && !r.j.cast.ok && r.j.local && /\/media\/cast\?for=script\.rip_and_tear/.test(r.j.local.url) && r.j.local.standDown === "script.stand_down", "scene + song, TV off: song handed to the watch with Stand Down");
  globalThis.askReplies = ["Copy."]; await call("/ask", { text: "hi", device: "watch" });
  const sys = JSON.stringify(globalThis.askSent.pop());
  const ref = (sys.match(/\[(s\d+)\] Rip and Tear/) || [])[1];
  globalThis.askReplies = [`<scene ref="${ref}"/>Rip and tear.`];
  r = await call("/ask", { text: "rip and tear", device: "watch" });
  const sa = r.j.actions.find((a) => a.type === "scene");
  check(ref && sa && sa.ok && sa.song && sa.song.standDown === "script.stand_down" && /media\/cast/.test(sa.song.url), "ask from the watch, TV off: song comes back for the watch to play");
  globalThis.askReplies = [`<scene ref="${ref}"/>Rip and tear.`];
  r = await call("/ask", { text: "rip and tear" });
  check(!r.j.actions.find((a) => a.type === "scene").song, "ask from the phone, TV off: no song handed back");
  haExtraScenes = []; streamerState = "off";
  await raw("/media?for=script.rip_and_tear&delete=1", { method: "POST" });
  store.delete("convo"); store.delete("persona");
}
// GET /tts streams with TARS's default voice
{
  const before = calls.length;
  const g = await worker.fetch(new Request("https://w/tts?text=Copy%20that.", { headers: { "X-Access-Code": "c" } }), env, ctx);
  const fishCall = calls.slice(before).find((c) => c.url.includes("fish.audio"));
  check(fishCall && JSON.parse(fishCall.opts.body).text === "Copy that." && JSON.parse(fishCall.opts.body).reference_id === "6a57e35f5c8244dbb5d012a3c434ec16", "GET /tts: text from the URL, TARS's voice by default");
  const n = await worker.fetch(new Request("https://w/tts?text=hi"), env, ctx); check(n.status === 401, "GET /tts needs the access code");
}
// briefing calendar: day headings with weekdays worked out (the model mixed up days from bare ISO dates)
{
  const m = await import("../worker/worker.js");
  const t = m.briefingCalendar([{ start: "2026-12-07T17:00", end: "2026-12-07T19:00", title: "Rehearsal" }, { start: "2026-12-09T17:30", end: "2026-12-09T19:30", title: "Concert" }, { start: "2026-12-12", end: "2026-12-13", allDay: true, title: "Birthday " }], "2026-12-07");
  check(/^Today, Monday, December 7:\n- 5:00 PM to 7:00 PM: Rehearsal/.test(t) && /Wednesday, December 9:\n- 5:30 PM/.test(t) && /Saturday, December 12:\n- All day: Birthday$/.test(t), "briefing calendar grouped under weekday headings");
  check(/2026-12-08 = Tomorrow, Tuesday, December 8/.test(m.dateKey("2026-12-07", 8)) && /2026-12-12 = Saturday/.test(m.dateKey("2026-12-07", 8)), "briefing date key");
  check(m.briefingCalendar([], "2026-12-07") === "Nothing scheduled.", "briefing with no events");
}
console.log(fail ? `\n${fail} FAILED` : "\nALL PASSED");
process.exit(fail ? 1 : 0);
