import { describe, expect, it, jest } from "@jest/globals";
import { MusicClarificationContext } from "../src/media/youtube/MusicClarificationContext.js";
import type { MusicCandidate, YouTubeResolver } from "../src/media/youtube/YouTubeMusicResolver.js";

const candidates: MusicCandidate[] = [
  { videoId: "AAAAAAAAAAA", title: "DÁKITI", artist: "Bad Bunny y Jhay Cortez" },
  { videoId: "BBBBBBBBBBB", title: "Dakiti Remix", artist: "Otro artista" },
];

describe("MusicClarificationContext", () => {
  it.each(["sí", "esa", "la primera", "la de Bad Bunny"])("confirma naturalmente: %s", (answer) => {
    const resolver = fakeResolver();
    const context = new MusicClarificationContext(resolver);
    context.begin("DAKITI", candidates);
    const result = context.handle(answer);
    expect(result).toMatchObject({ awaitingFollowUp: false, action: { videoId: "AAAAAAAAAAA" } });
    expect(resolver.confirm).toHaveBeenCalledWith("DAKITI", candidates[0]);
  });

  it("no interpreta confirmaciones sin contexto activo", () => {
    expect(new MusicClarificationContext(fakeResolver()).handle("esa")).toBeUndefined();
  });

  it("mantiene el turno si la respuesta no identifica un candidato", () => {
    const context = new MusicClarificationContext(fakeResolver());
    context.begin("DAKITI", candidates);
    expect(context.handle("no sé cuál")).toMatchObject({ awaitingFollowUp: true });
  });

  it("expira el contexto efímero", () => {
    let now = 0;
    const context = new MusicClarificationContext(fakeResolver(), () => now, 120_000);
    context.begin("DAKITI", candidates);
    now = 120_001;
    expect(context.handle("sí")).toBeUndefined();
  });
});

function fakeResolver(): YouTubeResolver & { confirm: jest.Mock } {
  return {
    resolve: async () => ({ status: "AMBIGUOUS" }),
    confirm: jest.fn((_query: string, candidate: MusicCandidate) => ({
      status: "RESOLVED" as const, videoId: candidate.videoId, title: candidate.title, confidence: 1,
    })),
  };
}
