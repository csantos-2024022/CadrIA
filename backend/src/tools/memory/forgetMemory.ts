import type { ToolDefinition } from "../../ai/providers/AIProvider.js";
import { forgetMemory as deleteMemory } from "../../memory/repository.js";

export const forgetMemoryDefinition: ToolDefinition = {
  name: "forgetMemory",
  description:
    "Borra (olvida) un recuerdo guardado previamente, dado su id. " +
    "Solo úsala si el usuario pide explícitamente olvidar o borrar algo. " +
    "Si no sabes el id, usa primero listMemories.",
  inputSchema: {
    type: "object",
    properties: {
      id: {
        type: "number",
        description: "El id numérico del recuerdo a borrar, obtenido con listMemories.",
      },
    },
    required: ["id"],
  },
};

export async function forgetMemory(input: { id: number }) {
  const deleted = await deleteMemory(input.id);
  return { deleted };
}