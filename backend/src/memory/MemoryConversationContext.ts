import { normalizeSpanish } from "../agent/spanishNormalizer.js";
import type { MemoryRecord } from "./MemoryModels.js";

type Reference =
  | { kind: "memory"; memory: MemoryRecord; updatedAt: number }
  | { kind: "explicit"; label: string; category: "project" | "general"; updatedAt: number };

export class MemoryConversationContext {
  private reference?: Reference;

  constructor(private readonly ttlMs = 3 * 60_000, private readonly now = Date.now) {}

  observe(message: string): boolean {
    const match = message.trim().match(/^(?:ahora\s+)?estoy\s+hablando\s+de\s+(.+?)[.!?]*$/iu);
    if (!match) return false;
    const label = match[1].trim().slice(0, 120);
    if (!label) return false;
    this.reference = {
      kind: "explicit", label,
      category: /\bproyecto\b/iu.test(message) ? "project" : "general",
      updatedAt: this.now(),
    };
    return true;
  }

  remember(memory: MemoryRecord): void {
    this.reference = { kind: "memory", memory, updatedAt: this.now() };
  }

  relevantMemory(message: string): MemoryRecord[] | null {
    const current = this.current();
    if (!current || !isReference(message)) return null;
    return current.kind === "memory" ? [current.memory] : [];
  }

  prompt(message: string): string {
    const current = this.current();
    if (!current || current.kind !== "explicit" || !isReference(message)) return "";
    return `\n\n[REFERENCIA CONVERSACIONAL VIGENTE]\n${current.category}: ${JSON.stringify(current.label)}\n` +
      "[FIN DE REFERENCIA]\nLa referencia proviene de un turno reciente y tiene prioridad sobre recuerdos antiguos.";
  }

  private current(): Reference | undefined {
    if (this.reference && this.now() - this.reference.updatedAt >= this.ttlMs) this.reference = undefined;
    return this.reference;
  }
}

function isReference(message: string): boolean {
  const normalized = normalizeSpanish(message);
  return /\b(?:mi|este|ese) proyecto\b/u.test(normalized) ||
    /\b(?:el|ella|este|ese)\b/u.test(normalized) ||
    /\b(?:de el|sobre el)\b/u.test(normalized);
}
