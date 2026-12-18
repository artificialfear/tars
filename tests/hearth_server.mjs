// A local uplink for tests/hearth_page_test.py: the real worker with an in-memory KV, on http://localhost:8787.
import http from "node:http";
import worker from "../worker/worker.js";
const store = new Map();
const KV = { async get(k, t) { const v = store.has(k) ? store.get(k) : null; return v !== null && t === "json" ? JSON.parse(v) : v; }, async put(k, v) { store.set(k, v); }, async delete(k) { store.delete(k); }, async list() { return { keys: [] }; } };
const env = { ACCESS_CODE: "test-code", KV };
const realFetch = globalThis.fetch;
globalThis.fetch = async (u, o) => (String(u).startsWith("http://localhost") ? realFetch(u, o) : new Response("{}", { status: 404 }));
http.createServer(async (req, res) => {
  const chunks = []; for await (const c of req) chunks.push(c);
  const r = await worker.fetch(new Request("http://localhost:8787" + req.url, { method: req.method, headers: req.headers, body: ["GET", "HEAD", "OPTIONS"].includes(req.method) ? undefined : Buffer.concat(chunks) }), env, { waitUntil() {} });
  res.writeHead(r.status, Object.fromEntries(r.headers)); res.end(Buffer.from(await r.arrayBuffer()));
}).listen(8787, () => console.log("ready"));
