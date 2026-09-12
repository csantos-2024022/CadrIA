import { describe, expect, it } from "@jest/globals";
import { MemoryService } from "../src/memory/MemoryService.js";
import type { MemoryDraft, MemoryRecord } from "../src/memory/MemoryModels.js";
import type { MemoryRepository } from "../src/memory/MemoryRepository.js";

describe("MemoryService", () => {
  it("perfil V1.1 reutiliza CRUD y claves estables sin duplicar preferencias", async () => {
    const service = new MemoryService(new InMemoryRepository());
    await service.route("Recuerda que puedes llamarme Cristian");
    expect((await service.listActive())[0]).toMatchObject({ key: "nombre preferido", value: "Cristian", category: "person" });
    await service.route("Quiero que recuerdes que mi nombre preferido es Chris");
    expect(await service.listActive()).toHaveLength(1);
    expect((await service.listActive())[0].value).toBe("Chris");
    await service.route("Prefiero respuestas cortas");
    await service.route("Prefiero respuestas detalladas");
    expect(await service.listActive()).toHaveLength(2);
    await service.route("Recuerda que mi aplicación de música favorita es YouTube Music");
    await service.route("Recuerda que prefiero Spotify");
    expect(await service.listActive()).toHaveLength(3);
    const name = (await service.listActive())[0];
    await service.updateValue(name.id, "Cristian");
    expect((await service.listActive())[0].value).toBe("Cristian");
    expect(await service.deleteById(name.id)).toBe(true);
    expect(await service.listActive()).toHaveLength(2);
  });
  it("guarda actualiza consulta y elimina nombres naturales sin duplicarlos", async () => {
    const service = new MemoryService(new InMemoryRepository());
    for (const command of [
      "Recuerda que me llamo Cristian",
      "Recuerda que mi nombre es Cristian",
      "Recuerda que puedes llamarme Cristian",
      "Quiero que recuerdes que me llamo Cristian",
    ]) await service.route(command);
    expect(await service.listActive()).toHaveLength(1);
    expect((await service.route("¿Cómo me llamo?")).reply).toBe("Te llamas Cristian.");
    expect((await service.route("Recuerda que mi nombre es Chris")).reply).toBe("Listo, ahora recordaré que puedo llamarte Chris.");
    expect(await service.listActive()).toHaveLength(1);
    expect((await service.route("Olvida mi nombre")).reply).toBe("Listo, lo olvidé.");
    expect((await service.route("¿Cuál es mi nombre?")).reply).toBe("No tengo nada guardado sobre eso.");
  });
  it("perfil no guarda afirmaciones implicitas y rechaza secretos", async () => {
    const service = new MemoryService(new InMemoryRepository());
    expect((await service.route("Mi proyecto principal se llama CadrIA")).handled).toBe(false);
    await service.route("Recuerda que puedes llamarme token secreto");
    await service.route("Recuerda que mi proyecto principal es sk-abcdefghijklmnopqrstuvwxyz123456");
    expect(await service.listActive()).toHaveLength(0);
  });
  it("guarda consulta actualiza y elimina una memoria estructurada", async () => {
    const repository = new InMemoryRepository();
    const service = new MemoryService(repository);
    expect(await service.route("recuerda que mi color favorito es el morado"))
      .toEqual({ handled: true, reply: "Lo recordaré." });
    expect((await service.route("¿cuál es mi color favorito?")).reply).toBe("Tu color favorito es el morado.");

    expect((await service.route("recuerda que ahora mi color favorito es azul")).reply)
      .toBe("Listo, ahora recordaré que tu color favorito es azul.");
    expect(repository.records).toHaveLength(1);
    expect(repository.records[0].value).toBe("azul");

    expect((await service.route("olvida mi color favorito")).reply).toBe("Listo, lo olvidé.");
    expect((await service.route("¿cuál es mi color favorito?")).reply)
      .toBe("No tengo nada guardado sobre eso.");
  });

  it("consulta nombres y preferencias con respuestas naturales", async () => {
    const service = new MemoryService(new InMemoryRepository());
    await service.route("recuerda que mi perro se llama Max");
    await service.route("recuerda que prefiero YouTube Music");
    expect((await service.route("¿cómo se llama mi perro?")).reply).toBe("Tu perro se llama Max.");
    expect((await service.route("¿qué tengo guardado sobre YouTube Music?")).reply)
      .toBe("Recuerdo que prefieres YouTube Music.");
    expect((await service.route("¿qué aplicación de música prefiero?")).reply)
      .toBe("Recuerdo que prefieres YouTube Music.");
  });

  it("actualiza una preferencia musical explícita sin crear dos decisiones", async () => {
    const repository = new InMemoryRepository();
    const service = new MemoryService(repository);
    await service.route("recuerda que prefiero YouTube Music");
    await service.route("ahora prefiero Spotify");
    expect(repository.records.filter((record) => !record.deletedAt)).toHaveLength(1);
    expect((await service.route("qué aplicación de música prefiero")).reply)
      .toBe("Recuerdo que prefieres Spotify.");
  });

  it("no selecciona ni borra una coincidencia ambigua", async () => {
    const repository = new InMemoryRepository();
    const service = new MemoryService(repository);
    await service.route("recuerda que mi color favorito es morado");
    await service.route("recuerda que mi color favorito de camisa es azul");
    expect((await service.route("qué recuerdas sobre color")).reply).toContain("más de un recuerdo");
    expect((await service.route("olvida color")).reply).toContain("más de un recuerdo");
    expect(repository.records.filter((record) => !record.deletedAt)).toHaveLength(2);
  });

  it("persiste entre instancias del servicio cuando comparten repository", async () => {
    const repository = new InMemoryRepository();
    await new MemoryService(repository).route("recuerda que mi perro se llama Max");
    expect((await new MemoryService(repository).route("cómo se llama mi perro")).reply)
      .toBe("Tu perro se llama Max.");
  });

  it("no finge éxito cuando falla el repository", async () => {
    const failing: MemoryRepository = {
      upsert: async () => { throw new Error("db down"); },
      list: async () => { throw new Error("db down"); },
      softDelete: async () => { throw new Error("db down"); },
      updateValue: async () => { throw new Error("db down"); },
      softDeleteAll: async () => { throw new Error("db down"); },
    };
    expect((await new MemoryService(failing).route("recuerda que mi color favorito es morado")).reply)
      .toBe("No pude guardar eso ahora.");
    expect((await new MemoryService(failing).route("cuál es mi color favorito")).reply)
      .toBe("No pude revisar mi memoria ahora.");
  });

  it("rechaza contraseñas antes de persistir", async () => {
    const repository = new InMemoryRepository();
    expect((await new MemoryService(repository).route("recuerda que mi contraseña es abc123")).reply)
      .toBe("Prefiero no guardar contraseñas o credenciales.");
    expect(repository.records).toHaveLength(0);
  });

  it("resume recuerdos por voz y nunca borra todo sin confirmación", async () => {
    const repository = new InMemoryRepository();
    const service = new MemoryService(repository);
    await service.route("recuerda que mi color favorito es morado");
    await service.route("recuerda que mi perro se llama Max");
    const summary = await service.route("qué recuerdas de mí");
    expect(summary.reply).toContain("color favorito");
    expect(summary.reply).toContain("perro se llama Max");
    const deletion = await service.route("borra toda mi memoria");
    expect(deletion.confirmation).toEqual({ type: "DELETE_ALL" });
    expect(repository.records.filter((record) => !record.deletedAt)).toHaveLength(2);
  });
});

class InMemoryRepository implements MemoryRepository {
  records: Array<MemoryRecord & { deletedAt?: string }> = [];
  private nextId = 1;

  async upsert(scope: string, draft: MemoryDraft) {
    const existing = this.records.find((record) => record.scope === scope &&
      record.normalizedKey === draft.normalizedKey && !record.deletedAt);
    if (existing) {
      Object.assign(existing, draft, { updatedAt: new Date().toISOString() });
      return { record: existing, created: false };
    }
    const now = new Date().toISOString();
    const record: MemoryRecord = { id: this.nextId++, scope, ...draft, createdAt: now, updatedAt: now };
    this.records.push(record);
    return { record, created: true };
  }
  async list(scope: string, limit = 200) {
    return this.records.filter((record) => record.scope === scope && !record.deletedAt).slice(0, limit);
  }
  async softDelete(scope: string, id: number) {
    const record = this.records.find((item) => item.scope === scope && item.id === id && !item.deletedAt);
    if (!record) return false;
    record.deletedAt = new Date().toISOString();
    return true;
  }
  async updateValue(scope: string, id: number, value: string) {
    const record = this.records.find((item) => item.scope === scope && item.id === id && !item.deletedAt);
    if (!record) return null;
    record.value = value;
    record.updatedAt = new Date().toISOString();
    return record;
  }
  async softDeleteAll(scope: string) {
    let count = 0;
    for (const record of this.records) {
      if (record.scope === scope && !record.deletedAt) {
        record.deletedAt = new Date().toISOString();
        count++;
      }
    }
    return count;
  }
}
