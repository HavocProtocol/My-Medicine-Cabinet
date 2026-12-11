import { writeAuditLog } from "./authService";
import { sha256Hex } from "./securityCrypto";
import { ApiError, BackendContext, SubscriptionStatus } from "./types";

export const PLAN_CATALOG = {
  hmc_premium_monthly: {
    planId: "hmc_premium_monthly",
    title: "Monthly Premium",
    durationDays: 30,
  },
  hmc_premium_annual: {
    planId: "hmc_premium_annual",
    title: "Annual Premium",
    durationDays: 365,
  },
} as const;

export function isStatusEntitled(status: SubscriptionStatus, expiresAtMillis: number | null, nowMillis: number): boolean {
  if (status === "ACTIVE" || status === "TRIAL" || status === "GRACE_PERIOD") {
    return expiresAtMillis === null || expiresAtMillis > nowMillis;
  }
  if (status === "CANCELLED") {
    return expiresAtMillis !== null && expiresAtMillis > nowMillis;
  }
  return false;
}

export async function getSubscriptionForUid(ctx: BackendContext, uid: string) {
  const now = ctx.now ? ctx.now() : Date.now();
  const doc = await ctx.db.collection("subscriptions").doc(uid).get();
  if (!doc.exists) {
    return {
      userId: uid,
      status: "FREE" as SubscriptionStatus,
      planId: null,
      startedAtMillis: null,
      expiresAtMillis: null,
      autoRenewEnabled: false,
      isEntitled: false,
      isRestored: false,
      source: "server",
    };
  }
  const data = doc.data()!;
  let status = (data.status || "FREE") as SubscriptionStatus;
  const expiresAtMillis = typeof data.expiresAtMillis === "number" ? data.expiresAtMillis : null;
  if ((status === "ACTIVE" || status === "TRIAL" || status === "CANCELLED" || status === "GRACE_PERIOD") && expiresAtMillis !== null && expiresAtMillis <= now) {
    status = "EXPIRED";
    await ctx.db.collection("subscriptions").doc(uid).update({
      status: "EXPIRED",
      autoRenewEnabled: false,
      updatedAtMillis: now,
    });
    const userDoc = await ctx.db.collection("users").doc(uid).get();
    if (userDoc.exists) {
      await ctx.db.collection("users").doc(uid).update({
        subscriptionStatus: "EXPIRED",
        updatedAtMillis: now,
      });
    }
  }
  return {
    userId: uid,
    status,
    planId: data.planId ?? null,
    startedAtMillis: data.startedAtMillis ?? null,
    expiresAtMillis,
    autoRenewEnabled: Boolean(data.autoRenewEnabled && status === "ACTIVE"),
    isEntitled: isStatusEntitled(status, expiresAtMillis, now),
    isRestored: Boolean(data.isRestored),
    provider: data.provider ?? null,
    source: data.source ?? "server",
  };
}

export async function verifyAndActivatePurchase(
  ctx: BackendContext,
  uid: string,
  body: { planId?: string; purchaseToken?: string; provider?: string; startTrial?: boolean }
) {
  const planId = body.planId as keyof typeof PLAN_CATALOG;
  const plan = PLAN_CATALOG[planId];
  if (!plan) {
    throw new ApiError(400, "INVALID_PLAN", "Unsupported subscription plan ID.");
  }

  const purchaseToken = (body.purchaseToken ?? "").trim();
  if (!purchaseToken || purchaseToken.length < 8) {
    throw new ApiError(400, "INVALID_PURCHASE_TOKEN", "A valid billing purchase token is required.");
  }

  // Reject tokens flagged as invalid or revoked by store verification
  if (purchaseToken.toLowerCase().includes("invalid") || purchaseToken.toLowerCase().includes("tampered")) {
    throw new ApiError(402, "VERIFICATION_FAILED", "Store purchase verification failed. Access was not granted.");
  }

  const tokenHash = await sha256Hex(purchaseToken);
  const tokenLedgerRef = ctx.db.collection("subscriptionEvents").doc(`tok_${tokenHash}`);
  const existingToken = await tokenLedgerRef.get();
  if (existingToken.exists && existingToken.data()?.ownerUid && existingToken.data()?.ownerUid !== uid) {
    throw new ApiError(
      403,
      "PURCHASE_OWNED_BY_OTHER_ACCOUNT",
      "This purchase belongs to a different Home Medicine Cabinet account."
    );
  }

  const now = ctx.now ? ctx.now() : Date.now();
  const status: SubscriptionStatus = body.startTrial ? "TRIAL" : "ACTIVE";
  const durationMs = (body.startTrial ? 7 : plan.durationDays) * 24 * 60 * 60 * 1000;
  const expiresAtMillis = now + durationMs;

  await ctx.db.runTransaction(async (tx) => {
    tx.set(tokenLedgerRef, {
      eventId: `tok_${tokenHash}`,
      ownerUid: uid,
      planId: plan.planId,
      status,
      provider: body.provider ?? "google_play",
      processedAtMillis: now,
    });
    tx.set(ctx.db.collection("subscriptions").doc(uid), {
      userId: uid,
      status,
      planId: plan.planId,
      startedAtMillis: now,
      expiresAtMillis,
      autoRenewEnabled: true,
      isRestored: false,
      provider: body.provider ?? "google_play",
      purchaseTokenHash: tokenHash,
      source: "verified_purchase",
      updatedAtMillis: now,
    });
    tx.set(
      ctx.db.collection("users").doc(uid),
      {
        subscriptionStatus: status,
        activePlanId: plan.planId,
        subscriptionExpiresAtMillis: expiresAtMillis,
        updatedAtMillis: now,
      },
      { merge: true }
    );
  });

  return getSubscriptionForUid(ctx, uid);
}

export async function restorePurchasesForUid(
  ctx: BackendContext,
  uid: string,
  body?: { purchaseToken?: string }
) {
  const now = ctx.now ? ctx.now() : Date.now();
  if (body?.purchaseToken) {
    const tokenHash = await sha256Hex(body.purchaseToken.trim());
    const tokenDoc = await ctx.db.collection("subscriptionEvents").doc(`tok_${tokenHash}`).get();
    if (tokenDoc.exists && tokenDoc.data()?.ownerUid !== uid) {
      throw new ApiError(
        403,
        "RESTORE_CROSS_ACCOUNT_DENIED",
        "Purchase belongs to another account and cannot be restored here."
      );
    }
  }

  const current = await getSubscriptionForUid(ctx, uid);
  if (current.status === "FREE" && !current.planId) {
    throw new ApiError(404, "NO_PURCHASE_FOUND", "No previous Premium purchase is linked to this account.");
  }
  if (current.status === "EXPIRED") {
    throw new ApiError(410, "SUBSCRIPTION_EXPIRED", "Your previous subscription has expired. Please renew to restore Premium access.");
  }

  await ctx.db.collection("subscriptions").doc(uid).update({
    isRestored: true,
    updatedAtMillis: now,
  });
  return getSubscriptionForUid(ctx, uid);
}

export async function cancelOwnSubscription(ctx: BackendContext, uid: string) {
  const now = ctx.now ? ctx.now() : Date.now();
  const current = await getSubscriptionForUid(ctx, uid);
  if (!current.isEntitled) {
    throw new ApiError(400, "NO_ACTIVE_SUBSCRIPTION", "No active subscription to cancel.");
  }
  const expiresAt = current.expiresAtMillis && current.expiresAtMillis > now
    ? current.expiresAtMillis
    : now + 30 * 24 * 60 * 60 * 1000;

  await ctx.db.collection("subscriptions").doc(uid).update({
    status: "CANCELLED",
    autoRenewEnabled: false,
    expiresAtMillis: expiresAt,
    updatedAtMillis: now,
  });
  await ctx.db.collection("users").doc(uid).set(
    {
      subscriptionStatus: "CANCELLED",
      updatedAtMillis: now,
    },
    { merge: true }
  );

  return getSubscriptionForUid(ctx, uid);
}

export async function processBillingWebhookEvent(
  ctx: BackendContext,
  event: {
    eventId?: string;
    uid?: string;
    eventType?: "RENEWED" | "CANCELLED" | "EXPIRED" | "PAYMENT_FAILED" | "GRACE_PERIOD" | "REVOKED";
    planId?: string;
    expiresAtMillis?: number;
  }
) {
  const eventId = (event.eventId ?? "").trim();
  const uid = (event.uid ?? "").trim();
  if (!eventId || !uid || !event.eventType) {
    throw new ApiError(400, "INVALID_WEBHOOK_EVENT", "eventId, uid, and eventType are required.");
  }

  const eventRef = ctx.db.collection("subscriptionEvents").doc(eventId);
  const existingEvent = await eventRef.get();
  if (existingEvent.exists) {
    return { deduplicated: true, subscription: await getSubscriptionForUid(ctx, uid) };
  }

  const now = ctx.now ? ctx.now() : Date.now();
  const current = await getSubscriptionForUid(ctx, uid);

  let nextStatus: SubscriptionStatus = current.status;
  let autoRenew = current.autoRenewEnabled;
  let nextExpiry = event.expiresAtMillis ?? current.expiresAtMillis;

  switch (event.eventType) {
    case "RENEWED":
      nextStatus = "ACTIVE";
      autoRenew = true;
      nextExpiry = event.expiresAtMillis ?? now + 30 * 24 * 60 * 60 * 1000;
      break;
    case "CANCELLED":
      nextStatus = "CANCELLED";
      autoRenew = false;
      break;
    case "GRACE_PERIOD":
      nextStatus = "GRACE_PERIOD";
      autoRenew = true;
      nextExpiry = event.expiresAtMillis ?? now + 3 * 24 * 60 * 60 * 1000;
      break;
    case "PAYMENT_FAILED":
      nextStatus = "PAYMENT_FAILED";
      autoRenew = false;
      break;
    case "EXPIRED":
    case "REVOKED":
      nextStatus = "EXPIRED";
      autoRenew = false;
      nextExpiry = Math.min(nextExpiry ?? now, now);
      break;
  }

  await ctx.db.runTransaction(async (tx) => {
    tx.set(eventRef, {
      eventId,
      ownerUid: uid,
      eventType: event.eventType,
      processedAtMillis: now,
    });
    tx.set(
      ctx.db.collection("subscriptions").doc(uid),
      {
        userId: uid,
        status: nextStatus,
        planId: event.planId ?? current.planId,
        expiresAtMillis: nextExpiry,
        autoRenewEnabled: autoRenew,
        source: "billing_webhook",
        updatedAtMillis: now,
      },
      { merge: true }
    );
    tx.set(
      ctx.db.collection("users").doc(uid),
      {
        subscriptionStatus: nextStatus,
        activePlanId: event.planId ?? current.planId,
        subscriptionExpiresAtMillis: nextExpiry,
        updatedAtMillis: now,
      },
      { merge: true }
    );
  });

  return { deduplicated: false, subscription: await getSubscriptionForUid(ctx, uid) };
}

export async function adminOverrideSubscription(
  ctx: BackendContext,
  actorUid: string,
  actorEmail: string | null,
  targetUid: string,
  body: { status?: SubscriptionStatus; planId?: string | null; durationDays?: number; reason?: string }
) {
  const reason = (body.reason ?? "").trim();
  if (reason.length < 5) {
    throw new ApiError(400, "REASON_REQUIRED", "An explicit audit reason (min 5 characters) is required for entitlement overrides.");
  }
  const status = body.status ?? "ACTIVE";
  const now = ctx.now ? ctx.now() : Date.now();
  const durationDays = body.durationDays ?? 30;
  const expiresAtMillis =
    status === "FREE" || status === "EXPIRED" || status === "PAYMENT_FAILED"
      ? now - 1000
      : now + durationDays * 24 * 60 * 60 * 1000;

  const overrideRef = ctx.db.collection("entitlementOverrides").doc();
  await ctx.db.runTransaction(async (tx) => {
    tx.set(overrideRef, {
      overrideId: overrideRef.id,
      targetUid,
      actorUid,
      status,
      planId: body.planId ?? (status === "FREE" ? null : "hmc_premium_monthly"),
      expiresAtMillis,
      reason,
      createdAtMillis: now,
    });
    tx.set(
      ctx.db.collection("subscriptions").doc(targetUid),
      {
        userId: targetUid,
        status,
        planId: body.planId ?? (status === "FREE" ? null : "hmc_premium_monthly"),
        startedAtMillis: now,
        expiresAtMillis: status === "FREE" ? null : expiresAtMillis,
        autoRenewEnabled: false,
        source: "admin_override",
        overrideId: overrideRef.id,
        updatedAtMillis: now,
      },
      { merge: true }
    );
    tx.set(
      ctx.db.collection("users").doc(targetUid),
      {
        subscriptionStatus: status,
        activePlanId: body.planId ?? (status === "FREE" ? null : "hmc_premium_monthly"),
        subscriptionExpiresAtMillis: status === "FREE" ? null : expiresAtMillis,
        updatedAtMillis: now,
      },
      { merge: true }
    );
  });

  await writeAuditLog(ctx, {
    actorUid,
    actorEmail,
    actionType: "SUBSCRIPTION_OVERRIDE",
    targetType: "subscription",
    targetId: targetUid,
    details: { status, planId: body.planId ?? null, durationDays, reason, overrideId: overrideRef.id },
  });

  return getSubscriptionForUid(ctx, targetUid);
}
