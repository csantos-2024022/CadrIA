import { Pool } from "pg";

const databaseUrl = process.env.DATABASE_URL;

// Nota: NO lanzamos un error aquí si falta DATABASE_URL. Este módulo se
// importa incluso en los tests (a través de las Tools de memoria), y los
// tests no cargan el .env. En producción, server.ts ya avisa si Postgres
// no responde al arrancar (ver checkDatabaseConnection más abajo).
export const pool = new Pool({
  connectionString: databaseUrl,
});

// Sin este listener, un error de conexión inesperado (ej. Postgres se cae)
// puede tumbar todo el proceso de Node. Lo registramos como error, no como crash.
pool.on("error", (err) => {
  console.error("Error inesperado en el pool de PostgreSQL:", err.message);
});

/**
 * Verifica que la base de datos responda. Se usa en /health y al arrancar,
 * para saber de inmediato si el problema es la app o la conexión a Postgres.
 */
export async function checkDatabaseConnection(): Promise<boolean> {
  if (!databaseUrl) return false;
  try {
    await pool.query("SELECT 1");
    return true;
  } catch {
    return false;
  }
}