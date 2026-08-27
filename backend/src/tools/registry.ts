import type { ToolDefinition } from "../ai/providers/AIProvider.js";
import { getTimeDefinition, getTime } from "./system/getTime.js";
import { getRecentNotificationsDefinition, getRecentNotifications } from "./notifications/getRecentNotifications.js";
import { listMessagesDefinition, listMessages } from "./gmail/listMessages.js";
import { listEvents } from "./calendar/listEvents.js";

/**
 * Registro central: cada Tool nueva se agrega aquí una sola vez.
 * El agente NUNCA ejecuta código arbitrario del modelo: solo puede invocar
 * lo que esté explícitamente registrado en este archivo.
 */

type ToolHandler = (input: Record<string, unknown>) => unknown | Promise<unknown>;

export const toolDefinitions: ToolDefinition[] = [
  getTimeDefinition,
  getRecentNotificationsDefinition,   // ← nuevo
  listMessagesDefinition,   // ← nuevo
  // Calendar se enruta de forma determinista antes del proveedor IA.
  // El handler se conserva para compatibilidad interna, pero no se expone a Gemini.
];

export const toolHandlers: Record<string, ToolHandler> = {
  getTime: () => getTime(),
  getRecentNotifications: (input) => getRecentNotifications(input as { limit?: number }), // ← nuevo
    listMessages: (input) => listMessages(input as { maxResults?: number; query?: string }),
  listEvents: (input) => listEvents(input as { maxResults?: number }),
};

export async function executeTool(
  name: string,
  input: Record<string, unknown>
): Promise<unknown> {
  const handler = toolHandlers[name];
  if (!handler) {
    throw new Error(`Tool desconocida o no autorizada: ${name}`);
  }
  return handler(input);
}
