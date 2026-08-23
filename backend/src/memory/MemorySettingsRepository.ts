import type { Pool } from "pg";
import { pool } from "../database/index.js";
import { DEFAULT_MEMORY_SCOPE } from "./MemoryModels.js";

export interface MemorySettingsStore {
  getEnabled(scope?: string): Promise<boolean>;
  setEnabled(enabled: boolean, scope?: string): Promise<boolean>;
}

export class MemorySettingsRepository implements MemorySettingsStore {
  constructor(private readonly database: Pick<Pool, "query"> = pool) {}

  async getEnabled(scope = DEFAULT_MEMORY_SCOPE): Promise<boolean> {
    const result = await this.database.query(
      "SELECT memory_suggestions_enabled FROM assistant_settings WHERE scope = $1",
      [scope],
    );
    return result.rowCount ? Boolean(result.rows[0].memory_suggestions_enabled) : false;
  }

  async setEnabled(enabled: boolean, scope = DEFAULT_MEMORY_SCOPE): Promise<boolean> {
    const result = await this.database.query(
      `INSERT INTO assistant_settings (scope, memory_suggestions_enabled, updated_at)
       VALUES ($1, $2, now())
       ON CONFLICT (scope) DO UPDATE SET memory_suggestions_enabled = EXCLUDED.memory_suggestions_enabled,
                                         updated_at = now()
       RETURNING memory_suggestions_enabled`,
      [scope, enabled],
    );
    return Boolean(result.rows[0].memory_suggestions_enabled);
  }
}
