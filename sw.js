// TARS service worker: makes the app installable and opens it offline.
// Network-first for everything, so updates show up right away; falls back to cache when offline.
// It never touches the Worker uplink (other origin) or the voice clip cache.
const SHELL = "tars-shell-v4";
const FILES = ["./", "./index.html", "./manifest.webmanifest", "./icons/icon-192.png", "./icons/icon-512.png"];

self.addEventListener("install", (e) => {
  e.waitUntil(caches.open(SHELL).then((c) => c.addAll(FILES)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", (e) => {
  e.waitUntil(caches.keys().then((keys) =>
    Promise.all(keys.filter((k) => k.startsWith("tars-shell-") && k !== SHELL).map((k) => caches.delete(k)))
  ).then(() => self.clients.claim()));
});
self.addEventListener("fetch", (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  e.respondWith(
    fetch(e.request)
      .then((r) => { const copy = r.clone(); caches.open(SHELL).then((c) => c.put(e.request, copy)); return r; })
      .catch(() => caches.match(e.request).then((r) => r || caches.match("./index.html")))
  );
});

// Phone notifications from the uplink (morning briefing, credit warnings).
self.addEventListener("push", (e) => {
  let m = {};
  try { m = e.data ? e.data.json() : {}; } catch { m = { body: e.data ? e.data.text() : "" }; }
  e.waitUntil(self.registration.showNotification(m.title || "TARS", {
    body: m.body || "", tag: m.tag || "tars", renotify: true,
    icon: "icons/icon-192.png", badge: "icons/badge-96.png",
    data: { url: m.url || "./", tag: m.tag || "" },
  }));
});
self.addEventListener("notificationclick", (e) => {
  e.notification.close();
  const target = new URL((e.notification.data && e.notification.data.url) || "./", self.registration.scope).href;
  e.waitUntil(self.clients.matchAll({ type: "window", includeUncontrolled: true }).then((wins) => {
    // Hearthside's notifications open Hearthside (its own page under this scope), not TARS.
    const own = /\/hearthside\//.test(target);
    for (const w of wins) {
      if (own ? w.url.startsWith(target) : w.url.startsWith(self.registration.scope) && !/\/hearthside\//.test(w.url)) {
        w.postMessage({ type: "notification", tag: e.notification.data && e.notification.data.tag });
        return w.focus();
      }
    }
    return self.clients.openWindow(target);
  }));
});
