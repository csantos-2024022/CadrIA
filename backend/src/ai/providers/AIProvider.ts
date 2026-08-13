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
}

export interface AIMessage {
  role: "user" | "assistant";
  content: string;
}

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
