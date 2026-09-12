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
        context: result.context,
      };
    } catch (err) {
  const error = err as {
    status?: number;
    code?: number | string;
    name?: string;
    message?: string;
  };
  request.log.warn({ status: error.status, code: error.code, name: error.name }, "Fallo procesando chat");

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

  if (isTemporaryAIError(err)) {
    return {
      reply: "La IA está temporalmente ocupada. Inténtalo de nuevo en un momento.",
    };
  }

  return reply.status(500).send({
    error: "Error interno del agente.",
  });
}
  });
}

function isTemporaryAIError(value: unknown): boolean {
  let current: unknown = value;
  for (let depth = 0; current && depth < 4; depth++) {
    const error = current as {
      status?: number | string;
      code?: number | string;
      name?: string;
      message?: string;
      cause?: unknown;
    };
    const status = Number(error.status ?? error.code);
    const description = `${error.name ?? ""} ${error.code ?? ""} ${error.message ?? ""}`.toUpperCase();
    if (
      status === 500 ||
      status === 502 ||
      status === 503 ||
      description.includes("UNAVAILABLE") ||
      description.includes("HIGH DEMAND") ||
      description.includes("ETIMEDOUT") ||
      description.includes("TIMED OUT") ||
      description.includes("TIMEOUT") ||
      description.includes("ABORTERROR")
      || description.includes("ECONNRESET")
      || description.includes("ENOTFOUND")
      || description.includes("SYNTAXERROR")
    ) return true;
    current = error.cause;
  }
  return false;
}
