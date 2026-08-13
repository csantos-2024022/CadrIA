import type { ToolDefinition } from "../ai/providers/AIProvider.js";
import { getTimeDefinition, getTime } from "./system/getTime.js";

/**
 * Registro central: cada Tool nueva se agrega aquí una sola vez.
 * El agente NUNCA ejecuta código arbitrario del modelo: solo puede invocar
 * lo que esté explícitamente registrado en este archivo.
 */

type ToolHandler = (input: Record<string, unknown>) => unknown | Promise<unknown>;

export const toolDefinitions: ToolDefinition[] = [getTimeDefinition];

export const toolHandlers: Record<string, ToolHandler> = {
  getTime: () => getTime(),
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
