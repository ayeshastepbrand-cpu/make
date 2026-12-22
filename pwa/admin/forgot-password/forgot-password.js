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

  const subtitleEl = document.getElementById("forgot-subtitle");
  const statusBannerEl = document.getElementById("forgot-status-banner");
  const forgotForm = document.getElementById("forgot-form");
  const emailInput = document.getElementById("forgot-email-input");
  const forgotSubmitBtn = document.getElementById("forgot-submit-btn");

  const resetForm = document.getElementById("reset-form");
  const newPinInput = document.getElementById("reset-pin-input");
  const confirmPinInput = document.getElementById("reset-confirm-input");
  const togglePinBtn = document.getElementById("reset-toggle-pin");
  const resetSubmitBtn = document.getElementById("reset-submit-btn");

  function showBanner(message, isError = false) {
    if (!statusBannerEl) return;
    statusBannerEl.textContent = String(message || "");
    statusBannerEl.classList.toggle("error", Boolean(isError));
    statusBannerEl.classList.remove("hidden");
  }

  function clearBanner() {
    if (!statusBannerEl) return;
    statusBannerEl.textContent = "";
    statusBannerEl.classList.add("hidden");
    statusBannerEl.classList.remove("error");
  }

  function filterDigits(val) {
    return String(val || "").replace(/\D/g, "").slice(0, 8);
  }

  // Read reset token into memory and immediately strip it from the URL bar.
  const params = new URLSearchParams(window.location.search || "");
  let resetToken = (params.get("token") || "").trim();
  if (resetToken) {
    try {
      const cleanUrl = window.location.pathname;
      window.history.replaceState({}, document.title, cleanUrl);
    } catch {
      // Ignore history API restrictions
    }
    forgotForm.classList.add("hidden");
    resetForm.classList.remove("hidden");
    if (subtitleEl) {
      subtitleEl.textContent = "Set your new 6–8 digit admin PIN.";
    }
  } else if (typeof cfg.adminEmail === "string" && cfg.adminEmail.trim() && emailInput && !emailInput.value) {
    emailInput.value = cfg.adminEmail.trim();
  }

  if (newPinInput) {
    newPinInput.addEventListener("input", () => {
      const cleaned = filterDigits(newPinInput.value);
      if (newPinInput.value !== cleaned) newPinInput.value = cleaned;
    });
  }

  if (confirmPinInput) {
    confirmPinInput.addEventListener("input", () => {
      const cleaned = filterDigits(confirmPinInput.value);
      if (confirmPinInput.value !== cleaned) confirmPinInput.value = cleaned;
    });
  }

  if (togglePinBtn && newPinInput) {
    togglePinBtn.addEventListener("click", () => {
      const reveal = newPinInput.type === "password";
      newPinInput.type = reveal ? "text" : "password";
      if (confirmPinInput) confirmPinInput.type = reveal ? "text" : "password";
      togglePinBtn.textContent = reveal ? "Hide" : "Show";
      togglePinBtn.setAttribute("aria-pressed", reveal ? "true" : "false");
      togglePinBtn.setAttribute("aria-label", reveal ? "Hide PIN" : "Show PIN");
    });
  }

  forgotForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearBanner();

    const email = (emailInput.value || "").trim().toLowerCase();
    if (!email || !email.includes("@")) {
      showBanner("Please enter a valid admin email address.", true);
      return;
    }

    forgotSubmitBtn.disabled = true;
    const prevLabel = forgotSubmitBtn.textContent;
    forgotSubmitBtn.textContent = "Sending...";

    try {
      const res = await fetch(`${apiBase}/api/admin/forgot-password`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ email }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        let msg = data.error || data.message || "Could not process request. Please try again later.";
        if (res.status === 401) {
          msg = `The server at ${targetOriginLabel} returned 401 Unauthorized. Make sure authBaseUrl points to your deployed stream-proxy server with public access enabled.`;
        } else if (res.status === 404) {
          msg = `The password reset route (/api/admin/forgot-password) was not found (404) on ${targetOriginLabel}. Redeploy this repo (with netlify.toml and netlify/functions) to Netlify, or deploy stream-proxy and update authBaseUrl in pwa/config.js.`;
        }
        showBanner(msg, true);
        return;
      }
      showBanner(data.message || "If this admin email is registered, a reset link has been sent. Please check your inbox.", false);
    } catch {
      showBanner(`Could not connect to ${targetOriginLabel}/api/admin/forgot-password. Make sure the latest site/backend is deployed, check authBaseUrl in pwa/config.js, and hard-refresh (Ctrl+Shift+R).`, true);
    } finally {
      forgotSubmitBtn.disabled = false;
      forgotSubmitBtn.textContent = prevLabel;
    }
  });

  resetForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    clearBanner();

    const newPin = filterDigits(newPinInput.value);
    const confirmPin = filterDigits(confirmPinInput.value);
    if (!/^\d{6,8}$/.test(newPin)) {
      showBanner("Please enter a 6 to 8 digit numeric PIN.", true);
      return;
    }
    if (newPin !== confirmPin) {
      showBanner("PINs do not match.", true);
      return;
    }

    resetSubmitBtn.disabled = true;
    const prevLabel = resetSubmitBtn.textContent;
    resetSubmitBtn.textContent = "Saving...";

    try {
      const res = await fetch(`${apiBase}/api/admin/reset-password`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ token: resetToken, newPin }),
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        showBanner(data.error || "Reset link is invalid or expired. Please request a new one.", true);
        return;
      }
      resetToken = "";
      newPinInput.value = "";
      confirmPinInput.value = "";
      resetForm.classList.add("hidden");
      showBanner(data.message || "Your new PIN has been saved. You can sign in now.", false);
    } catch {
      showBanner(`Could not connect to ${targetOriginLabel}/api/admin/reset-password. Deploy stream-proxy (persistent Node host) and set authBaseUrl in pwa/config.js to save a new PIN.`, true);
    } finally {
      resetSubmitBtn.disabled = false;
      resetSubmitBtn.textContent = prevLabel;
    }
  });
})();
