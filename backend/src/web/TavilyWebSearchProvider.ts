import type { WebSearchProvider } from "./WebSearchProvider.js";
import type { WebSearchRequest, WebSearchResult } from "./WebSearchModels.js";
import { WebSearchError } from "./WebSearchModels.js";

type TavilyResult = { title?: unknown; url?: unknown; content?: unknown; published_date?: unknown };

export class TavilyWebSearchProvider implements WebSearchProvider {
  readonly name = "tavily";

  constructor(
    private readonly apiKey = process.env.WEB_SEARCH_API_KEY?.trim(),
    private readonly endpoint = "https://api.tavily.com/search",
  ) {}

  async search(request: WebSearchRequest, signal: AbortSignal): Promise<WebSearchResult[]> {
    if (!this.apiKey) throw new WebSearchError("NOT_CONFIGURED", "Web search is not configured");
    const response = await fetch(this.endpoint, {
      method: "POST",
      signal,
      headers: { Authorization: `Bearer ${this.apiKey}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        query: request.query,
        topic: request.topic === "NEWS" ? "news" : "general",
        search_depth: "basic",
        max_results: Math.min(request.maxResults ?? 5, 5),
        include_answer: false,
        include_raw_content: false,
        include_images: false,
      }),
    });
    if (!response.ok) throw new WebSearchError("PROVIDER_ERROR", `Web provider returned ${response.status}`);
    const body = await response.json() as { results?: TavilyResult[] };
    return (body.results ?? []).flatMap(normalizeResult).slice(0, 5);
  }
}

function normalizeResult(value: TavilyResult): WebSearchResult[] {
  if (typeof value.url !== "string" || typeof value.title !== "string") return [];
  try {
    const url = new URL(value.url);
    if (url.protocol !== "https:") return [];
    const snippet = typeof value.content === "string" ? value.content.trim().slice(0, 1_500) : "";
    const publishedAt = typeof value.published_date === "string" ? value.published_date.slice(0, 40) : undefined;
    return [{
      title: value.title.trim().slice(0, 300), url: url.toString(), snippet,
      source: url.hostname.replace(/^www\./, ""), publishedAt,
    }];
  } catch {
    return [];
  }
}
