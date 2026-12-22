const CACHE_NAME = "makemytv-pwa-v10";
const SHELL_ASSETS = [
  "./",
  "./index.html",
  "./app.html",
  "./styles.css?v=10",
  "./app.js?v=10",
  "./manifest.webmanifest",
  "./assets/logo.jpg",
  "./assets/ishq_express.jpg",
  "./assets/raat_ka_raaz.jpg",
  "./assets/shahi_karz.jpg",
  "./assets/kala_signal.jpg",
  "./assets/img_thumb_news.jpg",
  "./assets/img_thumb_scifi.jpg",
  "./assets/img_thumb_sports.jpg",
  "./assets/img_thumb_docs.jpg",
  "./assets/img_thumb_music.jpg",
  "./icons/icon-180.png",
  "./icons/icon-192.png",
  "./icons/icon-512.png"
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(SHELL_ASSETS)).then(() => self.skipWaiting())
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener("fetch", (event) => {
  const req = event.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);

  // Never cache cross-origin video streams, playlists, admin auth pages, runtime config, or API calls
  if (url.origin !== self.location.origin) return;
  if (
    url.pathname === "/config.js" ||
    url.pathname === "/admin" ||
    url.pathname.startsWith("/admin/") ||
    url.pathname.startsWith("/api/")
  ) {
    return;
  }
  if (/\.(m3u8|ts|mp4|m4s|mpd|webm)(\?|$)/i.test(url.pathname)) return;

  if (req.mode === "navigate") {
    event.respondWith(
      fetch(req)
        .then((res) => {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, copy));
          return res;
        })
        .catch(() => caches.match("./app.html"))
    );
    return;
  }

  event.respondWith(
    caches.match(req).then((cached) => {
      if (cached) return cached;
      return fetch(req).then((res) => {
        if (res.ok) {
          const copy = res.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(req, copy));
        }
        return res;
      });
    })
  );
});
