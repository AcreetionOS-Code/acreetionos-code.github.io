const CACHE_VERSION = "v25";
const CACHE_NAME = "acreetionos-v25";
const STATIC_ASSETS = [
  "/", "/404.html", "/about.html", "/beginner.html", "/changelog.html",
  "/community-reviews.html", "/compare.html", "/contact.html",
  "/contributors.html", "/docs.html", "/faq.html", "/features.html",
  "/flash.html", "/governance.html", "/immutable.html",
  "/index.html", "/lightweight.html", "/newsletter.html", "/privacy.html",
  "/requirements.html", "/status.html", "/unofficial.html",
  "/styles.css?v=20260826", "/contact.css?v=20260825",
  "/rocket.svg", "/rocket-blastoff.gif", "/rocket-still.png",
  "/rocket-gif.js?v=20261130b"
];

// Tell the page it is looking at a cached copy (triggers the disclosure bubble).
function notifyServedFromCache(request) {
  try {
    request.clientId && self.clients.get(request.clientId).then(function (client) {
      client && client.postMessage({ type: "SERVED_FROM_CACHE" });
    });
  } catch (e) {}
}

// Network-only requests (API and non-GET) still fail when the network fails,
// but respondWith() must resolve to Response.error() instead of rejecting --
// a rejected respondWith() prints Firefox's generic "ServiceWorker
// intercepted the request and encountered an unexpected error" line for what
// is really just an ordinary offline error (#757).
function networkOnly(request) {
  return fetch(request).catch(function () { return Response.error(); });
}

self.addEventListener("install", function (t) {
  t.waitUntil(
    caches.open(CACHE_NAME).then(function (e) {
      return Promise.allSettled(STATIC_ASSETS.map(function (p) { return e.add(p); }));
    })
  );
  self.skipWaiting();
});

self.addEventListener("activate", function (t) {
  t.waitUntil(
    caches.keys().then(function (e) {
      return Promise.all(
        e.filter(function (s) { return s !== CACHE_NAME; }).map(function (s) { return caches.delete(s); })
      );
    })
  );
  self.clients.claim();
});

self.addEventListener("fetch", function (t) {
  const r = t.request;
  const e = new URL(r.url);

  // Only handle same-origin requests.
  if (e.origin !== self.location.origin) return;

  // Never intercept /cdn-cgi/ (Cloudflare internals).
  if (e.pathname.startsWith("/cdn-cgi/")) return;

  // API POST -> always network.
  if (r.method === "POST" && e.pathname.startsWith("/api/")) {
    t.respondWith(networkOnly(r.clone()));
    return;
  }

  // Non-GET -> always network.
  if (r.method !== "GET") {
    t.respondWith(networkOnly(r));
    return;
  }

  // API GET -> always network (live data: news, stats, counter, etc.).
  if (e.pathname.startsWith("/api/")) {
    t.respondWith(networkOnly(r));
    return;
  }

  // HTML documents, root, and JS -> network-first, fall back to cache.
  if (e.pathname.endsWith(".html") || e.pathname === "/" || e.pathname === "" || e.pathname.endsWith(".js")) {
    t.respondWith(
      fetch(r)
        .then(function (s) {
          if (s && s.status === 200) {
            const h = s.clone();
            // Return the put promise so this .catch actually swallows a
            // quota/private-mode rejection; without the return the rejection
            // escapes as an unhandled promise rejection.
            caches.open(CACHE_NAME).then(function (a) { return a.put(r, h); }).catch(function () {});
          }
          return s;
        })
        .catch(function () {
          // Offline / network failure: serve cached copy and disclose it.
          // Never resolve to undefined -- respondWith() rejects that, and
          // Firefox shows the generic "ServiceWorker encountered an
          // unexpected error" line instead of the real network failure.
          // Only disclose when there really is a cached copy; with no cache
          // the page gets Response.error() (browser offline screen) and
          // must not claim it is looking at a cached copy.
          return caches.match(r).then(function (c) {
            if (c) notifyServedFromCache(r);
            return c || Response.error();
          });
        })
    );
    return;
  }

  // Other static assets -> cache-first, then network (fill cache).
  // Both the cache lookup and the network fetch can reject (quota/private
  // mode, offline, origin 404); catching here keeps respondWith() from
  // rejecting, which is what produced the "unexpected error" console line
  // on ai-assistant.css (2026-12-27, #754).
  t.respondWith(
    caches.match(r)
      .then(function (s) {
        if (s) return s;
        return fetch(r)
          .then(function (h) {
            if (h && h.status === 200) {
              const a = h.clone();
              // Same return-as-above: put rejections must not go unhandled.
              caches.open(CACHE_NAME).then(function (l) { return l.put(r, a); }).catch(function () {});
            }
            return h;
          })
          .catch(function () { return Response.error(); });
      })
      .catch(function () {
        return fetch(r).catch(function () { return Response.error(); });
      })
  );
});

self.addEventListener("message", function (t) {
  if (t.data && t.data.type === "SKIP_WAITING") self.skipWaiting();
});
