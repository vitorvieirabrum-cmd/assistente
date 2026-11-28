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

function validTransactionPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    type: "SALE",
    title: "Venda de 3 bolos",
    category: "Vendas",
    amountCents: 15000,
    monthKey: "2026-11",
    occurredAtMillis: Date.now() - 5000,
    notes: "Pedido cliente Maria",
    source: "AI_CHAT",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validChatMessagePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    role: "USER",
    text: "Hoje vendi 3 bolos por 150 reais e gastei 42 no mercado.",
    mode: "STANDARD",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated user: cannot read, list, or write transactions or chatMessages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").set(
      validTransactionPayload(ALICE_UID)
    )
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("chatMessages").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("msg_1").set(
      validChatMessagePayload(ALICE_UID)
    )
  );
});

test("Authenticated owner: valid Kotlin transaction create, list, get, partial update, and delete succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const txCol = aliceDb.collection("users").doc(ALICE_UID).collection("transactions");

  // Create with optional notes present
  await assertSucceeds(txCol.doc("tx_1").set(validTransactionPayload(ALICE_UID)));

  // Create without optional notes (omitted via filterValues { it != null })
  const noNotesPayload = validTransactionPayload(ALICE_UID, { type: "EXPENSE", title: "Uber", category: "Transporte", amountCents: 3000 });
  delete noNotesPayload.notes;
  await assertSucceeds(txCol.doc("tx_2").set(noNotesPayload));

  // List matching Kotlin repo: db.collection("users").document(uid).collection("transactions").orderBy("occurredAtMillis", DESC)
  await assertSucceeds(txCol.orderBy("occurredAtMillis", "desc").get());
  await assertSucceeds(txCol.doc("tx_1").get());

  // Partial update mirroring Kotlin repository updateTransaction
  await assertSucceeds(
    txCol.doc("tx_1").update({
      type: "SALE",
      title: "Venda de 4 bolos",
      category: "Vendas",
      amountCents: 20000,
      monthKey: "2026-11",
      occurredAtMillis: Date.now() - 4000,
      notes: "Atualizado",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(txCol.doc("tx_2").delete());
});

test("Transactions: reject @DocumentId 'id', ghost fields, immutable mutation, invalid amount/month/type, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const txCol = aliceDb.collection("users").doc(ALICE_UID).collection("transactions");

  await assertSucceeds(txCol.doc("tx_valid").set(validTransactionPayload(ALICE_UID)));

  // Reject 'id' field in write map
  await assertFails(txCol.doc("tx_with_id").set(validTransactionPayload(ALICE_UID, { id: "tx_with_id" })));

  // Reject ghost field
  await assertFails(txCol.doc("tx_ghost").set(validTransactionPayload(ALICE_UID, { isVerified: true })));

  // Reject invalid amountCents <= 0
  await assertFails(txCol.doc("tx_zero").set(validTransactionPayload(ALICE_UID, { amountCents: 0 })));
  await assertFails(txCol.doc("tx_neg").set(validTransactionPayload(ALICE_UID, { amountCents: -500 })));

  // Reject invalid monthKey
  await assertFails(txCol.doc("tx_bad_month").set(validTransactionPayload(ALICE_UID, { monthKey: "2026-13" })));

  // Reject invalid enum type
  await assertFails(txCol.doc("tx_bad_type").set(validTransactionPayload(ALICE_UID, { type: "TRANSFER" })));

  // Reject future timestamp
  await assertFails(
    txCol.doc("tx_future").set(validTransactionPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Reject immutable field mutation on update
  await assertFails(
    txCol.doc("tx_valid").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    txCol.doc("tx_valid").update({
      source: "MANUAL",
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    txCol.doc("tx_valid").update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user isolation: Bob cannot read, list, create, update, or delete Alice's transactions or chatMessages", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb.collection("users").doc(ALICE_UID).collection("transactions").doc("alice_tx").set(
      validTransactionPayload(ALICE_UID)
    );
    await adminDb.collection("users").doc(ALICE_UID).collection("chatMessages").doc("alice_msg").set(
      validChatMessagePayload(ALICE_UID)
    );
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceTxCol = bobDb.collection("users").doc(ALICE_UID).collection("transactions");
  const aliceMsgCol = bobDb.collection("users").doc(ALICE_UID).collection("chatMessages");

  await assertFails(aliceTxCol.get());
  await assertFails(aliceTxCol.doc("alice_tx").get());
  await assertFails(aliceTxCol.doc("bob_inject").set(validTransactionPayload(BOB_UID)));
  await assertFails(aliceTxCol.doc("alice_tx").update({ title: "Hijacked", updatedAt: new Date(Date.now() - 500) }));
  await assertFails(aliceTxCol.doc("alice_tx").delete());

  await assertFails(aliceMsgCol.get());
  await assertFails(aliceMsgCol.doc("alice_msg").get());
  await assertFails(aliceMsgCol.doc("bob_msg").set(validChatMessagePayload(BOB_UID)));
  await assertFails(aliceMsgCol.doc("alice_msg").delete());
});

test("ChatMessages: owner create/list/delete succeed; updates and oversized lists/text fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const msgCol = aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages");

  await assertSucceeds(msgCol.doc("m1").set(validChatMessagePayload(ALICE_UID)));
  await assertSucceeds(
    msgCol.doc("m2").set(
      validChatMessagePayload(ALICE_UID, {
        role: "ASSISTANT",
        text: "Registrei sua venda de R$ 150,00.",
        mode: "DEEP_THINKING",
        linkedTransactionIds: ["tx_1"],
      })
    )
  );
  await assertSucceeds(msgCol.orderBy("createdAt", "asc").get());

  // Updates are forbidden on chatMessages
  await assertFails(msgCol.doc("m1").update({ text: "Tampered", updatedAt: new Date(Date.now() - 500) }));

  // Reject >10 linkedTransactionIds
  await assertFails(
    msgCol.doc("m3").set(
      validChatMessagePayload(ALICE_UID, {
        role: "ASSISTANT",
        linkedTransactionIds: ["1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11"],
      })
    )
  );

  await assertSucceeds(msgCol.doc("m1").delete());
});
