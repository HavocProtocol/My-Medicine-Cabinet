import {
  hashPasswordPbkdf2,
  normalizeUsername,
  timingSafeEqualStrings,
  validateEmailFormat,
  validatePasswordStrength,
  verifyPassword,
} from "./securityCrypto";
import { ApiError, BackendContext, ROLE_DEFAULT_PERMISSIONS } from "./types";

export async function writeAuditLog(
  ctx: BackendContext,
  entry: {
    actorUid: string;
    actorEmail?: string | null;
    actionType: string;
    targetType: string;
    targetId: string;
    details?: Record<string, unknown>;
  }
): Promise<string> {
  const now = ctx.now ? ctx.now() : Date.now();
  const ref = ctx.db.collection("adminAuditLogs").doc();
  await ref.set({
    logId: ref.id,
    actorUid: entry.actorUid,
    actorEmail: entry.actorEmail ?? null,
    actionType: entry.actionType,
    targetType: entry.targetType,
    targetId: entry.targetId,
    details: entry.details ?? {},
    createdAtMillis: now,
    createdAtIso: new Date(now).toISOString(),
  });
  return ref.id;
}

export async function signUpWithEmail(
  ctx: BackendContext,
  body: { fullName?: string; email?: string; password?: string; confirmPassword?: string; preferredLanguage?: string }
) {
  const fullName = (body.fullName ?? "").trim();
  if (fullName.length < 2 || fullName.length > 100) {
    throw new ApiError(400, "INVALID_NAME", "Full name must be between 2 and 100 characters.");
  }
  let email: string;
  try {
    email = validateEmailFormat(body.email ?? "");
  } catch (e: any) {
    throw new ApiError(400, "INVALID_EMAIL", e.message);
  }
  const password = body.password ?? "";
  const confirmPassword = body.confirmPassword ?? "";
  if (password !== confirmPassword) {
    throw new ApiError(400, "PASSWORD_MISMATCH", "Passwords do not match.");
  }
  try {
    validatePasswordStrength(password);
  } catch (e: any) {
    throw new ApiError(400, "WEAK_PASSWORD", e.message);
  }

  const existing = await ctx.auth.getUserByEmail(email);
  if (existing) {
    throw new ApiError(409, "EMAIL_ALREADY_EXISTS", "An account with this email already exists.");
  }

  const preferredLanguage = ["ar", "en", "fr", "de"].includes(body.preferredLanguage ?? "")
    ? body.preferredLanguage!
    : "en";
  const now = ctx.now ? ctx.now() : Date.now();
  const createdAuth = await ctx.auth.createUser({
    email,
    password,
    displayName: fullName,
    emailVerified: false,
  });

  try {
    await ctx.db.runTransaction(async (tx) => {
      const userRef = ctx.db.collection("users").doc(createdAuth.uid);
      const subRef = ctx.db.collection("subscriptions").doc(createdAuth.uid);
      tx.set(userRef, {
        userId: createdAuth.uid,
        displayName: fullName,
        email,
        emailVerified: false,
        preferredLanguage,
        expiryWarningDays: 7,
        role: "USER",
        accountStatus: "ACTIVE",
        subscriptionStatus: "FREE",
        activePlanId: null,
        createdAtMillis: now,
        updatedAtMillis: now,
        lastLoginAtMillis: now,
        createdAt: new Date(now),
        updatedAt: new Date(now),
      });
      tx.set(subRef, {
        userId: createdAuth.uid,
        status: "FREE",
        planId: null,
        startedAtMillis: null,
        expiresAtMillis: null,
        autoRenewEnabled: false,
        provider: null,
        updatedAtMillis: now,
      });
    });
  } catch (err) {
    // Rollback orphaned Auth user if database provisioning fails
    await ctx.auth.deleteUser(createdAuth.uid).catch(() => undefined);
    throw new ApiError(500, "PROVISIONING_FAILED", "Failed to create user profile cleanly.");
  }

  const customToken = await ctx.auth.createCustomToken(createdAuth.uid, { role: "USER", admin: false });
  return {
    uid: createdAuth.uid,
    email,
    displayName: fullName,
    emailVerified: false,
    role: "USER",
    isAdmin: false,
    permissions: [],
    customToken,
  };
}

export async function signInWithEmail(
  ctx: BackendContext,
  body: { email?: string; password?: string }
) {
  let email: string;
  try {
    email = validateEmailFormat(body.email ?? "");
  } catch (e: any) {
    throw new ApiError(400, "INVALID_EMAIL", e.message);
  }
  const password = body.password ?? "";
  if (!password) {
    throw new ApiError(400, "MISSING_PASSWORD", "Password is required.");
  }

  let verified: { uid: string; email: string };
  try {
    verified = await ctx.auth.verifyEmailPassword(email, password);
  } catch (err: any) {
    if (err instanceof ApiError) throw err;
    throw new ApiError(401, "INVALID_CREDENTIALS", err?.message || "Invalid email or password.");
  }

  const authRecord = await ctx.auth.getUser(verified.uid);
  const userDoc = await ctx.db.collection("users").doc(verified.uid).get();
  const userData = userDoc.data();

  if (authRecord.disabled || userData?.accountStatus === "DISABLED") {
    throw new ApiError(403, "ACCOUNT_DISABLED", "This account has been disabled by an administrator.");
  }

  const adminDoc = await ctx.db.collection("admins").doc(verified.uid).get();
  const adminData = adminDoc.data();
  const isAdmin = Boolean(adminDoc.exists && adminData?.active === true);
  const role = isAdmin ? (adminData?.role ?? "SUPER_ADMIN") : "USER";
  const permissions: string[] = isAdmin
    ? (Array.isArray(adminData?.permissions) ? adminData.permissions : ROLE_DEFAULT_PERMISSIONS.SUPER_ADMIN)
    : [];

  await ctx.auth.setCustomUserClaims(verified.uid, {
    admin: isAdmin,
    role,
    permissions,
  });

  const now = ctx.now ? ctx.now() : Date.now();
  if (!userDoc.exists) {
    await ctx.db.collection("users").doc(verified.uid).set({
      userId: verified.uid,
      displayName: authRecord.displayName || email.split("@")[0],
      email: authRecord.email || email,
      emailVerified: authRecord.emailVerified,
      preferredLanguage: "en",
      expiryWarningDays: 7,
      role,
      accountStatus: "ACTIVE",
      subscriptionStatus: "FREE",
      createdAtMillis: now,
      updatedAtMillis: now,
      lastLoginAtMillis: now,
      createdAt: new Date(now),
      updatedAt: new Date(now),
    });
  } else {
    await ctx.db.collection("users").doc(verified.uid).update({
      emailVerified: authRecord.emailVerified,
      lastLoginAtMillis: now,
      updatedAtMillis: now,
      updatedAt: new Date(now),
    });
  }

  const customToken = await ctx.auth.createCustomToken(verified.uid, {
    admin: isAdmin,
    role,
    permissions,
  });

  return {
    uid: verified.uid,
    email: authRecord.email || email,
    displayName: authRecord.displayName || userData?.displayName || "User",
    emailVerified: authRecord.emailVerified,
    role,
    isAdmin,
    permissions,
    customToken,
  };
}

export async function signInTemporaryAdmin(
  ctx: BackendContext,
  body: { username?: string; password?: string }
) {
  const normalized = normalizeUsername(body.username ?? "");
  const password = body.password ?? "";
  if (!normalized || !password) {
    throw new ApiError(400, "MISSING_CREDENTIALS", "Username and password are required.");
  }

  const credSnap = await ctx.db
    .collection("adminCredentials")
    .where("username", "==", normalized)
    .get();
  if (credSnap.docs.length === 0) {
    throw new ApiError(401, "INVALID_CREDENTIALS", "Invalid administrator credentials.");
  }

  const credDoc = credSnap.docs[0];
  const cred = credDoc.data();
  const uid = cred.uid as string;

  if (cred.tempLoginDisabled === true) {
    throw new ApiError(
      403,
      "TEMP_CREDENTIALS_RETIRED",
      "Temporary admin username login has been disabled. Please sign in with your bound permanent admin email."
    );
  }
  if (!(await verifyPassword(password, cred.passwordHash))) {
    throw new ApiError(401, "INVALID_CREDENTIALS", "Invalid administrator credentials.");
  }

  const adminDoc = await ctx.db.collection("admins").doc(uid).get();
  const adminData = adminDoc.data();
  if (!adminDoc.exists || adminData?.active !== true) {
    throw new ApiError(403, "ADMIN_REVOKED", "Administrator access is inactive.");
  }

  const authUser = await ctx.auth.getUser(uid);
  if (authUser.disabled) {
    throw new ApiError(403, "ACCOUNT_DISABLED", "Administrator account is disabled.");
  }

  const role = adminData.role || "SUPER_ADMIN";
  const permissions: string[] = Array.isArray(adminData.permissions)
    ? adminData.permissions
    : ROLE_DEFAULT_PERMISSIONS.SUPER_ADMIN;

  await ctx.auth.setCustomUserClaims(uid, {
    admin: true,
    role,
    permissions,
  });

  const now = ctx.now ? ctx.now() : Date.now();
  await ctx.db.collection("admins").doc(uid).update({
    lastLoginAtMillis: now,
    updatedAtMillis: now,
  });

  await writeAuditLog(ctx, {
    actorUid: uid,
    actorEmail: authUser.email ?? cred.username,
    actionType: "ADMIN_TEMP_LOGIN",
    targetType: "admin",
    targetId: uid,
    details: { username: normalized, tempLoginDisabled: false },
  });

  const customToken = await ctx.auth.createCustomToken(uid, {
    admin: true,
    role,
    permissions,
  });

  return {
    uid,
    username: normalized,
    email: authUser.email ?? null,
    displayName: authUser.displayName || adminData.displayName || "System Administrator",
    emailVerified: authUser.emailVerified,
    role,
    isAdmin: true,
    permissions,
    requiresPermanentEmailBinding: cred.tempLoginDisabled !== true && !cred.permanentEmailBound,
    customToken,
  };
}

export async function bindPermanentAdminEmail(
  ctx: BackendContext,
  actorUid: string,
  body: { email?: string; newPassword?: string; disableTempLogin?: boolean }
) {
  const adminDoc = await ctx.db.collection("admins").doc(actorUid).get();
  if (!adminDoc.exists || adminDoc.data()?.active !== true) {
    throw new ApiError(403, "ADMIN_REQUIRED", "Verified administrator privileges required.");
  }

  let email: string;
  try {
    email = validateEmailFormat(body.email ?? "");
  } catch (e: any) {
    throw new ApiError(400, "INVALID_EMAIL", e.message);
  }

  const existingByEmail = await ctx.auth.getUserByEmail(email);
  if (existingByEmail && existingByEmail.uid !== actorUid) {
    throw new ApiError(409, "EMAIL_ALREADY_IN_USE", "That email belongs to another account.");
  }

  if (body.newPassword) {
    try {
      validatePasswordStrength(body.newPassword);
    } catch (e: any) {
      throw new ApiError(400, "WEAK_PASSWORD", e.message);
    }
  }

  const updatedUser = await ctx.auth.updateUser(actorUid, {
    email,
    ...(body.newPassword ? { password: body.newPassword } : {}),
  });

  const disableTempLogin = body.disableTempLogin !== false;
  const now = ctx.now ? ctx.now() : Date.now();

  const credDoc = await ctx.db.collection("adminCredentials").doc(actorUid).get();
  if (credDoc.exists) {
    const newPasswordHash = body.newPassword ? await hashPasswordPbkdf2(body.newPassword) : undefined;
    await ctx.db.collection("adminCredentials").doc(actorUid).update({
      permanentEmailBound: true,
      boundEmail: email,
      tempLoginDisabled: disableTempLogin,
      ...(newPasswordHash ? { passwordHash: newPasswordHash } : {}),
      updatedAtMillis: now,
    });
  }

  await ctx.db.collection("admins").doc(actorUid).update({
    email,
    permanentEmailBound: true,
    tempLoginDisabled: disableTempLogin,
    updatedAtMillis: now,
  });

  const userRef = ctx.db.collection("users").doc(actorUid);
  if ((await userRef.get()).exists) {
    await userRef.update({
      email,
      emailVerified: updatedUser.emailVerified,
      updatedAtMillis: now,
      updatedAt: new Date(now),
    });
  }

  await writeAuditLog(ctx, {
    actorUid,
    actorEmail: email,
    actionType: "ADMIN_PERMANENT_EMAIL_BOUND",
    targetType: "admin",
    targetId: actorUid,
    details: { boundEmail: email, tempLoginDisabled: disableTempLogin },
  });

  return {
    uid: actorUid,
    email,
    tempLoginDisabled: disableTempLogin,
    permanentEmailBound: true,
  };
}

export async function bootstrapInitialAdmin(
  ctx: BackendContext,
  bootstrapSecretHeader: string | undefined,
  body: { username?: string; password?: string; displayName?: string }
) {
  const configuredSecret =
    ctx.env?.ADMIN_BOOTSTRAP_SECRET ??
    (typeof process !== "undefined" ? process.env?.ADMIN_BOOTSTRAP_SECRET : undefined);
  if (!configuredSecret || configuredSecret.trim().length < 16) {
    throw new ApiError(
      503,
      "BOOTSTRAP_NOT_CONFIGURED",
      "ADMIN_BOOTSTRAP_SECRET is not configured on the server."
    );
  }
  const providedSecret = (bootstrapSecretHeader ?? "").trim();
  if (!providedSecret || !timingSafeEqualStrings(providedSecret, configuredSecret.trim())) {
    throw new ApiError(401, "INVALID_BOOTSTRAP_SECRET", "Invalid administrator bootstrap secret.");
  }

  const username = normalizeUsername(body.username ?? "");
  if (!username || username.length < 3 || username.length > 40 || !/^[a-z0-9._-]+$/.test(username)) {
    throw new ApiError(
      400,
      "INVALID_USERNAME",
      "Administrator username must be 3-40 characters using only letters, numbers, dots, underscores, or hyphens."
    );
  }
  const password = body.password ?? "";
  if (password.length < 10) {
    throw new ApiError(400, "WEAK_PASSWORD", "Administrator bootstrap password must be at least 10 characters long.");
  }
  try {
    validatePasswordStrength(password);
  } catch (e: any) {
    throw new ApiError(400, "WEAK_PASSWORD", e.message);
  }

  // Strictly one-time: refuse if any active SUPER_ADMIN already exists
  const existingAdmins = await ctx.db.collection("admins").get();
  const hasActiveSuperAdmin = existingAdmins.docs.some(
    (d) => d.data().active === true && d.data().role === "SUPER_ADMIN"
  );
  if (hasActiveSuperAdmin) {
    throw new ApiError(
      409,
      "ADMIN_ALREADY_BOOTSTRAPPED",
      "An active Super Admin already exists. Initial bootstrap is locked."
    );
  }

  const displayName = (body.displayName ?? "Primary Administrator").trim() || "Primary Administrator";
  const passwordHash = await hashPasswordPbkdf2(password);
  const now = ctx.now ? ctx.now() : Date.now();
  const permissions = ROLE_DEFAULT_PERMISSIONS.SUPER_ADMIN;

  const createdAuth = await ctx.auth.createUser({
    displayName,
    disabled: false,
  });
  const uid = createdAuth.uid;

  try {
    await ctx.auth.setCustomUserClaims(uid, {
      admin: true,
      role: "SUPER_ADMIN",
      permissions,
    });

    await ctx.db.collection("admins").doc(uid).set(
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

    await ctx.db.collection("adminCredentials").doc(uid).set(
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

    await ctx.db.collection("users").doc(uid).set(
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

    await writeAuditLog(ctx, {
      actorUid: uid,
      actorEmail: username,
      actionType: "ADMIN_BOOTSTRAPPED",
      targetType: "admin",
      targetId: uid,
      details: { username, role: "SUPER_ADMIN", via: "http_bootstrap" },
    });
  } catch (err) {
    await ctx.auth.deleteUser(uid).catch(() => undefined);
    throw new ApiError(500, "ADMIN_BOOTSTRAP_FAILED", "Failed to provision initial administrator cleanly.");
  }

  return {
    ok: true,
    uid,
    username,
    displayName,
    role: "SUPER_ADMIN",
    temporaryLoginEnabled: true,
  };
}
