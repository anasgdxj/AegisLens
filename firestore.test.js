const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user: cannot read or write any AegisLens collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/dns_rules`).get());
  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_1").set({
      userId: ALICE_UID,
      domain: "shorts.youtube.com",
      listType: "BLOCKLIST",
      category: "SHORT_FORM_FEEDS",
      ruleEnabled: true,
      hitCount: 0,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/focus_sessions`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/shield_profile`).get());
});

test("DNS rules: owner create, partial update, list query succeed; cross-user & ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Valid create matching Kotlin CloudDnsRule payload (no @DocumentId `id` key)
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_1").set({
      userId: ALICE_UID,
      domain: "shorts.youtube.com",
      listType: "BLOCKLIST",
      category: "SHORT_FORM_FEEDS",
      ruleEnabled: true,
      hitCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid list query on owner subcollection
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/dns_rules`).get());

  // Valid partial update preserving createdAt & userId
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_1").update({
      ruleEnabled: false,
      hitCount: 3,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId `id` key or ghost field
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_2").set({
      id: "rule_2",
      userId: ALICE_UID,
      domain: "doubleclick.net",
      listType: "BLOCKLIST",
      category: "TRACKERS",
      ruleEnabled: true,
      hitCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_3").set({
      userId: ALICE_UID,
      domain: "example.com",
      listType: "BLOCKLIST",
      category: "CUSTOM",
      ruleEnabled: true,
      hitCount: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject cross-user read & write
  await assertFails(bobDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_1").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/dns_rules`).get());
  await assertFails(
    bobDb.collection(`users/${ALICE_UID}/dns_rules`).doc("rule_1").update({
      ruleEnabled: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Focus sessions & shield profile: valid writes succeed, out-of-bounds fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/focus_sessions`).doc("sess_1").set({
      userId: ALICE_UID,
      durationMinutes: 25,
      profileUsed: "STRICT",
      createdAt: now,
    })
  );

  // Focus sessions are immutable once logged
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/focus_sessions`).doc("sess_1").update({
      durationMinutes: 60,
    })
  );

  // Shield profile create + partial update
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/shield_profile`).doc("config").set({
      userId: ALICE_UID,
      activeProfile: "BALANCED",
      sensitivityThreshold: 0.65,
      overlayMode: "BLUR",
      cooldownMinutes: 15,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/shield_profile`).doc("config").update({
      activeProfile: "DEEP_FOCUS",
      sensitivityThreshold: 0.4,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Out-of-bounds threshold rejected
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/shield_profile`).doc("config").update({
      sensitivityThreshold: 0.05,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
