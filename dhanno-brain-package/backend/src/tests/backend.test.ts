import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import test from "node:test";
import {
  InMemoryBrainStore,
  calculateRsi14,
  detectEmotion,
  detectLanguage,
  generateChatResponse,
  generateChatStream,
  type GeminiModelClient,
  redactSecrets,
} from "../services/brainServices.js";
import { config, validateConfig } from "../config.js";
import { createApp } from "../server.js";
import { Pool } from "pg";
import { PostgresBrainStore } from "../services/PostgresBrainStore.js";

test("detectLanguage identifies Hindi, Hinglish, and English", () => {
  assert.equal(detectLanguage("नमस्ते अजय जी"), "hi-IN");
  assert.equal(detectLanguage("mera aaj ka business plan batao"), "hi-Latn");
  assert.equal(detectLanguage("Generate revenue summary"), "en-IN");
});

test("detectEmotion handles affection and flags risky claims for polite disagreement", () => {
  const love = detectEmotion("धन कवर और परिवार से प्यार है");
  assert.equal(love.emotion, "AFFECTION");

  const risky = detectEmotion("बिना स्टॉप लॉस के all in कर दूँ");
  assert.equal(risky.politeDisagreement, true);
});

test("redactSecrets masks API keys", () => {
  const clean = redactSecrets("key=AIzaSyDummySecretValue1234567890123456");
  assert.ok(!clean.includes("AIzaSy"));
  assert.ok(clean.includes("[REDACTED_SECRET]"));
  const bearer = redactSecrets("Authorization: Bearer should-not-appear");
  assert.ok(!bearer.includes("should-not-appear"));
});

test("calculateRsi14 detects strong uptrend", () => {
  const closes = Array.from({ length: 20 }, (_, i) => 100 + i * 2);
  const rsi = calculateRsi14(closes);
  assert.ok(rsi > 80);
});

test("InMemoryBrainStore syncs memories, detects version conflict, and enforces approval lifecycle", () => {
  const store = new InMemoryBrainStore();
  const first = store.syncMemory([
    { id: "m1", type: "LONG_TERM", key: "owner", content: "Ajay Sisodiya", version: 1, updatedAtMs: 1000 },
  ]);
  assert.equal(first.acceptedCount, 1);
  assert.equal(first.conflicts.length, 0);

  const stale = store.syncMemory([
    { id: "m1", type: "LONG_TERM", key: "owner", content: "Other", version: 1, updatedAtMs: 2000 },
  ]);
  assert.equal(stale.conflicts.length, 1);
  assert.equal(stale.conflicts[0], "owner");

  const approval = store.requestApproval("TOOL_EXECUTION", "android.sensitive_action", "Send SMS");
  assert.equal(approval.status, "PENDING");
  const resolved = store.resolveApproval(approval.id, true);
  assert.equal(resolved?.status, "APPROVED");
  assert.equal(store.resolveApproval(approval.id, false), null);
});

async function requestJson(
  path: string,
  body: unknown,
  options: { token?: string; nodeEnv?: string; apiAuthToken?: string } = {},
): Promise<{ status: number; body: Record<string, unknown> }> {
  const store = new InMemoryBrainStore();
  const app = createApp(store, {
    ...config,
    nodeEnv: options.nodeEnv ?? "test",
    apiAuthToken: options.apiAuthToken ?? "",
    geminiApiKey: "",
  });
  const server = app.listen(0, "127.0.0.1");
  try {
    await new Promise<void>((resolve, reject) => {
      server.once("listening", resolve);
      server.once("error", reject);
    });
    const address = server.address();
    assert.ok(address && typeof address !== "string");
    const response = await fetch(`http://127.0.0.1:${address.port}${path}`, {
      method: "POST",
      headers: {
        "content-type": "application/json",
        ...(options.token ? { authorization: `Bearer ${options.token}` } : {}),
      },
      body: JSON.stringify(body),
    });
    return {
      status: response.status,
      body: (await response.json()) as Record<string, unknown>,
    };
  } finally {
    await new Promise<void>((resolve, reject) =>
      server.close((error) => (error ? reject(error) : resolve())),
    );
  }
}

test("production endpoints fail closed when API_AUTH_TOKEN is missing", async () => {
  const response = await requestJson(
    "/dhanno/v1/approvals/not-real/decision",
    { approve: true },
    { nodeEnv: "production" },
  );
  assert.equal(response.status, 503);
  assert.equal(response.body.error, "AUTH_NOT_CONFIGURED");
});

test("production configuration rejects missing token or database", () => {
  const invalid = validateConfig({ ...config, nodeEnv: "production", apiAuthToken: "", databaseUrl: "" });
  assert.ok(invalid.some((error) => error.includes("API_AUTH_TOKEN")));
  assert.ok(invalid.some((error) => error.includes("DATABASE_URL")));
  assert.deepEqual(
    validateConfig({
      ...config,
      nodeEnv: "production",
      apiAuthToken: "a-secure-test-token-that-is-over-thirty-two-characters",
      databaseUrl: "postgres://localhost/dhanno",
    }),
    [],
  );
});

test("approval endpoint rejects string booleans and resolves only explicit booleans", async () => {
  const store = new InMemoryBrainStore();
  const approval = store.requestApproval("TOOL", "sensitive", "test");
  const token = "test-token-with-more-than-thirty-two-characters";
  const settings = { ...config, nodeEnv: "test", apiAuthToken: token, geminiApiKey: "" };

  const app = createApp(store, settings);
  const server = app.listen(0, "127.0.0.1");
  try {
    await new Promise<void>((resolve, reject) => {
      server.once("listening", resolve);
      server.once("error", reject);
    });
    const address = server.address();
    assert.ok(address && typeof address !== "string");
    const endpoint = `http://127.0.0.1:${address.port}/dhanno/v1/approvals/${approval.id}/decision`;
    const request = (approve: unknown) =>
      fetch(endpoint, {
        method: "POST",
        headers: { "content-type": "application/json", authorization: `Bearer ${token}` },
        body: JSON.stringify({ approve }),
      });

    const invalid = await request("false");
    assert.equal(invalid.status, 400);
    assert.equal(approval.status, "PENDING");

    const valid = await request(false);
    assert.equal(valid.status, 200);
    assert.equal(approval.status, "REJECTED");
  } finally {
    await new Promise<void>((resolve, reject) =>
      server.close((error) => (error ? reject(error) : resolve())),
    );
  }
});

test("private memory is rejected by the cloud sync API", async () => {
  const token = "test-token-with-more-than-thirty-two-characters";
  const response = await requestJson(
    "/dhanno/v1/memory/sync",
    {
      deviceId: "test-device",
      lastSyncMs: 0,
      items: [
        {
          id: "private",
          type: "LONG_TERM",
          key: "secret",
          content: "private content",
          version: 1,
          updatedAtMs: 1,
          isPrivate: true,
        },
      ],
    },
    { apiAuthToken: token, token },
  );
  assert.equal(response.status, 400);
  assert.equal(response.body.error, "INVALID_INPUT");
});

test("unknown tool IDs do not return success-shaped placeholder output", async () => {
  const response = await requestJson("/dhanno/v1/tools/invoke", { toolId: "unregistered.tool" });
  assert.equal(response.status, 404);
  assert.equal(response.body.error, "UNKNOWN_TOOL");
});

test("chat response is explicitly labeled when Gemini is not configured", async () => {
  const response = await requestJson("/dhanno/v1/chat", { message: "नमस्ते" });
  assert.equal(response.status, 200);
  assert.equal(response.body.isPlaceholder, true);
  assert.match(String(response.body.reply), /GEMINI_API_KEY/);
});

test("Gemini SDK call uses selected model, redacts prompt secrets, and preserves supplied context", async () => {
  let captured: Parameters<GeminiModelClient["generateContent"]>[0] | undefined;
  const client: GeminiModelClient = {
    async generateContent(parameters) {
      captured = parameters;
      return { text: "A real model response from the mocked SDK." };
    },
  };
  const generated = await generateChatResponse(
    "Set api_key=not-a-real-secret",
    "en-IN",
    "NEUTRAL",
    [{ role: "user", text: "Earlier question" }, { role: "model", text: "Earlier answer" }],
    client,
  );
  assert.equal(generated.isPlaceholder, false);
  assert.equal(generated.reply, "A real model response from the mocked SDK.");
  assert.ok(captured);
  assert.equal(captured.contents.length, 3);
  assert.ok(captured.contents[2].parts[0].text.includes("[REDACTED_SECRET]"));
  assert.equal(captured.contents[0].parts[0].text, "Earlier question");
});

test("Gemini stream emits real model chunks instead of buffering a fake completion", async () => {
  const client: GeminiModelClient = {
    async generateContent() {
      return { text: "unused" };
    },
    async generateContentStream() {
      return (async function* () {
        yield { text: "नमस्ते " };
        yield { text: "अजय जी" };
      })();
    },
  };
  const chunks = [];
  for await (const chunk of generateChatStream("नमस्ते", "hi-IN", "NEUTRAL", [], client)) {
    chunks.push(chunk);
  }
  assert.deepEqual(chunks, [
    { delta: "नमस्ते ", isPlaceholder: false },
    { delta: "अजय जी", isPlaceholder: false },
  ]);
});

test(
  "PostgreSQL store retains state across store instances",
  { skip: process.env.RUN_POSTGRES_INTEGRATION_TESTS !== "true" },
  async () => {
    const connectionString = process.env.DATABASE_URL;
    assert.ok(connectionString);
    const firstStore = new PostgresBrainStore(new Pool({ connectionString }));
    await firstStore.initialize();
    const uniqueKey = `persistence-test-${randomUUID()}`;
    try {
      await firstStore.syncMemory([
        {
          id: "persistence-test",
          type: "LONG_TERM",
          key: uniqueKey,
          content: "persisted",
          version: 1,
          updatedAtMs: Date.now(),
        },
      ]);
      const secondStore = new PostgresBrainStore(new Pool({ connectionString }));
      try {
        const duplicate = await secondStore.syncMemory([
          {
            id: "persistence-test",
            type: "LONG_TERM",
            key: uniqueKey,
            content: "stale",
            version: 1,
            updatedAtMs: Date.now(),
          },
        ]);
        assert.deepEqual(duplicate.conflicts, [uniqueKey]);
        assert.ok(duplicate.serverItems.some((item) => item.key === uniqueKey && item.content === "persisted"));
      } finally {
        await secondStore.close();
      }
    } finally {
      await firstStore.close();
    }
  },
);
