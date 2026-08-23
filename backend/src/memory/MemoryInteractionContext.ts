import type { MemoryDraft } from "./MemoryModels.js";
import type { MemoryService } from "./MemoryService.js";
import type { MemorySuggestionEngine } from "./MemorySuggestionEngine.js";

export type MemoryInteractionResult = { reply: string; awaitingFollowUp: boolean };
type Pending =
  | { type: "DELETE_ALL"; expiresAt: number }
  | { type: "SUGGESTION"; draft: MemoryDraft; expiresAt: number };

export class MemoryInteractionContext {
  private pending?: Pending;

  constructor(
    private readonly service: Pick<MemoryService, "deleteAll" | "saveDraft">,
    private readonly suggestions: Pick<MemorySuggestionEngine, "reject">,
    private readonly now: () => number = Date.now,
    private readonly ttlMs = 2 * 60 * 1000,
  ) {}

  beginDeleteAll(reply: string): MemoryInteractionResult {
    this.pending = { type: "DELETE_ALL", expiresAt: this.now() + this.ttlMs };
    return { reply, awaitingFollowUp: true };
  }

  beginSuggestion(draft: MemoryDraft, prompt: string): MemoryInteractionResult {
    this.pending = { type: "SUGGESTION", draft, expiresAt: this.now() + this.ttlMs };
    return { reply: prompt, awaitingFollowUp: true };
  }

  async handle(rawAnswer: string): Promise<MemoryInteractionResult | undefined> {
    const pending = this.pending;
    if (!pending) return undefined;
    if (pending.expiresAt <= this.now()) {
      this.pending = undefined;
      return undefined;
    }
    const answer = normalize(rawAnswer);
    if (/^(?:no|cancelar|cancela|mejor no)$/u.test(answer)) {
      if (pending.type === "SUGGESTION") this.suggestions.reject(pending.draft.normalizedKey);
      this.pending = undefined;
      return { reply: "De acuerdo.", awaitingFollowUp: false };
    }
    if (pending.type === "DELETE_ALL") {
      if (answer !== "si borra todo") {
        return { reply: "Para confirmar, di: sí, borra todo.", awaitingFollowUp: true };
      }
      this.pending = undefined;
      await this.service.deleteAll();
      return { reply: "Listo, borré todos mis recuerdos guardados sobre ti.", awaitingFollowUp: false };
    }
    if (!/^(?:si|recuerdalo|guardalo|de acuerdo)$/u.test(answer)) {
      return { reply: "Dime sí para guardarlo o no para descartarlo.", awaitingFollowUp: true };
    }
    this.pending = undefined;
    await this.service.saveDraft(pending.draft);
    return { reply: "Lo recordaré.", awaitingFollowUp: false };
  }
}

const normalize = (value: string) => value.normalize("NFD").replace(/[\u0300-\u036f]/g, "")
  .toLocaleLowerCase("es").replace(/[^a-z0-9]+/g, " ").trim().replace(/\s+/g, " ");
