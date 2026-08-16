import type { ToolDefinition } from "../ai/providers/AIProvider.js";
import { getTimeDefinition, getTime } from "./system/getTime.js";
import { rememberFactDefinition, rememberFact } from "./memory/rememberFact.js";
import { listMemoriesDefinition, listMemories } from "./memory/listMemories.js";
import { forgetMemoryDefinition, forgetMemory } from "./memory/forgetMemory.js";
import { getRecentNotificationsDefinition, getRecentNotifications } from "./notifications/getRecentNotifications.js";
import { listMessagesDefinition, listMessages } from "./gmail/listMessages.js";
import { listEventsDefinition, listEvents } from "./calendar/listEvents.js";

/**
 * Registro central: cada Tool nueva se agrega aquí una sola vez.
 * El agente NUNCA ejecuta código arbitrario del modelo: solo puede invocar
 * lo que esté explícitamente registrado en este archivo.
 */

type ToolHandler = (input: Record<string, unknown>) => unknown | Promise<unknown>;

export const toolDefinitions: ToolDefinition[] = [
  getTimeDefinition,
  rememberFactDefinition,
  listMemoriesDefinition,
  forgetMemoryDefinition,
  getRecentNotificationsDefinition,   // ← nuevo
  listMessagesDefinition,   // ← nuevo
  listEventsDefinition,     // ← nuevo
];

export const toolHandlers: Record<string, ToolHandler> = {
  getTime: () => getTime(),
  rememberFact: (input) => rememberFact(input as { content: string }),
  listMemories: () => listMemories(),
  forgetMemory: (input) => forgetMemory(input as { id: number }),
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

