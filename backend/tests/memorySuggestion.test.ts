import { describe, expect, it } from "@jest/globals";
import { MemorySuggestionEngine } from "../src/memory/MemorySuggestionEngine.js";
import type { MemoryRecord } from "../src/memory/MemoryModels.js";

describe("MemorySuggestionEngine", () => {
  it("no propone cuando las sugerencias están desactivadas", async () => {
    expect(await engine([], false).suggest("Prefiero usar YouTube Music")).toBeNull();
  });

  it("propone candidatos locales estables", async () => {
    expect(await engine([], true).suggest("Prefiero usar YouTube Music")).toMatchObject({
      draft: { value: "YouTube Music", category: "preference" }, conflict: false,
    });
    expect(await engine([], true).suggest("Mi perro se llama Max")).toMatchObject({
      draft: { key: "perro", value: "Max", category: "pet" },
    });
  });

  it("rechaza trivialidades y secretos", async () => {
    expect(await engine([], true).suggest("Tengo hambre")).toBeNull();
    expect(await engine([], true).suggest("Prefiero usar mi contraseña abc123")).toBeNull();
  });

  it("no propone un duplicado y marca conflicto", async () => {
    const duplicate = record("YouTube Music", "YouTube Music", "preference");
    expect(await engine([duplicate], true).suggest("Prefiero usar YouTube Music")).toBeNull();
    const conflict = record("color favorito", "morado", "preference");
    expect(await engine([conflict], true).suggest("Últimamente prefiero el azul")).toMatchObject({
      conflict: true, draft: { normalizedKey: "color favorito", value: "azul" },
    });
  });

  it("aplica cooldown y supresión tras rechazo", async () => {
    let now = 1_000_000;
    const value = engine([], true, () => now);
    const first = await value.suggest("Prefiero usar YouTube Music");
    expect(first).not.toBeNull();
    expect(await value.suggest("Mi perro se llama Max")).toBeNull();
    value.reject(first!.draft.normalizedKey);
    now += 11 * 60 * 1000;
    expect(await value.suggest("Prefiero usar YouTube Music")).toBeNull();
  });
});

function engine(records: MemoryRecord[], enabled: boolean, now: () => number = Date.now) {
  return new MemorySuggestionEngine(
    { listActive: async () => records },
    { getEnabled: async () => enabled, setEnabled: async (value) => value },
    undefined,
    now,
  );
}

function record(key: string, value: string, category: MemoryRecord["category"]): MemoryRecord {
  return {
    id: 1, scope: "test", key, normalizedKey: key.toLocaleLowerCase("es"), value, category,
    createdAt: "2026-01-01T00:00:00.000Z", updatedAt: "2026-01-01T00:00:00.000Z",
  };
}
