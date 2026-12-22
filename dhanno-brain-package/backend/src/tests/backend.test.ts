import assert from "node:assert/strict";
import test from "node:test";
import { validateProductionConfig } from "../config.js";
import { checkBearerToken } from "../security.js";
import { app } from "../server.js";
import {
  BackendConfigurationError,
  InMemoryBrainStore,
  generateChatResponse,
  GeminiApiError,
  calculateRsi14,
  detectEmotion,
  detectLanguage,
  redactSecrets,
} from "../services/brainServices.js";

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
});

test("InMemoryBrainStore never stores or returns private memories", () => {
  const store = new InMemoryBrainStore();
  const result = store.syncMemory([
    { id: "private1", type: "LONG_TERM", key: "secret", content: "private", version: 1, updatedAtMs: 1000, isPrivate: true },
  ]);

  assert.equal(result.acceptedCount, 0);
  assert.equal(store.memories.has("secret"), false);
  assert.deepEqual(result.serverItems, []);
});

test("private memories are discarded before they can replace an existing public record", () => {
  const store = new InMemoryBrainStore();
  store.syncMemory([
    { id: "public1", type: "LONG_TERM", key: "shared-key", content: "public", version: 1, updatedAtMs: 1000 },
  ]);
  const result = store.syncMemory([
    { id: "private1", type: "LONG_TERM", key: "shared-key", content: "private", version: 2, updatedAtMs: 2000, isPrivate: true },
  ]);

  assert.equal(result.acceptedCount, 0);
  assert.equal(store.memories.get("shared-key")?.content, "public");
});

test("production startup requires a strong API authentication token", () => {
  assert.throws(
    () => validateProductionConfig({ nodeEnv: "production", apiAuthToken: "" }),
    /API_AUTH_TOKEN/,
  );
  assert.doesNotThrow(
    () => validateProductionConfig({ nodeEnv: "production", apiAuthToken: "a".repeat(32) }),
  );
  assert.doesNotThrow(
    () => validateProductionConfig({ nodeEnv: "development", apiAuthToken: "" }),
  );
});

test("protected API bearer token check fails closed", () => {
  assert.equal(checkBearerToken(undefined, ""), "not_configured");
  assert.equal(checkBearerToken(undefined, "secret"), "invalid");
  assert.equal(checkBearerToken("Bearer wrong", "secret"), "invalid");
  assert.equal(checkBearerToken("Bearer secret", "secret"), "valid");
});

test("protected HTTP routes reject requests when the backend token is not configured", async () => {
  const server = app.listen(0);
  try {
    const address = server.address();
    assert.ok(address && typeof address === "object");
    const response = await fetch(`http://127.0.0.1:${address.port}/dhanno/v1/approvals/example/decision`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ approve: true }),
    });
    assert.equal(response.status, 503);
    assert.deepEqual(await response.json(), {
      error: "AUTH_NOT_CONFIGURED",
      message: "Backend authentication is not configured.",
    });
  } finally {
    await new Promise<void>((resolve, reject) => {
      server.close((error) => error ? reject(error) : resolve());
    });
  }
});

test("Gemini integration sends a server-side request and returns actual model output", async () => {
  let requestUrl = "";
  let requestInit: RequestInit | undefined;
  const result = await generateChatResponse("नमस्ते", "hi-IN", "NEUTRAL", {
    apiKey: "server-only-test-key",
    model: "gemini-test",
    fetchImpl: async (input, init) => {
      requestUrl = String(input);
      requestInit = init;
      return new Response(JSON.stringify({
        candidates: [{ content: { parts: [{ text: "नमस्ते अजय जी" }] } }],
        usageMetadata: { promptTokenCount: 8, candidatesTokenCount: 4 },
      }), { status: 200 });
    },
  });

  assert.equal(result.reply, "नमस्ते अजय जी");
  assert.equal(result.isPlaceholder, false);
  assert.equal(result.modelUsed, "gemini-test");
  assert.deepEqual(result.usage, { promptTokenCount: 8, candidatesTokenCount: 4 });
  assert.equal(requestUrl.includes("server-only-test-key"), false);
  assert.equal(new Headers(requestInit?.headers).get("x-goog-api-key"), "server-only-test-key");
  assert.match(String(requestInit?.body), /Preferred language: hi-IN/);
});

test("Gemini configuration and upstream failures return explicit errors, never placeholder text", async () => {
  await assert.rejects(
    generateChatResponse("hello", "en-IN", "NEUTRAL", { apiKey: "" }),
    BackendConfigurationError,
  );
  await assert.rejects(
    generateChatResponse("hello", "en-IN", "NEUTRAL", {
      apiKey: "test-key",
      maxRetries: 0,
      fetchImpl: async () => new Response("{}", { status: 400 }),
    }),
    (error: unknown) => error instanceof GeminiApiError && error.statusCode === 502,
  );
});
