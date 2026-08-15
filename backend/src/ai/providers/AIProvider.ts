/**
 * Contrato que debe cumplir cualquier proveedor de IA (Anthropic, OpenAI, Gemini, local...).
 * El resto del sistema (agente, router) nunca debe depender de un proveedor concreto,
 * solo de esta interfaz. Así podemos cambiar de modelo sin rehacer el sistema.
 */

export interface ToolDefinition {
  name: string;
  description: string;
  // JSON Schema de los parámetros que acepta la tool
  inputSchema: Record<string, unknown>;
}

export interface ToolCallRequest {
  name: string;
  input: Record<string, unknown>;
  id: string;
  /**
   * Espacio para que un proveedor guarde datos propios que debe devolver
   * intactos en el siguiente turno (ej. thoughtSignature de Gemini 3).
   * El agente lo trata como opaco: nunca lo lee ni lo modifica.
   */
  providerData?: unknown;
}

/** Mensaje simple del usuario, en texto plano */
export interface UserMessage {
  role: "user";
  content: string;
}

/**
 * Turno del asistente: puede traer texto, tool calls solicitadas, o ambos
 * (algunos modelos explican brevemente antes de pedir una Tool).
 */
export interface AssistantMessage {
  role: "assistant";
  content?: string;
  toolCalls?: ToolCallRequest[];
}

/**
 * Resultado de haber ejecutado una Tool, para devolverlo al modelo.
 * Cada proveedor lo traduce a su formato nativo (bloque tool_result en
 * Anthropic, functionResponse en Gemini), en vez de meterlo como texto plano.
 */
export interface ToolResultMessage {
  role: "tool_result";
  toolCallId: string;
  toolName: string;
  /** Resultado serializado como string (normalmente JSON.stringify de la Tool) */
  content: string;
  isError?: boolean;
}

export type AIMessage = UserMessage | AssistantMessage | ToolResultMessage;

export interface AIResponse {
  /** Texto de respuesta directo del modelo, si lo hay */
  text?: string;
  /** Tools que el modelo quiere invocar, si decidió usar alguna */
  toolCalls?: ToolCallRequest[];
  /** Motivo por el que el modelo terminó su turno */
  stopReason: "end_turn" | "tool_use" | "max_tokens" | "error";
}

export interface AIProvider {
  /** Identificador corto del proveedor, ej. "anthropic" */
  readonly name: string;

  /**
   * Envía una conversación + tools disponibles al modelo y devuelve su respuesta.
   * No ejecuta las tools: solo informa cuáles quiere usar el modelo.
   */
  complete(params: {
    messages: AIMessage[];
    systemPrompt?: string;
    tools?: ToolDefinition[];
  }): Promise<AIResponse>;
}