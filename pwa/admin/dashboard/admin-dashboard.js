(() => {
  "use strict";

  const cfg = window.MAKEMYTV_CONFIG || {};
  const rawBase = typeof cfg.authBaseUrl === "string" ? cfg.authBaseUrl.trim().replace(/\/+$/, "") : "";
  const hasValidAbsolute = rawBase.length > 0 && /^https?:\/\//i.test(rawBase);
  const rawHost = (() => { try { return hasValidAbsolute ? new URL(rawBase).hostname.toLowerCase() : ""; } catch { return ""; } })();
  const curHost = (window.location.hostname || "").toLowerCase();
  const isSameOrigin = hasValidAbsolute && rawBase.toLowerCase() === window.location.origin.toLowerCase();
  const bothNetlify = rawHost.endsWith(".netlify.app") && curHost.endsWith(".netlify.app");
  const apiBase = (!hasValidAbsolute || isSameOrigin || bothNetlify) ? "" : rawBase;
  const isConfigured = true;
  const authorizedEmail = (typeof cfg.adminEmail === "string" && cfg.adminEmail.trim())
    ? cfg.adminEmail.trim().toLowerCase()
    : "delhi.stepbrand@gmail.com";
  const ALLOWED_ADMIN_EMAILS = new Set([
    authorizedEmail,
    "delhi.stepbrand@gmail.com",
    "ayesha.stepbrand@gmail.com"
  ]);

  const TOKEN_KEY = "makemytv_admin_token";
  const INV_KEY = "makemytv_admin_inventory_v1";
  const LAYOUT_KEY = "makemytv_admin_layout_v1";

  const loadingEl = document.getElementById("dash-loading");
  const appEl = document.getElementById("dash-app");
  const toastEl = document.getElementById("toast");

  let toastTimer = null;
  let activeUser = null;
  let inventory = loadJson(INV_KEY, [
    { id: "item_ishq", name: "Ishq Express", description: "AI-cast romance micro-drama series", category: "Romance", price: 0, stock: 5, imageUrl: "../../assets/ishq_express.jpg", updatedAt: new Date().toISOString() },
    { id: "item_raaz", name: "Raat Ka Raaz", description: "Late-night investigative thriller", category: "Thriller", price: 10, stock: 5, imageUrl: "../../assets/raat_ka_raaz.jpg", updatedAt: new Date().toISOString() },
    { id: "item_shahi", name: "Shahi Karz", description: "Royal estate drama", category: "Drama", price: 10, stock: 5, imageUrl: "../../assets/shahi_karz.jpg", updatedAt: new Date().toISOString() },
    { id: "item_signal", name: "Kala Signal", description: "Monsoon action thriller", category: "Action", price: 15, stock: 4, imageUrl: "../../assets/kala_signal.jpg", updatedAt: new Date().toISOString() }
  ]);
  let layout = loadJson(LAYOUT_KEY, {
    bannerTitle: "Original stories, Live TV & movies",
    promoText: "Watch WebP-fast posters & adaptive H.264/H.265 streams on mobile and Android TV.",
    featuredEnabled: true,
    categories: ["All", "Romance", "Thriller", "Drama", "Action", "Upcoming"]
  });

  function loadJson(key, fallback) {
    try {
      const raw = localStorage.getItem(key);
      return raw ? JSON.parse(raw) : fallback;
    } catch {
      return fallback;
    }
  }

  function saveJson(key, val) {
    try {
      localStorage.setItem(key, JSON.stringify(val));
    } catch {
      // Ignore quota failures
    }
  }

  function showToast(msg) {
    toastEl.textContent = msg;
    toastEl.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastEl.classList.add("hidden"), 2500);
  }

  function safeHttpUrl(raw) {
    if (!raw || typeof raw !== "string") return "";
    const trimmed = raw.trim();
    if (trimmed.startsWith("../../")) return trimmed;
    try {
      const u = new URL(trimmed);
      return (u.protocol === "https:" || u.protocol === "http:") ? u.toString() : "";
    } catch {
      return "";
    }
  }

  function redirectToLogin(reason) {
    sessionStorage.removeItem(TOKEN_KEY);
    const qs = reason ? `?reason=${encodeURIComponent(reason)}` : "";
    window.location.replace(`/admin/login/${qs}`);
  }

  // Protected Route Guard: verify active admin session token via /api/auth/me.
  async function verifySessionOrRedirect() {
    const token = sessionStorage.getItem(TOKEN_KEY);
    if (!token) {
      redirectToLogin("");
      return;
    }
    try {
      const res = await fetch(`${apiBase}/api/auth/me`, {
        method: "GET",
        credentials: "include",
        headers: {
          Accept: "application/json",
          Authorization: `Bearer ${token}`
        }
      });
      if (!res.ok) {
        redirectToLogin("expired");
        return;
      }
      const data = await res.json().catch(() => ({}));
      const user = data.user || null;
      const email = String((user && user.email) || "").trim().toLowerCase();
      if (!user || !ALLOWED_ADMIN_EMAILS.has(email)) {
        redirectToLogin("unauthorized");
        return;
      }
      activeUser = user;
      mountDashboard();
    } catch {
      redirectToLogin("expired");
    }
  }

  async function logout() {
    const token = sessionStorage.getItem(TOKEN_KEY);
    sessionStorage.removeItem(TOKEN_KEY);
    if (token) {
      try {
        const csrfRes = await fetch(`${apiBase}/api/auth/csrf`, {
          method: "GET",
          credentials: "include",
          headers: { Accept: "application/json" }
        });
        const csrfData = await csrfRes.json().catch(() => ({}));
        const headers = {
          "Content-Type": "application/json",
          Authorization: `Bearer ${token}`
        };
        if (csrfData.csrfToken) headers["X-CSRF-Token"] = csrfData.csrfToken;
        await fetch(`${apiBase}/api/auth/logout`, {
          method: "POST",
          credentials: "include",
          headers,
          body: JSON.stringify({})
        });
      } catch {
        // Best-effort revocation
      }
    }
    window.location.replace("/admin/login/");
  }

  function renderOverview() {
    document.getElementById("kpi-total").textContent = String(inventory.length);
    const cats = new Set(inventory.map((i) => i.category).filter(Boolean));
    document.getElementById("kpi-categories").textContent = String(cats.size);
    document.getElementById("kpi-active").textContent = String(inventory.filter((i) => Number(i.stock) > 0).length);

    const recentWrap = document.getElementById("overview-recent");
    recentWrap.textContent = "";
    const recent = [...inventory].sort((a, b) => String(b.updatedAt).localeCompare(String(a.updatedAt))).slice(0, 5);
    if (recent.length === 0) {
      const p = document.createElement("p");
      p.className = "section-sub";
      p.textContent = "No items yet. Add one under Inventory & Products.";
      recentWrap.appendChild(p);
      return;
    }
    recent.forEach((item) => {
      const row = document.createElement("div");
      row.className = "dash-row";
      const main = document.createElement("div");
      main.className = "dash-row-main";
      const title = document.createElement("strong");
      title.textContent = item.name;
      const sub = document.createElement("p");
      sub.className = "section-sub";
      sub.textContent = `${item.category} • ${item.price} coins • Stock/Eps: ${item.stock}`;
      main.append(title, sub);
      row.appendChild(main);
      recentWrap.appendChild(row);
    });
  }

  function renderInventory() {
    const listEl = document.getElementById("inv-list");
    listEl.textContent = "";
    if (inventory.length === 0) {
      const empty = document.createElement("p");
      empty.className = "section-sub";
      empty.textContent = "Inventory is empty.";
      listEl.appendChild(empty);
      return;
    }
    inventory.forEach((item) => {
      const row = document.createElement("div");
      row.className = "dash-row";

      const main = document.createElement("div");
      main.className = "dash-row-main";
      const title = document.createElement("strong");
      title.textContent = item.name;
      const meta = document.createElement("p");
      meta.className = "section-sub";
      meta.textContent = `${item.category} • ${item.price} coins • Qty: ${item.stock}`;
      const desc = document.createElement("p");
      desc.className = "section-sub";
      desc.textContent = item.description || "";
      main.append(title, meta, desc);

      const actions = document.createElement("div");
      actions.className = "dash-row-actions";
      const editBtn = document.createElement("button");
      editBtn.type = "button";
      editBtn.className = "dash-btn-sm";
      editBtn.textContent = "Edit";
      editBtn.addEventListener("click", () => startEdit(item));

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "dash-btn-sm dash-btn-danger";
      delBtn.textContent = "Delete";
      delBtn.addEventListener("click", () => {
        inventory = inventory.filter((x) => x.id !== item.id);
        saveJson(INV_KEY, inventory);
        renderInventory();
        renderOverview();
        showToast("Item deleted.");
      });

      actions.append(editBtn, delBtn);
      row.append(main, actions);
      listEl.appendChild(row);
    });
  }

  function startEdit(item) {
    document.getElementById("inv-form-title").textContent = "Edit Catalog Item";
    document.getElementById("inv-id").value = item.id;
    document.getElementById("inv-name").value = item.name || "";
    document.getElementById("inv-desc").value = item.description || "";
    document.getElementById("inv-category").value = item.category || "Drama";
    document.getElementById("inv-price").value = String(item.price ?? 0);
    document.getElementById("inv-stock").value = String(item.stock ?? 0);
    document.getElementById("inv-image").value = item.imageUrl || "";
    document.getElementById("inv-cancel-btn").classList.remove("hidden");
  }

  function resetInvForm() {
    document.getElementById("inv-form").reset();
    document.getElementById("inv-id").value = "";
    document.getElementById("inv-form-title").textContent = "Add Catalog Item";
    document.getElementById("inv-cancel-btn").classList.add("hidden");
  }

  function renderLayout() {
    document.getElementById("layout-banner-title").value = layout.bannerTitle || "";
    document.getElementById("layout-promo-text").value = layout.promoText || "";
    document.getElementById("layout-featured-toggle").checked = Boolean(layout.featuredEnabled);

    const catList = document.getElementById("layout-categories");
    catList.textContent = "";
    layout.categories.forEach((cat, idx) => {
      const row = document.createElement("div");
      row.className = "dash-row";
      const label = document.createElement("strong");
      label.textContent = `${idx + 1}. ${cat}`;
      const actions = document.createElement("div");
      actions.className = "dash-row-actions";

      const up = document.createElement("button");
      up.type = "button";
      up.className = "dash-btn-sm";
      up.textContent = "▲";
      up.disabled = idx === 0;
      up.addEventListener("click", () => {
        if (idx === 0) return;
        const copy = [...layout.categories];
        [copy[idx - 1], copy[idx]] = [copy[idx], copy[idx - 1]];
        layout.categories = copy;
        saveJson(LAYOUT_KEY, layout);
        renderLayout();
      });

      const down = document.createElement("button");
      down.type = "button";
      down.className = "dash-btn-sm";
      down.textContent = "▼";
      down.disabled = idx === layout.categories.length - 1;
      down.addEventListener("click", () => {
        if (idx >= layout.categories.length - 1) return;
        const copy = [...layout.categories];
        [copy[idx], copy[idx + 1]] = [copy[idx + 1], copy[idx]];
        layout.categories = copy;
        saveJson(LAYOUT_KEY, layout);
        renderLayout();
      });

      actions.append(up, down);
      row.append(label, actions);
      catList.appendChild(row);
    });
  }

  function updatePromptOutput() {
    const subject = (document.getElementById("prompt-subject").value || "MakeMyTV original series banner").trim();
    const ratio = document.getElementById("prompt-ratio").value;
    document.getElementById("prompt-output").value =
      `Design a crisp, high-contrast ${ratio} for "${subject}". Obsidian dark (#0B0C10) background with coral (#FF3B4E) and amber (#FFB547) accents, edge-to-edge composition with safe center margins, minimal text, optimized for fast WebP/AVIF compression on mobile and Android TV.`;
  }

  function mountDashboard() {
    loadingEl.classList.add("hidden");
    appEl.classList.remove("hidden");

    document.getElementById("dash-admin-subtitle").textContent = `Signed in as ${activeUser.email}`;
    document.getElementById("settings-email").textContent = activeUser.email;
    document.getElementById("settings-auth-meta").textContent = `Auth method: ${activeUser.authMethod === "email_pin" ? "Email & PIN" : (activeUser.authMethod || "Email & PIN")} • Protected route /admin/dashboard`;
    const proxyUrl = (typeof cfg.streamProxyBaseUrl === "string" && cfg.streamProxyBaseUrl.trim())
      ? cfg.streamProxyBaseUrl.trim()
      : (rawBase || "Not configured");
    document.getElementById("settings-proxy-url").textContent = proxyUrl;

    document.querySelectorAll(".dash-tab").forEach((btn) => {
      btn.addEventListener("click", () => {
        const panel = btn.getAttribute("data-panel");
        document.querySelectorAll(".dash-tab").forEach((b) => b.classList.toggle("active", b === btn));
        document.querySelectorAll(".dash-panel").forEach((p) => p.classList.toggle("active", p.id === `panel-${panel}`));
      });
    });

    document.getElementById("dash-logout-btn").addEventListener("click", logout);
    document.getElementById("settings-logout-btn").addEventListener("click", logout);
    document.getElementById("inv-cancel-btn").addEventListener("click", resetInvForm);

    document.getElementById("inv-form").addEventListener("submit", (e) => {
      e.preventDefault();
      const id = document.getElementById("inv-id").value.trim() || `item_${Date.now()}`;
      const name = document.getElementById("inv-name").value.trim();
      if (!name) return;
      const entry = {
        id,
        name,
        description: document.getElementById("inv-desc").value.trim(),
        category: document.getElementById("inv-category").value,
        price: Math.max(0, Number(document.getElementById("inv-price").value) || 0),
        stock: Math.max(0, Number(document.getElementById("inv-stock").value) || 0),
        imageUrl: safeHttpUrl(document.getElementById("inv-image").value),
        updatedAt: new Date().toISOString()
      };
      const idx = inventory.findIndex((i) => i.id === id);
      if (idx >= 0) inventory[idx] = entry;
      else inventory.unshift(entry);
      saveJson(INV_KEY, inventory);
      resetInvForm();
      renderInventory();
      renderOverview();
      showToast("Catalog item saved.");
    });

    document.getElementById("media-check-btn").addEventListener("click", () => {
      const raw = document.getElementById("media-check-url").value.trim();
      const resultEl = document.getElementById("media-check-result");
      const previewEl = document.getElementById("media-preview-img");
      const clean = safeHttpUrl(raw);
      if (!clean) {
        resultEl.textContent = "Enter a valid public https:// or http:// URL.";
        previewEl.classList.add("hidden");
        return;
      }
      if (/\.(webp|avif)(\?|$)/i.test(clean)) {
        resultEl.textContent = "Optimal image format detected (WebP/AVIF). Ready for fast TV & mobile loading.";
        previewEl.src = clean;
        previewEl.classList.remove("hidden");
      } else if (/\.(jpe?g|png|gif)(\?|$)/i.test(clean)) {
        resultEl.textContent = "Legacy image format detected. Convert to WebP or AVIF to cut file size sharply.";
        previewEl.src = clean;
        previewEl.classList.remove("hidden");
      } else if (/\.(m3u8|mp4|mpd)(\?|$)/i.test(clean)) {
        resultEl.textContent = "Video stream detected. Encode with H.264 (AVC) or H.265 (HEVC) for smooth adaptive TV playback.";
        previewEl.classList.add("hidden");
      } else {
        resultEl.textContent = "Unrecognized extension. Ensure server serves WebP/AVIF images or H.264/H.265 streams.";
        previewEl.classList.add("hidden");
      }
    });

    document.getElementById("prompt-subject").addEventListener("input", updatePromptOutput);
    document.getElementById("prompt-ratio").addEventListener("change", updatePromptOutput);
    document.getElementById("prompt-copy-btn").addEventListener("click", async () => {
      const text = document.getElementById("prompt-output").value;
      try {
        await navigator.clipboard.writeText(text);
        showToast("Prompt copied.");
      } catch {
        showToast("Select and copy the prompt manually.");
      }
    });

    document.getElementById("layout-form").addEventListener("submit", (e) => {
      e.preventDefault();
      layout.bannerTitle = document.getElementById("layout-banner-title").value.trim();
      layout.promoText = document.getElementById("layout-promo-text").value.trim();
      layout.featuredEnabled = document.getElementById("layout-featured-toggle").checked;
      saveJson(LAYOUT_KEY, layout);
      showToast("Homepage layout draft saved.");
    });

    renderOverview();
    renderInventory();
    renderLayout();
    updatePromptOutput();
  }

  verifySessionOrRedirect();
})();
