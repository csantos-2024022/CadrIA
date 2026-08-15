import type { ToolDefinition } from "../../ai/providers/AIProvider.js";
import { listRecentNotifications } from "../../notifications/repository.js";

export const getRecentNotificationsDefinition: ToolDefinition = {
  name: "getRecentNotifications",
  description:
    "Devuelve las notificaciones más recientes recibidas en el teléfono del usuario " +
    "(mensajes, correos, etc.), con la app de origen, título, contenido y fecha. " +
    "Úsala cuando el usuario pregunte quién le escribió, qué notificaciones tiene, o algo similar.",
  inputSchema: {
    type: "object",
    properties: {
      limit: {
        type: "number",
        description: "Cuántas notificaciones devolver como máximo (por defecto 10).",
      },
    },
  },
};

export async function getRecentNotifications(input: { limit?: number }) {
  const entries = await listRecentNotifications(input.limit ?? 10);
  return entries.map((e) => ({
    app: e.appLabel ?? e.packageName,
    title: e.title,
    body: e.body,
    postedAt: e.postedAt,
  }));
}