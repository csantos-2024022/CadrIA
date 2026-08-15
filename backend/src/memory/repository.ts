import { pool } from "../database/index.js";

export interface MemoryEntry {
  id: number;
  content: string;
  createdAt: string;
}

/** Guarda un nuevo recuerdo explícito. */
export async function rememberFact(content: string): Promise<MemoryEntry> {
  const result = await pool.query(
    "INSERT INTO memory_entries (content) VALUES ($1) RETURNING id, content, created_at",
    [content]
  );
  const row = result.rows[0];
  return { id: row.id, content: row.content, createdAt: row.created_at };
}

/** Lista los recuerdos activos (no borrados), más recientes primero. */
export async function listMemories(): Promise<MemoryEntry[]> {
  const result = await pool.query(
    "SELECT id, content, created_at FROM memory_entries WHERE deleted_at IS NULL ORDER BY created_at DESC"
  );
  return result.rows.map((r) => ({
    id: r.id,
    content: r.content,
    createdAt: r.created_at,
  }));
}

/**
 * Borrado suave: marca deleted_at en vez de eliminar la fila.
 * Devuelve true si de verdad encontró y borró un recuerdo activo.
 */
export async function forgetMemory(id: number): Promise<boolean> {
  const result = await pool.query(
    "UPDATE memory_entries SET deleted_at = now() WHERE id = $1 AND deleted_at IS NULL",
    [id]
  );
  return (result.rowCount ?? 0) > 0;
}