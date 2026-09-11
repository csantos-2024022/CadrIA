import { normalizeSpanish } from "../agent/spanishNormalizer.js";
import type { MemoryRecord } from "./MemoryModels.js";
import type { MemoryRetriever, MemoryRetrievalDiagnostics } from "./MemoryRetriever.js";
import { MemorySafetyPolicy } from "./MemorySafetyPolicy.js";
import type { MemoryService } from "./MemoryService.js";

const DEFAULT_LIMIT = 5;
const DOMAINS: Record<string, string[]> = {
  music: ["musica", "cancion", "cantante", "artista", "album", "escuchar", "oir"],
  screen: ["pelicula", "peliculas", "serie", "series", "cine", "television"],
  food: ["comida", "comer", "cocinar", "receta", "restaurante"],
  travel: ["viaje", "viajar", "destino", "visitar", "vacaciones"],
  style: ["ropa", "vestir", "color", "estilo"],
};
const RECOMMENDATION = /\b(?:recomiend|recomend|elegir|elijo|gustaria|podria|conviene|suger)\w*/u;

export class DeterministicMemoryRetriever implements MemoryRetriever {
  constructor(
    private readonly memoryService: Pick<MemoryService, "listForRetrieval">,
    private readonly safetyPolicy = new MemorySafetyPolicy(),
    private readonly onDiagnostics: (diagnostics: MemoryRetrievalDiagnostics) => void = safeDiagnosticsLogger,
  ) {}

  async retrieve(rawQuery: string, limit = DEFAULT_LIMIT): Promise<MemoryRecord[]> {
    const started = Date.now();
    let candidates = 0;
    try {
      const memories = await this.memoryService.listForRetrieval();
      candidates = memories.length;
      const query = normalizeSpanish(rawQuery);
      const queryDomains = domainsFor(query);
      const queryTokens = meaningfulTokens(query);
      const isRecommendation = RECOMMENDATION.test(query);
      const selected = memories
        .filter((memory) => this.safetyPolicy.canShareWithProvider(memory))
        .map((memory) => ({ memory, score: relevanceScore(memory, queryTokens, queryDomains, isRecommendation) }))
        .filter(({ score }) => score >= 2)
        .sort((left, right) => right.score - left.score)
        .slice(0, Math.max(0, Math.min(limit, DEFAULT_LIMIT)))
        .map(({ memory }) => memory);
      this.onDiagnostics({ attempted: true, candidates, selected: selected.length, durationMs: Date.now() - started, failed: false });
      return selected;
    } catch {
      this.onDiagnostics({ attempted: true, candidates, selected: 0, durationMs: Date.now() - started, failed: true });
      return [];
    }
  }
}

function relevanceScore(
  memory: MemoryRecord, queryTokens: Set<string>, queryDomains: Set<string>, isRecommendation: boolean,
): number {
  const memoryText = normalizeSpanish(`${memory.key} ${memory.value}`);
  const memoryTokens = meaningfulTokens(memoryText);
  const memoryDomains = domainsFor(memoryText);
  const sharedDomains = [...queryDomains].filter((domain) => memoryDomains.has(domain)).length;
  if (queryDomains.size && memoryDomains.size && !sharedDomains) return 0;
  let overlap = 0;
  for (const token of queryTokens) if (memoryTokens.has(token)) overlap++;
  let score = overlap * 3 + sharedDomains * 5;
  if (memory.normalizedKey === "preferencias respuesta" &&
      [...queryTokens].some(token => /^(?:explica|resume|describe|detalla)/u.test(token))) score = Math.max(score, 2);
  if (memory.category === "preference" && isRecommendation &&
      ((!queryDomains.size && !memoryDomains.size) || sharedDomains)) score += 2;
  return score;
}

function domainsFor(value: string): Set<string> {
  const tokens = meaningfulTokens(value);
  return new Set(Object.entries(DOMAINS)
    .filter(([, vocabulary]) => vocabulary.some((token) => tokens.has(token)))
    .map(([domain]) => domain));
}

function meaningfulTokens(value: string): Set<string> {
  return new Set(value.split(" ").filter((token) => token.length >= 3 &&
    !["que", "una", "uno", "algo", "para", "esta", "este", "podria", "quiero"].includes(token)));
}

function safeDiagnosticsLogger(diagnostics: MemoryRetrievalDiagnostics): void {
  console.debug("memory retrieval", diagnostics);
}
