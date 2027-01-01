import { randomUUID } from "node:crypto";
import type { Pool } from "pg";
import type {
  ApprovalRecord,
  AuditRecord,
  BrainStore,
  MemoryItem,
  SyncMemoryResult,
} from "./brainServices.js";
import { redactSecrets } from "./brainServices.js";

interface PersistedBrainState {
  memories: MemoryItem[];
  auditLogs: AuditRecord[];
  approvals: ApprovalRecord[];
}

const EMPTY_STATE: PersistedBrainState = {
  memories: [],
  auditLogs: [],
  approvals: [],
};

export class PostgresBrainStore implements BrainStore {
  constructor(private readonly pool: Pool) {}

  async initialize(): Promise<void> {
    await this.pool.query(`
      CREATE TABLE IF NOT EXISTS dhanno_brain_state (
        singleton BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
        payload JSONB NOT NULL,
        updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
      )
    `);
    await this.pool.query(
      "INSERT INTO dhanno_brain_state (singleton, payload) VALUES (TRUE, $1::jsonb) ON CONFLICT (singleton) DO NOTHING",
      [JSON.stringify(EMPTY_STATE)],
    );
  }

  async close(): Promise<void> {
    await this.pool.end();
  }

  async ping(): Promise<void> {
    await this.pool.query("SELECT 1");
  }

  async syncMemory(incoming: MemoryItem[]): Promise<SyncMemoryResult> {
    return this.update((state) => {
      let acceptedCount = 0;
      const conflicts: string[] = [];
      for (const item of incoming) {
        if (item.isPrivate) continue;
        const index = state.memories.findIndex((memory) => memory.key === item.key);
        const existing = index === -1 ? undefined : state.memories[index];
        if (
          existing &&
          (existing.version > item.version ||
            (existing.version === item.version && existing.content !== item.content))
        ) {
          conflicts.push(item.key);
          continue;
        }
        const stored = {
          ...item,
          version: Math.max(item.version, (existing?.version ?? 0) + 1),
          isPrivate: false,
        };
        if (index === -1) state.memories.push(stored);
        else state.memories[index] = stored;
        acceptedCount++;
      }
      return {
        acceptedCount,
        conflicts,
        serverItems: state.memories.filter((memory) => !memory.isPrivate),
      };
    });
  }

  async logAudit(actor: string, action: string, resource: string, outcome: string): Promise<void> {
    await this.update((state) => {
      state.auditLogs.push({
        id: randomUUID(),
        actor: redactSecrets(actor),
        action: redactSecrets(action),
        resource: redactSecrets(resource),
        outcome: redactSecrets(outcome),
        timestampMs: Date.now(),
      });
      if (state.auditLogs.length > 500) state.auditLogs.splice(0, state.auditLogs.length - 500);
    });
  }

  async requestApproval(actionType: string, target: string, description: string): Promise<ApprovalRecord> {
    return this.update((state) => {
      const approval: ApprovalRecord = {
        id: randomUUID(),
        actionType: redactSecrets(actionType),
        target: redactSecrets(target),
        description: redactSecrets(description),
        status: "PENDING",
        createdAtMs: Date.now(),
      };
      state.approvals.push(approval);
      return approval;
    });
  }

  async resolveApproval(id: string, approve: boolean): Promise<ApprovalRecord | null> {
    return this.update((state) => {
      const approval = state.approvals.find((record) => record.id === id);
      if (!approval || approval.status !== "PENDING") return null;
      approval.status = approve ? "APPROVED" : "REJECTED";
      return approval;
    });
  }

  async getRecentAuditLogs(limit: number): Promise<AuditRecord[]> {
    return this.update((state) => state.auditLogs.slice(-limit));
  }

  private async update<T>(operation: (state: PersistedBrainState) => T): Promise<T> {
    const client = await this.pool.connect();
    try {
      await client.query("BEGIN");
      await client.query(
        "INSERT INTO dhanno_brain_state (singleton, payload) VALUES (TRUE, $1::jsonb) ON CONFLICT (singleton) DO NOTHING",
        [JSON.stringify(EMPTY_STATE)],
      );
      const result = await client.query<{ payload: PersistedBrainState }>(
        "SELECT payload FROM dhanno_brain_state WHERE singleton = TRUE FOR UPDATE",
      );
      const state = result.rows[0]?.payload ?? structuredClone(EMPTY_STATE);
      const value = operation(state);
      await client.query(
        "UPDATE dhanno_brain_state SET payload = $1::jsonb, updated_at = now() WHERE singleton = TRUE",
        [JSON.stringify(state)],
      );
      await client.query("COMMIT");
      return value;
    } catch (error) {
      await client.query("ROLLBACK").catch((rollbackError: unknown) =>
        console.error(
          "Could not roll back PostgreSQL state transaction:",
          rollbackError instanceof Error ? rollbackError.name : "UNKNOWN",
        ),
      );
      throw error;
    } finally {
      client.release();
    }
  }
}
