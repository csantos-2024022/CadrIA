import type { AIProvider, AIMessage } from "../ai/providers/AIProvider.js";
import { toolDefinitions, executeTool } from "../tools/registry.js";
import { tryLocalRoute } from "./localRouter.js";
import { semanticActionTool, validateSemanticAction } from "./semanticAction.js";

const SYSTEM_PROMPT = `Eres CadrIA, un asistente personal para Android.
Respondes de forma breve, clara y natural, como en una conversación hablada.
Usa las Tools disponibles cuando la pregunta lo requiera; no inventes datos
que una Tool podría darte con certeza (hora, batería, notificaciones, etc).
El router local ya se ejecutó. Usa proposeDeviceAction solo si hay una intención
Android permitida y parámetros explícitos. No elijas contactos ambiguos ni
inventes destinatarios. Para conversación normal o frases ambiguas usa UNKNOWN
y responde de forma conversacional después del resultado de la Tool.`;

/**
 * Límite de rondas de Tool Calling en un mismo turno. Es una salvaguarda:
 * si un modelo entrara en un ciclo pidiendo Tools sin avanzar, esto corta
 * la ejecución en vez de dejarla correr indefinidamente (ver sección 11
 * del documento: control de acciones, límites explícitos).
 */
const MAX_TOOL_ROUNDS = 5;

/**
 * Ciclo del agente (ver sección 8 del documento): el modelo decide si
 * responde directo o pide una o varias Tools; nosotros las ejecutamos y
 * le devolvemos el resultado en el formato nativo del proveedor, hasta
 * que el modelo dé una respuesta final en texto.
 */

export type AgentResult = {
  reply: string;
  action?: {
    type: string;
    target?: string;
    query?: string;
    number?: string;
    phoneLabel?: string;
    hour?: number;
    minute?: number;
    dayOffset?: number;
    durationSeconds?: number;
    label?: string;
  };
};


export async function runAgent(
  provider: AIProvider,
  userMessage: string
): Promise<AgentResult> {
  // ─────────────────────────────────────────────
  // 1. Intentar resolver localmente
  // ─────────────────────────────────────────────

  const localResult = await tryLocalRoute(userMessage);

if (localResult.handled && localResult.reply) {
  return {
    reply: localResult.reply,
    action: localResult.action,
  };
}

  // ─────────────────────────────────────────────
  // 2. Si no es un comando local, usar IA
  // ─────────────────────────────────────────────

  const messages: AIMessage[] = [{ role: "user", content: userMessage }];

  for (let round = 0; round < MAX_TOOL_ROUNDS; round++) {
    const response = await provider.complete({
      messages,
      systemPrompt: SYSTEM_PROMPT,
      tools: [semanticActionTool, ...toolDefinitions],
    });

    if (response.stopReason !== "tool_use" || !response.toolCalls?.length) {
return {
  reply: response.text ?? "(sin respuesta)",
};    }

    for (const call of response.toolCalls) {
      const proposed = validateSemanticAction(call);
      if (proposed) return proposed;
    }

    // Registramos el turno del asistente (lo que dijo + qué Tools pidió).
    messages.push({
      role: "assistant",
      content: response.text,
      toolCalls: response.toolCalls,
    });

    // Ejecutamos cada Tool solicitada y devolvemos el resultado en formato
    // tool_result nativo, no como texto plano.
    for (const call of response.toolCalls) {
      if (call.name === semanticActionTool.name) {
        messages.push({
          role: "tool_result", toolCallId: call.id, toolName: call.name,
          content: JSON.stringify({ accepted: false, reason: "UNKNOWN_OR_INVALID" }), isError: true,
        });
        continue;
      }
      try {
        const result = await executeTool(call.name, call.input);
        messages.push({
          role: "tool_result",
          toolCallId: call.id,
          toolName: call.name,
          content: JSON.stringify(result),
        });
      } catch (err) {
        messages.push({
          role: "tool_result",
          toolCallId: call.id,
          toolName: call.name,
          content: JSON.stringify({ error: (err as Error).message }),
          isError: true,
        });
      }
    }
  }

return {
  reply:
    "No pude completar la solicitud tras varios intentos con herramientas. Intenta reformular tu pregunta.",
};}
