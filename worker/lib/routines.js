// Routines Mat sets up by voice ("every weeknight at 9:30, Late Night Vinyl"): TARS reads the plan
// back, Mat says yes, and the uplink saves it as a Home Assistant automation with an id starting
// "tars_" (shown in Home Assistant as "TARS: <name>"). Only these can be listed or deleted by voice;
// automations Mat built himself are never touched.
//
// Also: where Mat is (person.mat from the Home Assistant phone app), for TARS's status.

import { ha, rgbOnlyLights, kelvinToRgb } from "./home.js";

const DAYS = ["sun", "mon", "tue", "wed", "thu", "fri", "sat"];
const DAY_NAMES = { sun: "Sunday", mon: "Monday", tue: "Tuesday", wed: "Wednesday", thu: "Thursday", fri: "Friday", sat: "Saturday" };
export const PERSON = "person.mat";

export const slug = (s) => String(s || "").toLowerCase().replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 40);

// "weekdays", "mon wed fri", "daily", "weekends" → ["mon", …] (empty = every day)
export function parseDays(s) {
  const t = String(s || "").toLowerCase();
  if (!t || /daily|every ?day|all/.test(t)) return [];
  if (/weekday|school ?night|weeknight/.test(t)) return ["mon", "tue", "wed", "thu", "fri"];
  if (/weekend/.test(t)) return ["sat", "sun"];
  const out = [];
  for (const d of DAYS) if (new RegExp("\\b" + d).test(t)) out.push(d);
  if (/\bthur/.test(t) && !out.includes("thu")) out.push("thu");
  if (/\btues/.test(t) && !out.includes("tue")) out.push("tue");
  return out;
}

// The spec (ids already resolved from TARS's short refs):
// { name, at: "21:30", days, when: "sunset|sunrise|arrive home|leave home|arrive school|leave school",
//   offset (minutes, for sun), scene: "scene.x"|"script.x", ids: [...], power, brightness, color, kelvin,
//   onlyHome: true (only when Mat is home) }
export function buildAutomation(spec, env) {
  const name = String(spec.name || "").trim().slice(0, 60);
  if (!name) throw new Error("The routine needs a name.");
  const triggers = [], conditions = [], actions = [];
  const days = parseDays(spec.days);
  let when = "";
  const w = String(spec.when || "").toLowerCase();
  if (/^\d{1,2}:\d{2}$/.test(String(spec.at || ""))) {
    const [h, m] = spec.at.split(":").map(Number);
    if (h > 23 || m > 59) throw new Error("That time doesn't exist.");
    triggers.push({ trigger: "time", at: String(h).padStart(2, "0") + ":" + String(m).padStart(2, "0") + ":00" });
    when = "at " + clock(h, m);
  } else if (/sunset|sunrise/.test(w)) {
    const ev = w.includes("sunrise") ? "sunrise" : "sunset";
    const off = Math.max(-180, Math.min(180, Math.round(Number(spec.offset) || 0)));
    const t = { trigger: "sun", event: ev };
    if (off) t.offset = (off < 0 ? "-" : "") + String(Math.floor(Math.abs(off) / 60)).padStart(2, "0") + ":" + String(Math.abs(off) % 60).padStart(2, "0") + ":00";
    triggers.push(t);
    when = off ? Math.abs(off) + " minutes " + (off < 0 ? "before " : "after ") + ev : "at " + ev;
  } else if (/(arriv|get|come|leav)\w*.*(home|school)/.test(w) || /^(home|school)$/.test(w)) {
    const zone = /school/.test(w) ? "zone.school" : "zone.home";
    const leave = /leav/.test(w);
    triggers.push({ trigger: "zone", entity_id: PERSON, zone, event: leave ? "leave" : "enter" });
    when = (leave ? "when you leave " : "when you get to ") + (zone === "zone.home" ? "home" : "school");
  } else throw new Error("I need a time, sunrise or sunset, or arriving or leaving home or school.");
  if (days.length) {
    conditions.push({ condition: "time", weekday: days });
    when += days.length === 5 && !days.includes("sat") && !days.includes("sun") ? " on weekdays"
      : days.length === 2 && days.includes("sat") && days.includes("sun") ? " on weekends"
      : " on " + days.map((d) => DAY_NAMES[d]).join(", ");
  } else when += " every day";
  if (spec.onlyHome && !/home/.test(when)) { conditions.push({ condition: "state", entity_id: PERSON, state: "home" }); when += ", only if you're home"; }

  let what = "";
  if (spec.scene) {
    const id = String(spec.scene);
    if (!/^(scene|script)\.[a-z0-9_]+$/.test(id)) throw new Error("Unknown scene.");
    actions.push(id.startsWith("scene.") ? { action: "scene.turn_on", target: { entity_id: id }, data: { transition: 2 } } : { action: "script.turn_on", target: { entity_id: id } });
    what = spec.sceneName || id;
  }
  const ids = (spec.ids || []).map(String).filter((id) => /^(light|switch)\.[a-z0-9_]+$/.test(id));
  if (ids.length) {
    const on = !/^(off|false|0)$/i.test(String(spec.power || "on"));
    const lights = ids.filter((id) => id.startsWith("light.")), switches = ids.filter((id) => id.startsWith("switch."));
    if (lights.length) {
      if (!on) actions.push({ action: "light.turn_off", target: { entity_id: lights }, data: { transition: 2 } });
      else {
        const data = { transition: 2 };
        if (Number(spec.brightness) > 0) data.brightness_pct = Math.min(100, Math.round(Number(spec.brightness)));
        if (spec.color) data.color_name = String(spec.color).toLowerCase().replace(/[^a-z]/g, "");
        const k = Number(spec.kelvin);
        const rgbOnly = env ? rgbOnlyLights(env) : [];
        const split = k && !spec.color ? lights.filter((id) => rgbOnly.includes(id)) : [];
        const rest = lights.filter((id) => !split.includes(id));
        if (rest.length) actions.push({ action: "light.turn_on", target: { entity_id: rest }, data: k && !spec.color ? { ...data, color_temp_kelvin: Math.max(2000, Math.min(6500, k)) } : data });
        if (split.length) actions.push({ action: "light.turn_on", target: { entity_id: split }, data: { ...data, rgb_color: kelvinToRgb(k) } });
      }
    }
    if (switches.length) actions.push({ action: "switch.turn_" + (on ? "on" : "off"), target: { entity_id: switches } });
    what = (what ? what + ", plus " : "") + (spec.lightNames || ids.length + " light" + (ids.length === 1 ? "" : "s")) + " " + (on ? "on" : "off");
  }
  if (!actions.length) throw new Error("The routine needs a scene or lights to change.");
  const summary = what + " " + when;
  return {
    id: "tars_" + slug(name),
    summary,
    config: { alias: "TARS: " + name, description: "Set up by voice with TARS: " + summary + ".", mode: "single", triggers, conditions, actions },
  };
}

function clock(h, m) { return ((h % 12) || 12) + (m ? ":" + String(m).padStart(2, "0") : "") + (h < 12 ? " AM" : " PM"); }

export async function saveRoutine(env, spec) {
  const r = buildAutomation(spec, env);
  await ha(env, "/config/automation/config/" + r.id, r.config);
  return { id: r.id, name: String(spec.name).trim(), summary: r.summary };
}

// TARS-made routines: [{ id, name, on, summary }]
export async function listRoutines(env) {
  const r = await ha(env, "/states");
  const all = await r.json();
  return all.filter((s) => s.entity_id.startsWith("automation.") && String((s.attributes || {}).id || "").startsWith("tars_"))
    .map((s) => ({ id: s.attributes.id, entity: s.entity_id, name: String(s.attributes.friendly_name || "").replace(/^TARS:\s*/, ""), on: s.state === "on" }));
}

export async function deleteRoutine(env, nameOrId) {
  const list = await listRoutines(env);
  const q = String(nameOrId || "").toLowerCase().trim();
  const hit = list.find((x) => x.id === q || x.name.toLowerCase() === q) || list.find((x) => slug(x.name) === slug(q)) ||
    list.find((x) => q && x.name.toLowerCase().includes(q));
  if (!hit) throw new Error("No routine called " + nameOrId + ".");
  await ha(env, "/config/automation/config/" + hit.id, undefined, "DELETE");
  return hit;
}

export async function routineSummaries(env) {
  const list = await listRoutines(env);
  if (!list.length) return [];
  const out = await Promise.all(list.map(async (x) => {
    try { const c = await (await ha(env, "/config/automation/config/" + x.id)).json(); return { ...x, summary: String(c.description || "").replace(/^Set up by voice with TARS:\s*/, "").replace(/\.$/, "") }; }
    catch { return { ...x, summary: "" }; }
  }));
  return out;
}

export function routinesText(list) {
  if (!list.length) return "None yet.";
  return list.map((x, i) => `- [r${i + 1}] ${x.name}${x.summary ? ": " + x.summary : ""}${x.on ? "" : " (switched off)"}`).join("\n");
}

// Where Mat is: { zone: "home"|"school"|"away"|..., lat, lon, since }
export async function whereIsMat(env) {
  const s = await (await ha(env, "/states/" + PERSON)).json();
  const a = s.attributes || {};
  return { zone: String(s.state || "unknown"), lat: a.latitude, lon: a.longitude, since: s.last_changed };
}
export async function homeSpot(env) {
  const a = ((await (await ha(env, "/states/zone.home")).json()).attributes) || {};
  return Number.isFinite(a.latitude) && Number.isFinite(a.longitude) ? { lat: a.latitude, lon: a.longitude } : null;
}
export function locationText(loc) {
  if (!loc || !loc.zone || loc.zone === "unknown") return "Unknown right now.";
  const z = loc.zone.toLowerCase();
  if (z === "home") return "Mat is at home.";
  if (z === "school") return "Mat is at school (STEM Academy at Bartlett).";
  if (z === "not_home") return "Mat is out (not at home or school).";
  return "Mat is at " + loc.zone + ".";
}

// Straight-line distance in km.
export function km(a, b) {
  const R = 6371, rad = Math.PI / 180;
  const dLat = (b.lat - a.lat) * rad, dLon = (b.lon - a.lon) * rad;
  const x = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * rad) * Math.cos(b.lat * rad) * Math.sin(dLon / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(x));
}
