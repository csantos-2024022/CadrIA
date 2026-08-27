export type InteractionDomain = "CALENDAR" | "WEB" | "CONTACTS" | "NOTIFICATIONS" | "MEDIA" | "REMINDERS";
export type ContextEntity = { id: string; label: string; detail?: string };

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
  constructor(private readonly ttlMs = 3 * 60_000, private readonly now = Date.now) {}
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
  clear(): void { this.value = undefined; }
}
