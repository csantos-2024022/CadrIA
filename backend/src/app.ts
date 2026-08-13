import Fastify, { type FastifyInstance } from "fastify";
import type { AIProvider } from "./ai/providers/AIProvider.js";
import { chatRoutes } from "./routes/chat.js";

/**
 * Construye la app de Fastify sin arrancar el servidor (sin abrir puerto).
 * Separado de server.ts para poder inyectar requests en los tests
 * (fastify.inject) sin gastar llamadas reales a un proveedor de IA.
 */
export async function buildApp(
  provider: AIProvider,
  options: { logger?: boolean } = {}
): Promise<FastifyInstance> {
  const app = Fastify({ logger: options.logger ?? false });

  app.get("/health", async () => ({
    status: "ok",
    provider: provider.name,
    timestamp: new Date().toISOString(),
  }));

  await chatRoutes(app, provider);

  return app;
}
