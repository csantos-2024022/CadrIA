import Fastify, { type FastifyInstance } from "fastify";
import type { AIProvider } from "./ai/providers/AIProvider.js";
import { chatRoutes } from "./routes/chat.js";
import { notificationRoutes } from "./routes/notifications.js";
import { oauthRoutes } from "./routes/oauth.js";
import { memoryRoutes } from "./routes/memory.js";

/**
 * Construye la app de Fastify sin arrancar el servidor (sin abrir puerto).
 * Separado de server.ts para poder inyectar requests en los tests
 * (fastify.inject) sin gastar llamadas reales a un proveedor de IA ni a Postgres.
 */
export async function buildApp(
  provider: AIProvider,
  options: {
    logger?: boolean;
    /** Opcional: función para verificar la conexión a la base de datos. */
    checkDatabase?: () => Promise<boolean>;
  } = {}
): Promise<FastifyInstance> {
  const app = Fastify({ logger: options.logger ?? false });

  app.get("/health", async () => {
    const database = options.checkDatabase
      ? (await options.checkDatabase()) ? "connected" : "error"
      : "not_configured";

    return {
      status: "ok",
      provider: provider.name,
      database,
      timestamp: new Date().toISOString(),
    };
  });

  await chatRoutes(app, provider);
    await notificationRoutes(app);
    await oauthRoutes(app);
    await memoryRoutes(app);

  return app;
}
