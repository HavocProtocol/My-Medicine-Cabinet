const { test } = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const { createApiHandler } = require("../lib/src/index");
const {
  hashPasswordPbkdf2,
  verifyPassword,
  sha256Hex,
} = require("../lib/src/securityCrypto");
const {
  jsToFirestoreValue,
  firestoreValueToJs,
  docToFirestoreFields,
  firestoreDocToJs,
} = require("../lib/src/cloudflareContext");
const workerModule = require("../lib/src/worker");

function createInMemoryEnv(extraEnv = {}) {
  const usersByUid = new Map();
  const passwordsByUid = new Map();
  const docs = new Map();
  let seq = 1;

  function makeCollection(colPath) {
    return {
      doc(id) {
        const docId = id || `auto_${seq++}`;
        const fullPath = `${colPath}/${docId}`;
        return {
          id: docId,
          path: fullPath,
          async get() {
            const val = docs.get(fullPath);
            return { exists: val !== undefined, id: docId, data: () => (val ? { ...val } : undefined) };
          },
          async set(data, options) {
            if (options && options.merge && docs.has(fullPath)) {
              docs.set(fullPath, { ...docs.get(fullPath), ...data });
            } else {
              docs.set(fullPath, { ...data });
            }
          },
          async update(data) {
            if (!docs.has(fullPath)) throw new Error(`Missing doc ${fullPath}`);
            docs.set(fullPath, { ...docs.get(fullPath), ...data });
          },
          async delete() {
            docs.delete(fullPath);
          },
          collection(subName) {
            return makeCollection(`${fullPath}/${subName}`);
          },
        };
      },
      async get() {
        const prefix = `${colPath}/`;
        const matched = [];
        for (const [k, v] of docs.entries()) {
          if (k.startsWith(prefix) && !k.slice(prefix.length).includes("/")) {
            matched.push({ id: k.slice(prefix.length), data: () => ({ ...v }) });
          }
        }
        return { docs: matched };
      },
      where(field, op, value) {
        const filters = [{ field, op, value }];
        const q = {
          where(f2, o2, v2) {
            filters.push({ field: f2, op: o2, value: v2 });
            return q;
          },
          async get() {
            const all = await makeCollection(colPath).get();
            return {
              docs: all.docs.filter((d) =>
                filters.every((fl) => fl.op === "==" && d.data()[fl.field] === fl.value)
              ),
            };
          },
        };
        return q;
      },
    };
  }

  const db = {
    collection: (name) => makeCollection(name),
    async runTransaction(fn) {
      const tx = {
        get: (ref) => ref.get(),
        set: (ref, data, opts) => ref.set(data, opts),
        update: (ref, data) => ref.update(data),
        delete: (ref) => ref.delete(),
      };
      return fn(tx);
    },
  };

  const auth = {
    async createUser(params) {
      const uid = params.uid || `uid_${seq++}`;
      const rec = {
        uid,
        email: params.email,
        emailVerified: Boolean(params.emailVerified),
        displayName: params.displayName,
        disabled: Boolean(params.disabled),
        customClaims: {},
      };
      usersByUid.set(uid, rec);
      if (params.password) passwordsByUid.set(uid, params.password);
      return rec;
    },
    async getUser(uid) {
      const rec = usersByUid.get(uid);
      if (!rec) throw new Error(`Auth user ${uid} not found`);
      return rec;
    },
    async getUserByEmail(email) {
      for (const rec of usersByUid.values()) {
        if (rec.email === email) return rec;
      }
      return null;
    },
    async updateUser(uid, params) {
      const rec = await auth.getUser(uid);
      if (params.email !== undefined) rec.email = params.email;
      if (params.displayName !== undefined) rec.displayName = params.displayName;
      if (params.emailVerified !== undefined) rec.emailVerified = params.emailVerified;
      if (params.disabled !== undefined) rec.disabled = params.disabled;
      if (params.password !== undefined) passwordsByUid.set(uid, params.password);
      return rec;
    },
    async deleteUser(uid) {
      usersByUid.delete(uid);
      passwordsByUid.delete(uid);
    },
    async setCustomUserClaims(uid, claims) {
      const rec = await auth.getUser(uid);
      rec.customClaims = { ...claims };
    },
    async createCustomToken(uid, claims) {
      return `custom:${uid}:${JSON.stringify(claims || {})}`;
    },
    async verifyIdToken(token) {
      if (!token.startsWith("idtoken:")) throw new Error("Invalid ID token");
      const uid = token.slice("idtoken:".length);
      const rec = await auth.getUser(uid);
      if (rec.disabled) throw new Error("User disabled");
      return {
        uid: rec.uid,
        email: rec.email,
        email_verified: rec.emailVerified,
        ...(rec.customClaims || {}),
      };
    },
    async revokeRefreshTokens() {},
    async generatePasswordResetLink(email) {
      return `https://reset.example/${encodeURIComponent(email)}`;
    },
    async verifyEmailPassword(email, password) {
      const rec = await auth.getUserByEmail(email);
      if (!rec || passwordsByUid.get(rec.uid) !== password) {
        throw new Error("Invalid email or password");
      }
      return { uid: rec.uid, email: rec.email };
    },
  };

  let nowValue = 1_750_000_000_000;
  const handler = createApiHandler({ auth, db, env: extraEnv, now: () => nowValue });

  async function call(method, path, body = {}, tokenUid = null, query = {}, extraHeaders = {}) {
    let statusCode = 200;
    let jsonPayload = null;
    await handler(
      {
        method,
        path,
        query,
        body,
        headers: {
          ...(tokenUid ? { authorization: `Bearer idtoken:${tokenUid}` } : {}),
          ...extraHeaders,
        },
      },
      {
        status(code) {
          statusCode = code;
          return this;
        },
        json(payload) {
          jsonPayload = payload;
        },
      }
    );
    return { status: statusCode, data: jsonPayload };
  }

  return { auth, db, docs, call, advanceTime: (ms) => { nowValue += ms; } };
}

test("Signup, duplicate email prevention, sign-in, disabled enforcement, and account deletion with retention", async () => {
  const env = createInMemoryEnv();

  const weak = await env.call("POST", "/auth/signup", {
    fullName: "Nadia",
    email: "nadia@example.com",
    password: "short",
    confirmPassword: "short",
  });
  assert.equal(weak.status, 400);

  const signup = await env.call("POST", "/auth/signup", {
    fullName: "Nadia Hassan",
    email: "Nadia@Example.com",
    password: "Password123",
    confirmPassword: "Password123",
    preferredLanguage: "ar",
  });
  assert.equal(signup.status, 201);
  assert.equal(signup.data.email, "nadia@example.com");
  const uid = signup.data.uid;

  const dup = await env.call("POST", "/auth/signup", {
    fullName: "Nadia Two",
    email: "nadia@example.com",
    password: "Password123",
    confirmPassword: "Password123",
  });
  assert.equal(dup.status, 409);

  const purchase = await env.call(
    "POST",
    "/subscriptions/verify",
    { planId: "hmc_premium_annual", purchaseToken: "play_tok_unique_998877" },
    uid
  );
  assert.equal(purchase.status, 200);
  assert.equal(purchase.data.status, "ACTIVE");
  assert.equal(purchase.data.isEntitled, true);

  const bob = await env.call("POST", "/auth/signup", {
    fullName: "Bob",
    email: "bob@example.com",
    password: "Password123",
    confirmPassword: "Password123",
  });
  const stealAttempt = await env.call(
    "POST",
    "/subscriptions/restore",
    { purchaseToken: "play_tok_unique_998877" },
    bob.data.uid
  );
  assert.equal(stealAttempt.status, 403);

  const badPw = await env.call(
    "POST",
    "/account/change-password",
    { currentPassword: "WrongPassword1", newPassword: "NewPassword123", confirmNewPassword: "NewPassword123" },
    uid
  );
  assert.equal(badPw.status, 401);
  const goodPw = await env.call(
    "POST",
    "/account/change-password",
    { currentPassword: "Password123", newPassword: "NewPassword123", confirmNewPassword: "NewPassword123" },
    uid
  );
  assert.equal(goodPw.status, 200);

  const del = await env.call("DELETE", "/account", { currentPassword: "NewPassword123" }, uid);
  assert.equal(del.status, 200);
  assert.equal((await env.db.collection("users").doc(uid).get()).exists, false);
  const retention = await env.db.collection("deletedAccountRetentions").doc(uid).get();
  assert.equal(retention.exists, true);
  assert.equal(retention.data().lastSubscriptionStatus, "ACTIVE");
});

test("Webhook idempotency, cancellation keeping access until expiry, and expiry transitions", async () => {
  const env = createInMemoryEnv();
  const s = await env.call("POST", "/auth/signup", {
    fullName: "Tariq",
    email: "tariq@example.com",
    password: "Password123",
    confirmPassword: "Password123",
  });
  const uid = s.data.uid;

  await env.call(
    "POST",
    "/subscriptions/verify",
    { planId: "hmc_premium_monthly", purchaseToken: "tok_tariq_001" },
    uid
  );

  const cancelRes = await env.call("POST", "/subscriptions/cancel", {}, uid);
  assert.equal(cancelRes.status, 200);
  assert.equal(cancelRes.data.status, "CANCELLED");
  assert.equal(cancelRes.data.isEntitled, true);

  env.advanceTime(35 * 24 * 60 * 60 * 1000);
  const subAfterExpiry = await env.call("GET", "/subscriptions/me", {}, uid);
  assert.equal(subAfterExpiry.data.status, "EXPIRED");
  assert.equal(subAfterExpiry.data.isEntitled, false);

  const wh1 = await env.call("POST", "/webhooks/billing", {
    eventId: "evt_renew_101",
    uid,
    eventType: "RENEWED",
    planId: "hmc_premium_monthly",
  });
  assert.equal(wh1.data.deduplicated, false);
  assert.equal(wh1.data.subscription.status, "ACTIVE");
  const wh2 = await env.call("POST", "/webhooks/billing", {
    eventId: "evt_renew_101",
    uid,
    eventType: "RENEWED",
    planId: "hmc_premium_monthly",
  });
  assert.equal(wh2.data.deduplicated, true);
});

test("Dedicated admin temp login -> bind permanent email (same UID) -> retire temp creds -> RBAC & audit", async () => {
  const env = createInMemoryEnv();

  const adminUser = await env.auth.createUser({ displayName: "Temp Admin" });
  await env.auth.setCustomUserClaims(adminUser.uid, {
    admin: true,
    role: "SUPER_ADMIN",
    permissions: ["VIEW_OVERVIEW", "MANAGE_USERS", "MANAGE_PREMIUM", "MANAGE_ROLES", "MANAGE_CONFIG"],
  });
  await env.db.collection("admins").doc(adminUser.uid).set({
    uid: adminUser.uid,
    username: "temp_admin_01",
    role: "SUPER_ADMIN",
    permissions: ["VIEW_OVERVIEW", "MANAGE_USERS", "MANAGE_PREMIUM", "MANAGE_ROLES", "MANAGE_CONFIG"],
    active: true,
  });
  await env.db.collection("adminCredentials").doc(adminUser.uid).set({
    uid: adminUser.uid,
    username: "temp_admin_01",
    passwordHash: await hashPasswordPbkdf2("BootAdmin#2026"),
    tempLoginDisabled: false,
    permanentEmailBound: false,
  });

  const regular = await env.call("POST", "/auth/signup", {
    fullName: "Regular User",
    email: "user@example.com",
    password: "Password123",
    confirmPassword: "Password123",
  });
  const forbidden = await env.call("GET", "/admin/overview", {}, regular.data.uid);
  assert.equal(forbidden.status, 403);

  const tempSignIn = await env.call("POST", "/auth/admin-signin", {
    username: "temp_admin_01",
    password: "BootAdmin#2026",
  });
  assert.equal(tempSignIn.status, 200);
  assert.equal(tempSignIn.data.uid, adminUser.uid);
  assert.equal(tempSignIn.data.requiresPermanentEmailBinding, true);

  const bindRes = await env.call(
    "POST",
    "/auth/bind-admin-email",
    { email: "ops-lead@example.com", newPassword: "PermanentAdmin#99", disableTempLogin: true },
    adminUser.uid
  );
  assert.equal(bindRes.status, 200);
  assert.equal(bindRes.data.uid, adminUser.uid);
  assert.equal(bindRes.data.tempLoginDisabled, true);

  const retiredAttempt = await env.call("POST", "/auth/admin-signin", {
    username: "temp_admin_01",
    password: "BootAdmin#2026",
  });
  assert.equal(retiredAttempt.status, 403);

  const permLogin = await env.call("POST", "/auth/signin", {
    email: "ops-lead@example.com",
    password: "PermanentAdmin#99",
  });
  assert.equal(permLogin.status, 200);
  assert.equal(permLogin.data.uid, adminUser.uid);
  assert.equal(permLogin.data.isAdmin, true);

  const lastAdminDemote = await env.call(
    "PUT",
    `/admin/roles/${adminUser.uid}`,
    { role: "SUPPORT_MANAGER", active: true },
    adminUser.uid
  );
  assert.equal(lastAdminDemote.status, 409);

  const overrideNoReason = await env.call(
    "POST",
    `/admin/subscriptions/${regular.data.uid}/override`,
    { status: "ACTIVE", reason: "" },
    adminUser.uid
  );
  assert.equal(overrideNoReason.status, 400);

  const overrideOk = await env.call(
    "POST",
    `/admin/subscriptions/${regular.data.uid}/override`,
    { status: "ACTIVE", durationDays: 14, reason: "Customer compensation for outage" },
    adminUser.uid
  );
  assert.equal(overrideOk.status, 200);
  assert.equal(overrideOk.data.isEntitled, true);

  const secretInConfig = await env.call(
    "PUT",
    "/admin/config",
    { TELEGRAM_BOT_TOKEN: "123456:leak" },
    adminUser.uid
  );
  assert.equal(secretInConfig.status, 400);

  const validConfig = await env.call(
    "PUT",
    "/admin/config",
    { maintenanceMode: true, maintenanceMessage: "Scheduled maintenance" },
    adminUser.uid
  );
  assert.equal(validConfig.status, 200);
  assert.equal(validConfig.data.maintenanceMode, true);
});

test("One-time POST /admin/bootstrap provisions initial admin and locks itself afterward", async () => {
  const env = createInMemoryEnv({
    ADMIN_BOOTSTRAP_SECRET: "super-secret-bootstrap-key-2026",
  });

  // Wrong secret rejected
  const badSecret = await env.call(
    "POST",
    "/admin/bootstrap",
    { username: "owner_admin", password: "StrongPassword#2026" },
    null,
    {},
    { "x-bootstrap-secret": "wrong" }
  );
  assert.equal(badSecret.status, 401);

  // Valid one-time bootstrap succeeds
  const okBoot = await env.call(
    "POST",
    "/admin/bootstrap",
    { username: "owner_admin", password: "StrongPassword#2026", displayName: "Cabinet Owner" },
    null,
    {},
    { "x-bootstrap-secret": "super-secret-bootstrap-key-2026" }
  );
  assert.equal(okBoot.status, 201);
  assert.equal(okBoot.data.username, "owner_admin");
  assert.equal(okBoot.data.role, "SUPER_ADMIN");

  // Second bootstrap call is permanently blocked (409)
  const secondBoot = await env.call(
    "POST",
    "/admin/bootstrap",
    { username: "second_admin", password: "StrongPassword#2026" },
    null,
    {},
    { "x-bootstrap-secret": "super-secret-bootstrap-key-2026" }
  );
  assert.equal(secondBoot.status, 409);

  // Bootstrapped admin can sign in with temporary credentials immediately
  const login = await env.call("POST", "/auth/admin-signin", {
    username: "owner_admin",
    password: "StrongPassword#2026",
  });
  assert.equal(login.status, 200);
  assert.equal(login.data.uid, okBoot.data.uid);
  assert.equal(login.data.isAdmin, true);
});

test("Web Crypto PBKDF2, SHA-256, and legacy scrypt verification work cleanly", async () => {
  const pbkdfHash = await hashPasswordPbkdf2("AdminPass#9988");
  assert.ok(pbkdfHash.startsWith("pbkdf2$100000$"));
  assert.equal(await verifyPassword("AdminPass#9988", pbkdfHash), true);
  assert.equal(await verifyPassword("WrongPass", pbkdfHash), false);

  // Legacy scrypt format verification
  const salt = crypto.randomBytes(16).toString("hex");
  const scryptHash = `scrypt$${salt}$${crypto.scryptSync("Legacy#2026", salt, 64).toString("hex")}`;
  assert.equal(await verifyPassword("Legacy#2026", scryptHash), true);
  assert.equal(await verifyPassword("OtherPass", scryptHash), false);

  const expectedDigest = crypto.createHash("sha256").update("purchase_tok_123").digest("hex");
  assert.equal(await sha256Hex("purchase_tok_123"), expectedDigest);
});

test("Firestore REST JSON/value serialization round-trips all types accurately", () => {
  const sample = {
    userId: "uid_abc",
    count: 42,
    price: 9.99,
    active: true,
    note: null,
    createdAt: new Date("2026-01-15T10:30:00.000Z"),
    tags: ["fever", "pain"],
    nested: { plan: "annual", autoRenew: false },
  };
  const fields = docToFirestoreFields(sample);
  assert.equal(fields.userId.stringValue, "uid_abc");
  assert.equal(fields.count.integerValue, "42");
  assert.equal(fields.price.doubleValue, 9.99);
  assert.equal(fields.createdAt.timestampValue, "2026-01-15T10:30:00.000Z");

  const roundTripped = firestoreDocToJs({ fields });
  assert.equal(roundTripped.userId, "uid_abc");
  assert.equal(roundTripped.count, 42);
  assert.equal(roundTripped.price, 9.99);
  assert.equal(roundTripped.active, true);
  assert.equal(roundTripped.note, null);
  assert.equal(roundTripped.createdAt, "2026-01-15T10:30:00.000Z");
  assert.deepEqual(roundTripped.tags, ["fever", "pain"]);
  assert.deepEqual(roundTripped.nested, { plan: "annual", autoRenew: false });

  assert.equal(firestoreValueToJs(jsToFirestoreValue("مرحبا")), "مرحبا");
});

test("Cloudflare Worker entrypoint handles CORS preflight, /health, and invalid JSON", async () => {
  const worker = workerModule.default;
  const dummyEnv = {
    FIREBASE_PROJECT_ID: "my-medicine-cabinet-eg",
    FIREBASE_CLIENT_EMAIL: "test@my-medicine-cabinet-eg.iam.gserviceaccount.com",
    FIREBASE_PRIVATE_KEY: "-----BEGIN PRIVATE KEY-----\nMIIBVQIBADANBgkqhkiG9w0BAQEFAASCAT8wggE7AgEAAkEA\n-----END PRIVATE KEY-----",
  };
  const ctx = { waitUntil() {}, passThroughOnException() {} };

  const preflight = await worker.fetch(new Request("https://worker.example/auth/signin", { method: "OPTIONS" }), dummyEnv, ctx);
  assert.equal(preflight.status, 204);
  assert.equal(preflight.headers.get("Access-Control-Allow-Origin"), "*");

  const health = await worker.fetch(new Request("https://worker.example/health", { method: "GET" }), dummyEnv, ctx);
  assert.equal(health.status, 200);
  const healthJson = await health.json();
  assert.equal(healthJson.ok, true);
  assert.equal(healthJson.runtime, "cloudflare-compatible");

  const badJson = await worker.fetch(
    new Request("https://worker.example/auth/signin", { method: "POST", body: "{not-json" }),
    dummyEnv,
    ctx
  );
  assert.equal(badJson.status, 400);
});

test("Server-side Telegram relay & webhook isolate support vs bug groups cleanly", async () => {
  const originalFetch = globalThis.fetch;
  const fetchCalls = [];
  let tgMsgSeq = 100;
  globalThis.fetch = async (url, init) => {
    fetchCalls.push({ url: String(url), body: init?.body });
    const urlStr = String(url);
    if (urlStr.includes("createForumTopic")) {
      return new Response(JSON.stringify({ ok: true, result: { message_thread_id: 777 } }), { status: 200 });
    }
    return new Response(JSON.stringify({ ok: true, result: { message_id: tgMsgSeq++ } }), { status: 200 });
  };

  try {
    const env = createInMemoryEnv({
      TELEGRAM_BOT_TOKEN: "111:support_secret",
      TELEGRAM_SUPPORT_CHAT_ID: "-100111222333",
      TELEGRAM_WEBHOOK_SECRET: "tg_hook_secret_123",
      TELEGRAM_AUTHORIZED_USER_IDS: "5001,5002",
      BUG_REPORT_BOT_TOKEN: "222:bug_secret",
      BUG_REPORT_CHAT_ID: "-100999888777",
    });

    const user = await env.call("POST", "/auth/signup", {
      fullName: "Laila",
      email: "laila@example.com",
      password: "Password123",
      confirmPassword: "Password123",
    });

    const msgRes = await env.call(
      "POST",
      "/telegram/support/messages",
      { conversationUid: "SUP-ABC123", messageText: "Need help with medicine scan" },
      user.data.uid
    );
    assert.equal(msgRes.status, 200);
    assert.equal(msgRes.data.messageThreadId, 777);

    // Webhook from support agent routes back into conversation
    const hookRes = await env.call(
      "POST",
      "/telegram/support/webhook",
      {
        update_id: 9001,
        message: {
          message_id: 555,
          chat: { id: -100111222333 },
          from: { id: 5001, is_bot: false, first_name: "Omar" },
          message_thread_id: 777,
          text: "Happy to help! Please restart the camera scanner.",
        },
      },
      null,
      {},
      { "x-telegram-bot-api-secret-token": "tg_hook_secret_123" }
    );
    assert.equal(hookRes.status, 200);
    assert.equal(hookRes.data.status, "ROUTED");

    // Polling updates returns routed reply
    const pollRes = await env.call(
      "GET",
      "/telegram/support/updates",
      {},
      user.data.uid,
      { conversationUid: "SUP-ABC123" }
    );
    assert.equal(pollRes.status, 200);
    assert.equal(pollRes.data.messages.length, 2);
    assert.equal(pollRes.data.messages[1].senderType, "SUPPORT_AGENT");

    // Bug report routes exclusively to BUG_REPORT_BOT_TOKEN
    const bugRes = await env.call(
      "POST",
      "/telegram/bug-reports",
      {
        reportId: "BUG-20260401-ABCD",
        category: "ocr",
        shortDescription: "Box text blurry",
        userConsentConfirmed: true,
      },
      user.data.uid
    );
    assert.equal(bugRes.status, 200);
    assert.equal(bugRes.data.deliveredMessageCount, 1);
    assert.ok(fetchCalls.some((c) => c.url.includes("bot222:bug_secret/sendMessage")));
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("buildCloudflareContext mints OAuth2 + RS256 custom tokens and runs Identity Toolkit & Firestore REST transactions", async () => {
  const { privateKey } = crypto.generateKeyPairSync("rsa", {
    modulusLength: 2048,
    privateKeyEncoding: { type: "pkcs8", format: "pem" },
    publicKeyEncoding: { type: "spki", format: "pem" },
  });

  const { buildCloudflareContext } = require("../lib/src/cloudflareContext");
  const originalFetch = globalThis.fetch;
  const requests = [];
  let committedWrites = null;

  globalThis.fetch = async (url, init) => {
    const urlStr = String(url);
    const bodyText = typeof init?.body === "string" ? init.body : "";
    requests.push({ url: urlStr, method: init?.method || "GET", body: bodyText });

    if (urlStr === "https://oauth2.googleapis.com/token") {
      return new Response(JSON.stringify({ access_token: "ya29.test_access_token", expires_in: 3600 }), { status: 200 });
    }
    if (urlStr.includes("/accounts:lookup")) {
      const parsed = JSON.parse(bodyText);
      if (parsed.email?.[0] === "new@example.com") {
        return new Response(JSON.stringify({}), { status: 200 });
      }
      return new Response(
        JSON.stringify({
          users: [{ localId: "uid_cf_1", email: "new@example.com", displayName: "Amina", emailVerified: false }],
        }),
        { status: 200 }
      );
    }
    if (urlStr.endsWith("/accounts")) {
      return new Response(JSON.stringify({ localId: "uid_cf_1" }), { status: 200 });
    }
    if (urlStr.includes(":beginTransaction")) {
      return new Response(JSON.stringify({ transaction: "tx_abc_123" }), { status: 200 });
    }
    if (urlStr.includes(":commit")) {
      committedWrites = JSON.parse(bodyText).writes;
      return new Response(JSON.stringify({ writeResults: [{}, {}] }), { status: 200 });
    }
    if (urlStr.includes(":runQuery")) {
      return new Response(JSON.stringify([]), { status: 200 });
    }
    return new Response(JSON.stringify({}), { status: 404 });
  };

  try {
    const cfCtx = buildCloudflareContext({
      FIREBASE_PROJECT_ID: "my-medicine-cabinet-eg",
      FIREBASE_CLIENT_EMAIL: "worker-sa@my-medicine-cabinet-eg.iam.gserviceaccount.com",
      FIREBASE_PRIVATE_KEY: privateKey,
    });
    const handler = createApiHandler(cfCtx);

    let statusCode = 0;
    let payload = null;
    await handler(
      {
        method: "POST",
        path: "/auth/signup",
        headers: {},
        query: {},
        body: {
          fullName: "Amina",
          email: "new@example.com",
          password: "Password123",
          confirmPassword: "Password123",
          preferredLanguage: "en",
        },
      },
      {
        status(code) {
          statusCode = code;
          return this;
        },
        json(data) {
          payload = data;
        },
      }
    );

    assert.equal(statusCode, 201);
    assert.equal(payload.uid, "uid_cf_1");
    assert.ok(payload.customToken.split(".").length === 3);
    assert.ok(Array.isArray(committedWrites) && committedWrites.length === 2);
    assert.ok(
      committedWrites[0].update.name.includes(
        "projects/my-medicine-cabinet-eg/databases/ai-studio-android-mymedici-96120c47-bea9-46fc-bb55-4e3bd2e1f774/documents/users/uid_cf_1"
      )
    );
  } finally {
    globalThis.fetch = originalFetch;
  }
});
