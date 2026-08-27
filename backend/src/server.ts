import "dotenv/config";
import { buildApp } from "./app.js";
import { createProvider } from "./ai/router/createProvider.js";
import { checkDatabaseConnection } from "./database/index.js";
import { runMigrations } from "./database/migrate.js";

const PORT = Number(process.env.PORT ?? 3000);

async function main() {
  try {
    await runMigrations();
  } catch (error) {
    if (process.env.NODE_ENV === "production") throw error;
    console.warn("No se pudieron aplicar las migraciones de PostgreSQL.");
  }
  // El proveedor activo se elige por AI_PROVIDER en .env (gemini | anthropic).
  // Cambiarlo no requiere tocar el agente, las rutas ni las tools.
  const provider = createProvider();
  const app = await buildApp(provider, {
    logger: true,
    checkDatabase: checkDatabaseConnection,
  });

  // Verificamos la conexión a Postgres al arrancar, para saber de inmediato
  // si el problema es la app o la base de datos, en vez de descubrirlo
  // en la primera petición que la necesite.
  const dbOk = await checkDatabaseConnection();
  if (!dbOk) {
    if (process.env.NODE_ENV === "production") throw new Error("DATABASE_UNAVAILABLE");
    app.log.warn(
      "No se pudo conectar a PostgreSQL. ¿Corriste 'docker compose up -d'?"
    );
  }

  try {
    await app.listen({ port: PORT, host: "0.0.0.0" });
    app.log.info(`CadrIA backend escuchando en el puerto ${PORT}`);
    let closing = false;
    const shutdown = async (signal: string) => {
      if (closing) return;
      closing = true;
      app.log.info({ signal }, "Cerrando CadrIA backend");
      await app.close();
      const { pool } = await import("./database/index.js");
      await pool.end();
    };
    process.once("SIGTERM", () => { void shutdown("SIGTERM"); });
    process.once("SIGINT", () => { void shutdown("SIGINT"); });
  } catch (err) {
    app.log.error(err);
    process.exit(1);
  }
}

main().catch(() => {
  console.error("CadrIA backend no pudo iniciar.");
  process.exitCode = 1;
});
