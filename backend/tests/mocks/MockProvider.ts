import type {
  AIProvider,
  AIMessage,
  AIResponse,
  ToolDefinition,
} from "../../src/ai/providers/AIProvider.js";

/**
 * Proveedor falso para tests: nunca hace una llamada de red.
 * Se le puede dar una cola de respuestas para simular distintos turnos
 * (por ejemplo: primero pide una Tool, luego responde con texto).
 */
export class MockProvider implements AIProvider {
  readonly name = "mock";
  private responses: AIResponse[];
  public calls: Array<{ messages: AIMessage[]; tools?: ToolDefinition[]; systemPrompt?: string }> = [];

  constructor(responses: AIResponse[]) {
    this.responses = responses;
  }

  async complete(params: {
    messages: AIMessage[];
    systemPrompt?: string;
    tools?: ToolDefinition[];
  }): Promise<AIResponse> {
    this.calls.push({ messages: params.messages, tools: params.tools, systemPrompt: params.systemPrompt });
    const next = this.responses.shift();
    if (!next) {
      throw new Error("MockProvider: no hay más respuestas configuradas");
    }
    return next;
  }
}
