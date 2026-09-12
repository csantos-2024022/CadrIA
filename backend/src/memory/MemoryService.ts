import type { MemoryCommand, MemoryDraft, MemoryRecord, MemoryRouteResult } from "./MemoryModels.js";
import { DEFAULT_MEMORY_SCOPE } from "./MemoryModels.js";
import type { MemoryRepository } from "./MemoryRepository.js";
import { PostgresMemoryRepository } from "./MemoryRepository.js";
import { isExplicitMemoryIntent, parseMemoryCommand } from "./MemoryCommandParser.js";
import { MemorySafetyPolicy } from "./MemorySafetyPolicy.js";

export class MemoryService {
  constructor(
    private readonly repository: MemoryRepository = new PostgresMemoryRepository(),
    private readonly scope = DEFAULT_MEMORY_SCOPE,
    private readonly safetyPolicy = new MemorySafetyPolicy(),
  ) {}

  async route(message: string): Promise<MemoryRouteResult> {
    const command = parseMemoryCommand(message);
    if (!command) return isExplicitMemoryIntent(message)
      ? { handled: true, reply: "No pude identificar con claridad qué quieres que recuerde." }
      : { handled: false };
    try {
      return await this.execute(command);
    } catch {
      return {
        handled: true,
        reply: command.type === "SAVE" ? "No pude guardar eso ahora." :
          command.type === "QUERY" ? "No pude revisar mi memoria ahora." : "No pude olvidar eso ahora.",
      };
    }
  }

  async findRelevant(query: string, limit = 5): Promise<MemoryRecord[]> {
    const command = parseMemoryCommand(`qué recuerdas sobre ${query}`);
    if (!command || command.type !== "QUERY") return [];
    return this.match(command.normalizedQuery, await this.repository.list(this.scope), limit);
  }

  private async execute(command: MemoryCommand): Promise<MemoryRouteResult> {
    if (command.type === "DELETE_ALL_REQUEST") {
      return {
        handled: true,
        reply: "Esto eliminará todos mis recuerdos guardados sobre ti. ¿Quieres continuar? Di: sí, borra todo.",
        confirmation: { type: "DELETE_ALL" },
      };
    }
    if (command.type === "LIST") {
      const memories = await this.repository.list(this.scope, 6);
      if (!memories.length) return { handled: true, reply: "No tengo recuerdos guardados sobre ti." };
      const shown = memories.slice(0, 5).map(summaryFact).join("; ");
      const suffix = memories.length > 5 ? " Puedes ver el resto en Memoria." : "";
      return { handled: true, reply: `Recuerdo: ${shown}.${suffix}` };
    }
    if (command.type === "SAVE") {
      if (!this.safetyPolicy.canStore(command.draft)) {
        return { handled: true, reply: "Prefiero no guardar contraseñas o credenciales." };
      }
      const saved = await this.repository.upsert(this.scope, command.draft);
      return { handled: true, reply: saved.created ? "Lo recordaré." : updateReply(saved.record) };
    }
    const matches = this.match(command.normalizedQuery, await this.repository.list(this.scope));
    if (!matches.length) return { handled: true, reply: "No tengo nada guardado sobre eso." };
    if (matches.length > 1) return { handled: true, reply: "Encontré más de un recuerdo relacionado. Dime cuál quieres." };
    const memory = matches[0];
    if (command.type === "DELETE") {
      const deleted = await this.repository.softDelete(this.scope, memory.id);
      return { handled: true, reply: deleted ? "Listo, lo olvidé." : "No tenía nada guardado sobre eso." };
    }
    return { handled: true, reply: queryReply(memory), memory };
  }

  async listForRetrieval(limit = 200): Promise<MemoryRecord[]> {
    return this.repository.list(this.scope, limit);
  }

  async listActive(limit = 200): Promise<MemoryRecord[]> {
    return this.repository.list(this.scope, limit);
  }

  async updateValue(id: number, value: string): Promise<MemoryRecord | null> {
    const trimmed = value.trim();
    if (!trimmed || trimmed.length > 1_000) throw new Error("INVALID_VALUE");
    const existing = (await this.repository.list(this.scope)).find((memory) => memory.id === id);
    if (!existing) return null;
    if (!this.safetyPolicy.canStore({
      key: existing.key, normalizedKey: existing.normalizedKey, value: trimmed, category: existing.category,
    })) throw new Error("SENSITIVE_VALUE");
    return this.repository.updateValue(this.scope, id, trimmed);
  }

  async deleteById(id: number): Promise<boolean> {
    return this.repository.softDelete(this.scope, id);
  }

  async deleteAll(): Promise<number> {
    return this.repository.softDeleteAll(this.scope);
  }

  async saveDraft(draft: MemoryDraft): Promise<{ record: MemoryRecord; created: boolean }> {
    if (!this.safetyPolicy.canStore(draft)) throw new Error("SENSITIVE_VALUE");
    return this.repository.upsert(this.scope, draft);
  }

  private match(query: string, memories: MemoryRecord[], limit = 5): MemoryRecord[] {
    const exact = memories.filter((memory) => memory.normalizedKey === query);
    if (exact.length) return exact.slice(0, limit);
    const exactValue = memories.filter((memory) => normalizeValue(memory.value) === query);
    if (exactValue.length) return exactValue.slice(0, limit);
    if (/^(?:aplicacion de musica|musica preferida)$/u.test(query)) {
      return memories.filter((memory) => memory.category === "preference" &&
        /^(?:youtube music|spotify)$/u.test(normalizeValue(memory.value))).slice(0, limit);
    }
    const queryTokens = tokenSet(query);
    const complete = memories.filter((memory) => {
      const keyTokens = tokenSet(memory.normalizedKey);
      return [...queryTokens].every((token) => keyTokens.has(token)) ||
        [...keyTokens].every((token) => queryTokens.has(token));
    });
    return complete.slice(0, limit);
  }
}

function normalizeValue(value: string): string {
  return value.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase().trim();
}

function tokenSet(value: string): Set<string> {
  return new Set(value.split(" ").filter((token) => token.length > 1));
}

function updateReply(memory: MemoryRecord): string {
  if (memory.normalizedKey === "nombre preferido") return `Listo, ahora recordaré que puedo llamarte ${memory.value}.`;
  if (["pet", "person"].includes(memory.category)) return `Listo, ahora recordaré que ${memory.key} se llama ${memory.value}.`;
  if (memory.category === "preference") return `Listo, ahora recordaré que prefieres ${memory.value}.`;
  return `Listo, ahora recordaré que tu ${memory.key} es ${memory.value}.`;
}

function queryReply(memory: MemoryRecord): string {
  if (memory.normalizedKey === "nombre preferido") return `Te llamas ${memory.value}.`;
  if (["pet", "person"].includes(memory.category)) return `Tu ${memory.key} se llama ${memory.value}.`;
  if (memory.category === "preference") return `Recuerdo que prefieres ${memory.value}.`;
  if (/\bfavorit[oa]s?\b/iu.test(memory.key)) return `Tu ${memory.key} es el ${memory.value}.`;
  return `Tu ${memory.key} es ${memory.value}.`;
}

function summaryFact(memory: MemoryRecord): string {
  if (memory.normalizedKey === "nombre preferido") return `puedo llamarte ${memory.value}`;
  if (memory.category === "preference") return `prefieres ${memory.value}`;
  if (["pet", "person"].includes(memory.category)) return `${memory.key} se llama ${memory.value}`;
  return `${memory.key}: ${memory.value}`;
}
