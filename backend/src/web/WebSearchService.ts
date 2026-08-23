import { TavilyWebSearchProvider } from "./TavilyWebSearchProvider.js";
import type { WebSearchProvider } from "./WebSearchProvider.js";
import { WebSearchError, type WebSearchRequest, type WebSearchResponse } from "./WebSearchModels.js";
import { WebSearchUsageTracker } from "./WebSearchUsageTracker.js";

export interface WebSearchCapability { search(request: WebSearchRequest): Promise<WebSearchResponse>; }
type CacheEntry = { expiresAt: number; response: WebSearchResponse };

export class WebSearchService implements WebSearchCapability {
  private readonly cache = new Map<string, CacheEntry>();
  constructor(
    private readonly provider: WebSearchProvider = new TavilyWebSearchProvider(),
    private readonly usage = new WebSearchUsageTracker(undefined, provider.name),
    private readonly timeoutMs = 7_000,
    private readonly now: () => number = Date.now,
  ) {}

  async search(request: WebSearchRequest): Promise<WebSearchResponse> {
    const normalized = normalizeRequest(request);
    const key = `${normalized.topic}:${normalized.query.toLocaleLowerCase("es")}`;
    const cached = this.cache.get(key);
    if (cached && cached.expiresAt > this.now()) {
      this.usage.recordCacheHit();
      return { ...cached.response, cacheHit: true };
    }
    if (!this.usage.canRequest()) throw new WebSearchError("DAILY_LIMIT", "Daily web search limit reached");
    this.usage.recordRequest();
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), this.timeoutMs);
    try {
      const results = await this.provider.search(normalized, controller.signal);
      const response = { query: normalized.query, results: results.slice(0, 5), searchedAt: new Date(this.now()).toISOString(), provider: this.provider.name, cacheHit: false };
      this.putCache(key, response, ttlFor(normalized));
      return response;
    } catch (error) {
      this.usage.recordError();
      if (controller.signal.aborted || (error as Error).name === "AbortError") throw new WebSearchError("TIMEOUT", "Web search timed out");
      if (error instanceof WebSearchError) throw error;
      throw new WebSearchError("PROVIDER_ERROR", "Web search provider failed");
    } finally { clearTimeout(timer); }
  }

  private putCache(key: string, response: WebSearchResponse, ttl: number): void {
    this.cache.delete(key);
    while (this.cache.size >= 100) this.cache.delete(this.cache.keys().next().value as string);
    this.cache.set(key, { response, expiresAt: this.now() + ttl });
  }
}

function normalizeRequest(request: WebSearchRequest): WebSearchRequest {
  const query = request.query.replace(/[\u0000-\u001f\u007f]/g, " ").replace(/\s+/g, " ").trim().slice(0, 200);
  if (query.length < 2) throw new WebSearchError("PROVIDER_ERROR", "Invalid web search query");
  return { query, topic: request.topic, maxResults: Math.min(Math.max(request.maxResults ?? 5, 1), 5) };
}
function ttlFor(request: WebSearchRequest): number {
  if (request.topic === "NEWS" || /\b(hoy|ayer|noticias?)\b/iu.test(request.query)) return 7 * 60_000;
  if (/\b(precio|actual|ahora|cotizaci[oó]n|marcador)\b/iu.test(request.query)) return 10 * 60_000;
  return 45 * 60_000;
}
