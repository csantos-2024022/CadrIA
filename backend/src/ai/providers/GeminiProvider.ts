import { GoogleGenAI } from "@google/genai";
import type {
  AIProvider,
  AIMessage,
  AIResponse,
  ToolDefinition,
  ToolCallRequest,
} from "./AIProvider.js";

/**
 * Proveedor Gemini (Google AI Studio). Tier gratuito real sin tarjeta,
 * por eso es el default recomendado para arrancar el desarrollo de CadrIA.
 * Ver docs: https://aistudio.google.com/apikey
 */
export class GeminiProvider implements AIProvider {
  readonly name = "gemini";
  private client: GoogleGenAI;
  private model: string;

  constructor(apiKey: string, model = "gemini-3.6-flash") {
    if (!apiKey) {
      throw new Error(
        "GEMINI_API_KEY no está configurada. Revisa tu archivo .env"
      );
    }
    this.client = new GoogleGenAI({ apiKey });
    this.model = model;
  }

  /**
   * Traduce nuestros AIMessage genéricos al formato de "contents" de Gemini.
   * Turno del modelo con function call: role "model", parts con functionCall.
   * Respuesta de una tool: role "user", parts con functionResponse.
   */
  private toGeminiContents(messages: AIMessage[]) {
    return messages.map((m) => {
      if (m.role === "user") {
        return { role: "user", parts: [{ text: m.content }] };
      }

      if (m.role === "assistant") {
        const parts: Record<string, unknown>[] = [];
        if (m.content) parts.push({ text: m.content });
        for (const call of m.toolCalls ?? []) {
          const part: Record<string, unknown> = {
            functionCall: { name: call.name, args: call.input },
          };
          // Gemini 3 exige devolver el thoughtSignature exactamente como se
          // recibió, o rechaza la petición con 400 INVALID_ARGUMENT.
          // Ver: https://ai.google.dev/gemini-api/docs/thought-signatures
          const providerData = call.providerData as
            | { thoughtSignature?: string }
            | undefined;
          if (providerData?.thoughtSignature) {
            part.thoughtSignature = providerData.thoughtSignature;
          }
          parts.push(part);
        }
        return { role: "model", parts };
      }

      // tool_result
      return {
        role: "user",
        parts: [
          {
            functionResponse: {
              name: m.toolName,
              response: m.isError
                ? { error: m.content }
                : { content: m.content },
            },
          },
        ],
      };
    });
  }

  async complete(params: {
    messages: AIMessage[];
    systemPrompt?: string;
    tools?: ToolDefinition[];
  }): Promise<AIResponse> {
    const contents = this.toGeminiContents(params.messages);

    const tools = params.tools?.length
      ? [
          {
            functionDeclarations: params.tools.map((t) => ({
              name: t.name,
              description: t.description,
              parameters: t.inputSchema,
            })),
          },
        ]
      : undefined;

    const response = await this.client.models.generateContent({
      model: this.model,
      contents,
      config: {
        systemInstruction: params.systemPrompt,
        tools,
      },
    });

    const candidate = response.candidates?.[0];
    const parts = candidate?.content?.parts ?? [];


    const toolCalls: ToolCallRequest[] = parts
      .filter((p) => "functionCall" in p && p.functionCall)
      .map((p, i) => {
        // El campo puede no estar en los tipos del SDK todavía (es muy
        // reciente); lo leemos igual, viene tal cual en la respuesta JSON.
        const thoughtSignature = (p as { thoughtSignature?: string })
          .thoughtSignature;
        return {
          id: `call_${i}`,
          name: p.functionCall!.name ?? "",
          input: (p.functionCall!.args ?? {}) as Record<string, unknown>,
          providerData: thoughtSignature ? { thoughtSignature } : undefined,
        };
      });

    const text = parts
      .filter((p) => "text" in p && p.text)
      .map((p) => p.text)
      .join("\n");

    return {
      text: text || undefined,
      toolCalls: toolCalls.length ? toolCalls : undefined,
      stopReason: toolCalls.length ? "tool_use" : "end_turn",
    };
  }
}