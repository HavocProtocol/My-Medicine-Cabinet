import { ApiError, AuthProvider, AuthUserRecord, BackendContext, CollectionRef, DocRef, QueryRef, RuntimeEnv, StoreProvider, StoreTransaction } from "./types";

export const DEFAULT_FIREBASE_PROJECT_ID = "my-medicine-cabinet-eg";
export const DEFAULT_DATABASE_ID = "ai-studio-android-mymedici-96120c47-bea9-46fc-bb55-4e3bd2e1f774";

const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

function encodeBase64Url(bytes: Uint8Array): string {
  let binary = "";
  const chunkSize = 0x8000;
  for (let i = 0; i < bytes.length; i += chunkSize) {
    const chunk = bytes.subarray(i, Math.min(i + chunkSize, bytes.length));
    binary += String.fromCharCode(...chunk);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function encodeBase64UrlString(text: string): string {
  return encodeBase64Url(textEncoder.encode(text));
}

function decodeBase64UrlToBytes(b64u: string): Uint8Array {
  const padded = b64u.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (b64u.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

function decodeBase64UrlToString(b64u: string): string {
  return textDecoder.decode(decodeBase64UrlToBytes(b64u));
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const cleaned = pem
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(cleaned);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

function generateAutoDocId(): string {
  const chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
  const bytes = new Uint8Array(20);
  globalThis.crypto.getRandomValues(bytes);
  let id = "";
  for (let i = 0; i < 20; i++) {
    id += chars[bytes[i] % chars.length];
  }
  return id;
}

interface ServiceAccountCreds {
  projectId: string;
  clientEmail: string;
  privateKeyPem: string;
}

function loadServiceAccount(env: RuntimeEnv): ServiceAccountCreds {
  const rawJson = env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim();
  if (rawJson) {
    let parsed: any;
    try {
      parsed = JSON.parse(rawJson);
    } catch {
      throw new ApiError(500, "SERVER_CONFIG_ERROR", "FIREBASE_SERVICE_ACCOUNT_JSON is not valid JSON.");
    }
    const projectId = (parsed.project_id || env.FIREBASE_PROJECT_ID || DEFAULT_FIREBASE_PROJECT_ID).trim();
    const clientEmail = (parsed.client_email || "").trim();
    const privateKeyPem = String(parsed.private_key || "").replace(/\\n/g, "\n").trim();
    if (!clientEmail || !privateKeyPem) {
      throw new ApiError(500, "SERVER_CONFIG_ERROR", "FIREBASE_SERVICE_ACCOUNT_JSON is missing client_email or private_key.");
    }
    return { projectId, clientEmail, privateKeyPem };
  }

  const projectId = (env.FIREBASE_PROJECT_ID || DEFAULT_FIREBASE_PROJECT_ID).trim();
  const clientEmail = (env.FIREBASE_CLIENT_EMAIL || "").trim();
  const privateKeyPem = (env.FIREBASE_PRIVATE_KEY || "").replace(/\\n/g, "\n").trim();
  if (!clientEmail || !privateKeyPem) {
    throw new ApiError(
      500,
      "SERVER_CONFIG_ERROR",
      "Firebase service account credentials are not configured. Set FIREBASE_SERVICE_ACCOUNT_JSON in Cloudflare Secrets."
    );
  }
  return { projectId, clientEmail, privateKeyPem };
}

const privateKeyCache = new Map<string, CryptoKey>();
const accessTokenCache = new Map<string, { token: string; expiresAtMs: number }>();
let jwkCache: { expiresAtMs: number; keys: Map<string, JsonWebKey> } | null = null;

async function importServicePrivateKey(pem: string): Promise<CryptoKey> {
  const cached = privateKeyCache.get(pem);
  if (cached) return cached;
  const key = await globalThis.crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(pem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  privateKeyCache.set(pem, key);
  return key;
}

async function signRs256Jwt(
  header: Record<string, unknown>,
  payload: Record<string, unknown>,
  privateKeyPem: string
): Promise<string> {
  const headerSeg = encodeBase64UrlString(JSON.stringify(header));
  const payloadSeg = encodeBase64UrlString(JSON.stringify(payload));
  const signingInput = `${headerSeg}.${payloadSeg}`;
  const key = await importServicePrivateKey(privateKeyPem);
  const sig = await globalThis.crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    textEncoder.encode(signingInput)
  );
  return `${signingInput}.${encodeBase64Url(new Uint8Array(sig))}`;
}

async function getGoogleAccessToken(creds: ServiceAccountCreds): Promise<string> {
  const cacheKey = `${creds.clientEmail}:${creds.projectId}`;
  const nowMs = Date.now();
  const cached = accessTokenCache.get(cacheKey);
  if (cached && cached.expiresAtMs - 120_000 > nowMs) {
    return cached.token;
  }

  const iat = Math.floor(nowMs / 1000);
  const assertion = await signRs256Jwt(
    { alg: "RS256", typ: "JWT" },
    {
      iss: creds.clientEmail,
      sub: creds.clientEmail,
      aud: "https://oauth2.googleapis.com/token",
      scope:
        "https://www.googleapis.com/auth/cloud-platform https://www.googleapis.com/auth/identitytoolkit https://www.googleapis.com/auth/firebase",
      iat,
      exp: iat + 3600,
    },
    creds.privateKeyPem
  );

  const resp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=${encodeURIComponent(assertion)}`,
  });
  const data: any = await resp.json().catch(() => ({}));
  if (!resp.ok || !data?.access_token) {
    throw new ApiError(500, "OAUTH_TOKEN_ERROR", data?.error_description || "Failed to obtain Google access token.");
  }
  const expiresInSec = Number(data.expires_in || 3600);
  accessTokenCache.set(cacheKey, {
    token: data.access_token,
    expiresAtMs: nowMs + expiresInSec * 1000,
  });
  return data.access_token;
}

async function getSecureTokenJwk(kid: string): Promise<JsonWebKey | null> {
  const nowMs = Date.now();
  if (!jwkCache || jwkCache.expiresAtMs <= nowMs) {
    const resp = await fetch(
      "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"
    );
    if (!resp.ok) {
      throw new ApiError(503, "AUTH_KEY_FETCH_FAILED", "Unable to fetch Firebase public verification keys.");
    }
    const cacheControl = resp.headers.get("cache-control") || "";
    const maxAgeMatch = cacheControl.match(/max-age=(\d+)/i);
    const maxAgeMs = maxAgeMatch ? Number(maxAgeMatch[1]) * 1000 : 300_000;
    const body: any = await resp.json();
    const map = new Map<string, JsonWebKey>();
    for (const key of body?.keys || []) {
      if (key?.kid) map.set(key.kid, key);
    }
    jwkCache = { expiresAtMs: nowMs + maxAgeMs, keys: map };
  }
  return jwkCache.keys.get(kid) ?? null;
}

function mapIdentityUser(u: any): AuthUserRecord {
  let claims: Record<string, unknown> = {};
  if (typeof u?.customAttributes === "string" && u.customAttributes.trim()) {
    try {
      claims = JSON.parse(u.customAttributes);
    } catch {
      claims = {};
    }
  }
  return {
    uid: u.localId,
    email: u.email,
    emailVerified: Boolean(u.emailVerified),
    displayName: u.displayName,
    disabled: Boolean(u.disabled),
    customClaims: claims,
  };
}

// --- FIRESTORE REST VALUE CODEC ---

export function jsToFirestoreValue(val: unknown): Record<string, any> {
  if (val === null || val === undefined) {
    return { nullValue: null };
  }
  if (typeof val === "boolean") {
    return { booleanValue: val };
  }
  if (typeof val === "number") {
    if (Number.isInteger(val)) {
      return { integerValue: String(val) };
    }
    return { doubleValue: val };
  }
  if (typeof val === "string") {
    return { stringValue: val };
  }
  if (val instanceof Date) {
    return { timestampValue: val.toISOString() };
  }
  if (Array.isArray(val)) {
    return { arrayValue: { values: val.map((item) => jsToFirestoreValue(item)) } };
  }
  if (typeof val === "object") {
    return { mapValue: { fields: docToFirestoreFields(val as Record<string, unknown>) } };
  }
  return { stringValue: String(val) };
}

export function firestoreValueToJs(val: Record<string, any> | undefined): any {
  if (!val) return null;
  if ("nullValue" in val) return null;
  if ("booleanValue" in val) return Boolean(val.booleanValue);
  if ("integerValue" in val) return Number(val.integerValue);
  if ("doubleValue" in val) return Number(val.doubleValue);
  if ("stringValue" in val) return String(val.stringValue);
  if ("timestampValue" in val) return val.timestampValue;
  if ("arrayValue" in val) {
    const arr = val.arrayValue?.values ?? [];
    return arr.map((item: any) => firestoreValueToJs(item));
  }
  if ("mapValue" in val) {
    const fields = val.mapValue?.fields ?? {};
    const out: Record<string, any> = {};
    for (const [k, v] of Object.entries(fields)) {
      out[k] = firestoreValueToJs(v as Record<string, any>);
    }
    return out;
  }
  return null;
}

function expandDotKeys(input: Record<string, unknown>): Record<string, unknown> {
  const root: Record<string, unknown> = {};
  for (const [key, val] of Object.entries(input)) {
    if (val === undefined) continue;
    if (!key.includes(".")) {
      root[key] = val;
      continue;
    }
    const parts = key.split(".");
    let cur = root;
    for (let i = 0; i < parts.length - 1; i++) {
      const part = parts[i];
      if (!cur[part] || typeof cur[part] !== "object" || Array.isArray(cur[part])) {
        cur[part] = {};
      }
      cur = cur[part] as Record<string, unknown>;
    }
    cur[parts[parts.length - 1]] = val;
  }
  return root;
}

export function docToFirestoreFields(data: Record<string, unknown>): Record<string, any> {
  const expanded = expandDotKeys(data);
  const fields: Record<string, any> = {};
  for (const [k, v] of Object.entries(expanded)) {
    if (v === undefined) continue;
    fields[k] = jsToFirestoreValue(v);
  }
  return fields;
}

export function firestoreDocToJs(doc: { name?: string; fields?: Record<string, any> }): Record<string, any> {
  const out: Record<string, any> = {};
  const fields = doc.fields ?? {};
  for (const [k, v] of Object.entries(fields)) {
    out[k] = firestoreValueToJs(v);
  }
  return out;
}

function encodeDocPath(path: string): string {
  return path
    .split("/")
    .filter(Boolean)
    .map((seg) => encodeURIComponent(seg))
    .join("/");
}

function buildUpdateMaskQuery(fieldPaths: string[]): string {
  const params = new URLSearchParams();
  for (const fp of fieldPaths) {
    params.append("updateMask.fieldPaths", fp);
  }
  return params.toString();
}

function mapWhereOp(op: string): string {
  switch (op) {
    case "==":
      return "EQUAL";
    case "!=":
      return "NOT_EQUAL";
    case "<":
      return "LESS_THAN";
    case "<=":
      return "LESS_THAN_OR_EQUAL";
    case ">":
      return "GREATER_THAN";
    case ">=":
      return "GREATER_THAN_OR_EQUAL";
    case "array-contains":
      return "ARRAY_CONTAINS";
    case "in":
      return "IN";
    default:
      throw new ApiError(400, "UNSUPPORTED_QUERY_OP", `Unsupported Firestore query operator: ${op}`);
  }
}

export function buildCloudflareContext(env: RuntimeEnv): BackendContext {
  const creds = loadServiceAccount(env);
  const databaseId = (env.FIRESTORE_DATABASE_ID || DEFAULT_DATABASE_ID).trim();
  const docsBaseResource = `projects/${creds.projectId}/databases/${databaseId}/documents`;
  const firestoreBaseUrl = `https://firestore.googleapis.com/v1/${docsBaseResource}`;
  const idToolkitAdminBase = `https://identitytoolkit.googleapis.com/v1/projects/${creds.projectId}`;

  async function idToolkitAdminPost(path: string, body: Record<string, unknown>): Promise<any> {
    const token = await getGoogleAccessToken(creds);
    const resp = await fetch(`${idToolkitAdminBase}${path}`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(body),
    });
    const data: any = await resp.json().catch(() => ({}));
    if (!resp.ok) {
      const msg = data?.error?.message || `Identity Toolkit error (${resp.status})`;
      throw new ApiError(resp.status >= 400 && resp.status < 500 ? resp.status : 500, "FIREBASE_AUTH_ERROR", msg);
    }
    return data;
  }

  const auth: AuthProvider = {
    async createUser(params) {
      const payload: Record<string, unknown> = {};
      if (params.uid) payload.localId = params.uid;
      if (params.email) payload.email = params.email;
      if (params.password) payload.password = params.password;
      if (params.displayName !== undefined) payload.displayName = params.displayName;
      if (params.emailVerified !== undefined) payload.emailVerified = params.emailVerified;
      if (params.disabled !== undefined) payload.disableUser = params.disabled;
      const created = await idToolkitAdminPost("/accounts", payload);
      return auth.getUser(created.localId);
    },

    async getUser(uid) {
      const data = await idToolkitAdminPost("/accounts:lookup", { localId: [uid] });
      const user = data?.users?.[0];
      if (!user) {
        throw new ApiError(404, "USER_NOT_FOUND", `Auth user ${uid} not found.`);
      }
      return mapIdentityUser(user);
    },

    async getUserByEmail(email) {
      const data = await idToolkitAdminPost("/accounts:lookup", { email: [email] });
      const user = data?.users?.[0];
      return user ? mapIdentityUser(user) : null;
    },

    async updateUser(uid, params) {
      const payload: Record<string, unknown> = { localId: uid };
      if (params.email !== undefined) payload.email = params.email;
      if (params.password !== undefined) payload.password = params.password;
      if (params.displayName !== undefined) payload.displayName = params.displayName;
      if (params.emailVerified !== undefined) payload.emailVerified = params.emailVerified;
      if (params.disabled !== undefined) payload.disableUser = params.disabled;
      await idToolkitAdminPost("/accounts:update", payload);
      return auth.getUser(uid);
    },

    async deleteUser(uid) {
      await idToolkitAdminPost("/accounts:delete", { localId: uid });
    },

    async setCustomUserClaims(uid, claims) {
      await idToolkitAdminPost("/accounts:update", {
        localId: uid,
        customAttributes: JSON.stringify(claims ?? {}),
      });
    },

    async createCustomToken(uid, developerClaims) {
      const iat = Math.floor(Date.now() / 1000);
      return signRs256Jwt(
        { alg: "RS256", typ: "JWT" },
        {
          iss: creds.clientEmail,
          sub: creds.clientEmail,
          aud: "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit",
          iat,
          exp: iat + 3600,
          uid,
          ...(developerClaims && Object.keys(developerClaims).length > 0 ? { claims: developerClaims } : {}),
        },
        creds.privateKeyPem
      );
    },

    async verifyIdToken(token, checkRevoked = true) {
      const parts = token.split(".");
      if (parts.length !== 3) {
        throw new ApiError(401, "INVALID_TOKEN", "Malformed ID token.");
      }
      let header: any;
      let payload: any;
      try {
        header = JSON.parse(decodeBase64UrlToString(parts[0]));
        payload = JSON.parse(decodeBase64UrlToString(parts[1]));
      } catch {
        throw new ApiError(401, "INVALID_TOKEN", "Invalid ID token encoding.");
      }

      if (header?.alg !== "RS256" || !header?.kid) {
        throw new ApiError(401, "INVALID_TOKEN", "Unsupported ID token signature header.");
      }

      const nowSec = Math.floor(Date.now() / 1000);
      const expectedIssuer = `https://securetoken.google.com/${creds.projectId}`;
      if (
        payload?.aud !== creds.projectId ||
        payload?.iss !== expectedIssuer ||
        typeof payload?.sub !== "string" ||
        !payload.sub ||
        typeof payload?.exp !== "number" ||
        payload.exp <= nowSec ||
        typeof payload?.iat !== "number" ||
        payload.iat > nowSec + 300
      ) {
        throw new ApiError(401, "INVALID_TOKEN", "ID token claims failed verification.");
      }

      const jwk = await getSecureTokenJwk(header.kid);
      if (!jwk) {
        throw new ApiError(401, "INVALID_TOKEN", "Signing key for ID token not found.");
      }
      const cryptoKey = await globalThis.crypto.subtle.importKey(
        "jwk",
        jwk,
        { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
        false,
        ["verify"]
      );
      const sigOk = await globalThis.crypto.subtle.verify(
        "RSASSA-PKCS1-v1_5",
        cryptoKey,
        decodeBase64UrlToBytes(parts[2]) as BufferSource,
        textEncoder.encode(`${parts[0]}.${parts[1]}`)
      );
      if (!sigOk) {
        throw new ApiError(401, "INVALID_TOKEN", "ID token signature is invalid.");
      }

      if (checkRevoked) {
        const lookup = await idToolkitAdminPost("/accounts:lookup", { localId: [payload.sub] });
        const userRecord = lookup?.users?.[0];
        if (!userRecord) {
          throw new ApiError(401, "USER_NOT_FOUND", "Authenticated user no longer exists.");
        }
        if (userRecord.disabled) {
          throw new ApiError(403, "ACCOUNT_DISABLED", "User account is disabled.");
        }
        const validSinceSec = Number(userRecord.validSince || 0);
        const authTimeSec = Number(payload.auth_time || payload.iat || 0);
        if (validSinceSec > 0 && authTimeSec < validSinceSec) {
          throw new ApiError(401, "TOKEN_REVOKED", "Session token has been revoked. Please sign in again.");
        }
      }

      return {
        uid: payload.sub,
        email: payload.email,
        email_verified: Boolean(payload.email_verified),
        admin: payload.admin === true,
        role: typeof payload.role === "string" ? payload.role : undefined,
        permissions: Array.isArray(payload.permissions) ? payload.permissions : undefined,
      };
    },

    async revokeRefreshTokens(uid) {
      await idToolkitAdminPost("/accounts:update", {
        localId: uid,
        validSince: Math.floor(Date.now() / 1000),
      });
    },

    async generatePasswordResetLink(email) {
      const apiKey = env.FIREBASE_WEB_API_KEY?.trim();
      if (apiKey) {
        const resp = await fetch(
          `https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${encodeURIComponent(apiKey)}`,
          {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ requestType: "PASSWORD_RESET", email }),
          }
        );
        const data: any = await resp.json().catch(() => ({}));
        if (!resp.ok) {
          throw new ApiError(400, "PASSWORD_RESET_FAILED", data?.error?.message || "Failed to send password reset email.");
        }
        return "PASSWORD_RESET_EMAIL_SENT";
      }
      const data = await idToolkitAdminPost("/accounts:sendOobCode", {
        requestType: "PASSWORD_RESET",
        email,
        returnOobLink: true,
      });
      return data?.oobLink || "PASSWORD_RESET_LINK_GENERATED";
    },

    async verifyEmailPassword(email, password) {
      const apiKey = env.FIREBASE_WEB_API_KEY?.trim();
      if (!apiKey) {
        throw new ApiError(500, "AUTH_CONFIG_MISSING", "FIREBASE_WEB_API_KEY is not configured in Cloudflare Secrets.");
      }
      const resp = await fetch(
        `https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${encodeURIComponent(apiKey)}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email, password, returnSecureToken: true }),
        }
      );
      const data: any = await resp.json().catch(() => ({}));
      if (!resp.ok || !data?.localId) {
        const msg = data?.error?.message || "Invalid email or password.";
        if (msg === "USER_DISABLED") {
          throw new ApiError(403, "ACCOUNT_DISABLED", "This account has been disabled by an administrator.");
        }
        throw new ApiError(401, "INVALID_CREDENTIALS", msg);
      }
      return { uid: data.localId, email: data.email || email };
    },
  };

  async function firestoreFetch(pathOrFullUrl: string, init: RequestInit = {}): Promise<any> {
    const token = await getGoogleAccessToken(creds);
    const url = pathOrFullUrl.startsWith("https://")
      ? pathOrFullUrl
      : `${firestoreBaseUrl}${pathOrFullUrl}`;
    const resp = await fetch(url, {
      ...init,
      headers: {
        Authorization: `Bearer ${token}`,
        "Content-Type": "application/json",
        ...(init.headers || {}),
      },
    });
    if (resp.status === 404) {
      return { __notFound: true };
    }
    const text = await resp.text();
    const data = text ? JSON.parse(text) : {};
    if (!resp.ok) {
      throw new ApiError(
        resp.status >= 400 && resp.status < 500 ? resp.status : 500,
        "FIRESTORE_ERROR",
        data?.error?.message || `Firestore REST error (${resp.status})`
      );
    }
    return data;
  }

  function makeCollectionRef(colPath: string): CollectionRef {
    return {
      doc(id?: string): DocRef {
        const docId = id || generateAutoDocId();
        const fullPath = `${colPath}/${docId}`;
        const encoded = encodeDocPath(fullPath);
        return {
          id: docId,
          path: fullPath,
          async get() {
            const res = await firestoreFetch(`/${encoded}`, { method: "GET" });
            if (res?.__notFound) {
              return { exists: false, id: docId, data: () => undefined };
            }
            const jsData = firestoreDocToJs(res);
            return { exists: true, id: docId, data: () => jsData };
          },
          async set(data, options) {
            const fields = docToFirestoreFields(data);
            const maskKeys = options?.merge
              ? Object.keys(data).filter((k) => data[k] !== undefined)
              : [];
            const query = options?.merge && maskKeys.length > 0 ? `?${buildUpdateMaskQuery(maskKeys)}` : "";
            await firestoreFetch(`/${encoded}${query}`, {
              method: "PATCH",
              body: JSON.stringify({ fields }),
            });
          },
          async update(data) {
            const maskKeys = Object.keys(data).filter((k) => data[k] !== undefined);
            if (maskKeys.length === 0) return;
            const fields = docToFirestoreFields(data);
            const params = new URLSearchParams();
            for (const k of maskKeys) params.append("updateMask.fieldPaths", k);
            params.set("currentDocument.exists", "true");
            const res = await firestoreFetch(`/${encoded}?${params.toString()}`, {
              method: "PATCH",
              body: JSON.stringify({ fields }),
            });
            if (res?.__notFound) {
              throw new ApiError(404, "NOT_FOUND", `Document ${fullPath} does not exist.`);
            }
          },
          async delete() {
            await firestoreFetch(`/${encoded}`, { method: "DELETE" });
          },
          collection(subName: string) {
            return makeCollectionRef(`${fullPath}/${subName}`);
          },
        };
      },

      async get() {
        const encodedCol = encodeDocPath(colPath);
        const docs: Array<{ id: string; data(): Record<string, any> }> = [];
        let pageToken: string | undefined;
        do {
          const qs = new URLSearchParams({ pageSize: "1000" });
          if (pageToken) qs.set("pageToken", pageToken);
          const res = await firestoreFetch(`/${encodedCol}?${qs.toString()}`, { method: "GET" });
          if (res?.__notFound) break;
          for (const rawDoc of res.documents ?? []) {
            const parts = String(rawDoc.name || "").split("/");
            const id = parts[parts.length - 1];
            const data = firestoreDocToJs(rawDoc);
            docs.push({ id, data: () => data });
          }
          pageToken = res.nextPageToken;
        } while (pageToken);
        return { docs };
      },

      where(field: string, op: string, value: unknown): QueryRef {
        const filters: Array<{ field: string; op: string; value: unknown }> = [{ field, op, value }];
        const q: QueryRef = {
          where(f2: string, o2: string, v2: unknown) {
            filters.push({ field: f2, op: o2, value: v2 });
            return q;
          },
          async get() {
            const segments = colPath.split("/").filter(Boolean);
            const collectionId = segments[segments.length - 1];
            const parentSegments = segments.slice(0, -1);
            const parentUrl =
              parentSegments.length > 0
                ? `${firestoreBaseUrl}/${encodeDocPath(parentSegments.join("/"))}`
                : firestoreBaseUrl;

            const fieldFilters = filters.map((f) => ({
              fieldFilter: {
                field: { fieldPath: f.field },
                op: mapWhereOp(f.op),
                value: jsToFirestoreValue(f.value),
              },
            }));

            const whereClause =
              fieldFilters.length === 1
                ? fieldFilters[0]
                : { compositeFilter: { op: "AND", filters: fieldFilters } };

            const rows = await firestoreFetch(`${parentUrl}:runQuery`, {
              method: "POST",
              body: JSON.stringify({
                structuredQuery: {
                  from: [{ collectionId }],
                  where: whereClause,
                },
              }),
            });

            const docs: Array<{ id: string; data(): Record<string, any> }> = [];
            if (Array.isArray(rows)) {
              for (const row of rows) {
                if (!row?.document) continue;
                const nameParts = String(row.document.name || "").split("/");
                const id = nameParts[nameParts.length - 1];
                const data = firestoreDocToJs(row.document);
                docs.push({ id, data: () => data });
              }
            }
            return { docs };
          },
        };
        return q;
      },
    };
  }

  const db: StoreProvider = {
    collection(name: string) {
      return makeCollectionRef(name);
    },
    async runTransaction<T>(fn: (tx: StoreTransaction) => Promise<T>): Promise<T> {
      const beginRes = await firestoreFetch(`${firestoreBaseUrl}:beginTransaction`, {
        method: "POST",
        body: JSON.stringify({ options: { readWrite: {} } }),
      });
      const txId = beginRes?.transaction;
      if (!txId) {
        throw new ApiError(500, "TRANSACTION_ERROR", "Failed to start Firestore transaction.");
      }

      const writes: Array<Record<string, any>> = [];
      const tx: StoreTransaction = {
        async get(ref: DocRef) {
          const encoded = encodeDocPath(ref.path);
          const res = await firestoreFetch(
            `/${encoded}?transaction=${encodeURIComponent(txId)}`,
            { method: "GET" }
          );
          if (res?.__notFound) {
            return { exists: false, id: ref.id, data: () => undefined };
          }
          const jsData = firestoreDocToJs(res);
          return { exists: true, id: ref.id, data: () => jsData };
        },
        set(ref: DocRef, data: Record<string, any>, options?: { merge?: boolean }) {
          const docName = `${docsBaseResource}/${ref.path}`;
          const fields = docToFirestoreFields(data);
          const write: Record<string, any> = {
            update: { name: docName, fields },
          };
          if (options?.merge) {
            const maskKeys = Object.keys(data).filter((k) => data[k] !== undefined);
            if (maskKeys.length > 0) {
              write.updateMask = { fieldPaths: maskKeys };
            }
          }
          writes.push(write);
        },
        update(ref: DocRef, data: Record<string, any>) {
          const maskKeys = Object.keys(data).filter((k) => data[k] !== undefined);
          if (maskKeys.length === 0) return;
          const docName = `${docsBaseResource}/${ref.path}`;
          writes.push({
            update: { name: docName, fields: docToFirestoreFields(data) },
            updateMask: { fieldPaths: maskKeys },
            currentDocument: { exists: true },
          });
        },
        delete(ref: DocRef) {
          writes.push({
            delete: `${docsBaseResource}/${ref.path}`,
          });
        },
      };

      try {
        const result = await fn(tx);
        await firestoreFetch(`${firestoreBaseUrl}:commit`, {
          method: "POST",
          body: JSON.stringify({ transaction: txId, writes }),
        });
        return result;
      } catch (err) {
        await firestoreFetch(`${firestoreBaseUrl}:rollback`, {
          method: "POST",
          body: JSON.stringify({ transaction: txId }),
        }).catch(() => undefined);
        throw err;
      }
    },
  };

  return { auth, db, env };
}
