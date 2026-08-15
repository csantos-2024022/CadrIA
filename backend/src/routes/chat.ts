import type { FastifyInstance } from "fastify";
import { z } from "zod";
import type { AIProvider } from "../ai/providers/AIProvider.js";
import { runAgent } from "../agent/agent.js";

const chatBodySchema = z.object({
  message: z.string().min(1, "El mensaje no puede estar vacío."),
});

export async function chatRoutes(app: FastifyInstance, provider: AIProvider) {
  app.post("/chat", async (request, reply) => {
    const parsed = chatBodySchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.status(400).send({
        error: "Cuerpo de la petición inválido.",
        details: parsed.error.flatten().fieldErrors,
      });
    }

    try {
      const replyText = await runAgent(provider, parsed.data.message);
      return { reply: replyText };
    } catch (err) {
      request.log.error(err);
      return reply.status(500).send({ error: "Error interno del agente." });
    }
  });
}