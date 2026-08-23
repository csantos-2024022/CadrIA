import { WebSearchService } from "../src/web/WebSearchService.js";
import { WebSearchError } from "../src/web/WebSearchModels.js";
import type { WebSearchProvider } from "../src/web/WebSearchProvider.js";
import { WebSearchUsageTracker } from "../src/web/WebSearchUsageTracker.js";

const result = { title: "Fuente", url: "https://example.com/a", snippet: "Dato", source: "example.com" };

class Provider implements WebSearchProvider {
  readonly name = "test"; calls = 0;
  constructor(private readonly behavior: "ok" | "error" | "wait" = "ok") {}
  async search(_: never, signal: AbortSignal) {
    this.calls++;
    if (this.behavior === "error") throw new Error("private provider detail");
    if (this.behavior === "wait") return new Promise<typeof result[]>((_, reject) => signal.addEventListener("abort", () => reject(Object.assign(new Error(), { name: "AbortError" }))));
    return [result];
  }
}

describe("WebSearchService", () => {
  test("cachea éxitos y marca cache hit", async () => {
    const provider = new Provider(); const service = new WebSearchService(provider);
    expect((await service.search({ query: "tema", topic: "GENERAL" })).cacheHit).toBe(false);
    expect((await service.search({ query: "tema", topic: "GENERAL" })).cacheHit).toBe(true);
    expect(provider.calls).toBe(1);
  });
  test("expira según TTL", async () => {
    let now = 0; const provider = new Provider(); const service = new WebSearchService(provider, new WebSearchUsageTracker(10), 100, () => now);
    await service.search({ query: "noticias hoy", topic: "NEWS" }); now = 8 * 60_000;
    await service.search({ query: "noticias hoy", topic: "NEWS" }); expect(provider.calls).toBe(2);
  });
  test("impone límite diario sin guardar consultas", async () => {
    const service = new WebSearchService(new Provider(), new WebSearchUsageTracker(1));
    await service.search({ query: "uno", topic: "GENERAL" });
    await expect(service.search({ query: "dos", topic: "GENERAL" })).rejects.toMatchObject({ code: "DAILY_LIMIT" });
  });
  test("convierte timeout en error estable", async () => {
    const service = new WebSearchService(new Provider("wait"), new WebSearchUsageTracker(3), 5);
    await expect(service.search({ query: "tema", topic: "GENERAL" })).rejects.toMatchObject({ code: "TIMEOUT" });
  });
  test("no filtra detalles de fallo del proveedor", async () => {
    const service = new WebSearchService(new Provider("error"));
    await expect(service.search({ query: "tema", topic: "GENERAL" })).rejects.toEqual(new WebSearchError("PROVIDER_ERROR", "Web search provider failed"));
  });
});
