import dotenv from "dotenv";

dotenv.config();

export const config = {
  port: Number(process.env.PORT || 8080),
  nodeEnv: process.env.NODE_ENV || "development",
  ownerName: process.env.OWNER_NAME || "Ajay Sisodiya",
  aiName: process.env.AI_NAME || "DHANNO AI",
  wifeNameHindi: "धन कवर",
  primaryLanguage: process.env.PRIMARY_LANGUAGE || "hi-IN",
  secondaryLanguage: process.env.SECONDARY_LANGUAGE || "en-IN",
  rateLimitPerMinute: Number(process.env.RATE_LIMIT_PER_MINUTE || 60),
  apiAuthToken: process.env.API_AUTH_TOKEN || "",
  corsOrigins: (process.env.CORS_ALLOWED_ORIGINS || "").split(",").map((s) => s.trim()).filter(Boolean),
  databaseUrl: process.env.DATABASE_URL || "",
  firebaseProjectId: process.env.FIREBASE_PROJECT_ID || "",
  firestoreDatabaseId: process.env.FIRESTORE_DATABASE_ID || "",
  geminiApiKey: process.env.GEMINI_API_KEY || "",
  geminiModel: process.env.GEMINI_MODEL || "gemini-2.5-flash",
  geminiTimeoutMs: Number(process.env.GEMINI_TIMEOUT_MS || 30_000),
  searchApiKey: process.env.SEARCH_API_KEY || "",
  realMoneyTradingEnabled: false,
  version: "2.0.0",
  apiContractVersion: "v1",
} as const;

export function validateConfig(settings: typeof config): string[] {
  const errors: string[] = [];
  if (!Number.isInteger(settings.port) || settings.port < 1 || settings.port > 65535) {
    errors.push("PORT must be an integer between 1 and 65535.");
  }
  if (!Number.isInteger(settings.rateLimitPerMinute) || settings.rateLimitPerMinute < 1) {
    errors.push("RATE_LIMIT_PER_MINUTE must be a positive integer.");
  }
  if (!Number.isInteger(settings.geminiTimeoutMs) || settings.geminiTimeoutMs < 1000) {
    errors.push("GEMINI_TIMEOUT_MS must be an integer of at least 1000.");
  }
  if (settings.nodeEnv === "production") {
    if (settings.apiAuthToken.length < 32) {
      errors.push("API_AUTH_TOKEN must contain at least 32 characters in production.");
    }
    if (!settings.databaseUrl) {
      errors.push("DATABASE_URL is required in production.");
    }
  }
  return errors;
}
