import { describe, expect, it, jest } from "@jest/globals";
import { DeterministicMemoryRetriever } from "../src/memory/DeterministicMemoryRetriever.js";
import type { MemoryRecord } from "../src/memory/MemoryModels.js";

describe("DeterministicMemoryRetriever", () => {
  it("no envia el perfil completo para consultas de dispositivo", async () => {
    const retriever = createRetriever([
      memory(1, "nombre preferido", "Cristian", "person"),
      memory(2, "aplicación de música", "YouTube Music", "preference"),
      memory(3, "proyecto principal", "CadrIA", "project"),
    ]);
    expect(await retriever.retrieve("Cuánto espacio tengo")).toEqual([]);
    expect((await retriever.retrieve("Recomiéndame música")).map(m => m.id)).toEqual([2]);
  });
  it("usa la preferencia de respuesta solo al explicar", async () => {
    const record = memory(1, "preferencias de respuesta", "respuestas cortas", "preference");
    record.normalizedKey = "preferencias respuesta";
    const retriever = createRetriever([record]);
    expect(await retriever.retrieve("Cuánto espacio tengo")).toEqual([]);
    expect(await retriever.retrieve("Explícame la fotosíntesis")).toHaveLength(1);
  });
  it("recupera preferencia musical y excluye una mascota", async () => {
    const retriever = createRetriever([
      memory(1, "artista preferido", "Billie Eilish", "preference"),
      memory(2, "perro", "Max", "pet"),
    ]);
    const result = await retriever.retrieve("recomiéndame música");
    expect(result.map(({ id }) => id)).toEqual([1]);
  });

  it("relaciona cine y comida mediante dominios deterministas", async () => {
    const retriever = createRetriever([
      memory(1, "películas preferidas", "terror", "preference"),
      memory(2, "comida favorita", "pizza", "preference"),
    ]);
    expect((await retriever.retrieve("qué película podría ver")).map(({ id }) => id)).toEqual([1]);
    expect((await retriever.retrieve("qué podría comer")).map(({ id }) => id)).toEqual([2]);
  });

  it("limita la selección a cinco recuerdos", async () => {
    const records = Array.from({ length: 10 }, (_, index) =>
      memory(index + 1, `preferencia musical ${index}`, `artista ${index}`, "preference"));
    expect(await createRetriever(records).retrieve("recomiéndame música", 10)).toHaveLength(5);
  });

  it("excluye secretos incluso si coinciden", async () => {
    const result = await createRetriever([
      memory(1, "contraseña de música", "abc123", "general"),
    ]).retrieve("contraseña de música");
    expect(result).toEqual([]);
  });

  it("reporta métricas sin incluir recuerdos", async () => {
    const diagnostics = jest.fn();
    await createRetriever([memory(1, "música favorita", "jazz", "preference")], diagnostics)
      .retrieve("recomiéndame música");
    expect(diagnostics).toHaveBeenCalledWith(expect.objectContaining({
      attempted: true, candidates: 1, selected: 1, failed: false,
    }));
    expect(JSON.stringify(diagnostics.mock.calls)).not.toContain("jazz");
  });
});

function createRetriever(records: MemoryRecord[], diagnostics = () => undefined) {
  return new DeterministicMemoryRetriever({ listForRetrieval: async () => records }, undefined, diagnostics);
}

function memory(
  id: number, key: string, value: string, category: MemoryRecord["category"],
): MemoryRecord {
  return {
    id, scope: "test", key, normalizedKey: key, value, category,
    createdAt: "2026-01-01T00:00:00.000Z", updatedAt: "2026-01-01T00:00:00.000Z",
  };
}
