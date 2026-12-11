const textEncoder = new TextEncoder();

function bytesToHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

function hexToBytes(hex: string): Uint8Array {
  if (hex.length % 2 !== 0) {
    throw new Error("Invalid hex string length");
  }
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) {
    const parsed = Number.parseInt(hex.slice(i * 2, i * 2 + 2), 16);
    if (Number.isNaN(parsed)) throw new Error("Invalid hex character");
    out[i] = parsed;
  }
  return out;
}

export function timingSafeEqualStrings(a: string, b: string): boolean {
  const bytesA = textEncoder.encode(a);
  const bytesB = textEncoder.encode(b);
  if (bytesA.length !== bytesB.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < bytesA.length; i++) {
    diff |= bytesA[i] ^ bytesB[i];
  }
  return diff === 0;
}

export async function sha256Hex(input: string): Promise<string> {
  const digest = await globalThis.crypto.subtle.digest("SHA-256", textEncoder.encode(input));
  return bytesToHex(new Uint8Array(digest));
}

export async function hashPasswordPbkdf2(password: string, iterations = 100_000): Promise<string> {
  const saltBytes = new Uint8Array(16);
  globalThis.crypto.getRandomValues(saltBytes);
  const keyMaterial = await globalThis.crypto.subtle.importKey(
    "raw",
    textEncoder.encode(password),
    "PBKDF2",
    false,
    ["deriveBits"]
  );
  const derivedBits = await globalThis.crypto.subtle.deriveBits(
    {
      name: "PBKDF2",
      hash: "SHA-256",
      salt: saltBytes,
      iterations,
    },
    keyMaterial,
    256
  );
  return `pbkdf2$${iterations}$${bytesToHex(saltBytes)}$${bytesToHex(new Uint8Array(derivedBits))}`;
}

declare const require: ((id: string) => any) | undefined;

async function verifyLegacyScryptInNode(password: string, salt: string, expectedHex: string): Promise<boolean> {
  try {
    if (typeof process === "undefined" || !process?.versions?.node || typeof require !== "function") {
      return false;
    }
    const modName = "node:" + "crypto";
    const nodeCrypto = require(modName);
    const derived: Uint8Array = nodeCrypto.scryptSync(password, salt, 64);
    const expectedBuf = typeof Buffer !== "undefined" ? Buffer.from(expectedHex, "hex") : hexToBytes(expectedHex);
    if (derived.length !== expectedBuf.length) return false;
    return nodeCrypto.timingSafeEqual(derived, expectedBuf);
  } catch {
    return false;
  }
}

export async function verifyPassword(password: string, storedHash: string): Promise<boolean> {
  if (!storedHash || typeof storedHash !== "string") return false;
  const parts = storedHash.split("$");

  if (parts.length === 4 && parts[0] === "pbkdf2") {
    const iterations = Number.parseInt(parts[1], 10);
    const saltHex = parts[2];
    const expectedHex = parts[3];
    if (!Number.isFinite(iterations) || iterations < 10_000 || !saltHex || !expectedHex) {
      return false;
    }
    try {
      const saltBytes = hexToBytes(saltHex);
      const expectedBytes = hexToBytes(expectedHex);
      const keyMaterial = await globalThis.crypto.subtle.importKey(
        "raw",
        textEncoder.encode(password),
        "PBKDF2",
        false,
        ["deriveBits"]
      );
      const derivedBits = await globalThis.crypto.subtle.deriveBits(
        {
          name: "PBKDF2",
          hash: "SHA-256",
          salt: saltBytes as BufferSource,
          iterations,
        },
        keyMaterial,
        expectedBytes.length * 8
      );
      const derivedHex = bytesToHex(new Uint8Array(derivedBits));
      return timingSafeEqualStrings(derivedHex, expectedHex.toLowerCase());
    } catch {
      return false;
    }
  }

  if (parts.length === 3 && parts[0] === "scrypt") {
    const [, salt, expectedHex] = parts;
    if (!salt || !expectedHex) return false;
    return verifyLegacyScryptInNode(password, salt, expectedHex);
  }

  return false;
}

export function validateEmailFormat(email: string): string {
  const normalized = email.trim().toLowerCase();
  const regex = /^[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-zA-Z0-9-]+(?:\.[a-zA-Z0-9-]+)+$/;
  if (!normalized || normalized.length > 254 || !regex.test(normalized)) {
    throw new Error("Please provide a valid email address.");
  }
  return normalized;
}

export function validatePasswordStrength(password: string): void {
  if (!password || password.length < 8) {
    throw new Error("Password must be at least 8 characters long.");
  }
  if (password.length > 128) {
    throw new Error("Password must not exceed 128 characters.");
  }
  if (!/[A-Z]/.test(password) || !/[a-z]/.test(password) || !/[0-9]/.test(password)) {
    throw new Error("Password must contain at least one uppercase letter, one lowercase letter, and one number.");
  }
}

export function normalizeUsername(username: string): string {
  return username.trim().toLowerCase();
}
