const CACHE_NAME = "kelime-kutusu-v3";
const DATA_CACHE = "kelime-kutusu-data-v3";

const APP_SHELL = [
    "/",
    "/index.html",
    "/style.css?v=3",
    "/app.js?v=3",
    "/manifest.json",
    "/icons/icon-192.png",
    "/icons/icon-512.png",
    "/icons/apple-touch-icon.png"
];

self.addEventListener("install", function (event) {
    event.waitUntil(
        caches.open(CACHE_NAME).then(function (cache) {
            return cache.addAll(APP_SHELL);
        })
    );
    self.skipWaiting();
});

self.addEventListener("activate", function (event) {
    event.waitUntil(
        caches.keys().then(function (keys) {
            return Promise.all(
                keys.map(function (key) {
                    if (key !== CACHE_NAME && key !== DATA_CACHE) {
                        return caches.delete(key);
                    }
                    return null;
                })
            );
        })
    );
    self.clients.claim();
});

self.addEventListener("fetch", function (event) {
    const req = event.request;
    if (req.method !== "GET") {
        return;
    }

    const url = new URL(req.url);
    if (url.origin !== self.location.origin) {
        return;
    }

    // Never cache live 2-player rooms (SSE / QR) or admin endpoints
    if (url.pathname.startsWith("/api/rooms") || url.pathname.startsWith("/api/admin")) {
        return;
    }

    // Public word APIs: Network-first, fallback to cache for offline study
    if (url.pathname.startsWith("/api/packs") || url.pathname.startsWith("/api/words/review")) {
        event.respondWith(
            fetch(req)
                .then(function (networkRes) {
                    if (networkRes && networkRes.ok) {
                        const copy = networkRes.clone();
                        caches.open(DATA_CACHE).then(function (cache) {
                            cache.put(req, copy);
                        });
                    }
                    return networkRes;
                })
                .catch(function () {
                    return caches.match(req);
                })
        );
        return;
    }

    // Navigation requests (e.g. / or /?join=...): Network-first, fallback to cached index.html
    if (req.mode === "navigate") {
        event.respondWith(
            fetch(req).catch(function () {
                return caches.match("/index.html") || caches.match("/");
            })
        );
        return;
    }

    // Static assets: Cache-first, update in background
    event.respondWith(
        caches.match(req).then(function (cached) {
            const networkFetch = fetch(req)
                .then(function (networkRes) {
                    if (networkRes && networkRes.ok) {
                        const copy = networkRes.clone();
                        caches.open(CACHE_NAME).then(function (cache) {
                            cache.put(req, copy);
                        });
                    }
                    return networkRes;
                })
                .catch(function () {
                    return cached;
                });
            return cached || networkFetch;
        })
    );
});
