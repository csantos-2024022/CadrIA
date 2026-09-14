export type InteractionDomain = "CALENDAR" | "WEB" | "CONTACTS" | "NOTIFICATIONS" | "MEDIA" | "MUSIC" | "REMINDERS" | "SCHEDULED_ACTIONS" | "SMART_REPLIES";
export type ContextEntity = { id: string; label: string; detail?: string; type?: "SONG" | "ARTIST" | "WEB_RESULT" | "EVENT" | "CONTACT" | "PLACE" | "CONVERSATION" };
export type ConversationTurn = { user: string; assistant: string; updatedAt: number };

export type InteractionSnapshot = {
  domain: InteractionDomain;
  selected?: ContextEntity;
  recent: ContextEntity[];
  relevantDate?: string;
  topic?: string;
  pending?: Record<string, string>;
  updatedAt: number;
};

/** Contexto mínimo, efímero y no persistente. Nunca almacena historiales completos. */
export class InteractionContext {
  private value?: InteractionSnapshot;
  private turns: ConversationTurn[] = [];
  constructor(private readonly ttlMs = 3 * 60_000, private readonly now = Date.now, private readonly conversationTtlMs = 60_000) {}
  set(value: Omit<InteractionSnapshot, "updatedAt">): void { this.value = { ...value, recent: value.recent.slice(0, 5), updatedAt: this.now() }; }
  get(domain?: InteractionDomain): InteractionSnapshot | undefined {
    if (!this.value) return undefined;
    if (this.now() - this.value.updatedAt >= this.ttlMs) { this.value = undefined; return undefined; }
    if (domain && this.value.domain !== domain) return undefined;
    this.value.updatedAt = this.now();
    return this.value;
  }
  select(index: number): ContextEntity | undefined {
    const current = this.get(); const selected = index < 0 ? current?.recent.at(index) : current?.recent[index];
    if (current && selected) this.value = { ...current, selected, updatedAt: this.now() };
    return selected;
  }
  selectEntity(entity: ContextEntity): ContextEntity | undefined {
    const current = this.get();
    const selected = current?.recent.find(candidate => candidate.id === entity.id);
    if (current && selected) this.value = { ...current, selected, updatedAt: this.now() };
    return selected;
  }
  clear(): void { this.value = undefined; }
  rememberTurn(user: string, assistant: string): void {
    const compact = { user: user.trim().slice(0, 500), assistant: assistant.trim().slice(0, 700), updatedAt: this.now() };
    if (!compact.user || !compact.assistant) return;
    this.turns = [...this.conversationHistory(), compact].slice(-4);
  }
  conversationHistory(): ConversationTurn[] {
    const cutoff = this.now() - this.conversationTtlMs;
    this.turns = this.turns.filter(turn => turn.updatedAt > cutoff);
    return [...this.turns];
  }
  clearConversation(): void { this.turns = []; }
}
