import type { CallerIdentity } from "./auth";
import type { WorkerEnv } from "./env";

export interface QuotaStatus {
  tier: CallerIdentity["tier"];
  used: number;
  limit: number;
  remaining: number;
  resetDateUtc: string;
  email?: string;
}

const QUOTA_TTL_SECONDS = 48 * 60 * 60; // 48 hours

function utcDateKey(now: Date = new Date()): string {
  return now.toISOString().slice(0, 10);
}

function dailyLimitFor(identity: CallerIdentity, env: WorkerEnv): number {
  const parse = (raw: string | undefined, fallback: number): number => {
    const n = Number.parseInt(raw ?? "", 10);
    return Number.isFinite(n) && n > 0 ? n : fallback;
  };
  switch (identity.tier) {
    case "PRO":
      return parse(env.PRO_DAILY_LIMIT, 100);
    case "GOOGLE":
      return parse(env.GOOGLE_DAILY_LIMIT, 10);
    case "GUEST":
    default:
      return parse(env.GUEST_DAILY_LIMIT, 5);
  }
}

function kvKeyFor(identity: CallerIdentity, dateUtc: string): string {
  return `quota:${identity.tier.toLowerCase()}:${identity.id}:${dateUtc}`;
}

export async function readQuotaStatus(
  env: WorkerEnv,
  identity: CallerIdentity,
  now: Date = new Date()
): Promise<QuotaStatus> {
  const dateUtc = utcDateKey(now);
  const limit = dailyLimitFor(identity, env);
  const raw = await env.QUOTA_KV.get(kvKeyFor(identity, dateUtc));
  const used = raw ? Math.max(0, Number.parseInt(raw, 10) || 0) : 0;
  return {
    tier: identity.tier,
    used,
    limit,
    remaining: Math.max(0, limit - used),
    resetDateUtc: dateUtc,
    email: identity.email,
  };
}

export async function consumeQuota(
  env: WorkerEnv,
  identity: CallerIdentity,
  now: Date = new Date()
): Promise<{ allowed: boolean; status: QuotaStatus }> {
  const dateUtc = utcDateKey(now);
  const key = kvKeyFor(identity, dateUtc);
  const limit = dailyLimitFor(identity, env);
  const raw = await env.QUOTA_KV.get(key);
  const current = raw ? Math.max(0, Number.parseInt(raw, 10) || 0) : 0;

  if (current >= limit) {
    return {
      allowed: false,
      status: {
        tier: identity.tier,
        used: current,
        limit,
        remaining: 0,
        resetDateUtc: dateUtc,
        email: identity.email,
      },
    };
  }

  const nextUsed = current + 1;
  await env.QUOTA_KV.put(key, String(nextUsed), { expirationTtl: QUOTA_TTL_SECONDS });
  return {
    allowed: true,
    status: {
      tier: identity.tier,
      used: nextUsed,
      limit,
      remaining: Math.max(0, limit - nextUsed),
      resetDateUtc: dateUtc,
      email: identity.email,
    },
  };
}

export function quotaHeaders(status: QuotaStatus): Record<string, string> {
  return {
    "X-Quota-Used": String(status.used),
    "X-Quota-Limit": String(status.limit),
    "X-Quota-Remaining": String(status.remaining),
    "X-Account-Tier": status.tier,
  };
}
