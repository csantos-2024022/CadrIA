import { describe, expect, it, jest } from "@jest/globals";
import { YouTubeMusicResolver } from "../src/media/youtube/YouTubeMusicResolver.js";

const response = (items: unknown[], ok = true) => ({
  ok, status: ok ? 200 : 403, json: async () => ({ items }),
});
const item = (videoId: string, title: string, channelTitle = "Artist") => ({
  id: { videoId }, snippet: { title, channelTitle },
});

describe("YouTubeMusicResolver", () => {
  it("resuelve una coincidencia exacta oficial", async () => {
    const http = jest.fn(async () => response([
      item("d5gf9dXbPi0", "Birds of a Feather (Official Music Video)", "Billie Eilish"),
      item("AAAAAAAAAAA", "Random song"),
    ]));
    const result = await new YouTubeMusicResolver("key", http).resolve("Birds of a Feather");
    expect(result).toMatchObject({ status: "RESOLVED", videoId: "d5gf9dXbPi0" });
  });

  it("prefiere el oficial sobre un cover", async () => {
    const http = jest.fn(async () => response([
      item("BBBBBBBBBBB", "Birds of a Feather cover"),
      item("d5gf9dXbPi0", "Birds of a Feather (Official Music Video)", "Billie Eilish"),
    ]));
    expect(await new YouTubeMusicResolver("key", http).resolve("Birds of a Feather"))
      .toMatchObject({ status: "RESOLVED", videoId: "d5gf9dXbPi0" });
  });

  it("solicita confirmación entre candidatos equivalentes", async () => {
    const http = jest.fn(async () => response([
      item("AAAAAAAAAAA", "The Climb"), item("BBBBBBBBBBB", "The Climb"),
    ]));
    expect(await new YouTubeMusicResolver("key", http).resolve("The Climb"))
      .toMatchObject({ status: "NEEDS_CONFIRMATION", candidates: [{ videoId: "AAAAAAAAAAA" }, { videoId: "BBBBBBBBBBB" }] });
  });

  it("maneja resultados vacíos, key ausente, cuota y timeout", async () => {
    expect(await new YouTubeMusicResolver("key", async () => response([])).resolve("Nada"))
      .toEqual({ status: "NOT_FOUND" });
    const absent = jest.fn(async () => response([]));
    expect(await new YouTubeMusicResolver("", absent).resolve("Nada"))
      .toEqual({ status: "API_UNAVAILABLE" });
    expect(absent).not.toHaveBeenCalled();
    expect(await new YouTubeMusicResolver("key", async () => response([], false)).resolve("Nada"))
      .toEqual({ status: "API_UNAVAILABLE" });
    const timeoutHttp = (_url: string, init: { signal: AbortSignal }) => new Promise<never>((_resolve, reject) => {
      init.signal.addEventListener("abort", () => reject(new Error("timeout")));
    });
    expect(await new YouTubeMusicResolver("key", timeoutHttp, Date.now, 1_000, 1).resolve("Nada"))
      .toEqual({ status: "API_UNAVAILABLE" });
  });

  it("rechaza videoId inválido", async () => {
    expect(await new YouTubeMusicResolver("key", async () => response([
      item("../../bad", "Birds of a Feather (Official Music Video)"),
    ])).resolve("Birds of a Feather")).toEqual({ status: "NOT_FOUND" });
  });

  it("usa cache para la misma query normalizada", async () => {
    const http = jest.fn(async () => response([
      item("d5gf9dXbPi0", "Birds of a Feather (Official Music Video)"),
    ]));
    const resolver = new YouTubeMusicResolver("key", http);
    await resolver.resolve("Birds of a Feather");
    await resolver.resolve("  birds OF a feather  ");
    expect(http).toHaveBeenCalledTimes(1);
  });

  it.each([
    ["Birds of a Feather", "d5gf9dXbPi0"],
    ["Birds of a Feather Billie Eilish", "d5gf9dXbPi0"],
    ["The Climb Miley Cyrus", "CCCCCCCCCCC"],
  ])("resuelve canción y artista sin depender del orden: %s", async (query, expectedId) => {
    const items = query.startsWith("The Climb") ? [
      item("CCCCCCCCCCC", "Miley Cyrus - The Climb (Official Video)", "MileyCyrusVEVO"),
      item("DDDDDDDDDDD", "The Climb (Lyrics)", "Lyrics Place"),
    ] : [
      item("d5gf9dXbPi0", "Billie Eilish - BIRDS OF A FEATHER (Official Music Video)", "BillieEilishVEVO"),
      item("AAAAAAAAAAA", "Billie Eilish - BIRDS OF A FEATHER", "LatinHype"),
      item("BBBBBBBBBBB", "Billie Eilish - BIRDS OF A FEATHER (Official Lyric Video)", "BillieEilishVEVO"),
    ];
    const result = await new YouTubeMusicResolver("key", async () => response(items)).resolve(query);
    expect(result).toMatchObject({ status: "RESOLVED", videoId: expectedId });
  });

  it("ofrece candidatos musicales y excluye películas para Amarte duele", async () => {
    const items = [
      item("AAAAAAAAAAA", "Amarte duele - Película completa en español latino", "Filmelier TV LATAM"),
      item("BBBBBBBBBBB", "Amarte Duele - Tráiler Oficial", "Videocine"),
      item("CCCCCCCCCCC", "AMARTE DUELE - Ximena Sariñana Huellas.flv", "galan907"),
      item("DDDDDDDDDDD", "Ysrael Barajas - Amarte Duele", "LatinHype"),
    ];
    expect(await new YouTubeMusicResolver("key", async () => response(items)).resolve("Amarte duele"))
      .toMatchObject({ status: "NEEDS_CONFIRMATION", candidates: expect.arrayContaining([
        expect.objectContaining({ videoId: "CCCCCCCCCCC" }),
        expect.objectContaining({ videoId: "DDDDDDDDDDD" }),
      ]) });
  });

  it("resuelve Amarte duele cuando se especifica Ysrael Barajas", async () => {
    const result = await new YouTubeMusicResolver("key", async () => response([
      item("AAAAAAAAAAA", "AMARTE DUELE - Ximena Sariñana Huellas.flv", "galan907"),
      item("BBBBBBBBBBB", "Ysrael Barajas - Amarte Duele", "Ysrael Barajas"),
      item("CCCCCCCCCCC", "Amarte duele - Película completa", "Filmelier TV LATAM"),
    ])).resolve("Amarte duele Ysrael Barajas");
    expect(result).toMatchObject({ status: "RESOLVED", videoId: "BBBBBBBBBBB" });
  });

  it("consulta videos list solo para una ambigüedad estrecha y usa sus señales", async () => {
    const http = jest.fn(async (url: string) => {
      if (url.includes("/search?")) return response([
        item("AAAAAAAAAAA", "Song Name", "Artist"),
        item("BBBBBBBBBBB", "Song Name (Lyrics)", "Other"),
      ]);
      return { ok: true, status: 200, json: async () => ({ items: [{
        id: "AAAAAAAAAAA",
        snippet: { categoryId: "10" },
        contentDetails: { licensedContent: true, duration: "PT3M30S" },
      }] }) };
    });
    const result = await new YouTubeMusicResolver("key", http).resolve("Song Name");
    expect(result).toMatchObject({ status: "RESOLVED", videoId: "AAAAAAAAAAA" });
    expect(http).toHaveBeenCalledTimes(2);
  });

  it("desempata copias equivalentes usando licencia y categoría musical", async () => {
    const http = jest.fn(async (url: string) => {
      if (url.includes("/search?")) return response([
        item("AAAAAAAAAAA", "Ysrael Barajas - Amarte Duele", "LatinHype"),
        item("BBBBBBBBBBB", "Ysrael Barajas - Amarte Duele", "Otro canal"),
      ]);
      return { ok: true, status: 200, json: async () => ({ items: [
        { id: "AAAAAAAAAAA", snippet: { categoryId: "10" }, contentDetails: { licensedContent: true, duration: "PT3M40S" } },
        { id: "BBBBBBBBBBB", snippet: { categoryId: "22" }, contentDetails: { licensedContent: false, duration: "PT3M40S" } },
      ] }) };
    });
    expect(await new YouTubeMusicResolver("key", http).resolve("Amarte duele Ysrael Barajas"))
      .toMatchObject({ status: "RESOLVED", videoId: "AAAAAAAAAAA" });
    expect(http).toHaveBeenCalledTimes(2);
  });

  it("no penaliza live remix o lyrics cuando la versión fue solicitada", async () => {
    for (const version of ["live", "remix", "lyrics"]) {
      const result = await new YouTubeMusicResolver("key", async () => response([
        item("AAAAAAAAAAA", `DAKITI ${version} (Official Audio)`, "Bad Bunny"),
        item("BBBBBBBBBBB", "DAKITI (Official Audio)", "Bad Bunny"),
      ])).resolve(`DAKITI ${version}`);
      expect(result).toMatchObject({ status: "RESOLVED", videoId: "AAAAAAAAAAA" });
    }
  });

  it("prefiere canal del artista frente a una copia que dice oficial", async () => {
    const result = await new YouTubeMusicResolver("key", async () => response([
      item("AAAAAAAAAAA", "DAKITI - Bad Bunny, Jhay Cortez (Video Oficial)", "Canal Copia"),
      item("BBBBBBBBBBB", "BAD BUNNY x JHAY CORTEZ - DÁKITI (Video Oficial)", "Bad Bunny"),
    ])).resolve("DAKITI Bad Bunny Jhay Cortez");
    expect(result).toMatchObject({ status: "RESOLVED", videoId: "BBBBBBBBBBB" });
  });

  it("guarda una confirmación por query normalizada durante 24 horas", async () => {
    let now = 1_000;
    const http = jest.fn(async () => response([item("AAAAAAAAAAA", "DAKITI", "Bad Bunny")]));
    const resolver = new YouTubeMusicResolver("key", http, () => now);
    resolver.confirm("DAKITI", { videoId: "BBBBBBBBBBB", title: "DÁKITI", artist: "Bad Bunny" });
    expect(await resolver.resolve(" dakiti ")).toMatchObject({ status: "RESOLVED", videoId: "BBBBBBBBBBB" });
    expect(http).not.toHaveBeenCalled();
    now += 24 * 60 * 60 * 1000 + 1;
    expect(await resolver.resolve("DAKITI")).toMatchObject({ status: "RESOLVED", videoId: "AAAAAAAAAAA" });
    expect(http).toHaveBeenCalledTimes(1);
  });
});
