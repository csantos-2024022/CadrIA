import Fastify from "fastify";
import { describe, expect, it } from "@jest/globals";
import { memoryRoutes } from "../src/routes/memory.js";
import { MemoryService } from "../src/memory/MemoryService.js";
import type { MemoryDraft, MemoryRecord } from "../src/memory/MemoryModels.js";
import type { MemoryRepository } from "../src/memory/MemoryRepository.js";
import { DeterministicMemoryRetriever } from "../src/memory/DeterministicMemoryRetriever.js";

describe("memory management routes", () => {
  it("lista DTOs, edita y elimina sin exponer columnas internas", async () => {
    const repository = new Repository();
    await repository.upsert("default-installation", draft("color favorito", "morado"));
    const app = Fastify();
    const service = new MemoryService(repository);
    await memoryRoutes(app, service, settings());
    let deleteContentType: string | undefined;
    app.addHook("onRequest", async (request) => {
      if (request.method === "DELETE" && request.url === `/memory/1`) {
        deleteContentType = request.headers["content-type"];
      }
    });

    const listed = await app.inject({ method: "GET", url: "/memory" });
    expect(listed.statusCode).toBe(200);
    const item = listed.json().memories[0];
    expect(item).toMatchObject({ key: "color favorito", value: "morado", category: "general" });
    expect(item).not.toHaveProperty("normalizedKey");
    expect(item).not.toHaveProperty("scope");

    const updated = await app.inject({ method: "PATCH", url: `/memory/${item.id}`, payload: { value: "azul" } });
    expect(updated.json().memory.value).toBe("azul");
    const deleted = await app.inject({ method: "DELETE", url: `/memory/${item.id}` });
    expect(deleted.statusCode).toBe(200);
    expect(deleteContentType).toBeUndefined();
    expect(deleted.json()).toEqual({ deleted: true });
    expect((await app.inject({ method: "GET", url: "/memory" })).json().memories).toEqual([]);
    expect(await new DeterministicMemoryRetriever(service, undefined, () => undefined)
      .retrieve("recomiéndame un color")).toEqual([]);
    await app.close();
  });

  it("protege borrado total con confirmación fuerte", async () => {
    const repository = new Repository();
    await repository.upsert("default-installation", draft("uno", "1"));
    const app = Fastify();
    await memoryRoutes(app, new MemoryService(repository), settings());
    let deleteAllContentType: string | undefined;
    app.addHook("onRequest", async (request) => {
      if (request.method === "DELETE" && request.url === "/memory") {
        deleteAllContentType = request.headers["content-type"];
      }
    });
    expect((await app.inject({ method: "DELETE", url: "/memory", payload: {} })).statusCode).toBe(400);
    const deleted = await app.inject({
      method: "DELETE", url: "/memory", payload: { confirmation: "BORRAR TODA MI MEMORIA" },
    });
    expect(deleted.json()).toEqual({ deleted: 1 });
    expect(deleteAllContentType).toContain("application/json");
    await app.close();
  });

  it("persiste toggle de sugerencias y parte desactivado", async () => {
    let enabled = false;
    const store = {
      getEnabled: async () => enabled,
      setEnabled: async (value: boolean) => (enabled = value),
    };
    const app = Fastify();
    await memoryRoutes(app, new MemoryService(new Repository()), store);
    expect((await app.inject({ method: "GET", url: "/memory/settings" })).json())
      .toEqual({ memorySuggestionsEnabled: false });
    expect((await app.inject({
      method: "PATCH", url: "/memory/settings", payload: { memorySuggestionsEnabled: true },
    })).json()).toEqual({ memorySuggestionsEnabled: true });
    await app.close();
  });
});

const settings = () => ({ getEnabled: async () => false, setEnabled: async (value: boolean) => value });
const draft = (key: string, value: string): MemoryDraft => ({
  key, normalizedKey: key, value, category: "general",
});

class Repository implements MemoryRepository {
  private records: Array<MemoryRecord & { deleted?: boolean }> = [];
  private id = 1;
  async upsert(scope: string, value: MemoryDraft) {
    const existing = this.records.find((item) => item.scope === scope && item.normalizedKey === value.normalizedKey && !item.deleted);
    if (existing) {
      Object.assign(existing, value);
      return { record: existing, created: false };
    }
    const record = { id: this.id++, scope, ...value, createdAt: new Date().toISOString(), updatedAt: new Date().toISOString() };
    this.records.push(record);
    return { record, created: true };
  }
  async list(scope: string, limit = 200) { return this.records.filter((item) => item.scope === scope && !item.deleted).slice(0, limit); }
  async softDelete(scope: string, id: number) {
    const item = this.records.find((value) => value.scope === scope && value.id === id && !value.deleted);
    if (!item) return false;
    item.deleted = true;
    return true;
  }
  async updateValue(scope: string, id: number, value: string) {
    const item = this.records.find((record) => record.scope === scope && record.id === id && !record.deleted);
    if (!item) return null;
    item.value = value;
    item.updatedAt = new Date().toISOString();
    return item;
  }
  async softDeleteAll(scope: string) {
    let count = 0;
    for (const item of this.records) if (item.scope === scope && !item.deleted) { item.deleted = true; count++; }
    return count;
  }
}
