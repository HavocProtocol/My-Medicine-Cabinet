import {
  bindPermanentAdminEmail,
  bootstrapInitialAdmin,
  signInTemporaryAdmin,
  signInWithEmail,
  signUpWithEmail,
  writeAuditLog,
} from "./authService";
import {
  changeOwnPassword,
  deleteOwnAccount,
  requestPasswordReset,
  updateOwnEmail,
} from "./accountService";
import {
  adminOverrideSubscription,
  cancelOwnSubscription,
  getSubscriptionForUid,
  processBillingWebhookEvent,
  restorePurchasesForUid,
  verifyAndActivatePurchase,
} from "./subscriptionService";
import {
  adminDeleteUser,
  broadcastAdminNotification,
  getAnalyticsReport,
  getOverviewStats,
  getUserDetailAdmin,
  listPremiumSubscriptionsAdmin,
  listUsersPaginated,
  reconcileSubscriptionsAdmin,
  requireAdmin,
  updateAdminRoleAndPermissions,
  updateAppConfigAdmin,
  updateBugReportAdmin,
  updateSupportTicketAdmin,
  updateUserAccountStatus,
} from "./adminService";
import { timingSafeEqualStrings } from "./securityCrypto";
import {
  handleBugReportWebhook,
  handleSupportWebhook,
  relayCloseSupportTopic,
  relayCreateSupportTopic,
  relayPollSupportUpdates,
  relaySendSupportMessage,
  relaySubmitBugReport,
} from "./telegramService";
import { ApiError, BackendContext } from "./types";

export const NAMED_DATABASE_ID = "ai-studio-android-mymedici-96120c47-bea9-46fc-bb55-4e3bd2e1f774";

export interface HttpReq {
  method: string;
  path: string;
  headers: Record<string, string | undefined>;
  query: Record<string, string | undefined>;
  body: any;
}

export interface HttpRes {
  status(code: number): HttpRes;
  json(payload: unknown): void;
}

function getHeaderCaseInsensitive(
  headers: Record<string, string | undefined>,
  name: string
): string | undefined {
  const lower = name.toLowerCase();
  for (const [k, v] of Object.entries(headers)) {
    if (k.toLowerCase() === lower) return v;
  }
  return undefined;
}

async function requireAuthenticatedUid(ctx: BackendContext, authHeader?: string): Promise<string> {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    throw new ApiError(401, "UNAUTHENTICATED", "Missing bearer token.");
  }
  const token = authHeader.slice("Bearer ".length).trim();
  const decoded = await ctx.auth.verifyIdToken(token, true);
  return decoded.uid;
}

async function optionalAuthenticatedUid(ctx: BackendContext, authHeader?: string): Promise<string | null> {
  if (!authHeader || !authHeader.startsWith("Bearer ")) {
    return null;
  }
  const token = authHeader.slice("Bearer ".length).trim();
  if (!token) return null;
  try {
    const decoded = await ctx.auth.verifyIdToken(token, false);
    return decoded.uid;
  } catch {
    return null;
  }
}

export function createApiHandler(ctx: BackendContext) {
  return async function handleApi(req: HttpReq, res: HttpRes): Promise<void> {
    try {
      const method = req.method.toUpperCase();
      const path = (req.path || "/").replace(/\/+$/, "") || "/";
      const authHeader = getHeaderCaseInsensitive(req.headers, "authorization");

      if (method === "GET" && (path === "/" || path === "/health")) {
        res.status(200).json({ ok: true, databaseId: NAMED_DATABASE_ID, runtime: "cloudflare-compatible" });
        return;
      }

      // --- PUBLIC AUTH ENDPOINTS ---
      if (method === "POST" && path === "/auth/signup") {
        res.status(201).json(await signUpWithEmail(ctx, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/auth/signin") {
        res.status(200).json(await signInWithEmail(ctx, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/auth/admin-signin") {
        res.status(200).json(await signInTemporaryAdmin(ctx, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/auth/password-reset") {
        res.status(200).json(await requestPasswordReset(ctx, req.body ?? {}));
        return;
      }

      // --- ONE-TIME PROTECTED INITIAL ADMIN BOOTSTRAP ---
      if (method === "POST" && path === "/admin/bootstrap") {
        const secretHeader = getHeaderCaseInsensitive(req.headers, "x-bootstrap-secret");
        res.status(201).json(await bootstrapInitialAdmin(ctx, secretHeader, req.body ?? {}));
        return;
      }

      // --- AUTHENTICATED USER ACCOUNT & SUBSCRIPTION ENDPOINTS ---
      if (method === "POST" && path === "/auth/bind-admin-email") {
        const principal = await requireAdmin(ctx, authHeader);
        res.status(200).json(await bindPermanentAdminEmail(ctx, principal.uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/account/change-password") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await changeOwnPassword(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/account/change-email") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await updateOwnEmail(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "DELETE" && path === "/account") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await deleteOwnAccount(ctx, uid, req.body ?? {}));
        return;
      }

      if (method === "GET" && path === "/subscriptions/me") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await getSubscriptionForUid(ctx, uid));
        return;
      }
      if (method === "POST" && path === "/subscriptions/verify") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await verifyAndActivatePurchase(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/subscriptions/restore") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await restorePurchasesForUid(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/subscriptions/cancel") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await cancelOwnSubscription(ctx, uid));
        return;
      }
      if (method === "POST" && path === "/webhooks/billing") {
        const webhookSecret =
          ctx.env?.BILLING_WEBHOOK_SECRET ??
          (typeof process !== "undefined" ? process.env?.BILLING_WEBHOOK_SECRET : undefined);
        const provided = getHeaderCaseInsensitive(req.headers, "x-billing-webhook-secret") ?? "";
        if (webhookSecret && !timingSafeEqualStrings(provided, webhookSecret)) {
          throw new ApiError(401, "INVALID_WEBHOOK_SECRET", "Invalid billing webhook secret.");
        }
        res.status(200).json(await processBillingWebhookEvent(ctx, req.body ?? {}));
        return;
      }

      // --- SERVER-SIDE TELEGRAM RELAY & WEBHOOKS ---
      if (method === "POST" && path === "/telegram/support/topics") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await relayCreateSupportTopic(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/telegram/support/messages") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await relaySendSupportMessage(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "GET" && path === "/telegram/support/updates") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await relayPollSupportUpdates(ctx, uid, req.query.conversationUid));
        return;
      }
      if (method === "POST" && path === "/telegram/support/close") {
        const uid = await requireAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await relayCloseSupportTopic(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/telegram/support/webhook") {
        const tgSecret = getHeaderCaseInsensitive(req.headers, "x-telegram-bot-api-secret-token");
        res.status(200).json(await handleSupportWebhook(ctx, tgSecret, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/telegram/bug-reports") {
        const uid = await optionalAuthenticatedUid(ctx, authHeader);
        res.status(200).json(await relaySubmitBugReport(ctx, uid, req.body ?? {}));
        return;
      }
      if (method === "POST" && path === "/telegram/bug-reports/webhook") {
        const tgSecret = getHeaderCaseInsensitive(req.headers, "x-telegram-bot-api-secret-token");
        res.status(200).json(await handleBugReportWebhook(ctx, tgSecret, req.body ?? {}));
        return;
      }

      // --- ADMIN DASHBOARD CONTROL PLANE ---
      if (method === "GET" && path === "/admin/overview") {
        await requireAdmin(ctx, authHeader, "VIEW_OVERVIEW");
        res.status(200).json(await getOverviewStats(ctx));
        return;
      }
      if (method === "GET" && path === "/admin/users") {
        await requireAdmin(ctx, authHeader, "MANAGE_USERS");
        res.status(200).json(
          await listUsersPaginated(ctx, {
            search: req.query.search,
            role: req.query.role,
            accountStatus: req.query.accountStatus,
            subscriptionStatus: req.query.subscriptionStatus,
            page: req.query.page ? Number(req.query.page) : 1,
            pageSize: req.query.pageSize ? Number(req.query.pageSize) : 20,
          })
        );
        return;
      }
      if (method === "POST" && path.match(/^\/admin\/users\/[^/]+\/status$/)) {
        const targetUid = path.split("/")[3];
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_USERS");
        res.status(200).json(await updateUserAccountStatus(ctx, actor, targetUid, Boolean(req.body?.disabled), req.body?.reason));
        return;
      }
      if (method === "POST" && path.match(/^\/admin\/users\/[^/]+\/revoke-sessions$/)) {
        const targetUid = path.split("/")[3];
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_USERS");
        await ctx.auth.revokeRefreshTokens(targetUid);
        await writeAuditLog(ctx, {
          actorUid: actor.uid,
          actorEmail: actor.email,
          actionType: "USER_SESSIONS_REVOKED",
          targetType: "user",
          targetId: targetUid,
        });
        res.status(200).json({ ok: true, uid: targetUid });
        return;
      }
      if (method === "GET" && path.startsWith("/admin/users/")) {
        const targetUid = path.slice("/admin/users/".length);
        await requireAdmin(ctx, authHeader, "MANAGE_USERS");
        res.status(200).json(await getUserDetailAdmin(ctx, targetUid));
        return;
      }
      if (method === "DELETE" && path.startsWith("/admin/users/")) {
        const targetUid = path.slice("/admin/users/".length);
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_USERS");
        res.status(200).json(await adminDeleteUser(ctx, actor, targetUid, req.body?.confirmation ?? ""));
        return;
      }

      if (method === "GET" && path === "/admin/subscriptions") {
        await requireAdmin(ctx, authHeader, "MANAGE_PREMIUM");
        res.status(200).json(await listPremiumSubscriptionsAdmin(ctx, req.query.status));
        return;
      }
      if (method === "POST" && path === "/admin/subscriptions/reconcile") {
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_PREMIUM");
        res.status(200).json(await reconcileSubscriptionsAdmin(ctx, actor));
        return;
      }
      if (method === "POST" && path.match(/^\/admin\/subscriptions\/[^/]+\/override$/)) {
        const targetUid = path.split("/")[3];
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_PREMIUM");
        res.status(200).json(await adminOverrideSubscription(ctx, actor.uid, actor.email, targetUid, req.body ?? {}));
        return;
      }

      if (method === "PATCH" && path.startsWith("/admin/bug-reports/")) {
        const reportId = path.slice("/admin/bug-reports/".length);
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_BUGS");
        res.status(200).json(await updateBugReportAdmin(ctx, actor, reportId, req.body ?? {}));
        return;
      }
      if (method === "PATCH" && path.startsWith("/admin/support-tickets/")) {
        const conversationId = path.slice("/admin/support-tickets/".length);
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_SUPPORT");
        res.status(200).json(await updateSupportTicketAdmin(ctx, actor, conversationId, req.body ?? {}));
        return;
      }
      if (method === "GET" && path === "/admin/analytics") {
        await requireAdmin(ctx, authHeader, "VIEW_ANALYTICS");
        res.status(200).json(await getAnalyticsReport(ctx, req.query.days ? Number(req.query.days) : 30));
        return;
      }
      if (method === "POST" && path === "/admin/notifications/broadcast") {
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_NOTIFICATIONS");
        res.status(201).json(await broadcastAdminNotification(ctx, actor, req.body ?? {}));
        return;
      }
      if (method === "PUT" && path === "/admin/config") {
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_CONFIG");
        res.status(200).json(await updateAppConfigAdmin(ctx, actor, req.body ?? {}));
        return;
      }
      if (method === "PUT" && path.startsWith("/admin/roles/")) {
        const targetUid = path.slice("/admin/roles/".length);
        const actor = await requireAdmin(ctx, authHeader, "MANAGE_ROLES");
        res.status(200).json(await updateAdminRoleAndPermissions(ctx, actor, targetUid, req.body ?? {}));
        return;
      }

      res.status(404).json({ error: "NOT_FOUND", message: `Unknown route: ${method} ${path}` });
    } catch (err: any) {
      if (err instanceof ApiError) {
        res.status(err.status).json({ error: err.code, message: err.message });
        return;
      }
      res.status(500).json({ error: "INTERNAL_ERROR", message: err?.message || "Unexpected server error." });
    }
  };
}
