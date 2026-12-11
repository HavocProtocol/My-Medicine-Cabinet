export type AccountRole =
  | "USER"
  | "SUPER_ADMIN"
  | "USER_MANAGER"
  | "SUPPORT_MANAGER"
  | "BUG_REPORT_MANAGER";

export type AdminPermission =
  | "VIEW_OVERVIEW"
  | "MANAGE_USERS"
  | "MANAGE_PREMIUM"
  | "MANAGE_BUGS"
  | "MANAGE_SUPPORT"
  | "VIEW_ANALYTICS"
  | "MANAGE_NOTIFICATIONS"
  | "MANAGE_CONFIG"
  | "VIEW_AUDIT_LOGS"
  | "MANAGE_ROLES";

export type SubscriptionStatus =
  | "FREE"
  | "TRIAL"
  | "ACTIVE"
  | "CANCELLED"
  | "GRACE_PERIOD"
  | "PAYMENT_FAILED"
  | "EXPIRED"
  | "PENDING";

export const ROLE_DEFAULT_PERMISSIONS: Record<AccountRole, AdminPermission[]> = {
  USER: [],
  SUPER_ADMIN: [
    "VIEW_OVERVIEW",
    "MANAGE_USERS",
    "MANAGE_PREMIUM",
    "MANAGE_BUGS",
    "MANAGE_SUPPORT",
    "VIEW_ANALYTICS",
    "MANAGE_NOTIFICATIONS",
    "MANAGE_CONFIG",
    "VIEW_AUDIT_LOGS",
    "MANAGE_ROLES",
  ],
  USER_MANAGER: ["VIEW_OVERVIEW", "MANAGE_USERS", "MANAGE_NOTIFICATIONS", "VIEW_AUDIT_LOGS"],
  SUPPORT_MANAGER: ["VIEW_OVERVIEW", "MANAGE_SUPPORT", "MANAGE_NOTIFICATIONS", "VIEW_ANALYTICS"],
  BUG_REPORT_MANAGER: ["VIEW_OVERVIEW", "MANAGE_BUGS", "VIEW_ANALYTICS", "VIEW_AUDIT_LOGS"],
};

export interface AuthUserRecord {
  uid: string;
  email?: string;
  emailVerified: boolean;
  displayName?: string;
  disabled: boolean;
  customClaims?: Record<string, unknown>;
}

export interface AuthProvider {
  createUser(params: {
    uid?: string;
    email?: string;
    password?: string;
    displayName?: string;
    emailVerified?: boolean;
    disabled?: boolean;
  }): Promise<AuthUserRecord>;
  getUser(uid: string): Promise<AuthUserRecord>;
  getUserByEmail(email: string): Promise<AuthUserRecord | null>;
  updateUser(
    uid: string,
    params: {
      email?: string;
      password?: string;
      displayName?: string;
      emailVerified?: boolean;
      disabled?: boolean;
    }
  ): Promise<AuthUserRecord>;
  deleteUser(uid: string): Promise<void>;
  setCustomUserClaims(uid: string, claims: Record<string, unknown>): Promise<void>;
  createCustomToken(uid: string, developerClaims?: Record<string, unknown>): Promise<string>;
  verifyIdToken(token: string, checkRevoked?: boolean): Promise<{
    uid: string;
    email?: string;
    email_verified?: boolean;
    admin?: boolean;
    role?: string;
    permissions?: string[];
  }>;
  revokeRefreshTokens(uid: string): Promise<void>;
  generatePasswordResetLink(email: string): Promise<string>;
  verifyEmailPassword(email: string, password: string): Promise<{ uid: string; email: string }>;
}

export interface DocRef {
  id: string;
  path: string;
  get(): Promise<{ exists: boolean; id: string; data(): Record<string, any> | undefined }>;
  set(data: Record<string, any>, options?: { merge?: boolean }): Promise<void>;
  update(data: Record<string, any>): Promise<void>;
  delete(): Promise<void>;
  collection(name: string): CollectionRef;
}

export interface CollectionRef {
  doc(id?: string): DocRef;
  get(): Promise<{ docs: Array<{ id: string; data(): Record<string, any> }> }>;
  where(field: string, op: string, value: unknown): QueryRef;
}

export interface QueryRef {
  get(): Promise<{ docs: Array<{ id: string; data(): Record<string, any> }> }>;
  where(field: string, op: string, value: unknown): QueryRef;
}

export interface StoreProvider {
  collection(name: string): CollectionRef;
  runTransaction<T>(fn: (tx: StoreTransaction) => Promise<T>): Promise<T>;
}

export interface StoreTransaction {
  get(ref: DocRef): Promise<{ exists: boolean; id: string; data(): Record<string, any> | undefined }>;
  set(ref: DocRef, data: Record<string, any>, options?: { merge?: boolean }): void;
  update(ref: DocRef, data: Record<string, any>): void;
  delete(ref: DocRef): void;
}

export type RuntimeEnv = Record<string, string | undefined>;

export interface BackendContext {
  auth: AuthProvider;
  db: StoreProvider;
  env?: RuntimeEnv;
  now?: () => number;
}

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string
  ) {
    super(message);
  }
}
