import type { WorkerEnv } from "./env";

export type AccountTier = "GUEST" | "GOOGLE" | "PRO";

export interface CallerIdentity {
  tier: AccountTier;
  id: string;
  email?: string;
  name?: string;
}

export interface SessionPayload {
  sub: string;
  email: string;
  name: string;
  tier: "GOOGLE" | "PRO";
  iat: number;
  exp: number;
}

const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const SESSION_TTL_SECONDS = 7 * 24 * 60 * 60; // 7 days
const GOOGLE_JWKS_URL = "https://www.googleapis.com/oauth2/v3/certs";
const GOOGLE_JWKS_KV_KEY = "cache:google_jwks_v3";
const GOOGLE_JWKS_TTL_SECONDS = 3600;

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlDecode(str: string): Uint8Array {
  const padded = str.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (str.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

async function importHmacKey(secret: string): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
}

async function timingSafeStringsEqual(a: string, b: string): Promise<boolean> {
  const enc = new TextEncoder();
  const [hashA, hashB] = await Promise.all([
    crypto.subtle.digest("SHA-256", enc.encode(a)),
    crypto.subtle.digest("SHA-256", enc.encode(b)),
  ]);
  return crypto.subtle.timingSafeEqual(hashA, hashB);
}

export async function createSessionToken(
  payload: Omit<SessionPayload, "iat" | "exp">,
  secret: string,
  nowEpochSec: number = Math.floor(Date.now() / 1000)
): Promise<string> {
  const fullPayload: SessionPayload = {
    ...payload,
    iat: nowEpochSec,
    exp: nowEpochSec + SESSION_TTL_SECONDS,
  };
  const headerB64 = base64UrlEncode(new TextEncoder().encode(JSON.stringify({ alg: "HS256", typ: "JWT" })));
  const bodyB64 = base64UrlEncode(new TextEncoder().encode(JSON.stringify(fullPayload)));
  const signingInput = `${headerB64}.${bodyB64}`;
  const key = await importHmacKey(secret);
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(signingInput));
  return `${signingInput}.${base64UrlEncode(new Uint8Array(sig))}`;
}

export async function verifySessionToken(
  token: string,
  secret: string,
  nowEpochSec: number = Math.floor(Date.now() / 1000)
): Promise<SessionPayload | null> {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [headerB64, bodyB64, sigB64] = parts;
  const signingInput = `${headerB64}.${bodyB64}`;
  const key = await importHmacKey(secret);
  const expectedSig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(signingInput));
  const expectedB64 = base64UrlEncode(new Uint8Array(expectedSig));
  const validSig = await timingSafeStringsEqual(sigB64, expectedB64);
  if (!validSig) return null;

  try {
    const parsed = JSON.parse(new TextDecoder().decode(base64UrlDecode(bodyB64))) as SessionPayload;
    if (!parsed.sub || !parsed.email || typeof parsed.exp !== "number") return null;
    if (parsed.exp <= nowEpochSec) return null;
    if (parsed.tier !== "GOOGLE" && parsed.tier !== "PRO") return null;
    return parsed;
  } catch {
    return null;
  }
}

interface GoogleJwk extends JsonWebKey {
  kid?: string;
}

export interface VerifiedGoogleClaims {
  sub: string;
  email: string;
  name: string;
  emailVerified: boolean;
}

export async function verifyGoogleIdToken(
  idToken: string,
  expectedClientId: string,
  env: WorkerEnv,
  fetcher: typeof fetch = fetch
): Promise<VerifiedGoogleClaims | null> {
  const parts = idToken.split(".");
  if (parts.length !== 3) return null;

  let header: { alg?: string; kid?: string };
  let claims: {
    iss?: string;
    aud?: string;
    sub?: string;
    email?: string;
    email_verified?: boolean;
    name?: string;
    exp?: number;
  };
  try {
    header = JSON.parse(new TextDecoder().decode(base64UrlDecode(parts[0])));
    claims = JSON.parse(new TextDecoder().decode(base64UrlDecode(parts[1])));
  } catch {
    return null;
  }

  if (header.alg !== "RS256" || !header.kid) return null;
  const nowSec = Math.floor(Date.now() / 1000);
  if (typeof claims.exp !== "number" || claims.exp <= nowSec) return null;
  if (claims.iss !== "https://accounts.google.com" && claims.iss !== "accounts.google.com") return null;
  if (claims.aud !== expectedClientId) return null;
  if (!claims.sub || !claims.email || claims.email_verified !== true) return null;

  const jwks = await loadGoogleJwks(env, fetcher);
  const jwk = jwks.find((k) => k.kid === header.kid);
  if (!jwk) return null;

  try {
    const pubKey = await crypto.subtle.importKey(
      "jwk",
      jwk,
      { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
      false,
      ["verify"]
    );
    const verified = await crypto.subtle.verify(
      "RSASSA-PKCS1-v1_5",
      pubKey,
      base64UrlDecode(parts[2]),
      new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
    );
    if (!verified) return null;
    return {
      sub: claims.sub,
      email: claims.email,
      name: claims.name || claims.email.split("@")[0] || "Nutzer",
      emailVerified: true,
    };
  } catch {
    return null;
  }
}

async function loadGoogleJwks(env: WorkerEnv, fetcher: typeof fetch): Promise<GoogleJwk[]> {
  const cached = await env.QUOTA_KV.get(GOOGLE_JWKS_KV_KEY);
  if (cached) {
    try {
      const parsed = JSON.parse(cached) as { keys?: GoogleJwk[] };
      if (Array.isArray(parsed.keys) && parsed.keys.length > 0) return parsed.keys;
    } catch {
      // fall through to live fetch
    }
  }
  const resp = await fetcher(GOOGLE_JWKS_URL, { signal: AbortSignal.timeout(10_000) });
  if (!resp.ok) return [];
  const raw = await resp.text();
  try {
    const parsed = JSON.parse(raw) as { keys?: GoogleJwk[] };
    if (Array.isArray(parsed.keys) && parsed.keys.length > 0) {
      await env.QUOTA_KV.put(GOOGLE_JWKS_KV_KEY, raw, { expirationTtl: GOOGLE_JWKS_TTL_SECONDS });
      return parsed.keys;
    }
  } catch {
    return [];
  }
  return [];
}

export async function resolveCallerIdentity(
  request: Request,
  env: WorkerEnv
): Promise<CallerIdentity | null> {
  const authHeader = request.headers.get("Authorization")?.trim() ?? "";
  if (authHeader.startsWith("Bearer ")) {
    const token = authHeader.slice(7).trim();
    if (token && env.SESSION_SECRET) {
      const session = await verifySessionToken(token, env.SESSION_SECRET);
      if (session) {
        // Check if account was upgraded to PRO in KV
        const proFlag = await env.QUOTA_KV.get(`tier:google:${session.sub}`);
        const effectiveTier: AccountTier = proFlag === "PRO" ? "PRO" : session.tier;
        return {
          tier: effectiveTier,
          id: session.sub,
          email: session.email,
          name: session.name,
        };
      }
    }
    return null;
  }

  const deviceId = request.headers.get("X-FitStudy-Device-Id")?.trim() ?? "";
  if (UUID_REGEX.test(deviceId)) {
    return {
      tier: "GUEST",
      id: deviceId.toLowerCase(),
    };
  }
  return null;
}

export function generateSecureState(): string {
  const bytes = new Uint8Array(24);
  crypto.getRandomValues(bytes);
  return Array.from(bytes)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}
