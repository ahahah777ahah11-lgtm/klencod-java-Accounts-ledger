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

function buildProfilePayload(uid, ts) {
  return {
    userId: uid,
    email: "merchant@example.com",
    displayName: "Merchant One",
    storeName: "Smart Ledger Store",
    lastSyncedDevice: "Pixel 8 Pro",
    customerCount: 12,
    transactionCount: 45,
    backupChecksum: "a".repeat(64),
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildCustomerPayload(uid, localId, ts) {
  return {
    userId: uid,
    localId,
    accountNumber: `ACC-${localId}`,
    fullName: "Ahmed Saleh",
    phone: "0501234567",
    altPhone: "",
    address: "Riyadh",
    companyName: "Saleh Trading",
    category: "Wholesale",
    status: "ACTIVE",
    currentBalance: 1250.5,
    totalDebts: 2000.0,
    totalPayments: 749.5,
    dueDateMillis: Date.now() + 86400000,
    notes: "Regular VIP client",
    optedOutSms: false,
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildTransactionPayload(uid, localId, customerLocalId, ts) {
  return {
    userId: uid,
    localId,
    customerLocalId,
    customerName: "Ahmed Saleh",
    type: "DEBT",
    amount: 500.0,
    balanceAfter: 1250.5,
    dateMillis: Date.now() - 5000,
    description: "Credit invoice #INV-101",
    referenceNumber: "INV-101",
    notes: "",
    currencyCode: "SAR",
    createdAt: ts,
    updatedAt: ts,
  };
}

function buildBackupPayload(uid, ts) {
  return {
    userId: uid,
    deviceName: "Pixel 8 Pro",
    checksumSha256: "b".repeat(64),
    schemaVersion: 2,
    archiveFormat: "GZIP_BASE64",
    archiveData: "H4sIAAAAAAAA/6tWKkktLlGyUlAqS8wpTtVRKi1OLUpVslIyNDQAAJ+h8yMdAAAA",
    customerCount: 12,
    transactionCount: 45,
    invoiceCount: 8,
    exportedAtMillis: Date.now() - 2000,
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users cannot read or write any user profile, customers, transactions, or backups", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);

  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).set(buildProfilePayload(ALICE_UID, ts))
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("customers").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("transactions").get()
  );
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("backups").get()
  );
});

test("Authenticated owner: valid Kotlin-mirrored create and partial update payloads succeed across all collections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // Profile create + partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(buildProfilePayload(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      customerCount: 15,
      updatedAt: updated,
    })
  );

  // Customer create (without optional dueDateMillis and without @DocumentId `id`)
  const customerNoDue = buildCustomerPayload(ALICE_UID, 1, created);
  delete customerNoDue.dueDateMillis;
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .set(customerNoDue)
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .update({
        currentBalance: 900.0,
        totalPayments: 1100.0,
        updatedAt: updated,
      })
  );

  // Transaction create + partial update
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_10")
      .set(buildTransactionPayload(ALICE_UID, 10, 1, created))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_10")
      .update({
        notes: "Verified invoice entry",
        updatedAt: updated,
      })
  );

  // Cloud Backup Snapshot create + update + list
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("backups")
      .doc("latest")
      .set(buildBackupPayload(ALICE_UID, created))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("backups")
      .doc("latest")
      .update({
        customerCount: 15,
        updatedAt: updated,
      })
  );

  // List subcollections (matches Kotlin snapshot queries)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").get()
  );
});

test("Cross-user isolation: Bob cannot read, list, create, update, or delete Alice's records", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(buildProfilePayload(ALICE_UID, ts))
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .set(buildCustomerPayload(ALICE_UID, 1, ts))
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("customers").doc("cust_1").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .update({ fullName: "Hijacked", updatedAt: new Date(Date.now() - 1000) })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("customers").doc("cust_1").delete()
  );
});

test("Validation guards: rejects @DocumentId id injection, immutable field mutation, ghost fields, future timestamps, and invalid enums", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .set(buildCustomerPayload(ALICE_UID, 1, created))
  );

  // @DocumentId `id` field injection
  const withIdField = buildCustomerPayload(ALICE_UID, 2, created);
  withIdField.id = "cust_2";
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_2")
      .set(withIdField)
  );

  // Ghost field injection
  const withGhost = buildCustomerPayload(ALICE_UID, 3, created);
  withGhost.isAdmin = true;
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_3")
      .set(withGhost)
  );

  // Immutable createdAt mutation on update
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .update({
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("backups")
      .doc("future_bkp")
      .set(buildBackupPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Invalid transaction type enum rejected
  const badTx = buildTransactionPayload(ALICE_UID, 99, 1, created);
  badTx.type = "UNKNOWN_TYPE";
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("transactions")
      .doc("tx_99")
      .set(badTx)
  );
});
