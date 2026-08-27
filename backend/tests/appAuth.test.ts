import { describe, expect, it } from "@jest/globals";
import { buildApp } from "../src/app.js";
import { MockProvider } from "./mocks/MockProvider.js";

describe("app to backend authentication", () => {
  it("keeps health public but protects every functional endpoint", async () => {
    const app = await buildApp(new MockProvider([]), { authToken: "a-long-personal-test-token", requireAuth: true });
    expect((await app.inject({ method: "GET", url: "/health" })).statusCode).toBe(200);
    expect((await app.inject({ method: "POST", url: "/chat", payload: { message: "hola" } })).statusCode).toBe(401);
    expect((await app.inject({ method: "GET", url: "/memory" })).statusCode).toBe(401);
    expect((await app.inject({ method: "POST", url: "/oauth/google/exchange", payload: { code: "x" } })).statusCode).toBe(401);
    await app.close();
  });

  it("accepts only the exact bearer token", async () => {
    const app = await buildApp(new MockProvider([{ text: "Hola", stopReason: "end_turn" }]), { authToken: "expected-token", requireAuth: true });
    const wrong = await app.inject({ method: "POST", url: "/chat", headers: { authorization: "Bearer expected-tokeN" }, payload: { message: "hola" } });
    const valid = await app.inject({ method: "POST", url: "/chat", headers: { authorization: "Bearer expected-token" }, payload: { message: "hola" } });
    expect(wrong.statusCode).toBe(401); expect(valid.statusCode).toBe(200);
    await app.close();
  });

  it("refuses production startup without provisioning", async () => {
    await expect(buildApp(new MockProvider([]), { authToken: "", requireAuth: true })).rejects.toThrow("CADRIA_APP_TOKEN_REQUIRED");
  });
});
