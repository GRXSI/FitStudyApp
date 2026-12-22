/**
 * Combines Wrangler-generated bindings (`Env` from `worker-configuration.d.ts`)
 * with runtime secrets configured via `wrangler secret put`.
 */
export type WorkerEnv = Env & {
  GEMINI_API_KEY?: string;
  SESSION_SECRET?: string;
  GOOGLE_CLIENT_ID?: string;
  GOOGLE_CLIENT_SECRET?: string;
};
