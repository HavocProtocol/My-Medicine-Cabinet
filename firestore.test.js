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

function validProfilePayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    displayName: "Alice",
    email: "alice@example.com",
    preferredLanguage: "en",
    expiryWarningDays: 14,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validMedicinePayload(uid, medicineId, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    medicineId,
    userId: uid,
    tradeName: "Panadol Extra",
    scientificName: "Paracetamol / Caffeine",
    form: "tablets",
    strength: "500 mg",
    manufacturer: "GSK",
    expiryDateMillis: Date.UTC(2028, 9, 31),
    needsRefrigeration: false,
    createdAt: past,
    updatedAt: past,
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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// --- NEGATIVE SECURITY TESTS (DEFAULT-DENY & CROSS-USER ISOLATION) ---

test("Unauthenticated user: cannot read or write /users or /medicines", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("medicines")
      .doc("med_1")
      .set(validMedicinePayload(ALICE_UID, "med_1"));
  });

  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").get());
  await assertFails(
    unauthDb.collection("users").doc("unauth_user").set(validProfilePayload("unauth_user"))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("medicines").doc("med_1").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("medicines").get()
  );
});

test("Authenticated user: cannot list /users collection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").get());
});

test("Authenticated user: cannot read, create, update, or delete another user's profile or medicines", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(BOB_UID).set(validProfilePayload(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("medicines")
      .doc("bob_med")
      .set(validMedicinePayload(BOB_UID, "bob_med"));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).set(validProfilePayload(ALICE_UID))
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).update({ displayName: "Hacked" })
  );
  await assertFails(aliceDb.collection("users").doc(BOB_UID).delete());

  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("medicines").doc("bob_med").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("medicines").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("medicines")
      .doc("new_med")
      .set(validMedicinePayload(ALICE_UID, "new_med"))
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("medicines")
      .doc("bob_med")
      .delete()
  );
});

test("Global safety net denies undeclared collections", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("medicines").doc("public_1").set({ foo: "bar" }));
  await assertFails(aliceDb.collection("admin").doc("config").get());
});

// --- FIELD VALIDATION, IMMUTABILITY & INJECTION REJECTIONS ---

test("Rejects extra unknown fields, invalid languages, and out-of-range expiryWarningDays", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .set(validProfilePayload(ALICE_UID, { isAdmin: true }))
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .set(validProfilePayload(ALICE_UID, { preferredLanguage: "es" }))
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .set(validProfilePayload(ALICE_UID, { expiryWarningDays: 0 }))
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("medicines")
      .doc("med_1")
      .set(validMedicinePayload(ALICE_UID, "med_1", { role: "admin" }))
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("medicines")
      .doc("med_1")
      .set(validMedicinePayload(ALICE_UID, "wrong_id"))
  );
});

test("Rejects immutable field modifications on update (userId, medicineId, createdAt)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);
  await assertSucceeds(profileRef.set(validProfilePayload(ALICE_UID)));

  await assertFails(
    profileRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 10000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const medRef = profileRef.collection("medicines").doc("med_1");
  await assertSucceeds(medRef.set(validMedicinePayload(ALICE_UID, "med_1")));

  await assertFails(
    medRef.update({
      medicineId: "med_other",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    medRef.update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

// --- POSITIVE OWNER CRUD & QUERY ALIGNMENT TESTS ---

test("Authenticated owner: can create, read, update, list, and delete own profile and medicines", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(profileRef.set(validProfilePayload(ALICE_UID)));
  await assertSucceeds(profileRef.get());
  await assertSucceeds(
    profileRef.update({
      displayName: "Alice Updated",
      preferredLanguage: "ar",
      expiryWarningDays: 30,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const medRef = profileRef.collection("medicines").doc("med_1");
  await assertSucceeds(medRef.set(validMedicinePayload(ALICE_UID, "med_1")));
  await assertSucceeds(medRef.get());
  await assertSucceeds(profileRef.collection("medicines").get());
  await assertSucceeds(
    medRef.update({
      tradeName: "Panadol Advance",
      needsRefrigeration: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(medRef.delete());
  await assertSucceeds(profileRef.delete());
});

// --- RBAC ADMIN, SUBSCRIPTIONS, BUG REPORTS, SUPPORT, CONFIG & AUDIT LOG SECURITY ---

test("Zero-trust protections: adminCredentials unreadable, subscriptions/admins/auditLogs non-writable by clients", async () => {
  const ADMIN_UID = "admin_root_1";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      role: "SUPER_ADMIN",
      active: true,
    });
    await db.collection("adminCredentials").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      username: "bootstrap",
      passwordHash: "scrypt$salt$hash",
    });
    await db.collection("subscriptions").doc(ALICE_UID).set({
      userId: ALICE_UID,
      status: "FREE",
      autoRenewEnabled: false,
    });
    await db.collection("adminAuditLogs").doc("log_1").set({
      actorUid: ADMIN_UID,
      actionType: "ADMIN_BOOTSTRAPPED",
      targetType: "admin",
      targetId: ADMIN_UID,
      createdAtMillis: Date.now(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();

  // adminCredentials completely off-limits to everyone (even admins)
  await assertFails(aliceDb.collection("adminCredentials").doc(ADMIN_UID).get());
  await assertFails(adminDb.collection("adminCredentials").doc(ADMIN_UID).get());
  await assertFails(adminDb.collection("adminCredentials").doc(ADMIN_UID).set({ username: "x" }));

  // Alice cannot grant herself admin or Premium subscription or modify audit logs
  await assertFails(aliceDb.collection("admins").doc(ALICE_UID).set({ uid: ALICE_UID, role: "SUPER_ADMIN", active: true }));
  await assertFails(aliceDb.collection("subscriptions").doc(ALICE_UID).set({ userId: ALICE_UID, status: "ACTIVE", autoRenewEnabled: true }));
  await assertFails(aliceDb.collection("adminAuditLogs").doc("log_1").get());
  await assertFails(aliceDb.collection("adminAuditLogs").doc("log_2").set({ actionType: "FAKE" }));
  await assertFails(adminDb.collection("adminAuditLogs").doc("log_1").delete());

  // Alice can read own subscription; Admin can read audit logs and list users
  await assertSucceeds(aliceDb.collection("subscriptions").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("subscriptions").doc(ADMIN_UID).get());
  await assertSucceeds(adminDb.collection("adminAuditLogs").doc("log_1").get());
  await assertSucceeds(adminDb.collection("users").get());
});

test("Bug reports, support conversations, and appConfig access & secret isolation", async () => {
  const ADMIN_UID = "admin_ops_1";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      role: "SUPER_ADMIN",
      active: true,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { admin: true }).firestore();

  // Alice creates a bug report in NEW status
  await assertSucceeds(
    aliceDb.collection("bugReports").doc("BUG-1").set({
      reportId: "BUG-1",
      userId: ALICE_UID,
      category: "ui_display_problem",
      shortDescription: "Header clipped",
      status: "NEW",
      createdAtMillis: Date.now(),
    })
  );

  // Alice cannot set status RESOLVED directly, and Bob cannot read Alice's bug report
  await assertFails(aliceDb.collection("bugReports").doc("BUG-1").update({ status: "RESOLVED" }));
  await assertFails(bobDb.collection("bugReports").doc("BUG-1").get());

  // Admin can update bug report status & internal note
  await assertSucceeds(
    adminDb.collection("bugReports").doc("BUG-1").update({
      status: "IN_PROGRESS",
      adminNote: "Reproduced on Pixel 8",
      updatedAtMillis: Date.now(),
    })
  );

  // Support conversation owner isolation & admin support reply
  await assertSucceeds(
    aliceDb.collection("supportConversations").doc("SUP-1").set({
      conversationId: "SUP-1",
      userId: ALICE_UID,
      status: "OPEN",
      createdAtMillis: Date.now(),
    })
  );
  await assertFails(bobDb.collection("supportConversations").doc("SUP-1").get());
  await assertSucceeds(
    adminDb.collection("supportConversations").doc("SUP-1").collection("messages").doc("msg_1").set({
      senderType: "SUPPORT_AGENT",
      messageText: "Hello Alice, we are checking this now.",
    })
  );

  // AppConfig rejects secret keys and blocks non-admin writes
  await assertFails(aliceDb.collection("appConfig").doc("global").set({ maintenanceMode: true }));
  await assertFails(
    adminDb.collection("appConfig").doc("global").set({
      maintenanceMode: false,
      TELEGRAM_BOT_TOKEN: "should_never_pass",
    })
  );
  await assertSucceeds(
    adminDb.collection("appConfig").doc("global").set({
      maintenanceMode: true,
      maintenanceMessage: "Maintenance window",
      minimumSupportedVersion: "1.0",
      latestVersion: "1.1",
    })
  );
});

