import { describe, expect, it } from "@jest/globals";
import { runAgent } from "../src/agent/agent.js";
import { MockProvider } from "./mocks/MockProvider.js";

describe("fallback semántico estructurado", () => {
  it("no consulta IA para una acción local clara", async () => {
    const provider = new MockProvider([]);
    expect((await runAgent(provider, "pausa la música")).action?.type).toBe("MEDIA_PAUSE");
    expect(provider.calls).toHaveLength(0);
  });

  it("acepta una propuesta permitida y la deja para validación Android", async () => {
    const provider = new MockProvider([{ stopReason: "tool_use", toolCalls: [{
      id: "semantic-1", name: "proposeDeviceAction", input: { intent: "CALL_CONTACT", query: "Daniel" },
    }] }]);
    expect((await runAgent(provider, "quisiera comunicarme con Daniel")).action).toEqual(
      expect.objectContaining({ type: "CALL_CONTACT", query: "Daniel" }),
    );
  });

  it("rechaza intenciones fuera de allowlist y continúa de forma conversacional", async () => {
    const provider = new MockProvider([
      { stopReason: "tool_use", toolCalls: [{ id: "bad", name: "proposeDeviceAction", input: { intent: "DELETE_FILES" } }] },
      { stopReason: "end_turn", text: "No puedo hacer eso." },
    ]);
    const result = await runAgent(provider, "borra todo");
    expect(result.action).toBeUndefined();
    expect(result.reply).toBe("No puedo hacer eso.");
  });

  it("UNKNOWN vuelve al diálogo normal sin ejecutar", async () => {
    const provider = new MockProvider([
      { stopReason: "tool_use", toolCalls: [{ id: "unknown", name: "proposeDeviceAction", input: { intent: "UNKNOWN" } }] },
      { stopReason: "end_turn", text: "El cielo se ve azul por la dispersión de la luz." },
    ]);
    const result = await runAgent(provider, "¿por qué el cielo es azul?");
    expect(result.action).toBeUndefined();
    expect(provider.calls).toHaveLength(2);
  });
});
