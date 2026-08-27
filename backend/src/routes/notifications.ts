import type { FastifyInstance } from "fastify";
import { z } from "zod";
import { saveNotification } from "../notifications/repository.js";

const notificationSchema = z.object({
  packageName: z.string().min(1),
  appLabel: z.string().optional(),
  title: z.string().optional(),
  body: z.string().optional(),
  postedAt: z.string(),
});

const syncBodySchema = z.object({
  notifications: z.array(notificationSchema).min(1),
});

export async function notificationRoutes(app: FastifyInstance) {
  app.post("/notifications/sync", async (request, reply) => {
    const parsed = syncBodySchema.safeParse(request.body);
    if (!parsed.success) {
      return reply.status(400).send({
        error: "Cuerpo de la petición inválido.",
        details: parsed.error.flatten().fieldErrors,
      });
    }

    try {
      for (const n of parsed.data.notifications) {
        await saveNotification(n);
      }
      return { saved: parsed.data.notifications.length };
    } catch (err) {
      request.log.warn("No se pudieron consultar notificaciones");
      return reply.status(500).send({ error: "Error al guardar notificaciones." });
    }
  });
}
