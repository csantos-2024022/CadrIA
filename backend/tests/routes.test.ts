import { buildApp } from "../src/app.js";
import { MockProvider } from "./mocks/MockProvider.js";
import { describe, it, expect } from "@jest/globals";
import type { AIProvider } from "../src/ai/providers/AIProvider.js";


describe("GET /health", () => {
  it("responde ok sin revelar proveedor ni configuración", async () => {
    const provider = new MockProvider([]);
    const app = await buildApp(provider);

    const response = await app.inject({ method: "GET", url: "/health" });

    expect(response.statusCode).toBe(200);
    const body = response.json();
    expect(body.status).toBe("ok");
    expect(body).toEqual({ status: "ok" });
    await app.close();
  });
});

describe("POST /chat", () => {
  it("responde 400 si falta el campo message", async () => {
    const provider = new MockProvider([]);
    const app = await buildApp(provider);

    const response = await app.inject({
      method: "POST",
      url: "/chat",
      payload: {},
    });

    expect(response.statusCode).toBe(400);
    await app.close();
  });

  it("responde con el texto del agente cuando el mensaje conversacional es válido", async () => {
    const provider = new MockProvider([
      { text: "Aquí tienes una respuesta.", stopReason: "end_turn" },
    ]);
    const app = await buildApp(provider);

    const response = await app.inject({
      method: "POST",
      url: "/chat",
      payload: { message: "Cuéntame algo interesante" },
    });

    expect(response.statusCode).toBe(200);
    expect(response.json().reply).toBe("Aquí tienes una respuesta.");
    expect(provider.calls).toHaveLength(1);
    await app.close();
  });

  it.each([
    "¿Quién me escribió?",
    "¿Qué me escribió mamá?",
    "Léeme mis mensajes recientes",
    "¿Tengo mensajes nuevos?",
    "¿Quién me mandó mensaje?",
    "¿Qué dijo Karen?",
    "Léeme mis mensajes",
    "¿Qué me perdí?",
    "¿Cuántos mensajes tengo?",
    "¿Tengo algo importante?",
    "¿Quién me escribió por WhatsApp?",
  ])("protege la consulta local %s sin llamar Gemini", async (message) => {
    const provider = new MockProvider([]);
    const app = await buildApp(provider);

    const response = await app.inject({ method: "POST", url: "/chat", payload: { message } });

    expect(response.statusCode).toBe(200);
    expect(response.json().reply).toBe("No tengo mensajes recientes disponibles.");
    expect(provider.calls).toHaveLength(0);
    await app.close();
  });

  it.each([
    "¿Cuántos José tengo?", "¿Cuáles José tengo?", "¿Cuáles son?", "¿Qué números tienen?",
    "El segundo", "El del trabajo", "Llámalo", "Márcale",
  ])("mantiene el seguimiento privado de contactos fuera de Gemini: %s", async (message) => {
    const provider = new MockProvider([]);
    const app = await buildApp(provider);
    const response = await app.inject({ method: "POST", url: "/chat", payload: { message } });
    expect(response.statusCode).toBe(200);
    expect(provider.calls).toHaveLength(0);
    await app.close();
  });

  it.each([
    Object.assign(new Error("This model is currently experiencing high demand"), { status: 503 }),
    Object.assign(new Error("UNAVAILABLE"), { code: 503 }),
    Object.assign(new Error("request timed out"), { code: "ETIMEDOUT" }),
    Object.assign(new Error("upstream failed"), { status: 500 }),
    Object.assign(new Error("bad gateway"), { status: 502 }),
    Object.assign(new SyntaxError("invalid provider JSON"), { code: "SYNTAXERROR" }),
  ])("convierte fallos temporales de IA en una respuesta segura", async (failure) => {
    const provider: AIProvider = {
      name: "temporary-failure",
      complete: async () => { throw failure; },
    };
    const app = await buildApp(provider);

    const response = await app.inject({
      method: "POST", url: "/chat", payload: { message: "Explícame la computación cuántica" },
    });

    expect(response.statusCode).toBe(200);
    expect(response.json()).toEqual({
      reply: "La IA está temporalmente ocupada. Inténtalo de nuevo en un momento.",
    });
    expect(response.body).not.toContain("UNAVAILABLE");
    expect(response.body).not.toContain("high demand");
    await app.close();
  });

  it("mantiene las funciones locales disponibles aunque la IA esté saturada", async () => {
    let calls = 0;
    const provider: AIProvider = {
      name: "unavailable",
      complete: async () => { calls++; throw Object.assign(new Error("UNAVAILABLE"), { status: 503 }); },
    };
    const app = await buildApp(provider);
    const response = await app.inject({ method: "POST", url: "/chat", payload: { message: "Enciende la linterna" } });
    expect(response.statusCode).toBe(200);
    expect(response.json().action).toEqual({ type: "TORCH_ON" });
    expect(calls).toBe(0);
    await app.close();
  });
});
