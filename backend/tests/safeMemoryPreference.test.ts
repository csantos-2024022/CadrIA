import { describe, expect, it } from "@jest/globals";
import { runAgent } from "../src/agent/agent.js";
import { MemoryService } from "../src/memory/MemoryService.js";
import type { MemoryRepository } from "../src/memory/MemoryRepository.js";
import type { MemoryRecord } from "../src/memory/MemoryModels.js";
import { MockProvider } from "./mocks/MockProvider.js";

describe("preferencias seguras de memoria", () => {
  it("abre la aplicación musical permitida sin llamar Gemini", async () => {
    const service = new MemoryService(repositoryWith(memory("YouTube Music", "preference")));
    const provider = new MockProvider([]);

    const result = await runAgent(provider, "Pon música", { memoryService: service });

    expect(result.action).toEqual({ type: "OPEN_APP", target: "youtube_music" });
    expect(provider.calls).toHaveLength(0);
  });

  it("ignora recuerdos irrelevantes o ambiguos para la acción", async () => {
    const records = [memory("YouTube Music", "preference"), memory("Spotify", "preference")];
    const service = new MemoryService(repositoryWith(...records));
    const provider = new MockProvider([]);

    const result = await runAgent(provider, "Pon música", { memoryService: service });

    expect(result.action).toEqual({ type: "MEDIA_PLAY" });
    expect(provider.calls).toHaveLength(0);
  });

  it("un recuerdo nunca autoriza una acción peligrosa", async () => {
    const service = new MemoryService(repositoryWith(memory("borrar todo", "routine")));
    const provider = new MockProvider([]);
    const result = await runAgent(provider, "Pon música", { memoryService: service });
    expect(result.action).toEqual({ type: "MEDIA_PLAY" });
  });
});

function memory(value: string, category: MemoryRecord["category"]): MemoryRecord {
  return {
    id: Math.random(), scope: "test", key: "aplicación de música", normalizedKey: "aplicacion musica",
    value, category, createdAt: "2026-01-01T00:00:00Z", updatedAt: "2026-01-01T00:00:00Z",
  };
}

function repositoryWith(...records: MemoryRecord[]): MemoryRepository {
  return {
    list: async (_scope, limit = 200) => records.slice(0, limit),
    upsert: async () => { throw new Error("not used"); },
    softDelete: async () => false,
    updateValue: async () => null,
    softDeleteAll: async () => 0,
  };
}
