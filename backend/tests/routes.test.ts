import { buildApp } from "../src/app.js";
import { MockProvider } from "./mocks/MockProvider.js";
import { describe, it, expect } from "@jest/globals";


describe("GET /health", () => {
  it("responde ok con el nombre del proveedor activo", async () => {
    const provider = new MockProvider([]);
    const app = await buildApp(provider);

    const response = await app.inject({ method: "GET", url: "/health" });

    expect(response.statusCode).toBe(200);
    const body = response.json();
    expect(body.status).toBe("ok");
    expect(body.provider).toBe("mock");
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

  it("responde con el texto del agente cuando el mensaje es válido", async () => {
    const provider = new MockProvider([
      { text: "Te escribió María hace cinco minutos.", stopReason: "end_turn" },
    ]);
    const app = await buildApp(provider);

    const response = await app.inject({
      method: "POST",
      url: "/chat",
      payload: { message: "¿Quién me escribió?" },
    });

    expect(response.statusCode).toBe(200);
    expect(response.json().reply).toBe("Te escribió María hace cinco minutos.");
    await app.close();
  });
});
