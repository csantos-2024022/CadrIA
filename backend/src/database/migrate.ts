import "dotenv/config";
import { readdir, readFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { pool } from "./index.js";

export async function runMigrations(): Promise<void> {
  const client = await pool.connect();
  try {
    await client.query(`CREATE TABLE IF NOT EXISTS schema_migrations (
      name TEXT PRIMARY KEY, applied_at TIMESTAMPTZ NOT NULL DEFAULT now()
    )`);
    const compiledDirectory = path.join(path.dirname(fileURLToPath(import.meta.url)), "migrations");
    const sourceDirectory = path.resolve(process.cwd(), "src/database/migrations");
    const directory = await readdir(compiledDirectory).then(() => compiledDirectory).catch(() => sourceDirectory);
    const files = (await readdir(directory)).filter((name) => name.endsWith(".sql")).sort();
    for (const name of files) {
      const applied = await client.query("SELECT 1 FROM schema_migrations WHERE name = $1", [name]);
      if (applied.rowCount) continue;
      const sql = await readFile(path.join(directory, name), "utf8");
      await client.query("BEGIN");
      try {
        await client.query(sql);
        await client.query("INSERT INTO schema_migrations (name) VALUES ($1)", [name]);
        await client.query("COMMIT");
      } catch (error) {
        await client.query("ROLLBACK");
        throw error;
      }
    }
  } finally {
    client.release();
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  runMigrations().then(() => pool.end()).catch(async (error) => {
    console.error("No se pudieron aplicar las migraciones:", error instanceof Error ? error.message : "error desconocido");
    await pool.end();
    process.exitCode = 1;
  });
}
