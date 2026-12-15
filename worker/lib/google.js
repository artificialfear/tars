// Google sign-in (OAuth) and Google Calendar API helpers.
// ---------------------------------------------------------------------------
// Google sign-in and tokens
// ---------------------------------------------------------------------------

let cachedToken = null, cachedTokenExpires = 0, cachedScope = "", cachedFor = "";
async function googleAccessToken(env) {
  // A new sign-in (new refresh token, e.g. after adding Gmail) starts fresh instead of reusing the old access.
  if (cachedToken && cachedFor === env.GOOGLE_REFRESH_TOKEN && Date.now() < cachedTokenExpires - 60000) return cachedToken;
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      client_id: env.GOOGLE_CLIENT_ID,
      client_secret: env.GOOGLE_CLIENT_SECRET,
      refresh_token: env.GOOGLE_REFRESH_TOKEN,
      grant_type: "refresh_token",
    }),
  });
  const j = await r.json();
  if (!r.ok) throw new Error("Google sign-in expired or was revoked (" + (j.error || r.status) + "). Run /google/connect again.");
  cachedToken = j.access_token; cachedScope = j.scope || ""; cachedFor = env.GOOGLE_REFRESH_TOKEN;
  cachedTokenExpires = Date.now() + (j.expires_in || 3600) * 1000;
  return cachedToken;
}

// The permissions the current sign-in actually has (space-separated), e.g. to tell whether Gmail was allowed.
async function googleScopes(env) { await googleAccessToken(env); return cachedScope; }

async function hmac(key, msg) {
  const k = await crypto.subtle.importKey("raw", new TextEncoder().encode(key), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("HMAC", k, new TextEncoder().encode(msg));
  return btoa(String.fromCharCode(...new Uint8Array(sig))).replace(/[+/=]/g, "");
}

function page(title, bodyHtml) {
  return new Response(`<!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${title}</title>
<style>body{background:#0b0c0e;color:#e8eaed;font-family:Menlo,Consolas,monospace;max-width:640px;margin:40px auto;padding:0 16px;line-height:1.5}
textarea{width:100%;height:110px;background:#15171b;color:#ffb547;border:1px solid #333;border-radius:8px;padding:10px;font:inherit}
button{margin-top:10px;padding:10px 16px;border-radius:8px;border:1px solid #ffb547;background:none;color:#ffb547;font:inherit;cursor:pointer}
code{color:#ffb547}</style></head><body>${bodyHtml}</body></html>`, { headers: { "Content-Type": "text/html; charset=utf-8" } });
}

async function googleSignIn(url, env) {
  if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET) {
    return page("TARS", "<h2>Not ready</h2><p>Add <code>GOOGLE_CLIENT_ID</code> and <code>GOOGLE_CLIENT_SECRET</code> to the worker first.</p>");
  }
  const redirect = url.origin + "/google/callback";
  if (url.pathname === "/google/connect") {
    if (!env.ACCESS_CODE || url.searchParams.get("code") !== env.ACCESS_CODE) {
      return page("TARS", "<h2>Access code rejected</h2><p>Open <code>/google/connect?code=YOUR_ACCESS_CODE</code>.</p>");
    }
    // ?for=youtube (worker 2.27): a separate sign-in just for the channel's stats (pick the Artificial Fear
    // account, even a brand account); the calendar/Gmail sign-in isn't touched.
    // ?for=hub (worker 2.28): a read-only sign-in so TARS can call the Raven Band Hub (an "Only myself" web app).
    const forYt = url.searchParams.get("for") === "youtube", forHub = url.searchParams.get("for") === "hub";
    const nonce = (forYt ? "yt-" : forHub ? "hub-" : "") + crypto.randomUUID();
    const state = nonce + "." + (await hmac(env.ACCESS_CODE, nonce));
    const auth = new URL("https://accounts.google.com/o/oauth2/v2/auth");
    auth.search = new URLSearchParams({
      client_id: env.GOOGLE_CLIENT_ID, redirect_uri: redirect, response_type: "code",
      scope: forYt ? "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly"
        : forHub ? "https://www.googleapis.com/auth/drive.readonly"
        : "https://www.googleapis.com/auth/calendar.events https://www.googleapis.com/auth/gmail.readonly https://www.googleapis.com/auth/spreadsheets.readonly",
      ...(forYt || forHub ? {} : { include_granted_scopes: "true" }),
      access_type: "offline", prompt: forYt || forHub ? "consent select_account" : "consent", state,
    }).toString();
    return Response.redirect(auth.toString(), 302);
  }
  // callback
  const [nonce, sig] = String(url.searchParams.get("state") || "").split(".");
  if (!nonce || !sig || sig !== (await hmac(env.ACCESS_CODE || "", nonce))) {
    return page("TARS", "<h2>Sign-in link expired or invalid</h2><p>Start again from <code>/google/connect</code>.</p>");
  }
  if (url.searchParams.get("error")) {
    return page("TARS", "<h2>Google sign-in was cancelled</h2><p>" + url.searchParams.get("error").replace(/[<>&]/g, "") + "</p>");
  }
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      code: url.searchParams.get("code") || "", client_id: env.GOOGLE_CLIENT_ID,
      client_secret: env.GOOGLE_CLIENT_SECRET, redirect_uri: redirect, grant_type: "authorization_code",
    }),
  });
  const j = await r.json();
  if (!r.ok || !j.refresh_token) {
    return page("TARS", "<h2>Google didn't return a refresh token</h2><p>" + String(j.error_description || j.error || "Try /google/connect again.").replace(/[<>&]/g, "") + "</p>");
  }
  if (nonce.startsWith("hub-")) {
    if (!env.KV) return page("TARS", "<h2>No storage</h2><p>The uplink needs its KV store to keep the Hub sign-in.</p>");
    await env.KV.put("hub:refresh", j.refresh_token);
    return page("TARS: Raven Band Hub connected", `<h2>Raven Band Hub connected</h2><p>TARS can now ask the Hub what needs you, mark rehearsal etiquette and open or close the pass-off line. Nothing to copy: you can close this tab.</p>`);
  }
  if (nonce.startsWith("yt-")) {
    if (!env.KV) return page("TARS", "<h2>No storage</h2><p>The uplink needs its KV store to keep the YouTube sign-in.</p>");
    await env.KV.put("yt:refresh", j.refresh_token);
    return page("TARS: YouTube connected", `<h2>YouTube connected</h2><p>TARS can now read your channel's stats (views, subscribers, watch time). Nothing else to copy: you can close this tab and ask him "How's the channel doing?"</p>`);
  }
  return page("TARS: Google connected", `<h2>Google connected (Calendar, plus Gmail and Sheets read-only)</h2>
<p>Last step: copy this token into your Cloudflare worker as a <b>Secret</b> named <code>GOOGLE_REFRESH_TOKEN</code>, then deploy.</p>
<textarea id="t" readonly>${j.refresh_token}</textarea>
<button onclick="navigator.clipboard.writeText(document.getElementById('t').value).then(()=>this.textContent='Copied')">Copy token</button>
<p>Treat it like a password. Close this tab when you're done; it won't be shown again.</p>`);
}

function addDays(isoDate, n) {
  const d = new Date(isoDate + "T00:00:00Z"); d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}
function addMinutes(isoLocal, n) {
  const d = new Date(isoLocal + ":00Z"); d.setUTCMinutes(d.getUTCMinutes() + n);
  return d.toISOString().slice(0, 16);
}

export { googleAccessToken, googleScopes, googleSignIn, addDays, addMinutes, hmac };
