import { initializeApp } from "https://www.gstatic.com/firebasejs/11.0.2/firebase-app.js";
import {
  GoogleAuthProvider,
  browserLocalPersistence,
  getAuth,
  onAuthStateChanged,
  setPersistence,
  signInWithPopup,
  signOut,
} from "https://www.gstatic.com/firebasejs/11.0.2/firebase-auth.js";

const cfg = window.MAKEMYTV_CONFIG || {};
const allowedEmails = Array.isArray(cfg.allowedAdminEmails) && cfg.allowedAdminEmails.length > 0
  ? cfg.allowedAdminEmails.map((e) => String(e || "").trim().toLowerCase()).filter(Boolean)
  : ["delhi.stepbrand@gmail.com", "ayesha.stepbrand@gmail.com"];
const allowedSet = new Set(allowedEmails);

const authorizedEmailsEl = document.getElementById("authorized-admin-emails");
const errorBannerEl = document.getElementById("admin-error-banner");
const googleBtn = document.getElementById("google-admin-btn");
const googleBtnLabel = document.getElementById("google-admin-btn-label");

if (authorizedEmailsEl) {
  authorizedEmailsEl.textContent = allowedEmails.join(" • ");
}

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

function isAuthorizedUser(user) {
  if (!user || !user.email || user.emailVerified !== true) return false;
  return allowedSet.has(String(user.email).trim().toLowerCase());
}

const reason = new URLSearchParams(window.location.search || "").get("reason");
if (reason === "unauthorized") {
  showError(`Access restricted to authorized Admin Gmail accounts (${allowedEmails.join(", ")}).`);
} else if (reason === "expired") {
  showError("Please sign in with your authorized Admin Gmail account to continue.");
}

const firebaseConfig = {
  apiKey: cfg.firebaseApiKey || "",
  authDomain: cfg.firebaseAuthDomain || `${cfg.firebaseProjectId || "gen-lang-client-0531953026"}.firebaseapp.com`,
  projectId: cfg.firebaseProjectId || "gen-lang-client-0531953026",
};

if (!firebaseConfig.apiKey) {
  showError("Google Sign-In is missing Firebase configuration in config.js.");
  if (googleBtn) googleBtn.disabled = true;
} else {
  const app = initializeApp(firebaseConfig);
  const auth = getAuth(app);
  const provider = new GoogleAuthProvider();
  provider.setCustomParameters({ prompt: "select_account" });

  setPersistence(auth, browserLocalPersistence).catch(() => {});

  let signingIn = false;

  onAuthStateChanged(auth, async (user) => {
    if (!user || signingIn) return;
    if (isAuthorizedUser(user)) {
      window.location.replace("/admin/dashboard/");
    } else {
      await signOut(auth).catch(() => {});
      showError(`Access denied for ${user.email || "this account"}. Only authorized Admin Gmail accounts are allowed.`);
    }
  });

  if (googleBtn) {
    googleBtn.addEventListener("click", async () => {
      clearError();
      signingIn = true;
      googleBtn.disabled = true;
      if (googleBtnLabel) googleBtnLabel.textContent = "Opening Google…";
      try {
        const result = await signInWithPopup(auth, provider);
        const user = result.user;
        if (!isAuthorizedUser(user)) {
          await signOut(auth).catch(() => {});
          showError(`Access denied for ${user?.email || "this account"}. Please sign in with ${allowedEmails.join(" or ")}.`);
          return;
        }
        window.location.replace("/admin/dashboard/");
      } catch (err) {
        const code = err && err.code ? String(err.code) : "";
        if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
          showError("Google sign-in popup was closed. Please try again.");
        } else if (code === "auth/popup-blocked") {
          showError("Popup was blocked by your browser. Please allow popups for this site and click Continue with Google again.");
        } else if (code === "auth/unauthorized-domain") {
          showError(`Add "${window.location.hostname}" to Firebase Console → Authentication → Settings → Authorized domains to enable direct Gmail sign-in here.`);
        } else if (code === "auth/operation-not-allowed") {
          showError("Enable the Google sign-in provider in Firebase Console → Authentication → Sign-in method.");
        } else {
          showError("Could not complete Google Sign-In. Please check your connection and try again.");
        }
      } finally {
        signingIn = false;
        googleBtn.disabled = false;
        if (googleBtnLabel) googleBtnLabel.textContent = "Continue with Google";
      }
    });
  }
}
