# MakeMyTV — Companion PWA & iOS Auto-Redirector

This folder contains the zero-build-step Progressive Web App (`app.html`) and smart OS router (`index.html`).

## How Routing Works
- **iOS / iPadOS** → Automatically redirected to `/app.html?mode=pwa` (installable via Safari **Share → Add to Home Screen**, native HLS playback).
- **Android** → Opens the native MakeMyTV Android app (`com.aistudio.vibetv.kqxmrp`) via `intent://` / `makemytv://` and verified HTTPS App Links (`/.well-known/assetlinks.json`), with a fallback to the Play Store/APK link or the PWA.
- **Desktop** → Redirects directly to `/app.html?mode=pwa`.

## Deploy to Firebase Hosting
1. Export this project and authenticate Firebase CLI (`firebase login`).
2. Run:
   ```bash
   firebase deploy --only hosting --project gen-lang-client-0531953026
   ```
3. (Optional) When publishing a release AAB to Google Play, append your release/Play App Signing SHA-256 certificate fingerprint to `pwa/.well-known/assetlinks.json` and set `playStoreUrl` in `pwa/config.js`.
4. In the Android app's **Admin Studio → Promo** tab, set the **Smart App Link / iOS PWA URL** to your live HTTPS URL (e.g. `https://gen-lang-client-0531953026.web.app` or your custom domain) and save.
5. Customize the automatic iOS prompt banner text, delay, or dismiss cooldown in `pwa/config.js` (`iosBanner`). Open `/app.html?ios_preview=1` on any browser to preview it.
