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

  /** Traduce nuestros AIMessage genéricos al formato nativo de bloques de Anthropic. */
  private toAnthropicMessages(messages: AIMessage[]): Anthropic.MessageParam[] {
    const result: Anthropic.MessageParam[] = [];

    for (const m of messages) {
      if (m.role === "user") {
        result.push({ role: "user", content: m.content });
        continue;
      }

      if (m.role === "assistant") {
        const blocks: (Anthropic.TextBlockParam | Anthropic.ToolUseBlockParam)[] = [];
        if (m.content) blocks.push({ type: "text", text: m.content });
        for (const call of m.toolCalls ?? []) {
          blocks.push({
            type: "tool_use",
            id: call.id,
            name: call.name,
            input: call.input,
          });
        }
        result.push({ role: "assistant", content: blocks });
        continue;
      }

      // tool_result: Anthropic espera estos bloques dentro de un mensaje "user".
      result.push({
        role: "user",
        content: [
          {
            type: "tool_result",
            tool_use_id: m.toolCallId,
            content: m.content,
            is_error: m.isError,
          },
        ],
      });
    }

    return result;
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
      messages: this.toAnthropicMessages(params.messages),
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