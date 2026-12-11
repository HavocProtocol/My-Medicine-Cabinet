import { writeAuditLog } from "./authService";
import { adminOverrideSubscription, getSubscriptionForUid } from "./subscriptionService";
import {
  AccountRole,
  AdminPermission,
  ApiError,
  BackendContext,
  ROLE_DEFAULT_PERMISSIONS,
  SubscriptionStatus,
} from "./types";

export interface AdminPrincipal {
  uid: string;
  email: string | null;
  role: AccountRole;
  permissions: AdminPermission[];
}

export async function requireAdmin(
  ctx: BackendContext,
  authorizationHeader?: string,
  requiredPermission?: AdminPermission
): Promise<AdminPrincipal> {
  if (!authorizationHeader || !authorizationHeader.startsWith("Bearer ")) {
    throw new ApiError(401, "UNAUTHENTICATED", "Missing bearer authorization token.");
  }
  const token = authorizationHeader.slice("Bearer ".length).trim();
  const decoded = await ctx.auth.verifyIdToken(token, true);
  const adminDoc = await ctx.db.collection("admins").doc(decoded.uid).get();
  const adminData = adminDoc.data();

  const hasClaim = decoded.admin === true;
  const hasActiveAdminDoc = adminDoc.exists && adminData?.active === true;
  if (!hasClaim || !hasActiveAdminDoc) {
    throw new ApiError(403, "ADMIN_ACCESS_DENIED", "Verified administrator privileges are required.");
  }

  const role = (adminData?.role || "SUPER_ADMIN") as AccountRole;
  const permissions: AdminPermission[] = Array.isArray(adminData?.permissions)
    ? adminData.permissions
    : ROLE_DEFAULT_PERMISSIONS[role] ?? [];

  if (requiredPermission && role !== "SUPER_ADMIN" && !permissions.includes(requiredPermission)) {
    throw new ApiError(403, "PERMISSION_DENIED", `Missing required admin permission: ${requiredPermission}`);
  }

  return {
    uid: decoded.uid,
    email: decoded.email ?? adminData?.email ?? null,
    role,
    permissions,
  };
}

export async function getOverviewStats(ctx: BackendContext) {
  const [usersSnap, subsSnap, bugsSnap, supportSnap, notifSnap, auditSnap] = await Promise.all([
    ctx.db.collection("users").get(),
    ctx.db.collection("subscriptions").get(),
    ctx.db.collection("bugReports").get(),
    ctx.db.collection("supportConversations").get(),
    ctx.db.collection("adminNotifications").get(),
    ctx.db.collection("adminAuditLogs").get(),
  ]);

  const users = usersSnap.docs.map((d) => d.data());
  const subs = subsSnap.docs.map((d) => d.data());
  const bugs = bugsSnap.docs.map((d) => d.data());
  const support = supportSnap.docs.map((d) => d.data());
  const now = ctx.now ? ctx.now() : Date.now();
  const last7Days = now - 7 * 24 * 60 * 60 * 1000;

  const activeSubscribers = subs.filter(
    (s) =>
      (s.status === "ACTIVE" || s.status === "TRIAL" || s.status === "GRACE_PERIOD") &&
      (s.expiresAtMillis == null || s.expiresAtMillis > now)
  ).length;

  return {
    totalUsers: users.length,
    activeUsers: users.filter((u) => u.accountStatus !== "DISABLED").length,
    disabledUsers: users.filter((u) => u.accountStatus === "DISABLED").length,
    activePremiumSubscribers: activeSubscribers,
    freeUsers: Math.max(0, users.length - activeSubscribers),
    newSignupsLast7Days: users.filter((u) => (u.createdAtMillis ?? 0) >= last7Days).length,
    openBugReports: bugs.filter((b) => !["RESOLVED", "REJECTED"].includes(b.status ?? "NEW")).length,
    totalBugReports: bugs.length,
    openSupportConversations: support.filter((c) => c.status !== "CLOSED").length,
    totalSupportConversations: support.length,
    unreadAdminNotifications: notifSnap.docs.filter((n) => n.data().read !== true).length,
    recentAuditEventsCount: auditSnap.docs.length,
  };
}

export async function listUsersPaginated(
  ctx: BackendContext,
  query: { search?: string; role?: string; accountStatus?: string; subscriptionStatus?: string; page?: number; pageSize?: number }
) {
  const usersSnap = await ctx.db.collection("users").get();
  let items = usersSnap.docs.map((d) => ({ ...d.data(), uid: d.id }));

  const search = (query.search ?? "").trim().toLowerCase();
  if (search) {
    items = items.filter(
      (u: any) =>
        (u.displayName ?? "").toLowerCase().includes(search) ||
        (u.email ?? "").toLowerCase().includes(search) ||
        (u.userId ?? u.uid ?? "").toLowerCase().includes(search)
    );
  }
  if (query.role && query.role !== "ALL") {
    items = items.filter((u: any) => (u.role ?? "USER") === query.role);
  }
  if (query.accountStatus && query.accountStatus !== "ALL") {
    items = items.filter((u: any) => (u.accountStatus ?? "ACTIVE") === query.accountStatus);
  }
  if (query.subscriptionStatus && query.subscriptionStatus !== "ALL") {
    items = items.filter((u: any) => (u.subscriptionStatus ?? "FREE") === query.subscriptionStatus);
  }

  items.sort((a: any, b: any) => (b.createdAtMillis ?? 0) - (a.createdAtMillis ?? 0));
  const page = Math.max(1, Number(query.page ?? 1));
  const pageSize = Math.min(100, Math.max(1, Number(query.pageSize ?? 20)));
  const start = (page - 1) * pageSize;

  return {
    total: items.length,
    page,
    pageSize,
    items: items.slice(start, start + pageSize),
  };
}

export async function updateUserAccountStatus(
  ctx: BackendContext,
  actor: AdminPrincipal,
  targetUid: string,
  disabled: boolean,
  reason?: string
) {
  if (actor.uid === targetUid && disabled) {
    throw new ApiError(409, "SELF_DISABLE_BLOCKED", "You cannot disable your own active administrator account.");
  }
  const now = ctx.now ? ctx.now() : Date.now();
  await ctx.auth.updateUser(targetUid, { disabled });
  if (disabled) {
    await ctx.auth.revokeRefreshTokens(targetUid);
  }
  await ctx.db.collection("users").doc(targetUid).update({
    accountStatus: disabled ? "DISABLED" : "ACTIVE",
    updatedAtMillis: now,
  });

  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: disabled ? "USER_DISABLED" : "USER_ENABLED",
    targetType: "user",
    targetId: targetUid,
    details: { reason: reason ?? "" },
  });

  return { uid: targetUid, accountStatus: disabled ? "DISABLED" : "ACTIVE" };
}

export async function adminDeleteUser(
  ctx: BackendContext,
  actor: AdminPrincipal,
  targetUid: string,
  confirmation: string
) {
  if (actor.uid === targetUid) {
    throw new ApiError(409, "SELF_DELETE_BLOCKED", "Cannot delete your own logged-in administrator account from dashboard.");
  }
  if (confirmation !== targetUid && confirmation !== "DELETE") {
    throw new ApiError(400, "CONFIRMATION_REQUIRED", "Explicit deletion confirmation is required.");
  }

  const targetAdmin = await ctx.db.collection("admins").doc(targetUid).get();
  if (targetAdmin.exists && targetAdmin.data()?.role === "SUPER_ADMIN") {
    const allAdmins = await ctx.db.collection("admins").get();
    const remainingSupers = allAdmins.docs.filter(
      (d) => d.id !== targetUid && d.data().active === true && d.data().role === "SUPER_ADMIN"
    );
    if (remainingSupers.length === 0) {
      throw new ApiError(409, "LAST_SUPER_ADMIN", "Cannot delete the last active Super Admin.");
    }
  }

  const now = ctx.now ? ctx.now() : Date.now();
  const subDoc = await ctx.db.collection("subscriptions").doc(targetUid).get();
  await ctx.db.collection("deletedAccountRetentions").doc(targetUid).set({
    formerUid: targetUid,
    lastSubscriptionStatus: subDoc.data()?.status ?? "FREE",
    lastPlanId: subDoc.data()?.planId ?? null,
    deletedAtMillis: now,
    deletedBy: actor.uid,
  });

  const meds = await ctx.db.collection("users").doc(targetUid).collection("medicines").get();
  for (const m of meds.docs) {
    await ctx.db.collection("users").doc(targetUid).collection("medicines").doc(m.id).delete();
  }
  await ctx.db.collection("users").doc(targetUid).delete();
  await ctx.db.collection("subscriptions").doc(targetUid).delete().catch(() => undefined);
  await ctx.db.collection("admins").doc(targetUid).delete().catch(() => undefined);
  await ctx.db.collection("adminCredentials").doc(targetUid).delete().catch(() => undefined);
  await ctx.auth.deleteUser(targetUid);

  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "ADMIN_USER_DELETED",
    targetType: "user",
    targetId: targetUid,
  });

  return { ok: true, deletedUid: targetUid };
}

export async function updateBugReportAdmin(
  ctx: BackendContext,
  actor: AdminPrincipal,
  reportId: string,
  body: { status?: string; adminNote?: string; assignedAdminUid?: string; duplicateOfId?: string }
) {
  const allowedStatuses = ["NEW", "UNDER_REVIEW", "IN_PROGRESS", "RESOLVED", "REJECTED"];
  if (body.status && !allowedStatuses.includes(body.status)) {
    throw new ApiError(400, "INVALID_STATUS", "Invalid bug report status.");
  }
  const ref = ctx.db.collection("bugReports").doc(reportId);
  const existing = await ref.get();
  if (!existing.exists) {
    throw new ApiError(404, "NOT_FOUND", "Bug report not found.");
  }
  const now = ctx.now ? ctx.now() : Date.now();
  const patch: Record<string, unknown> = { updatedAtMillis: now };
  if (body.status) patch.status = body.status;
  if (body.adminNote !== undefined) patch.adminNote = body.adminNote.slice(0, 1500);
  if (body.assignedAdminUid !== undefined) patch.assignedAdminUid = body.assignedAdminUid;
  if (body.duplicateOfId !== undefined) patch.duplicateOfId = body.duplicateOfId;

  await ref.update(patch);
  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "BUG_REPORT_UPDATED",
    targetType: "bugReport",
    targetId: reportId,
    details: patch,
  });

  return { id: reportId, ...(existing.data() ?? {}), ...patch };
}

export async function updateSupportTicketAdmin(
  ctx: BackendContext,
  actor: AdminPrincipal,
  conversationId: string,
  body: { status?: string; internalNote?: string; replyText?: string }
) {
  const allowedStatuses = ["OPEN", "WAITING_FOR_SUPPORT", "REPLIED", "CLOSED"];
  if (body.status && !allowedStatuses.includes(body.status)) {
    throw new ApiError(400, "INVALID_STATUS", "Invalid support ticket status.");
  }
  const ref = ctx.db.collection("supportConversations").doc(conversationId);
  const existing = await ref.get();
  if (!existing.exists) {
    throw new ApiError(404, "NOT_FOUND", "Support conversation not found.");
  }

  const now = ctx.now ? ctx.now() : Date.now();
  const patch: Record<string, unknown> = { updatedAtMillis: now };
  if (body.status) patch.status = body.status;
  if (body.internalNote !== undefined) patch.internalNote = body.internalNote.slice(0, 1500);

  if (body.replyText && body.replyText.trim().length > 0) {
    const msgRef = ref.collection("messages").doc();
    await msgRef.set({
      messageId: msgRef.id,
      conversationId,
      senderType: "SUPPORT_AGENT",
      senderName: actor.email ?? "Support Admin",
      messageText: body.replyText.trim().slice(0, 2000),
      createdAtMillis: now,
    });
    patch.status = body.status ?? "REPLIED";
    patch.lastMessagePreview = body.replyText.trim().slice(0, 120);
  }

  await ref.update(patch);
  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "SUPPORT_CONVERSATION_UPDATED",
    targetType: "supportConversation",
    targetId: conversationId,
    details: { status: patch.status, addedReply: Boolean(body.replyText?.trim()) },
  });

  return { id: conversationId, ...(existing.data() ?? {}), ...patch };
}

export async function updateAppConfigAdmin(
  ctx: BackendContext,
  actor: AdminPrincipal,
  body: {
    maintenanceMode?: boolean;
    maintenanceMessage?: string;
    minimumSupportedVersion?: string;
    latestVersion?: string;
    announcementBanner?: string;
    featureFlags?: Record<string, boolean>;
  }
) {
  // Never store secret keys in public appConfig
  const forbiddenKeys = ["TELEGRAM_BOT_TOKEN", "BUG_REPORT_BOT_TOKEN", "apiKey", "secret"];
  for (const key of Object.keys(body as Record<string, unknown>)) {
    if (forbiddenKeys.some((f) => key.toLowerCase().includes(f.toLowerCase()))) {
      throw new ApiError(400, "SECRET_IN_CONFIG_FORBIDDEN", "Secrets cannot be stored in App Configuration.");
    }
  }
  const now = ctx.now ? ctx.now() : Date.now();
  const ref = ctx.db.collection("appConfig").doc("global");
  const existing = (await ref.get()).data() ?? {};
  const next = {
    maintenanceMode: body.maintenanceMode ?? existing.maintenanceMode ?? false,
    maintenanceMessage: body.maintenanceMessage ?? existing.maintenanceMessage ?? "",
    minimumSupportedVersion: body.minimumSupportedVersion ?? existing.minimumSupportedVersion ?? "1.0",
    latestVersion: body.latestVersion ?? existing.latestVersion ?? "1.0",
    announcementBanner: body.announcementBanner ?? existing.announcementBanner ?? "",
    featureFlags: {
      aiVoiceSearchEnabled: true,
      aiOnlineSearchEnabled: true,
      liveChatSupportEnabled: true,
      bugReportingEnabled: true,
      ...(existing.featureFlags ?? {}),
      ...(body.featureFlags ?? {}),
    },
    updatedAtMillis: now,
    updatedByUid: actor.uid,
  };
  await ref.set(next, { merge: true });

  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "APP_CONFIG_UPDATED",
    targetType: "appConfig",
    targetId: "global",
    details: { maintenanceMode: next.maintenanceMode, minimumSupportedVersion: next.minimumSupportedVersion },
  });

  return next;
}

export async function updateAdminRoleAndPermissions(
  ctx: BackendContext,
  actor: AdminPrincipal,
  targetUid: string,
  body: { role?: AccountRole; permissions?: AdminPermission[]; active?: boolean }
) {
  if (actor.role !== "SUPER_ADMIN") {
    throw new ApiError(403, "SUPER_ADMIN_REQUIRED", "Only a Super Admin can modify administrator roles.");
  }
  const targetRole = body.role ?? "SUPPORT_MANAGER";
  const active = body.active ?? true;

  const adminsSnap = await ctx.db.collection("admins").get();
  const targetExisting = adminsSnap.docs.find((d) => d.id === targetUid)?.data();
  if (targetExisting?.role === "SUPER_ADMIN" && (!active || targetRole !== "SUPER_ADMIN")) {
    const remainingSupers = adminsSnap.docs.filter(
      (d) => d.id !== targetUid && d.data().active === true && d.data().role === "SUPER_ADMIN"
    );
    if (remainingSupers.length === 0) {
      throw new ApiError(409, "LAST_SUPER_ADMIN", "Cannot demote or disable the last active Super Admin.");
    }
  }

  const permissions = body.permissions ?? ROLE_DEFAULT_PERMISSIONS[targetRole] ?? [];
  const now = ctx.now ? ctx.now() : Date.now();
  await ctx.auth.setCustomUserClaims(targetUid, {
    admin: active && targetRole !== "USER",
    role: targetRole,
    permissions,
  });
  await ctx.db.collection("admins").doc(targetUid).set(
    {
      uid: targetUid,
      role: targetRole,
      permissions,
      active: active && targetRole !== "USER",
      updatedAtMillis: now,
    },
    { merge: true }
  );
  await ctx.db.collection("users").doc(targetUid).set(
    {
      role: targetRole,
      updatedAtMillis: now,
    },
    { merge: true }
  );

  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "ADMIN_ROLE_UPDATED",
    targetType: "admin",
    targetId: targetUid,
    details: { role: targetRole, permissions, active },
  });

  return { uid: targetUid, role: targetRole, permissions, active };
}

export async function broadcastAdminNotification(
  ctx: BackendContext,
  actor: AdminPrincipal,
  body: { title?: string; message?: string; category?: string; targetUid?: string | null }
) {
  const title = (body.title ?? "").trim();
  const message = (body.message ?? "").trim();
  if (!title || !message) {
    throw new ApiError(400, "INVALID_NOTIFICATION", "Title and message are required.");
  }
  const now = ctx.now ? ctx.now() : Date.now();
  const ref = ctx.db.collection("adminNotifications").doc();
  const payload = {
    notificationId: ref.id,
    title: title.slice(0, 120),
    message: message.slice(0, 1000),
    category: body.category ?? "SYSTEM",
    targetUid: body.targetUid ?? null,
    read: false,
    createdByUid: actor.uid,
    createdAtMillis: now,
  };
  await ref.set(payload);

  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "ADMIN_NOTIFICATION_BROADCAST",
    targetType: "notification",
    targetId: ref.id,
    details: { category: payload.category, targetUid: payload.targetUid },
  });

  return payload;
}

export async function getAnalyticsReport(ctx: BackendContext, daysWindow = 30) {
  const now = ctx.now ? ctx.now() : Date.now();
  const cutoff = now - Math.max(1, daysWindow) * 24 * 60 * 60 * 1000;
  const [usersSnap, subsSnap, bugsSnap, supportSnap] = await Promise.all([
    ctx.db.collection("users").get(),
    ctx.db.collection("subscriptions").get(),
    ctx.db.collection("bugReports").get(),
    ctx.db.collection("supportConversations").get(),
  ]);

  const usersInWindow = usersSnap.docs.filter((d) => (d.data().createdAtMillis ?? 0) >= cutoff);
  const subs = subsSnap.docs.map((d) => d.data());
  const bugs = bugsSnap.docs.map((d) => d.data());
  const support = supportSnap.docs.map((d) => d.data());

  const bugCategories: Record<string, number> = {};
  for (const b of bugs) {
    const cat = b.category || "other";
    bugCategories[cat] = (bugCategories[cat] ?? 0) + 1;
  }

  return {
    windowDays: daysWindow,
    registrationsCount: usersInWindow.length,
    totalUsersCount: usersSnap.docs.length,
    premiumStatusBreakdown: {
      ACTIVE: subs.filter((s) => s.status === "ACTIVE").length,
      TRIAL: subs.filter((s) => s.status === "TRIAL").length,
      CANCELLED: subs.filter((s) => s.status === "CANCELLED").length,
      EXPIRED: subs.filter((s) => s.status === "EXPIRED").length,
      PAYMENT_FAILED: subs.filter((s) => s.status === "PAYMENT_FAILED").length,
      FREE: Math.max(0, usersSnap.docs.length - subs.filter((s) => s.status && s.status !== "FREE").length),
    },
    bugCategoryBreakdown: bugCategories,
    supportStatusBreakdown: {
      OPEN: support.filter((c) => c.status === "OPEN").length,
      WAITING_FOR_SUPPORT: support.filter((c) => c.status === "WAITING_FOR_SUPPORT").length,
      REPLIED: support.filter((c) => c.status === "REPLIED").length,
      CLOSED: support.filter((c) => c.status === "CLOSED").length,
    },
    // Honestly declare uninstrumented client metrics as unavailable instead of fabricated 0
    featureUsageCountsAvailable: false,
    revenueTotalUsdAvailable: false,
  };
}

export async function listPremiumSubscriptionsAdmin(ctx: BackendContext, statusFilter?: string) {
  const subsSnap = await ctx.db.collection("subscriptions").get();
  let list = subsSnap.docs.map((d) => ({ uid: d.id, ...d.data() }));
  if (statusFilter && statusFilter !== "ALL") {
    list = list.filter((s: any) => s.status === statusFilter);
  }
  return { total: list.length, items: list };
}

export async function reconcileSubscriptionsAdmin(ctx: BackendContext, actor: AdminPrincipal) {
  const subsSnap = await ctx.db.collection("subscriptions").get();
  let transitioned = 0;
  for (const doc of subsSnap.docs) {
    const before = doc.data().status;
    const after = (await getSubscriptionForUid(ctx, doc.id)).status;
    if (before !== after) transitioned++;
  }
  await writeAuditLog(ctx, {
    actorUid: actor.uid,
    actorEmail: actor.email,
    actionType: "SUBSCRIPTIONS_RECONCILED",
    targetType: "subscriptions",
    targetId: "batch",
    details: { checked: subsSnap.docs.length, transitioned },
  });
  return { checked: subsSnap.docs.length, transitioned };
}

export async function getUserDetailAdmin(ctx: BackendContext, targetUid: string) {
  const [userDoc, sub, adminDoc] = await Promise.all([
    ctx.db.collection("users").doc(targetUid).get(),
    getSubscriptionForUid(ctx, targetUid),
    ctx.db.collection("admins").doc(targetUid).get(),
  ]);
  if (!userDoc.exists) {
    throw new ApiError(404, "USER_NOT_FOUND", "User profile not found.");
  }
  return {
    user: userDoc.data(),
    subscription: sub,
    adminRecord: adminDoc.exists ? adminDoc.data() : null,
  };
}
