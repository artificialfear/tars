// Raven Band Hub bridge (worker 2.28): TARS runs a few of the Hub's tools by voice.
// The Hub is Mat's Apps Script web app, deployed "Execute as me, Only myself". Google lets a request through
// only when it carries Mat's own sign-in, so TARS has a separate read-only Google sign-in just for this
// (/google/connect?for=hub, scope drive.readonly, refresh token in KV "hub:refresh"). The Hub's /exec link is
// kept in KV settings.hub.url (never in this public repo). The Hub side (TarsBridge.js, private repo) only
// answers these actions: needs, etq, line, ping.

export const HUB_SCOPE = "https://www.googleapis.com/auth/drive.readonly";
export const validHubUrl = (u) => typeof u === "string" && /^https:\/\/script\.google\.com\/macros\/s\/[A-Za-z0-9_-]{20,}\/exec$/.test(u);

async function hubUrl(env) {
  const s = env.KV ? await env.KV.get("settings", "json") : null;
  return s && s.hub && validHubUrl(s.hub.url) ? s.hub.url : "";
}
export async function hubReady(env) {
  if (!env.KV || !env.GOOGLE_CLIENT_ID) return false;
  return !!((await env.KV.get("hub:refresh")) && (await hubUrl(env)));
}

let hubCached = null, hubExpires = 0, hubFor = "";
async function hubToken(env) {
  const refresh = env.KV ? await env.KV.get("hub:refresh") : null;
  if (!refresh) throw new Error("The Hub isn't connected yet. Open /google/connect?for=hub on the uplink.");
  if (hubCached && hubFor === refresh && Date.now() < hubExpires - 60000) return hubCached;
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ client_id: env.GOOGLE_CLIENT_ID, client_secret: env.GOOGLE_CLIENT_SECRET, refresh_token: refresh, grant_type: "refresh_token" }),
  });
  const j = await r.json();
  if (!r.ok) throw new Error("The Hub sign-in expired or was revoked (" + (j.error || r.status) + "). Connect it again.");
  hubCached = j.access_token; hubFor = refresh; hubExpires = Date.now() + (j.expires_in || 3600) * 1000;
  return hubCached;
}

// One action → the Hub's JSON answer ({ ok, text, … } or { ok: false, error | ask, choices }).
// Apps Script answers a POST with a redirect to the result; fetch follows it (as a GET, which is what it wants).
export async function hubCall(env, body) {
  const url = await hubUrl(env);
  if (!url) throw new Error("The Hub's link isn't set on the uplink yet.");
  const r = await fetch(url, {
    method: "POST", redirect: "follow",
    headers: { Authorization: "Bearer " + (await hubToken(env)), "Content-Type": "application/json" },
    body: JSON.stringify(body), signal: AbortSignal.timeout(25000),
  });
  const txt = await r.text();
  if (r.status === 401 || r.status === 403) throw new Error("The Hub refused TARS's sign-in (" + r.status + "). Connect it again.");
  if (!r.ok) throw new Error("The Hub answered " + r.status + ".");
  try { return JSON.parse(txt); }
  catch { throw new Error(/<html/i.test(txt) ? "The Hub sent a page instead of an answer (is the Hub update live?)." : "The Hub's answer couldn't be read."); }
}

// What TARS says after an etiquette or line tag ran.
export function hubSayLine(type, r) {
  if (r && r.ok) return r.text || "Done.";
  if (r && r.ask && Array.isArray(r.choices) && r.choices.length) return "Which one: " + r.choices.join(", or ") + "?";
  return "Correction: " + ((r && r.error) || "the Hub didn't take that.") + (type === "etq" || type === "passoff" ? " Nothing was marked." : "");
}
