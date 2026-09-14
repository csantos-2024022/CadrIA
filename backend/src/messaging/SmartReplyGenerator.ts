import type { AIProvider, ToolDefinition } from "../ai/providers/AIProvider.js";

export type SmartReplySuggestion = { id: string; text: string };

const suggestionTool: ToolDefinition = {
  name: "presentReplySuggestions",
  description: "Devuelve respuestas breves, naturales y distintas para contestar el mensaje recibido, sin inventar hechos ni compromisos.",
  inputSchema: {
    type: "object",
    properties: {
      suggestions: {
        type: "array", minItems: 1, maxItems: 3,
        items: { type: "object", properties: { text: { type: "string" } }, required: ["text"] },
      },
    },
    required: ["suggestions"],
  },
};

export async function generateSmartReplies(provider: AIProvider, message: string): Promise<SmartReplySuggestion[]> {
  const clean = message.trim().slice(0, 500);
  if (!clean) return [];
  const response = await provider.complete({
    messages: [{ role: "user", content: `Mensaje recibido:\n${clean}` }],
    systemPrompt: "Genera entre una y tres respuestas en español. Sé breve y natural. No inventes contexto, ubicación, horarios, decisiones ni compromisos. Usa obligatoriamente presentReplySuggestions.",
    tools: [suggestionTool],
  });
  const call = response.toolCalls?.find(item => item.name === suggestionTool.name);
  const values = Array.isArray(call?.input.suggestions) ? call.input.suggestions : [];
  const unique = new Set<string>();
  return values.flatMap((value, index) => {
    if (!value || typeof value !== "object") return [];
    const text = typeof (value as { text?: unknown }).text === "string"
      ? (value as { text: string }).text.replace(/\s+/g, " ").trim().slice(0, 240)
      : "";
    const key = text.toLocaleLowerCase("es");
    if (!text || unique.has(key)) return [];
    unique.add(key);
    return [{ id: `reply:${index + 1}`, text }];
  }).slice(0, 3);
}
