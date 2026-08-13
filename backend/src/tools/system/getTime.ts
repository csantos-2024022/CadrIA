import type { ToolDefinition } from "../../ai/providers/AIProvider.js";

/**
 * Tool más simple del sistema: no necesita Android, IA, ni red.
 * Sirve como prueba de que el mecanismo de Tool Calling funciona de punta a punta.
 */
export const getTimeDefinition: ToolDefinition = {
  name: "getTime",
  description: "Devuelve la fecha y hora actual del servidor.",
  inputSchema: {
    type: "object",
    properties: {},
  },
};

export function getTime(): { iso: string; readable: string } {
  const now = new Date();
  return {
    iso: now.toISOString(),
    readable: now.toLocaleString("es-GT", { timeZone: "America/Guatemala" }),
  };
}
