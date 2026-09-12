import { describe, expect, it } from "@jest/globals";
import { normalizeMemoryKey, parseMemoryCommand } from "../src/memory/MemoryCommandParser.js";

describe("MemoryCommandParser", () => {
  it.each([
    ["recuerda que mi color favorito es el morado", "color favorito", "morado", "general"],
    ["recuerda que prefiero YouTube Music", "aplicación de música", "YouTube Music", "preference"],
    ["acuérdate de que mi perro se llama Max", "perro", "Max", "pet"],
  ])("extrae recuerdos explícitos: %s", (message, key, value, category) => {
    expect(parseMemoryCommand(message)).toMatchObject({
      type: "SAVE", draft: { key, normalizedKey: normalizeMemoryKey(key), value, category },
    });
  });

  it.each([
    "Recuerda que me llamo Cristian",
    "Recuerda que mi nombre es Cristian",
    "Recuerda que puedes llamarme Cristian",
    "Quiero que recuerdes que me llamo Cristian",
    "Guarda que llámame Cristian",
  ])("normaliza variantes explícitas del nombre preferido: %s", (message) => {
    expect(parseMemoryCommand(message)).toMatchObject({
      type: "SAVE",
      draft: { key: "nombre preferido", normalizedKey: "nombre preferido", value: "Cristian", category: "person" },
    });
  });

  it.each(["Me llamo Cristian", "Mi nombre es Cristian", "Puedes llamarme Cristian"])(
    "no persiste sin confirmación una declaración de perfil: %s",
    (message) => expect(parseMemoryCommand(message)).toBeNull(),
  );

  it.each(["¿Cómo me llamo?", "¿Cuál es mi nombre?", "¿Qué nombre tienes guardado?"])(
    "consulta el nombre mediante la clave canónica: %s",
    (message) => expect(parseMemoryCommand(message)).toMatchObject({ type: "QUERY", normalizedQuery: "nombre preferido" }),
  );

  it("consulta la preferencia de aplicación musical con una clave canónica", () => {
    expect(parseMemoryCommand("¿Qué aplicación de música prefiero?")).toMatchObject({
      type: "QUERY", normalizedQuery: "aplicacion musica",
    });
  });

  it("normaliza tildes mayúsculas signos y espacios en consultas", () => {
    expect(parseMemoryCommand("¿Qué recuerdas sobre COLOR   FAVORITO?")).toMatchObject({
      type: "QUERY", normalizedQuery: "color favorito",
    });
  });

  it("no convierte conversación normal en memoria", () => {
    expect(parseMemoryCommand("me gusta el morado")).toBeNull();
    expect(parseMemoryCommand("cuál es la fecha de hoy")).toBeNull();
  });

  it("clasifica localmente un nombre propio gustado como preferencia de artista", () => {
    expect(parseMemoryCommand("recuerda que me gusta Billie Eilish")).toMatchObject({
      type: "SAVE",
      draft: { key: "artista preferido", value: "Billie Eilish", category: "preference" },
    });
  });

  it("extrae actualización y borrado", () => {
    expect(parseMemoryCommand("cambia mi color favorito a azul")).toMatchObject({
      type: "SAVE", draft: { normalizedKey: "color favorito", value: "azul" },
    });
    expect(parseMemoryCommand("olvida mi color favorito")).toMatchObject({
      type: "DELETE", normalizedQuery: "color favorito",
    });
  });
});
