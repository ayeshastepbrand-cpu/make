(function () {
  "use strict";

  const BASE_MP4 = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample";
  const STORAGE_KEY = "makemytv_pwa_watchlist_v1";
  const IOS_BANNER_DISMISS_KEY = "makemytv_ios_banner_dismissed_v1";

  const SERIES = [
    {
      id: "sample_series_ishq_express",
      title: "Ishq Express",
      genre: "Romance",
      language: "Hindi",
      cast: "Aarav & Meera • AI Cast",
      badge: "HOT",
      rating: "4.9",
      poster: "./assets/ishq_express.jpg",
      synopsis: "Two strangers cross paths on a rain-soaked midnight train and share one unforgettable journey filled with hidden letters, missed platforms, and second chances.",
      episodes: [
        { num: 1, title: "Platform Nine Rain", duration: "0:15", url: BASE_MP4 + "/ForBiggerEscapes.mp4" },
        { num: 2, title: "Anjaani Chitthi", duration: "0:45", url: BASE_MP4 + "/ForBiggerFun.mp4" },
        { num: 3, title: "Ajmer Ka Safar", duration: "1:00", url: BASE_MP4 + "/ForBiggerJoyrides.mp4" },
        { num: 4, title: "Peeli Roshni", duration: "0:30", url: BASE_MP4 + "/ForBiggerBlazes.mp4" },
        { num: 5, title: "Subah Se Pehle", duration: "1:15", url: BASE_MP4 + "/ForBiggerMeltdowns.mp4" }
      ]
    },
    {
      id: "sample_series_raat_raaz",
      title: "Raat Ka Raaz",
      genre: "Thriller",
      language: "Hindi",
      cast: "Naina & Kabir • AI Cast",
      badge: "HOT",
      rating: "4.8",
      poster: "./assets/raat_ka_raaz.jpg",
      synopsis: "A sharp late-night investigative reporter tracks a coded tip across the city skyline, only to realize the anonymous caller has been watching from the same room.",
      episodes: [
        { num: 1, title: "Barah Baje Ki Call", duration: "0:15", url: BASE_MP4 + "/ForBiggerBlazes.mp4" },
        { num: 2, title: "Sheeshe Mein Saya", duration: "0:45", url: BASE_MP4 + "/ForBiggerMeltdowns.mp4" },
        { num: 3, title: "Band Pul Ka Raasta", duration: "1:00", url: BASE_MP4 + "/ForBiggerJoyrides.mp4" },
        { num: 4, title: "Gumshuda File", duration: "0:30", url: BASE_MP4 + "/ForBiggerEscapes.mp4" },
        { num: 5, title: "Aakhiri Sach", duration: "1:15", url: BASE_MP4 + "/ForBiggerFun.mp4" }
      ]
    },
    {
      id: "sample_series_shahi_karz",
      title: "Shahi Karz",
      genre: "Drama",
      language: "Hindi",
      cast: "Devansh & Ira • AI Cast",
      badge: "TOP",
      rating: "4.9",
      poster: "./assets/shahi_karz.jpg",
      synopsis: "Behind candlelit palace arches, a reluctant royal heir and a fierce heritage lawyer battle a generations-old family debt before the estate falls into rival hands.",
      episodes: [
        { num: 1, title: "Haveli Ki Wasiyat", duration: "0:15", url: BASE_MP4 + "/Sintel.mp4" },
        { num: 2, title: "Purana Hisaab", duration: "0:45", url: BASE_MP4 + "/ForBiggerBlazes.mp4" },
        { num: 3, title: "Rajwade Ka Faisla", duration: "1:00", url: BASE_MP4 + "/ForBiggerEscapes.mp4" },
        { num: 4, title: "Shahi Mohar", duration: "0:30", url: BASE_MP4 + "/ForBiggerFun.mp4" },
        { num: 5, title: "Aakhiri Daav", duration: "1:15", url: BASE_MP4 + "/ForBiggerMeltdowns.mp4" }
      ]
    },
    {
      id: "sample_series_kala_signal",
      title: "Kala Signal",
      genre: "Action",
      language: "Hindi",
      cast: "Rohan & Zoya • AI Cast",
      badge: "NEW",
      rating: "4.7",
      poster: "./assets/kala_signal.jpg",
      synopsis: "During a relentless monsoon blackout, an undercover agent and a rogue cipher analyst race against a ticking encrypted signal set to wipe every truth off the grid.",
      episodes: [
        { num: 1, title: "Zero Hour Code", duration: "0:15", url: BASE_MP4 + "/TearsOfSteel.mp4" },
        { num: 2, title: "Sector Char Mein Barish", duration: "0:45", url: BASE_MP4 + "/ForBiggerMeltdowns.mp4" },
        { num: 3, title: "Encrypted Key", duration: "1:00", url: BASE_MP4 + "/ForBiggerJoyrides.mp4" },
        { num: 4, title: "Final Transmission", duration: "0:30", url: BASE_MP4 + "/ForBiggerBlazes.mp4" }
      ]
    }
  ];

  const LIVE_CHANNELS = [
    { id: "sample_live_showcase", title: "MakeMyTV Showcase HD", desc: "MakeMyTV Live • Adaptive HD Showcase", category: "Entertainment", thumb: "./assets/img_thumb_music.jpg", url: "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8" },
    { id: "sample_live_news", title: "Pulse Global News", desc: "24/7 Headlines & Live Signal Feed", category: "News", thumb: "./assets/img_thumb_news.jpg", url: "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_fmp4/master.m3u8" },
    { id: "sample_live_scifi", title: "CineSci-Fi Live", desc: "Tears of Steel — Sci-Fi Feature Broadcast", category: "Movies", thumb: "./assets/img_thumb_scifi.jpg", url: "https://demo.unified-streaming.com/k8s/features/stable/video/tears-of-steel/tears-of-steel.ism/.m3u8" },
    { id: "sample_live_cinema", title: "Starlight Cinema", desc: "Sintel — Fantasy Feature & Indie Shorts", category: "Movies", thumb: "./assets/img_thumb_docs.jpg", url: "https://bitdash-a.akamaihd.net/content/sintel/hls/playlist.m3u8" },
    { id: "sample_live_sports", title: "Arena Sports 1", desc: "High-Octane Highlights & Action Loop", category: "Sports", thumb: "./assets/img_thumb_sports.jpg", url: BASE_MP4 + "/ForBiggerBlazes.mp4" },
    { id: "sample_live_motors", title: "Velocity Motor TV", desc: "Street & Track Reels — Continuous Feed", category: "Sports", thumb: "./assets/img_thumb_sports.jpg", url: BASE_MP4 + "/ForBiggerJoyrides.mp4" },
    { id: "sample_live_docs", title: "Terra World Docs", desc: "Great Escapes — Landscapes & Discovery", category: "Documentary", thumb: "./assets/img_thumb_docs.jpg", url: BASE_MP4 + "/ForBiggerEscapes.mp4" },
    { id: "sample_live_kids", title: "Spark Kids & Toons", desc: "Family Fun & Animated Adventures", category: "Kids", thumb: "./assets/img_thumb_music.jpg", url: BASE_MP4 + "/ForBiggerFun.mp4" },
    { id: "sample_live_music", title: "Studio Pulse Music", desc: "Visual Sessions & Ambient Cinema", category: "Music", thumb: "./assets/img_thumb_music.jpg", url: BASE_MP4 + "/ElephantsDream.mp4" }
  ];

  const MOVIES = [
    { id: "sample_movie_bbb", title: "Big Buck Bunny", category: "Animation", duration: "10 min", desc: "A giant, gentle rabbit faces three mischievous rodents in this beloved open-source animated classic.", thumb: "./assets/img_thumb_docs.jpg", url: BASE_MP4 + "/BigBuckBunny.mp4" },
    { id: "sample_movie_sintel", title: "Sintel", category: "Fantasy", duration: "15 min", desc: "A young wanderer travels across perilous lands searching for a baby dragon she once rescued.", thumb: "./assets/img_thumb_music.jpg", url: BASE_MP4 + "/Sintel.mp4" },
    { id: "sample_movie_tos", title: "Tears of Steel", category: "Sci-Fi", duration: "12 min", desc: "Sci-fi warriors and scientists gather in Amsterdam to stop a swarm of robots from ending civilization.", thumb: "./assets/img_thumb_scifi.jpg", url: BASE_MP4 + "/TearsOfSteel.mp4" }
  ];

  function resolveThumb(rawUrl, id) {
    const u = typeof rawUrl === "string" ? rawUrl.trim() : "";
    const low = u.toLowerCase();
    if (!u || low.includes("gtv-videos-bucket/sample/images/")) {
      const k = String(id || "").toLowerCase();
      if (low.includes("forbiggermeltdowns") || k.includes("news")) return "./assets/img_thumb_news.jpg";
      if (low.includes("tearsofsteel") || k.includes("scifi") || k.includes("tos")) return "./assets/img_thumb_scifi.jpg";
      if (low.includes("forbiggerblazes") || low.includes("forbiggerjoyrides") || k.includes("sports") || k.includes("motors")) return "./assets/img_thumb_sports.jpg";
      if (low.includes("forbiggerescapes") || low.includes("bigbuckbunny") || k.includes("docs") || k.includes("bbb") || k.includes("cinema")) return "./assets/img_thumb_docs.jpg";
      return "./assets/img_thumb_music.jpg";
    }
    return u;
  }

  function applyImg(img, src, alt, fallback) {
    const fb = fallback || "./assets/img_thumb_docs.jpg";
    img.alt = alt || "MakeMyTV";
    img.addEventListener("error", function onErr() {
      img.removeEventListener("error", onErr);
      if (img.getAttribute("src") !== fb) img.src = fb;
    });
    img.src = src || fb;
  }

  const CATEGORIES = ["All", "Entertainment", "News", "Movies", "Sports", "Documentary", "Kids", "Music"];

  const state = {
    tab: "home",
    liveCategory: "All",
    activeLive: LIVE_CHANNELS[0],
    movieQuery: "",
    watchlist: loadWatchlist(),
    modalItem: null,
    hlsInstances: new WeakMap(),
    attachSeq: new WeakMap(),
    deferredInstallPrompt: null,
    toastTimer: null
  };

  const ua = navigator.userAgent || "";
  const urlParams = new URLSearchParams(window.location.search || "");
  const isIOSPreview = urlParams.get("ios_preview") === "1";
  const isIOS = isIOSPreview || /iPad|iPhone|iPod/i.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  const isIOSInAppOrAltBrowser = /CriOS|FxiOS|EdgiOS|OPiOS|FBAN|FBAV|Instagram|Line\/|MicroMessenger|WhatsApp|Snapchat|Twitter|GSA/i.test(ua);
  const isStandalone = !isIOSPreview && ((window.matchMedia && window.matchMedia("(display-mode: standalone)").matches) || window.navigator.standalone === true);
  const isAndroidBrowser = /Android/i.test(ua);
  const modeParam = (urlParams.get("mode") || "").toLowerCase();
  const isDesktopPlatform = modeParam === "desktop" || (!isIOS && !isAndroidBrowser && !isStandalone && modeParam !== "pwa");
  document.documentElement.dataset.platform = isIOS ? "ios-pwa" : (isDesktopPlatform ? "desktop" : "pwa");

  function safeHttpUrl(raw) {
    if (!raw || typeof raw !== "string") return "";
    const trimmed = raw.trim();
    if (trimmed.length < 8 || trimmed.length > 2000) return "";
    try {
      const u = new URL(trimmed);
      if (u.protocol !== "https:" && u.protocol !== "http:") return "";
      const host = u.hostname.toLowerCase();
      if (!host || host === "localhost" || host === "127.0.0.1" || host.endsWith(".local")) return "";
      return u.toString();
    } catch {
      return "";
    }
  }

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function showToast(msg) {
    const toast = document.getElementById("toast");
    toast.textContent = msg;
    toast.classList.remove("hidden");
    clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(() => toast.classList.add("hidden"), 2600);
  }

  function loadWatchlist() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      const parsed = raw ? JSON.parse(raw) : [];
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }

  function saveWatchlist() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state.watchlist));
    } catch {}
  }

  function isSaved(id) {
    return state.watchlist.some((w) => w.id === id);
  }

  function toggleSaved(entry) {
    if (!entry || !entry.id) return false;
    if (isSaved(entry.id)) {
      state.watchlist = state.watchlist.filter((w) => w.id !== entry.id);
      saveWatchlist();
      showToast("Removed from Watchlist");
      renderSaved();
      return false;
    }
    state.watchlist.unshift(entry);
    saveWatchlist();
    showToast("Saved to My Watchlist");
    renderSaved();
    return true;
  }

  function buildShareUrl(params) {
    const base = window.location.origin + "/";
    if (!params) return base;
    const sp = new URLSearchParams();
    Object.keys(params).forEach((k) => {
      if (params[k]) sp.set(k, String(params[k]));
    });
    const qs = sp.toString();
    return qs ? base + "?" + qs : base;
  }

  let activeShare = null;

  function shareLink(title, text, url) {
    const cleanUrl = safeHttpUrl(url) || window.location.origin + "/";
    const fullText = text + "\n" + cleanUrl;
    activeShare = { title, text, url: cleanUrl, fullText };
    const modal = document.getElementById("share-modal");
    const titleEl = document.getElementById("share-modal-title");
    const previewEl = document.getElementById("share-preview");
    const waBtn = document.getElementById("share-whatsapp-btn");
    const moreBtn = document.getElementById("share-more-btn");
    if (titleEl) titleEl.textContent = "Share " + title;
    if (previewEl) previewEl.textContent = fullText;
    if (waBtn) waBtn.setAttribute("href", "https://wa.me/?text=" + encodeURIComponent(fullText));
    if (moreBtn) moreBtn.classList.toggle("hidden", !navigator.share);
    if (modal) modal.classList.remove("hidden");
  }

  function setupShareModal() {
    const modal = document.getElementById("share-modal");
    if (!modal) return;
    const close = () => modal.classList.add("hidden");
    document.getElementById("share-modal-close").addEventListener("click", close);
    document.getElementById("share-whatsapp-btn").addEventListener("click", close);
    document.getElementById("share-copy-btn").addEventListener("click", async () => {
      if (!activeShare) return;
      try {
        await navigator.clipboard.writeText(activeShare.url);
        showToast("Link copied to clipboard");
      } catch {
        showToast(activeShare.url);
      }
      close();
    });
    document.getElementById("share-more-btn").addEventListener("click", async () => {
      if (!activeShare || !navigator.share) return;
      close();
      try {
        await navigator.share({ title: activeShare.title, text: activeShare.text, url: activeShare.url });
      } catch {}
    });
    modal.addEventListener("click", (e) => {
      if (e.target.id === "share-modal") close();
    });
  }

  function getStreamProxyBaseUrl() {
    const cfg = window.MAKEMYTV_CONFIG || {};
    if (cfg.streamProxyEnabled === false) return "";
    const raw = (typeof cfg.streamProxyBaseUrl === "string" && cfg.streamProxyBaseUrl.trim())
      ? cfg.streamProxyBaseUrl.trim()
      : (typeof cfg.authBaseUrl === "string" ? cfg.authBaseUrl.trim() : "");
    if (!raw) return "";
    try {
      const u = new URL(raw);
      if (u.protocol !== "https:" && u.protocol !== "http:") return "";
      return u.toString().replace(/\/+$/, "");
    } catch {
      return "";
    }
  }

  async function resolveProxiedStreamUrl(rawUrl) {
    const proxyBase = getStreamProxyBaseUrl();
    const authHeader = window.MakeMyTVAuth && typeof window.MakeMyTVAuth.getAuthHeader === "function"
      ? window.MakeMyTVAuth.getAuthHeader()
      : null;
    if (!proxyBase || !authHeader) {
      return { url: rawUrl, authHeader: null, proxied: false };
    }
    const res = await fetch(`${proxyBase}/api/stream/session`, {
      method: "POST",
      credentials: "include",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json",
        Authorization: authHeader
      },
      body: JSON.stringify({ url: rawUrl })
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || typeof data.streamUrl !== "string" || !data.streamUrl) {
      throw new Error("Could not load this stream right now.");
    }
    return { url: data.streamUrl, authHeader, proxied: true };
  }

  function applyResolvedStream(video, resolved, originalIsHls, autoplay) {
    const prev = state.hlsInstances.get(video);
    if (prev) {
      prev.destroy();
      state.hlsInstances.delete(video);
    }
    const isHls = originalIsHls || /\.m3u8(\?|$)/i.test(resolved.url);
    if (isHls && window.Hls && window.Hls.isSupported() && (resolved.proxied || !video.canPlayType("application/vnd.apple.mpegurl"))) {
      const hls = new window.Hls({
        enableWorker: true,
        lowLatencyMode: true,
        startLevel: -1,
        fragLoadingMaxRetry: 4,
        capLevelToPlayerSize: true,
        abrEwmaDefaultEstimate: 500000,
        abrBandWidthFactor: 0.7,
        abrBandWidthUpFactor: 0.65,
        maxBufferLength: 18,
        maxMaxBufferLength: 30,
        backBufferLength: 5,
        xhrSetup: (xhr) => {
          if (resolved.authHeader) {
            xhr.setRequestHeader("Authorization", resolved.authHeader);
          }
        }
      });
      hls.loadSource(resolved.url);
      hls.attachMedia(video);
      state.hlsInstances.set(video, hls);
    } else if (resolved.proxied && resolved.authHeader) {
      // Native <video src> cannot attach custom Authorization headers; inform user cleanly.
      showToast("Please update your browser to play this MakeMyTV video.");
      return;
    } else {
      // Native HLS playback on iOS/macOS Safari or direct MP4 when proxy is not configured.
      video.src = resolved.url;
    }
    if (autoplay) {
      video.play().catch(() => {});
    }
  }

  function attachStream(video, url, autoplay) {
    const seq = (state.attachSeq.get(video) || 0) + 1;
    state.attachSeq.set(video, seq);
    const prev = state.hlsInstances.get(video);
    if (prev) {
      prev.destroy();
      state.hlsInstances.delete(video);
    }
    const clean = safeHttpUrl(url);
    if (!clean) {
      showToast("Please enter a valid MakeMyTV video link.");
      return;
    }
    const isHls = /\.m3u8(\?|$)/i.test(clean);
    const proxyBase = getStreamProxyBaseUrl();
    const authHeader = window.MakeMyTVAuth && typeof window.MakeMyTVAuth.getAuthHeader === "function"
      ? window.MakeMyTVAuth.getAuthHeader()
      : null;

    if (!proxyBase || !authHeader) {
      applyResolvedStream(video, { url: clean, authHeader: null, proxied: false }, isHls, autoplay);
      return;
    }

    resolveProxiedStreamUrl(clean)
      .then((resolved) => {
        if (state.attachSeq.get(video) !== seq) return;
        applyResolvedStream(video, resolved, isHls, autoplay);
      })
      .catch((err) => {
        if (state.attachSeq.get(video) !== seq) return;
        showToast("Stream is temporarily unavailable. Please try again.");
      });
  }

  function stopVideo(video) {
    state.attachSeq.set(video, (state.attachSeq.get(video) || 0) + 1);
    video.pause();
    const prev = state.hlsInstances.get(video);
    if (prev) {
      prev.destroy();
      state.hlsInstances.delete(video);
    }
    video.removeAttribute("src");
    video.load();
  }

  function renderHome() {
    const hero = SERIES[0];
    const heroCard = document.getElementById("hero-card");
    heroCard.replaceChildren();
    const bg = el("img", "hero-bg");
    applyImg(bg, hero.poster, hero.title, "./assets/img_thumb_music.jpg");
    const scrim = el("div", "hero-scrim");
    const content = el("div", "hero-content");
    const badges = el("div", "badge-row");
    badges.append(el("span", "badge badge-hot", hero.badge), el("span", "badge badge-ai", "AI CAST"), el("span", "badge badge-muted", hero.genre));
    const title = el("h1", "hero-title", hero.title);
    const meta = el("p", "hero-meta", hero.cast + " • ★ " + hero.rating + " • " + hero.episodes.length + " eps");
    const actions = el("div", "hero-actions");
    const watchBtn = el("button", "btn-primary", "Watch Now");
    watchBtn.type = "button";
    watchBtn.addEventListener("click", () => openSeriesModal(hero, 1));
    const saveBtn = el("button", "icon-btn" + (isSaved(hero.id) ? " active" : ""), isSaved(hero.id) ? "★" : "☆");
    saveBtn.type = "button";
    saveBtn.setAttribute("aria-label", "Save " + hero.title);
    saveBtn.addEventListener("click", () => {
      const saved = toggleSaved({ id: hero.id, kind: "series", title: hero.title, subtitle: hero.cast, thumb: hero.poster });
      saveBtn.textContent = saved ? "★" : "☆";
      saveBtn.classList.toggle("active", saved);
    });
    actions.append(watchBtn, saveBtn);
    content.append(badges, title, meta, actions);
    heroCard.append(bg, scrim, content);

    const grid = document.getElementById("originals-grid");
    grid.replaceChildren();
    SERIES.forEach((s) => {
      const card = el("button", "poster-card");
      card.type = "button";
      const img = el("img");
      applyImg(img, s.poster, s.title, "./assets/img_thumb_music.jpg");
      const top = el("div", "poster-top");
      top.append(el("span", "badge badge-hot", s.badge), el("span", "badge badge-ai", "AI CAST"));
      const info = el("div", "poster-info");
      info.append(
        el("div", "poster-title", s.title),
        el("div", "poster-cast", s.cast),
        el("div", "poster-meta", s.genre + " • ★ " + s.rating)
      );
      card.append(img, el("div", "poster-scrim"), top, info);
      card.addEventListener("click", () => openSeriesModal(s, 1));
      grid.append(card);
    });

    const liveRow = document.getElementById("home-live-row");
    liveRow.replaceChildren();
    LIVE_CHANNELS.slice(0, 6).forEach((ch) => {
      const card = el("button", "mini-card");
      card.type = "button";
      const img = el("img", "mini-thumb");
      applyImg(img, resolveThumb(ch.thumb, ch.id), ch.title, "./assets/img_thumb_music.jpg");
      img.loading = "lazy";
      const body = el("div", "mini-body");
      body.append(el("span", "badge badge-live", "LIVE"), el("div", "mini-title", ch.title), el("div", "section-sub", ch.category));
      card.append(img, body);
      card.addEventListener("click", () => {
        switchTab("live");
        selectLiveChannel(ch, true);
      });
      liveRow.append(card);
    });

    const moviesRow = document.getElementById("home-movies-row");
    moviesRow.replaceChildren();
    MOVIES.forEach((m) => {
      const card = el("button", "mini-card");
      card.type = "button";
      const img = el("img", "mini-thumb");
      applyImg(img, resolveThumb(m.thumb, m.id), m.title, "./assets/img_thumb_docs.jpg");
      img.loading = "lazy";
      const body = el("div", "mini-body");
      body.append(el("div", "mini-title", m.title), el("div", "section-sub", m.category + " • " + m.duration));
      card.append(img, body);
      card.addEventListener("click", () => openMediaModal(m));
      moviesRow.append(card);
    });
  }

  function renderLive() {
    const chipRow = document.getElementById("live-categories");
    chipRow.replaceChildren();
    CATEGORIES.forEach((cat) => {
      const btn = el("button", "chip" + (state.liveCategory === cat ? " active" : ""), cat);
      btn.type = "button";
      btn.setAttribute("role", "tab");
      btn.setAttribute("aria-selected", String(state.liveCategory === cat));
      btn.addEventListener("click", () => {
        state.liveCategory = cat;
        renderLive();
      });
      chipRow.append(btn);
    });

    const list = document.getElementById("live-list");
    list.replaceChildren();
    const filtered = state.liveCategory === "All"
      ? LIVE_CHANNELS
      : LIVE_CHANNELS.filter((c) => c.category === state.liveCategory);

    filtered.forEach((ch) => {
      const row = el("button", "channel-row" + (state.activeLive && state.activeLive.id === ch.id ? " active" : ""));
      row.type = "button";
      const img = el("img", "channel-thumb");
      applyImg(img, resolveThumb(ch.thumb, ch.id), ch.title, "./assets/img_thumb_music.jpg");
      img.loading = "lazy";
      const info = el("div", "channel-info");
      info.append(el("div", "channel-title", ch.title), el("div", "section-sub", ch.category + " • " + ch.desc));
      row.append(img, info, el("span", "badge badge-live", "LIVE"));
      row.addEventListener("click", () => selectLiveChannel(ch, true));
      list.append(row);
    });
  }

  function selectLiveChannel(ch, autoplay) {
    state.activeLive = ch;
    document.getElementById("live-now-title").textContent = ch.title;
    document.getElementById("live-now-desc").textContent = ch.category + " • " + ch.desc;
    const saveBtn = document.getElementById("live-save-btn");
    const saved = isSaved(ch.id);
    saveBtn.textContent = saved ? "★" : "☆";
    saveBtn.classList.toggle("active", saved);
    attachStream(document.getElementById("live-video"), ch.url, autoplay);
    renderLive();
  }

  function renderMovies() {
    const grid = document.getElementById("movies-grid");
    grid.replaceChildren();
    const q = state.movieQuery.trim().toLowerCase();
    const filtered = q ? MOVIES.filter((m) => m.title.toLowerCase().includes(q) || m.category.toLowerCase().includes(q)) : MOVIES;
    filtered.forEach((m) => {
      const card = el("button", "movie-card");
      card.type = "button";
      const img = el("img", "mini-thumb");
      applyImg(img, resolveThumb(m.thumb, m.id), m.title, "./assets/img_thumb_docs.jpg");
      img.loading = "lazy";
      const body = el("div", "mini-body");
      body.append(el("div", "mini-title", m.title), el("div", "section-sub", m.category + " • " + m.duration));
      card.append(img, body);
      card.addEventListener("click", () => openMediaModal(m));
      grid.append(card);
    });
  }

  function renderSaved() {
    const list = document.getElementById("saved-list");
    const empty = document.getElementById("saved-empty");
    document.getElementById("saved-count").textContent = String(state.watchlist.length);
    list.replaceChildren();
    if (state.watchlist.length === 0) {
      empty.classList.remove("hidden");
      return;
    }
    empty.classList.add("hidden");
    state.watchlist.forEach((item) => {
      const row = el("button", "channel-row");
      row.type = "button";
      const img = el("img", "channel-thumb");
      applyImg(img, resolveThumb(item.thumb, item.id), item.title, "./assets/logo.jpg");
      const info = el("div", "channel-info");
      info.append(el("div", "channel-title", item.title), el("div", "section-sub", item.subtitle || "Saved"));
      row.append(img, info);
      row.addEventListener("click", () => {
        if (item.kind === "series") {
          const found = SERIES.find((s) => s.id === item.id);
          if (found) openSeriesModal(found, 1);
        } else if (item.kind === "live") {
          const found = LIVE_CHANNELS.find((c) => c.id === item.id);
          if (found) { switchTab("live"); selectLiveChannel(found, true); }
        } else {
          const found = MOVIES.find((m) => m.id === item.id) || item;
          if (found && found.url) openMediaModal(found);
        }
      });
      list.append(row);
    });
  }

  function openSeriesModal(series, epNum) {
    stopVideo(document.getElementById("live-video"));
    const modal = document.getElementById("player-modal");
    const video = document.getElementById("modal-video");
    const body = document.getElementById("modal-body");
    const ep = series.episodes.find((e) => e.num === epNum) || series.episodes[0];
    state.modalItem = {
      id: series.id,
      kind: "series",
      title: series.title,
      subtitle: series.cast,
      thumb: series.poster,
      shareUrl: buildShareUrl({ series: series.id, ep: ep.num }),
      shareText: "Watch \"" + series.title + "\" (Ep " + ep.num + ") on MakeMyTV!"
    };

    document.getElementById("modal-title").textContent = series.title;
    document.getElementById("modal-subtitle").textContent = "Ep " + ep.num + " • " + ep.title;
    syncModalSaveBtn();
    attachStream(video, ep.url, true);

    body.replaceChildren();
    const badges = el("div", "badge-row");
    badges.append(el("span", "badge badge-hot", series.badge), el("span", "badge badge-ai", "AI CAST"), el("span", "badge badge-muted", series.genre + " • " + series.language));
    body.append(badges, el("p", "synopsis", series.synopsis));
    const epList = el("div", "ep-list");
    series.episodes.forEach((item) => {
      const btn = el("button", "ep-btn" + (item.num === ep.num ? " active" : ""));
      btn.type = "button";
      btn.append(el("span", "", "Ep " + item.num + " — " + item.title), el("span", "section-sub", item.duration));
      btn.addEventListener("click", () => openSeriesModal(series, item.num));
      epList.append(btn);
    });
    body.append(el("h3", "", "Episodes"), epList);
    modal.classList.remove("hidden");
  }

  function openMediaModal(media) {
    stopVideo(document.getElementById("live-video"));
    const clean = safeHttpUrl(media.url);
    if (!clean) {
      showToast("Please enter a valid MakeMyTV video link.");
      return;
    }
    const modal = document.getElementById("player-modal");
    const video = document.getElementById("modal-video");
    const body = document.getElementById("modal-body");
    const isSample = media.id && media.id.startsWith("sample_");
    state.modalItem = {
      id: media.id || ("stream_" + clean.slice(-16)),
      kind: "movie",
      title: media.title || "MakeMyTV Stream",
      subtitle: media.category || "MakeMyTV",
      thumb: media.thumb || "./assets/logo.jpg",
      url: clean,
      shareUrl: buildShareUrl(isSample ? { watch: media.id } : undefined),
      shareText: "Watch \"" + (media.title || "Stream") + "\" on MakeMyTV!"
    };

    document.getElementById("modal-title").textContent = state.modalItem.title;
    document.getElementById("modal-subtitle").textContent = state.modalItem.subtitle + " • MakeMyTV Player • Auto Adaptive";
    syncModalSaveBtn();
    attachStream(video, clean, true);

    body.replaceChildren();
    body.append(el("p", "synopsis", media.desc || "Playing smoothly on MakeMyTV Player."));
    modal.classList.remove("hidden");
  }

  function syncModalSaveBtn() {
    const btn = document.getElementById("modal-save");
    const saved = state.modalItem && isSaved(state.modalItem.id);
    btn.textContent = saved ? "★" : "☆";
    btn.classList.toggle("active", Boolean(saved));
  }

  function closePlayerModal() {
    stopVideo(document.getElementById("modal-video"));
    document.getElementById("player-modal").classList.add("hidden");
    state.modalItem = null;
  }

  function switchTab(tab) {
    state.tab = tab;
    document.querySelectorAll(".tab-view").forEach((s) => s.classList.toggle("active", s.id === "tab-" + tab));
    document.querySelectorAll(".nav-item, .desktop-nav-item").forEach((b) => b.classList.toggle("active", b.dataset.tab === tab));
    if (tab !== "live") {
      stopVideo(document.getElementById("live-video"));
    } else if (!document.getElementById("live-video").src) {
      selectLiveChannel(state.activeLive, false);
    }
    window.scrollTo(0, 0);
  }

  function isIosBannerDismissed(dismissDays) {
    if (isIOSPreview) return false;
    try {
      const raw = localStorage.getItem(IOS_BANNER_DISMISS_KEY);
      if (!raw) return false;
      const ts = Number(raw);
      if (!Number.isFinite(ts) || ts <= 0) return false;
      const days = typeof dismissDays === "number" && Number.isFinite(dismissDays) ? Math.max(0, dismissDays) : 7;
      const cooldownMs = days * 24 * 60 * 60 * 1000;
      return Date.now() - ts < cooldownMs;
    } catch {
      return false;
    }
  }

  function rememberIosBannerDismissed() {
    if (isIOSPreview) return;
    try {
      localStorage.setItem(IOS_BANNER_DISMISS_KEY, String(Date.now()));
    } catch {}
  }

  function hideIosBanner(banner) {
    if (!banner) return;
    banner.classList.remove("visible");
    setTimeout(() => banner.classList.add("hidden"), 260);
  }

  function setupInstallPrompt() {
    const installBtn = document.getElementById("install-btn");
    const iosModal = document.getElementById("ios-install-modal");
    const iosBanner = document.getElementById("ios-install-banner");
    const inAppCallout = document.getElementById("ios-inapp-callout");
    if (isStandalone) return;

    const openIosModal = () => {
      if (inAppCallout) {
        inAppCallout.classList.toggle("hidden", !isIOSInAppOrAltBrowser);
      }
      iosModal.classList.remove("hidden");
    };

    if (isIOS) {
      installBtn.classList.remove("hidden");
      installBtn.addEventListener("click", openIosModal);

      const appCfg = (window.MAKEMYTV_CONFIG && window.MAKEMYTV_CONFIG.iosBanner) || {};
      const enabled = appCfg.enabled !== false;
      const dismissDays = typeof appCfg.dismissDays === "number" ? appCfg.dismissDays : 7;
      const delayMs = isIOSPreview ? 150 : (typeof appCfg.delayMs === "number" ? appCfg.delayMs : 1200);

      if (enabled && iosBanner && !isIosBannerDismissed(dismissDays)) {
        const badgeEl = document.getElementById("ios-banner-badge");
        const titleEl = document.getElementById("ios-banner-title");
        const msgEl = document.getElementById("ios-banner-msg");
        const ctaEl = document.getElementById("ios-banner-cta");
        const dismissEl = document.getElementById("ios-banner-dismiss");

        if (badgeEl) badgeEl.textContent = appCfg.badge || "IPHONE & IPAD";
        if (titleEl) titleEl.textContent = appCfg.title || "Get the MakeMyTV App";
        if (msgEl) {
          msgEl.textContent = isIOSInAppOrAltBrowser
            ? (appCfg.inAppMessage || "Open MakeMyTV in Safari to add it to your Home Screen for the full app experience.")
            : (appCfg.message || "Add to your Home Screen for fullscreen playback, faster launch & instant Live TV.");
        }
        if (ctaEl) {
          ctaEl.textContent = isIOSInAppOrAltBrowser
            ? (appCfg.inAppCtaLabel || "View Steps")
            : (appCfg.ctaLabel || "How to Install");
          ctaEl.addEventListener("click", () => {
            hideIosBanner(iosBanner);
            rememberIosBannerDismissed();
            openIosModal();
          });
        }
        if (dismissEl) {
          dismissEl.addEventListener("click", () => {
            hideIosBanner(iosBanner);
            rememberIosBannerDismissed();
          });
        }

        setTimeout(() => {
          const playerOpen = !document.getElementById("player-modal").classList.contains("hidden");
          const modalOpen = !iosModal.classList.contains("hidden");
          if (!playerOpen && !modalOpen) {
            iosBanner.classList.remove("hidden");
            requestAnimationFrame(() => iosBanner.classList.add("visible"));
          }
        }, Math.max(0, delayMs));
      }
    }

    window.addEventListener("beforeinstallprompt", (e) => {
      e.preventDefault();
      state.deferredInstallPrompt = e;
      installBtn.classList.remove("hidden");
      installBtn.onclick = async () => {
        if (!state.deferredInstallPrompt) return;
        state.deferredInstallPrompt.prompt();
        await state.deferredInstallPrompt.userChoice;
        state.deferredInstallPrompt = null;
        installBtn.classList.add("hidden");
      };
    });

    document.getElementById("ios-install-close").addEventListener("click", () => iosModal.classList.add("hidden"));
    document.getElementById("ios-install-done").addEventListener("click", () => iosModal.classList.add("hidden"));
    iosModal.addEventListener("click", (e) => {
      if (e.target.id === "ios-install-modal") iosModal.classList.add("hidden");
    });
  }

  function applyIncomingDeepLink() {
    const params = new URLSearchParams(window.location.search || "");
    const seriesId = params.get("series");
    const epNum = parseInt(params.get("ep") || "1", 10);
    const watchId = params.get("watch") || params.get("media");
    const streamUrl = params.get("stream");
    const title = params.get("title");
    const tab = params.get("tab");

    if (seriesId) {
      const found = SERIES.find((s) => s.id === seriesId);
      if (found) {
        openSeriesModal(found, Number.isFinite(epNum) && epNum > 0 ? epNum : 1);
        return;
      }
    }
    if (watchId) {
      const ch = LIVE_CHANNELS.find((c) => c.id === watchId);
      if (ch) { switchTab("live"); selectLiveChannel(ch, true); return; }
      const mv = MOVIES.find((m) => m.id === watchId);
      if (mv) { openMediaModal(mv); return; }
    }
    if (streamUrl) {
      const clean = safeHttpUrl(streamUrl);
      if (clean) {
        openMediaModal({ id: watchId || "", title: (title || "Shared Stream").slice(0, 100), category: "Shared", url: clean });
        return;
      }
    }
    if (tab === "live" || tab === "movies" || tab === "saved") {
      switchTab(tab);
    }
  }

  function init() {
    renderHome();
    renderLive();
    renderMovies();
    renderSaved();
    setupInstallPrompt();
    setupShareModal();

    document.querySelectorAll(".nav-item, .desktop-nav-item").forEach((b) => {
      b.addEventListener("click", () => switchTab(b.dataset.tab));
    });
    document.querySelectorAll("[data-jump-tab]").forEach((b) => {
      b.addEventListener("click", () => switchTab(b.dataset.jumpTab));
    });
    document.getElementById("share-app-btn").addEventListener("click", () => {
      shareLink("MakeMyTV", "Watch Live TV, movies, and original short dramas on MakeMyTV!", buildShareUrl());
    });
    document.getElementById("quick-play-form").addEventListener("submit", (e) => {
      e.preventDefault();
      const input = document.getElementById("quick-play-input");
      const raw = input.value.trim();
      const normalized = raw.includes("://") ? raw : "https://" + raw;
      const clean = safeHttpUrl(normalized);
      if (!clean) {
        showToast("Please enter a valid MakeMyTV video link.");
        return;
      }
      openMediaModal({ id: "", title: "MakeMyTV Stream", category: "MakeMyTV", url: clean });
      input.value = "";
    });
    document.getElementById("live-save-btn").addEventListener("click", () => {
      const ch = state.activeLive;
      const saved = toggleSaved({ id: ch.id, kind: "live", title: ch.title, subtitle: ch.category + " • Live TV", thumb: ch.thumb });
      const btn = document.getElementById("live-save-btn");
      btn.textContent = saved ? "★" : "☆";
      btn.classList.toggle("active", saved);
    });
    document.getElementById("live-share-btn").addEventListener("click", () => {
      const ch = state.activeLive;
      shareLink(ch.title, "Watch \"" + ch.title + "\" live on MakeMyTV!", buildShareUrl({ watch: ch.id }));
    });
    document.getElementById("movie-search").addEventListener("input", (e) => {
      state.movieQuery = e.target.value;
      renderMovies();
    });
    document.getElementById("modal-close").addEventListener("click", closePlayerModal);
    document.getElementById("modal-save").addEventListener("click", () => {
      if (!state.modalItem) return;
      toggleSaved(state.modalItem);
      syncModalSaveBtn();
    });
    document.getElementById("modal-share").addEventListener("click", () => {
      if (!state.modalItem) return;
      shareLink(state.modalItem.title, state.modalItem.shareText, state.modalItem.shareUrl);
    });
    document.getElementById("player-modal").addEventListener("click", (e) => {
      if (e.target.id === "player-modal") closePlayerModal();
    });

    if ("serviceWorker" in navigator) {
      navigator.serviceWorker.register("./sw.js").catch(() => {});
    }

    applyIncomingDeepLink();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
