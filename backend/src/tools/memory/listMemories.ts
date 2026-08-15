import type { ToolDefinition } from "../../ai/providers/AIProvider.js";
import { listMemories as fetchMemories } from "../../memory/repository.js";

export const listMemoriesDefinition: ToolDefinition = {
  name: "listMemories",
  description:
    "Devuelve la lista de datos que el usuario ha pedido recordar anteriormente, con su id " +
    "(necesario si luego el usuario quiere borrar uno con forgetMemory).",
  inputSchema: {
    type: "object",
    properties: {},
  },
};

export async function listMemories() {
  const entries = await fetchMemories();
  return entries.map((e) => ({ id: e.id, content: e.content }));
}