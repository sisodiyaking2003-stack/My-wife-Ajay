const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const { ref, uploadString } = require("firebase/storage");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "ajay_owner_1";
const BOB_UID = "other_user_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);
const [storageHost, storagePortStr] = (process.env.FIREBASE_STORAGE_EMULATOR_HOST || "127.0.0.1:9199").split(":");
const storagePort = parseInt(storagePortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  const storageRules = fs.readFileSync("./storage.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
    storage: {
      rules: storageRules,
      host: storageHost,
      port: storagePort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied all access", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").doc("m1").set({
      userId: ALICE_UID,
      type: "LONG_TERM",
      memoryKey: "owner",
      content: "Ajay",
      importance: 8,
      privateEntry: false,
      version: 1,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Cloud Storage remains deny-all until secure opt-in backup support is implemented", async () => {
  const unauthStorage = testEnv.unauthenticatedContext().storage();
  const ownerStorage = testEnv.authenticatedContext(ALICE_UID).storage();
  const path = `users/${ALICE_UID}/backups/test-${Date.now()}.json`;
  await assertFails(uploadString(ref(unauthStorage, path), "unauthorized"));
  await assertFails(uploadString(ref(ownerStorage, path), "not configured"));
});

test("Owner can create, update, list, and delete non-private memory; private & cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      type: "PREFERENCE",
      memoryKey: "primary_language",
      content: "Hindi (hi-IN)",
      importance: 9,
      privateEntry: false,
      version: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // List works on owner's subcollection (empty or populated)
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("memories").get());

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("memories").get());

  // Private memory blocked from cloud storage
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_priv").set({
      userId: ALICE_UID,
      type: "LONG_TERM",
      memoryKey: "secret_note",
      content: "Private",
      importance: 10,
      privateEntry: true,
      version: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Extra @DocumentId 'id' field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_bad_id").set({
      id: "mem_bad_id",
      userId: ALICE_UID,
      type: "LONG_TERM",
      memoryKey: "k",
      content: "v",
      importance: 5,
      privateEntry: false,
      version: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update preserving createdAt succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").update({
      content: "Hindi & English",
      version: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Mutating immutable createdAt rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_future").set({
      userId: ALICE_UID,
      type: "LONG_TERM",
      memoryKey: "future",
      content: "v",
      importance: 5,
      privateEntry: false,
      version: 1,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete());
});

test("Trade journal enforces PAPER mode and locks terminal closed trades", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tradeJournal").doc("t1").set({
      userId: ALICE_UID,
      symbol: "TCS",
      side: "BUY",
      quantity: 10,
      entryPrice: 3800,
      stopLoss: 3750,
      targetPrice: 3900,
      mode: "PAPER",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // LIVE mode MUST fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tradeJournal").doc("t_live").set({
      userId: ALICE_UID,
      symbol: "NIFTY",
      side: "BUY",
      quantity: 1,
      entryPrice: 22500,
      stopLoss: 22400,
      targetPrice: 22700,
      mode: "LIVE",
      status: "OPEN",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Closing an open trade succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tradeJournal").doc("t1").update({
      status: "TARGET_HIT",
      exitPrice: 3900,
      pnl: 1000,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Updating terminal trade fails
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tradeJournal").doc("t1").update({
      pnl: 99999,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Audit logs are strictly append-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("a1").set({
      userId: ALICE_UID,
      action: "TOOL_INVOKE",
      resource: "trading.position_size",
      outcome: "SUCCESS",
      createdAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").get());
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("a1").update({ outcome: "TAMPERED" })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("auditLogs").doc("a1").delete()
  );
});

test("Future features enforce owner isolation, immutable fields, and safetyLocked=true cannot be enabled", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const validFeature = {
    userId: ALICE_UID,
    name: "Live Web Search Grounding",
    hindiName: "लाइव इंटरनेट खोज",
    description: "Multi-source internet research",
    category: "RESEARCH_MAPS",
    status: "REQUIRES_API_KEY",
    requirements: "SEARCH_API_KEY",
    dependencies: "WebSearchIntegrationAdapter",
    enabled: false,
    addLaterQueued: true,
    canAddNow: false,
    requiresNewApk: false,
    safetyLocked: false,
    proposedBy: "USER",
    configEndpoint: "",
    configNotes: "Add later",
    pluginId: "plugin.api.web_search",
    priority: 4,
    configVersion: 1,
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").doc("feat_web_search").set(validFeature)
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").get());

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("futureFeatures").get());

  // Extra @DocumentId 'id' rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").doc("feat_bad").set({
      ...validFeature,
      id: "feat_bad",
    })
  );

  // Safety-locked feature cannot be enabled
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").doc("feat_locked").set({
      ...validFeature,
      safetyLocked: true,
      enabled: true,
    })
  );

  // Partial update preserving createdAt succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").doc("feat_web_search").update({
      configNotes: "Configured later",
      configVersion: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Mutating immutable createdAt rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").doc("feat_web_search").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // REQUIRES_PERMISSION status is allowed by updated rules
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("futureFeatures").doc("feat_perm_location").set({
      ...validFeature,
      name: "Location Context",
      status: "REQUIRES_PERMISSION",
      requirements: "ACCESS_FINE_LOCATION",
    })
  );
});
