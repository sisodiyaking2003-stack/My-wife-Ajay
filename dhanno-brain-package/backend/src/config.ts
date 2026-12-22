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
  searchApiKey: process.env.SEARCH_API_KEY || "",
  // Safety lock: real-money trading stays disabled unless explicitly opted in AND broker creds provided.
  realMoneyTradingEnabled:
    process.env.REAL_MONEY_TRADING_ENABLED === "true" &&
    Boolean(process.env.BROKER_API_KEY) &&
    Boolean(process.env.BROKER_API_SECRET),
  version: "2.0.0",
  apiContractVersion: "v1",
} as const;

export function validateProductionConfig(environment: {
  nodeEnv: string;
  apiAuthToken: string;
}): void {
  if (
    environment.nodeEnv === "production" &&
    (environment.apiAuthToken.trim().length < 32 || environment.apiAuthToken !== environment.apiAuthToken.trim())
  ) {
    throw new Error("Production startup requires an API_AUTH_TOKEN of at least 32 characters.");
  }
}
