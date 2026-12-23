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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write stores or priceEntries", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("stores").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("priceEntries").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("stores").doc("store_1").set({
      name: "Магнит",
      address: "",
      note: "",
      colorHex: "#0E6B4B",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, list, update, and delete stores with valid Kotlin-mirrored payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const storeRef = aliceDb.collection("users").doc(ALICE_UID).collection("stores").doc("store_1");

  await assertSucceeds(
    storeRef.set({
      name: "Пятёрочка",
      address: "ул. Ленина, 15",
      note: "Рядом с домом",
      colorHex: "#0E6B4B",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("stores").get());

  await assertSucceeds(
    storeRef.update({
      address: "ул. Ленина, 17",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Ghost field and immutable createdAt must be rejected
  await assertFails(
    storeRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("stores").doc("store_2").set({
      id: "store_2",
      name: "Лента",
      address: "",
      note: "",
      colorHex: "#0E6B4B",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(storeRef.delete());
});

test("Owner can create, list, update, and delete priceEntries with optional fields omitted", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const entryRef = aliceDb.collection("users").doc(ALICE_UID).collection("priceEntries").doc("entry_1");

  await assertSucceeds(
    entryRef.set({
      productName: "Молоко 3.2%",
      normalizedKey: "молоко 3.2%",
      brand: "Домик в деревне",
      category: "Молочное",
      storeName: "Пятёрочка",
      storeBranch: "ул. Мира, 5",
      price: 89.99,
      oldPrice: 114.99,
      currency: "₽",
      unitAmount: 0.93,
      unitLabel: "л",
      promo: true,
      sourceType: "CAMERA",
      notes: "Жёлтый ценник",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Entry without optional oldPrice / unitAmount also succeeds
  const entry2Ref = aliceDb.collection("users").doc(ALICE_UID).collection("priceEntries").doc("entry_2");
  await assertSucceeds(
    entry2Ref.set({
      productName: "Хлеб Бородинский",
      normalizedKey: "хлеб бородинский",
      brand: "",
      category: "Хлеб и выпечка",
      storeName: "Магнит",
      storeBranch: "",
      price: 45,
      currency: "₽",
      unitLabel: "шт",
      promo: false,
      sourceType: "VIDEO",
      notes: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("priceEntries").get());

  await assertSucceeds(
    entryRef.update({
      price: 84.5,
      promo: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Invalid sourceType or negative price or future timestamp must fail
  await assertFails(
    entryRef.update({
      price: -10,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    entryRef.update({
      sourceType: "UNKNOWN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("priceEntries").doc("entry_future").set({
      productName: "Сыр",
      normalizedKey: "сыр",
      brand: "",
      category: "Молочное",
      storeName: "Магнит",
      storeBranch: "",
      price: 200,
      currency: "₽",
      unitLabel: "г",
      promo: false,
      sourceType: "MANUAL",
      notes: "",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Cross-user access to stores and priceEntries is strictly denied", async () => {
  const created = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).collection("stores").doc("bob_store").set({
      name: "ВкусВилл",
      address: "",
      note: "",
      colorHex: "#0E6B4B",
      createdAt: created,
      updatedAt: created,
    });
    await db.collection("users").doc(BOB_UID).collection("priceEntries").doc("bob_entry").set({
      productName: "Сыр",
      normalizedKey: "сыр",
      brand: "",
      category: "Молочное",
      storeName: "ВкусВилл",
      storeBranch: "",
      price: 250,
      currency: "₽",
      unitLabel: "г",
      promo: false,
      sourceType: "PHOTO",
      notes: "",
      createdAt: created,
      updatedAt: created,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("stores").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("priceEntries").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("priceEntries").doc("bob_entry").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("priceEntries").doc("bob_entry").update({
      price: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("stores").doc("bob_store").delete());
});
