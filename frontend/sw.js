const CACHE = "chaure-v1";
const SHELL = ["/", "/static/css/main.css", "/static/js/app.js"];

self.addEventListener("install", e => {
  e.waitUntil(caches.open(CACHE)
    .then(c => c.addAll(SHELL)).catch(() => {})
    .then(() => self.skipWaiting()));
});

self.addEventListener("activate", e => {
  e.waitUntil(caches.keys()
    .then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener("fetch", e => {
  const u = new URL(e.request.url);
  if (e.request.method !== "GET") return;
  if (u.pathname.startsWith("/api") || u.pathname.startsWith("/ws")
      || u.pathname.startsWith("/auth") || u.pathname === "/health") return;
  e.respondWith(fetch(e.request).catch(() => caches.match(e.request)));
});

self.addEventListener("push", e => {
  let d = {};
  try { d = e.data.json(); } catch (err) { d = {}; }
  const title = d.signal_type
    ? `${d.signal_type} - ${d.instrument_name || d.instrument_key}`
    : "Chaure Signal";
  const body = d.price
    ? `Rs ${d.price} | ${d.timeframe} | ${d.strategy_name} | ${d.signal_kind}`
    : "New signal";
  e.waitUntil(self.registration.showNotification(title, {
    body: body,
    icon: "/static/icons/icon-192.png",
    badge: "/static/icons/icon-192.png",
    tag: `${d.instrument_key}-${d.timeframe}-${d.signal_type}`,
    vibrate: [200, 100, 200],
    data: { url: "/" }
  }));
});

self.addEventListener("notificationclick", e => {
  e.notification.close();
  e.waitUntil(clients.openWindow("/"));
});
