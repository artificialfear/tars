// Home Assistant (lights) through Workers VPC.
// env.HA is a VPC Service binding: requests go through the "tars-home" Cloudflare Tunnel to the
// Home Assistant VM on Mat's home network, and nowhere else. env.HA_TOKEN is a long-lived access
// token Mat created in Home Assistant (Profile > Security).

// One template call returns every light (and plug/switch that runs a lamp) with its room.
// A switch is only included when it's the device's main switch (same name as the device) and has
// a room, so side toggles like a plug's "LED" or a switch's "Motion sensor" setting stay out.
const TEMPLATE = `{%- set ns = namespace(o=[]) -%}
{%- for s in states.light -%}
{%- set ns.o = ns.o + [{"id": s.entity_id, "name": s.name, "area": area_name(s.entity_id) or "", "state": s.state, "bri": s.attributes.get("brightness"), "modes": s.attributes.get("supported_color_modes") or [], "cm": s.attributes.get("color_mode"), "rgb": s.attributes.get("rgb_color"), "k": s.attributes.get("color_temp_kelvin")}] -%}
{%- endfor -%}
{%- for s in states.switch -%}
{%- set dev = device_id(s.entity_id) -%}
{%- if dev and s.name in [device_attr(dev, "name_by_user"), device_attr(dev, "name")] and (s.attributes.get("device_class") or "outlet") in ["outlet", "switch"] and area_name(s.entity_id) -%}
{%- set ns.o = ns.o + [{"id": s.entity_id, "name": s.name, "area": area_name(s.entity_id) or "", "state": s.state, "bri": none, "modes": []}] -%}
{%- endif -%}
{%- endfor -%}
{%- set sc = namespace(o=[]) -%}
{%- for s in states.scene -%}
{%- set sc.o = sc.o + [{"id": s.entity_id, "name": s.name, "at": s.state}] -%}
{%- endfor -%}
{%- for s in states.script -%}
{%- set sc.o = sc.o + [{"id": s.entity_id, "name": s.name, "at": (s.attributes.last_triggered.isoformat() if s.attributes.last_triggered else none)}] -%}
{%- endfor -%}
{%- set dr = namespace(o=[]) -%}
{%- for s in states.cover -%}
{%- if s.attributes.get("device_class") in ["garage", "gate"] -%}
{%- set dv = device_id(s.entity_id) -%}
{%- set ct = (device_entities(dv) if dv else []) | select("match", "binary_sensor") | select("is_state_attr", "device_class", "garage_door") | list -%}
{%- set c = states[ct[0]] if ct else none -%}
{%- set dr.o = dr.o + [{"id": s.entity_id, "name": s.name, "area": area_name(s.entity_id) or "", "state": s.state, "since": s.last_changed.isoformat(), "contact": (c.state if c else none), "contactAt": (c.last_changed.isoformat() if c else none)}] -%}
{%- endif -%}
{%- endfor -%}
{{ {"lights": ns.o, "scenes": sc.o, "doors": dr.o} | tojson }}`;

export const homeReady = (env) => !!(env.HA && env.HA_TOKEN);

export async function ha(env, path, body, method) {
  const r = await env.HA.fetch("http://homeassistant/api" + path, {
    method: method || (body ? "POST" : "GET"),
    headers: { Authorization: "Bearer " + env.HA_TOKEN, "Content-Type": "application/json" },
    body: body ? JSON.stringify(body) : undefined,
    signal: AbortSignal.timeout(8000),
  });
  if (r.status === 401) throw new Error("Home Assistant rejected the access token.");
  if (!r.ok) throw new Error("Home Assistant answered " + r.status + ": " + (await r.text()).slice(0, 160));
  return r;
}

// Lights plus scenes and scripts (routines built in Home Assistant: Settings > Automations & scenes).
// Scenes TARS and the routines make for themselves (scene.tars_undo, scene.rip_and_tear_restore…)
// aren't listed; restorePending says a routine's "put it back" scene is waiting for Stand Down.
// script.<scene>_smooth is a scene's helper (fades Kasa bulbs up from off without a flash): hidden
// from the list, and run in place of the scene when it exists. script.monstrum_scene is driven by the
// Monstrum music automation (it needs a monster name), so it's hidden too and never counts as the active scene.
const internalScene = (id) => id === "scene.tars_undo" || id === "script.monstrum_scene" || /^scene\.[a-z0-9_]+_restore$/.test(id) || /^script\.([a-z0-9_]+_(smooth|chaos)|end_[a-z0-9_]+)$/.test(id);

// "lights:handAt" (when a light was last changed by hand) is read on every /home poll and written on every
// hand change (a slider drag sends several). To stay well inside KV's free daily limits, reads are reused for
// 20 s in this isolate and writes are skipped when this isolate wrote one under 10 s ago.
const handMem = { at: 0, value: 0, wroteAt: 0 };
async function readHandAt(env) {
  if (!env.KV) return 0;
  if (Date.now() - handMem.at < 20000) return handMem.value;
  const v = Number(await env.KV.get("lights:handAt").catch(() => 0)) || 0;
  handMem.at = Date.now(); handMem.value = Math.max(v, handMem.value);
  return handMem.value;
}
async function writeHandAt(env) {
  const now = Date.now();
  handMem.value = now; handMem.at = now;
  if (!env.KV || now - handMem.wroteAt < 10000) return;
  handMem.wroteAt = now;
  await env.KV.put("lights:handAt", String(now)).catch(() => {});
}

// MyQ says "opening" as soon as its cloud takes the command, moved or not, and keeps saying it for a minute (12/21/2026: the
// opener never moved and the watch sat on OPENING). The door's own sensor goes on within 11–14 s of a real open, so when it still
// reads closed after 18 s the door is closed, and stalled: true says why.
export const DOOR_STALL_MS = 18000;
export function realDoor(d, now = Date.now()) {
  const stalled = d.state === "opening" && d.contact === "off" && now - Date.parse(d.since || "") >= DOOR_STALL_MS;
  return { id: d.id, name: d.name, area: d.area, state: stalled ? "closed" : d.state, since: (stalled ? d.contactAt : d.since) || null, ...(stalled ? { stalled: true } : {}) };
}

export async function listHome(env) {
  const r = await ha(env, "/template", { template: TEMPLATE });
  const raw = JSON.parse(await r.text());
  const all = raw.scenes || [];
  const restorePending = all.some((x) => /_restore$/.test(x.id) && internalScene(x.id));
  const scenes = all.filter((x) => !internalScene(x.id)).map((x) => ({ id: x.id, name: x.name })).sort((a, b) => a.name.localeCompare(b.name));
  // The active scene: whichever scene or routine ran last (within 12 hours), as long as no light has been
  // changed by hand through TARS, the panel or undo since. setLights() writes that time to KV.
  const when = (x) => { const t = Date.parse(x && x.at); return Number.isFinite(t) ? t : 0; };
  const handAt = await readHandAt(env);
  let activeScene = null, latest = 0;
  for (const x of all) if (!internalScene(x.id) && when(x) > latest) { latest = when(x); activeScene = x.id; }
  if (!latest || handAt >= latest || Date.now() - latest > 12 * 3600 * 1000) activeScene = null;
  const lights = (raw.lights || [])
    .filter((x) => x.state !== "unavailable" || x.area)
    .map((x) => ({
      id: x.id,
      name: x.name,
      area: x.area,
      on: x.state === "on",
      offline: x.state === "unavailable" || x.state === "unknown",
      brightness: typeof x.bri === "number" ? Math.round((x.bri / 255) * 100) : null,
      dims: x.id.startsWith("light.") && !(x.modes.length === 1 && x.modes[0] === "onoff"),
      color: x.modes.some((m) => ["hs", "rgb", "rgbw", "rgbww", "xy"].includes(m)),
      temp: x.modes.includes("color_temp"),
      // What it's showing now: an RGB color, or a white temperature (null when unknown or plain white).
      rgb: x.state === "on" && Array.isArray(x.rgb) && x.rgb.length === 3 && !["color_temp", "white", "brightness", "onoff"].includes(x.cm) ? x.rgb.map((n) => Math.round(n)) : null,
      kelvin: x.state === "on" && x.cm === "color_temp" && typeof x.k === "number" ? Math.round(x.k) : null,
    }))
    .sort((a, b) => (a.area + a.name).localeCompare(b.area + b.name));
  // Garage doors (covers with device_class garage or gate), e.g. the Genie opener through the MyQ integration.
  const doors = (raw.doors || []).map((d) => realDoor(d));
  return { lights, scenes, restorePending, activeScene, doors };
}

// Open or close a garage door. Only the full access code gets here (worker.js refuses House Lights codes).
export async function setDoor(env, id, open) {
  if (!/^cover\.[a-z0-9_]+$/.test(String(id))) throw new Error("Bad door id.");
  await ha(env, "/services/cover/" + (open ? "open_cover" : "close_cover"), { entity_id: id });
}


// Lights with no white LEDs (RGB_ONLY_LIGHTS, comma-separated, overrides the default).
export const rgbOnlyLights = (env) => (env.RGB_ONLY_LIGHTS || "light.movie_room_lower_movie_screen_lights").split(",").map((x) => x.trim()).filter(Boolean);
// Color temperature to an RGB approximation (Tanner Helland's fit), 2000–6500 K.
export function kelvinToRgb(k) {
  const t = k / 100, c = (x) => Math.max(0, Math.min(255, Math.round(x)));
  const r = t <= 66 ? 255 : 329.698727446 * Math.pow(t - 60, -0.1332047592);
  const g = t <= 66 ? 99.4708025861 * Math.log(t) - 161.1195681661 : 288.1221695283 * Math.pow(t - 60, -0.0755148492);
  const b = t >= 66 ? 255 : t <= 19 ? 0 : 138.5177312231 * Math.log(t - 10) - 305.0447927307;
  return [c(r), c(g), c(b)];
}
const clamp = (n, lo, hi) => Math.max(lo, Math.min(hi, n));
// Fades: lights that can fade (Kasa) glide over this many seconds; Home Assistant drops the fade for
// lights that can't (Tuya, Govee), so they still switch instantly. body.transition overrides it (0–10 s).
const FADE = 2;
const fadeFor = (body) => (body && body.transition !== undefined && body.transition !== null && body.transition !== "" && Number.isFinite(Number(body.transition))
  ? clamp(Number(body.transition), 0, 10) : FADE);

// body: { scene: "scene.x" }, { undo: true }, or { ids: ["light.x", ...], on: true|false, brightness?: 0-100, color?: "red", kelvin?: 2700 }
// Any of them may add transition: seconds (default 2).
export async function setLights(env, body) {
  if (body.scene) {
    handMem.wroteAt = 0;   // the next hand change after a scene is always written
    const id = String(body.scene);
    const m = /^(scene|script)\.[a-z0-9_]+$/.exec(id);
    if (!m) throw new Error("Bad scene id.");
    if (m[1] === "scene") {
      const helper = "script." + id.slice(6) + "_smooth";
      const has = await ha(env, "/states/" + helper).then(() => true, (e) => { if (/ 404/.test(e.message)) return false; throw e; });
      // Another scene takes over from a routine: stop its song if it's playing on the Movie Room TV
      // (only TARS's own links; never a movie). Home Assistant ends the routine's lights itself.
      await stopCast(env, castTarget(env)).catch(() => {});
      if (has) { await ha(env, "/services/script/turn_on", { entity_id: helper }); return { ok: true, scene: id, via: helper }; }
    }
    await ha(env, "/services/" + m[1] + "/turn_on", m[1] === "scene" ? { entity_id: id, transition: fadeFor(body) } : { entity_id: id });
    return { ok: true, scene: id };
  }
  // Any change other than running a scene ends "the active scene" (best effort; a refused KV write is fine).
  await writeHandAt(env);
  if (body.undo) {
    // Put back whatever the last light change replaced (see the snapshot below).
    const r = await ha(env, "/template", { template: "{{ states.scene.tars_undo is not none }}" });
    if ((await r.text()).trim() !== "True") throw new Error("Nothing to undo.");
    await ha(env, "/services/scene/turn_on", { entity_id: "scene.tars_undo", transition: fadeFor(body) });
    return { ok: true, undone: true };
  }
  const ids = (Array.isArray(body.ids) ? body.ids : []).map(String).filter((id) => /^(light|switch)\.[a-z0-9_]+$/.test(id));
  if (!ids.length) throw new Error("No lights named.");
  const lights = ids.filter((id) => id.startsWith("light."));
  const switches = ids.filter((id) => id.startsWith("switch."));
  const on = body.on !== false;
  // Save how these lights are right now, so "undo" can put them back (one step).
  await ha(env, "/services/scene/create", { scene_id: "tars_undo", snapshot_entities: ids });
  const jobs = [];
  if (lights.length) {
    const data = { entity_id: lights };
    const fade = fadeFor(body); if (fade > 0) data.transition = fade;
    if (on) {
      if (Number.isFinite(Number(body.brightness)) && body.brightness !== "") data.brightness_pct = clamp(Math.round(Number(body.brightness)), 1, 100);
      if (body.color) data.color_name = String(body.color).toLowerCase().replace(/[^a-z]/g, "");
      else if (Number.isFinite(Number(body.kelvin)) && body.kelvin !== "") data.color_temp_kelvin = clamp(Math.round(Number(body.kelvin)), 2000, 6500);
    }
    // RGB-only strips (no white LEDs) go dark in white mode while still reporting "on": give them the
    // white as an RGB color instead.
    const rgbOnly = rgbOnlyLights(env);
    const split = data.color_temp_kelvin ? lights.filter((id) => rgbOnly.includes(id)) : [];
    if (split.length) {
      data.entity_id = lights.filter((id) => !split.includes(id));
      const rgbData = { ...data, entity_id: split, rgb_color: kelvinToRgb(data.color_temp_kelvin) };
      delete rgbData.color_temp_kelvin;
      jobs.push(ha(env, "/services/light/turn_on", rgbData));
    }
    // Kasa bulbs told to fade up from off to a new brightness first flash at the brightness they had
    // before, then fade. So a fading light that's off and gets a set brightness comes on at 1% (no fade)
    // and then fades up. Without a set brightness they fade in to their last level on their own.
    let rest = data.entity_id;
    if (on && data.transition && data.brightness_pct && rest.length) {
      const st = await Promise.all(rest.map((id) => ha(env, "/states/" + id).then((r) => r.json()).catch(() => null)));
      const twoStep = rest.filter((id, i) => st[i] && st[i].state === "off" && ((st[i].attributes || {}).supported_features & 32));
      if (twoStep.length) {
        rest = rest.filter((id) => !twoStep.includes(id));
        const start = { ...data, entity_id: twoStep, brightness_pct: 1, transition: 0 };
        jobs.push(ha(env, "/services/light/turn_on", start)
          .then(() => new Promise((r) => setTimeout(r, 150)))
          .then(() => ha(env, "/services/light/turn_on", { ...data, entity_id: twoStep })));
      }
    }
    if (rest.length) jobs.push(ha(env, "/services/light/" + (on ? "turn_on" : "turn_off"), { ...data, entity_id: rest }));
  }
  if (switches.length) jobs.push(ha(env, "/services/switch/" + (on ? "turn_on" : "turn_off"), { entity_id: switches }));
  await Promise.all(jobs);
  return { ok: true, count: ids.length };
}

// Read the lights back after a change (worker 2.15): is each one where it was told to be? Bulbs report
// late (and fades take a moment), so it looks a few times, about 3 s in all, and stops once they all match.
// Returns { ok: [ids], bad: [{ id, name, state }] }: state "on" or "off" (it didn't change) or "offline".
export const checkTiming = { waits: [600, 900, 1500] };
export async function checkLights(env, ids, on) {
  const want = on ? "on" : "off";
  let left = ids.filter((id) => /^(light|switch)\.[a-z0-9_]+$/.test(id));
  const all = [...left], last = {};
  for (const w of checkTiming.waits) {
    if (w) await new Promise((r) => setTimeout(r, w));
    const st = await Promise.all(left.map((id) => ha(env, "/states/" + id).then((r) => r.json()).catch(() => null)));
    left.forEach((id, i) => { last[id] = st[i]; });
    left = left.filter((id, i) => !st[i] || st[i].state !== want);
    if (!left.length) break;
  }
  const bad = left.map((id) => {
    const s = last[id];
    const state = !s || s.state === "unavailable" || s.state === "unknown" ? "offline" : s.state;
    return { id, name: (s && s.attributes && s.attributes.friendly_name) || id, state };
  });
  return { ok: all.filter((id) => !left.includes(id)), bad };
}

// Routine songs on the movie room speakers. The 4K Streamer (a Cast device) feeds the receiver over
// HDMI, so a song cast there plays on the surround system. It's only used when the streamer is on;
// Home Assistant can't see whether the receiver is on, so that part is up to whoever's in the room.
const OFF_STATES = ["off", "standby", "unavailable", "unknown"];
export const castTarget = (env) => (/^media_player\.[a-z0-9_]+$/.test(env.CAST_TARGET || "") ? env.CAST_TARGET : "media_player.movie_room_tv");

export async function castSound(env, entity, link, title, type) {
  let state = "unknown";
  try { const r = await ha(env, "/states/" + entity); state = (await r.json()).state || "unknown"; }
  catch (e) { if (!/ 404/.test(e.message)) throw e; return { ok: false, reason: "no " + entity + " in Home Assistant" }; }
  if (OFF_STATES.includes(state)) return { ok: false, reason: "the Movie Room TV is " + state, state };
  await ha(env, "/services/media_player/play_media", {
    entity_id: entity,
    media_content_id: link,
    media_content_type: type || "audio/mpeg",
    // BUFFERED: a song with a length, so the TV shows a progress bar instead of "LIVE". A blank title is
    // sent as a space, or the receiver falls back to showing the file name.
    extra: { stream_type: "BUFFERED", metadata: { metadataType: 3, title: (title || "").trim() || " " } },
  });
  return { ok: true, entity, state };
}

// Stops the song only if what the streamer is playing is one of TARS's links, so "stand down" never
// stops a movie, whichever device sent it.
export async function stopCast(env, entity) {
  let st = {};
  try { st = await (await ha(env, "/states/" + entity)).json(); } catch (e) { if (/ 404/.test(e.message)) return { ok: true, stopped: false }; throw e; }
  const playing = String((st.attributes && st.attributes.media_content_id) || "");
  if (!playing.includes("/media/cast?") || OFF_STATES.includes(st.state)) return { ok: true, stopped: false };
  await ha(env, "/services/media_player/media_stop", { entity_id: entity });
  return { ok: true, stopped: true };
}

// ---------------------------------------------------------------- phones (worker 2.27)
// Phones with the Home Assistant app (mobile_app) can get a notification from TARS: "tell Emily I'm leaving".
// Their own template call, so a problem here never breaks the lights. The notify service is
// notify.mobile_app_<device name, slugified>.
const PHONES = `{%- set ph = namespace(o=[]) -%}
{%- for e in integration_entities('mobile_app') | select('match', 'device_tracker\\.') -%}
{%- set dev = device_id(e) -%}
{%- if dev -%}
{%- set ph.o = ph.o + [{"name": device_attr(dev, "name_by_user") or device_attr(dev, "name"), "svc": "mobile_app_" + (device_attr(dev, "name") | slugify)}] -%}
{%- endif -%}
{%- endfor -%}
{{ ph.o | tojson }}`;

export async function listPhones(env) {
  const r = await ha(env, "/template", { template: PHONES });
  const list = JSON.parse(await r.text());
  return (Array.isArray(list) ? list : []).filter((p) => p && p.name && /^mobile_app_[a-z0-9_]+$/.test(p.svc));
}

// "Emily" → the phone whose name has that word ("Emily's iPhone"); null when none or more than one fits.
export function phoneFor(phones, who) {
  const w = String(who || "").toLowerCase().replace(/[^a-z0-9 ]/g, " ").trim();
  if (!w) return null;
  const words = w.split(/\s+/).filter((x) => x.length > 1 && !["phone", "the", "my"].includes(x));
  const hits = (phones || []).filter((p) => words.some((x) => p.name.toLowerCase().replace(/[^a-z0-9 ]/g, " ").split(/\s+/).includes(x) || p.name.toLowerCase().startsWith(x)));
  return hits.length === 1 ? hits[0] : null;
}

export async function tellPhone(env, phone, text) {
  await ha(env, "/services/notify/" + phone.svc, { title: "From Mat (via TARS)", message: String(text).slice(0, 300) });
}
