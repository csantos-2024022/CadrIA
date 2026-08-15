import type { ToolDefinition } from "../../ai/providers/AIProvider.js";
import { rememberFact as saveMemory } from "../../memory/repository.js";

export const rememberFactDefinition: ToolDefinition = {
  name: "rememberFact",
  description:
    "Guarda algo que el usuario pide recordar explícitamente (una preferencia, un dato, una nota). " +
    "Úsala solo cuando el usuario lo pida de forma explícita, no para guardar cualquier cosa que se mencione de paso.",
  inputSchema: {
    type: "object",
    properties: {
      content: {
        type: "string",
        description: "El dato o nota a recordar, en texto claro y breve.",
      },
    },
    required: ["content"],
  },
};

export async function rememberFact(input: { content: string }) {
  const entry = await saveMemory(input.content);
  return { saved: true, id: entry.id };
}