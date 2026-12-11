import { timingSafeEqualStrings } from "./securityCrypto";
import { ApiError, BackendContext } from "./types";

function readEnvVar(ctx: BackendContext, key: string): string {
  const fromCtx = ctx.env?.[key];
  if (typeof fromCtx === "string") return fromCtx.trim();
  if (typeof process !== "undefined" && process.env && typeof process.env[key] === "string") {
    return process.env[key]!.trim();
  }
  return "";
}

function parseChatId(raw: string): number | null {
  const cleaned = raw.trim().replace(/^"|"$/g, "");
  if (!cleaned) return null;
  const parsed = Number(cleaned);
  return Number.isFinite(parsed) && parsed !== 0 ? parsed : null;
}

function parseAuthorizedIds(raw: string): number[] {
  const cleaned = raw.trim().replace(/^"|"$/g, "");
  if (!cleaned || cleaned === "100001,100002") return [];
  return cleaned
    .split(",")
    .map((s) => Number(s.trim()))
    .filter((n) => Number.isFinite(n) && n > 0);
}

function sameTelegramChat(a: number | null, b: number | null): boolean {
  if (a === null || b === null) return false;
  return (
    a === b ||
    Math.abs(a) === Math.abs(b) ||
    `-100${Math.abs(a)}` === String(b) ||
    `-100${Math.abs(b)}` === String(a)
  );
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

async function callTelegramApi(
  botToken: string,
  method: string,
  payload: Record<string, unknown>
): Promise<{ ok: boolean; result?: any; description?: string; migratedToChatId?: number }> {
  const resp = await fetch(`https://api.telegram.org/bot${botToken}/${method}`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  const data: any = await resp.json().catch(() => ({}));
  if (resp.ok && data?.ok) {
    return { ok: true, result: data.result };
  }
  return {
    ok: false,
    description: data?.description || `Telegram API error (HTTP ${resp.status})`,
    migratedToChatId: data?.parameters?.migrate_to_chat_id,
  };
}

function base64ToUint8Array(b64: string): Uint8Array {
  const binary = atob(b64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function getSupportConfig(ctx: BackendContext) {
  const botToken = readEnvVar(ctx, "TELEGRAM_BOT_TOKEN");
  const supportChatId = parseChatId(readEnvVar(ctx, "TELEGRAM_SUPPORT_CHAT_ID"));
  const webhookSecret = readEnvVar(ctx, "TELEGRAM_WEBHOOK_SECRET");
  const authorizedUserIds = parseAuthorizedIds(readEnvVar(ctx, "TELEGRAM_AUTHORIZED_USER_IDS"));
  return {
    botToken,
    supportChatId,
    webhookSecret,
    authorizedUserIds,
    isConfigured:
      botToken.length > 0 &&
      botToken !== "MY_TELEGRAM_BOT_TOKEN" &&
      supportChatId !== null &&
      supportChatId !== -1001234567890,
  };
}

function getBugConfig(ctx: BackendContext) {
  const botToken = readEnvVar(ctx, "BUG_REPORT_BOT_TOKEN");
  const chatId = parseChatId(readEnvVar(ctx, "BUG_REPORT_CHAT_ID"));
  const webhookSecret = readEnvVar(ctx, "TELEGRAM_WEBHOOK_SECRET");
  const support = getSupportConfig(ctx);

  if (botToken && support.botToken && botToken === support.botToken) {
    throw new ApiError(500, "BOT_ISOLATION_VIOLATION", "BUG_REPORT_BOT_TOKEN must differ from TELEGRAM_BOT_TOKEN.");
  }
  if (sameTelegramChat(chatId, support.supportChatId)) {
    throw new ApiError(500, "CHAT_ISOLATION_VIOLATION", "BUG_REPORT_CHAT_ID must differ from TELEGRAM_SUPPORT_CHAT_ID.");
  }

  return {
    botToken,
    chatId,
    webhookSecret,
    isConfigured:
      botToken.length > 0 &&
      botToken !== "MY_BUG_REPORT_BOT_TOKEN" &&
      chatId !== null &&
      chatId !== -1009999999999,
  };
}

export async function relayCreateSupportTopic(
  ctx: BackendContext,
  uid: string,
  body: { conversationUid?: string; userReference?: string; title?: string }
) {
  const cfg = getSupportConfig(ctx);
  if (!cfg.isConfigured || cfg.supportChatId === null) {
    throw new ApiError(503, "TELEGRAM_NOT_CONFIGURED", "Support Telegram secrets are not configured on the backend.");
  }
  const conversationUid = (body.conversationUid ?? "").trim();
  if (!conversationUid) {
    throw new ApiError(400, "INVALID_CONVERSATION", "conversationUid is required.");
  }
  const shortId = conversationUid.replace(/^SUP-/, "");
  const userReference = (body.userReference ?? `USER-${uid.slice(0, 6).toUpperCase()}`).trim();
  const topicTitle = (body.title ?? `Ticket #${shortId} • ${userReference}`).slice(0, 128);

  let targetChatId = cfg.supportChatId;
  let resp = await callTelegramApi(cfg.botToken, "createForumTopic", {
    chat_id: targetChatId,
    name: topicTitle,
  });
  if (!resp.ok && resp.migratedToChatId) {
    targetChatId = resp.migratedToChatId;
    resp = await callTelegramApi(cfg.botToken, "createForumTopic", {
      chat_id: targetChatId,
      name: topicTitle,
    });
  }
  if (!resp.ok || !resp.result?.message_thread_id) {
    throw new ApiError(502, "TELEGRAM_TOPIC_FAILED", resp.description || "Failed to create Telegram forum topic.");
  }

  const messageThreadId = Number(resp.result.message_thread_id);
  const now = ctx.now ? ctx.now() : Date.now();
  await ctx.db.collection("supportConversations").doc(conversationUid).set(
    {
      conversationUid,
      userId: uid,
      userReference,
      telegramChatId: targetChatId,
      telegramTopicId: messageThreadId,
      status: "OPEN",
      updatedAtMillis: now,
    },
    { merge: true }
  );

  return { ok: true, conversationUid, telegramChatId: targetChatId, messageThreadId };
}

export async function relaySendSupportMessage(
  ctx: BackendContext,
  uid: string,
  body: {
    conversationUid?: string;
    messageText?: string;
    userReference?: string;
    messageThreadId?: number | null;
    clientIdempotencyKey?: string;
  }
) {
  const cfg = getSupportConfig(ctx);
  if (!cfg.isConfigured || cfg.supportChatId === null) {
    throw new ApiError(503, "TELEGRAM_NOT_CONFIGURED", "Support Telegram secrets are not configured on the backend.");
  }
  const conversationUid = (body.conversationUid ?? "").trim();
  const messageText = (body.messageText ?? "").trim().slice(0, 2000);
  if (!conversationUid || !messageText) {
    throw new ApiError(400, "INVALID_MESSAGE", "conversationUid and messageText are required.");
  }

  const convRef = ctx.db.collection("supportConversations").doc(conversationUid);
  const existingConv = (await convRef.get()).data();
  if (existingConv && existingConv.userId && existingConv.userId !== uid) {
    throw new ApiError(403, "FORBIDDEN", "This support conversation belongs to another user.");
  }

  const now = ctx.now ? ctx.now() : Date.now();
  let targetChatId = Number(existingConv?.telegramChatId ?? cfg.supportChatId);
  let topicId = Number(body.messageThreadId ?? existingConv?.telegramTopicId ?? 0) || null;
  const userReference = (body.userReference ?? existingConv?.userReference ?? `USER-${uid.slice(0, 6).toUpperCase()}`).trim();

  if (!topicId) {
    const created = await relayCreateSupportTopic(ctx, uid, { conversationUid, userReference });
    targetChatId = created.telegramChatId;
    topicId = created.messageThreadId;
  }

  if (!existingConv?.initializedInTelegram) {
    const shortId = conversationUid.replace(/^SUP-/, "");
    const initText =
      `New Support Ticket #${shortId}\n\n` +
      `User ID: ${userReference}\n\n` +
      `Reply in this topic to chat with the user through the app.`;
    const initResp = await callTelegramApi(cfg.botToken, "sendMessage", {
      chat_id: targetChatId,
      text: initText,
      message_thread_id: topicId,
      disable_web_page_preview: true,
    });
    if (!initResp.ok) {
      throw new ApiError(502, "TELEGRAM_SEND_FAILED", initResp.description || "Failed to initialize support topic.");
    }
  }

  const sendResp = await callTelegramApi(cfg.botToken, "sendMessage", {
    chat_id: targetChatId,
    text: `User:\n${messageText}`,
    message_thread_id: topicId,
    disable_web_page_preview: true,
  });
  if (!sendResp.ok || !sendResp.result?.message_id) {
    throw new ApiError(502, "TELEGRAM_SEND_FAILED", sendResp.description || "Failed to deliver support message.");
  }

  const telegramMessageId = Number(sendResp.result.message_id);
  await convRef.set(
    {
      conversationUid,
      userId: uid,
      userReference,
      telegramChatId: targetChatId,
      telegramTopicId: topicId,
      initializedInTelegram: true,
      status: "WAITING_FOR_SUPPORT",
      lastMessagePreview: messageText.slice(0, 120),
      updatedAtMillis: now,
    },
    { merge: true }
  );

  const msgId = body.clientIdempotencyKey ? `msg_${body.clientIdempotencyKey}` : undefined;
  const msgRef = convRef.collection("messages").doc(msgId);
  await msgRef.set(
    {
      messageId: msgRef.id,
      conversationUid,
      userId: uid,
      senderType: "USER",
      messageText,
      telegramMessageId,
      telegramChatId: targetChatId,
      createdAtMillis: now,
    },
    { merge: true }
  );

  return {
    ok: true,
    conversationUid,
    telegramChatId: targetChatId,
    telegramMessageId,
    messageThreadId: topicId,
  };
}

export async function relayPollSupportUpdates(
  ctx: BackendContext,
  uid: string,
  conversationUid?: string
) {
  if (!conversationUid) {
    const convs = await ctx.db.collection("supportConversations").where("userId", "==", uid).get();
    return {
      ok: true,
      conversations: convs.docs.map((d) => ({ id: d.id, ...d.data() })),
    };
  }
  const convRef = ctx.db.collection("supportConversations").doc(conversationUid);
  const convDoc = await convRef.get();
  if (!convDoc.exists) {
    return { ok: true, conversationUid, messages: [] };
  }
  if (convDoc.data()?.userId && convDoc.data()?.userId !== uid) {
    throw new ApiError(403, "FORBIDDEN", "Cannot read another user's support conversation.");
  }
  const msgsSnap = await convRef.collection("messages").get();
  const messages = msgsSnap.docs
    .map((d) => d.data())
    .sort((a: any, b: any) => Number(a.createdAtMillis ?? 0) - Number(b.createdAtMillis ?? 0));
  return { ok: true, conversationUid, messages };
}

export async function relayCloseSupportTopic(
  ctx: BackendContext,
  uid: string,
  body: { conversationUid?: string; messageThreadId?: number | null }
) {
  const cfg = getSupportConfig(ctx);
  if (!cfg.isConfigured || cfg.supportChatId === null) {
    throw new ApiError(503, "TELEGRAM_NOT_CONFIGURED", "Support Telegram secrets are not configured.");
  }
  const conversationUid = (body.conversationUid ?? "").trim();
  if (!conversationUid) {
    throw new ApiError(400, "INVALID_CONVERSATION", "conversationUid is required.");
  }
  const convRef = ctx.db.collection("supportConversations").doc(conversationUid);
  const existing = (await convRef.get()).data();
  if (existing && existing.userId && existing.userId !== uid) {
    throw new ApiError(403, "FORBIDDEN", "Cannot close another user's support conversation.");
  }
  const topicId = Number(body.messageThreadId ?? existing?.telegramTopicId ?? 0);
  const targetChatId = Number(existing?.telegramChatId ?? cfg.supportChatId);
  if (topicId > 0) {
    await callTelegramApi(cfg.botToken, "closeForumTopic", {
      chat_id: targetChatId,
      message_thread_id: topicId,
    }).catch(() => undefined);
  }
  await convRef.set(
    {
      status: "CLOSED",
      updatedAtMillis: ctx.now ? ctx.now() : Date.now(),
    },
    { merge: true }
  );
  return { ok: true, conversationUid, status: "CLOSED" };
}

export async function handleSupportWebhook(
  ctx: BackendContext,
  secretHeader: string | undefined,
  update: any
) {
  const cfg = getSupportConfig(ctx);
  if (!cfg.webhookSecret || !secretHeader || !timingSafeEqualStrings(secretHeader.trim(), cfg.webhookSecret)) {
    throw new ApiError(401, "INVALID_WEBHOOK_SECRET", "Invalid Telegram webhook secret token.");
  }

  const updateId = Number(update?.update_id ?? -1);
  if (!Number.isFinite(updateId) || updateId <= 0) {
    return { ok: true, status: "IGNORED_INVALID_UPDATE" };
  }

  const processedRef = ctx.db.collection("processedTelegramUpdates").doc(String(updateId));
  if ((await processedRef.get()).exists) {
    return { ok: true, status: "DUPLICATE_IGNORED", updateId };
  }

  const msg = update?.message ?? update?.edited_message;
  const now = ctx.now ? ctx.now() : Date.now();
  if (!msg) {
    await processedRef.set({ updateId, status: "IGNORED_NON_MESSAGE", processedAtMillis: now });
    return { ok: true, status: "IGNORED_NON_MESSAGE", updateId };
  }

  const chatId = Number(msg.chat?.id ?? 0);
  if (!sameTelegramChat(chatId, cfg.supportChatId)) {
    await processedRef.set({ updateId, status: "REJECTED_WRONG_CHAT", chatId, processedAtMillis: now });
    throw new ApiError(403, "UNAUTHORIZED_CHAT", "Update did not originate from the configured support group.");
  }

  const senderId = Number(msg.from?.id ?? 0);
  const isBot = msg.from?.is_bot !== false;
  if (!senderId || isBot) {
    await processedRef.set({ updateId, status: "REJECTED_BOT_SENDER", senderId, processedAtMillis: now });
    return { ok: true, status: "REJECTED_BOT_SENDER", updateId };
  }
  if (cfg.authorizedUserIds.length > 0 && !cfg.authorizedUserIds.includes(senderId)) {
    await processedRef.set({ updateId, status: "REJECTED_UNAUTHORIZED_USER", senderId, processedAtMillis: now });
    throw new ApiError(403, "UNAUTHORIZED_SENDER", "Sender is not in TELEGRAM_AUTHORIZED_USER_IDS.");
  }

  const threadId = Number(msg.message_thread_id ?? 0);
  const replyText = String(msg.text ?? msg.caption ?? "").trim();
  if (threadId <= 0 || !replyText) {
    await processedRef.set({ updateId, status: "IGNORED_UNMATCHED", processedAtMillis: now });
    return { ok: true, status: "IGNORED_UNMATCHED", updateId };
  }

  const convSnap = await ctx.db
    .collection("supportConversations")
    .where("telegramTopicId", "==", threadId)
    .get();
  if (convSnap.docs.length === 0) {
    await processedRef.set({ updateId, status: "IGNORED_UNMATCHED_TOPIC", threadId, processedAtMillis: now });
    return { ok: true, status: "IGNORED_UNMATCHED_TOPIC", updateId };
  }

  const convDoc = convSnap.docs[0];
  const senderName = [msg.from?.first_name, msg.from?.last_name].filter(Boolean).join(" ").trim() || "Support";
  const replyMsgRef = ctx.db.collection("supportConversations").doc(convDoc.id).collection("messages").doc(`tg_${updateId}`);
  await replyMsgRef.set({
    messageId: replyMsgRef.id,
    conversationUid: convDoc.id,
    userId: convDoc.data().userId ?? null,
    senderType: "SUPPORT_AGENT",
    senderName,
    senderTelegramUserId: senderId,
    messageText: replyText.slice(0, 2000),
    telegramMessageId: Number(msg.message_id ?? 0),
    telegramUpdateId: updateId,
    createdAtMillis: now,
  });
  await ctx.db.collection("supportConversations").doc(convDoc.id).update({
    status: "REPLIED",
    lastMessagePreview: replyText.slice(0, 120),
    updatedAtMillis: now,
  });
  await processedRef.set({
    updateId,
    conversationUid: convDoc.id,
    status: "ROUTED",
    processedAtMillis: now,
  });

  return { ok: true, status: "ROUTED", conversationUid: convDoc.id, updateId };
}

export async function relaySubmitBugReport(
  ctx: BackendContext,
  uid: string | null,
  body: {
    reportId?: string;
    category?: string;
    shortDescription?: string;
    detailedDescription?: string;
    userConsentConfirmed?: boolean;
    formattedMessages?: string[];
    screenshots?: Array<{ fileName?: string; mimeType?: string; base64?: string }>;
  }
) {
  if (body.userConsentConfirmed !== true) {
    throw new ApiError(400, "CONSENT_REQUIRED", "Explicit user consent is required before submitting a bug report.");
  }
  const shortDescription = (body.shortDescription ?? "").trim();
  if (!shortDescription) {
    throw new ApiError(400, "DESCRIPTION_REQUIRED", "Short bug description is required.");
  }
  const cfg = getBugConfig(ctx);
  if (!cfg.isConfigured || cfg.chatId === null) {
    throw new ApiError(503, "BUG_BOT_NOT_CONFIGURED", "Bug report Telegram secrets are not configured on the backend.");
  }

  const now = ctx.now ? ctx.now() : Date.now();
  const reportId = (body.reportId ?? `BUG-${now}`).trim();
  let targetChatId = cfg.chatId;

  const screenshots = Array.isArray(body.screenshots) ? body.screenshots.slice(0, 3) : [];
  let uploadedScreenshotCount = 0;
  for (const att of screenshots) {
    if (!att.base64) continue;
    const form = new FormData();
    form.append("chat_id", String(targetChatId));
    form.append(
      "caption",
      `🖼 <b>Bug Report Screenshot</b>\n<b>Report ID:</b> <code>${escapeHtml(reportId)}</code>`
    );
    form.append("parse_mode", "HTML");
    const bytes = base64ToUint8Array(att.base64);
    const blob = new Blob([bytes as unknown as ArrayBuffer], { type: att.mimeType || "image/jpeg" });
    form.append("photo", blob, att.fileName || "screenshot.jpg");
    const photoResp = await fetch(`https://api.telegram.org/bot${cfg.botToken}/sendPhoto`, {
      method: "POST",
      body: form,
    });
    const photoJson: any = await photoResp.json().catch(() => ({}));
    if (photoResp.ok && photoJson?.ok) {
      uploadedScreenshotCount++;
    }
  }

  const htmlMessages =
    Array.isArray(body.formattedMessages) && body.formattedMessages.length > 0
      ? body.formattedMessages.slice(0, 5)
      : [
          `🚨 <b>NEW BUG REPORT</b>\n<b>Report ID:</b> <code>${escapeHtml(reportId)}</code>\n` +
            `<b>Category:</b> ${escapeHtml(body.category ?? "bug")}\n` +
            `<b>Description:</b> ${escapeHtml(shortDescription.slice(0, 500))}` +
            (body.detailedDescription
              ? `\n<b>Details:</b> ${escapeHtml(body.detailedDescription.slice(0, 1500))}`
              : ""),
        ];

  let deliveredMessageCount = 0;
  for (const html of htmlMessages) {
    let sendResp = await callTelegramApi(cfg.botToken, "sendMessage", {
      chat_id: targetChatId,
      text: String(html).slice(0, 3900),
      parse_mode: "HTML",
      disable_web_page_preview: true,
    });
    if (!sendResp.ok && sendResp.migratedToChatId) {
      targetChatId = sendResp.migratedToChatId;
      sendResp = await callTelegramApi(cfg.botToken, "sendMessage", {
        chat_id: targetChatId,
        text: String(html).slice(0, 3900),
        parse_mode: "HTML",
        disable_web_page_preview: true,
      });
    }
    if (!sendResp.ok) {
      throw new ApiError(502, "BUG_REPORT_SEND_FAILED", sendResp.description || "Failed to send bug report.");
    }
    deliveredMessageCount++;
  }

  await ctx.db.collection("bugReports").doc(reportId).set(
    {
      reportId,
      userId: uid ?? null,
      category: body.category ?? "other",
      shortDescription: shortDescription.slice(0, 300),
      status: "NEW",
      uploadedScreenshotCount,
      deliveredMessageCount,
      createdAtMillis: now,
      updatedAtMillis: now,
    },
    { merge: true }
  );

  return {
    ok: true,
    reportId,
    deliveredMessageCount,
    uploadedScreenshotCount,
  };
}

export async function handleBugReportWebhook(
  ctx: BackendContext,
  secretHeader: string | undefined,
  update: any
) {
  const cfg = getBugConfig(ctx);
  if (!cfg.webhookSecret || !secretHeader || !timingSafeEqualStrings(secretHeader.trim(), cfg.webhookSecret)) {
    throw new ApiError(401, "INVALID_WEBHOOK_SECRET", "Invalid Telegram webhook secret token.");
  }
  const msg = update?.message ?? update?.edited_message;
  const chatId = Number(msg?.chat?.id ?? 0);
  if (!msg) {
    return { ok: true, status: "IGNORED_NON_MESSAGE" };
  }
  if (!sameTelegramChat(chatId, cfg.chatId)) {
    throw new ApiError(403, "UNAUTHORIZED_CHAT", "Update did not originate from BUG_REPORT_CHAT_ID.");
  }
  return { ok: true, status: "ACKNOWLEDGED", chatId };
}
