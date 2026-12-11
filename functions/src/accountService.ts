import { writeAuditLog } from "./authService";
import { validateEmailFormat, validatePasswordStrength } from "./securityCrypto";
import { ApiError, BackendContext } from "./types";

export async function changeOwnPassword(
  ctx: BackendContext,
  uid: string,
  body: { currentPassword?: string; newPassword?: string; confirmNewPassword?: string }
) {
  const newPassword = body.newPassword ?? "";
  const confirmNewPassword = body.confirmNewPassword ?? "";
  if (newPassword !== confirmNewPassword) {
    throw new ApiError(400, "PASSWORD_MISMATCH", "New passwords do not match.");
  }
  try {
    validatePasswordStrength(newPassword);
  } catch (e: any) {
    throw new ApiError(400, "WEAK_PASSWORD", e.message);
  }

  const user = await ctx.auth.getUser(uid);
  if (!user.email) {
    throw new ApiError(400, "EMAIL_REQUIRED", "Bind a permanent email before setting a standard email password.");
  }
  if (!body.currentPassword) {
    throw new ApiError(400, "REAUTH_REQUIRED", "Current password is required to change your password.");
  }
  try {
    await ctx.auth.verifyEmailPassword(user.email, body.currentPassword);
  } catch {
    throw new ApiError(401, "REAUTH_FAILED", "Current password verification failed.");
  }

  await ctx.auth.updateUser(uid, { password: newPassword });
  await ctx.auth.revokeRefreshTokens(uid);
  const now = ctx.now ? ctx.now() : Date.now();
  await ctx.db.collection("users").doc(uid).update({
    updatedAtMillis: now,
    updatedAt: new Date(now),
  });

  await writeAuditLog(ctx, {
    actorUid: uid,
    actorEmail: user.email,
    actionType: "USER_PASSWORD_CHANGED",
    targetType: "user",
    targetId: uid,
  });

  return { ok: true, uid };
}

export async function updateOwnEmail(
  ctx: BackendContext,
  uid: string,
  body: { currentPassword?: string; newEmail?: string }
) {
  let newEmail: string;
  try {
    newEmail = validateEmailFormat(body.newEmail ?? "");
  } catch (e: any) {
    throw new ApiError(400, "INVALID_EMAIL", e.message);
  }

  const currentAuth = await ctx.auth.getUser(uid);
  if (currentAuth.email && body.currentPassword) {
    try {
      await ctx.auth.verifyEmailPassword(currentAuth.email, body.currentPassword);
    } catch {
      throw new ApiError(401, "REAUTH_FAILED", "Current password verification failed.");
    }
  } else if (currentAuth.email) {
    throw new ApiError(400, "REAUTH_REQUIRED", "Please enter your current password to change email.");
  }

  const conflict = await ctx.auth.getUserByEmail(newEmail);
  if (conflict && conflict.uid !== uid) {
    throw new ApiError(409, "EMAIL_ALREADY_IN_USE", "That email address is already associated with another account.");
  }

  await ctx.auth.updateUser(uid, { email: newEmail, emailVerified: false });
  const now = ctx.now ? ctx.now() : Date.now();
  await ctx.db.collection("users").doc(uid).update({
    email: newEmail,
    emailVerified: false,
    updatedAtMillis: now,
    updatedAt: new Date(now),
  });

  return { ok: true, uid, email: newEmail, emailVerified: false };
}

export async function requestPasswordReset(
  ctx: BackendContext,
  body: { email?: string }
) {
  let email: string;
  try {
    email = validateEmailFormat(body.email ?? "");
  } catch (e: any) {
    throw new ApiError(400, "INVALID_EMAIL", e.message);
  }
  const user = await ctx.auth.getUserByEmail(email);
  if (user) {
    await ctx.auth.generatePasswordResetLink(email);
  }
  // Never reveal account existence in password reset response
  return {
    ok: true,
    message: "If an account exists for that email, a password reset link has been sent.",
  };
}

export async function deleteOwnAccount(
  ctx: BackendContext,
  uid: string,
  body: { currentPassword?: string; reauthConfirmed?: boolean }
) {
  const authUser = await ctx.auth.getUser(uid);
  const adminDoc = await ctx.db.collection("admins").doc(uid).get();
  if (adminDoc.exists && adminDoc.data()?.role === "SUPER_ADMIN") {
    const allAdmins = await ctx.db.collection("admins").get();
    const otherActiveSuperAdmins = allAdmins.docs.filter(
      (d) => d.id !== uid && d.data().active === true && d.data().role === "SUPER_ADMIN"
    );
    if (otherActiveSuperAdmins.length === 0) {
      throw new ApiError(409, "LAST_SUPER_ADMIN", "Cannot delete the only active Super Admin account.");
    }
  }

  if (authUser.email && body.currentPassword) {
    try {
      await ctx.auth.verifyEmailPassword(authUser.email, body.currentPassword);
    } catch {
      throw new ApiError(401, "REAUTH_FAILED", "Re-authentication failed. Please verify your password.");
    }
  } else if (!body.reauthConfirmed) {
    throw new ApiError(400, "REAUTH_REQUIRED", "Recent authentication confirmation is required to delete your account.");
  }

  const now = ctx.now ? ctx.now() : Date.now();
  const subDoc = await ctx.db.collection("subscriptions").doc(uid).get();

  // Retain de-identified billing/subscription audit snapshot if needed for financial reconciliation
  await ctx.db.collection("deletedAccountRetentions").doc(uid).set({
    formerUid: uid,
    hadSubscription: Boolean(subDoc.exists && subDoc.data()?.status && subDoc.data()?.status !== "FREE"),
    lastSubscriptionStatus: subDoc.data()?.status ?? "FREE",
    lastPlanId: subDoc.data()?.planId ?? null,
    deletedAtMillis: now,
    deletedBy: "SELF",
  });

  // Clean up personal PII and owned cabinet subcollections
  const meds = await ctx.db.collection("users").doc(uid).collection("medicines").get();
  for (const m of meds.docs) {
    await ctx.db.collection("users").doc(uid).collection("medicines").doc(m.id).delete();
  }
  await ctx.db.collection("users").doc(uid).delete();
  await ctx.db.collection("subscriptions").doc(uid).delete().catch(() => undefined);
  await ctx.db.collection("admins").doc(uid).delete().catch(() => undefined);
  await ctx.db.collection("adminCredentials").doc(uid).delete().catch(() => undefined);

  await writeAuditLog(ctx, {
    actorUid: uid,
    actorEmail: null,
    actionType: "ACCOUNT_SELF_DELETED",
    targetType: "user",
    targetId: uid,
    details: { retainedBillingMetadataOnly: true },
  });

  await ctx.auth.deleteUser(uid);
  return { ok: true, deletedUid: uid };
}
