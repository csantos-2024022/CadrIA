import { normalizeMemoryKey } from "./MemoryCommandParser.js";
import type { MemoryDraft } from "./MemoryModels.js";
import type { MemoryService } from "./MemoryService.js";
import type { MemorySettingsStore } from "./MemorySettingsRepository.js";
import { MemorySettingsRepository } from "./MemorySettingsRepository.js";
import { MemorySafetyPolicy } from "./MemorySafetyPolicy.js";

export type MemorySuggestion = { draft: MemoryDraft; conflict: boolean; prompt: string };

export class MemorySuggestionEngine {
  private lastSuggestionAt = 0;
  private readonly rejectedUntil = new Map<string, number>();

  constructor(
    private readonly memoryService: Pick<MemoryService, "listActive">,
    private readonly settings: MemorySettingsStore = new MemorySettingsRepository(),
    private readonly safety = new MemorySafetyPolicy(),
    private readonly now: () => number = Date.now,
    private readonly cooldownMs = 10 * 60 * 1000,
  ) {}

  async suggest(message: string): Promise<MemorySuggestion | null> {
    if (!await this.settings.getEnabled()) return null;
    if (this.now() - this.lastSuggestionAt < this.cooldownMs) return null;
    const draft = parseCandidate(message);
    if (!draft || !this.safety.canStore(draft)) return null;
    if ((this.rejectedUntil.get(draft.normalizedKey) ?? 0) > this.now()) return null;
    const existing = (await this.memoryService.listActive()).find(
      (memory) => memory.normalizedKey === draft.normalizedKey,
    );
    if (existing?.value.localeCompare(draft.value, "es", { sensitivity: "base" }) === 0) return null;
    this.lastSuggestionAt = this.now();
    const conflict = Boolean(existing);
    return {
      draft,
      conflict,
      prompt: conflict
        ? `Recuerdo un valor diferente para ${draft.key}. ¿Quieres que lo cambie a ${draft.value}?`
        : `¿Quieres que recuerde que ${suggestionFact(draft)}?`,
    };
  }

  reject(normalizedKey: string): void {
    this.rejectedUntil.set(normalizedKey, this.now() + 24 * 60 * 60 * 1000);
  }
}

function parseCandidate(raw: string): MemoryDraft | null {
  const message = raw.trim().replace(/[.!?]+$/u, "").trim();
  if (/\b(?:hambre|cansad[oa]|sueno|calor|frio)\b/iu.test(message)) return null;
  let match = message.match(/^(?:(siempre|[uú]ltimamente)\s+)?prefiero(?:\s+usar)?\s+(?:(el|la)\s+)?(.+)$/iu);
  if (match) {
    const value = match[3].trim();
    const isRecentColor = Boolean(match[1]?.toLocaleLowerCase("es").startsWith("última") || match[1]?.startsWith("Ultima")) &&
      /^(?:rojo|azul|morado|verde|amarillo|negro|blanco|rosa|naranja|gris)$/iu.test(value);
    return draft(isRecentColor ? "color favorito" : value, value, "preference");
  }
  match = message.match(/^siempre\s+uso\s+(.+)$/iu);
  if (match) return draft("configuración preferida", match[1], "preference");
  match = message.match(/^mi\s+(perro|perra|gato|gata|mascota)\s+se\s+llama\s+(.+)$/iu);
  if (match) return draft(match[1], match[2], "pet");
  match = message.match(/^mi\s+proyecto\s+se\s+llama\s+(.+)$/iu);
  if (match) return draft("proyecto", match[1], "project");
  return null;
}

function draft(key: string, value: string, category: MemoryDraft["category"]): MemoryDraft | null {
  const cleanKey = key.trim();
  const cleanValue = value.trim();
  if (!cleanKey || !cleanValue || cleanKey.length > 120 || cleanValue.length > 1_000) return null;
  return { key: cleanKey, normalizedKey: normalizeMemoryKey(cleanKey), value: cleanValue, category };
}

function suggestionFact(memory: MemoryDraft): string {
  if (memory.category === "preference") return `prefieres ${memory.value}`;
  if (memory.category === "pet") return `${memory.key} se llama ${memory.value}`;
  return `${memory.key} es ${memory.value}`;
}
