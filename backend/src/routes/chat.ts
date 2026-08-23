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
      const result = await runAgent(provider, parsed.data.message);

      return {
        reply: result.reply,
        action: result.action,
        awaitingFollowUp: result.awaitingFollowUp ?? false,
        sources: result.sources,
      };
    } catch (err) {
  request.log.error(err);

  const error = err as {
    status?: number;
    message?: string;
  };

  // Gemini / proveedor de IA sin cuota temporalmente
  if (
    error.status === 429 ||
    error.message?.includes("RESOURCE_EXHAUSTED") ||
    error.message?.includes("quota")
  ) {
    return {
      reply:
        "Mi servicio de inteligencia artificial alcanzó temporalmente su límite. " +
        "Aún puedo ayudarte con funciones locales como la hora, fecha, " +
        "notificaciones, correo y calendario.",
    };
  }

  return reply.status(500).send({
    error: "Error interno del agente.",
  });
}
  });
}
