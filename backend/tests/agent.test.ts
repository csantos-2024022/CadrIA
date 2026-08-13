import { runAgent } from "../src/agent/agent.js";
import { MockProvider } from "./mocks/MockProvider.js";

describe("runAgent", () => {
  it("devuelve el texto directo cuando el modelo no pide ninguna Tool", async () => {
    const provider = new MockProvider([
      { text: "Hola, ¿en qué te ayudo?", stopReason: "end_turn" },
    ]);

    const reply = await runAgent(provider, "hola");

    expect(reply).toBe("Hola, ¿en qué te ayudo?");
    expect(provider.calls).toHaveLength(1);
  });

  it("ejecuta la Tool solicitada y devuelve la respuesta final del modelo", async () => {
    const provider = new MockProvider([
      {
        stopReason: "tool_use",
        toolCalls: [{ id: "call_1", name: "getTime", input: {} }],
      },
      { text: "Son las 3 de la tarde.", stopReason: "end_turn" },
    ]);

    const reply = await runAgent(provider, "¿qué hora es?");

    expect(reply).toBe("Son las 3 de la tarde.");
    // Primera llamada: mensaje del usuario. Segunda llamada: incluye el resultado de la Tool.
    expect(provider.calls).toHaveLength(2);
    const secondCallText = provider.calls[1].messages.at(-1)?.content ?? "";
    expect(secondCallText).toContain("getTime");
  });

  it("informa el error si una Tool solicitada no existe", async () => {
    const provider = new MockProvider([
      {
        stopReason: "tool_use",
        toolCalls: [{ id: "call_1", name: "toolInexistente", input: {} }],
      },
      { text: "No pude completar esa acción.", stopReason: "end_turn" },
    ]);

    const reply = await runAgent(provider, "haz algo raro");

    expect(reply).toBe("No pude completar esa acción.");
    const secondCallText = provider.calls[1].messages.at(-1)?.content ?? "";
    expect(secondCallText).toContain("Error ejecutando toolInexistente");
  });
});
