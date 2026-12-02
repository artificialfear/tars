/**
 * TARS uplink — Cloudflare Worker
 *
 * Holds the API keys so they never appear in the public GitHub repo.
 * Routes:
 *   POST /chat  -> Anthropic Messages API (streamed back to the page)
 *   POST /tts   -> Fish Audio text-to-speech (returns MP3)
 *   GET  /ping  -> health check (also verifies the access code)
 *
 * Settings (Cloudflare dashboard > Worker > Settings > Variables and Secrets):
 *   ANTHROPIC_API_KEY  (secret)  your Anthropic key
 *   FISH_API_KEY       (secret)  your Fish Audio key
 *   ACCESS_CODE        (secret)  any passphrase; the TARS page must send it
 *   CLAUDE_MODEL       (text, optional) default: claude-haiku-5-5
 *   FISH_MODEL         (text, optional) default: s2.1-pro
 *   ALLOWED_ORIGINS    (text, optional) comma list; default allows
 *                      https://artificialfear.github.io and localhost
 */

const DEFAULT_ORIGINS = [
  "https://artificialfear.github.io",
  "http://localhost:8000",
  "http://127.0.0.1:8000",
];

export default {
  async fetch(request, env) {
    const origin = request.headers.get("Origin") || "";
    const allowed = (env.ALLOWED_ORIGINS
      ? env.ALLOWED_ORIGINS.split(",").map((s) => s.trim())
      : DEFAULT_ORIGINS);
    const cors = {
      "Access-Control-Allow-Origin": allowed.includes(origin) ? origin : allowed[0],
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, X-Access-Code",
      "Access-Control-Max-Age": "86400",
      "Vary": "Origin",
    };

    if (request.method === "OPTIONS") return new Response(null, { headers: cors });

    const json = (obj, status = 200) =>
      new Response(JSON.stringify(obj), {
        status,
        headers: { ...cors, "Content-Type": "application/json" },
      });

    // Access code check (keeps strangers from spending your API credit)
    const code = request.headers.get("X-Access-Code") || "";
    if (!env.ACCESS_CODE || code !== env.ACCESS_CODE) {
      return json({ error: "Access code rejected." }, 401);
    }

    const url = new URL(request.url);

    try {
      if (url.pathname === "/ping") {
        return json({
          ok: true,
          claude: !!env.ANTHROPIC_API_KEY,
          fish: !!env.FISH_API_KEY,
          model: env.CLAUDE_MODEL || "claude-haiku-5-5",
        });
      }

      if (url.pathname === "/chat" && request.method === "POST") {
        const body = await request.json();
        const messages = Array.isArray(body.messages) ? body.messages.slice(-30) : [];
        if (!messages.length) return json({ error: "No messages." }, 400);

        const upstream = await fetch("https://api.anthropic.com/v1/messages", {
          method: "POST",
          headers: {
            "x-api-key": env.ANTHROPIC_API_KEY,
            "anthropic-version": "2023-06-01",
            "content-type": "application/json",
          },
          body: JSON.stringify({
            model: env.CLAUDE_MODEL || "claude-haiku-5-5",
            max_tokens: Math.min(Number(body.max_tokens) || 400, 800),
            system: String(body.system || "").slice(0, 12000),
            messages,
            stream: true,
          }),
        });

        if (!upstream.ok) {
          const detail = await upstream.text();
          return json({ error: "Claude error " + upstream.status, detail }, 502);
        }
        return new Response(upstream.body, {
          headers: { ...cors, "Content-Type": "text/event-stream", "Cache-Control": "no-cache" },
        });
      }

      if (url.pathname === "/tts" && request.method === "POST") {
        const body = await request.json();
        const text = String(body.text || "").slice(0, 1500);
        if (!text.trim()) return json({ error: "No text." }, 400);

        const upstream = await fetch("https://api.fish.audio/v1/tts", {
          method: "POST",
          headers: {
            "Authorization": "Bearer " + env.FISH_API_KEY,
            "Content-Type": "application/json",
            "model": env.FISH_MODEL || "s2.1-pro",
          },
          body: JSON.stringify({
            text,
            reference_id: String(body.voice || ""),
            format: "mp3",
            latency: "balanced",
          }),
        });

        if (!upstream.ok) {
          const detail = await upstream.text();
          return json({ error: "Fish Audio error " + upstream.status, detail }, 502);
        }
        return new Response(upstream.body, {
          headers: { ...cors, "Content-Type": "audio/mpeg" },
        });
      }

      return json({ error: "Unknown route." }, 404);
    } catch (err) {
      return json({ error: "Uplink failure: " + err.message }, 500);
    }
  },
};
