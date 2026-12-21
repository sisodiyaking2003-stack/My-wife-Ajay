import assert from "node:assert/strict";
import test from "node:test";
import {
  InMemoryBrainStore,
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
