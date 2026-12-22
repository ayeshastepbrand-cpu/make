// MakeMyTV Cross-Platform Router & PWA Configuration
// Deploy the `pwa/` folder to Firebase Hosting or any static HTTPS host.
window.MAKEMYTV_CONFIG = {
  appName: "MakeMyTV",
  androidPackage: "com.aistudio.vibetv.kqxmrp",
  androidScheme: "makemytv",
  // Optional: fill after publishing your APK/AAB to Google Play or a direct HTTPS host.
  playStoreUrl: "",
  apkDownloadUrl: "",
  // Public Firebase Web Auth identifiers (matches app/google-services.json; no private secret keys).
  firebaseProjectId: "gen-lang-client-0531953026",
  firebaseApiKey: "AIzaSyDC_wRT2pHUqjJiXaXUGoRW9FouxzUeU-s",
  firebaseAuthDomain: "gen-lang-client-0531953026.firebaseapp.com",
  googleWebClientId: "595110094131-54bvcdnoo4m2blseh5cplba0fem5apf8.apps.googleusercontent.com",
  firestoreDatabaseId: "ai-studio-android-vibetv-20f9377d-cf1c-4052-b8e1-31a48d60f1ac",
  // Leave blank to use same-origin relative /api/* routes (works on Netlify production & previews with zero CORS errors).
  authBaseUrl: "",
  // Optional: HTTPS origin of your deployed stream-proxy backend for masked video streaming.
  streamProxyEnabled: true,
  streamProxyBaseUrl: "",
  // Authorized Admin Gmail accounts allowed to open the Admin Dashboard via Direct Google Sign-In.
  adminEmail: "delhi.stepbrand@gmail.com",
  allowedAdminEmails: ["delhi.stepbrand@gmail.com", "ayesha.stepbrand@gmail.com"],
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
