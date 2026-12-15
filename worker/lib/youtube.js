// YouTube stats for Mat's channel, Artificial Fear (worker 2.27). Read-only.
// A separate Google sign-in from the calendar/Gmail one (/google/connect?for=youtube), so Mat can pick the
// channel's account (it may be a brand account) without touching the calendar sign-in. Its refresh token is
// kept in KV "yt:refresh" (private to the uplink). Two APIs: YouTube Data (channel totals, latest uploads)
// and YouTube Analytics (last 7 / 28 days; Google's numbers run about two days behind).

export const YT_SCOPES = "https://www.googleapis.com/auth/youtube.readonly https://www.googleapis.com/auth/yt-analytics.readonly";

let ytCached = null, ytExpires = 0, ytFor = "";
export async function ytReady(env) { return !!(env.KV && env.GOOGLE_CLIENT_ID && (await env.KV.get("yt:refresh"))); }

async function ytToken(env) {
  const refresh = env.KV ? await env.KV.get("yt:refresh") : null;
  if (!refresh) throw new Error("YouTube isn't connected yet. Open /google/connect?for=youtube on the uplink.");
  if (ytCached && ytFor === refresh && Date.now() < ytExpires - 60000) return ytCached;
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ client_id: env.GOOGLE_CLIENT_ID, client_secret: env.GOOGLE_CLIENT_SECRET, refresh_token: refresh, grant_type: "refresh_token" }),
  });
  const j = await r.json();
  if (!r.ok) throw new Error("The YouTube sign-in expired or was revoked (" + (j.error || r.status) + "). Connect it again.");
  ytCached = j.access_token; ytFor = refresh; ytExpires = Date.now() + (j.expires_in || 3600) * 1000;
  return ytCached;
}

async function yt(env, url) {
  const r = await fetch(url, { headers: { Authorization: "Bearer " + (await ytToken(env)) } });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error("YouTube " + r.status + ": " + ((j.error && j.error.message) || "error").slice(0, 160));
  return j;
}

const n = (v) => Number(v) || 0;
const fmt = (v) => n(v).toLocaleString("en-US");
const ymd = (d) => d.toISOString().slice(0, 10);
// Calendar days in Savannah, so "yesterday" means yesterday, not 24 hours ago.
const dayOf = (t) => Date.parse(new Date(t).toLocaleDateString("en-CA", { timeZone: "America/New_York" }) + "T00:00:00Z");
function ago(iso, now) {
  const days = Math.round((dayOf(now) - dayOf(Date.parse(iso))) / 86400000);
  return days <= 0 ? "today" : days === 1 ? "yesterday" : days + " days ago";
}

// Plain text for Claude: channel totals, latest uploads with their numbers, last 7 and 28 days, top videos this week.
export async function ytStats(env, now = Date.now()) {
  const D = "https://www.googleapis.com/youtube/v3/";
  const ch = await yt(env, D + "channels?part=snippet,statistics,contentDetails&mine=true");
  const c = (ch.items || [])[0];
  if (!c) throw new Error("No YouTube channel on the connected account. Connect again and pick the Artificial Fear channel.");
  const lines = [`Channel: ${c.snippet.title}. ${fmt(c.statistics.subscriberCount)} subscribers, ${fmt(c.statistics.viewCount)} views all time, ${fmt(c.statistics.videoCount)} videos.`];

  const uploads = c.contentDetails && c.contentDetails.relatedPlaylists && c.contentDetails.relatedPlaylists.uploads;
  let latest = [];
  if (uploads) {
    const pl = await yt(env, D + "playlistItems?part=contentDetails&maxResults=3&playlistId=" + encodeURIComponent(uploads));
    const ids = (pl.items || []).map((i) => i.contentDetails.videoId).filter(Boolean);
    if (ids.length) {
      const v = await yt(env, D + "videos?part=snippet,statistics&id=" + ids.join(","));
      latest = (v.items || []).sort((a, b) => b.snippet.publishedAt.localeCompare(a.snippet.publishedAt));
      lines.push("Latest uploads:");
      for (const x of latest) lines.push(`- "${x.snippet.title}" (posted ${ago(x.snippet.publishedAt, now)}): ${fmt(x.statistics.viewCount)} views, ${fmt(x.statistics.likeCount)} likes, ${fmt(x.statistics.commentCount)} comments.`);
    }
  }

  // Analytics: end two days back (Google's data lags), 7- and 28-day windows.
  const end = new Date(now - 2 * 86400000);
  const A = "https://youtubeanalytics.googleapis.com/v2/reports?ids=channel==MINE&endDate=" + ymd(end);
  try {
    for (const days of [7, 28]) {
      const start = new Date(end.getTime() - (days - 1) * 86400000);
      const r = await yt(env, A + "&startDate=" + ymd(start) + "&metrics=views,estimatedMinutesWatched,subscribersGained,subscribersLost");
      const row = (r.rows || [])[0] || [0, 0, 0, 0];
      lines.push(`Last ${days} days (to ${ymd(end)}): ${fmt(row[0])} views, ${fmt(Math.round(n(row[1]) / 60))} hours watched, ${fmt(row[2])} subscribers gained, ${fmt(row[3])} lost (net ${n(row[2]) - n(row[3]) >= 0 ? "+" : ""}${fmt(n(row[2]) - n(row[3]))}).`);
    }
    const start7 = new Date(end.getTime() - 6 * 86400000);
    const top = await yt(env, A + "&startDate=" + ymd(start7) + "&metrics=views&dimensions=video&sort=-views&maxResults=5");
    const ids = (top.rows || []).map((r) => r[0]);
    if (ids.length) {
      const v = await yt(env, D + "videos?part=snippet&id=" + ids.join(","));
      const title = Object.fromEntries((v.items || []).map((x) => [x.id, x.snippet.title]));
      lines.push("Top videos the last 7 days: " + top.rows.map((r) => `"${title[r[0]] || r[0]}" ${fmt(r[1])}`).join("; ") + ".");
    }
  } catch (e) {
    lines.push("(Analytics unavailable: " + e.message + ")");
  }
  return lines.join("\n");
}
