const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_user_01";
const ADMIN_EMAIL = "delhi.stepbrand@gmail.com";
const AYESHA_UID = "admin_ayesha_02";
const AYESHA_EMAIL = "ayesha.stepbrand@gmail.com";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const past = (ms = 2000) => new Date(Date.now() - ms);
const future = (ms = 120000) => new Date(Date.now() + ms);

function adminDb(verified = true, uid = ADMIN_UID, email = ADMIN_EMAIL) {
  return testEnv
    .authenticatedContext(uid, {
      email,
      email_verified: verified,
    })
    .firestore();
}

function userDb(uid, email = `${uid}@example.com`) {
  return testEnv
    .authenticatedContext(uid, { email, email_verified: true })
    .firestore();
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

// --- 1. Unauthenticated denial ---
test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("media_items").where("published", "==", true).get());
  await assertFails(db.collection("ad_banners").where("active", "==", true).get());
  await assertFails(db.collection("app_config").doc("public").get());
  await assertFails(db.collection("users").doc(ALICE_UID).get());
  await assertFails(db.collection("users").doc(ALICE_UID).collection("watchlist").get());
  await assertFails(db.collection("ad_inquiries").where("userId", "==", ALICE_UID).get());
});

// --- 2. User profiles & PII isolation ---
test("User profile: owner CRUD works; cross-user, list, and ghost fields denied", async () => {
  const alice = userDb(ALICE_UID);
  const bob = userDb(BOB_UID);
  const t = past(5000);

  // Create valid profile (no @DocumentId `id`)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      sharePromptSeen: false,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Ghost field / privilege escalation denied
  await assertFails(
    bob.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      role: "admin",
      createdAt: t,
      updatedAt: t,
    })
  );

  // Future timestamp denied
  await assertFails(
    bob.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      createdAt: future(),
      updatedAt: future(),
    })
  );

  // Owner read & partial update succeed
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      sharePromptSeen: true,
      updatedAt: past(1000),
    })
  );

  // Immutable createdAt mutation denied
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      createdAt: past(500),
      updatedAt: past(500),
    })
  );

  // Cross-user read & listing users denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).delete());
});

// --- 3. Watchlist & History subcollections ---
test("Watchlist & history: strictly owner-scoped", async () => {
  const alice = userDb(ALICE_UID);
  const bob = userDb(BOB_UID);
  const t = past(4000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("watchlist").doc("m1").set({
      mediaId: "m1",
      title: "Sample Movie",
      mediaType: "MOVIE",
      streamUrl: "https://example.com/movie.mp4",
      category: "Action",
      createdAt: t,
    })
  );

  // Empty/non-empty list succeeds for owner, fails for Bob
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("watchlist").get());
  await assertSucceeds(bob.collection("users").doc(BOB_UID).collection("watchlist").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("watchlist").get());

  // Non-HTTP stream URL blocked
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("watchlist").doc("m2").set({
      mediaId: "m2",
      title: "Bad",
      mediaType: "MOVIE",
      streamUrl: "javascript:alert(1)",
      createdAt: t,
    })
  );

  // History create + partial update
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("history").doc("m1").set({
      mediaId: "m1",
      title: "Sample Movie",
      mediaType: "MOVIE",
      streamUrl: "https://example.com/movie.mp4",
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("history").doc("m1").update({
      title: "Sample Movie HD",
      updatedAt: past(1000),
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("history").doc("m1").get());
});

// --- 4. Admin isolation, auto-bootstrap role assignment & email spoofing ---
test("Admins collection: only verified bootstrap admins can self-register once; unverified & regular users rejected", async () => {
  const alice = userDb(ALICE_UID);
  const noEmail = testEnv.authenticatedContext("no_email_uid", {}).firestore();
  const spoofedAdmin = adminDb(false);
  const spoofedAyesha = adminDb(false, AYESHA_UID, AYESHA_EMAIL);
  const ayesha = adminDb(true, AYESHA_UID, "Ayesha.Stepbrand@gmail.com");
  const owner = adminDb(true, ADMIN_UID, ADMIN_EMAIL);
  const t = past(3000);

  const validAyeshaRecord = {
    email: AYESHA_EMAIL,
    role: "admin",
    assignedBy: "auto_bootstrap",
    createdAt: t,
  };

  // Regular user & token without email cannot create/list admin records
  await assertFails(alice.collection("admins").doc(ALICE_UID).set({
    email: `${ALICE_UID}@example.com`,
    role: "admin",
    assignedBy: "auto_bootstrap",
    createdAt: t,
  }));
  await assertFails(alice.collection("admins").get());
  await assertFails(noEmail.collection("admins").doc("no_email_uid").set(validAyeshaRecord));
  await assertFails(noEmail.collection("admins").get());

  // Unverified bootstrap admin emails cannot self-register or create media items
  await assertFails(spoofedAdmin.collection("admins").doc(ADMIN_UID).set({
    email: ADMIN_EMAIL,
    role: "admin",
    assignedBy: "auto_bootstrap",
    createdAt: t,
  }));
  await assertFails(spoofedAyesha.collection("admins").doc(AYESHA_UID).set(validAyeshaRecord));
  await assertFails(
    spoofedAdmin.collection("media_items").doc("vid_1").set({
      title: "Spoofed",
      mediaType: "MOVIE",
      category: "Drama",
      streamUrl: "https://example.com/a.mp4",
      featured: false,
      published: true,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertFails(
    spoofedAyesha.collection("media_items").doc("vid_2").set({
      title: "Spoofed Ayesha",
      mediaType: "MOVIE",
      category: "Drama",
      streamUrl: "https://example.com/b.mp4",
      featured: false,
      published: true,
      createdBy: AYESHA_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Bootstrap admin cannot register another UID, spoof email/role/assignedBy, or add ghost fields
  await assertFails(ayesha.collection("admins").doc(ALICE_UID).set(validAyeshaRecord));
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).set({ ...validAyeshaRecord, email: ADMIN_EMAIL }));
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).set({ ...validAyeshaRecord, role: "superadmin" }));
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).set({ ...validAyeshaRecord, assignedBy: "manual" }));
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).set({ ...validAyeshaRecord, extra: true }));
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).set({ ...validAyeshaRecord, createdAt: future() }));

  // Verified ayesha.stepbrand@gmail.com (case-insensitive) auto-registers own immutable admin record
  await assertSucceeds(ayesha.collection("admins").doc(AYESHA_UID).set(validAyeshaRecord));
  await assertSucceeds(ayesha.collection("admins").doc(AYESHA_UID).get());
  await assertSucceeds(owner.collection("admins").doc(AYESHA_UID).get());

  // Existing bootstrap owner retains self-registration
  await assertSucceeds(owner.collection("admins").doc(ADMIN_UID).set({
    email: ADMIN_EMAIL,
    role: "admin",
    assignedBy: "auto_bootstrap",
    createdAt: t,
  }));

  // Immutable: cannot update or delete own record; listing remains blocked; regular users cannot inspect
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).update({ role: "admin" }));
  await assertFails(ayesha.collection("admins").doc(AYESHA_UID).delete());
  await assertFails(ayesha.collection("admins").get());
  await assertFails(alice.collection("admins").doc(AYESHA_UID).get());

  // Verified Ayesha has full admin access across catalog, ads, inquiries, app config, and series
  await assertSucceeds(ayesha.collection("media_items").doc("ayesha_vid").set({
    title: "Ayesha Pick",
    mediaType: "MOVIE",
    category: "Drama",
    streamUrl: "https://example.com/ayesha.mp4",
    featured: true,
    published: false,
    createdBy: AYESHA_UID,
    createdAt: t,
    updatedAt: t,
  }));
  await assertSucceeds(ayesha.collection("media_items").get());
  await assertSucceeds(ayesha.collection("ad_banners").get());
  await assertSucceeds(ayesha.collection("ad_inquiries").get());
  await assertSucceeds(ayesha.collection("series").get());
  await assertSucceeds(ayesha.collection("app_config").doc("public").set({
    channelName: "MakeMyTV",
    shareMessage: "Watch now!",
    promoUrl: "https://makemytv.app",
    advertiseContact: ADMIN_EMAIL,
    updatedBy: AYESHA_UID,
    updatedAt: t,
  }));
});

// --- 5. Media items catalog & query alignment ---
test("Media items: verified admin CRUD; regular users only list published items", async () => {
  const admin = adminDb(true);
  const alice = userDb(ALICE_UID);
  const t = past(5000);

  // Non-admin cannot create
  await assertFails(
    alice.collection("media_items").doc("user_vid").set({
      title: "Unauthorized",
      mediaType: "MOVIE",
      category: "Action",
      streamUrl: "https://example.com/x.mp4",
      featured: false,
      published: true,
      createdBy: ALICE_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Admin creates published + draft items
  await assertSucceeds(
    admin.collection("media_items").doc("pub_1").set({
      title: "Big Buck Bunny",
      description: "Open-source animated short",
      mediaType: "MOVIE",
      category: "Animation",
      streamUrl: "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8",
      thumbnailUrl: "https://example.com/thumb.jpg",
      qualityLabel: "HD",
      featured: true,
      published: true,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    admin.collection("media_items").doc("draft_1").set({
      title: "Upcoming Channel",
      mediaType: "LIVE_TV",
      category: "News",
      streamUrl: "https://example.com/live.m3u8",
      featured: false,
      published: false,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Extra @DocumentId `id` field rejected
  await assertFails(
    admin.collection("media_items").doc("bad_id_field").set({
      id: "bad_id_field",
      title: "Bad",
      mediaType: "MOVIE",
      category: "Drama",
      streamUrl: "https://example.com/b.mp4",
      featured: false,
      published: true,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Regular user: filtered query succeeds; unfiltered query fails; draft get fails
  await assertSucceeds(alice.collection("media_items").where("published", "==", true).get());
  await assertFails(alice.collection("media_items").get());
  await assertFails(alice.collection("media_items").doc("draft_1").get());
  await assertSucceeds(alice.collection("media_items").doc("pub_1").get());

  // Admin: unfiltered list succeeds (sees drafts too) & partial update preserves createdAt
  await assertSucceeds(admin.collection("media_items").get());
  await assertSucceeds(
    admin.collection("media_items").doc("pub_1").update({
      title: "Big Buck Bunny (4K)",
      qualityLabel: "4K",
      updatedAt: past(1000),
    })
  );

  // Immutable createdBy change rejected
  await assertFails(
    admin.collection("media_items").doc("pub_1").update({
      createdBy: ALICE_UID,
      updatedAt: past(500),
    })
  );

  // Regular user cannot update or delete
  await assertFails(
    alice.collection("media_items").doc("pub_1").update({ title: "Hacked", updatedAt: past(500) })
  );
  await assertFails(alice.collection("media_items").doc("pub_1").delete());

  // Admin can delete
  await assertSucceeds(admin.collection("media_items").doc("draft_1").delete());
});

// --- 6. Ad banners & inquiries ---
test("Ad banners: admin managed; users only query active=true", async () => {
  const admin = adminDb(true);
  const alice = userDb(ALICE_UID);
  const t = past(4000);

  await assertFails(
    alice.collection("ad_banners").doc("ad1").set({
      title: "Spam",
      ctaLabel: "Buy",
      targetUrl: "https://example.com",
      placement: "HOME",
      active: true,
      priority: 10,
      createdBy: ALICE_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(
    admin.collection("ad_banners").doc("ad1").set({
      title: "Sponsor Spotlight",
      subtitle: "Reach thousands of viewers",
      ctaLabel: "Visit",
      targetUrl: "https://example.com/sponsor",
      placement: "HOME",
      active: true,
      priority: 10,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(alice.collection("ad_banners").where("active", "==", true).get());
  await assertFails(alice.collection("ad_banners").get());
  await assertSucceeds(admin.collection("ad_banners").get());
});

test("Ad inquiries: user creates NEW & sees own; admin sees all & updates status", async () => {
  const admin = adminDb(true);
  const alice = userDb(ALICE_UID);
  const bob = userDb(BOB_UID);
  const t = past(4000);

  // User cannot create with status REVIEWED
  await assertFails(
    alice.collection("ad_inquiries").doc("inq_bad").set({
      userId: ALICE_UID,
      brandName: "Acme",
      contactEmail: "ads@acme.com",
      message: "Promote our product",
      status: "REVIEWED",
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(
    alice.collection("ad_inquiries").doc("inq_1").set({
      userId: ALICE_UID,
      brandName: "Acme Studio",
      contactEmail: "ads@acme.com",
      message: "Looking for a Home screen banner slot.",
      budgetLabel: "INR 10,000",
      status: "NEW",
      createdAt: t,
      updatedAt: t,
    })
  );

  await assertSucceeds(alice.collection("ad_inquiries").where("userId", "==", ALICE_UID).get());
  await assertFails(bob.collection("ad_inquiries").doc("inq_1").get());
  await assertFails(bob.collection("ad_inquiries").get());
  await assertFails(
    alice.collection("ad_inquiries").doc("inq_1").update({ status: "REVIEWED", updatedAt: past(500) })
  );

  await assertSucceeds(admin.collection("ad_inquiries").get());
  await assertSucceeds(
    admin.collection("ad_inquiries").doc("inq_1").update({ status: "REVIEWED", updatedAt: past(500) })
  );
});

// --- 7. App config ---
test("App config: signed-in users read public doc; only admin writes", async () => {
  const admin = adminDb(true);
  const alice = userDb(ALICE_UID);
  const t = past(2000);

  await assertSucceeds(alice.collection("app_config").doc("public").get());
  await assertFails(alice.collection("app_config").get());
  await assertFails(
    alice.collection("app_config").doc("public").set({
      channelName: "Hacked",
      shareMessage: "Nope",
      promoUrl: "https://example.com",
      updatedBy: ALICE_UID,
      updatedAt: t,
    })
  );

  await assertSucceeds(
    admin.collection("app_config").doc("public").set({
      channelName: "MakeMyTV Official",
      shareMessage: "Watch live TV, short dramas, and movies on MakeMyTV!",
      promoUrl: "https://makemytv.app",
      advertiseContact: "delhi.stepbrand@gmail.com",
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );
  await assertSucceeds(alice.collection("app_config").doc("public").get());
  await assertFails(admin.collection("app_config").doc("public").delete());
});

test("Video ad config: signed-in users read; only verified admin writes validated Enable Ads and tags", async () => {
  const admin = adminDb(true);
  const unverifiedAdmin = adminDb(false);
  const alice = userDb(ALICE_UID);
  const t = past(2000);

  // Signed-in user can read video_ads doc, cannot list collection or write
  await assertSucceeds(alice.collection("app_config").doc("video_ads").get());
  await assertFails(alice.collection("app_config").get());
  await assertFails(
    alice.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      midRollIntervalSec: 300,
      updatedBy: ALICE_UID,
      updatedAt: t,
    })
  );

  // Unverified bootstrap admin cannot write
  await assertFails(
    unverifiedAdmin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      midRollIntervalSec: 300,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Invalid midRollIntervalSec (< 30 or > 7200) rejected
  await assertFails(
    admin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      midRollIntervalSec: 10,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );
  await assertFails(
    admin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      midRollIntervalSec: 9000,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Non-HTTP(S) ad tag URL rejected
  await assertFails(
    admin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      preRollTagUrl: "javascript:alert(1)",
      midRollIntervalSec: 300,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Ghost field rejected
  await assertFails(
    admin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      midRollIntervalSec: 300,
      secretFlag: true,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Future updatedAt rejected
  await assertFails(
    admin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      midRollIntervalSec: 300,
      updatedBy: ADMIN_UID,
      updatedAt: new Date(Date.now() + 60_000),
    })
  );

  // Valid admin create & toggle update (Yes -> No)
  await assertSucceeds(
    admin.collection("app_config").doc("video_ads").set({
      enabled: true,
      vpaidEnabled: true,
      livePreRollEnabled: true,
      vmapTagUrl: "https://pubads.g.doubleclick.net/gampad/ads?output=vmap&correlator=",
      preRollTagUrl: "https://pubads.g.doubleclick.net/gampad/ads?output=vast&correlator=",
      midRollIntervalSec: 300,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    admin.collection("app_config").doc("video_ads").set({
      enabled: false,
      vpaidEnabled: false,
      livePreRollEnabled: false,
      midRollIntervalSec: 600,
      updatedBy: ADMIN_UID,
      updatedAt: past(500),
    })
  );

  // Signed-in user can still read; unknown doc ID and delete denied
  await assertSucceeds(alice.collection("app_config").doc("video_ads").get());
  await assertFails(alice.collection("app_config").doc("other_doc").get());
  await assertFails(admin.collection("app_config").doc("video_ads").delete());
});

test("Stream proxy config: signed-in users read; only verified admin writes validated URL and toggle", async () => {
  const admin = adminDb(true);
  const unverifiedAdmin = adminDb(false);
  const alice = userDb(ALICE_UID);
  const t = past(2000);

  // Unauthenticated read denied
  await assertFails(testEnv.unauthenticatedContext().firestore().collection("app_config").doc("stream_proxy").get());

  // Signed-in user can read stream_proxy doc, cannot list collection or write
  await assertSucceeds(alice.collection("app_config").doc("stream_proxy").get());
  await assertFails(alice.collection("app_config").get());
  await assertFails(
    alice.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: "https://proxy.example.run.app",
      updatedBy: ALICE_UID,
      updatedAt: t,
    })
  );

  // Unverified bootstrap admin cannot write
  await assertFails(
    unverifiedAdmin.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: "https://proxy.example.run.app",
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Non-HTTP(S) URL rejected
  await assertFails(
    admin.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: "javascript:alert(1)",
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Oversized URL (> 500) rejected
  await assertFails(
    admin.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: `https://proxy.example.run.app/${"a".repeat(500)}`,
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Ghost field rejected
  await assertFails(
    admin.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: "https://proxy.example.run.app",
      secretKey: "nope",
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );

  // Future updatedAt rejected
  await assertFails(
    admin.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: "https://proxy.example.run.app",
      updatedBy: ADMIN_UID,
      updatedAt: future(),
    })
  );

  // Valid admin create (with URL) and update (disabled, null URL)
  await assertSucceeds(
    admin.collection("app_config").doc("stream_proxy").set({
      enabled: true,
      proxyBaseUrl: "https://makemytv-stream-proxy.run.app",
      updatedBy: ADMIN_UID,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    admin.collection("app_config").doc("stream_proxy").set({
      enabled: false,
      proxyBaseUrl: null,
      updatedBy: ADMIN_UID,
      updatedAt: past(500),
    })
  );

  // Delete denied
  await assertFails(admin.collection("app_config").doc("stream_proxy").delete());
});

// --- 8. User wallet, unlocks, likes & watch progress ---
test("User wallet: owner initializes at 50 coins; bounded updates; no delete or cross-user read", async () => {
  const alice = userDb(ALICE_UID);
  const bob = userDb(BOB_UID);
  const t = past(5000);

  // Cannot mint arbitrary coins on create
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("wallet").doc("main").set({
      coins: 5000,
      streak: 0,
      completedTasks: [],
      createdAt: t,
      updatedAt: t,
    })
  );

  // Valid initial wallet
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("wallet").doc("main").set({
      coins: 50,
      streak: 0,
      completedTasks: [],
      createdAt: t,
      updatedAt: t,
    })
  );

  // Valid daily check-in update (+10 coins, streak 1)
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("wallet").doc("main").update({
      coins: 60,
      streak: 1,
      lastCheckInDate: "2026-12-18",
      completedTasks: ["share:2026-12-18"],
      updatedAt: past(1000),
    })
  );

  // Reject huge coin jump (> 200)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("wallet").doc("main").update({
      coins: 999,
      updatedAt: past(500),
    })
  );

  // Reject streak jump (> +1)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("wallet").doc("main").update({
      streak: 7,
      updatedAt: past(500),
    })
  );

  // Reject delete & cross-user read
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("wallet").doc("main").delete());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("wallet").doc("main").get());
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("wallet").get());
});

test("Unlocked episodes, likes, progress & SERIES watchlist are owner-isolated", async () => {
  const alice = userDb(ALICE_UID);
  const bob = userDb(BOB_UID);
  const t = past(4000);

  // SERIES watchlist allowed
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("watchlist").doc("sample_series_1").set({
      mediaId: "sample_series_1",
      title: "Midnight Signal",
      mediaType: "SERIES",
      streamUrl: "https://makemytv.app",
      thumbnailUrl: "https://example.com/poster.jpg",
      category: "Thriller",
      createdAt: t,
    })
  );

  // Unlocked
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("unlocked").doc("ep_3").set({
      seriesId: "s_1",
      episodeId: "ep_3",
      method: "COINS",
      coinsSpent: 15,
      createdAt: t,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("unlocked").doc("ep_bad").set({
      seriesId: "s_1",
      episodeId: "ep_bad",
      method: "HACK",
      createdAt: t,
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("unlocked").get());

  // Likes
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("likes").doc("ep_1").set({
      seriesId: "s_1",
      episodeId: "ep_1",
      createdAt: t,
    })
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("likes").doc("ep_1").delete());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("likes").get());

  // Progress
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("progress").doc("s_1").set({
      seriesId: "s_1",
      seriesTitle: "Midnight Signal",
      episodeId: "ep_1",
      episodeNumber: 1,
      positionMs: 12000,
      durationMs: 90000,
      createdAt: t,
      updatedAt: t,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("progress").doc("s_1").update({
      episodeNumber: 2,
      episodeId: "ep_2",
      positionMs: 5000,
      updatedAt: past(1000),
    })
  );
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("progress").get());
});

// --- 9. Micro-drama series & episodes ---
test("Series & episodes: admin manages; viewers list only published", async () => {
  const admin = adminDb(true);
  const alice = userDb(ALICE_UID);
  const t = past(5000);

  const seriesPayload = {
    title: "Crimson Alley",
    genre: "Thriller",
    language: "Hindi",
    synopsis: "A journalist follows a late-night broadcast that predicts city events.",
    posterUrl: "https://example.com/crimson.jpg",
    rating: "4.8",
    viewsLabel: "1.2M",
    badge: "HOT",
    freeEpisodeCount: 2,
    episodeCost: 15,
    episodeCount: 1,
    featured: true,
    trending: true,
    published: true,
    createdBy: ADMIN_UID,
    createdAt: t,
    updatedAt: t,
  };

  // Non-admin cannot create series
  await assertFails(alice.collection("series").doc("s_1").set({ ...seriesPayload, createdBy: ALICE_UID }));

  // Admin creates published + draft series
  await assertSucceeds(admin.collection("series").doc("s_1").set(seriesPayload));
  await assertSucceeds(
    admin.collection("series").doc("s_draft").set({ ...seriesPayload, title: "Draft Show", published: false })
  );

  // Episode under missing parent fails
  await assertFails(
    admin.collection("series").doc("missing").collection("episodes").doc("ep_1").set({
      seriesId: "missing",
      episodeNumber: 1,
      title: "Pilot",
      streamUrl: "https://example.com/ep1.mp4",
      durationLabel: "1:30",
      published: true,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Valid episode
  await assertSucceeds(
    admin.collection("series").doc("s_1").collection("episodes").doc("ep_1").set({
      seriesId: "s_1",
      episodeNumber: 1,
      title: "The First Broadcast",
      streamUrl: "https://example.com/ep1.mp4",
      durationLabel: "1:45",
      published: true,
      createdBy: ADMIN_UID,
      createdAt: t,
      updatedAt: t,
    })
  );

  // Viewer lists published only; unfiltered list fails
  await assertSucceeds(alice.collection("series").where("published", "==", true).get());
  await assertFails(alice.collection("series").get());
  await assertSucceeds(alice.collection("series").doc("s_1").collection("episodes").where("published", "==", true).get());
  await assertFails(alice.collection("series").doc("s_1").collection("episodes").get());
  await assertSucceeds(admin.collection("series").get());
  await assertSucceeds(admin.collection("series").doc("s_1").collection("episodes").get());
});

