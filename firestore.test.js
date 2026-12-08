const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "alice_owner_123";
const HELPER_UID = "bob_helper_456";
const ATTACKER_UID = "eve_attacker_789";

const DEVICE_ID = "dev_alice_pixel_01";
const LOOKUP_KEY = "a".repeat(64);
const WRONG_LOOKUP_KEY = "b".repeat(64);

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validDevicePayload(nowDate) {
  return {
    ownerUid: OWNER_UID,
    deviceName: "Pixel 9 Pro",
    deviceModel: "Google Pixel 9 Pro",
    wakeWordLabel: "ياسين",
    voiceMode: "MALE",
    ringtoneId: "beacon_pulse",
    codeHint: "FVM-••••-••••-4Q6R",
    activeLookupKey: LOOKUP_KEY,
    lastProofKey: "",
    onlineStatus: "ONLINE",
    locationSharingEnabled: true,
    hasLocation: false,
    lastLat: 0.0,
    lastLng: 0.0,
    accuracyMeters: 0.0,
    remoteAlertCommand: "NONE",
    remoteAlertNonce: "",
    remoteAlertStatus: "IDLE",
    authorizedUids: [OWNER_UID],
    createdAt: nowDate,
    updatedAt: nowDate,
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

test("Unauthenticated users cannot read or write devices, recovery_links, or attempts", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("devices").doc(DEVICE_ID).get());
  await assertFails(unauthDb.collection("devices").doc(DEVICE_ID).set(validDevicePayload(now)));
  await assertFails(unauthDb.collection("recovery_links").doc(LOOKUP_KEY).get());
  await assertFails(unauthDb.collection("users").doc(OWNER_UID).collection("recovery_attempts").get());
});

test("Owner can register device, create recovery link, update GPS, and query owned devices", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    ownerDb.collection("devices").doc(DEVICE_ID).set(validDevicePayload(now))
  );

  await assertSucceeds(
    ownerDb.collection("recovery_links").doc(LOOKUP_KEY).set({
      ownerUid: OWNER_UID,
      deviceId: DEVICE_ID,
      salt: "0123456789abcdef0123456789abcdef",
      verifierHash: "c".repeat(64),
      revoked: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    ownerDb.collection("devices").doc(DEVICE_ID).update({
      hasLocation: true,
      lastLat: 33.5731,
      lastLng: -7.5898,
      accuracyMeters: 12.5,
      locationUpdatedAt: new Date(Date.now() - 500),
      lastSeenAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Scoped queries aligned with security rules
  await assertSucceeds(ownerDb.collection("devices").where("ownerUid", "==", OWNER_UID).get());
  await assertSucceeds(ownerDb.collection("devices").where("authorizedUids", "array-contains", OWNER_UID).get());

  // Unfiltered list query is denied
  await assertFails(ownerDb.collection("devices").get());
  // Listing recovery_links is always denied
  await assertFails(ownerDb.collection("recovery_links").get());
});

test("Attacker cannot read device, guess proof key, or inject shadow fields", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("devices").doc(DEVICE_ID).set(validDevicePayload(now));
    await db.collection("recovery_links").doc(LOOKUP_KEY).set({
      ownerUid: OWNER_UID,
      deviceId: DEVICE_ID,
      salt: "0123456789abcdef0123456789abcdef",
      verifierHash: "c".repeat(64),
      revoked: false,
      createdAt: now,
      updatedAt: now,
    });
  });

  const attackerDb = testEnv.authenticatedContext(ATTACKER_UID).firestore();
  await assertFails(attackerDb.collection("devices").doc(DEVICE_ID).get());
  await assertFails(attackerDb.collection("devices").where("ownerUid", "==", OWNER_UID).get());

  // Attacker attempts to link with wrong proof key
  await assertFails(
    attackerDb.collection("devices").doc(DEVICE_ID).update({
      authorizedUids: [OWNER_UID, ATTACKER_UID],
      lastProofKey: WRONG_LOOKUP_KEY,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Attacker attempts remote alert without authorization
  await assertFails(
    attackerDb.collection("devices").doc(DEVICE_ID).update({
      remoteAlertCommand: "PLAY_RINGTONE",
      remoteAlertNonce: "nonce_1",
      remoteAlertStatus: "PENDING",
      remoteAlertUpdatedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Authorized helper with valid lookup key can link, trigger remote alert, and write audit log; owner can revoke", async () => {
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("devices").doc(DEVICE_ID).set(validDevicePayload(now));
    await db.collection("recovery_links").doc(LOOKUP_KEY).set({
      ownerUid: OWNER_UID,
      deviceId: DEVICE_ID,
      salt: "0123456789abcdef0123456789abcdef",
      verifierHash: "c".repeat(64),
      revoked: false,
      createdAt: now,
      updatedAt: now,
    });
  });

  const helperDb = testEnv.authenticatedContext(HELPER_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();

  // Helper looks up recovery_link by exact SHA-256 lookupKey
  await assertSucceeds(helperDb.collection("recovery_links").doc(LOOKUP_KEY).get());

  // Helper links themselves using valid proofLookupKey
  await assertSucceeds(
    helperDb.collection("devices").doc(DEVICE_ID).update({
      authorizedUids: [OWNER_UID, HELPER_UID],
      lastProofKey: LOOKUP_KEY,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Helper cannot modify deviceName or ownerUid
  await assertFails(
    helperDb.collection("devices").doc(DEVICE_ID).update({
      deviceName: "Hijacked Phone",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Helper CAN send remote alert command and log audit entry
  await assertSucceeds(
    helperDb.collection("devices").doc(DEVICE_ID).update({
      remoteAlertCommand: "PLAY_MALE",
      remoteAlertNonce: "nonce_abc",
      remoteAlertStatus: "PENDING",
      remoteAlertUpdatedAt: new Date(Date.now() - 700),
      updatedAt: new Date(Date.now() - 700),
    })
  );

  await assertSucceeds(
    helperDb.collection("devices").doc(DEVICE_ID).collection("audit_logs").doc("log_1").set({
      actorUid: HELPER_UID,
      ownerUid: OWNER_UID,
      authorizedUids: [OWNER_UID, HELPER_UID],
      eventType: "REMOTE_ALERT_SENT",
      title: "Remote Male Voice Alert",
      detail: "Sent PLAY_MALE command from linked recovery device",
      createdAt: new Date(Date.now() - 600),
    })
  );

  // Owner revokes old code and unlinks helper
  await assertSucceeds(ownerDb.collection("recovery_links").doc(LOOKUP_KEY).delete());
  await assertSucceeds(
    ownerDb.collection("devices").doc(DEVICE_ID).update({
      authorizedUids: [OWNER_UID],
      activeLookupKey: WRONG_LOOKUP_KEY,
      lastProofKey: "",
      codeHint: "FVM-••••-••••-9Z1K",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Helper immediately loses access
  await assertFails(helperDb.collection("devices").doc(DEVICE_ID).get());
});

test("Rate limit recovery_attempts is strictly isolated to owning user", async () => {
  const ownerDb = testEnv.authenticatedContext(OWNER_UID).firestore();
  const attackerDb = testEnv.authenticatedContext(ATTACKER_UID).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    ownerDb.collection("users").doc(OWNER_UID).collection("recovery_attempts").doc("default").set({
      userId: OWNER_UID,
      failedCount: 2,
      lockedUntilEpochMs: 0,
      updatedAt: now,
    })
  );

  await assertFails(
    attackerDb.collection("users").doc(OWNER_UID).collection("recovery_attempts").doc("default").get()
  );
});
