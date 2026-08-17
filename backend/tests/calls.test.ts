import { describe, expect, it } from "@jest/globals";
import { tryLocalRoute } from "../src/agent/localRouter.js";

describe("enrutado local de llamadas", () => {
  it.each(["llama a Mamá ❤️", "llama a mamá", "llama a José"])(
    "mantiene localmente el nombre solicitado: %s",
    async (command) => {
      const result = await tryLocalRoute(command);

      expect(result.handled).toBe(true);
      expect(result.action?.type).toBe("CALL_CONTACT");
      expect(result.action?.query).toBe(command.replace(/^llama a /u, ""));
    }
  );

  it("separa el nombre y la etiqueta de teléfono", async () => {
    const result = await tryLocalRoute("llama a Carlos al trabajo");

    expect(result.action).toEqual({
      type: "CALL_CONTACT",
      query: "Carlos",
      phoneLabel: "trabajo",
    });
  });

  it.each([
    ["llama al 5555 1234", "55551234"],
    ["marca +502 5555-1234", "+50255551234"],
  ])("reconoce un número explícito: %s", async (command, number) => {
    const result = await tryLocalRoute(command);

    expect(result.action).toEqual({ type: "CALL_NUMBER", number });
  });
});
