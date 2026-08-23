import { describe, expect, it } from "@jest/globals";
import { runAgent } from "../src/agent/agent.js";
import { MockProvider } from "./mocks/MockProvider.js";
import { MemoryService } from "../src/memory/MemoryService.js";
import type { MemoryRepository } from "../src/memory/MemoryRepository.js";

describe("fallback semántico estructurado", () => {
  it("resuelve memoria explícita sin consultar IA", async () => {
    const provider = new MockProvider([]);
    const stored = {
      id: 1, scope: "test", key: "color favorito", normalizedKey: "color favorito",
      value: "morado", category: "general" as const,
      createdAt: "2026-01-01T00:00:00.000Z", updatedAt: "2026-01-01T00:00:00.000Z",
    };
    const repository: MemoryRepository = {
      upsert: async (_scope, draft) => ({
        created: true,
        record: { id: 1, scope: "test", ...draft, createdAt: "2026-01-01T00:00:00.000Z", updatedAt: "2026-01-01T00:00:00.000Z" },
      }),
      list: async () => [stored],
      softDelete: async () => false,
      updateValue: async () => null,
      softDeleteAll: async () => 0,
    };
    let retrievals = 0;
    const dependencies = {
      memoryService: new MemoryService(repository, "test"),
      memoryRetriever: { retrieve: async () => { retrievals++; return []; } },
    };
    expect(await runAgent(provider, "recuerda que mi color favorito es morado", {
      ...dependencies,
    })).toEqual({ reply: "Lo recordaré." });
    expect((await runAgent(provider, "cuál es mi color favorito", dependencies)).reply)
      .toBe("Tu color favorito es el morado.");
    expect(provider.calls).toHaveLength(0);
    expect(retrievals).toBe(0);
  });
  it("no consulta IA para una acción local clara", async () => {
    const provider = new MockProvider([]);
    let retrievals = 0;
    expect((await runAgent(provider, "pausa la música", {
      memoryRetriever: { retrieve: async () => { retrievals++; return []; } },
    })).action?.type).toBe("MEDIA_PAUSE");
    expect(provider.calls).toHaveLength(0);
    expect(retrievals).toBe(0);
  });

  it("no consulta IA para una búsqueda musical clara", async () => {
    const provider = new MockProvider([]);
    expect(await runAgent(provider, "pon Birds of a Feather")).toMatchObject({
      action: { type: "MEDIA_SEARCH_AND_PLAY", query: "Birds of a Feather" },
    });
    expect(provider.calls).toHaveLength(0);
  });

  it("adjunta videoId resuelto sin consultar IA", async () => {
    const provider = new MockProvider([]);
    const result = await runAgent(provider, "pon Birds of a Feather", {
      youtubeResolver: {
        resolve: async () => ({
          status: "RESOLVED", videoId: "d5gf9dXbPi0", title: "Birds of a Feather", confidence: 0.95,
        }),
        confirm: () => ({ status: "AMBIGUOUS" }),
      },
    });
    expect(result).toMatchObject({
      reply: "Abriendo Birds of a Feather en YouTube Music.",
      action: { type: "MEDIA_SEARCH_AND_PLAY", query: "Birds of a Feather", videoId: "d5gf9dXbPi0" },
    });
    expect(provider.calls).toHaveLength(0);
  });

  it("conserva búsqueda preparada cuando resolución no está disponible", async () => {
    const result = await runAgent(new MockProvider([]), "reproduce The Climb", {
      youtubeResolver: {
        resolve: async () => ({ status: "API_UNAVAILABLE" }),
        confirm: () => ({ status: "AMBIGUOUS" }),
      },
    });
    expect(result.action).toEqual({ type: "MEDIA_SEARCH_AND_PLAY", query: "The Climb" });
  });

  it("pregunta y resuelve un segundo turno musical sin consultar IA", async () => {
    const provider = new MockProvider([]);
    const candidate = { videoId: "AAAAAAAAAAA", title: "DÁKITI", artist: "Bad Bunny y Jhay Cortez" };
    const resolver = {
      resolve: async () => ({ status: "NEEDS_CONFIRMATION" as const, query: "DAKITI", candidates: [candidate] }),
      confirm: () => ({ status: "RESOLVED" as const, videoId: candidate.videoId, title: candidate.title, confidence: 1 }),
    };

    const question = await runAgent(provider, "pon DAKITI", { youtubeResolver: resolver });
    expect(question).toMatchObject({ awaitingFollowUp: true });
    expect(question.action).toBeUndefined();
    expect(await runAgent(provider, "sí", { youtubeResolver: resolver })).toMatchObject({
      awaitingFollowUp: false,
      action: { type: "MEDIA_SEARCH_AND_PLAY", videoId: "AAAAAAAAAAA" },
    });
    expect(provider.calls).toHaveLength(0);
  });

  it("acepta una propuesta permitida y la deja para validación Android", async () => {
    const provider = new MockProvider([{ stopReason: "tool_use", toolCalls: [{
      id: "semantic-1", name: "proposeDeviceAction", input: { intent: "CALL_CONTACT", query: "Daniel" },
    }] }]);
    expect((await runAgent(provider, "quisiera comunicarme con Daniel")).action).toEqual(
      expect.objectContaining({ type: "CALL_CONTACT", query: "Daniel" }),
    );
  });

  it("rechaza intenciones fuera de allowlist y continúa de forma conversacional", async () => {
    const provider = new MockProvider([
      { stopReason: "tool_use", toolCalls: [{ id: "bad", name: "proposeDeviceAction", input: { intent: "DELETE_FILES" } }] },
      { stopReason: "end_turn", text: "No puedo hacer eso." },
    ]);
    const result = await runAgent(provider, "borra todo");
    expect(result.action).toBeUndefined();
    expect(result.reply).toBe("No puedo hacer eso.");
  });

  it("UNKNOWN vuelve al diálogo normal sin ejecutar", async () => {
    const provider = new MockProvider([
      { stopReason: "tool_use", toolCalls: [{ id: "unknown", name: "proposeDeviceAction", input: { intent: "UNKNOWN" } }] },
      { stopReason: "end_turn", text: "El cielo se ve azul por la dispersión de la luz." },
    ]);
    const result = await runAgent(provider, "¿por qué el cielo es azul?");
    expect(result.action).toBeUndefined();
    expect(provider.calls).toHaveLength(2);
  });
});
