// MakeMyTV Cross-Platform Router & PWA Configuration
// Deploy the `pwa/` folder to Firebase Hosting or any static HTTPS host.
window.MAKEMYTV_CONFIG = {
  appName: "MakeMyTV",
  androidPackage: "com.aistudio.vibetv.kqxmrp",
  androidScheme: "makemytv",
  // Optional: fill after publishing your APK/AAB to Google Play or a direct HTTPS host.
  playStoreUrl: "",
  apkDownloadUrl: "",
  // Optional: register a Web App in Firebase Console (project: gen-lang-client-0531953026)
  // to enable live Firestore sync on top of the built-in catalog.
  firebaseProjectId: "gen-lang-client-0531953026",
  firestoreDatabaseId: "ai-studio-android-vibetv-20f9377d-cf1c-4052-b8e1-31a48d60f1ac",
  // Optional: HTTPS origin of your deployed stream-proxy backend for email/password authentication.
  // Example: "https://api.makemytv.app" (same-origin relative requests work when served behind Nginx).
  authBaseUrl: "https://makemytvapp.netlify.app",
  // Optional: HTTPS origin of your deployed stream-proxy backend for masked video streaming.
  // Leave blank to reuse authBaseUrl automatically when signed in.
  streamProxyEnabled: true,
  streamProxyBaseUrl: "",
  // Authorized Control Center administrator email & login route.
  // Credentials are never hardcoded here — sign in via Google OAuth on Android or set up a PIN via stream-proxy.
  adminEmail: "delhi.stepbrand@gmail.com",
  adminLoginPath: "/admin/login",
  // Custom install prompt banner shown automatically to iPhone & iPad browser visitors.
  // Tip: open /app.html?ios_preview=1 on any browser to preview this banner.
  iosBanner: {
    enabled: true,
    badge: "IPHONE & IPAD",
    title: "Get the MakeMyTV App",
    message: "Add to your Home Screen for fullscreen playback, faster launch & instant Live TV.",
    inAppMessage: "Open MakeMyTV in Safari to add it to your Home Screen for the full app experience.",
    ctaLabel: "How to Install",
    inAppCtaLabel: "View Steps",
    delayMs: 1200,
    dismissDays: 7
  }
};
