import * as admin from "firebase-admin";
import { getFirestore } from "firebase-admin/firestore";
import { hashPasswordPbkdf2, normalizeUsername } from "../src/securityCrypto";
import { ROLE_DEFAULT_PERMISSIONS } from "../src/types";

const NAMED_DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-mymedici-96120c47-bea9-46fc-bb55-4e3bd2e1f774";

async function main() {
  const rawUsername = process.env.ADMIN_BOOTSTRAP_USERNAME;
  const rawPassword = process.env.ADMIN_BOOTSTRAP_PASSWORD;
  const displayName = process.env.ADMIN_BOOTSTRAP_DISPLAY_NAME || "Primary Administrator";

  if (!rawUsername || !rawPassword) {
    console.error(
      "Missing required environment variables: ADMIN_BOOTSTRAP_USERNAME and ADMIN_BOOTSTRAP_PASSWORD."
    );
    process.exit(1);
  }
  if (rawPassword.length < 10) {
    console.error("ADMIN_BOOTSTRAP_PASSWORD must be at least 10 characters long.");
    process.exit(1);
  }

  if (admin.apps.length === 0) {
    admin.initializeApp();
  }

  const auth = admin.auth();
  const db = getFirestore(admin.app(), NAMED_DATABASE_ID);
  const username = normalizeUsername(rawUsername);
  const passwordHash = await hashPasswordPbkdf2(rawPassword);
  const now = Date.now();

  const existingCreds = await db
    .collection("adminCredentials")
    .where("username", "==", username)
    .get();

  let uid: string;
  if (!existingCreds.empty) {
    uid = existingCreds.docs[0].id;
    await auth.updateUser(uid, {
      displayName,
      disabled: false,
    });
  } else {
    const userRecord = await auth.createUser({
      displayName,
      disabled: false,
    });
    uid = userRecord.uid;
  }

  const permissions = ROLE_DEFAULT_PERMISSIONS.SUPER_ADMIN;
  await auth.setCustomUserClaims(uid, {
    admin: true,
    role: "SUPER_ADMIN",
    permissions,
  });

  await db.collection("admins").doc(uid).set(
    {
      uid,
      username,
      displayName,
      role: "SUPER_ADMIN",
      permissions,
      active: true,
      permanentEmailBound: false,
      tempLoginDisabled: false,
      createdAtMillis: now,
      updatedAtMillis: now,
    },
    { merge: true }
  );

  await db.collection("adminCredentials").doc(uid).set(
    {
      uid,
      username,
      passwordHash,
      permanentEmailBound: false,
      tempLoginDisabled: false,
      updatedAtMillis: now,
    },
    { merge: true }
  );

  await db.collection("users").doc(uid).set(
    {
      userId: uid,
      displayName,
      preferredLanguage: "en",
      expiryWarningDays: 7,
      role: "SUPER_ADMIN",
      accountStatus: "ACTIVE",
      subscriptionStatus: "FREE",
      createdAtMillis: now,
      updatedAtMillis: now,
      createdAt: new Date(now),
      updatedAt: new Date(now),
    },
    { merge: true }
  );

  await db.collection("adminAuditLogs").doc().set({
    actorUid: uid,
    actorEmail: username,
    actionType: "ADMIN_BOOTSTRAPPED",
    targetType: "admin",
    targetId: uid,
    details: { username, role: "SUPER_ADMIN" },
    createdAtMillis: now,
  });

  console.log(`Administrator account provisioned successfully with UID: ${uid}`);
}

main().catch((err) => {
  console.error("Bootstrap failed:", err);
  process.exit(1);
});
