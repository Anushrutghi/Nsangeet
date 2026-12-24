/* WUBZ service worker — network-first with app-shell cache fallback. */
const CACHE = "wubz-v5";
const SHELL = ["/", "/manifest.webmanifest", "/icons/icon-192.png", "/icons/icon-512.png"];

/** Keeps this website small on the device: at most 80 built files. */
async function trim() {
  const cache = await caches.open(CACHE);
  const built = (await cache.keys()).filter((r) => new URL(r.url).pathname.startsWith("/_next/static/"));
  await Promise.all(built.slice(0, Math.max(0, built.length - 80)).map((r) => cache.delete(r)));
}

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches
      .open(CACHE)
      .then((cache) => cache.addAll(SHELL))
      .then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const { request } = event;
  if (request.method !== "GET") return;

  const url = new URL(request.url);

  // Never cache cross-origin (YouTube iframe, LRCLIB via our API, etc.)
  if (url.origin !== self.location.origin) return;
  // Search results and playlists must be fresh.
  if (url.pathname.startsWith("/api/")) return;
  // The Android app is a large download: no copy in the cache.
  if (url.pathname.endsWith(".apk")) return;

  // Navigation: network first, fall back to cached shell for offline start.
  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request)
        .then((res) => {
          // An error page must not become the page that opens offline.
          if (res.ok) {
            const copy = res.clone();
            caches.open(CACHE).then((cache) => cache.put("/", copy));
          }
          return res;
        })
        .catch(() => caches.match("/"))
    );
    return;
  }

  // Built files have a new name whenever they change, so a saved one is always right:
  // no second download. Those of old versions are dropped, oldest first.
  if (url.pathname.startsWith("/_next/static/")) {
    event.respondWith(
      caches.match(request).then(
        (cached) =>
          cached ||
          fetch(request).then((res) => {
            if (res.status === 200) {
              const copy = res.clone();
              event.waitUntil(caches.open(CACHE).then((cache) => cache.put(request, copy)).then(trim).catch(() => {}));
            }
            return res;
          })
      )
    );
    return;
  }

  // Other files: stale-while-revalidate.
  event.respondWith(
    caches.match(request).then((cached) => {
      const fresh = fetch(request)
        .then((res) => {
          if (res && res.status === 200) {
            const copy = res.clone();
            caches.open(CACHE).then((cache) => cache.put(request, copy));
          }
          return res;
        })
        .catch(() => cached);
      return cached || fresh;
    })
  );
});
