(() => {
  "use strict";

  const cfg = window.MAKEMYTV_CONFIG || {};
  const rawBase = typeof cfg.authBaseUrl === "string" ? cfg.authBaseUrl.trim().replace(/\/+$/, "") : "";
  const isConfigured = rawBase.length > 0 && /^https?:\/\//i.test(rawBase);
  const authorizedEmail = (typeof cfg.adminEmail === "string" && cfg.adminEmail.trim())
    ? cfg.adminEmail.trim()
    : "delhi.stepbrand@gmail.com";

  const authorizedEmailEl = document.getElementById("authorized-admin-email");
  const configNoticeEl = document.getElementById("admin-config-notice");
  const errorBannerEl = document.getElementById("admin-error-banner");
  const formEl = document.getElementById("admin-login-form");
  const emailInput = document.getElementById("admin-email-input");
  const pinInput = document.getElementById("admin-pin-input");
  const togglePinBtn = document.getElementById("admin-toggle-pin");
  const submitBtn = document.getElementById("admin-submit-btn");
  const sessionView = document.getElementById("admin-session-view");
  const sessionNameEl = document.getElementById("admin-session-name");
  const sessionEmailEl = document.getElementById("admin-session-email");
  const logoutBtn = document.getElementById("admin-logout-btn");

  let sessionToken = null;
  let csrfToken = null;

  if (authorizedEmailEl) authorizedEmailEl.textContent = authorizedEmail;
  if (emailInput && !emailInput.value) emailInput.value = authorizedEmail;
  if (configNoticeEl) configNoticeEl.classList.toggle("hidden", isConfigured);

  function showError(message) {
    if (!errorBannerEl) return;
    errorBannerEl.textContent = message;
    errorBannerEl.classList.remove("hidden");
  }

  function clearError() {
    if (!errorBannerEl) return;
    errorBannerEl.textContent = "";
    errorBannerEl.classList.add("hidden");
  }

  function showSession(user) {
    formEl.classList.add("hidden");
    sessionView.classList.remove("hidden");
    sessionNameEl.textContent = user.displayName || "Admin";
    sessionEmailEl.textContent = user.email || authorizedEmail;
  }

  function showForm() {
    sessionView.classList.add("hidden");
    formEl.classList.remove("hidden");
  }

  function filterDigits(val) {
    return String(val || "").replace(/\D/g, "").slice(0, 8);
  }

  async function ensureCsrf() {
    const res = await fetch(`${rawBase}/api/auth/csrf`, {
      method: "GET",
      credentials: "include",
      headers: { Accept: "application/json" }
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.csrfToken) {
      throw new Error(data.error || "Could not initialize secure login session.");
    }
    csrfToken = data.csrfToken;
    return csrfToken;
  }

  pinInput.addEventListener("input", () => {
    const cleaned = filterDigits(pinInput.value);
    if (pinInput.value !== cleaned) pinInput.value = cleaned;
  });

  togglePinBtn.addEventListener("click", () => {
    const reveal = pinInput.type === "password";
    pinInput.type = reveal ? "text" : "password";
    togglePinBtn.textContent = reveal ? "Hide" : "Show";
    togglePinBtn.setAttribute("aria-pressed", reveal ? "true" : "false");
    togglePinBtn.setAttribute("aria-label", reveal ? "Hide PIN" : "Show PIN");
  });

  const TOKEN_KEY = "makemytv_admin_token";
  const ALLOWED_ADMIN_EMAILS = new Set([
    authorizedEmail.toLowerCase(),
    "delhi.stepbrand@gmail.com",
    "ayesha.stepbrand@gmail.com"
  ]);

  const reason = new URLSearchParams(window.location.search || "").get("reason");
  if (reason === "unauthorized") {
    showError(`Access restricted to authorized Admin accounts (${authorizedEmail}).`);
  } else if (reason === "expired") {
    showError("Your admin session expired. Please sign in again.");
  }

  formEl.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearError();

    if (!isConfigured) {
      showError("Set authBaseUrl in pwa/config.js to your deployed stream-proxy URL first.");
      return;
    }

    const email = (emailInput.value || "").trim().toLowerCase();
    const pin = filterDigits(pinInput.value);
    if (!email || !email.includes("@")) {
      showError("Enter a valid admin email address.");
      return;
    }
    if (!/^\d{6,8}$/.test(pin)) {
      showError("Enter your 6 to 8 digit numeric PIN.");
      return;
    }

    submitBtn.disabled = true;
    const prevLabel = submitBtn.textContent;
    submitBtn.textContent = "Signing in…";

    try {
      const token = csrfToken || await ensureCsrf();
      const res = await fetch(`${rawBase}/api/auth/login`, {
        method: "POST",
        credentials: "include",
        headers: {
          "Content-Type": "application/json",
          "X-CSRF-Token": token
        },
        body: JSON.stringify({ email, password: pin })
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        if (res.status === 403) csrfToken = null;
        showError(data.error || "Sign in failed. Verify your email and 6–8 digit PIN.");
        return;
      }
      const userEmail = String((data.user && data.user.email) || email).trim().toLowerCase();
      if (!ALLOWED_ADMIN_EMAILS.has(userEmail)) {
        showError(`This account (${userEmail}) is not authorized for Control Center access.`);
        return;
      }
      sessionToken = data.token || null;
      if (sessionToken) {
        sessionStorage.setItem(TOKEN_KEY, sessionToken);
      }
      pinInput.value = "";
      showSession(data.user || { email: userEmail });
      // Navigate directly to the protected Admin Dashboard route after verified sign-in.
      window.location.replace("/admin/dashboard/");
    } catch (err) {
      showError(err && err.message ? err.message : "Network error. Please try again.");
    } finally {
      submitBtn.disabled = false;
      submitBtn.textContent = prevLabel;
    }
  });

  logoutBtn.addEventListener("click", async () => {
    const tokenToRevoke = sessionToken || sessionStorage.getItem(TOKEN_KEY);
    sessionToken = null;
    sessionStorage.removeItem(TOKEN_KEY);
    showForm();
    if (!isConfigured) return;
    try {
      const csrf = csrfToken || await ensureCsrf();
      await fetch(`${rawBase}/api/auth/logout`, {
        method: "POST",
        credentials: "include",
        headers: {
          "Content-Type": "application/json",
          "X-CSRF-Token": csrf,
          ...(tokenToRevoke ? { Authorization: `Bearer ${tokenToRevoke}` } : {})
        },
        body: JSON.stringify({})
      });
    } catch {
      // Best-effort server logout
    }
  });
})();
