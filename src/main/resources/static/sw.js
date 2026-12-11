// The service worker: what makes the app installable and its shell quick to load.
//
// It caches ONLY static files (CSS, JS, icons). Pages and /api always go to the network:
// index.html needs a login, and a cached page, or a cached redirect to the login page, would
// show a player stale data or lock them out. Bump CACHE when the cached files change shape.
const CACHE = "overpowered-shell-v2";
const SHELL = [
  "/css/app.css",
  "/js/api.js",
  "/js/auth.js",
  "/js/copy.js",
  "/js/ui.js",
  "/js/pwa.js",
  "/icons/icon.svg",
  "/icons/icon-192.png",
];

self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(SHELL)));
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  // Drop the caches of older versions.
  event.waitUntil(caches.keys().then((keys) =>
    Promise.all(keys.filter((key) => key !== CACHE).map((key) => caches.delete(key)))));
  self.clients.claim();
});

self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  const isShell = event.request.method === "GET" && url.origin === location.origin &&
    (url.pathname.startsWith("/css/") || url.pathname.startsWith("/js/") || url.pathname.startsWith("/icons/"));
  if (!isShell) return; // not ours: the browser fetches it as if there were no worker

  // Network first, the cache only when offline: a new deploy is never hidden behind old files.
  event.respondWith(
    fetch(event.request)
      .then((response) => {
        // Good answers only: a saved 404 or 500 would come back as the file when offline.
        if (response.ok) {
          const copy = response.clone();
          caches.open(CACHE).then((cache) => cache.put(event.request, copy));
        }
        return response;
      })
      .catch(() => caches.match(event.request)));
});
