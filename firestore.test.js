const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_idgital_123";
const BOB_UID = "bob_idgital_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function sampleProfile(uid, ts) {
  return {
    userId: uid,
    displayName: "Maria Perez",
    email: "maria@example.com",
    themeMode: "LIGHT",
    language: "ES",
    dynamicColorEnabled: false,
    appLockEnabled: true,
    documentLockDefault: true,
    screenshotProtectionEnabled: true,
    autoSyncBcv: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function sampleDocument(uid, ts) {
  return {
    userId: uid,
    title: "RIF Personal",
    category: "RIF",
    documentNumber: "V-20123456-7",
    holderName: "Maria Perez",
    issuer: "SENIAT",
    issueDate: "2024-01-10",
    expiryDate: "2027-01-10",
    verificationUrl: "https://contribuyente.seniat.gob.ve/buscaonro/rif",
    qrPayload: "IDGITAL|RIF|V-20123456-7|SENIAT",
    notes: "Documento digital verificado",
    locked: true,
    accentKey: "NAVY",
    createdAt: ts,
    updatedAt: ts,
  };
}

function samplePaymentMethod(uid, ts) {
  return {
    userId: uid,
    alias: "Banesco Personal",
    methodType: "PAGO_MOVIL",
    bankCode: "0134",
    bankName: "Banesco",
    phoneNumber: "04141234567",
    taxId: "V-20123456",
    accountNumber: "",
    holderName: "Maria Perez",
    primaryMethod: true,
    createdAt: ts,
    updatedAt: ts,
  };
}

function samplePaymentLog(uid, ts) {
  return {
    userId: uid,
    concept: "Renovacion Licencia INTT",
    currency: "USD",
    originalAmount: 10,
    bcvRate: 60.5,
    amountVes: 605.0,
    bankCode: "0134",
    bankName: "Banesco",
    reference: "",
    status: "PREPARADO",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated users are denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(sampleProfile(ALICE_UID, ts)));
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("paymentMethods").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("paymentLogs").get());
});

test("UserProfile: owner create, partial update, immutable guards, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(sampleProfile(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      language: "EN",
      themeMode: "DARK",
      customBcvUsdRate: 61.25,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      language: "ES",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("DigitalDocument: owner CRUD, list, lock toggle, reject id field, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const docRef = aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_rif_1");
  await assertSucceeds(docRef.set(sampleDocument(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("documents").get());

  // Toggle lock state
  await assertSucceeds(docRef.update({ locked: false, updatedAt: new Date(Date.now() - 1000) }));

  // Optional lastUpdatedDate (used for RIF)
  await assertSucceeds(docRef.update({ lastUpdatedDate: "2026-03-15", updatedAt: new Date(Date.now() - 900) }));
  await assertFails(docRef.update({ lastUpdatedDate: "2026-03-15-EXTRA-LONG-DATE-STRING-12345", updatedAt: new Date(Date.now() - 800) }));
  await assertFails(docRef.update({ lastUpdatedDate: 20260315, updatedAt: new Date(Date.now() - 750) }));

  // Reject @DocumentId `id` field in body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_bad").set({
      ...sampleDocument(ALICE_UID, created),
      id: "doc_bad",
    })
  );

  // Reject createdAt mutation
  await assertFails(docRef.update({ createdAt: new Date(Date.now() - 500), updatedAt: new Date(Date.now() - 500) }));

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_rif_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("documents").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_rif_1").delete());
});

test("PaymentMethod: owner CRUD, list, and validation bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("paymentMethods").doc("pm_1");
  await assertSucceeds(ref.set(samplePaymentMethod(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("paymentMethods").get());
  await assertSucceeds(ref.update({ alias: "Banesco Principal", primaryMethod: false, updatedAt: new Date(Date.now() - 1000) }));

  // Reject invalid method type
  await assertFails(ref.update({ methodType: "CRYPTO", updatedAt: new Date(Date.now() - 500) }));

  // Cross-user denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("paymentMethods").doc("pm_1").get());
});

test("PaymentLog: create, confirm terminal lock, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const ref = aliceDb.collection("users").doc(ALICE_UID).collection("paymentLogs").doc("log_1");
  await assertSucceeds(ref.set(samplePaymentLog(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("paymentLogs").get());

  // Confirm payment
  await assertSucceeds(ref.update({ reference: "12345678", status: "CONFIRMADO", updatedAt: new Date(Date.now() - 1000) }));

  // Terminal state lock: once CONFIRMADO, further updates are denied
  await assertFails(ref.update({ reference: "99999999", updatedAt: new Date(Date.now() - 500) }));

  // Cross-user denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("paymentLogs").doc("log_1").get());
});
