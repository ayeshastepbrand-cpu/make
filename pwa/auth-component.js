(function () {
  "use strict";

  const EMAIL_RE =
    /^[^\s@<>()[\]\\,;:"]{1,64}@[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/;
  const MIN_PASSWORD_LEN = 6;
  const MAX_PASSWORD_LEN = 8;
  const NUMERIC_PIN_RE = /^\d{6,8}$/;

  const cfg = window.MAKEMYTV_CONFIG || {};
  const authBaseUrl = typeof cfg.authBaseUrl === "string"
    ? cfg.authBaseUrl.trim().replace(/\/+$/, "")
    : "";

  // Session token is held strictly in JS memory — never stored in localStorage or sessionStorage.
  const authState = {
    mode: "signin",
    user: null,
    sessionToken: null,
    csrfToken: null,
    busy: false,
    retryUntilMs: 0,
    countdownTimer: null,
  };

  function el(id) {
    return document.getElementById(id);
  }

  function isSafeAuthBaseUrl(url) {
    if (!url) return false;
    try {
      const parsed = new URL(url, window.location.origin);
      return parsed.protocol === "https:" || parsed.protocol === "http:";
    } catch {
      return false;
    }
  }

  function endpoint(path) {
    return authBaseUrl ? `${authBaseUrl}${path}` : path;
  }

  function evaluatePassword(password) {
    const val = typeof password === "string" ? password : "";
    const lengthDigits = NUMERIC_PIN_RE.test(val);
    const score = !lengthDigits ? 0 : val.length === MAX_PASSWORD_LEN ? 4 : val.length === 7 ? 3 : 2;
    return { checks: { lengthDigits }, score, valid: lengthDigits };
  }

  async function fetchCsrfToken(forceRefresh) {
    if (authState.csrfToken && !forceRefresh) {
      return authState.csrfToken;
    }
    const res = await fetch(endpoint("/api/auth/csrf"), {
      method: "GET",
      credentials: "include",
      headers: { Accept: "application/json" },
    });
    if (!res.ok) {
      const data = await res.json().catch(() => ({}));
      const err = new Error(data.error || "Could not obtain a security token.");
      err.status = res.status;
      throw err;
    }
    const data = await res.json();
    authState.csrfToken = typeof data.csrfToken === "string" ? data.csrfToken : null;
    if (!authState.csrfToken) {
      throw new Error("Server returned an invalid CSRF token.");
    }
    return authState.csrfToken;
  }

  async function postAuthJson(path, body, allowCsrfRetry) {
    const csrfToken = await fetchCsrfToken(false);
    const headers = {
      "Content-Type": "application/json",
      Accept: "application/json",
      "X-CSRF-Token": csrfToken,
    };
    if (authState.sessionToken) {
      headers.Authorization = `Bearer ${authState.sessionToken}`;
    }
    const res = await fetch(endpoint(path), {
      method: "POST",
      credentials: "include",
      headers,
      body: JSON.stringify(body),
    });
    const data = await res.json().catch(() => ({}));
    if (
      res.status === 403 &&
      allowCsrfRetry &&
      (data.code === "CSRF_MISSING" || data.code === "CSRF_INVALID" || data.code === "CSRF_MISMATCH")
    ) {
      authState.csrfToken = null;
      await fetchCsrfToken(true);
      return postAuthJson(path, body, false);
    }
    return { res, data };
  }

  function setError(message) {
    const box = el("auth-error-banner");
    if (!box) return;
    if (!message) {
      box.textContent = "";
      box.classList.add("hidden");
      return;
    }
    box.textContent = message;
    box.classList.remove("hidden");
  }

  function setFieldError(id, msg) {
    const node = el(id);
    if (!node) return;
    node.textContent = msg || "";
    node.classList.toggle("hidden", !msg);
  }

  function clearAllErrors() {
    setError("");
    setFieldError("auth-name-error", "");
    setFieldError("auth-email-error", "");
    setFieldError("auth-password-error", "");
    setFieldError("auth-confirm-error", "");
  }

  function renderStrengthMeter() {
    const meter = el("auth-strength-wrap");
    if (!meter) return;
    const isRegister = authState.mode === "register";
    meter.classList.toggle("hidden", !isRegister);
    if (!isRegister) return;

    const password = (el("auth-password-input")?.value) || "";
    const result = evaluatePassword(password);

    const bars = meter.querySelectorAll(".auth-strength-bar");
    const labels = ["Weak", "Weak", "Fair", "Good", "Strong"];
    const classes = ["lvl-0", "lvl-1", "lvl-2", "lvl-3", "lvl-4"];
    bars.forEach((bar, idx) => {
      bar.className = "auth-strength-bar";
      if (password.length > 0 && idx < result.score) {
        bar.classList.add(classes[result.score]);
      }
    });
    const labelNode = el("auth-strength-label");
    if (labelNode) {
      labelNode.textContent = password.length === 0 ? "PIN strength" : labels[result.score];
    }

    const rules = [
      ["auth-rule-digits", result.checks.lengthDigits],
    ];
    for (const [id, ok] of rules) {
      const item = el(id);
      if (item) {
        item.classList.toggle("met", ok);
      }
    }
  }

  function updateAccountTrigger() {
    const btn = el("account-btn");
    if (!btn) return;
    if (authState.user) {
      const initial = (authState.user.displayName || authState.user.email || "U").trim().charAt(0).toUpperCase();
      btn.textContent = initial;
      btn.classList.add("account-signed-in");
      btn.setAttribute("aria-label", `Account: ${authState.user.displayName || authState.user.email}`);
    } else {
      btn.textContent = "Sign In";
      btn.classList.remove("account-signed-in");
      btn.setAttribute("aria-label", "Sign in or create account");
    }
  }

  function syncModalView() {
    const form = el("auth-form");
    const profileView = el("auth-profile-view");
    const title = el("auth-modal-title");
    const subtitle = el("auth-modal-subtitle");
    const configNotice = el("auth-config-notice");
    const submitBtn = el("auth-submit-btn");

    const configured = isSafeAuthBaseUrl(authBaseUrl);
    if (configNotice) {
      configNotice.classList.toggle("hidden", configured);
    }

    if (authState.user) {
      form?.classList.add("hidden");
      profileView?.classList.remove("hidden");
      if (title) title.textContent = "Your Account";
      if (subtitle) subtitle.textContent = "Signed in with an in-memory encrypted session.";
      const nameNode = el("auth-profile-name");
      const emailNode = el("auth-profile-email");
      if (nameNode) nameNode.textContent = authState.user.displayName || "Viewer";
      if (emailNode) emailNode.textContent = authState.user.email || "";
      updateAccountTrigger();
      return;
    }

    form?.classList.remove("hidden");
    profileView?.classList.add("hidden");

    const isRegister = authState.mode === "register";
    el("auth-tab-signin")?.classList.toggle("active", !isRegister);
    el("auth-tab-signin")?.setAttribute("aria-selected", String(!isRegister));
    el("auth-tab-register")?.classList.toggle("active", isRegister);
    el("auth-tab-register")?.setAttribute("aria-selected", String(isRegister));

    el("auth-name-group")?.classList.toggle("hidden", !isRegister);
    el("auth-confirm-group")?.classList.toggle("hidden", !isRegister);

    const pwInput = el("auth-password-input");
    if (pwInput) {
      pwInput.setAttribute("autocomplete", isRegister ? "new-password" : "current-password");
    }

    if (title) title.textContent = isRegister ? "Create Account" : "Sign In";
    if (subtitle) {
      subtitle.textContent = isRegister
        ? "Choose a 6–8 digit PIN. Protected with scrypt hashing, CSRF tokens, and rate limiting."
        : "Sign in securely using your email and 6–8 digit PIN.";
    }
    if (submitBtn) {
      const remaining = Math.max(0, Math.ceil((authState.retryUntilMs - Date.now()) / 1000));
      submitBtn.disabled = authState.busy || !configured || remaining > 0;
      if (authState.busy) {
        submitBtn.textContent = isRegister ? "Creating Account…" : "Signing In…";
      } else if (remaining > 0) {
        submitBtn.textContent = `Try again in ${remaining}s`;
      } else {
        submitBtn.textContent = isRegister ? "Create Account" : "Sign In";
      }
    }

    renderStrengthMeter();
    updateAccountTrigger();
  }

  function startRateLimitCountdown(seconds) {
    if (authState.countdownTimer) {
      clearInterval(authState.countdownTimer);
      authState.countdownTimer = null;
    }
    authState.retryUntilMs = Date.now() + Math.max(1, seconds) * 1000;
    syncModalView();
    authState.countdownTimer = setInterval(() => {
      if (Date.now() >= authState.retryUntilMs) {
        clearInterval(authState.countdownTimer);
        authState.countdownTimer = null;
        authState.retryUntilMs = 0;
      }
      syncModalView();
    }, 1000);
  }

  function validateFormClientSide() {
    clearAllErrors();
    const isRegister = authState.mode === "register";
    const displayName = (el("auth-name-input")?.value || "").trim();
    const email = (el("auth-email-input")?.value || "").trim().toLowerCase();
    const password = el("auth-password-input")?.value || "";
    const confirmPassword = el("auth-confirm-input")?.value || "";

    let ok = true;
    if (isRegister && (displayName.length < 2 || displayName.length > 80)) {
      setFieldError("auth-name-error", "Enter a name between 2 and 80 characters.");
      ok = false;
    }
    if (!email || email.length > 160 || !EMAIL_RE.test(email)) {
      setFieldError("auth-email-error", "Enter a valid email address.");
      ok = false;
    }
    if (isRegister) {
      const check = evaluatePassword(password);
      if (!check.valid) {
        setFieldError("auth-password-error", "Enter any 6–8 digit numeric PIN (0–9).");
        ok = false;
      }
      if (password !== confirmPassword) {
        setFieldError("auth-confirm-error", "PINs do not match.");
        ok = false;
      }
    } else if (!NUMERIC_PIN_RE.test(password)) {
      setFieldError("auth-password-error", "Enter your 6–8 digit numeric PIN.");
      ok = false;
    }
    return ok ? { displayName, email, password } : null;
  }

  function applyServerFieldErrors(fieldErrors) {
    if (!fieldErrors || typeof fieldErrors !== "object") return;
    if (fieldErrors.displayName) setFieldError("auth-name-error", fieldErrors.displayName);
    if (fieldErrors.email) setFieldError("auth-email-error", fieldErrors.email);
    if (fieldErrors.password) setFieldError("auth-password-error", fieldErrors.password);
  }

  async function handleSubmit(ev) {
    ev.preventDefault();
    if (authState.busy || !isSafeAuthBaseUrl(authBaseUrl)) return;
    const values = validateFormClientSide();
    if (!values) return;

    authState.busy = true;
    syncModalView();
    try {
      const isRegister = authState.mode === "register";
      const payload = isRegister
        ? { displayName: values.displayName, email: values.email, password: values.password }
        : { email: values.email, password: values.password };
      const { res, data } = await postAuthJson(
        isRegister ? "/api/auth/register" : "/api/auth/login",
        payload,
        true
      );
      if (!res.ok) {
        if (res.status === 429) {
          const retryHeader = Number.parseInt(res.headers.get("Retry-After") || "60", 10);
          startRateLimitCountdown(Number.isFinite(retryHeader) ? retryHeader : 60);
        }
        applyServerFieldErrors(data.fieldErrors);
        setError(data.error || "Authentication failed. Please try again.");
        return;
      }
      authState.sessionToken = typeof data.token === "string" ? data.token : null;
      authState.user = data.user || null;
      const pwInput = el("auth-password-input");
      const cfInput = el("auth-confirm-input");
      if (pwInput) pwInput.value = "";
      if (cfInput) cfInput.value = "";
      clearAllErrors();
      syncModalView();
      window.dispatchEvent(new CustomEvent("makemytv:auth-changed", { detail: { user: authState.user } }));
    } catch (err) {
      setError(err && err.message ? err.message : "Could not reach the authentication server.");
    } finally {
      authState.busy = false;
      syncModalView();
    }
  }

  async function handleLogout() {
    if (authState.busy) return;
    authState.busy = true;
    try {
      if (isSafeAuthBaseUrl(authBaseUrl)) {
        await postAuthJson("/api/auth/logout", {}, true).catch(() => {});
      }
    } finally {
      authState.sessionToken = null;
      authState.user = null;
      authState.csrfToken = null;
      authState.busy = false;
      clearAllErrors();
      syncModalView();
      window.dispatchEvent(new CustomEvent("makemytv:auth-changed", { detail: { user: null } }));
    }
  }

  function openModal(mode) {
    if (mode === "signin" || mode === "register") {
      authState.mode = mode;
    }
    clearAllErrors();
    syncModalView();
    el("auth-modal")?.classList.remove("hidden");
    if (!authState.user && isSafeAuthBaseUrl(authBaseUrl)) {
      fetchCsrfToken(false).catch(() => {});
    }
  }

  function closeModal() {
    el("auth-modal")?.classList.add("hidden");
  }

  function wireToggle(btnId, inputId) {
    const btn = el(btnId);
    const input = el(inputId);
    if (!btn || !input) return;
    btn.addEventListener("click", () => {
      const showing = input.type === "text";
      input.type = showing ? "password" : "text";
      btn.textContent = showing ? "Show" : "Hide";
      btn.setAttribute("aria-pressed", String(!showing));
    });
  }

  function init() {
    el("account-btn")?.addEventListener("click", () => openModal());
    el("auth-modal-close")?.addEventListener("click", closeModal);
    el("auth-modal")?.addEventListener("click", (ev) => {
      if (ev.target === el("auth-modal")) closeModal();
    });
    el("auth-tab-signin")?.addEventListener("click", () => {
      authState.mode = "signin";
      clearAllErrors();
      syncModalView();
    });
    el("auth-tab-register")?.addEventListener("click", () => {
      authState.mode = "register";
      clearAllErrors();
      syncModalView();
    });
    el("auth-form")?.addEventListener("submit", handleSubmit);
    el("auth-logout-btn")?.addEventListener("click", handleLogout);
    el("auth-password-input")?.addEventListener("input", (ev) => {
      ev.target.value = ev.target.value.replace(/\D/g, "").slice(0, MAX_PASSWORD_LEN);
      renderStrengthMeter();
    });
    el("auth-confirm-input")?.addEventListener("input", (ev) => {
      ev.target.value = ev.target.value.replace(/\D/g, "").slice(0, MAX_PASSWORD_LEN);
    });
    wireToggle("auth-toggle-password", "auth-password-input");
    wireToggle("auth-toggle-confirm", "auth-confirm-input");

    syncModalView();
  }

  window.MakeMyTVAuth = {
    open: openModal,
    close: closeModal,
    getUser: () => authState.user,
    getAuthHeader: () => (authState.sessionToken ? `Bearer ${authState.sessionToken}` : null),
    logout: handleLogout,
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
