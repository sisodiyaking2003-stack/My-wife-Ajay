import { randomUUID } from "node:crypto";
import { config } from "../config.js";

export type LanguageCode = "hi-IN" | "hi-Latn" | "en-IN";
export type EmotionType =
  | "HAPPINESS"
  | "AFFECTION"
  | "CONCERN"
  | "HUMOR"
  | "MILD_ANNOYANCE"
  | "ENCOURAGEMENT"
  | "NEUTRAL";

export interface MemoryItem {
  id: string;
  type: string;
  key: string;
  content: string;
  version: number;
  updatedAtMs: number;
  isPrivate?: boolean;
}

export interface AuditRecord {
  id: string;
  actor: string;
  action: string;
  resource: string;
  outcome: string;
  timestampMs: number;
}

export interface ApprovalRecord {
  id: string;
  actionType: string;
  target: string;
  description: string;
  status: "PENDING" | "APPROVED" | "REJECTED";
  createdAtMs: number;
}

const DEVANAGARI = /[\u0900-\u097F]/;
const HINGLISH_MARKERS = new Set(["mera", "meri", "karo", "kya", "kaise", "hai", "mujhe", "batao", "banao", "yaad", "vyapar", "ji"]);

export function detectLanguage(text: string): LanguageCode {
  if (DEVANAGARI.test(text)) return "hi-IN";
  const tokens = text.toLowerCase().split(/[^a-z]+/).filter(Boolean);
  return tokens.some((t) => HINGLISH_MARKERS.has(t)) ? "hi-Latn" : "en-IN";
}

export function detectEmotion(text: string): { emotion: EmotionType; confidence: number; politeDisagreement: boolean } {
  const lower = text.toLowerCase();
  const politeDisagreement = ["guaranteed profit", "skip stop loss", "all in", "बिना स्टॉप लॉस", "पक्का मुनाफा"].some((c) => lower.includes(c));
  const map: Record<Exclude<EmotionType, "NEUTRAL">, string[]> = {
    HAPPINESS: ["happy", "great", "profit", "success", "खुश", "बढ़िया", "मुनाफा", "khush"],
    AFFECTION: ["love", "family", "wife", "धन कवर", "प्यार", "शुक्रिया", "thanks", "dhanno"],
    CONCERN: ["worried", "loss", "problem", "stress", "चिंता", "परेशान", "नुकसान", "chinta"],
    HUMOR: ["joke", "funny", "haha", "lol", "मज़ाक", "हँसी"],
    MILD_ANNOYANCE: ["wrong", "again", "annoyed", "गलत", "नाराज़", "गुस्सा", "gussa"],
    ENCOURAGEMENT: ["goal", "dream", "build", "लक्ष्य", "सपना", "हिम्मत"],
  };
  for (const [emotion, cues] of Object.entries(map) as [Exclude<EmotionType, "NEUTRAL">, string[]][]) {
    if (cues.some((c) => lower.includes(c))) {
      return { emotion, confidence: 0.8, politeDisagreement };
    }
  }
  return { emotion: politeDisagreement ? "CONCERN" : "NEUTRAL", confidence: 0.6, politeDisagreement };
}

export function redactSecrets(input: string): string {
  return input
    .replace(/AIza[0-9A-Za-z_-]{20,}/g, "[REDACTED_SECRET]")
    .replace(/sk-[0-9A-Za-z]{20,}/g, "[REDACTED_SECRET]")
    .replace(/(api[_-]?key|secret|password|bearer)\s*[:=]\s*\S+/gi, "[REDACTED_SECRET]");
}

export function calculateRsi14(closes: number[]): number {
  if (closes.length < 2) return 50;
  const period = Math.min(14, closes.length - 1);
  let gains = 0;
  let losses = 0;
  for (let i = closes.length - period; i < closes.length; i++) {
    const diff = closes[i] - closes[i - 1];
    if (diff >= 0) gains += diff;
    else losses += Math.abs(diff);
  }
  const avgGain = gains / period;
  const avgLoss = losses / period;
  if (avgLoss === 0) return 100;
  return 100 - 100 / (1 + avgGain / avgLoss);
}

export class InMemoryBrainStore {
  readonly memories = new Map<string, MemoryItem>();
  readonly auditLogs: AuditRecord[] = [];
  readonly approvals = new Map<string, ApprovalRecord>();

  syncMemory(incoming: MemoryItem[]): { acceptedCount: number; conflicts: string[]; serverItems: MemoryItem[] } {
    let acceptedCount = 0;
    const conflicts: string[] = [];
    for (const item of incoming) {
      const existing = this.memories.get(item.key);
      if (existing && existing.version > item.version) {
        conflicts.push(item.key);
        continue;
      }
      if (existing && existing.version === item.version && existing.content !== item.content) {
        conflicts.push(item.key);
        continue;
      }
      this.memories.set(item.key, { ...item, version: Math.max(item.version, (existing?.version ?? 0) + 1) });
      acceptedCount++;
    }
    return { acceptedCount, conflicts, serverItems: Array.from(this.memories.values()).filter((m) => !m.isPrivate) };
  }

  logAudit(actor: string, action: string, resource: string, outcome: string): void {
    this.auditLogs.push({ id: randomUUID(), actor, action: redactSecrets(action), resource, outcome, timestampMs: Date.now() });
    if (this.auditLogs.length > 500) this.auditLogs.shift();
  }

  requestApproval(actionType: string, target: string, description: string): ApprovalRecord {
    const rec: ApprovalRecord = {
      id: randomUUID(),
      actionType,
      target,
      description,
      status: "PENDING",
      createdAtMs: Date.now(),
    };
    this.approvals.set(rec.id, rec);
    return rec;
  }

  resolveApproval(id: string, approve: boolean): ApprovalRecord | null {
    const rec = this.approvals.get(id);
    if (!rec) return null;
    rec.status = approve ? "APPROVED" : "REJECTED";
    return rec;
  }
}

export async function generateChatResponse(message: string, language: LanguageCode, emotion: EmotionType) {
  const start = Date.now();
  if (!config.geminiApiKey) {
    const ownerRef = language === "en-IN" ? "Ajay ji" : "अजय जी";
    const text =
      language === "en-IN"
        ? `[UNCONFIGURED GEMINI_API_KEY — Backend Placeholder] Namaste ${ownerRef}! Emotion=${emotion}. Set GEMINI_API_KEY in backend .env to enable live Gemini responses.`
        : `[GEMINI_API_KEY सेट नहीं है — Backend Placeholder] नमस्ते ${ownerRef}! भाव=${emotion}। लाइव Gemini उत्तर के लिए बैकएंड .env में GEMINI_API_KEY सेट करें।`;
    return {
      reply: text,
      modelUsed: "unconfigured-placeholder",
      isPlaceholder: true,
      latencyMs: Date.now() - start,
    };
  }
  // Server-side integration point: connect @google/genai SDK here using config.geminiApiKey.
  return {
    reply: `[ADAPTER READY] GEMINI_API_KEY detected in environment; bind @google/genai client for live inference on message length ${message.length}.`,
    modelUsed: "gemini-adapter-pending-sdk-bind",
    isPlaceholder: true,
    latencyMs: Date.now() - start,
  };
}
