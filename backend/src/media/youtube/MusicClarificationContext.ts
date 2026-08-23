import type { MusicCandidate, YouTubeResolver } from "./YouTubeMusicResolver.js";

export type MusicClarificationResult = {
  reply: string;
  awaitingFollowUp: boolean;
  action?: { type: "MEDIA_SEARCH_AND_PLAY"; query: string; videoId: string };
};

type PendingClarification = { query: string; candidates: MusicCandidate[]; expiresAt: number };

export class MusicClarificationContext {
  private pending?: PendingClarification;

  constructor(
    private readonly resolver: YouTubeResolver,
    private readonly now: () => number = Date.now,
    private readonly ttlMs = 2 * 60 * 1000,
  ) {}

  begin(query: string, candidates: MusicCandidate[]): MusicClarificationResult {
    this.pending = { query, candidates: candidates.slice(0, 3), expiresAt: this.now() + this.ttlMs };
    return { reply: promptFor(this.pending.candidates), awaitingFollowUp: true };
  }

  handle(rawAnswer: string): MusicClarificationResult | undefined {
    const pending = this.pending;
    if (!pending) return undefined;
    if (pending.expiresAt <= this.now()) {
      this.pending = undefined;
      return undefined;
    }
    const answer = normalize(rawAnswer);
    if (/^(?:no|ninguna|cancela|cancelar)$/u.test(answer)) {
      this.pending = undefined;
      return { reply: "De acuerdo, cancelé la búsqueda.", awaitingFollowUp: false };
    }
    const selected = selectCandidate(answer, pending.candidates);
    if (!selected) return { reply: "No pude identificar cuál. Di la primera, la segunda o el artista.", awaitingFollowUp: true };
    this.pending = undefined;
    const resolution = this.resolver.confirm(pending.query, selected);
    if (resolution.status !== "RESOLVED") return { reply: "No pude confirmar esa canción.", awaitingFollowUp: false };
    return {
      reply: `Abriendo ${selected.title} en YouTube Music.`,
      awaitingFollowUp: false,
      action: { type: "MEDIA_SEARCH_AND_PLAY", query: pending.query, videoId: selected.videoId },
    };
  }
}

function promptFor(candidates: MusicCandidate[]): string {
  const first = candidates[0];
  if (candidates.length === 1) return `¿Quieres ${first.title} de ${first.artist}?`;
  const second = candidates[1];
  return `Encontré más de una versión. ¿Quieres ${first.title} de ${first.artist} o ${second.title} de ${second.artist}?`;
}

function selectCandidate(answer: string, candidates: MusicCandidate[]): MusicCandidate | undefined {
  if (/^(?:si|sí|esa|ese|la primera|el primero|primera|primero)$/u.test(answer)) return candidates[0];
  if (/^(?:la segunda|el segundo|segunda|segundo)$/u.test(answer)) return candidates[1];
  if (/^(?:la tercera|el tercero|tercera|tercero)$/u.test(answer)) return candidates[2];
  const matches = candidates.filter(({ artist, title }) => {
    const haystack = `${normalize(artist)} ${normalize(title)}`;
    const tokens = answer.split(" ").filter((token) => token.length >= 3 && !["quiero", "version", "cancion"].includes(token));
    return tokens.length > 0 && tokens.every((token) => haystack.includes(token));
  });
  return matches.length === 1 ? matches[0] : undefined;
}

const normalize = (value: string) => value.normalize("NFD").replace(/[\u0300-\u036f]/g, "")
  .toLocaleLowerCase("es").replace(/[^a-z0-9]+/g, " ").trim().replace(/\s+/g, " ");
