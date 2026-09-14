import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { AIProvider } from "../ai/providers/AIProvider.js";
import { generateSmartReplies } from "../messaging/SmartReplyGenerator.js";

const bodySchema = z.object({ message: z.string().trim().min(1).max(500) });

export async function smartReplyRoutes(app: FastifyInstance, provider: AIProvider) {
  app.post("/smart-replies", async (request, reply) => {
    const parsed = bodySchema.safeParse(request.body);
    if (!parsed.success) return reply.status(400).send({ error: "Mensaje inválido." });
    try {
      return { suggestions: await generateSmartReplies(provider, parsed.data.message) };
    } catch (error) {
      request.log.warn({ name: (error as { name?: string }).name }, "No se pudieron generar respuestas sugeridas");
      return reply.status(503).send({ error: "Sugerencias temporalmente no disponibles." });
    }
  });
}
