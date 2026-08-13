import type { AIProvider, AIMessage } from "../ai/providers/AIProvider.js";
import { toolDefinitions, executeTool } from "../tools/registry.js";

const SYSTEM_PROMPT = `Eres CadrIA, un asistente personal para Android.
Respondes de forma breve, clara y natural, como en una conversación hablada.
Usa las Tools disponibles cuando la pregunta lo requiera; no inventes datos
que una Tool podría darte con certeza (hora, batería, notificaciones, etc).`;

/**
 * Ciclo simple de un solo agente (ver sección 8 del documento):
 * el modelo decide si responde directo o pide una Tool; si pide una Tool,
 * la ejecutamos nosotros y le devolvemos el resultado para que dé la respuesta final.
 */
export async function runAgent(
  provider: AIProvider,
  userMessage: string
): Promise<string> {
  const messages: AIMessage[] = [{ role: "user", content: userMessage }];

  const first = await provider.complete({
    messages,
    systemPrompt: SYSTEM_PROMPT,
    tools: toolDefinitions,
  });

  if (first.stopReason !== "tool_use" || !first.toolCalls?.length) {
    return first.text ?? "(sin respuesta)";
  }

  // Ejecutamos cada tool solicitada y armamos el resultado como texto simple.
  // (En V0.2 esto se formalizará como tool_result nativo del proveedor.)
  const toolResults: string[] = [];
  for (const call of first.toolCalls) {
    try {
      const result = await executeTool(call.name, call.input);
      toolResults.push(`Resultado de ${call.name}: ${JSON.stringify(result)}`);
    } catch (err) {
      toolResults.push(`Error ejecutando ${call.name}: ${(err as Error).message}`);
    }
  }

  const second = await provider.complete({
    messages: [
      ...messages,
      { role: "assistant", content: first.text ?? "" },
      { role: "user", content: toolResults.join("\n") },
    ],
    systemPrompt: SYSTEM_PROMPT,
  });

  return second.text ?? "(sin respuesta)";
}
