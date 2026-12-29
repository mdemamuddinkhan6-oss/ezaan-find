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

  // Owner creates handle mapping (no password)
  await assertSucceeds(
    alice.collection("userIds").doc("ayesha_01").set({
      email: "ayesha@example.com",
      uid: ALICE_UID,
    })
  );

  // Unauthenticated login lookup by exact handle succeeds
  await assertSucceeds(unauth.collection("userIds").doc("ayesha_01").get());
  // Listing all handles is denied
  await assertFails(unauth.collection("userIds").get());
  await assertFails(bob.collection("userIds").get());

  // Reject storing a password field in userIds
  await assertFails(
    bob.collection("userIds").doc("bob_01").set({
      email: "bob@example.com",
      uid: BOB_UID,
      password: "secret",
    })
  );

  // Reject hijacking or mutating an existing handle
  await assertFails(
    bob.collection("userIds").doc("ayesha_01").set({
      email: "evil@example.com",
      uid: BOB_UID,
    })
  );
});

test("users/{uid} owner isolation and privacy invariant when consent/sharing off", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(userDoc()));

  // Cross-user read & list denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(alice.collection("users").get());

  // Sharing coords while consent == false MUST fail
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      sharing: true,
      consent: false,
      lat: 28.6139,
      lng: 77.2090,
      updatedAt: pastTime(500),
    })
  );

  // Sharing coords with consent == true and sharing == true succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      consent: true,
      sharing: true,
      lat: 28.6139,
      lng: 77.2090,
      accuracy: 12.0,
      battery: 79,
      charging: true,
      online: true,
      lastSeen: pastTime(500),
      updatedAt: pastTime(500),
    })
  );

  // Owner cannot trigger remote ringCommand == 'ring' on own doc
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      ringCommand: "ring",
      updatedAt: pastTime(300),
    })
  );

  // Reject storing plaintext password on users doc
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      password: "plaintextpassword",
      updatedAt: pastTime(300),
    })
  );
});

test("Only verified admin email reads all users and updates ringCommand", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).set(
      userDoc({ consent: true, sharing: true, lat: 28.61, lng: 77.2 })
    );
  });

  // Unverified spoofed admin token MUST be rejected
  const spoofAdmin = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(spoofAdmin.collection("users").get());
  await assertFails(
    spoofAdmin.collection("users").doc(ALICE_UID).update({
      ringCommand: "ring",
      updatedAt: pastTime(500),
    })
  );

  // Verified admin succeeds on list, get, and ringCommand update
  const admin = testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
  await assertSucceeds(admin.collection("users").get());
  await assertSucceeds(admin.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    admin.collection("users").doc(ALICE_UID).update({
      ringCommand: "ring",
      updatedAt: pastTime(400),
    })
  );

  // Admin cannot overwrite user's consent, battery, or coordinates
  await assertFails(
    admin.collection("users").doc(ALICE_UID).update({
      name: "Tampered",
      updatedAt: pastTime(300),
    })
  );

  // Owner acknowledges active ring and sets ringStatus = stopped + ringCommand = stop
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      ringStatus: "ringing",
      updatedAt: pastTime(250),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      ringCommand: "stop",
      ringStatus: "stopped",
      updatedAt: pastTime(200),
    })
  );
});
