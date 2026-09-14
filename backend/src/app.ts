import Fastify, { type FastifyInstance } from "fastify";
import type { AIProvider } from "./ai/providers/AIProvider.js";
import { chatRoutes } from "./routes/chat.js";
import { notificationRoutes } from "./routes/notifications.js";
import { oauthRoutes } from "./routes/oauth.js";
import { memoryRoutes } from "./routes/memory.js";
import { appAuthHook } from "./security/appAuth.js";
import { smartReplyRoutes } from "./routes/smartReplies.js";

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
    authToken?: string;
    requireAuth?: boolean;
  } = {}
): Promise<FastifyInstance> {
  const app = Fastify({ logger: options.logger ?? false, bodyLimit: 64 * 1024 });
  const authToken = options.authToken ?? process.env.CADRIA_APP_TOKEN;
  const requireAuth = options.requireAuth ?? process.env.NODE_ENV === "production";
  if (requireAuth && !authToken) throw new Error("CADRIA_APP_TOKEN_REQUIRED");
  if (authToken) app.addHook("onRequest", appAuthHook(authToken));

  app.get("/health", async (_request, reply) => {
    if (options.checkDatabase && !(await options.checkDatabase())) return reply.status(503).send({ status: "unavailable" });
    return { status: "ok" };
  });

  await chatRoutes(app, provider);
    await smartReplyRoutes(app, provider);
    await notificationRoutes(app);
    await oauthRoutes(app);
    await memoryRoutes(app);

  return app;
}
