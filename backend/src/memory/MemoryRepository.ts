import type { Pool } from "pg";
import { pool } from "../database/index.js";
import type { MemoryDraft, MemoryRecord } from "./MemoryModels.js";

export interface MemoryRepository {
  upsert(scope: string, memory: MemoryDraft): Promise<{ record: MemoryRecord; created: boolean }>;
  list(scope: string, limit?: number): Promise<MemoryRecord[]>;
  softDelete(scope: string, id: number): Promise<boolean>;
  updateValue(scope: string, id: number, value: string): Promise<MemoryRecord | null>;
  softDeleteAll(scope: string): Promise<number>;
}

export class PostgresMemoryRepository implements MemoryRepository {
  constructor(private readonly database: Pick<Pool, "query"> = pool) {}

  async upsert(scope: string, memory: MemoryDraft): Promise<{ record: MemoryRecord; created: boolean }> {
    const result = await this.database.query(
      `INSERT INTO memory_entries (scope, key, normalized_key, value, category)
       VALUES ($1, $2, $3, $4, $5)
       ON CONFLICT (scope, normalized_key) WHERE deleted_at IS NULL
       DO UPDATE SET key = EXCLUDED.key, value = EXCLUDED.value,
                     category = EXCLUDED.category, updated_at = now()
       RETURNING id, scope, key, normalized_key, value, category, created_at, updated_at,
                 (xmax = 0) AS created`,
      [scope, memory.key, memory.normalizedKey, memory.value, memory.category],
    );
    return { record: mapRow(result.rows[0]), created: Boolean(result.rows[0].created) };
  }

  async list(scope: string, limit = 200): Promise<MemoryRecord[]> {
    const result = await this.database.query(
      `SELECT id, scope, key, normalized_key, value, category, created_at, updated_at
       FROM memory_entries
       WHERE scope = $1 AND deleted_at IS NULL
       ORDER BY updated_at DESC
       LIMIT $2`,
      [scope, Math.max(1, Math.min(limit, 200))],
    );
    return result.rows.map(mapRow);
  }

  async softDelete(scope: string, id: number): Promise<boolean> {
    const result = await this.database.query(
      `UPDATE memory_entries SET deleted_at = now(), updated_at = now()
       WHERE scope = $1 AND id = $2 AND deleted_at IS NULL`,
      [scope, id],
    );
    return (result.rowCount ?? 0) === 1;
  }

  async updateValue(scope: string, id: number, value: string): Promise<MemoryRecord | null> {
    const result = await this.database.query(
      `UPDATE memory_entries SET value = $3, updated_at = now()
       WHERE scope = $1 AND id = $2 AND deleted_at IS NULL
       RETURNING id, scope, key, normalized_key, value, category, created_at, updated_at`,
      [scope, id, value],
    );
    return result.rowCount ? mapRow(result.rows[0]) : null;
  }

  async softDeleteAll(scope: string): Promise<number> {
    const result = await this.database.query(
      `UPDATE memory_entries SET deleted_at = now(), updated_at = now()
       WHERE scope = $1 AND deleted_at IS NULL`,
      [scope],
    );
    return result.rowCount ?? 0;
  }
}

function mapRow(row: Record<string, unknown>): MemoryRecord {
  return {
    id: Number(row.id), scope: String(row.scope), key: String(row.key),
    normalizedKey: String(row.normalized_key), value: String(row.value),
    category: row.category as MemoryRecord["category"],
    createdAt: new Date(row.created_at as string | Date).toISOString(),
    updatedAt: new Date(row.updated_at as string | Date).toISOString(),
  };
}
