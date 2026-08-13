import Anthropic from "@anthropic-ai/sdk";
import type {
  AIProvider,
  AIMessage,
  AIResponse,
  ToolDefinition,
  ToolCallRequest,
} from "./AIProvider.js";

export class AnthropicProvider implements AIProvider {
  readonly name = "anthropic";
  private client: Anthropic;
  private model: string;

  constructor(apiKey: string, model = "claude-sonnet-4-6") {
    if (!apiKey) {
      throw new Error(
        "ANTHROPIC_API_KEY no está configurada. Revisa tu archivo .env"
      );
    }
    this.client = new Anthropic({ apiKey });
    this.model = model;
  }

  async complete(params: {
    messages: AIMessage[];
    systemPrompt?: string;
    tools?: ToolDefinition[];
  }): Promise<AIResponse> {
    const response = await this.client.messages.create({
      model: this.model,
      max_tokens: 1024,
      system: params.systemPrompt,
      messages: params.messages.map((m) => ({
        role: m.role,
        content: m.content,
      })),
      tools: params.tools?.map((t) => ({
        name: t.name,
        description: t.description,
        input_schema: t.inputSchema as Anthropic.Tool["input_schema"],
      })),
    });

    const toolCalls: ToolCallRequest[] = response.content
      .filter((block) => block.type === "tool_use")
      .map((block) => {
        const b = block as Anthropic.ToolUseBlock;
        return { id: b.id, name: b.name, input: b.input as Record<string, unknown> };
      });

    const text = response.content
      .filter((block) => block.type === "text")
      .map((block) => (block as Anthropic.TextBlock).text)
      .join("\n");

    return {
      text: text || undefined,
      toolCalls: toolCalls.length ? toolCalls : undefined,
      stopReason:
        response.stop_reason === "tool_use" ? "tool_use" : "end_turn",
    };
  }
}
