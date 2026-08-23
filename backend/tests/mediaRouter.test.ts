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
    ["pon Birds of a Feather", "MEDIA_SEARCH_AND_PLAY", "Birds of a Feather"],
    ["reproduce The Climb", "MEDIA_SEARCH_AND_PLAY", "The Climb"],
    ["pon música de Billie Eilish", "MEDIA_PLAY_ARTIST", "Billie Eilish"],
    ["quiero escuchar a Billie Eilish", "MEDIA_PLAY_ARTIST", "Billie Eilish"],
    ["busca Birds of a Feather en YouTube Music", "MEDIA_SEARCH", "Birds of a Feather"],
    ["pon mi playlist para dormir", "MEDIA_PLAY_PLAYLIST", "mi playlist para dormir"],
    ["reproduce mi playlist de ejercicio", "MEDIA_PLAY_PLAYLIST", "mi playlist de ejercicio"],
    ["quiero oír Guns N' Roses & Friends 🎸", "MEDIA_SEARCH_AND_PLAY", "Guns N' Roses & Friends 🎸"],
  ])("enruta búsquedas musicales claras localmente: %s", async (command, type, query) => {
    const result = await tryLocalRoute(command);
    expect(result).toMatchObject({ handled: true, action: { type, query } });
  });

  it.each(["pon una alarma a las 7", "pon un temporizador de 10 minutos", "pon la linterna"])(
    "no confunde %s con una búsqueda musical",
    async (command) => {
      const result = await tryLocalRoute(command);
      expect([
        "MEDIA_SEARCH_AND_PLAY", "MEDIA_SEARCH", "MEDIA_PLAY_ARTIST", "MEDIA_PLAY_PLAYLIST",
      ]).not.toContain(result.action?.type);
    },
  );

  it.each([
    ["sube la música", "VOLUME_UP"],
    ["baja la música", "VOLUME_DOWN"],
  ])("reutiliza el control de volumen para %s", async (command, type) => {
    expect((await tryLocalRoute(command)).action?.type).toBe(type);
  });
});
