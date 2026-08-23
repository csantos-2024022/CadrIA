import { TavilyWebSearchProvider } from "../src/web/TavilyWebSearchProvider.js";
import { jest } from "@jest/globals";

describe("TavilyWebSearchProvider", () => {
  const originalFetch = global.fetch;
  afterEach(() => { global.fetch = originalFetch; });

  test("rechaza configuración ausente sin red", async () => {
    const provider = new TavilyWebSearchProvider("");
    await expect(provider.search({ query: "tema", topic: "GENERAL" }, new AbortController().signal)).rejects.toMatchObject({ code: "NOT_CONFIGURED" });
  });
  test("normaliza cinco resultados y descarta URLs no HTTPS", async () => {
    global.fetch = jest.fn(async () => ({ ok: true, json: async () => ({ results: [
      { title: "Seguro", url: "https://example.com/x", content: "texto" },
      { title: "Inseguro", url: "http://example.com/x", content: "texto" },
      { title: "Script", url: "javascript:alert(1)", content: "texto" },
    ] }) })) as unknown as typeof fetch;
    const results = await new TavilyWebSearchProvider("test").search({ query: "tema", topic: "GENERAL" }, new AbortController().signal);
    expect(results).toEqual([{ title: "Seguro", url: "https://example.com/x", snippet: "texto", source: "example.com", publishedAt: undefined }]);
  });
});
