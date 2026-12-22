import express, { Request, Response, NextFunction } from "express";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";
import cors from "cors";
import helmet from "helmet";
import { z } from "zod";
import { randomUUID } from "node:crypto";
import { config, validateProductionConfig } from "./config.js";
import { checkBearerToken } from "./security.js";
import {
  BackendConfigurationError,
  GeminiApiError,
  InMemoryBrainStore,
  calculateRsi14,
  detectEmotion,
  detectLanguage,
  generateChatResponse,
  redactSecrets,
} from "./services/brainServices.js";

const app = express();
const store = new InMemoryBrainStore();
const startedAt = Date.now();
const rateBuckets = new Map<string, number[]>();

app.use(helmet());
app.use(cors({ origin: config.corsOrigins.length > 0 ? config.corsOrigins : false }));
app.use(express.json({ limit: "2mb" }));

// Rate-limiting middleware
function rateLimiter(req: Request, res: Response, next: NextFunction): void {
  const key = req.ip || "unknown";
  const now = Date.now();
  const timestamps = (rateBuckets.get(key) || []).filter((ts) => now - ts < 60_000);
  if (timestamps.length >= config.rateLimitPerMinute) {
    res.status(429).json({ error: "RATE_LIMITED", message: "Too many requests per minute." });
    return;
  }
  timestamps.push(now);
  rateBuckets.set(key, timestamps);
  next();
}

// Bearer auth middleware (enforced whenever API_AUTH_TOKEN is configured)
function requireAuth(req: Request, res: Response, next: NextFunction): void {
  const tokenCheck = checkBearerToken(req.header("Authorization"), config.apiAuthToken);
  if (tokenCheck === "not_configured") {
    res.status(503).json({
      error: "AUTH_NOT_CONFIGURED",
      message: "Backend authentication is not configured.",
    });
    return;
  }
  if (tokenCheck !== "valid") {
    store.logAudit(req.ip || "unknown", "AUTH_CHECK", req.path, "UNAUTHORIZED");
    res.status(401).json({ error: "UNAUTHORIZED", message: "Valid bearer token required." });
    return;
  }
  next();
}

app.use(rateLimiter);

// ── Health & Diagnostics ──────────────────────────────────────────────────────
app.get("/dhanno/v1/health", (_req, res) => {
  res.json({
    status: "OK",
    version: config.version,
    uptimeMs: Date.now() - startedAt,
    geminiConfigured: Boolean(config.geminiApiKey),
    firestoreConfigured: Boolean(config.firebaseProjectId && config.firestoreDatabaseId),
    realMoneyTradingEnabled: config.realMoneyTradingEnabled,
  });
});

// ── Chat Endpoint ─────────────────────────────────────────────────────────────
const chatSchema = z.object({
  message: z.string().min(1).max(8000),
  sessionId: z.string().default("default"),
  language: z.enum(["hi-IN", "hi-Latn", "en-IN"]).optional(),
  modelTier: z.string().default("GENERAL"),
  includeMemory: z.boolean().default(true),
});

app.post("/dhanno/v1/chat", requireAuth, async (req, res, next) => {
  try {
    const parsed = chatSchema.parse(req.body);
    const clean = redactSecrets(parsed.message);
    const language = parsed.language ?? detectLanguage(clean);
    const mood = detectEmotion(clean);
    const generated = await generateChatResponse(clean, language, mood.emotion);
    const verificationNotes = [
      "Secret redaction applied.",
      mood.politeDisagreement ? "Risky phrase flagged for polite disagreement." : "No safety violations detected.",
      config.realMoneyTradingEnabled ? "LIVE trading enabled by env." : "Real-money trading safety lock active.",
    ];
    store.logAudit(config.ownerName, "CHAT", generated.modelUsed, generated.isPlaceholder ? "PLACEHOLDER" : "SUCCESS");
    res.json({
      reply: generated.reply,
      language,
      emotion: mood.emotion,
      modelUsed: generated.modelUsed,
      isPlaceholder: generated.isPlaceholder,
      usage: generated.usage,
      verificationNotes,
      latencyMs: generated.latencyMs,
    });
  } catch (err) {
    next(err);
  }
});

// ── SSE Streaming Endpoint ────────────────────────────────────────────────────
app.post("/dhanno/v1/chat/stream", requireAuth, async (req, res, next) => {
  try {
    const parsed = chatSchema.parse(req.body);
    const clean = redactSecrets(parsed.message);
    const language = parsed.language ?? detectLanguage(clean);
    const mood = detectEmotion(clean);
    const generated = await generateChatResponse(clean, language, mood.emotion);

    res.setHeader("Content-Type", "text/event-stream");
    res.setHeader("Cache-Control", "no-cache");
    res.setHeader("Connection", "keep-alive");

    const chunks = generated.reply.match(/.{1,48}/gs) || [generated.reply];
    for (const chunk of chunks) {
      res.write(`data: ${JSON.stringify({ delta: chunk, isPlaceholder: generated.isPlaceholder })}\n\n`);
    }
    res.write("data: [DONE]\n\n");
    res.end();
  } catch (err) {
    next(err);
  }
});

// ── Memory Sync Endpoint ──────────────────────────────────────────────────────
const syncSchema = z.object({
  deviceId: z.string().min(1),
  lastSyncMs: z.number().nonnegative(),
  items: z.array(
    z.object({
      id: z.string().min(1),
      type: z.string().min(1),
      key: z.string().min(1),
      content: z.string(),
      version: z.number().int().positive(),
      updatedAtMs: z.number().nonnegative(),
      isPrivate: z.boolean().optional(),
    })
  ),
});

app.post("/dhanno/v1/memory/sync", requireAuth, (req, res, next) => {
  try {
    const parsed = syncSchema.parse(req.body);
    const result = store.syncMemory(parsed.items);
    store.logAudit(parsed.deviceId, "MEMORY_SYNC", "memory_store", `ACCEPTED_${result.acceptedCount}`);
    res.json({ ...result, serverTimeMs: Date.now() });
  } catch (err) {
    next(err);
  }
});

// ── Multi-Agent Execution Endpoint ────────────────────────────────────────────
const agentSchema = z.object({
  objective: z.string().min(1),
  agents: z.array(z.string()).default(["PLANNING", "QUALITY_ASSURANCE"]),
  params: z.record(z.string()).default({}),
});

app.post("/dhanno/v1/agents/run", requireAuth, (req, res, next) => {
  try {
    const parsed = agentSchema.parse(req.body);
    const planId = randomUUID();
    const missingResources: string[] = [];
    if (!config.geminiApiKey) missingResources.push("GEMINI_API_KEY (Backend .env)");
    if (!config.searchApiKey && parsed.agents.includes("RESEARCH")) missingResources.push("SEARCH_API_KEY (Backend .env)");
    store.logAudit(config.ownerName, "AGENT_RUN", parsed.agents.join(","), "PLANNED");
    res.json({
      planId,
      status: "COMPLETED_LOCAL_PLAN",
      summary: `Plan created for '${parsed.objective}' across ${parsed.agents.length} agent(s).`,
      missingResources,
    });
  } catch (err) {
    next(err);
  }
});

// ── Tool Invocation & Approval Gate ───────────────────────────────────────────
const toolSchema = z.object({
  toolId: z.string().min(1),
  params: z.record(z.string()).default({}),
  ownerApproved: z.boolean().default(false),
});

const approvalDecisionSchema = z.object({ approve: z.boolean() }).strict();

app.post("/dhanno/v1/tools/invoke", requireAuth, (req, res, next) => {
  try {
    const parsed = toolSchema.parse(req.body);
    if (parsed.toolId === "trading.live_order" && !config.realMoneyTradingEnabled) {
      store.logAudit(config.ownerName, "TOOL_INVOKE", parsed.toolId, "SAFETY_LOCKED");
      res.status(403).json({
        toolId: parsed.toolId,
        success: false,
        output: "Real-money trading is hard-locked disabled by server policy.",
        requiresApproval: true,
      });
      return;
    }
    if (parsed.toolId === "android.sensitive_action" && !parsed.ownerApproved) {
      const approval = store.requestApproval("TOOL_EXECUTION", parsed.toolId, JSON.stringify(parsed.params));
      res.json({
        toolId: parsed.toolId,
        success: false,
        output: "Owner approval required.",
        requiresApproval: true,
        approvalRequestId: approval.id,
      });
      return;
    }
    if (parsed.toolId === "trading.rsi") {
      const closes = (parsed.params.closes || "100,101,102,101,103,104").split(",").map(Number).filter(Number.isFinite);
      res.json({ toolId: parsed.toolId, success: true, output: `RSI-14=${calculateRsi14(closes).toFixed(2)}` });
      return;
    }
    res.json({ toolId: parsed.toolId, success: true, output: `Tool ${parsed.toolId} handled.` });
  } catch (err) {
    next(err);
  }
});

app.post("/dhanno/v1/approvals/:id/decision", requireAuth, (req, res) => {
  const parsed = approvalDecisionSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: "INVALID_INPUT", details: parsed.error.flatten() });
    return;
  }
  const resolved = store.resolveApproval(String(req.params.id), parsed.data.approve);
  if (!resolved) {
    res.status(404).json({ error: "NOT_FOUND", message: "Approval request not found." });
    return;
  }
  store.logAudit(config.ownerName, "APPROVAL_DECISION", resolved.id, resolved.status);
  res.json({ id: resolved.id, status: resolved.status });
});

// ── Audit Logs (Owner Read-Only) ──────────────────────────────────────────────
app.get("/dhanno/v1/audit-logs", requireAuth, (_req, res) => {
  res.json({ logs: store.auditLogs.slice(-100) });
});

// ── Centralized Error Handler ─────────────────────────────────────────────────
app.use((err: unknown, _req: Request, res: Response, _next: NextFunction) => {
  if (err instanceof z.ZodError) {
    res.status(400).json({ error: "INVALID_INPUT", details: err.flatten() });
    return;
  }
  if (err instanceof BackendConfigurationError || err instanceof GeminiApiError) {
    res.status(err.statusCode).json({ error: err.code, message: err.message });
    return;
  }
  const message = err instanceof Error ? err.message : "Internal server error";
  store.logAudit("system", "ERROR", "server", message);
  res.status(500).json({ error: "INTERNAL_ERROR", message: "An unexpected error occurred." });
});

if (process.argv[1] && pathToFileURL(resolve(process.argv[1])).href === import.meta.url) {
  validateProductionConfig(config);
  app.listen(config.port, () => {
    console.log(`DHANNO AI Master Brain v${config.version} listening on :${config.port}`);
  });
}

export { app };
