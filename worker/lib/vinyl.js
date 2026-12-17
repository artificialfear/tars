// The Vinyl Vault (worker 2.39, Mat 12/16/2026): Mat's records, the family's, and Chris's movies. Reading goes straight to the
// Sheet with the read-only Google sign-in; logging a spin goes through the Vault's own app, which needs the family passcode
// (KV "vinyl:code", typed by Mat in the phone app's settings; never sent back out).
//   settings.vinyl = { sheet, owner, url }
import { batch } from "./band.js";
import { plain } from "./brain.js";

export const validVaultUrl = (u) => typeof u === "string" && /^https:\/\/script\.google\.com\/macros\/s\/[A-Za-z0-9_-]{20,}\/exec$/.test(u);
const conf = async (env) => { const s = env.KV ? await env.KV.get("settings", "json").catch(() => null) : null; return (s && s.vinyl) || null; };
export const vinylReady = async (env) => { const c = await conf(env); return !!(c && c.sheet && env.GOOGLE_REFRESH_TOKEN); };
export const canSpin = async (env) => { const c = await conf(env); return !!(c && c.url && env.KV && (await env.KV.get("vinyl:code").catch(() => null))); };

const un = (s) => String(s || "").replace(/^'/, "").replace(/[<>\[\]{}"]/g, "").replace(/\s+/g, " ").trim();
// "Kyle Dixon (2), Michael Stein" → no Discogs numbers; "Godzilla (Original Motion Picture Soundtrack)" → "Godzilla".
const artistOf = (s) => un(s).replace(/ \(\d+\)/g, "").slice(0, 80);
export const titleOf = (s) => { const t = un(s).replace(/\s*\((?:[^()]*\b(?:soundtrack|score|original|colonna sonora|music from|vinyl edition|tv series)\b[^()]*|\d{4}-\d{4})\)/gi, "").trim(); return (t || un(s)).slice(0, 90); };

// The Vault keeps times in UTC; an evening spin belongs to that evening.
const localDay = (iso, env) => { const t = Date.parse(String(iso || "").replace(/^'/, "")); return Number.isFinite(t) ? new Date(t).toLocaleDateString("en-CA", { timeZone: env.TZ || env.TIMEZONE || "America/New_York" }) : ""; };
let cached = null, cachedFor = "", cachedAt = 0;
export async function readVault(env, { fresh = false } = {}) {
  const c = await conf(env); if (!c || !c.sheet) throw new Error("The Vinyl Vault isn't connected yet.");
  if (!fresh && cached && cachedFor === c.sheet && Date.now() - cachedAt < 120000) return cached;
  const [a, b, m] = await batch(env, c.sheet, ["Records!A2:I6000", "Records!R2:V6000", "Records!Y2:Y6000"]);
  const all = a.map((r, i) => ({ id: r[0], row: i + 2, owner: un(r[1]), artist: artistOf(r[2]), title: titleOf(r[3]), year: un(r[4]), format: un(r[8]).slice(0, 60),
    value: Number((b[i] || [])[0]) || 0, shelf: un((b[i] || [])[2]), spins: Number((b[i] || [])[3]) || 0, last: localDay((b[i] || [])[4], env), movie: un((m[i] || [])[0]) === "movie" })).filter((r) => r.id && r.title);
  cached = { owner: c.owner || "Mat", sheet: c.sheet, all }; cachedFor = c.sheet; cachedAt = Date.now();
  return cached;
}
export const dropVault = () => { cached = null; };

/* ---------- finding a record by what he said (speech, so a letter or two off is fine) ---------- */
const SKIP = new Set("the a an of and by on in to for my our album record vinyl lp movie film blu ray bluray copy soundtrack score do i have own we".split(" "));
const words = (s) => plain(String(s).normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/³/g, " 3")).replace(/'s\b/g, "").replace(/'/g, "").split(" ").filter((w) => w && !SKIP.has(w));
const dist = (a, b) => { let p = Array.from({ length: b.length + 1 }, (_, i) => i); for (let i = 1; i <= a.length; i++) { const c = [i]; for (let j = 1; j <= b.length; j++) c[j] = Math.min(p[j] + 1, c[j - 1] + 1, p[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1)); p = c; } return p[b.length]; };
const near = (a, b) => a === b || (a.length > 4 && b.length > 4 && dist(a, b) <= (Math.max(a.length, b.length) > 7 ? 2 : 1));
export function findRecords(said, list, least = 0) {
  const q = words(said); if (!q.length) return [];
  const bare = (s) => words(s).join(" ");
  const exact = list.filter((r) => bare(r.title) === q.join(" ") || bare(r.artist + " " + r.title) === q.join(" ") || bare(r.title + " " + r.artist) === q.join(" "));
  if (exact.length) return exact;
  const s = list.map((r) => { const t = words(r.artist + " " + r.title); return { r, n: q.filter((w) => t.some((x) => near(w, x))).length / q.length }; }).filter((x) => x.n >= (least || (q.length < 3 ? 1 : 0.65)));
  const best = Math.max(0, ...s.map((x) => x.n));
  return s.filter((x) => x.n === best).map((x) => x.r);
}

const day = (ymd, today) => { if (!ymd) return ""; const d = new Date(ymd + "T12:00:00Z"); return ymd === today ? "today" : d.toLocaleDateString("en-US", { month: "long", day: "numeric", ...(ymd.slice(0, 4) !== today.slice(0, 4) ? { year: "numeric" } : {}), timeZone: "UTC" }); };
const name = (r) => (r.artist ? r.artist + ", " : "") + r.title + (r.year ? " (" + r.year + ")" : "");
const mine = (r, today) => `${name(r)}: ${r.format || "vinyl"}; ${r.spins ? "played " + (r.spins === 1 ? "once" : r.spins + " times") + (r.last ? ", last " + day(r.last, today) : "") : "never played"}${r.shelf ? "; shelf " + r.shelf : ""}${r.value ? "; lowest Discogs price about $" + Math.round(r.value) : ""}`;
// The longest-waiting records come up first, with some luck in it: the same idea as the app's own picker.
export function crateOrder(list, now, rand = Math.random) {
  const w = (r) => (!r.spins ? 10 : r.last && now - Date.parse(r.last + "T12:00:00Z") < 86400000 ? 0.05 : 1 + Math.min(12, (now - Date.parse((r.last || "2026-01-01") + "T12:00:00Z")) / 86400000 / 14));
  return list.map((r) => ({ r, k: Math.pow(rand(), 1 / w(r)) })).sort((a, b) => b.k - a.k).map((x) => x.r);
}

// q: { find } | { pick } | { stats } → { text, crate: [{ artist, title }] } (crate only for a pick)
export async function vinylLookup(env, q, { today, now = Date.now(), rand } = {}) {
  const v = await readVault(env), his = v.all.filter((r) => r.owner === v.owner && !r.movie);
  if (q.pick !== undefined) {
    const list = crateOrder(his, now, rand).slice(0, 60);
    return { text: `Mat's records, the ones that have waited longest near the top:\n` + list.map((r) => `- ${name(r)}${r.spins ? ", last played " + day(r.last, today) : ", never played"}${r.shelf ? ", shelf " + r.shelf : ""}`).join("\n"), crate: list.map(({ artist, title }) => ({ artist, title })) };
  }
  if (q.find) {
    const hit = findRecords(q.find, v.all), out = [], a = hit.filter((r) => r.owner === v.owner && !r.movie), fam = hit.filter((r) => !a.includes(r));
    if (a.length) out.push(`Mat has ${a.length === 1 ? "it" : a.length + " matches"}:\n` + a.slice(0, 8).map((r) => "- " + mine(r, today)).join("\n"));
    else out.push(`Nothing called "${un(q.find).slice(0, 80)}" in Mat's own ${his.length} records.`);
    if (fam.length) out.push("Others in the family:\n" + fam.slice(0, 8).map((r) => `- ${r.owner} has ${name(r)} on ${r.movie ? r.format || "disc" : "vinyl"}`).join("\n") + (fam.length > 8 ? `\n- and ${fam.length - 8} more` : ""));
    if (!hit.length) {      // maybe it's a song: the track lists are only read then
      const t = await songs(env, v, q.find).catch(() => []);
      const close = t.length ? [] : findRecords(q.find, v.all, 0.5).slice(0, 4);
      if (close.length) out.push("Closest by name, in case he was misheard: " + close.map((r) => `${name(r)}, ${r.owner === v.owner ? "Mat's" : r.owner + "'s"}`).join("; ") + ".");
      if (t.length) out.push("But it's a track on: " + t.slice(0, 4).map((x) => `${name(x.r)} ("${x.song}", side ${x.pos}), ${x.r.owner === v.owner ? "Mat's" : x.r.owner + "'s"}`).join("; "));
    }
    return { text: out.join("\n") };
  }
  const total = his.reduce((n, r) => n + r.value, 0), by = (f) => [...his].sort(f), top = by((a, b) => b.spins - a.spins).filter((r) => r.spins).slice(0, 3);
  const owners = [...new Set(v.all.map((r) => r.owner))].filter((o) => o !== v.owner).map((o) => { const x = v.all.filter((r) => r.owner === o), m = x.filter((r) => r.movie).length; return `${o} ${x.length - m} records${m ? " and " + m + " movies" : ""}`; });
  return { text: [`Mat has ${his.length} records, ${his.filter((r) => !r.spins).length} never played since he started logging. Lowest Discogs prices add up to about $${Math.round(total)}.`,
    top.length ? "Most played: " + top.map((r) => `${name(r)}, ${r.spins}`).join("; ") + "." : "", "Worth the most: " + by((a, b) => b.value - a.value).slice(0, 3).map((r) => `${name(r)}, $${Math.round(r.value)}`).join("; ") + ".",
    "Newest: " + his.slice(-3).reverse().map(name).join("; ") + ".", owners.length ? "Family: " + owners.join(", ") + "." : ""].filter(Boolean).join("\n") };
}
async function songs(env, v, said) {
  const last = Math.max(0, ...v.all.filter((r) => !r.movie).map((r) => r.row)); if (!last) return [];
  const [rows] = await batch(env, v.sheet, [`Records!M2:M${last}`]), q = words(said).join(" "), out = [];
  if (q.length < 3) return [];
  for (const r of v.all) {
    if (r.movie) continue;
    let t = []; try { t = JSON.parse(String((rows[r.row - 2] || [])[0] || "[]").replace(/^'/, "")); } catch { continue; }
    const s = Array.isArray(t) && t.find((x) => { const w = words(x.title).join(" "); return w === q || (q.length > 7 && near(w, q)); });
    if (s) out.push({ r, song: un(s.title).slice(0, 80), pos: un(s.position).replace(/\d+$/, "") || "unknown" });
  }
  return out.sort((a, b) => (b.r.owner === v.owner) - (a.r.owner === v.owner));
}

/* ---------- logging a spin ---------- */
async function vault(env, body) {
  const c = await conf(env), code = env.KV ? await env.KV.get("vinyl:code") : null;
  if (!c || !c.url || !code) throw new Error("the Vault's family passcode isn't in TARS yet. Add it in the phone app's settings.");
  const r = await fetch(c.url, { method: "POST", redirect: "follow", body: JSON.stringify({ ...body, owner: c.owner || "Mat", code, reqId: crypto.randomUUID() }), signal: AbortSignal.timeout(25000) });
  let j; try { j = JSON.parse(await r.text()); } catch { throw new Error("the Vault sent something unreadable."); }
  if (!j.ok) throw new Error(j.authError ? "the Vault didn't take the passcode. Check it in the phone app's settings." : String(j.error || "the Vault said no."));
  return j;
}
export const pingVault = (env) => vault(env, { action: "ping" });
// → { ok, say }. The last spin is remembered for an hour, for "take that back".
export async function spin(env, { record, undo }) {
  if (undo) {
    const l = env.KV ? await env.KV.get("vinyl:last", "json") : null;
    if (!l || Date.now() - l.at > 3600000) return { ok: false, say: "There's no spin from the last hour to take back." };
    await vault(env, { action: "unspin", id: l.id }); await env.KV.delete("vinyl:last"); dropVault();
    return { ok: true, say: `Taken back: ${l.title}.` };
  }
  const v = await readVault(env), hit = findRecords(record, v.all.filter((r) => r.owner === v.owner && !r.movie));
  if (!hit.length) return { ok: false, say: `I don't see ${un(record).slice(0, 80) || "that one"} in your crate, so no spin was logged.` };
  if (hit.length > 1 && new Set(hit.map((r) => r.artist + r.title)).size > 1) return { ok: false, say: "Which one: " + hit.slice(0, 4).map((r) => r.title).join(", or ") + "?" };
  const r = hit[0], j = await vault(env, { action: "spin", id: r.id }), n = Number(j.record && j.record.spins) || r.spins + 1;
  await env.KV.put("vinyl:last", JSON.stringify({ id: r.id, title: r.title, at: Date.now() })); dropVault();
  return { ok: true, say: `${r.title}, logged. ${n === 1 ? "First spin on record." : "Spin number " + n + "."}` };
}
