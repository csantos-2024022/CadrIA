import { describe, expect, it } from "@jest/globals";
import { tryLocalRoute } from "../src/agent/localRouter.js";

describe("enrutado local multimedia", () => {
  it.each([
    ["pausa", "MEDIA_PAUSE"],
    ["pausa la música", "MEDIA_PAUSE"],
    ["reanuda la música", "MEDIA_PLAY"],
    ["siguiente canción", "MEDIA_NEXT"],
    ["canción anterior", "MEDIA_PREVIOUS"],
  ])("enruta %s sin IA", async (command, type) => {
    const result = await tryLocalRoute(command);
    expect(result.handled).toBe(true);
    expect(result.action).toEqual({ type });
  });

  it("mantiene continua sin contexto como frase ambigua", async () => {
    expect((await tryLocalRoute("continúa")).handled).toBe(false);
  });

  it.each([
    ["sube la música", "VOLUME_UP"],
    ["baja la música", "VOLUME_DOWN"],
  ])("reutiliza el control de volumen para %s", async (command, type) => {
    expect((await tryLocalRoute(command)).action?.type).toBe(type);
  });
});
