import type { FastifyInstance } from "fastify";
import type { AIProvider } from "../ai/providers/AIProvider.js";
import { runAgent } from "../agent/agent.js";

export async function chatRoutes(app: FastifyInstance, provider: AIProvider) {
  app.post<{ Body: { message: string } }>("/chat", async (request, reply) => {
    const { message } = request.body ?? {};
    if (!message || typeof message !== "string") {
      return reply.status(400).send({ error: "Falta el campo 'message' (string)." });
    }

    try {
      const reply_ = await runAgent(provider, message);
      return { reply: reply_ };
    } catch (err) {
      request.log.error(err);
      return reply.status(500).send({ error: "Error interno del agente." });
    }
  });
}
