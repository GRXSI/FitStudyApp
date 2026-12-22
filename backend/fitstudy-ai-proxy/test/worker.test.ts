import { describe, it, expect, vi, afterEach } from "vitest";
import { env, createExecutionContext, waitOnExecutionContext } from "cloudflare:test";
import worker from "../src/index";
import { createSessionToken } from "../src/auth";
import type { WorkerEnv } from "../src/env";

const TEST_DEVICE_ID = "550e8400-e29b-41d4-a716-446655440000";
const TEST_SESSION_SECRET = "test-super-secret-hmac-key-32-bytes-long";

function testEnv(overrides: Partial<WorkerEnv> = {}): WorkerEnv {
  return {
    ...(env as WorkerEnv),
    GEMINI_API_KEY: "AIza-fake-server-key",
    SESSION_SECRET: TEST_SESSION_SECRET,
    GUEST_DAILY_LIMIT: "5",
    GOOGLE_DAILY_LIMIT: "10",
    ...overrides,
  };
}

async function send(req: Request, customEnv: WorkerEnv = testEnv()): Promise<Response> {
  const ctx = createExecutionContext();
  const res = await worker.fetch(req, customEnv as Env, ctx);
  await waitOnExecutionContext(ctx);
  return res;
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe("FitStudy AI Proxy Worker", () => {
  it("returns health status without exposing secrets", async () => {
    const res = await send(new Request("https://proxy.example/v1/health"));
    expect(res.status).toBe(200);
    const json = (await res.json()) as Record<string, unknown>;
    expect(json.ok).toBe(true);
    expect(json.aiConfigured).toBe(true);
    expect(JSON.stringify(json)).not.toContain("AIza-fake-server-key");
  });

  it("rejects callers without valid UUID device ID or Bearer token", async () => {
    const res = await send(new Request("https://proxy.example/v1/quota"));
    expect(res.status).toBe(401);

    const badUuid = await send(
      new Request("https://proxy.example/v1/quota", {
        headers: { "X-FitStudy-Device-Id": "not-a-uuid" },
      })
    );
    expect(badUuid.status).toBe(401);
  });

  it("enforces 5/day guest quota and returns 429 on 6th call with German upgrade hint", async () => {
    const mockGeminiResponse = JSON.stringify({
      steps: [
        {
          type: "model_output",
          content: [
            {
              type: "text",
              text: JSON.stringify({
                dishName: "Syrische Makloubeh",
                cuisineTag: "Syrisch & Levantinisch",
                components: [],
                totalKcal: 580,
                proteinG: 42,
                carbsG: 54,
                fatG: 18,
                fiberG: 6,
                qualityScore: 86,
                verdictDe: "Ausgewogen",
                tipsDe: ["Mit Joghurt servieren"],
              }),
            },
          ],
        },
      ],
    });

    vi.spyOn(globalThis, "fetch").mockImplementation(async () => {
      return new Response(mockGeminiResponse, { status: 200 });
    });

    const deviceId = crypto.randomUUID();
    for (let i = 1; i <= 5; i++) {
      const res = await send(
        new Request("https://proxy.example/v1/ai/food-text", {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-FitStudy-Device-Id": deviceId,
          },
          body: JSON.stringify({ description: "1 Teller Makloubeh", userGoalDe: "Muskelaufbau" }),
        })
      );
      expect(res.status).toBe(200);
      expect(res.headers.get("X-Quota-Used")).toBe(String(i));
      expect(res.headers.get("X-Quota-Limit")).toBe("5");
      expect(res.headers.get("X-Account-Tier")).toBe("GUEST");
      const data = (await res.json()) as { dishName: string; totalKcal: number };
      expect(data.dishName).toBe("Syrische Makloubeh");
      expect(data.totalKcal).toBe(580);
    }

    // 6th call hits 429 QUOTA_EXCEEDED
    const blocked = await send(
      new Request("https://proxy.example/v1/ai/food-text", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-FitStudy-Device-Id": deviceId,
        },
        body: JSON.stringify({ description: "Noch ein Teller", userGoalDe: "Halten" }),
      })
    );
    expect(blocked.status).toBe(429);
    const errJson = (await blocked.json()) as { error: string; messageDe: string };
    expect(errJson.error).toBe("QUOTA_EXCEEDED");
    expect(errJson.messageDe).toContain("Google");
  });

  it("grants 10/day quota for signed Google session token and rejects tampered tokens", async () => {
    const token = await createSessionToken(
      {
        sub: "google-user-123",
        email: "ammar@example.com",
        name: "Ammar",
        tier: "GOOGLE",
      },
      TEST_SESSION_SECRET
    );

    const quotaRes = await send(
      new Request("https://proxy.example/v1/quota", {
        headers: { Authorization: `Bearer ${token}` },
      })
    );
    expect(quotaRes.status).toBe(200);
    expect(quotaRes.headers.get("X-Quota-Limit")).toBe("10");
    expect(quotaRes.headers.get("X-Account-Tier")).toBe("GOOGLE");

    const tampered = await send(
      new Request("https://proxy.example/v1/quota", {
        headers: { Authorization: `Bearer ${token}tampered` },
      })
    );
    expect(tampered.status).toBe(401);
  });

  it("rejects payloads exceeding 2 MB with 413 Payload Too Large", async () => {
    const huge = "A".repeat(2 * 1024 * 1024 + 100);
    const res = await send(
      new Request("https://proxy.example/v1/ai/food-photo", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-FitStudy-Device-Id": TEST_DEVICE_ID,
        },
        body: JSON.stringify({ imageBase64: huge }),
      })
    );
    expect(res.status).toBe(413);
  });

  it("handles coach chat endpoint with clean reply JSON", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(JSON.stringify({ output_text: "Iss heute noch 40 g Eiweiß, z. B. Shish Taouk!" }), { status: 200 })
    );
    const res = await send(
      new Request("https://proxy.example/v1/ai/coach", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "X-FitStudy-Device-Id": crypto.randomUUID(),
        },
        body: JSON.stringify({
          userMessage: "Was soll ich abends essen?",
          context: { goalDe: "Muskelaufbau", targetKcal: 2600, eatenKcalToday: 1800 },
          history: [],
        }),
      })
    );
    expect(res.status).toBe(200);
    const data = (await res.json()) as { reply: string };
    expect(data.reply).toContain("Shish Taouk");
  });
});
