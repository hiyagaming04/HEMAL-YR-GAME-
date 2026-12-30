const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

test("Unauthenticated users cannot read or write profiles or phone history", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("history").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("entry_1")
      .set({
        userId: ALICE_UID,
        entryType: "NOTE",
        title: "Unauthorized",
        summary: "Should fail",
        deviceModel: "Pixel 8",
        androidVersion: "15",
        createdAt: now,
        updatedAt: now,
      })
  );
});

test("Owner can create and update their profile while ghost fields and cross-user writes fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice W.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can save checkup snapshot, add note, edit note, list history, and delete entry", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 10000);

  // Checkup payload mirroring PhoneHistoryRepository.saveCheckup() (no @DocumentId `id` field)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("checkup_1")
      .set({
        userId: ALICE_UID,
        entryType: "CHECKUP",
        title: "Phone Checkup",
        summary: "Battery at 84%, 42.1 GB free storage",
        deviceModel: "Google Pixel 8",
        androidVersion: "15 (SDK 35)",
        batteryPercent: 84,
        charging: false,
        freeStorageMb: 43110,
        freeRamMb: 4200,
        createdAt: now,
        updatedAt: now,
      })
  );

  // Note payload mirroring PhoneHistoryRepository.saveNote() (optional metrics omitted)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("note_1")
      .set({
        userId: ALICE_UID,
        entryType: "NOTE",
        title: "Battery replaced",
        summary: "Installed new battery at service center.",
        deviceModel: "Google Pixel 8",
        androidVersion: "15 (SDK 35)",
        createdAt: now,
        updatedAt: now,
      })
  );

  // Partial update on note preserving immutable fields
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("note_1")
      .update({
        title: "Battery replaced (warranty)",
        summary: "1-year warranty included.",
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Mirrors repository query: users/{uid}/history ordered by createdAt desc
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .orderBy("createdAt", "desc")
      .get()
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("note_1")
      .delete()
  );
});

test("Rejects invalid payloads, @DocumentId id field, future timestamps, immutable edits, and cross-user access", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 10000);

  // Seed one Alice record
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context
      .firestore()
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("alice_1")
      .set({
        userId: ALICE_UID,
        entryType: "NOTE",
        title: "Initial",
        summary: "Seeded note",
        deviceModel: "Pixel 8",
        androidVersion: "15",
        createdAt: past,
        updatedAt: past,
      });
  });

  // Extra @DocumentId "id" field must be rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("bad_id")
      .set({
        id: "bad_id",
        userId: ALICE_UID,
        entryType: "NOTE",
        title: "Bad ID",
        summary: "Should fail",
        deviceModel: "Pixel 8",
        androidVersion: "15",
        createdAt: past,
        updatedAt: past,
      })
  );

  // Tampered future timestamp must be rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("bad_ts")
      .set({
        userId: ALICE_UID,
        entryType: "NOTE",
        title: "Future",
        summary: "Future timestamp",
        deviceModel: "Pixel 8",
        androidVersion: "15",
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Invalid batteryPercent > 100 must be rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("bad_bat")
      .set({
        userId: ALICE_UID,
        entryType: "CHECKUP",
        title: "Bad battery",
        summary: "Out of range",
        deviceModel: "Pixel 8",
        androidVersion: "15",
        batteryPercent: 150,
        createdAt: past,
        updatedAt: past,
      })
  );

  // Mutating immutable createdAt must fail
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("alice_1")
      .update({
        createdAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
  );

  // Cross-user read/list/delete must fail
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("history").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("alice_1")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("history")
      .doc("alice_1")
      .delete()
  );
});
