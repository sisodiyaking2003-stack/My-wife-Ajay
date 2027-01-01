import express, { type NextFunction, type Request, type Response } from "express";
import cors from "cors";
import helmet from "helmet";
import { z } from "zod";
import { randomUUID } from "node:crypto";
import { pathToFileURL } from "node:url";
import { resolve } from "node:path";
import { Pool } from "pg";
import { config, validateConfig } from "./config.js";
import {
  type BrainStore,
  type ChatHistoryTurn,
  InMemoryBrainStore,
  calculateRsi14,
  detectEmotion,
  detectLanguage,
  generateChatResponse,
  generateChatStream,
  redactSecrets,
} from "./services/brainServices.js";
import { PostgresBrainStore } from "./services/PostgresBrainStore.js";

type Settings = typeof config;

const chatSchema = z.object({
  message: z.string().trim().min(1).max(8000),
  sessionId: z.string().trim().min(1).max(128).default("default"),
  language: z.enum(["hi-IN", "hi-Latn", "en-IN"]).optional(),
  modelTier: z.string().trim().max(64).default("GENERAL"),
  includeMemory: z.boolean().default(true),
  history: z
    .array(z.object({ role: z.enum(["user", "model"]), text: z.string().min(1).max(4000) }))
    .max(12)
    .default([]),
});

const syncSchema = z.object({
  deviceId: z.string().trim().min(1).max(128),
  lastSyncMs: z.number().finite().nonnegative(),
  items: z
    .array(
      z.object({
        id: z.string().trim().min(1).max(128),
        type: z.string().trim().min(1).max(64),
        key: z.string().trim().min(1).max(120),
        content: z.string().max(4000),
        version: z.number().int().positive(),
        updatedAtMs: z.number().finite().nonnegative(),
        isPrivate: z.boolean().optional(),
      }),
    )
    .max(500)
    .refine((items) => items.every((item) => item.isPrivate !== true), {
      message: "Private memories must remain on-device and cannot be synchronized.",
    }),
});

const agentSchema = z.object({
  objective: z.string().trim().min(1).max(2000),
  agents: z.array(z.string().trim().min(1).max(64)).max(12).default(["PLANNING", "QUALITY_ASSURANCE"]),
  params: z.record(z.string(), z.string()).default({}),
});

const toolSchema = z.object({
  toolId: z.string().trim().min(1).max(128),
  params: z.record(z.string(), z.string()).default({}),
  ownerApproved: z.boolean().default(false),
});

const approvalDecisionSchema = z.object({ approve: z.boolean() });

export function createApp(store: BrainStore, settings: Settings = config) {
  const app = express();
  const startedAt = Date.now();
  const rateBuckets = new Map<string, number[]>();

  app.disable("x-powered-by");
  app.use(helmet());
  app.use(cors({ origin: settings.corsOrigins.length > 0 ? settings.corsOrigins : false }));
  app.use(express.json({ limit: "256kb" }));

  app.use((req, res, next) => {
    const key = req.ip || "unknown";
    const now = Date.now();
    const timestamps = (rateBuckets.get(key) || []).filter((ts) => now - ts < 60_000);
    if (timestamps.length >= settings.rateLimitPerMinute) {
      res.status(429).json({ error: "RATE_LIMITED", message: "Too many requests per minute." });
      return;
    }
    timestamps.push(now);
    rateBuckets.set(key, timestamps);
    if (rateBuckets.size > 10_000) {
      for (const [bucketKey, bucket] of rateBuckets) {
        if (bucket.every((timestamp) => now - timestamp >= 60_000)) rateBuckets.delete(bucketKey);
      }
    }
    next();
  });

  const requireAuth = (req: Request, res: Response, next: NextFunction): void => {
    if (!settings.apiAuthToken) {
      if (settings.nodeEnv !== "production") {
        next();
        return;
      }
      res.status(503).json({ error: "AUTH_NOT_CONFIGURED", message: "Backend authentication is not configured." });
      return;
    }
    if (req.header("Authorization") !== `Bearer ${settings.apiAuthToken}`) {
      void Promise.resolve(store.logAudit(req.ip || "unknown", "AUTH_CHECK", req.path, "UNAUTHORIZED"))
        .then(() => res.status(401).json({ error: "UNAUTHORIZED", message: "Valid bearer token required." }))
        .catch(next);
      return;
    }
    next();
  };

  app.get("/dhanno/v1/health", (_req, res) => {
    res.json({
      status: "OK",
      version: settings.version,
      uptimeMs: Date.now() - startedAt,
      geminiConfigured: Boolean(settings.geminiApiKey),
      firestoreConfigured: Boolean(settings.firebaseProjectId && settings.firestoreDatabaseId),
      persistenceConfigured: Boolean(settings.databaseUrl),
      realMoneyTradingEnabled: false,
    });
  });

  app.post("/dhanno/v1/chat", requireAuth, async (req, res, next) => {
    try {
      const parsed = chatSchema.parse(req.body);
      const clean = redactSecrets(parsed.message);
      const language = parsed.language ?? detectLanguage(clean);
      const mood = detectEmotion(clean);
      const history: ChatHistoryTurn[] = parsed.history.map((turn) => ({
        role: turn.role,
        text: redactSecrets(turn.text),
      }));
      const generated = await generateChatResponse(clean, language, mood.emotion, history);
      const verificationNotes = [
        "Secret redaction applied.",
        mood.politeDisagreement ? "Risky phrase flagged for polite disagreement." : "No safety violations detected.",
        generated.isPlaceholder ? "Gemini is not configured; this is a labeled fallback." : "Response generated by the configured Gemini model.",
        "Real-money trading is disabled.",
      ];
      await store.logAudit(
        settings.ownerName,
        "CHAT",
        generated.modelUsed,
        generated.isPlaceholder ? "PLACEHOLDER" : "SUCCESS",
      );
      res.json({
        reply: generated.reply,
        language,
        emotion: mood.emotion,
        modelUsed: generated.modelUsed,
        isPlaceholder: generated.isPlaceholder,
        verificationNotes,
        latencyMs: generated.latencyMs,
      });
    } catch (error) {
      next(error);
    }
  });

  app.post("/dhanno/v1/chat/stream", requireAuth, async (req, res, next) => {
    try {
      const parsed = chatSchema.parse(req.body);
      const clean = redactSecrets(parsed.message);
      const language = parsed.language ?? detectLanguage(clean);
      const mood = detectEmotion(clean);
      const history: ChatHistoryTurn[] = parsed.history.map((turn) => ({
        role: turn.role,
        text: redactSecrets(turn.text),
      }));
      res.setHeader("Content-Type", "text/event-stream; charset=utf-8");
      res.setHeader("Cache-Control", "no-cache, no-transform");
      res.setHeader("Connection", "keep-alive");
      try {
        for await (const chunk of generateChatStream(clean, language, mood.emotion, history)) {
          if (res.destroyed) return;
          res.write(`data: ${JSON.stringify(chunk)}\n\n`);
        }
        await store.logAudit(settings.ownerName, "CHAT_STREAM", "gemini", "COMPLETED");
        res.write("data: [DONE]\n\n");
      } catch (error) {
        await Promise.resolve(
          store.logAudit("system", "CHAT_STREAM", "gemini", error instanceof Error ? error.name : "UNKNOWN"),
        ).catch((loggingError: unknown) =>
          console.error("Could not persist stream audit record:", loggingError instanceof Error ? loggingError.name : "UNKNOWN"),
        );
        res.write(`event: error\ndata: ${JSON.stringify({ error: "UPSTREAM_ERROR" })}\n\n`);
      }
      res.end();
    } catch (error) {
      next(error);
    }
  });

  app.post("/dhanno/v1/memory/sync", requireAuth, async (req, res, next) => {
    try {
      const parsed = syncSchema.parse(req.body);
      const result = await store.syncMemory(parsed.items);
      await store.logAudit(parsed.deviceId, "MEMORY_SYNC", "memory_store", `ACCEPTED_${result.acceptedCount}`);
      res.json({ ...result, serverTimeMs: Date.now() });
    } catch (error) {
      next(error);
    }
  });

  app.post("/dhanno/v1/agents/run", requireAuth, async (req, res, next) => {
    try {
      const parsed = agentSchema.parse(req.body);
      const planId = randomUUID();
      const missingResources: string[] = [];
      if (!settings.geminiApiKey) missingResources.push("GEMINI_API_KEY (backend environment)");
      if (!settings.searchApiKey && parsed.agents.includes("RESEARCH")) {
        missingResources.push("SEARCH_API_KEY (backend environment)");
      }
      await store.logAudit(settings.ownerName, "AGENT_PLAN", parsed.agents.join(","), "PLANNED_NOT_EXECUTED");
      res.status(202).json({
        planId,
        status: "PLANNED_NOT_EXECUTED",
        summary: `Local plan prepared for ${parsed.agents.length} agent(s); no agent task was executed.`,
        missingResources,
      });
    } catch (error) {
      next(error);
    }
  });

  app.post("/dhanno/v1/tools/invoke", requireAuth, async (req, res, next) => {
    try {
      const parsed = toolSchema.parse(req.body);
      if (parsed.toolId === "trading.live_order") {
        await store.logAudit(settings.ownerName, "TOOL_INVOKE", parsed.toolId, "SAFETY_LOCKED");
        res.status(403).json({
          toolId: parsed.toolId,
          success: false,
          output: "Real-money trading is disabled by server policy.",
          requiresApproval: true,
        });
        return;
      }
      if (parsed.toolId === "android.sensitive_action" && !parsed.ownerApproved) {
        const approval = await store.requestApproval(
          "TOOL_EXECUTION",
          parsed.toolId,
          JSON.stringify(parsed.params),
        );
        res.status(202).json({
          toolId: parsed.toolId,
          success: false,
          output: "Owner approval required; the action has not been executed.",
          requiresApproval: true,
          approvalRequestId: approval.id,
        });
        return;
      }
      if (parsed.toolId === "trading.rsi") {
        const rawCloses = parsed.params.closes || "100,101,102,101,103,104";
        const closes = rawCloses.split(",").map(Number);
        if (closes.length > 10_000 || closes.some((value) => !Number.isFinite(value))) {
          res.status(400).json({ error: "INVALID_INPUT", message: "closes must be a finite comma-separated number list." });
          return;
        }
        res.json({
          toolId: parsed.toolId,
          success: true,
          output: `RSI-14=${calculateRsi14(closes).toFixed(2)}`,
        });
        return;
      }
      if (parsed.toolId === "android.sensitive_action") {
        res.status(501).json({
          error: "NOT_IMPLEMENTED",
          message: "This action has no registered device execution handler.",
        });
        return;
      }
      res.status(404).json({ error: "UNKNOWN_TOOL", message: "No handler is registered for this tool." });
    } catch (error) {
      next(error);
    }
  });

  app.post("/dhanno/v1/approvals/:id/decision", requireAuth, async (req, res, next) => {
    try {
      const { approve } = approvalDecisionSchema.parse(req.body);
      const resolved = await store.resolveApproval(String(req.params.id), approve);
      if (!resolved) {
        res.status(404).json({ error: "NOT_FOUND", message: "Pending approval request not found." });
        return;
      }
      await store.logAudit(settings.ownerName, "APPROVAL_DECISION", resolved.id, resolved.status);
      res.json({ id: resolved.id, status: resolved.status });
    } catch (error) {
      next(error);
    }
  });

  app.get("/dhanno/v1/audit-logs", requireAuth, async (_req, res, next) => {
    try {
      res.json({ logs: await store.getRecentAuditLogs(100) });
    } catch (error) {
      next(error);
    }
  });

  app.use((error: unknown, _req: Request, res: Response, _next: NextFunction) => {
    if (error instanceof z.ZodError) {
      res.status(400).json({ error: "INVALID_INPUT", details: error.flatten() });
      return;
    }
    const httpStatus =
      typeof error === "object" && error !== null && "status" in error && typeof error.status === "number"
        ? error.status
        : 500;
    const status = httpStatus >= 400 && httpStatus < 600 ? httpStatus : 500;
    void Promise.resolve(
      store.logAudit("system", "REQUEST_ERROR", "server", error instanceof Error ? error.name : "UNKNOWN"),
    )
      .catch((loggingError: unknown) =>
        console.error("Could not persist error audit record:", loggingError instanceof Error ? loggingError.name : "UNKNOWN"),
      );
    res.status(status === 500 ? 502 : status).json({
      error: status === 500 ? "UPSTREAM_ERROR" : "REQUEST_ERROR",
      message: status === 413 ? "Request body is too large." : "The request could not be completed.",
    });
  });

  return app;
}

async function startServer(): Promise<void> {
  const configurationErrors = validateConfig(config);
  if (configurationErrors.length > 0) {
    throw new Error(`Invalid backend configuration: ${configurationErrors.join(" ")}`);
  }

  let store: BrainStore;
  if (config.databaseUrl) {
    const postgresStore = new PostgresBrainStore(
      new Pool({ connectionString: config.databaseUrl, connectionTimeoutMillis: 10_000 }),
    );
    try {
      await postgresStore.initialize();
    } catch (error) {
      await postgresStore.close().catch((closeError: unknown) =>
        console.error("Could not close the failed PostgreSQL pool:", closeError instanceof Error ? closeError.name : "UNKNOWN"),
      );
      throw error;
    }
    store = postgresStore;
  } else if (config.nodeEnv === "production") {
    throw new Error("DATABASE_URL is required in production; refusing to use in-memory storage.");
  } else {
    store = new InMemoryBrainStore();
  }

  const app = createApp(store);
  const server = app.listen(config.port, () => {
    console.log(`DHANNO AI Master Brain v${config.version} listening on :${config.port}`);
  });
  const shutdown = async () => {
    server.close();
    if (store instanceof PostgresBrainStore) await store.close();
  };
  process.once("SIGINT", () => void shutdown());
  process.once("SIGTERM", () => void shutdown());
}

if (process.argv[1] && import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  void startServer().catch((error: unknown) => {
    console.error("Backend startup failed:", error instanceof Error ? error.message : "UNKNOWN");
    process.exitCode = 1;
  });
}
