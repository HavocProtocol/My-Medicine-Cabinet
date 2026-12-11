import { onRequest } from "firebase-functions/v2/https";
import * as admin from "firebase-admin";
import { getFirestore } from "firebase-admin/firestore";
import { createApiHandler, NAMED_DATABASE_ID } from "./router";
import { ApiError, AuthProvider, BackendContext, StoreProvider } from "./types";

export { createApiHandler, NAMED_DATABASE_ID, HttpReq, HttpRes } from "./router";

function buildLiveFirebaseContext(): BackendContext {
  if (admin.apps.length === 0) {
    admin.initializeApp();
  }
  const auth = admin.auth();
  const db = getFirestore(admin.app(), NAMED_DATABASE_ID);

  const authProvider: AuthProvider = {
    createUser: (p) => auth.createUser(p) as any,
    getUser: (uid) => auth.getUser(uid) as any,
    getUserByEmail: async (email) => {
      try {
        return (await auth.getUserByEmail(email)) as any;
      } catch (e: any) {
        if (e?.code === "auth/user-not-found") return null;
        throw e;
      }
    },
    updateUser: (uid, p) => auth.updateUser(uid, p) as any,
    deleteUser: (uid) => auth.deleteUser(uid),
    setCustomUserClaims: (uid, claims) => auth.setCustomUserClaims(uid, claims),
    createCustomToken: (uid, claims) => auth.createCustomToken(uid, claims),
    verifyIdToken: (token, checkRevoked = true) => auth.verifyIdToken(token, checkRevoked) as any,
    revokeRefreshTokens: (uid) => auth.revokeRefreshTokens(uid),
    generatePasswordResetLink: (email) => auth.generatePasswordResetLink(email),
    verifyEmailPassword: async (email, password) => {
      const apiKey = process.env.FIREBASE_WEB_API_KEY;
      if (!apiKey) {
        throw new ApiError(500, "AUTH_CONFIG_MISSING", "FIREBASE_WEB_API_KEY is not configured.");
      }
      const resp = await fetch(
        `https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${encodeURIComponent(apiKey)}`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email, password, returnSecureToken: true }),
        }
      );
      const data: any = await resp.json();
      if (!resp.ok || !data?.localId) {
        throw new ApiError(401, "INVALID_CREDENTIALS", data?.error?.message || "Invalid email or password.");
      }
      return { uid: data.localId, email: data.email || email };
    },
  };

  return {
    auth: authProvider,
    db: db as unknown as StoreProvider,
    env: process.env as Record<string, string | undefined>,
  };
}

export const api = onRequest({ cors: true }, async (req, res) => {
  const handler = createApiHandler(buildLiveFirebaseContext());
  await handler(
    {
      method: req.method,
      path: req.path,
      headers: req.headers as Record<string, string | undefined>,
      query: req.query as Record<string, string | undefined>,
      body: req.body,
    },
    res
  );
});
