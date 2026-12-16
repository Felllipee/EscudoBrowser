const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_google_uid";
const BOB_UID = "bob_google_uid";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validUserSyncPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    displayName: "Alice",
    adBlockEnabled: true,
    cosmeticFilterEnabled: true,
    popupBlockEnabled: true,
    blockCookiesAndAntiAdblock: true,
    desktopMode: false,
    autoHideToolbar: true,
    smartCacheEnabled: true,
    narrationSpeechRate: 1.25,
    autoScrollWithNarration: true,
    syncTabsEnabled: true,
    syncBookmarksEnabled: true,
    syncHistoryEnabled: true,
    syncSettingsEnabled: true,
    totalAdsBlockedAllTime: 42,
    whitelistedDomains: ["trusted.com"],
    customBlockedDomains: ["ads.exemplo.com"],
    zappedRules: ["exemplo.com|.popup-banner"],
    recentUrls: ["https://m.youtube.com"],
    syncedTabs: ["NexusToons|https://nexustoons.com"],
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validBookmarkPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    title: "YouTube",
    url: "https://m.youtube.com",
    sortOrder: 0,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write user profiles or bookmarks", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validUserSyncPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("bookmarks")
      .doc("bm_1")
      .set(validBookmarkPayload(ALICE_UID))
  );
});

test("Owner can create, read, and partially update user sync profile while preserving immutables", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const userRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(userRef.set(validUserSyncPayload(ALICE_UID)));
  await assertSucceeds(userRef.get());

  // Listing /users is always denied
  await assertFails(aliceDb.collection("users").get());

  // Partial update of mutable settings succeeds
  await assertSucceeds(
    userRef.update({
      adBlockEnabled: false,
      totalAdsBlockedAllTime: 99,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Tampering immutable createdAt or userId fails
  await assertFails(
    userRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    userRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Future timestamp fails
  await assertFails(
    userRef.update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Unexpected fields / negative counters fail
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        totalAdsBlockedAllTime: -5,
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .update({
        adminRole: true,
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create, list, update, and delete bookmarks (without @DocumentId id key)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bookmarksCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("bookmarks");

  // Listing empty subcollection succeeds
  await assertSucceeds(bookmarksCol.orderBy("sortOrder").get());

  // Create bookmark without `id` key succeeds
  await assertSucceeds(
    bookmarksCol.doc("yt_hash").set(validBookmarkPayload(ALICE_UID))
  );

  // Including `id` key (conflicts with @DocumentId) must be rejected by rules
  await assertFails(
    bookmarksCol.doc("yt_hash_2").set({
      id: "yt_hash_2",
      ...validBookmarkPayload(ALICE_UID),
    })
  );

  // Partial update succeeds
  await assertSucceeds(
    bookmarksCol.doc("yt_hash").update({
      title: "YouTube Ad-Free",
      sortOrder: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid empty title or negative sortOrder fails
  await assertFails(
    bookmarksCol.doc("yt_hash").update({
      title: "",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    bookmarksCol.doc("yt_hash").update({
      sortOrder: -1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Delete succeeds
  await assertSucceeds(bookmarksCol.doc("yt_hash").delete());
});

test("Cross-user access to another user's sync profile or bookmarks is strictly denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(validUserSyncPayload(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("bookmarks")
      .doc("bob_bm")
      .set(validBookmarkPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .update({ adBlockEnabled: false, updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("bookmarks")
      .get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("bookmarks")
      .doc("bob_bm")
      .delete()
  );
});
