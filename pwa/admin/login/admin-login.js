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
  const targetOriginLabel = apiBase || window.location.origin;

  const authorizedEmail = (typeof cfg.adminEmail === "string" && cfg.adminEmail.trim())
    ? cfg.adminEmail.trim()
    : "delhi.stepbrand@gmail.com";
  const TOKEN_KEY = "makemytv_admin_token";

  const authorizedEmailEl = document.getElementById("authorized-admin-email");
  const errorBannerEl = document.getElementById("admin-error-banner");
  const form = document.getElementById("admin-login-form");
  const emailInput = document.getElementById("admin-email-input");
  const pinInput = document.getElementById("admin-pin-input");
  const submitBtn = document.getElementById("admin-login-btn");

  if (authorizedEmailEl) authorizedEmailEl.textContent = authorizedEmail;
  if (emailInput && !emailInput.value) emailInput.value = authorizedEmail;

  function showError(message) {
    if (!errorBannerEl) return;
    errorBannerEl.textContent = String(message || "");
    errorBannerEl.classList.remove("hidden");
  }

  function clearError() {
    if (!errorBannerEl) return;
    errorBannerEl.textContent = "";
    errorBannerEl.classList.add("hidden");
  }

  const reason = new URLSearchParams(window.location.search || "").get("reason");
  if (reason === "unauthorized") {
    showError(`Access restricted to authorized Admin accounts (${authorizedEmail}).`);
  } else if (reason === "expired") {
    showError("Your admin session expired. Sign in again to continue.");
  }

  if (pinInput) {
    pinInput.addEventListener("input", () => {
      const digits = pinInput.value.replace(/\D/g, "").slice(0, 8);
      if (pinInput.value !== digits) pinInput.value = digits;
    });
  }

  async function fetchCsrfToken() {
    const res = await fetch(`${apiBase}/api/auth/csrf`, {
      method: "GET",
      credentials: "include",
      headers: { Accept: "application/json" },
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data.csrfToken) {
      throw new Error(data.error || "Could not obtain security token from server.");
    }
    return data.csrfToken;
  }

  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearError();

    const email = (emailInput.value || "").trim().toLowerCase();
    const password = (pinInput.value || "").replace(/\D/g, "");
    if (!email || !email.includes("@")) {
      showError("Enter a valid admin email address.");
      return;
    }
    if (!/^\d{6,8}$/.test(password)) {
      showError("Enter your 6 to 8 digit numeric PIN.");
      return;
    }

    const prevLabel = submitBtn.textContent;
    submitBtn.disabled = true;
    submitBtn.textContent = "Signing in…";

    try {
      const csrfToken = await fetchCsrfToken();
      const res = await fetch(`${apiBase}/api/auth/login`, {
        method: "POST",
        credentials: "include",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "X-CSRF-Token": csrfToken,
        },
        body: JSON.stringify({ email, password }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok || !data.token) {
        if (res.status === 404) {
          showError(`Login server (/api/auth/login) is not deployed on ${targetOriginLabel} yet. Use Google Sign-In on the Android app or deploy stream-proxy.`);
          return;
        }
        showError(data.error || "Invalid email or PIN. Please try again.");
        return;
      }
      sessionStorage.setItem(TOKEN_KEY, data.token);
      pinInput.value = "";
      window.location.replace("/admin/dashboard/");
    } catch {
      showError(`Could not connect to ${targetOriginLabel}/api/auth/login. Deploy stream-proxy for web PIN login, or use Direct Admin Google Sign-In on Android.`);
    } finally {
      submitBtn.disabled = false;
      submitBtn.textContent = prevLabel;
    }
  });
})();
