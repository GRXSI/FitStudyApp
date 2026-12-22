import type { WorkerEnv } from "./env";

const GEMINI_INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1beta/interactions";
const GEMINI_API_REVISION = "2026-05-20";
const REQUEST_TIMEOUT_MS = 45_000;

export interface GeminiCallResult {
  ok: boolean;
  status: number;
  text?: string;
  errorCode?: string;
  errorMessageDe?: string;
}

export async function callGeminiInteractions(
  env: WorkerEnv,
  options: {
    systemInstruction: string;
    prompt: string;
    imageBase64?: string;
    expectJson: boolean;
  },
  fetcher: typeof fetch = fetch
): Promise<GeminiCallResult> {
  const apiKey = env.GEMINI_API_KEY?.trim();
  if (!apiKey) {
    return {
      ok: false,
      status: 503,
      errorCode: "SERVER_AI_NOT_CONFIGURED",
      errorMessageDe:
        "FitStudy Cloud KI ist noch nicht aktiviert (GEMINI_API_KEY fehlt auf dem Server). Du kannst sofort einen eigenen Key unter Profil -> KI-Einstellungen nutzen.",
    };
  }

  const model = env.GEMINI_MODEL?.trim() || "gemini-4-hydrogen";
  const inputParts: Array<Record<string, string>> = [{ type: "text", text: options.prompt }];
  if (options.imageBase64) {
    inputParts.push({
      type: "image",
      data: options.imageBase64,
      mime_type: "image/jpeg",
    });
  }

  const body: Record<string, unknown> = {
    model,
    system_instruction: options.systemInstruction,
    input: inputParts,
  };
  if (options.expectJson) {
    body.response_format = {
      type: "text",
      mime_type: "application/json",
    };
  }

  let resp: Response;
  try {
    resp = await fetcher(GEMINI_INTERACTIONS_URL, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-goog-api-key": apiKey,
        "Api-Revision": GEMINI_API_REVISION,
      },
      body: JSON.stringify(body),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
  } catch (err) {
    console.error(
      JSON.stringify({
        message: "gemini_upstream_network_error",
        error: err instanceof Error ? err.message : String(err),
      })
    );
    return {
      ok: false,
      status: 502,
      errorCode: "UPSTREAM_NETWORK",
      errorMessageDe: "KI-Server aktuell nicht erreichbar. Bitte kurz warten und erneut versuchen.",
    };
  }

  const rawText = await resp.text();
  if (resp.status === 429) {
    return {
      ok: false,
      status: 429,
      errorCode: "UPSTREAM_RATE_LIMIT",
      errorMessageDe: "KI-Server ist kurzzeitig ausgelastet (429). Bitte in 30 Sekunden erneut versuchen.",
    };
  }
  if (!resp.ok) {
    console.error(
      JSON.stringify({
        message: "gemini_upstream_http_error",
        status: resp.status,
      })
    );
    return {
      ok: false,
      status: 502,
      errorCode: "UPSTREAM_ERROR",
      errorMessageDe: `KI-Dienst hat einen Fehler gemeldet (HTTP ${resp.status}).`,
    };
  }

  const extracted = extractGeminiModelText(rawText);
  if (!extracted) {
    return {
      ok: false,
      status: 502,
      errorCode: "UPSTREAM_EMPTY",
      errorMessageDe: "Die KI hat eine leere Antwort geliefert. Bitte erneut versuchen.",
    };
  }
  return {
    ok: true,
    status: 200,
    text: options.expectJson ? stripMarkdownJsonFences(extracted) : extracted,
  };
}

export function extractGeminiModelText(rawBody: string): string | null {
  try {
    const root = JSON.parse(rawBody) as {
      output_text?: string;
      outputs?: Array<{ type?: string; text?: string }>;
      steps?: Array<{ type?: string; content?: Array<{ type?: string; text?: string }> }>;
    };
    if (typeof root.output_text === "string" && root.output_text.trim().length > 0) {
      return root.output_text.trim();
    }
    if (Array.isArray(root.outputs)) {
      const joined = root.outputs
        .filter((o) => !o.type || o.type === "text")
        .map((o) => (typeof o.text === "string" ? o.text : ""))
        .filter((t) => t.length > 0)
        .join("\n")
        .trim();
      if (joined.length > 0) return joined;
    }
    if (Array.isArray(root.steps)) {
      const joined = root.steps
        .filter((s) => !s.type || s.type === "model_output")
        .flatMap((s) => (Array.isArray(s.content) ? s.content : []))
        .filter((c) => !c.type || c.type === "text")
        .map((c) => (typeof c.text === "string" ? c.text : ""))
        .filter((t) => t.length > 0)
        .join("\n")
        .trim();
      if (joined.length > 0) return joined;
    }
  } catch {
    return null;
  }
  return null;
}

export function stripMarkdownJsonFences(raw: string): string {
  let trimmed = raw.trim();
  if (trimmed.startsWith("```")) {
    const firstNewline = trimmed.indexOf("\n");
    if (firstNewline !== -1) {
      trimmed = trimmed.slice(firstNewline + 1);
    }
    if (trimmed.endsWith("```")) {
      trimmed = trimmed.slice(0, -3).trim();
    }
  }
  const firstBrace = trimmed.indexOf("{");
  const lastBrace = trimmed.lastIndexOf("}");
  if (firstBrace >= 0 && lastBrace > firstBrace) {
    return trimmed.slice(firstBrace, lastBrace + 1);
  }
  return trimmed;
}
