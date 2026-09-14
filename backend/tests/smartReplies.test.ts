import { describe, expect, it } from "@jest/globals";
import { buildApp } from "../src/app.js";
import { generateSmartReplies } from "../src/messaging/SmartReplyGenerator.js";
import { MockProvider } from "./mocks/MockProvider.js";

describe("smart replies", () => {
  it("uses a structured contract, removes duplicates and caps suggestions at three", async () => {
    const provider = new MockProvider([{ stopReason: "tool_use", toolCalls: [{
      id: "r", name: "presentReplySuggestions", input: { suggestions: [
        { text: "Sí, ya voy." }, { text: "Voy saliendo." }, { text: "Dame cinco minutos." }, { text: "Otra." },
      ] },
    }] }]);
    const result = await generateSmartReplies(provider, "¿Ya vienes?");
    expect(result).toHaveLength(3);
    expect(result[0]).toEqual({ id: "reply:1", text: "Sí, ya voy." });
    expect(provider.calls[0].messages).toEqual([{ role: "user", content: "Mensaje recibido:\n¿Ya vienes?" }]);
    expect(provider.calls[0].tools).toEqual([expect.objectContaining({ name: "presentReplySuggestions" })]);
  });

  it("exposes the authenticated structured endpoint", async () => {
    const provider = new MockProvider([{ stopReason: "tool_use", toolCalls: [{
      id: "r", name: "presentReplySuggestions", input: { suggestions: [{ text: "Ahora te confirmo." }] },
    }] }]);
    const app = await buildApp(provider, { authToken: "test-token" });
    const response = await app.inject({ method: "POST", url: "/smart-replies", headers: { authorization: "Bearer test-token" }, payload: { message: "¿Vienes?" } });
    expect(response.statusCode).toBe(200);
    expect(response.json()).toEqual({ suggestions: [{ id: "reply:1", text: "Ahora te confirmo." }] });
    await app.close();
  });

  it("rejects empty input without calling Gemini", async () => {
    const provider = new MockProvider([]);
    const app = await buildApp(provider);
    const response = await app.inject({ method: "POST", url: "/smart-replies", payload: { message: "" } });
    expect(response.statusCode).toBe(400);
    expect(provider.calls).toHaveLength(0);
    await app.close();
  });
});
