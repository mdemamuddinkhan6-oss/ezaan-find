const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_uid_001";
const ADMIN_EMAIL = "mdemamuddinkhan6@gmail.com";
const ALICE_UID = "alice_uid_002";
const BOB_UID = "bob_uid_003";
const DEV_1 = "11111111-2222-3333-4444-555555555555";
const DEV_2 = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastTime = (offsetMs = 1000) => new Date(Date.now() - offsetMs);

function userDoc(overrides = {}) {
  const ts = pastTime(4000);
  const ms = Date.now() - 4000;
  return {
    name: "Ayesha Khan",
    userId: "ayesha_01",
    mobile: "9876543210",
    email: "ayesha@example.com",
    lat: 0.0,
    lng: 0.0,
    latitude: 0.0,
    longitude: 0.0,
    accuracy: 0.0,
    speed: 0.0,
    speedKmh: 0.0,
    bearing: 0.0,
    updatedAt: ts,
    updatedAtMs: ms,
    locationUpdatedAt: ts,
    locationUpdatedAtMs: ms,
    battery: 84,
    batteryLevel: 84,
    charging: false,
    isCharging: false,
    online: true,
    lastSeen: ts,
    lastSeenMs: ms,
    deviceModel: "Pixel 8",
    sharing: false,
    consent: false,
    ringStatus: "stopped",
    ringCommand: "none",
    alertCommand: "none",
    alertMessage: "",
    alertStatus: "idle",
    lockCommand: "none",
    lockStatus: "idle",
    deviceAdminGranted: false,
    alertConsent: true,
    ringConsent: true,
    appVersion: "1.2",
    ...overrides,
  };
}

function deviceDoc(deviceId = DEV_1, overrides = {}) {
  const ts = pastTime(4000);
  const ms = Date.now() - 4000;
  return {
    deviceId,
    deviceName: "Google Pixel 8",
    model: "Pixel 8",
    manufacturer: "Google",
    battery: 82,
    batteryLevel: 82,
    charging: false,
    isCharging: false,
    online: true,
    lastSeen: ts,
    lastSeenMs: ms,
    lat: 0.0,
    lng: 0.0,
    latitude: 0.0,
    longitude: 0.0,
    accuracy: 0.0,
    locationUpdatedAt: ts,
    locationUpdatedAtMs: ms,
    speed: 0.0,
    speedKmh: 0.0,
    bearing: 0.0,
    sharing: false,
    consent: false,
    deviceAdminGranted: false,
    alertConsent: true,
    ringConsent: true,
    appVersion: "1.2",
    updatedAt: ts,
    updatedAtMs: ms,
    ringCommand: "none",
    ringStatus: "stopped",
    ringStatusReason: "",
    alertCommand: "none",
    alertMessage: "",
    alertStatus: "idle",
    alertStatusReason: "",
    lockCommand: "none",
    lockStatus: "idle",
    lockStatusReason: "",
    wipeCommand: "none",
    wipeStatus: "idle",
    wipeStatusReason: "",
    ...overrides,
  };
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("userIds lookup allows single-doc get without password, blocks list and hijacking", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    alice.collection("userIds").doc("ayesha_01").set({ email: "ayesha@example.com", uid: ALICE_UID })
  );
  await assertSucceeds(unauth.collection("userIds").doc("ayesha_01").get());
  await assertFails(unauth.collection("userIds").get());
  await assertFails(bob.collection("userIds").get());
  await assertFails(
    bob.collection("userIds").doc("bob_01").set({ email: "bob@example.com", uid: BOB_UID, password: "secret" })
  );
});

test("users/{uid} supports unified telemetry fields, enforces privacy invariant, bans password/wipe", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(userDoc()));
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());

  // Sharing coords while consent == false fails
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      sharing: true, consent: false, lat: 28.6139, lng: 77.209, latitude: 28.6139, longitude: 77.209, updatedAt: pastTime(500),
    })
  );

  // Unified live telemetry update succeeds
  const nowMs = Date.now() - 400;
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      consent: true,
      sharing: true,
      lat: 28.6139,
      lng: 77.209,
      latitude: 28.6139,
      longitude: 77.209,
      accuracy: 8.5,
      speed: 3.2,
      speedKmh: 11.52,
      bearing: 145.0,
      battery: 75,
      batteryLevel: 75,
      charging: true,
      isCharging: true,
      online: true,
      lastSeen: pastTime(400),
      lastSeenMs: nowMs,
      locationUpdatedAt: pastTime(400),
      locationUpdatedAtMs: nowMs,
      updatedAt: pastTime(400),
      updatedAtMs: nowMs,
    })
  );

  // Pause clears coords and marks online=false
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      sharing: false,
      online: false,
      lat: 0.0,
      lng: 0.0,
      latitude: 0.0,
      longitude: 0.0,
      lastSeen: pastTime(300),
      lastSeenMs: Date.now() - 300,
      updatedAt: pastTime(300),
      updatedAtMs: Date.now() - 300,
    })
  );

  await assertFails(alice.collection("users").doc(ALICE_UID).update({ password: "secret", updatedAt: pastTime(200) }));
  await assertFails(alice.collection("users").doc(ALICE_UID).update({ wipeCommand: "wipe", updatedAt: pastTime(200) }));
});

test("devices subcollection supports unified fields, owner self-service incl. wipe, blocks cross-user", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).set(deviceDoc(DEV_1)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_2).set(deviceDoc(DEV_2)));
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("devices").get());

  await assertFails(bob.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({ ringCommand: "ring", updatedAt: pastTime(500) })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({
      consent: true,
      sharing: true,
      lat: 28.6139,
      lng: 77.209,
      latitude: 28.6139,
      longitude: 77.209,
      accuracy: 6.0,
      speed: 2.0,
      speedKmh: 7.2,
      battery: 79,
      batteryLevel: 79,
      charging: false,
      isCharging: false,
      wipeCommand: "wipe",
      wipeRequestedAt: pastTime(400),
      updatedAt: pastTime(400),
      updatedAtMs: Date.now() - 400,
    })
  );
});

test("Only verified admin mdemamuddinkhan6@gmail.com reads all users+devices and sends ring/alert/lock, NEVER wipe", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(
      userDoc({ consent: true, sharing: true, lat: 28.61, lng: 77.2, latitude: 28.61, longitude: 77.2 })
    );
    await db.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).set(
      deviceDoc(DEV_1, { consent: true, sharing: true, lat: 28.61, lng: 77.2, latitude: 28.61, longitude: 77.2 })
    );
  });

  const spoofAdmin = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: false }).firestore();
  await assertFails(spoofAdmin.collection("users").get());
  await assertFails(spoofAdmin.collectionGroup("devices").get());

  const admin = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(admin.collection("users").get());
  await assertSucceeds(admin.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertSucceeds(admin.collectionGroup("devices").get());

  await assertSucceeds(
    admin.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({
      ringCommand: "ring",
      ringRequestedAt: pastTime(350),
      alertCommand: "alert",
      alertMessage: "Ghar aa jao",
      alertRequestedAt: pastTime(350),
      lockCommand: "lock",
      lockRequestedAt: pastTime(350),
      updatedAt: pastTime(350),
      updatedAtMs: Date.now() - 350,
    })
  );

  // Admin MUST NEVER be allowed to send wipeCommand
  await assertFails(
    admin.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({
      wipeCommand: "wipe",
      wipeRequestedAt: pastTime(300),
      updatedAt: pastTime(300),
    })
  );
});
