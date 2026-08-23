export type WebSearchTopic = "GENERAL" | "NEWS";

export type WebSearchRequest = {
  query: string;
  topic: WebSearchTopic;
  maxResults?: number;
};

export type WebSearchResult = {
  title: string;
  url: string;
  snippet: string;
  source: string;
  publishedAt?: string;
};

export type WebSource = Pick<WebSearchResult, "title" | "url"> & { domain: string };

export type WebSearchResponse = {
  query: string;
  results: WebSearchResult[];
  searchedAt: string;
  provider: string;
  cacheHit: boolean;
};

export type WebSearchDecision = {
  query: string;
  topic: WebSearchTopic;
  needsLocation?: boolean;
};

export type WebSearchErrorCode = "NOT_CONFIGURED" | "DAILY_LIMIT" | "TIMEOUT" | "PROVIDER_ERROR";

export class WebSearchError extends Error {
  constructor(public readonly code: WebSearchErrorCode, message: string) {
    super(message);
    this.name = "WebSearchError";
  }
}
