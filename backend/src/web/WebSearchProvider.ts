import type { WebSearchRequest, WebSearchResult } from "./WebSearchModels.js";

export interface WebSearchProvider {
  readonly name: string;
  search(request: WebSearchRequest, signal: AbortSignal): Promise<WebSearchResult[]>;
}
