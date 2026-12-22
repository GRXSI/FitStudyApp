import {
  createSessionToken,
  generateSecureState,
  resolveCallerIdentity,
  verifyGoogleIdToken,
  type CallerIdentity,
} from "./auth";
import type { WorkerEnv } from "./env";
import { callGeminiInteractions } from "./gemini";
import { consumeQuota, quotaHeaders, readQuotaStatus } from "./quota";

const MAX_BODY_BYTES = 2 * 1024 * 1024; // 2 MB strict bound to protect 128 MB isolate
const OAUTH_STATE_TTL_SECONDS = 600; // 10 minutes

const SYSTEM_FOOD =
  "Du bist ein weltweit erfahrener Ernährungs- & Weltküche-Experte (syrische, arabische, levantinische, türkische, deutsche, europäische, mediterrane, asiatische, indische und internationale Küche). Antworte auf Deutsch und liefere realistische, nachvollziehbare Nährwertschätzungen als reines JSON.";

const SYSTEM_MEAL_PLAN =
  "Du bist ein Ernährungs-Coach für personalisierte Fitness-Essenspläne aus aller Welt (inkl. syrischer, arabischer, deutscher, türkischer, europäischer & asiatischer Küche). Beachte streng alle Diät- und Halal-Vorgaben. Antworte auf Deutsch als reines JSON.";

const SYSTEM_BODY =
  "Du bist ein sachlicher, unterstützender Fitness- und Haltungs-Coach. Analysiere Haltung, Muskelbalance und sinnvolle Trainingsschwerpunkte konstruktiv und wertfrei (keine medizinische Diagnose, kein Body-Shaming). Antworte auf Deutsch als reines JSON.";

const SYSTEM_COACH =
  "Du bist der persönliche FitStudy KI-Fitness- und Ernährungscoach. Antworte praxisnah, motivierend und kurz (max. 6 Sätze) auf Deutsch mit konkreten Empfehlungen zu Training, Regeneration und Weltküche-Ernährung.";

const MEAL_ANALYSIS_SCHEMA_HINT = `Antworte EXAKT als JSON-Objekt mit diesen Feldern:
{
  "dishName": "Name des Gerichts auf Deutsch",
  "cuisineTag": "z.B. Syrisch & Levantinisch / Deutsch & DACH / Türkisch / Asiatisch",
  "components": [
    {"name": "Zutat/Komponente", "estimatedGrams": 150.0, "kcal": 240, "proteinG": 22.0, "carbsG": 18.0, "fatG": 8.0}
  ],
  "totalKcal": 560,
  "proteinG": 42.0,
  "carbsG": 52.0,
  "fatG": 18.0,
  "fiberG": 7.0,
  "qualityScore": 84,
  "verdictDe": "Kurze sachliche Einschätzung für das Ziel",
  "tipsDe": ["Konkreter Optimierungstipp 1", "Konkreter Optimierungstipp 2"]
}`;

function jsonResponse(
  data: unknown,
  status: number = 200,
  extraHeaders: Record<string, string> = {}
): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...extraHeaders,
    },
  });
}

async function readBoundedJson<T>(request: Request): Promise<{ ok: true; data: T } | { ok: false; response: Response }> {
  const contentLength = Number.parseInt(request.headers.get("Content-Length") ?? "", 10);
  if (Number.isFinite(contentLength) && contentLength > MAX_BODY_BYTES) {
    return {
      ok: false,
      response: jsonResponse(
        { error: "PAYLOAD_TOO_LARGE", messageDe: "Anfrage ist zu groß (max. 2 MB)." },
        413
      ),
    };
  }
  if (!request.body) {
    return {
      ok: false,
      response: jsonResponse(
        { error: "BAD_REQUEST", messageDe: "Leerer Request-Body." },
        400
      ),
    };
  }

  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) {
        total += value.byteLength;
        if (total > MAX_BODY_BYTES) {
          await reader.cancel();
          return {
            ok: false,
            response: jsonResponse(
              { error: "PAYLOAD_TOO_LARGE", messageDe: "Anfrage ist zu groß (max. 2 MB)." },
              413
            ),
          };
        }
        chunks.push(value);
      }
    }
  } finally {
    reader.releaseLock();
  }

  const combined = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    combined.set(chunk, offset);
    offset += chunk.byteLength;
  }

  try {
    const parsed = JSON.parse(new TextDecoder().decode(combined)) as T;
    return { ok: true, data: parsed };
  } catch {
    return {
      ok: false,
      response: jsonResponse({ error: "BAD_JSON", messageDe: "Ungültiges JSON-Format." }, 400),
    };
  }
}

async function requireCaller(request: Request, env: WorkerEnv): Promise<CallerIdentity | Response> {
  const caller = await resolveCallerIdentity(request, env);
  if (!caller) {
    return jsonResponse(
      {
        error: "UNAUTHORIZED",
        messageDe: "Bitte gültige Geräte-ID oder Anmeldung übermitteln.",
      },
      401
    );
  }
  return caller;
}

async function handleAiEndpoint(
  request: Request,
  env: WorkerEnv,
  path: string
): Promise<Response> {
  const callerOrErr = await requireCaller(request, env);
  if (callerOrErr instanceof Response) return callerOrErr;

  const parsed = await readBoundedJson<Record<string, unknown>>(request);
  if (!parsed.ok) return parsed.response;

  const quota = await consumeQuota(env, callerOrErr);
  const qHeaders = quotaHeaders(quota.status);
  if (!quota.allowed) {
    const upgradeHint =
      callerOrErr.tier === "GUEST"
        ? `Dein Tageslimit (${quota.status.limit}/${quota.status.limit} Gratis-Scans als Gast) ist erreicht. Melde dich kostenlos mit Google an für ${env.GOOGLE_DAILY_LIMIT || "10"} Scans/Tag – oder probiere es morgen wieder!`
        : `Dein Tageslimit (${quota.status.limit}/${quota.status.limit} Scans) ist heute erreicht. Morgen steht dir dein Kontingent wieder voll zur Verfügung.`;
    return jsonResponse(
      {
        error: "QUOTA_EXCEEDED",
        messageDe: upgradeHint,
        quota: quota.status,
      },
      429,
      qHeaders
    );
  }

  const body = parsed.data;
  let geminiResult;

  if (path === "/v1/ai/food-photo") {
    const imageBase64 = typeof body.imageBase64 === "string" ? body.imageBase64.trim() : "";
    if (!imageBase64) {
      return jsonResponse({ error: "BAD_REQUEST", messageDe: "Bilddaten fehlen." }, 400, qHeaders);
    }
    const hintText = typeof body.hintText === "string" ? body.hintText.trim() : "";
    const userGoalDe = typeof body.userGoalDe === "string" ? body.userGoalDe.trim() : "Halten";
    const prompt = [
      `Erkenne das Gericht auf dem Foto (auch internationale, syrische, arabische, türkische, deutsche oder europäische Küche). Ziel des Nutzers: ${userGoalDe}.`,
      hintText ? `Zusatzhinweis des Nutzers: ${hintText}` : "",
      MEAL_ANALYSIS_SCHEMA_HINT,
    ]
      .filter(Boolean)
      .join("\n");
    geminiResult = await callGeminiInteractions(env, {
      systemInstruction: SYSTEM_FOOD,
      prompt,
      imageBase64,
      expectJson: true,
    });
  } else if (path === "/v1/ai/food-text") {
    const description = typeof body.description === "string" ? body.description.trim() : "";
    if (description.length < 2) {
      return jsonResponse({ error: "BAD_REQUEST", messageDe: "Bitte Gericht beschreiben." }, 400, qHeaders);
    }
    const userGoalDe = typeof body.userGoalDe === "string" ? body.userGoalDe.trim() : "Halten";
    const prompt = `Analysiere dieses Gericht (auch mehrsprachig/arabisch/deutsch): "${description}". Ziel: ${userGoalDe}.\n${MEAL_ANALYSIS_SCHEMA_HINT}`;
    geminiResult = await callGeminiInteractions(env, {
      systemInstruction: SYSTEM_FOOD,
      prompt,
      expectJson: true,
    });
  } else if (path === "/v1/ai/meal-plan") {
    const targetKcal = Number(body.targetKcal) || 2200;
    const targetProteinG = Number(body.targetProteinG) || 140;
    const targetCarbsG = Number(body.targetCarbsG) || 230;
    const targetFatG = Number(body.targetFatG) || 70;
    const daysCount = Math.min(7, Math.max(1, Number(body.daysCount) || 3));
    const mealsPerDay = Math.min(5, Math.max(3, Number(body.mealsPerDay) || 3));
    const cuisines = Array.isArray(body.cuisines) ? body.cuisines.join(", ") : "International";
    const diets = Array.isArray(body.diets) ? body.diets.join(", ") : "Keine Einschränkung";
    const budgetStyle = typeof body.budgetStyle === "string" ? body.budgetStyle : "Standard";
    const exclusions = typeof body.exclusions === "string" ? body.exclusions : "";

    const prompt = `Erstelle einen ${daysCount}-Tage-Essensplan mit ${mealsPerDay} Mahlzeiten pro Tag.
Tagesziele: ${targetKcal} kcal, ${targetProteinG}g Eiweiß, ${targetCarbsG}g Kohlenhydrate, ${targetFatG}g Fett.
Gewünschte Küchen: ${cuisines}.
Ernährungsform / Regeln: ${diets}.
Budget/Zeit: ${budgetStyle}.
Ausschlüsse: ${exclusions || "keine"}.
Antworte EXAKT als JSON:
{
  "title": "Titel des Plans",
  "days": [
    {
      "dayIndex": 1,
      "meals": [
        {
          "mealSlot": "FRÜHSTÜCK|MITTAG|ABEND|SNACK",
          "dishName": "Gerichtsname",
          "cuisineTag": "Küche",
          "prepMinutes": 15,
          "ingredients": ["200 g Zutat 1", "100 g Zutat 2"],
          "instructions": "Kurze Zubereitung in 2 Sätzen",
          "kcal": 600,
          "proteinG": 45.0,
          "carbsG": 55.0,
          "fatG": 18.0
        }
      ]
    }
  ]
}`;
    geminiResult = await callGeminiInteractions(env, {
      systemInstruction: SYSTEM_MEAL_PLAN,
      prompt,
      expectJson: true,
    });
  } else if (path === "/v1/ai/body-analysis") {
    const imageBase64 = typeof body.imageBase64 === "string" ? body.imageBase64.trim() : "";
    if (!imageBase64) {
      return jsonResponse({ error: "BAD_REQUEST", messageDe: "Bilddaten fehlen." }, 400, qHeaders);
    }
    const userGoalDe = typeof body.userGoalDe === "string" ? body.userGoalDe : "Halten";
    const sexDe = typeof body.sexDe === "string" ? body.sexDe : "Männlich";
    const prompt = `Erstelle eine sachliche, motivierende Fitness-Bodyanalyse für Ziel "${userGoalDe}" (${sexDe}). Keine medizinische Diagnose, kein Body-Shaming.
Antworte EXAKT als JSON:
{
  "postureNotesDe": "Beobachtungen zu Haltung & Symmetrie",
  "muscleBalanceNotesDe": "Einschätzung der Muskelbalance",
  "focusRecommendationsDe": ["Fokus-Tipp 1", "Fokus-Tipp 2", "Fokus-Tipp 3"],
  "disclaimerDe": "Unverbindliche KI-Fitness-Einschätzung – keine medizinische Diagnose und kein Ersatz für ärztliche Beratung."
}`;
    geminiResult = await callGeminiInteractions(env, {
      systemInstruction: SYSTEM_BODY,
      prompt,
      imageBase64,
      expectJson: true,
    });
  } else if (path === "/v1/ai/coach") {
    const userMessage = typeof body.userMessage === "string" ? body.userMessage.trim() : "";
    if (!userMessage) {
      return jsonResponse({ error: "BAD_REQUEST", messageDe: "Nachricht fehlt." }, 400, qHeaders);
    }
    const ctxObj = (body.context && typeof body.context === "object" ? body.context : {}) as Record<string, unknown>;
    const history = Array.isArray(body.history) ? body.history.slice(-6) : [];
    const historyText = history
      .map((h) => {
        const item = h as { role?: string; content?: string };
        return `${item.role === "USER" ? "Nutzer" : "Coach"}: ${item.content ?? ""}`;
      })
      .join("\n");
    const prompt = `Aktueller Fitness-Kontext:
- Ziel: ${ctxObj.goalDe ?? "Halten"}
- Kalorien heute: ${ctxObj.eatenKcalToday ?? 0} / ${ctxObj.targetKcal ?? 2200} kcal (verbrannt: ${ctxObj.burnedKcalToday ?? 0} kcal)
- Eiweiß heute: ${ctxObj.proteinTodayG ?? 0} / ${ctxObj.proteinTargetG ?? 140} g
- Training diese Woche: ${ctxObj.workoutsThisWeek ?? 0} / ${ctxObj.weeklyTarget ?? 4} Einheiten
- Durchschnittlicher Schlaf: ${ctxObj.avgSleepHours ?? 7.5} Std.
${ctxObj.activeProgramName ? `- Trainingsplan: ${ctxObj.activeProgramName}` : ""}
${historyText ? `\nBisheriger Verlauf:\n${historyText}` : ""}

Frage des Nutzers: ${userMessage}`;
    geminiResult = await callGeminiInteractions(env, {
      systemInstruction: SYSTEM_COACH,
      prompt,
      expectJson: false,
    });
    if (geminiResult.ok) {
      return jsonResponse({ reply: geminiResult.text, quota: quota.status }, 200, qHeaders);
    }
  } else {
    return jsonResponse({ error: "NOT_FOUND", messageDe: "Unbekannter KI-Endpunkt." }, 404, qHeaders);
  }

  if (!geminiResult.ok) {
    return jsonResponse(
      {
        error: geminiResult.errorCode ?? "UPSTREAM_ERROR",
        messageDe: geminiResult.errorMessageDe ?? "KI-Anfrage fehlgeschlagen.",
        quota: quota.status,
      },
      geminiResult.status,
      qHeaders
    );
  }

  try {
    const parsedJson = JSON.parse(geminiResult.text ?? "{}");
    return jsonResponse(parsedJson, 200, qHeaders);
  } catch {
    return jsonResponse(
      {
        error: "PARSE_ERROR",
        messageDe: "Die KI-Antwort konnte nicht sauber gelesen werden. Bitte erneut versuchen.",
        quota: quota.status,
      },
      502,
      qHeaders
    );
  }
}

async function handleGoogleAuthStart(request: Request, env: WorkerEnv): Promise<Response> {
  if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET || !env.SESSION_SECRET) {
    return jsonResponse(
      {
        error: "GOOGLE_AUTH_NOT_CONFIGURED",
        messageDe: "Google-Login ist auf diesem Server noch nicht konfiguriert. Gast-Modus funktioniert sofort!",
      },
      503
    );
  }
  const url = new URL(request.url);
  const clientState = url.searchParams.get("client_state")?.trim() || generateSecureState();
  const serverState = generateSecureState();
  const redirectUri = `${url.origin}/v1/auth/google/callback`;

  await env.QUOTA_KV.put(
    `oauth_state:${serverState}`,
    JSON.stringify({ clientState }),
    { expirationTtl: OAUTH_STATE_TTL_SECONDS }
  );

  const googleUrl = new URL("https://accounts.google.com/o/oauth2/v2/auth");
  googleUrl.searchParams.set("client_id", env.GOOGLE_CLIENT_ID);
  googleUrl.searchParams.set("redirect_uri", redirectUri);
  googleUrl.searchParams.set("response_type", "code");
  googleUrl.searchParams.set("scope", "openid email profile");
  googleUrl.searchParams.set("state", serverState);
  googleUrl.searchParams.set("prompt", "select_account");
  return Response.redirect(googleUrl.toString(), 302);
}

async function handleGoogleAuthCallback(request: Request, env: WorkerEnv): Promise<Response> {
  if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET || !env.SESSION_SECRET) {
    return jsonResponse({ error: "GOOGLE_AUTH_NOT_CONFIGURED" }, 503);
  }
  const url = new URL(request.url);
  const code = url.searchParams.get("code");
  const serverState = url.searchParams.get("state");
  if (!code || !serverState) {
    return jsonResponse({ error: "INVALID_CALLBACK", messageDe: "Google-Login abgebrochen." }, 400);
  }

  const storedStateRaw = await env.QUOTA_KV.get(`oauth_state:${serverState}`);
  if (!storedStateRaw) {
    return jsonResponse({ error: "INVALID_STATE", messageDe: "Login-Sitzung abgelaufen. Bitte erneut versuchen." }, 400);
  }
  await env.QUOTA_KV.delete(`oauth_state:${serverState}`);
  const { clientState } = JSON.parse(storedStateRaw) as { clientState: string };

  const redirectUri = `${url.origin}/v1/auth/google/callback`;
  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      code,
      client_id: env.GOOGLE_CLIENT_ID,
      client_secret: env.GOOGLE_CLIENT_SECRET,
      redirect_uri: redirectUri,
      grant_type: "authorization_code",
    }),
    signal: AbortSignal.timeout(15_000),
  });
  if (!tokenResp.ok) {
    return jsonResponse({ error: "OAUTH_EXCHANGE_FAILED", messageDe: "Google-Anmeldung fehlgeschlagen." }, 401);
  }

  const tokenData = (await tokenResp.json()) as { id_token?: string };
  if (!tokenData.id_token) {
    return jsonResponse({ error: "MISSING_ID_TOKEN", messageDe: "Google hat kein ID-Token geliefert." }, 401);
  }

  const verified = await verifyGoogleIdToken(tokenData.id_token, env.GOOGLE_CLIENT_ID, env);
  if (!verified) {
    return jsonResponse({ error: "INVALID_ID_TOKEN", messageDe: "Google-Token ungültig." }, 401);
  }

  const proFlag = await env.QUOTA_KV.get(`tier:google:${verified.sub}`);
  const tier = proFlag === "PRO" ? "PRO" : "GOOGLE";
  const sessionToken = await createSessionToken(
    { sub: verified.sub, email: verified.email, name: verified.name, tier },
    env.SESSION_SECRET
  );

  const appRedirect = new URL(env.APP_REDIRECT_URI || "fitstudy://auth/callback");
  appRedirect.searchParams.set("token", sessionToken);
  appRedirect.searchParams.set("email", verified.email);
  appRedirect.searchParams.set("name", verified.name);
  appRedirect.searchParams.set("tier", tier);
  appRedirect.searchParams.set("state", clientState);
  return Response.redirect(appRedirect.toString(), 302);
}

async function handleGoogleIdTokenLogin(request: Request, env: WorkerEnv): Promise<Response> {
  if (!env.GOOGLE_CLIENT_ID || !env.SESSION_SECRET) {
    return jsonResponse(
      { error: "GOOGLE_AUTH_NOT_CONFIGURED", messageDe: "Google-Login ist auf dem Server noch nicht konfiguriert." },
      503
    );
  }
  const parsed = await readBoundedJson<{ idToken?: string }>(request);
  if (!parsed.ok) return parsed.response;
  const idToken = parsed.data.idToken?.trim();
  if (!idToken) {
    return jsonResponse({ error: "BAD_REQUEST", messageDe: "Google ID-Token fehlt." }, 400);
  }
  const verified = await verifyGoogleIdToken(idToken, env.GOOGLE_CLIENT_ID, env);
  if (!verified) {
    return jsonResponse({ error: "INVALID_ID_TOKEN", messageDe: "Google-Anmeldung ungültig." }, 401);
  }

  const proFlag = await env.QUOTA_KV.get(`tier:google:${verified.sub}`);
  const tier = proFlag === "PRO" ? "PRO" : "GOOGLE";
  const sessionToken = await createSessionToken(
    { sub: verified.sub, email: verified.email, name: verified.name, tier },
    env.SESSION_SECRET
  );
  const quota = await readQuotaStatus(env, { tier, id: verified.sub, email: verified.email, name: verified.name });
  return jsonResponse(
    {
      token: sessionToken,
      email: verified.email,
      name: verified.name,
      tier,
      quota,
    },
    200,
    quotaHeaders(quota)
  );
}

export default {
  async fetch(request: Request, env: Env, _ctx: ExecutionContext): Promise<Response> {
    const workerEnv = env as WorkerEnv;
    const url = new URL(request.url);
    const path = url.pathname;

    console.log(
      JSON.stringify({
        message: "incoming_request",
        method: request.method,
        path,
      })
    );

    try {
      if (request.method === "GET" && path === "/v1/health") {
        return jsonResponse({
          ok: true,
          service: "fitstudy-ai-proxy",
          version: "2.1.0",
          aiConfigured: Boolean(workerEnv.GEMINI_API_KEY?.trim()),
          googleAuthConfigured: Boolean(
            workerEnv.GOOGLE_CLIENT_ID?.trim() && workerEnv.SESSION_SECRET?.trim()
          ),
        });
      }

      if (request.method === "GET" && path === "/v1/quota") {
        const callerOrErr = await requireCaller(request, workerEnv);
        if (callerOrErr instanceof Response) return callerOrErr;
        const quota = await readQuotaStatus(workerEnv, callerOrErr);
        return jsonResponse({ quota }, 200, quotaHeaders(quota));
      }

      if (request.method === "GET" && path === "/v1/auth/google/start") {
        return await handleGoogleAuthStart(request, workerEnv);
      }

      if (request.method === "GET" && path === "/v1/auth/google/callback") {
        return await handleGoogleAuthCallback(request, workerEnv);
      }

      if (request.method === "POST" && path === "/v1/auth/google") {
        return await handleGoogleIdTokenLogin(request, workerEnv);
      }

      if (request.method === "POST" && path.startsWith("/v1/ai/")) {
        return await handleAiEndpoint(request, workerEnv, path);
      }

      return jsonResponse({ error: "NOT_FOUND", messageDe: "Endpunkt nicht gefunden." }, 404);
    } catch (err) {
      console.error(
        JSON.stringify({
          message: "unhandled_worker_error",
          path,
          error: err instanceof Error ? err.message : String(err),
        })
      );
      return jsonResponse(
        { error: "INTERNAL_ERROR", messageDe: "Interner Serverfehler. Bitte später erneut versuchen." },
        500
      );
    }
  },
} satisfies ExportedHandler<Env>;
