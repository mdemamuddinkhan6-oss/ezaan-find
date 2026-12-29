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
  return {
    name: "Ayesha Khan",
    userId: "ayesha_01",
    mobile: "9876543210",
    email: "ayesha@example.com",
    lat: 0.0,
    lng: 0.0,
    accuracy: 0.0,
    updatedAt: ts,
    battery: 84,
    charging: false,
    online: true,
    lastSeen: ts,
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
    appVersion: "1.1",
    ...overrides,
  };
}

function deviceDoc(deviceId = DEV_1, overrides = {}) {
  const ts = pastTime(4000);
  return {
    deviceId,
    deviceName: "Google Pixel 8",
    model: "Pixel 8",
    manufacturer: "Google",
    batteryLevel: 82,
    isCharging: false,
    online: true,
    lastSeen: ts,
    latitude: 0.0,
    longitude: 0.0,
    locationUpdatedAt: ts,
    speedKmh: 0.0,
    bearing: 0.0,
    sharing: false,
    consent: false,
    deviceAdminGranted: false,
    alertConsent: true,
    ringConsent: true,
    appVersion: "1.1",
    updatedAt: ts,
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

test("userIds lookup allows single-doc get without password, blocks list and hijacking", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    alice.collection("userIds").doc("ayesha_01").set({
      email: "ayesha@example.com",
      uid: ALICE_UID,
    })
  );
  await assertSucceeds(unauth.collection("userIds").doc("ayesha_01").get());
  await assertFails(unauth.collection("userIds").get());
  await assertFails(bob.collection("userIds").get());
  await assertFails(
    bob.collection("userIds").doc("bob_01").set({
      email: "bob@example.com",
      uid: BOB_UID,
      password: "secret",
    })
  );
});

test("users/{uid} owner isolation, privacy invariant, and banned password/wipe fields", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(userDoc()));
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());

  // Sharing coords while consent == false fails
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      sharing: true,
      consent: false,
      lat: 28.6139,
      lng: 77.209,
      updatedAt: pastTime(500),
    })
  );

  // Valid live update
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      consent: true,
      sharing: true,
      lat: 28.6139,
      lng: 77.209,
      accuracy: 10.0,
      battery: 75,
      charging: true,
      online: true,
      lastSeen: pastTime(400),
      updatedAt: pastTime(400),
    })
  );

  // Reject password field & wipeCommand on legacy user doc
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      password: "secret",
      updatedAt: pastTime(300),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      wipeCommand: "wipe",
      updatedAt: pastTime(300),
    })
  );
});

test("devices subcollection supports owner self-service incl. wipe and blocks cross-user access", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).set(deviceDoc(DEV_1))
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_2).set(deviceDoc(DEV_2))
  );

  // Owner lists own devices
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("devices").get());

  // Other user CANNOT read/list/write Alice's devices
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).get());
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({
      ringCommand: "ring",
      updatedAt: pastTime(500),
    })
  );

  // Owner sends self-service ring, alert, lock, wipe to own device
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({
      ringCommand: "ring",
      ringRequestedAt: pastTime(400),
      alertCommand: "alert",
      alertMessage: "Phone wapas de do",
      alertRequestedAt: pastTime(400),
      lockCommand: "lock",
      lockRequestedAt: pastTime(400),
      wipeCommand: "wipe",
      wipeRequestedAt: pastTime(400),
      updatedAt: pastTime(400),
    })
  );

  // Privacy invariant on device doc
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_2).update({
      consent: false,
      sharing: true,
      latitude: 28.61,
      longitude: 77.2,
      updatedAt: pastTime(300),
    })
  );

  // Reject password field in device doc
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_2).update({
      password: "nope",
      updatedAt: pastTime(300),
    })
  );
});

test("Only verified admin reads all users+devices and sends ring/alert/lock, NEVER wipe", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(
      userDoc({ consent: true, sharing: true, lat: 28.61, lng: 77.2 })
    );
    await db.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).set(
      deviceDoc(DEV_1, { consent: true, sharing: true, latitude: 28.61, longitude: 77.2 })
    );
  });

  // Unverified spoofed admin blocked
  const spoofAdmin = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofAdmin.collection("users").get());
  await assertFails(
    spoofAdmin.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).get()
  );

  // Verified admin reads all users & devices and writes ring/alert/lock
  const admin = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  await assertSucceeds(admin.collection("users").get());
  await assertSucceeds(admin.collection("users").doc(ALICE_UID).collection("devices").get());
  await assertSucceeds(admin.collectionGroup("devices").get());

  await assertSucceeds(
    admin.collection("users").doc(ALICE_UID).update({
      ringCommand: "ring",
      ringRequestedAt: pastTime(400),
      alertCommand: "alert",
      alertMessage: "Please call home",
      alertRequestedAt: pastTime(400),
      lockCommand: "lock",
      lockRequestedAt: pastTime(400),
      updatedAt: pastTime(400),
    })
  );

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

  // Admin cannot tamper with user's coordinates or consent
  await assertFails(
    admin.collection("users").doc(ALICE_UID).collection("devices").doc(DEV_1).update({
      consent: false,
      updatedAt: pastTime(300),
    })
  );
});
