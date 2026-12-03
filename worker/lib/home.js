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
{%- set sc.o = sc.o + [{"id": s.entity_id, "name": s.name}] -%}
{%- endfor -%}
{%- for s in states.script -%}
{%- set sc.o = sc.o + [{"id": s.entity_id, "name": s.name}] -%}
{%- endfor -%}
{{ {"lights": ns.o, "scenes": sc.o} | tojson }}`;

export const homeReady = (env) => !!(env.HA && env.HA_TOKEN);

async function ha(env, path, body) {
  const r = await env.HA.fetch("http://homeassistant/api" + path, {
    method: body ? "POST" : "GET",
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
const internalScene = (id) => id === "scene.tars_undo" || /^scene\.[a-z0-9_]+_restore$/.test(id);

export async function listHome(env) {
  const r = await ha(env, "/template", { template: TEMPLATE });
  const raw = JSON.parse(await r.text());
  const all = raw.scenes || [];
  const restorePending = all.some((x) => /_restore$/.test(x.id) && internalScene(x.id));
  const scenes = all.filter((x) => !internalScene(x.id)).map((x) => ({ id: x.id, name: x.name })).sort((a, b) => a.name.localeCompare(b.name));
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
  return { lights, scenes, restorePending };
}

const clamp = (n, lo, hi) => Math.max(lo, Math.min(hi, n));
// Fades: lights that can fade (Kasa) glide over this many seconds; Home Assistant drops the fade for
// lights that can't (Tuya, Govee), so they still switch instantly. body.transition overrides it (0–10 s).
const FADE = 1.5;
const fadeFor = (body) => (body && body.transition !== undefined && body.transition !== null && body.transition !== "" && Number.isFinite(Number(body.transition))
  ? clamp(Number(body.transition), 0, 10) : FADE);

// body: { scene: "scene.x" }, { undo: true }, or { ids: ["light.x", ...], on: true|false, brightness?: 0-100, color?: "red", kelvin?: 2700 }
// Any of them may add transition: seconds (default 1.5).
export async function setLights(env, body) {
  if (body.scene) {
    const id = String(body.scene);
    const m = /^(scene|script)\.[a-z0-9_]+$/.exec(id);
    if (!m) throw new Error("Bad scene id.");
    await ha(env, "/services/" + m[1] + "/turn_on", m[1] === "scene" ? { entity_id: id, transition: fadeFor(body) } : { entity_id: id });
    return { ok: true, scene: id };
  }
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
    jobs.push(ha(env, "/services/light/" + (on ? "turn_on" : "turn_off"), data));
  }
  if (switches.length) jobs.push(ha(env, "/services/switch/" + (on ? "turn_on" : "turn_off"), { entity_id: switches }));
  await Promise.all(jobs);
  return { ok: true, count: ids.length };
}
