export type WebUsageSnapshot = { date: string; provider: string; requests: number; errors: number; cacheHits: number };

export class WebSearchUsageTracker {
  private snapshot: WebUsageSnapshot;
  constructor(readonly dailyLimit = parseLimit(process.env.WEB_SEARCH_DAILY_LIMIT), provider = "unknown") {
    this.snapshot = { date: localDate(), provider, requests: 0, errors: 0, cacheHits: 0 };
  }

  canRequest(): boolean { this.rollover(); return this.snapshot.requests < this.dailyLimit; }
  recordRequest(): void { this.rollover(); this.snapshot.requests++; }
  recordError(): void { this.rollover(); this.snapshot.errors++; }
  recordCacheHit(): void { this.rollover(); this.snapshot.cacheHits++; }
  getSnapshot(): WebUsageSnapshot { this.rollover(); return { ...this.snapshot }; }
  private rollover(): void {
    const date = localDate();
    if (date !== this.snapshot.date) this.snapshot = { ...this.snapshot, date, requests: 0, errors: 0, cacheHits: 0 };
  }
}

function localDate(): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "America/Guatemala" }).format(new Date());
}
function parseLimit(raw: string | undefined): number {
  const value = Number(raw);
  return Number.isInteger(value) && value > 0 && value <= 10_000 ? value : 30;
}
